package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.StudioPreferences
import com.example.overlay.ActionBubbleAccessibilityService
import com.example.overlay.EdgePanelOverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Action Bubble Reminder"
        val body = intent.getStringExtra(EXTRA_BODY) ?: "Scheduled item is ready."
        val itemId = intent.getIntExtra(EXTRA_ID, 1001)
        val repeatDaily = intent.getBooleanExtra(EXTRA_REPEAT_DAILY, false)

        ReminderScheduler.ensureChannel(context)

        // Reschedule next 24h cycle automatically when repeatDaily is enabled
        if (repeatDaily) {
            val nextTrigger = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
            ReminderScheduler.schedule(
                context = context,
                id = itemId,
                title = title,
                body = body,
                triggerAtMillis = nextTrigger,
                repeatDaily = true
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            itemId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .build()

        NotificationManagerCompat.from(context).notify(itemId, notification)
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"
        const val EXTRA_ID = "extra_id"
        const val EXTRA_REPEAT_DAILY = "extra_repeat_daily"
    }
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getInstance(context)
                val allItems = db.reminderCapsuleDao().observeAll().first()
                val now = System.currentTimeMillis()
                allItems.filter { !it.isCompleted && (it.type != "CAPSULE" || !it.isUnlocked) }
                    .forEach { item ->
                        val nextAt = if (item.repeatDaily && item.triggerAtMillis <= now) {
                            val dayMs = 24L * 60L * 60L * 1000L
                            val missedDays = ((now - item.triggerAtMillis) / dayMs) + 1L
                            item.triggerAtMillis + missedDays * dayMs
                        } else {
                            item.triggerAtMillis
                        }
                        if (nextAt > now) {
                            ReminderScheduler.schedule(
                                context = context,
                                id = item.id.toInt(),
                                title = if (item.type == "CAPSULE") "Time Capsule Ready: ${item.title}" else "Reminder: ${item.title}",
                                body = if (item.type == "CAPSULE") "Sealed capsule ready to unlock" else item.body.ifBlank { item.title },
                                triggerAtMillis = nextAt,
                                repeatDaily = item.repeatDaily
                            )
                        }
                    }

                val prefs = StudioPreferences(context)
                val settings = prefs.settingsFlow.first()
                val useAccessibilityHost = settings.notificationFreeEdgeMode &&
                    ActionBubbleAccessibilityService.isHostingOverlay()
                if (settings.globalOverlayEnabled && !useAccessibilityHost && Settings.canDrawOverlays(context)) {
                    EdgePanelOverlayService.startOrSync(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

object ReminderScheduler {
    const val CHANNEL_ID = "action_bubble_reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Reminders & Time Capsules",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for Action Bubble reminders and unlocked Time Capsules"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun schedule(
        context: Context,
        id: Int,
        title: String,
        body: String,
        triggerAtMillis: Long,
        repeatDaily: Boolean = false
    ) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TITLE, title)
            putExtra(ReminderReceiver.EXTRA_BODY, body)
            putExtra(ReminderReceiver.EXTRA_ID, id)
            putExtra(ReminderReceiver.EXTRA_REPEAT_DAILY, repeatDaily)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis.coerceAtLeast(System.currentTimeMillis() + 1000L),
                pendingIntent
            )
        }
    }
}
