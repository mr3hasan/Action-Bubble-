package com.example.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.data.local.StudioPreferences
import com.example.overlay.ActionBubbleAccessibilityService
import com.example.overlay.EdgeOverlayStatus
import com.example.overlay.EdgePanelOverlayService
import com.example.ui.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ActionBubbleTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        val canOverlay = Settings.canDrawOverlays(this)
        val hasAccessibility = ActionBubbleAccessibilityService.isEnabled(this)
        val currentlyRunning = EdgeOverlayStatus.isAnyOverlayActive.value

        if (!canOverlay && !hasAccessibility) {
            val intent = Intent(this, MainActivity::class.java).apply {
                putExtra(Routes.EXTRA_TARGET_ROUTE, Routes.ROUTE_BUBBLE_SETTINGS)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    905,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }

        val prefs = StudioPreferences(this)
        if (currentlyRunning) {
            scope.launch { prefs.setGlobalOverlayEnabled(false) }
            EdgePanelOverlayService.stop(this)
            qsTile?.apply {
                state = Tile.STATE_INACTIVE
                updateTile()
            }
        } else {
            scope.launch {
                val current = prefs.settingsFlow.first()
                prefs.setGlobalOverlayEnabled(true)
                val accessibilityAttached = current.notificationFreeEdgeMode &&
                    ActionBubbleAccessibilityService.isConnected.value &&
                    ActionBubbleAccessibilityService.instance?.ensureOverlayAttached() == true
                if (accessibilityAttached) {
                    EdgePanelOverlayService.stop(this@ActionBubbleTileService)
                } else if (canOverlay) {
                    EdgePanelOverlayService.startOrSync(this@ActionBubbleTileService)
                }
            }
            qsTile?.apply {
                state = Tile.STATE_ACTIVE
                updateTile()
            }
        }
    }

    private fun refreshTileState() {
        val active = EdgeOverlayStatus.isAnyOverlayActive.value
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "Action Edge"
            contentDescription = "Toggle Side Edge Action Panel across apps"
            updateTile()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
