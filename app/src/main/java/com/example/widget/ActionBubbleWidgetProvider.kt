package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.ui.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ActionBubbleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val statsText = loadSummaryStats(context)
                for (widgetId in appWidgetIds) {
                    val views = buildRemoteViews(context, statsText)
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(appCtx, ActionBubbleWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                val statsText = loadSummaryStats(appCtx)
                for (id in ids) {
                    manager.updateAppWidget(id, buildRemoteViews(appCtx, statsText))
                }
            }
        }

        private suspend fun loadSummaryStats(context: Context): String {
            return runCatching {
                val db = AppDatabase.getInstance(context)
                val clips = db.clipboardPinDao().observeAll().first().size
                val notes = db.knowledgeNoteDao().observeAll().first().size
                val habits = db.routineDao().observeRoutines().first().size
                "$clips Clips • $notes Notes • $habits Habits"
            }.getOrDefault("Quick Studio Ready")
        }

        private fun buildRemoteViews(context: Context, statsText: String): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_action_bubble)
            views.setTextViewText(R.id.widget_stats_text, statsText)
            views.setOnClickPendingIntent(R.id.widget_header, routeIntent(context, Routes.ROUTE_HUB, 100))
            views.setOnClickPendingIntent(R.id.widget_btn_clips, routeIntent(context, Routes.ROUTE_CLIPBOARD_PINBOARD, 101))
            views.setOnClickPendingIntent(R.id.widget_btn_voice, routeIntent(context, Routes.ROUTE_VOICE_RECORDER, 102))
            views.setOnClickPendingIntent(R.id.widget_btn_notes, routeIntent(context, Routes.ROUTE_KNOWLEDGE_BASE, 103))
            views.setOnClickPendingIntent(R.id.widget_btn_routine, routeIntent(context, Routes.ROUTE_ROUTINE_ANALYZER, 104))
            return views
        }

        private fun routeIntent(context: Context, route: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                putExtra(Routes.EXTRA_TARGET_ROUTE, route)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
