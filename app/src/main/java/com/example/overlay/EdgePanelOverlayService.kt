package com.example.overlay

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.clipboard.ClipboardAutoSync
import com.example.clipboard.ClipboardSyncResult
import com.example.data.local.AppDatabase
import com.example.data.local.StudioPreferences
import com.example.data.local.StudioSettings
import com.example.ui.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class EdgePanelOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefs: StudioPreferences
    private lateinit var controller: EdgeOverlayWindowController
    private var latestSettings = StudioSettings()
    private var watchdogJob: Job? = null

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        scope.launch {
            val result = ClipboardAutoSync.syncFromSystemClipboardDetailed(this@EdgePanelOverlayService)
            if (result == ClipboardSyncResult.BLOCKED_OR_EMPTY) {
                ActionBubbleAccessibilityService.instance
                    ?.triggerImmediateClipboardCapture(delayMs = 40L, allowFocusProbe = true)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = StudioPreferences(this)
        val db = AppDatabase.getInstance(this)
        controller = EdgeOverlayWindowController(
            context = this,
            windowManager = windowManager,
            scope = scope,
            overlayWindowType = overlayType(),
            prefs = prefs,
            db = db
        )

        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.addPrimaryClipChangedListener(clipChangedListener)
        }

        startForegroundNotification()
        _isRunning.value = true
        EdgeOverlayStatus.setServiceActive(true)

        scope.launch {
            val initial = prefs.settingsFlow.first()
            latestSettings = initial
            val accessibilityReady = initial.notificationFreeEdgeMode &&
                ActionBubbleAccessibilityService.isHostingOverlay()
            if (!initial.globalOverlayEnabled || !Settings.canDrawOverlays(this@EdgePanelOverlayService) || accessibilityReady) {
                stopSelf()
                return@launch
            }
            controller.attach(initial)

            watchdogJob?.cancel()
            watchdogJob = scope.launch {
                while (true) {
                    delay(4000L)
                    val handOff = latestSettings.notificationFreeEdgeMode &&
                        ActionBubbleAccessibilityService.isHostingOverlay()
                    if (!latestSettings.globalOverlayEnabled ||
                        !Settings.canDrawOverlays(this@EdgePanelOverlayService) ||
                        handOff
                    ) {
                        stopSelf()
                        break
                    }
                    if (!controller.isHandleHealthy()) {
                        controller.attach(latestSettings)
                    }
                }
            }

            combine(
                prefs.settingsFlow,
                EdgeOverlayStatus.isAccessibilityActive
            ) { settings, accessibilityHosting ->
                settings to accessibilityHosting
            }.collect { (settings, accessibilityHosting) ->
                latestSettings = settings
                val shouldHandOffToAccessibility = settings.notificationFreeEdgeMode &&
                    accessibilityHosting &&
                    ActionBubbleAccessibilityService.isConnected.value
                if (!settings.globalOverlayEnabled || !Settings.canDrawOverlays(this@EdgePanelOverlayService) || shouldHandOffToAccessibility) {
                    stopSelf()
                } else if (!controller.isHandleHealthy()) {
                    controller.attach(settings)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            scope.launch {
                prefs.setGlobalOverlayEnabled(false)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::controller.isInitialized) {
            controller.onConfigurationChanged()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val accessibilityHosting = latestSettings.notificationFreeEdgeMode &&
            ActionBubbleAccessibilityService.isHostingOverlay()
        if (latestSettings.globalOverlayEnabled && !accessibilityHosting && Settings.canDrawOverlays(this)) {
            val restartIntent = Intent(applicationContext, EdgePanelOverlayService::class.java)
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    applicationContext,
                    909,
                    restartIntent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getService(
                    applicationContext,
                    909,
                    restartIntent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val triggerAt = SystemClock.elapsedRealtime() + 650L
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am?.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    am?.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        watchdogJob?.cancel()
        watchdogJob = null
        _isRunning.value = false
        EdgeOverlayStatus.setServiceActive(false)
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.removePrimaryClipChangedListener(clipChangedListener)
        }
        if (::controller.isInitialized) {
            controller.detach()
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Side Edge overlay service"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(Routes.EXTRA_TARGET_ROUTE, Routes.ROUTE_BUBBLE_SETTINGS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            901,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, EdgePanelOverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            902,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_action_bubble)
            .setContentTitle("Action Bubble Edge")
            .setContentText("Tap to manage")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "Turn Off", stopPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    companion object {
        const val CHANNEL_ID = "edge_panel_overlay"
        private const val NOTIF_ID = 4401
        const val ACTION_STOP = "com.example.action.STOP_EDGE_OVERLAY"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun startOrSync(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, EdgePanelOverlayService::class.java)
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, EdgePanelOverlayService::class.java))
            }
        }
    }
}
