package com.example.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import com.example.capture.ScreenBitmapOutcome
import com.example.clipboard.ClipboardAutoSync
import com.example.clipboard.ClipboardSyncResult
import com.example.data.local.AppDatabase
import com.example.data.local.StudioPreferences
import com.example.data.local.StudioSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class ActionBubbleAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastEditableNode: AccessibilityNodeInfo? = null
    private var clipSyncDebounceJob: Job? = null
    private var copyCaptureJob: Job? = null
    private var overlaySyncJob: Job? = null
    private var overlayWatchdogJob: Job? = null
    private var overlayController: EdgeOverlayWindowController? = null
    private var lastSettings = StudioSettings()
    private var lastFloatingPkg: String? = null
    private var lastFloatingBounds: Rect? = null
    private var lastSplitActive: Boolean = false
    private var lastSplitDividerBounds: Rect? = null
    private var lastFloatingScanMs: Long = 0L
    private var lastLongPressCueMs: Long = 0L
    private var lastLongPressPaneIndex: Int = -1
    private var clipboardProbeView: View? = null
    private var clipboardProbeTimeoutJob: Job? = null
    private var lastClipProbeMs: Long = 0L

    private data class DetectedFloatingWindow(
        val packageName: String,
        val bounds: Rect,
        val isFocusedOrActive: Boolean
    )

    private data class DetectedSplitState(
        val topOrLeftPkg: String,
        val bottomOrRightPkg: String,
        val dividerBounds: Rect,
        val primaryBounds: Rect,
        val secondaryBounds: Rect,
        val isHorizontalSplit: Boolean
    )

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        triggerImmediateClipboardCapture(delayMs = 40L, allowFocusProbe = true)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.addPrimaryClipChangedListener(clipChangedListener)
        }
        startOverlaySyncLoop()
    }

    private fun startOverlaySyncLoop() {
        overlaySyncJob?.cancel()
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val prefs = StudioPreferences(this)
        val db = AppDatabase.getInstance(this)
        val controller = EdgeOverlayWindowController(
            context = this,
            windowManager = wm,
            scope = scope,
            overlayWindowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            prefs = prefs,
            db = db,
            onAttachedStateChanged = { attached ->
                val activeSilent = attached && lastSettings.globalOverlayEnabled && lastSettings.notificationFreeEdgeMode
                EdgeOverlayStatus.setAccessibilityActive(activeSilent)
                if (activeSilent) {
                    EdgePanelOverlayService.stop(this@ActionBubbleAccessibilityService)
                }
            }
        )
        overlayController = controller

        overlaySyncJob = scope.launch {
            prefs.settingsFlow.collect { settings ->
                lastSettings = settings
                val shouldHostNotificationFree = settings.globalOverlayEnabled && settings.notificationFreeEdgeMode
                if (shouldHostNotificationFree) {
                    val attached = if (controller.isHandleHealthy()) true else controller.attach(settings)
                    if (attached) {
                        EdgeOverlayStatus.setAccessibilityActive(true)
                        if (EdgePanelOverlayService.isRunning.value) {
                            EdgePanelOverlayService.stop(this@ActionBubbleAccessibilityService)
                        }
                    } else {
                        EdgeOverlayStatus.setAccessibilityActive(false)
                        if (Settings.canDrawOverlays(this@ActionBubbleAccessibilityService)) {
                            controller.detachFloatingCloseOnly()
                            EdgePanelOverlayService.startOrSync(this@ActionBubbleAccessibilityService)
                        } else {
                            controller.attachFloatingCloseObserverOnly(settings)
                        }
                    }
                } else {
                    if (controller.isAttached) {
                        controller.detach()
                    }
                    EdgeOverlayStatus.setAccessibilityActive(false)
                    if (settings.globalOverlayEnabled && !settings.notificationFreeEdgeMode && Settings.canDrawOverlays(this@ActionBubbleAccessibilityService)) {
                        controller.detachFloatingCloseOnly()
                        EdgePanelOverlayService.startOrSync(this@ActionBubbleAccessibilityService)
                    } else if (!settings.globalOverlayEnabled) {
                        controller.attachFloatingCloseObserverOnly(settings)
                    } else {
                        controller.detachFloatingCloseOnly()
                    }
                }
            }
        }

        overlayWatchdogJob?.cancel()
        overlayWatchdogJob = scope.launch {
            while (true) {
                delay(4000L)
                if (lastSettings.globalOverlayEnabled && lastSettings.notificationFreeEdgeMode) {
                    if (!controller.isHandleHealthy()) {
                        val attached = controller.attach(lastSettings)
                        EdgeOverlayStatus.setAccessibilityActive(attached)
                        if (attached && EdgePanelOverlayService.isRunning.value) {
                            EdgePanelOverlayService.stop(this@ActionBubbleAccessibilityService)
                        } else if (!attached && Settings.canDrawOverlays(this@ActionBubbleAccessibilityService)) {
                            controller.detachFloatingCloseOnly()
                            EdgePanelOverlayService.startOrSync(this@ActionBubbleAccessibilityService)
                        }
                    }
                }
            }
        }
    }

    fun ensureOverlayAttached(): Boolean {
        val ctrl = overlayController ?: return false
        if (!lastSettings.globalOverlayEnabled || !lastSettings.notificationFreeEdgeMode) {
            return false
        }
        val attached = if (ctrl.isHandleHealthy()) true else ctrl.attach(lastSettings)
        EdgeOverlayStatus.setAccessibilityActive(attached)
        if (attached && EdgePanelOverlayService.isRunning.value) {
            EdgePanelOverlayService.stop(this)
        }
        return attached
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayController?.onConfigurationChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val shouldRetryOverlay = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        if (shouldRetryOverlay &&
            lastSettings.globalOverlayEnabled &&
            lastSettings.notificationFreeEdgeMode
        ) {
            val ctrl = overlayController
            if (ctrl != null && !ctrl.isHandleHealthy()) {
                val attached = ctrl.attach(lastSettings)
                EdgeOverlayStatus.setAccessibilityActive(attached)
                if (attached && EdgePanelOverlayService.isRunning.value) {
                    EdgePanelOverlayService.stop(this@ActionBubbleAccessibilityService)
                }
            }
        }

        val pkg = event.packageName?.toString()
        inspectFloatingWindowState(event)
        if (pkg == packageName) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val src = event.source
                if (src != null && isPasteable(src)) {
                    lastEditableNode = src
                } else {
                    val activeFocus = runCatching {
                        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    }.getOrNull()
                    if (activeFocus != null && activeFocus.packageName?.toString() != packageName && isPasteable(activeFocus)) {
                        lastEditableNode = activeFocus
                    }
                }
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val activeFocus = runCatching {
                    rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                }.getOrNull()
                if (activeFocus != null && activeFocus.packageName?.toString() != packageName && isPasteable(activeFocus)) {
                    lastEditableNode = activeFocus
                }
            }
        }

        val copySignal = isCopySignalEvent(event, pkg)
        if (copySignal) {
            triggerImmediateClipboardCapture(delayMs = 180L, allowFocusProbe = true)
        } else if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
        ) {
            clipSyncDebounceJob?.cancel()
            clipSyncDebounceJob = scope.launch {
                delay(280L)
                ClipboardAutoSync.syncFromSystemClipboard(this@ActionBubbleAccessibilityService)
            }
        }
    }

    fun triggerImmediateClipboardCapture(delayMs: Long = 160L, allowFocusProbe: Boolean = true) {
        if (ClipboardAutoSync.wasRecentlyWrittenByApp(900L)) return
        copyCaptureJob?.cancel()
        copyCaptureJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            if (ClipboardAutoSync.wasRecentlyWrittenByApp(900L)) return@launch
            val result = ClipboardAutoSync.syncFromSystemClipboardDetailed(this@ActionBubbleAccessibilityService)
            if (result == ClipboardSyncResult.BLOCKED_OR_EMPTY && allowFocusProbe) {
                captureClipboardWithBriefFocus()
            }
        }
    }

    private fun isCopySignalEvent(event: AccessibilityEvent, pkg: String?): Boolean {
        if (pkg == packageName) return false
        val joinedText = event.text.joinToString(" ") { it?.toString().orEmpty() }.lowercase()
        val contentDesc = event.contentDescription?.toString()?.lowercase().orEmpty()
        val combined = "$joinedText $contentDesc".trim()

        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            if (combined.contains("action bubble") || combined.contains("pasted from")) return false
            return combined.contains("copied") ||
                combined.contains("copy to clipboard") ||
                combined.contains("clipboard") ||
                combined.contains("কপি")
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg == "com.android.systemui") {
            return combined.contains("copied") || combined.contains("clipboard")
        }

        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            if (matchesCopyLabel(combined)) return true
            val src = event.source ?: return false
            return matchesCopyNode(src) || runCatching { src.parent?.let(::matchesCopyNode) == true }.getOrDefault(false)
        }
        return false
    }

    private fun matchesCopyNode(node: AccessibilityNodeInfo): Boolean {
        val text = node.text?.toString()?.lowercase().orEmpty()
        val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
        val viewId = node.viewIdResourceName?.lowercase().orEmpty()
        if (matchesCopyLabel(text) || matchesCopyLabel(desc)) return true
        val idTail = viewId.substringAfterLast('/')
        return idTail == "copy" ||
            idTail.contains("btn_copy") ||
            idTail.contains("copy_btn") ||
            idTail.contains("action_copy") ||
            idTail.contains("menu_copy") ||
            idTail.contains("copy_text") ||
            idTail.contains("copy_link")
    }

    private fun matchesCopyLabel(raw: String): Boolean {
        val t = raw.trim()
        if (t.isEmpty() || t.length > 64) return false
        if (t.contains("copyright") || t.contains("photocopy") || t.contains("hardcopy")) return false
        return t == "copy" ||
            t == "copied" ||
            t.contains("copy text") ||
            t.contains("copy link") ||
            t.contains("copy all") ||
            t.contains("copy url") ||
            t.contains("copy to clipboard") ||
            t.contains("copied to clipboard") ||
            t.contains("কপি")
    }

    private fun captureClipboardWithBriefFocus() {
        val now = SystemClock.elapsedRealtime()
        if (clipboardProbeView != null) return
        if (overlayController?.hasOpenPanel() == true) {
            ClipboardAutoSync.syncAsync(this)
            return
        }
        if (now - lastClipProbeMs < 650L) return
        lastClipProbeMs = now

        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val probe = object : View(this) {
            private var handledFocus = false

            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (hasWindowFocus && !handledFocus) {
                    handledFocus = true
                    scope.launch {
                        try {
                            var res = ClipboardAutoSync.syncFromSystemClipboardDetailed(this@ActionBubbleAccessibilityService)
                            if (res == ClipboardSyncResult.BLOCKED_OR_EMPTY) {
                                delay(70L)
                                res = ClipboardAutoSync.syncFromSystemClipboardDetailed(this@ActionBubbleAccessibilityService)
                            }
                            if (res == ClipboardSyncResult.BLOCKED_OR_EMPTY) {
                                delay(110L)
                                ClipboardAutoSync.syncFromSystemClipboardDetailed(this@ActionBubbleAccessibilityService)
                            }
                        } finally {
                            removeClipboardProbe()
                        }
                    }
                }
            }
        }.apply {
            alpha = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        val params = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        val added = runCatching {
            wm.addView(probe, params)
            true
        }.getOrDefault(false)
        if (!added) return

        clipboardProbeView = probe
        clipboardProbeTimeoutJob?.cancel()
        clipboardProbeTimeoutJob = scope.launch {
            delay(450L)
            removeClipboardProbe()
        }
    }

    private fun removeClipboardProbe() {
        clipboardProbeTimeoutJob?.cancel()
        clipboardProbeTimeoutJob = null
        val view = clipboardProbeView ?: return
        clipboardProbeView = null
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        runCatching { wm.removeViewImmediate(view) }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        scope.cancel()
        super.onDestroy()
    }

    private fun cleanup() {
        copyCaptureJob?.cancel()
        copyCaptureJob = null
        clipSyncDebounceJob?.cancel()
        clipSyncDebounceJob = null
        removeClipboardProbe()
        overlayWatchdogJob?.cancel()
        overlayWatchdogJob = null
        overlaySyncJob?.cancel()
        overlaySyncJob = null
        overlayController?.detach()
        overlayController = null
        clearFloatingTracking()
        clearSplitTracking()
        EdgeOverlayStatus.setAccessibilityActive(false)
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.removePrimaryClipChangedListener(clipChangedListener)
        }
        lastEditableNode = null
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        if (lastSettings.globalOverlayEnabled && Settings.canDrawOverlays(this)) {
            EdgePanelOverlayService.startOrSync(this)
        }
    }

    fun closeFloatingWindow(
        targetPackage: String?,
        targetBounds: Rect?,
        onResult: (Boolean) -> Unit
    ) {
        scope.launch {
            val initialWin = findRawFreeformWindow(targetPackage, targetBounds)
            if (initialWin == null) {
                clearFloatingTracking()
                onResult(true)
                return@launch
            }
            val resolvedPkg = runCatching { initialWin.root?.packageName?.toString() }.getOrNull() ?: targetPackage
            val winBounds = Rect().also { initialWin.getBoundsInScreen(it) }

            val closeNode = findWindowCloseNode(initialWin, winBounds)
            if (closeNode != null) {
                val clicked = runCatching {
                    closeNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }.getOrDefault(false)
                if (clicked) {
                    delay(220L)
                    if (findRawFreeformWindow(resolvedPkg, winBounds) == null) {
                        clearFloatingTracking()
                        onResult(true)
                        return@launch
                    }
                }
            }

            // MIUI / OEM Floating Windows: swipe up from bottom handle bar to dismiss
            val screen = currentScreenBounds()
            val swipeStartX = winBounds.centerX().toFloat().coerceIn(8f, (screen.right - 8).toFloat().coerceAtLeast(16f))
            val swipeStartY = (winBounds.bottom - dpPx(10)).toFloat().coerceIn(8f, (screen.bottom - 8).toFloat().coerceAtLeast(16f))
            val swipeEndY = (screen.top + dpPx(24)).toFloat().coerceAtMost(winBounds.top.toFloat())
            val swipedUp = dispatchSwipeGesture(swipeStartX, swipeStartY, swipeStartX, swipeEndY, 340L)
            if (swipedUp) {
                delay(300L)
                if (findRawFreeformWindow(resolvedPkg, winBounds) == null) {
                    clearFloatingTracking()
                    onResult(true)
                    return@launch
                }
            }

            repeat(3) {
                val currentWin = findRawFreeformWindow(resolvedPkg, targetBounds)
                if (currentWin == null) {
                    clearFloatingTracking()
                    onResult(true)
                    return@launch
                }
                val isTargetFocused = currentWin.isFocused || currentWin.isActive ||
                    (!resolvedPkg.isNullOrBlank() && anyFocusedWindowMatchesPackage(resolvedPkg))
                if (!isTargetFocused) {
                    return@repeat
                }
                val backSent = performGlobalAction(GLOBAL_ACTION_BACK)
                if (!backSent) return@repeat
                delay(210L)
            }

            val closed = findRawFreeformWindow(resolvedPkg, targetBounds) == null
            if (closed) {
                clearFloatingTracking()
            }
            onResult(closed)
        }
    }

    fun getActiveFloatingWindowInfo(): Triple<String, String, Rect>? {
        val detected = findActiveFreeformWindow(lastFloatingPkg) ?: return null
        return Triple(detected.packageName, resolveAppLabel(detected.packageName), Rect(detected.bounds))
    }

    fun resizeFloatingWindow(
        targetPackage: String?,
        oldBounds: Rect,
        newBounds: Rect,
        onResult: (Boolean) -> Unit
    ) {
        scope.launch {
            // Allow the removed resize overlay window to finish detaching before touching the app window
            delay(130L)
            val screen = currentScreenBounds()
            val inset = dpPx(7)
            val minScreenPad = dpPx(6)
            val maxX = (screen.right - minScreenPad).toFloat().coerceAtLeast(16f)
            val maxY = (screen.bottom - minScreenPad).toFloat().coerceAtLeast(16f)
            val minX = (screen.left + minScreenPad).toFloat()
            val minY = (screen.top + dpPx(18)).toFloat()

            fun clampX(x: Float): Float = x.coerceIn(minX, maxX)
            fun clampY(y: Float): Float = y.coerceIn(minY, maxY)

            val initialWin = findRawFreeformWindow(targetPackage, oldBounds)
            val resolvedPkg = initialWin?.let { runCatching { it.root?.packageName?.toString() }.getOrNull() } ?: targetPackage
            var currentBounds = initialWin?.let { Rect().also { r -> it.getBoundsInScreen(r) } } ?: Rect(oldBounds)
            val originalBounds = Rect(currentBounds)

            val targetW = newBounds.width().coerceAtLeast(dpPx(140))
            val targetH = newBounds.height().coerceAtLeast(dpPx(150))
            var anyChanged = false

            // Phase 1: Resize via bottom-right corner using zero-velocity dwell drag so OEM physics don't fling/snap it
            for (pass in 0 until 2) {
                val diffW = targetW - currentBounds.width()
                val diffH = targetH - currentBounds.height()
                if (abs(diffW) <= dpPx(10) && abs(diffH) <= dpPx(10)) {
                    break
                }

                val useRightCorner = pass == 0 || currentBounds.right < screen.right - dpPx(14)
                val startX: Float
                val endX: Float
                if (useRightCorner) {
                    startX = clampX((currentBounds.right - inset).toFloat())
                    endX = clampX(startX + diffW.toFloat())
                } else {
                    startX = clampX((currentBounds.left + inset).toFloat())
                    endX = clampX(startX - diffW.toFloat())
                }
                val startY = clampY((currentBounds.bottom - inset).toFloat())
                val endY = clampY(startY + diffH.toFloat())

                if (abs(endX - startX) <= dpPx(4) && abs(endY - startY) <= dpPx(4)) {
                    continue
                }

                val ok = dispatchControlledDrag(
                    startX = startX,
                    startY = startY,
                    endX = endX,
                    endY = endY,
                    holdStartMs = 95L,
                    moveMs = 420L,
                    holdEndMs = 240L
                )
                if (!ok) break

                delay(280L)
                val after = findRawFreeformWindow(resolvedPkg, newBounds)?.let {
                    Rect().also { r -> it.getBoundsInScreen(r) }
                } ?: break

                if (abs(after.width() - currentBounds.width()) > dpPx(4) ||
                    abs(after.height() - currentBounds.height()) > dpPx(4)
                ) {
                    anyChanged = true
                }
                currentBounds = after
            }

            // Phase 2: Reposition via top drag bar so the window lands exactly where the user placed the frame
            val deltaMoveX = newBounds.centerX() - currentBounds.centerX()
            val deltaMoveY = newBounds.top - currentBounds.top
            if (abs(deltaMoveX) > dpPx(14) || abs(deltaMoveY) > dpPx(14)) {
                val barStartX = clampX(currentBounds.centerX().toFloat())
                val barStartY = clampY((currentBounds.top + dpPx(12)).toFloat())
                val barEndX = clampX(barStartX + deltaMoveX.toFloat())
                val barEndY = clampY(barStartY + deltaMoveY.toFloat())

                val movedOk = dispatchControlledDrag(
                    startX = barStartX,
                    startY = barStartY,
                    endX = barEndX,
                    endY = barEndY,
                    holdStartMs = 90L,
                    moveMs = 380L,
                    holdEndMs = 240L
                )
                if (movedOk) {
                    delay(260L)
                    findRawFreeformWindow(resolvedPkg, newBounds)?.let {
                        val afterMove = Rect().also { r -> it.getBoundsInScreen(r) }
                        if (abs(afterMove.left - currentBounds.left) > dpPx(4) ||
                            abs(afterMove.top - currentBounds.top) > dpPx(4)
                        ) {
                            anyChanged = true
                        }
                        currentBounds = afterMove
                    }
                }
            }

            if (abs(currentBounds.width() - originalBounds.width()) > dpPx(5) ||
                abs(currentBounds.height() - originalBounds.height()) > dpPx(5) ||
                abs(currentBounds.left - originalBounds.left) > dpPx(6) ||
                abs(currentBounds.top - originalBounds.top) > dpPx(6)
            ) {
                anyChanged = true
            }

            if (!resolvedPkg.isNullOrBlank()) {
                lastFloatingPkg = resolvedPkg
                lastFloatingBounds = Rect(currentBounds)
                EdgeOverlayStatus.notifyFloatingWindowCue(
                    packageName = resolvedPkg,
                    label = resolveAppLabel(resolvedPkg),
                    bounds = currentBounds,
                    isSplitScreen = false
                )
            }
            onResult(anyChanged)
        }
    }

    fun isSplitScreenActiveNow(): Boolean = detectSplitScreenState() != null

    suspend fun captureScreenBitmap(): ScreenBitmapOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ScreenBitmapOutcome.Unavailable
        }
        return suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val buffer = screenshot.hardwareBuffer
                            val colorSpace = screenshot.colorSpace
                            val bitmap = try {
                                val hwBmp = Bitmap.wrapHardwareBuffer(buffer, colorSpace)
                                val soft = hwBmp?.copy(Bitmap.Config.ARGB_8888, false)
                                hwBmp?.recycle()
                                soft
                            } catch (_: Throwable) {
                                null
                            } finally {
                                runCatching { buffer.close() }
                            }
                            if (cont.isActive) {
                                if (bitmap != null) {
                                    cont.resume(ScreenBitmapOutcome.Success(bitmap))
                                } else {
                                    cont.resume(ScreenBitmapOutcome.Unavailable)
                                }
                            } else {
                                bitmap?.recycle()
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) {
                                val outcome = if (errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) {
                                    ScreenBitmapOutcome.BlockedSecureWindow
                                } else {
                                    ScreenBitmapOutcome.Unavailable
                                }
                                cont.resume(outcome)
                            }
                        }
                    }
                )
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(ScreenBitmapOutcome.Unavailable)
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume(ScreenBitmapOutcome.Unavailable)
            }
        }
    }

    fun triggerActiveCloseCue(): Boolean {
        val split = detectSplitScreenState()
        if (split != null) {
            lastSplitActive = true
            lastSplitDividerBounds = Rect(split.dividerBounds)
            EdgeOverlayStatus.notifyFloatingWindowCue(
                packageName = "split:${split.topOrLeftPkg}+${split.bottomOrRightPkg}",
                label = "Split Screen",
                bounds = split.dividerBounds,
                isSplitScreen = true,
                primaryBounds = split.primaryBounds,
                secondaryBounds = split.secondaryBounds,
                isHorizontalSplit = split.isHorizontalSplit,
                targetPaneIndex = 0
            )
            return true
        }
        val floating = findActiveFreeformWindow(lastFloatingPkg)
        if (floating != null) {
            lastFloatingPkg = floating.packageName
            lastFloatingBounds = Rect(floating.bounds)
            EdgeOverlayStatus.notifyFloatingWindowCue(
                packageName = floating.packageName,
                label = resolveAppLabel(floating.packageName),
                bounds = floating.bounds,
                isSplitScreen = false
            )
            return true
        }
        return false
    }

    fun closeSplitScreen(dividerBoundsHint: Rect?, onResult: (Boolean) -> Unit) {
        closeSplitPane(paneIndex = 0, dividerBoundsHint = dividerBoundsHint, isHorizontalSplitHint = true, onResult = onResult)
    }

    fun closeSplitPane(
        paneIndex: Int,
        dividerBoundsHint: Rect?,
        isHorizontalSplitHint: Boolean = true,
        onResult: (Boolean) -> Unit
    ) {
        scope.launch {
            delay(80L)
            val split = detectSplitScreenState()
            if (split == null && dividerBoundsHint == null) {
                clearSplitTracking()
                onResult(true)
                return@launch
            }

            if (paneIndex == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                @Suppress("DEPRECATION")
                val toggled = runCatching { performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) }.getOrDefault(false)
                if (toggled) {
                    delay(320L)
                    if (detectSplitScreenState() == null) {
                        clearSplitTracking()
                        onResult(true)
                        return@launch
                    }
                }
            }

            val screen = currentScreenBounds()
            val isHoriz = split?.isHorizontalSplit ?: (
                dividerBoundsHint?.let { it.width() >= it.height() } ?: isHorizontalSplitHint
                )
            val divRect = split?.dividerBounds?.takeIf { !it.isEmpty }
                ?: dividerBoundsHint?.takeIf { !it.isEmpty }
                ?: Rect(
                    screen.centerX() - dpPx(32),
                    screen.centerY() - dpPx(12),
                    screen.centerX() + dpPx(32),
                    screen.centerY() + dpPx(12)
                )
            val startX = if (isHoriz) {
                screen.centerX().toFloat()
            } else {
                divRect.centerX().toFloat().coerceIn(8f, (screen.right - 8).toFloat().coerceAtLeast(16f))
            }
            val startY = if (isHoriz) {
                divRect.centerY().toFloat().coerceIn(8f, (screen.bottom - 8).toFloat().coerceAtLeast(16f))
            } else {
                screen.centerY().toFloat()
            }

            val edgePad = dpPx(4).toFloat()
            val (endX, endY) = if (isHoriz) {
                when (paneIndex) {
                    1 -> startX to (screen.top + edgePad)
                    2 -> startX to (screen.bottom - edgePad)
                    else -> if (split != null && split.bottomOrRightPkg == packageName && split.topOrLeftPkg != packageName) {
                        startX to (screen.top + edgePad)
                    } else {
                        startX to (screen.bottom - edgePad)
                    }
                }
            } else {
                when (paneIndex) {
                    1 -> (screen.left + edgePad) to startY
                    2 -> (screen.right - edgePad) to startY
                    else -> if (split != null && split.bottomOrRightPkg == packageName && split.topOrLeftPkg != packageName) {
                        (screen.left + edgePad) to startY
                    } else {
                        (screen.right - edgePad) to startY
                    }
                }
            }

            val firstGestureOk = dispatchSwipeGesture(startX, startY, endX, endY, 440L)
            if (firstGestureOk) {
                delay(380L)
                if (detectSplitScreenState() == null) {
                    clearSplitTracking()
                    onResult(true)
                    return@launch
                }
                if (paneIndex != 0) {
                    dispatchSwipeGesture(startX, startY, endX, endY, 520L)
                    delay(380L)
                    if (detectSplitScreenState() == null) {
                        clearSplitTracking()
                        onResult(true)
                        return@launch
                    }
                }
                val altEndX = if (isHoriz) startX else if (endX > screen.centerX()) (screen.left + edgePad) else (screen.right - edgePad)
                val altEndY = if (isHoriz) (if (endY > screen.centerY()) (screen.top + edgePad) else (screen.bottom - edgePad)) else startY
                if (paneIndex == 0 && (altEndX != endX || altEndY != endY)) {
                    dispatchSwipeGesture(startX, startY, altEndX, altEndY, 440L)
                    delay(380L)
                }
            }

            if (detectSplitScreenState() != null && paneIndex != 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                @Suppress("DEPRECATION")
                val toggled = runCatching { performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) }.getOrDefault(false)
                if (toggled) {
                    delay(320L)
                }
            }

            val closed = detectSplitScreenState() == null
            if (closed) {
                clearSplitTracking()
            }
            onResult(closed)
        }
    }

    private suspend fun dispatchControlledDrag(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        holdStartMs: Long = 90L,
        moveMs: Long = 420L,
        holdEndMs: Long = 240L
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return dispatchSwipeGesture(startX, startY, endX, endY, moveMs + holdStartMs + holdEndMs)
        }
        val grabOk = dispatchStrokeSegment(
            stroke = GestureDescription.StrokeDescription(
                Path().apply {
                    moveTo(startX, startY)
                    lineTo(startX + 0.5f, startY + 0.5f)
                },
                0L,
                holdStartMs,
                true
            )
        ) ?: return false

        val movedOk = dispatchStrokeSegment(
            stroke = grabOk.continueStroke(
                Path().apply {
                    moveTo(startX + 0.5f, startY + 0.5f)
                    lineTo(endX, endY)
                },
                0L,
                moveMs,
                true
            )
        ) ?: return false

        val heldEnd = dispatchStrokeSegment(
            stroke = movedOk.continueStroke(
                Path().apply {
                    moveTo(endX, endY)
                    lineTo(endX, endY)
                },
                0L,
                holdEndMs,
                false
            )
        )
        return heldEnd != null
    }

    private suspend fun dispatchStrokeSegment(
        stroke: GestureDescription.StrokeDescription
    ): GestureDescription.StrokeDescription? = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            if (cont.isActive) cont.resume(null)
            return@suspendCancellableCoroutine
        }
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val dispatched = runCatching {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(stroke)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(null)
                }
            }, null)
        }.getOrDefault(false)
        if (!dispatched && cont.isActive) {
            cont.resume(null)
        }
    }

    private suspend fun dispatchSwipeGesture(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long
    ): Boolean = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            if (cont.isActive) cont.resume(false)
            return@suspendCancellableCoroutine
        }
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        val dispatched = runCatching {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }, null)
        }.getOrDefault(false)
        if (!dispatched && cont.isActive) {
            cont.resume(false)
        }
    }

    private fun inspectFloatingWindowState(event: AccessibilityEvent) {
        val eventType = event.eventType
        val isLongClick = eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED ||
            eventType == AccessibilityEvent.TYPE_VIEW_CONTEXT_CLICKED ||
            eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
        val isViewClick = eventType == AccessibilityEvent.TYPE_VIEW_CLICKED
        val isWindowTransition = eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val isContentUpdate = eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED

        if (!isLongClick && !isViewClick && !isWindowTransition && !isContentUpdate) return

        val now = SystemClock.elapsedRealtime()
        if (isContentUpdate && now - lastFloatingScanMs < 150L) return
        lastFloatingScanMs = now

        val splitState = detectSplitScreenState()
        if (splitState != null) {
            clearFloatingTracking()
            val moveThresh = dpPx(6).coerceAtLeast(6)
            val prevDiv = lastSplitDividerBounds
            val isEnteringSplit = !lastSplitActive
            val dividerMoved = prevDiv == null ||
                abs(splitState.dividerBounds.centerX() - prevDiv.centerX()) > moveThresh ||
                abs(splitState.dividerBounds.centerY() - prevDiv.centerY()) > moveThresh
            val isDividerTap = isViewClick && sourceNearRect(event, splitState.dividerBounds, dpPx(28))

            lastSplitActive = true
            lastSplitDividerBounds = Rect(splitState.dividerBounds)

            val resolvedPane = if (isLongClick) resolveTargetPaneIndex(event, splitState) else 0
            val shouldDebounceLongPress = isLongClick &&
                !isEnteringSplit &&
                !dividerMoved &&
                resolvedPane == lastLongPressPaneIndex &&
                (now - lastLongPressCueMs) < 260L

            if ((isEnteringSplit || dividerMoved || isLongClick || isDividerTap) && !shouldDebounceLongPress) {
                if (isLongClick) {
                    lastLongPressCueMs = now
                    lastLongPressPaneIndex = resolvedPane
                }
                EdgeOverlayStatus.notifyFloatingWindowCue(
                    packageName = "split:${splitState.topOrLeftPkg}+${splitState.bottomOrRightPkg}",
                    label = "Split Screen",
                    bounds = splitState.dividerBounds,
                    isSplitScreen = true,
                    primaryBounds = splitState.primaryBounds,
                    secondaryBounds = splitState.secondaryBounds,
                    isHorizontalSplit = splitState.isHorizontalSplit,
                    targetPaneIndex = if (isEnteringSplit || dividerMoved || isDividerTap) 0 else resolvedPane
                )
            }
            return
        }

        if (lastSplitActive) {
            clearSplitTracking()
            EdgeOverlayStatus.requestHideFloatingClose()
        }

        if ((isLongClick || isViewClick) && event.packageName?.toString() == packageName) return

        val detected = findActiveFreeformWindow(lastFloatingPkg)
        if (detected == null) {
            if (lastFloatingPkg != null) {
                clearFloatingTracking()
                EdgeOverlayStatus.requestHideFloatingClose()
            }
            return
        }

        val moveThresh = dpPx(4).coerceAtLeast(4)
        val prevBounds = lastFloatingBounds
        val isNewWindow = detected.packageName != lastFloatingPkg
        val boundsChanged = prevBounds == null ||
            abs(detected.bounds.left - prevBounds.left) > moveThresh ||
            abs(detected.bounds.top - prevBounds.top) > moveThresh ||
            abs(detected.bounds.width() - prevBounds.width()) > moveThresh ||
            abs(detected.bounds.height() - prevBounds.height()) > moveThresh

        val eventPkg = event.packageName?.toString()
        val isLongPressOnFloating = isLongClick &&
            (eventPkg == detected.packageName || sourceIntersectsBounds(event, detected.bounds))
        val isTopBarTapOnFloating = isViewClick &&
            sourceInTopStrip(event, detected.bounds, dpPx(44))

        lastFloatingPkg = detected.packageName
        lastFloatingBounds = Rect(detected.bounds)

        val shouldDebounceFloatingLongPress = isLongPressOnFloating &&
            !isNewWindow &&
            !boundsChanged &&
            (now - lastLongPressCueMs) < 260L

        if ((isNewWindow || boundsChanged || isLongPressOnFloating || isTopBarTapOnFloating) && !shouldDebounceFloatingLongPress) {
            if (isLongPressOnFloating) {
                lastLongPressCueMs = now
                lastLongPressPaneIndex = 0
            }
            val label = resolveAppLabel(detected.packageName)
            EdgeOverlayStatus.notifyFloatingWindowCue(
                packageName = detected.packageName,
                label = label,
                bounds = detected.bounds,
                isSplitScreen = false
            )
        }
    }

    private fun resolveTargetPaneIndex(event: AccessibilityEvent, split: DetectedSplitState): Int {
        val src = event.source
        if (src != null) {
            val rect = Rect().also { src.getBoundsInScreen(it) }
            if (!rect.isEmpty) {
                val cx = rect.centerX()
                val cy = rect.centerY()
                if (split.primaryBounds.contains(cx, cy)) return 1
                if (split.secondaryBounds.contains(cx, cy)) return 2
                val hitsPrimary = Rect.intersects(rect, split.primaryBounds)
                val hitsSecondary = Rect.intersects(rect, split.secondaryBounds)
                if (hitsPrimary && !hitsSecondary) return 1
                if (hitsSecondary && !hitsPrimary) return 2
            }
        }
        val pkg = event.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            if (pkg == split.topOrLeftPkg && pkg != split.bottomOrRightPkg) return 1
            if (pkg == split.bottomOrRightPkg && pkg != split.topOrLeftPkg) return 2
        }
        return 0
    }

    private fun clearFloatingTracking() {
        lastFloatingPkg = null
        lastFloatingBounds = null
    }

    private fun clearSplitTracking() {
        lastSplitActive = false
        lastSplitDividerBounds = null
    }

    private fun detectSplitScreenState(): DetectedSplitState? {
        val screen = currentScreenBounds()
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        if (windowList.isEmpty()) return null

        val minPx = dpPx(56)
        val appPanes = windowList.mapNotNull { win ->
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@mapNotNull null
            val pkg = runCatching { win.root?.packageName?.toString() }.getOrNull()
                ?: "pane_${win.id}"
            if (pkg == "com.android.systemui") return@mapNotNull null
            val rect = Rect().also { win.getBoundsInScreen(it) }
            if (rect.width() < minPx || rect.height() < minPx) return@mapNotNull null
            val isFullScreen = rect.width() >= screen.width() * 0.95f &&
                rect.height() >= screen.height() * 0.94f
            if (isFullScreen) return@mapNotNull null
            Triple(win, pkg, rect)
        }

        val dividerWin = windowList.firstOrNull {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER
        }
        if (dividerWin != null) {
            val divRect = Rect().also { dividerWin.getBoundsInScreen(it) }
            if (!divRect.isEmpty) {
                val isHorizontalSplit = divRect.width() >= divRect.height()
                val sorted = if (isHorizontalSplit) {
                    appPanes.sortedBy { it.third.top }
                } else {
                    appPanes.sortedBy { it.third.left }
                }
                val firstPane = sorted.firstOrNull()
                val secondPane = sorted.lastOrNull()?.takeIf { sorted.size >= 2 }
                val primaryBounds = firstPane?.third ?: if (isHorizontalSplit) {
                    Rect(screen.left, screen.top, screen.right, divRect.top.coerceAtLeast(screen.top + minPx))
                } else {
                    Rect(screen.left, screen.top, divRect.left.coerceAtLeast(screen.left + minPx), screen.bottom)
                }
                val secondaryBounds = secondPane?.third ?: if (isHorizontalSplit) {
                    Rect(screen.left, divRect.bottom.coerceAtMost(screen.bottom - minPx), screen.right, screen.bottom)
                } else {
                    Rect(divRect.right.coerceAtMost(screen.right - minPx), screen.top, screen.right, screen.bottom)
                }
                val firstPkg = firstPane?.second ?: "split_first"
                val secondPkg = secondPane?.second ?: "split_second"
                return DetectedSplitState(
                    topOrLeftPkg = firstPkg,
                    bottomOrRightPkg = secondPkg,
                    dividerBounds = divRect,
                    primaryBounds = primaryBounds,
                    secondaryBounds = secondaryBounds,
                    isHorizontalSplit = isHorizontalSplit
                )
            }
        }

        if (appPanes.size < 2) return null
        val disjoinTol = dpPx(28)

        for (i in 0 until appPanes.size) {
            val (_, pkgA, rectA) = appPanes[i]
            for (j in i + 1 until appPanes.size) {
                val (_, pkgB, rectB) = appPanes[j]
                if (rectA.width() >= screen.width() * 0.72f &&
                    rectB.width() >= screen.width() * 0.72f &&
                    rectA.height() <= screen.height() * 0.93f &&
                    rectB.height() <= screen.height() * 0.93f &&
                    max(rectA.top, rectB.top) >= min(rectA.bottom, rectB.bottom) - disjoinTol
                ) {
                    val topPkg = if (rectA.top <= rectB.top) pkgA else pkgB
                    val botPkg = if (rectA.top <= rectB.top) pkgB else pkgA
                    val tRect = if (rectA.top <= rectB.top) rectA else rectB
                    val bRect = if (rectA.top <= rectB.top) rectB else rectA
                    val divTop = tRect.bottom.coerceAtMost(bRect.top)
                    val divBottom = max(tRect.bottom, bRect.top).coerceAtLeast(divTop + dpPx(14))
                    return DetectedSplitState(
                        topOrLeftPkg = topPkg,
                        bottomOrRightPkg = botPkg,
                        dividerBounds = Rect(screen.left, divTop, screen.right, divBottom),
                        primaryBounds = Rect(tRect),
                        secondaryBounds = Rect(bRect),
                        isHorizontalSplit = true
                    )
                }

                if (rectA.height() >= screen.height() * 0.72f &&
                    rectB.height() >= screen.height() * 0.72f &&
                    rectA.width() <= screen.width() * 0.93f &&
                    rectB.width() <= screen.width() * 0.93f &&
                    max(rectA.left, rectB.left) >= min(rectA.right, rectB.right) - disjoinTol
                ) {
                    val leftPkg = if (rectA.left <= rectB.left) pkgA else pkgB
                    val rightPkg = if (rectA.left <= rectB.left) pkgB else pkgA
                    val lRect = if (rectA.left <= rectB.left) rectA else rectB
                    val rRect = if (rectA.left <= rectB.left) rectB else rectA
                    val divLeft = lRect.right.coerceAtMost(rRect.left)
                    val divRight = max(lRect.right, rRect.left).coerceAtLeast(divLeft + dpPx(14))
                    return DetectedSplitState(
                        topOrLeftPkg = leftPkg,
                        bottomOrRightPkg = rightPkg,
                        dividerBounds = Rect(divLeft, screen.top, divRight, screen.bottom),
                        primaryBounds = Rect(lRect),
                        secondaryBounds = Rect(rRect),
                        isHorizontalSplit = false
                    )
                }
            }
        }
        return null
    }

    private fun sourceNearRect(event: AccessibilityEvent, target: Rect, padPx: Int): Boolean {
        val src = event.source ?: return false
        val rect = Rect().also { src.getBoundsInScreen(it) }
        if (rect.isEmpty) return false
        val expanded = Rect(
            target.left - padPx,
            target.top - padPx,
            target.right + padPx,
            target.bottom + padPx
        )
        return Rect.intersects(rect, expanded)
    }

    private fun dpPx(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun currentScreenBounds(): Rect {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            wm.currentWindowMetrics.bounds
        } else {
            Rect(0, 0, resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        }
    }

    private fun isFreeformCandidate(win: AccessibilityWindowInfo, screen: Rect): Pair<String, Rect>? {
        if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return null
        val winPkg = runCatching { win.root?.packageName?.toString() }.getOrNull()
        if (winPkg.isNullOrBlank() || winPkg == packageName || winPkg == "com.android.systemui") return null
        val bounds = Rect().also { win.getBoundsInScreen(it) }
        val minPx = dpPx(96)
        val maxW = (screen.width() * 0.95f).toInt()
        val maxH = (screen.height() * 0.92f).toInt()
        if (bounds.width() < minPx || bounds.height() < minPx) return null
        if (bounds.width() >= maxW && bounds.height() >= maxH) return null
        return winPkg to bounds
    }

    private fun findActiveFreeformWindow(preferredPackage: String? = null): DetectedFloatingWindow? {
        val screen = currentScreenBounds()
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        val candidates = windowList.mapNotNull { win ->
            val (pkg, bounds) = isFreeformCandidate(win, screen) ?: return@mapNotNull null
            Triple(win, pkg, bounds)
        }
        if (candidates.isEmpty()) return null
        val chosen = candidates.sortedWith(
            compareByDescending<Triple<AccessibilityWindowInfo, String, Rect>> { (_, pkg, _) ->
                preferredPackage != null && pkg == preferredPackage
            }.thenByDescending { (win, _, _) ->
                win.isFocused || win.isActive
            }.thenByDescending { (win, _, _) ->
                win.layer
            }
        ).first()
        return DetectedFloatingWindow(
            packageName = chosen.second,
            bounds = chosen.third,
            isFocusedOrActive = chosen.first.isFocused || chosen.first.isActive
        )
    }

    private fun findRawFreeformWindow(preferredPackage: String?, fallbackBounds: Rect?): AccessibilityWindowInfo? {
        val screen = currentScreenBounds()
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        val candidates = windowList.mapNotNull { win ->
            val (pkg, bounds) = isFreeformCandidate(win, screen) ?: return@mapNotNull null
            Triple(win, pkg, bounds)
        }
        if (candidates.isEmpty()) return null
        return candidates.sortedWith(
            compareByDescending<Triple<AccessibilityWindowInfo, String, Rect>> { (_, pkg, _) ->
                preferredPackage != null && pkg == preferredPackage
            }.thenByDescending { (_, _, bounds) ->
                fallbackBounds != null && Rect.intersects(bounds, fallbackBounds)
            }.thenByDescending { (win, _, _) ->
                win.isFocused || win.isActive
            }.thenByDescending { (win, _, _) ->
                win.layer
            }
        ).first().first
    }

    private fun anyFocusedWindowMatchesPackage(pkg: String): Boolean {
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        return windowList.any { win ->
            win.isFocused && runCatching { win.root?.packageName?.toString() }.getOrNull() == pkg
        }
    }

    private fun findWindowCloseNode(targetWin: AccessibilityWindowInfo, winBounds: Rect): AccessibilityNodeInfo? {
        val topStrip = Rect(
            winBounds.left - dpPx(12),
            winBounds.top - dpPx(28),
            winBounds.right + dpPx(12),
            winBounds.top + dpPx(64)
        )
        runCatching { targetWin.root }.getOrNull()?.let { root ->
            searchCloseNode(root, topStrip)?.let { return it }
        }
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        for (win in windowList) {
            if (win.id == targetWin.id) continue
            val root = runCatching { win.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == packageName) continue
            val wRect = Rect().also { win.getBoundsInScreen(it) }
            if (Rect.intersects(wRect, topStrip)) {
                searchCloseNode(root, topStrip)?.let { return it }
            }
        }
        return null
    }

    private fun searchCloseNode(node: AccessibilityNodeInfo?, topStrip: Rect, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 8) return null
        if (node.isVisibleToUser) {
            val viewId = node.viewIdResourceName?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val label = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val nodeRect = Rect().also { node.getBoundsInScreen(it) }
            val inTopStrip = Rect.intersects(nodeRect, topStrip)
            val idMatches = viewId.contains("close_window") ||
                viewId.contains("freeform_close") ||
                viewId.contains("caption_close") ||
                viewId.contains("mw_close") ||
                viewId.contains("window_close") ||
                (inTopStrip && (viewId.endsWith(":id/close") || viewId.endsWith("/close_btn") || viewId.contains("btn_close")))
            val labelMatches = inTopStrip && (
                desc == "close" || desc == "close window" || desc == "dismiss" || desc == "exit" ||
                    label == "close" || label == "close window"
                )
            if (idMatches || labelMatches) {
                var clickable: AccessibilityNodeInfo? = node
                repeat(3) {
                    if (clickable != null && clickable.isClickable && clickable.isEnabled) {
                        return clickable
                    }
                    clickable = clickable?.parent
                }
            }
        }
        for (i in 0 until node.childCount) {
            searchCloseNode(node.getChild(i), topStrip, depth + 1)?.let { return it }
        }
        return null
    }

    private fun sourceIntersectsBounds(event: AccessibilityEvent, bounds: Rect): Boolean {
        val src = event.source ?: return false
        val rect = Rect().also { src.getBoundsInScreen(it) }
        return !rect.isEmpty && Rect.intersects(rect, bounds)
    }

    private fun sourceInTopStrip(event: AccessibilityEvent, bounds: Rect, stripHeightPx: Int): Boolean {
        val src = event.source ?: return false
        val rect = Rect().also { src.getBoundsInScreen(it) }
        if (rect.isEmpty || !Rect.intersects(rect, bounds)) return false
        return rect.centerY() in (bounds.top - dpPx(12))..(bounds.top + stripHeightPx)
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString().ifBlank { pkg }
        }.getOrDefault(pkg)
    }

    fun pasteTextIntoActiveApp(text: String, onResult: (Boolean) -> Unit) {
        ClipboardAutoSync.setPrimaryClip(this, text)
        scope.launch {
            delay(60L)
            var pasted = performPasteOnFocusedNode(text)
            if (!pasted) {
                delay(140L)
                pasted = performPasteOnFocusedNode(text)
            }
            if (!pasted) {
                delay(220L)
                pasted = performPasteOnFocusedNode(text)
            }
            onResult(pasted)
        }
    }

    private fun performPasteOnFocusedNode(text: String): Boolean {
        val target = findTargetEditableNode() ?: return false
        runCatching { target.refresh() }
        ClipboardAutoSync.setPrimaryClip(this, text)

        if (!target.isFocused) {
            target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }
        if (target.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
            return true
        }

        val supportsSetText = target.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
        if (!supportsSetText && !target.isEditable) {
            return false
        }

        val isHintShowing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && target.isShowingHintText
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) target.hintText?.toString().orEmpty() else ""
        val rawText = target.text?.toString().orEmpty()
        val existing = if (isHintShowing || (hintText.isNotEmpty() && rawText == hintText)) "" else rawText
        val selStart = target.textSelectionStart
        val selEnd = target.textSelectionEnd

        val (updatedText, newCursor) = if (selStart in 0..existing.length && selEnd in selStart..existing.length) {
            val replaced = existing.substring(0, selStart) + text + existing.substring(selEnd)
            replaced to (selStart + text.length)
        } else if (existing.isEmpty()) {
            text to text.length
        } else {
            val joined = "$existing$text"
            joined to joined.length
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updatedText)
        }
        val setOk = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (setOk) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newCursor)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newCursor)
            }
            target.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
        }
        return setOk
    }

    private fun findTargetEditableNode(): AccessibilityNodeInfo? {
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        if (activeRoot != null && activeRoot.packageName?.toString() != packageName) {
            val focused = activeRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && isPasteable(focused)) {
                return focused
            }
            findEditableInTree(activeRoot, requireFocused = true)?.let { return it }
        }

        val windowList = runCatching { windows }.getOrNull().orEmpty()
            .sortedWith(
                compareByDescending<AccessibilityWindowInfo> { it.isFocused }
                    .thenByDescending { it.isActive }
                    .thenByDescending { it.layer }
            )
        for (win in windowList) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == packageName) continue
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && isPasteable(focused)) {
                return focused
            }
            findEditableInTree(root, requireFocused = true)?.let { return it }
        }

        val cached = lastEditableNode
        if (cached != null && runCatching { cached.refresh() }.getOrDefault(false)) {
            if (cached.packageName?.toString() != packageName && isPasteable(cached)) {
                return cached
            }
        }

        if (activeRoot != null && activeRoot.packageName?.toString() != packageName) {
            findEditableInTree(activeRoot, requireFocused = false)?.let { return it }
        }
        for (win in windowList) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == packageName) continue
            findEditableInTree(root, requireFocused = false)?.let { return it }
        }
        return null
    }

    private fun isPasteable(node: AccessibilityNodeInfo): Boolean {
        if (!node.isVisibleToUser || !node.isEnabled) return false
        return node.isEditable || node.actionList.any {
            it.id == AccessibilityNodeInfo.ACTION_PASTE || it.id == AccessibilityNodeInfo.ACTION_SET_TEXT
        }
    }

    private fun findEditableInTree(node: AccessibilityNodeInfo?, requireFocused: Boolean, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 18) return null
        if ((!requireFocused || node.isFocused) && isPasteable(node)) return node
        for (i in 0 until node.childCount) {
            findEditableInTree(node.getChild(i), requireFocused, depth + 1)?.let { return it }
        }
        return null
    }

    companion object {
        @Volatile
        var instance: ActionBubbleAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isHostingOverlay(): Boolean =
            _isConnected.value && instance != null && EdgeOverlayStatus.isAccessibilityActive.value

        fun isEnabled(context: Context): Boolean {
            if (_isConnected.value && instance != null) return true
            val enabledServices = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            }.getOrNull().orEmpty()
            if (enabledServices.isBlank()) return false
            val expected = ComponentName(context, ActionBubbleAccessibilityService::class.java)
            val splitter = TextUtils.SimpleStringSplitter(':').apply { setString(enabledServices) }
            while (splitter.hasNext()) {
                val component = ComponentName.unflattenFromString(splitter.next())
                if (component == expected) return true
            }
            return false
        }

        fun openAccessibilitySettings(context: Context) {
            val componentId = ComponentName(context, ActionBubbleAccessibilityService::class.java).flattenToString()
            val args = Bundle().apply {
                putString(":settings:fragment_args_key", componentId)
            }
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(":settings:fragment_args_key", componentId)
                putExtra(":settings:show_fragment_args", args)
            }
            Toast.makeText(
                context,
                "Open 'Downloaded apps' → 'Action Bubble' → Turn ON",
                Toast.LENGTH_LONG
            ).show()
            context.startActivity(intent)
        }
    }
}
