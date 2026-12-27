package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.example.MainActivity
import com.example.capture.QuickScreenshotHelper
import com.example.clipboard.ClipboardAutoSync
import com.example.data.local.AppDatabase
import com.example.data.local.ClipboardPinEntity
import com.example.data.local.KnowledgeNoteEntity
import com.example.data.local.StudioPreferences
import com.example.data.local.StudioSettings
import com.example.recorder.RegionOverlayMode
import com.example.recorder.ScreenRecordCropRegion
import com.example.recorder.ScreenRecordRegionOverlay
import com.example.recorder.ScreenRecordStore
import com.example.recorder.ScreenRecorderService
import com.example.split.AndroidSplitHelper
import com.example.split.FloatingLaunchResult
import com.example.split.SplitLaunchResult
import com.example.ui.navigation.Routes
import com.example.viewmodel.AllBubbleActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

object EdgeOverlayStatus {
    private val _isServiceActive = MutableStateFlow(false)
    val isServiceActive: StateFlow<Boolean> = _isServiceActive.asStateFlow()

    private val _isAccessibilityActive = MutableStateFlow(false)
    val isAccessibilityActive: StateFlow<Boolean> = _isAccessibilityActive.asStateFlow()

    private val _isAnyOverlayActive = MutableStateFlow(false)
    val isAnyOverlayActive: StateFlow<Boolean> = _isAnyOverlayActive.asStateFlow()

    private val _openMiniPadSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openMiniPadSignal: SharedFlow<Unit> = _openMiniPadSignal.asSharedFlow()

    data class FloatingWindowCue(
        val packageName: String,
        val label: String,
        val bounds: Rect?,
        val isSplitScreen: Boolean = false,
        val primaryBounds: Rect? = null,
        val secondaryBounds: Rect? = null,
        val isHorizontalSplit: Boolean = true,
        val targetPaneIndex: Int = 0,
        val triggerId: Long = System.nanoTime()
    )

    private val _floatingWindowCue = MutableSharedFlow<FloatingWindowCue>(extraBufferCapacity = 4)
    val floatingWindowCue: SharedFlow<FloatingWindowCue> = _floatingWindowCue.asSharedFlow()

    private val _hideFloatingCloseSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val hideFloatingCloseSignal: SharedFlow<Unit> = _hideFloatingCloseSignal.asSharedFlow()

    private val _isAppInMultiWindow = MutableStateFlow(false)
    val isAppInMultiWindow: StateFlow<Boolean> = _isAppInMultiWindow.asStateFlow()

    fun setServiceActive(active: Boolean) {
        _isServiceActive.value = active
        _isAnyOverlayActive.value = active || _isAccessibilityActive.value
    }

    fun setAccessibilityActive(active: Boolean) {
        _isAccessibilityActive.value = active
        _isAnyOverlayActive.value = _isServiceActive.value || active
    }

    fun setAppInMultiWindow(inMultiWindow: Boolean) {
        _isAppInMultiWindow.value = inMultiWindow
    }

    fun requestOpenMiniPad() {
        _openMiniPadSignal.tryEmit(Unit)
    }

    fun notifyFloatingWindowCue(
        packageName: String,
        label: String,
        bounds: Rect?,
        isSplitScreen: Boolean = false,
        primaryBounds: Rect? = null,
        secondaryBounds: Rect? = null,
        isHorizontalSplit: Boolean = true,
        targetPaneIndex: Int = 0
    ) {
        _floatingWindowCue.tryEmit(
            FloatingWindowCue(
                packageName = packageName,
                label = label,
                bounds = bounds?.let { Rect(it) },
                isSplitScreen = isSplitScreen,
                primaryBounds = primaryBounds?.let { Rect(it) },
                secondaryBounds = secondaryBounds?.let { Rect(it) },
                isHorizontalSplit = isHorizontalSplit,
                targetPaneIndex = targetPaneIndex
            )
        )
    }

    fun requestHideFloatingClose() {
        _hideFloatingCloseSignal.tryEmit(Unit)
    }
}

class EdgeOverlayWindowController(
    private val context: Context,
    private val windowManager: WindowManager,
    private val scope: CoroutineScope,
    private val overlayWindowType: Int,
    private val prefs: StudioPreferences,
    private val db: AppDatabase,
    private val onAttachedStateChanged: ((Boolean) -> Unit)? = null
) {
    private var currentSettings = StudioSettings()
    private var currentClips: List<ClipboardPinEntity> = emptyList()

    private var handleView: View? = null
    private var handleParams: WindowManager.LayoutParams? = null
    private var panelView: View? = null
    private var miniPadView: View? = null
    private var miniPadParams: WindowManager.LayoutParams? = null
    private var miniPadCustomWidthPx: Int? = null
    private var miniPadCustomHeightPx: Int? = null
    private var isMiniPadCollapsed = false
    private var isMiniPadCompact = false
    private val miniPadState = MiniPadSessionState()
    private var miniPadTimerJob: Job? = null
    private var miniPadTimerDisplay: TextView? = null
    private var miniPadPillTitle: TextView? = null
    private var addedToWindow = false
    private var handleAddedAtMs = 0L
    private var isDetaching = false
    private var observeJob: Job? = null
    private var miniPadSignalJob: Job? = null
    private var reattachJob: Job? = null
    private var floatingCloseView: View? = null
    private var floatingCloseParams: WindowManager.LayoutParams? = null
    private var floatingCloseView2: View? = null
    private var floatingCloseParams2: WindowManager.LayoutParams? = null
    private var floatingCloseCue: EdgeOverlayStatus.FloatingWindowCue? = null
    private var lastKnownFloatingCue: EdgeOverlayStatus.FloatingWindowCue? = null
    private var floatingCloseIsSplit: Boolean? = null
    private var floatingCloseHideJob: Job? = null
    private var floatingResizeView: View? = null
    private var floatingCueJob: Job? = null
    private var floatingHideJob: Job? = null

    val isAttached: Boolean
        get() = handleView != null && addedToWindow

    fun isHandleHealthy(): Boolean {
        val view = handleView ?: return false
        if (!addedToWindow) return false
        if (SystemClock.elapsedRealtime() - handleAddedAtMs > 1200L) {
            if (!view.isAttachedToWindow || view.windowToken == null) {
                addedToWindow = false
                return false
            }
        }
        if (view.visibility != View.VISIBLE) {
            view.visibility = View.VISIBLE
        }
        return true
    }

    fun attach(initialSettings: StudioSettings): Boolean {
        if (isHandleHealthy() && observeJob?.isActive == true) {
            return true
        }
        isDetaching = false
        currentSettings = initialSettings
        val attachedNow = attachEdgeHandle()
        startFloatingCloseObservers()
        miniPadSignalJob?.cancel()
        miniPadSignalJob = scope.launch {
            EdgeOverlayStatus.openMiniPadSignal.collect {
                if (isAttached) {
                    closeSidePanel()
                    openFloatingMiniPad()
                }
            }
        }
        observeJob?.cancel()
        observeJob = scope.launch {
            combine(
                prefs.settingsFlow,
                db.clipboardPinDao().observeAll()
            ) { settings, clips ->
                settings to clips
            }.collect { (settings, clips) ->
                val prev = currentSettings
                val prevClips = currentClips
                val sideOrYChanged = settings.edgeSide != prev.edgeSide ||
                    abs(settings.edgeYFraction - prev.edgeYFraction) > 0.01f
                val opacityChanged = abs(settings.edgePanelOpacity - prev.edgePanelOpacity) > 0.01f
                val handleStyleChanged = opacityChanged ||
                    abs(settings.edgeHandleWidthDp - prev.edgeHandleWidthDp) > 0.2f ||
                    abs(settings.edgeHandleHeightDp - prev.edgeHandleHeightDp) > 0.5f ||
                    settings.edgeHandleColorHex != prev.edgeHandleColorHex
                val panelVisualChanged = settings.edgePanelDisplayMode != prev.edgePanelDisplayMode ||
                    settings.themeMode != prev.themeMode ||
                    settings.bubbleActions != prev.bubbleActions ||
                    settings.floatingApps != prev.floatingApps ||
                    settings.splitPairs != prev.splitPairs ||
                    clips != prevClips
                currentSettings = settings
                currentClips = clips

                if (!isAttached) return@collect
                if (sideOrYChanged) {
                    updateHandlePosition()
                }
                if (handleStyleChanged) {
                    updateHandleAppearance()
                }
                if (panelView != null && panelVisualChanged) {
                    closeSidePanel()
                    openSidePanel(triggerClipboardSync = false)
                }
            }
        }
        return attachedNow
    }

    fun attachFloatingCloseObserverOnly(initialSettings: StudioSettings) {
        isDetaching = false
        currentSettings = initialSettings
        startFloatingCloseObservers()
    }

    fun detachFloatingCloseOnly() {
        floatingCueJob?.cancel()
        floatingCueJob = null
        floatingHideJob?.cancel()
        floatingHideJob = null
        hideFloatingClosePill(immediate = true)
    }

    private fun startFloatingCloseObservers() {
        floatingCueJob?.cancel()
        floatingCueJob = scope.launch {
            EdgeOverlayStatus.floatingWindowCue.collect { cue ->
                if (!isDetaching) {
                    lastKnownFloatingCue = cue
                    showOrUpdateFloatingClosePill(cue)
                }
            }
        }
        floatingHideJob?.cancel()
        floatingHideJob = scope.launch {
            EdgeOverlayStatus.hideFloatingCloseSignal.collect {
                lastKnownFloatingCue = null
                hideFloatingClosePill(immediate = false)
            }
        }
    }

    fun onConfigurationChanged() {
        if (floatingCloseView != null || floatingCloseView2 != null) {
            floatingCloseCue?.let { showOrUpdateFloatingClosePill(it) }
        }
        if (!isAttached) return
        updateHandlePosition()
        updateHandleAppearance()
        if (panelView != null) {
            closeSidePanel()
            openSidePanel(triggerClipboardSync = false)
        }
    }

    fun hasOpenPanel(): Boolean = panelView != null

    fun detach() {
        isDetaching = true
        addedToWindow = false
        handleAddedAtMs = 0L
        onAttachedStateChanged?.invoke(false)
        reattachJob?.cancel()
        reattachJob = null
        floatingCueJob?.cancel()
        floatingCueJob = null
        floatingHideJob?.cancel()
        floatingHideJob = null
        floatingCloseHideJob?.cancel()
        floatingCloseHideJob = null
        miniPadTimerJob?.cancel()
        miniPadTimerJob = null
        miniPadTimerDisplay = null
        miniPadPillTitle = null
        miniPadState.timerRunning = false
        miniPadSignalJob?.cancel()
        miniPadSignalJob = null
        observeJob?.cancel()
        observeJob = null
        removeViewSafe(floatingResizeView)
        removeViewSafe(floatingCloseView)
        removeViewSafe(floatingCloseView2)
        removeViewSafe(panelView)
        removeViewSafe(miniPadView)
        removeViewSafe(handleView)
        floatingResizeView = null
        floatingCloseView = null
        floatingCloseParams = null
        floatingCloseView2 = null
        floatingCloseParams2 = null
        floatingCloseCue = null
        lastKnownFloatingCue = null
        floatingCloseIsSplit = null
        panelView = null
        miniPadView = null
        handleView = null
        handleParams = null
        miniPadParams = null
        miniPadCustomWidthPx = null
        miniPadCustomHeightPx = null
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private fun screenHeightPx(): Int = context.resources.displayMetrics.heightPixels

    private fun screenWidthPx(): Int = context.resources.displayMetrics.widthPixels

    private fun isOverlayDarkMode(): Boolean = when (currentSettings.themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    private fun buildHandleDrawable(): GradientDrawable {
        val hex = currentSettings.edgeHandleColorHex
        val colors = if (hex == "AURORA") {
            intArrayOf(
                Color.parseColor("#E600E5C3"),
                Color.parseColor("#CCF8FAFC"),
                Color.parseColor("#E67C6BFF")
            )
        } else {
            val base = runCatching { Color.parseColor(hex) }.getOrDefault(Color.parseColor("#00E5C3"))
            val bright = Color.argb(245, Color.red(base), Color.green(base), Color.blue(base))
            val mid = Color.argb(
                200,
                (Color.red(base) + 255) / 2,
                (Color.green(base) + 255) / 2,
                (Color.blue(base) + 255) / 2
            )
            intArrayOf(bright, mid, bright)
        }
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), Color.parseColor("#77FFFFFF"))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachEdgeHandle(): Boolean {
        reattachJob?.cancel()
        reattachJob = null
        val oldHandle = handleView
        handleView = null
        handleParams = null
        addedToWindow = false
        handleAddedAtMs = 0L
        removeViewSafe(oldHandle)
        val container = FrameLayout(context)
        val pillWidthPx = dp(currentSettings.edgeHandleWidthDp.roundToInt().coerceIn(3, 10))
        val pillHeightPx = dp(currentSettings.edgeHandleHeightDp.roundToInt().coerceIn(36, 96))
        val hitHeightPx = dp((currentSettings.edgeHandleHeightDp + 14f).roundToInt().coerceAtLeast(64))

        val pill = View(context).apply {
            background = buildHandleDrawable()
        }

        val pillParams = FrameLayout.LayoutParams(pillWidthPx, pillHeightPx).apply {
            gravity = if (currentSettings.edgeSide == "LEFT") Gravity.START or Gravity.CENTER_VERTICAL else Gravity.END or Gravity.CENTER_VERTICAL
            marginStart = dp(2)
            marginEnd = dp(2)
        }
        container.addView(pill, pillParams)

        val params = WindowManager.LayoutParams(
            dp(26),
            hitHeightPx,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            gravity = Gravity.TOP or if (currentSettings.edgeSide == "LEFT") Gravity.START else Gravity.END
            x = 0
            y = (currentSettings.edgeYFraction * screenHeightPx()).toInt()
                .coerceIn(dp(48), (screenHeightPx() - dp(120)).coerceAtLeast(dp(60)))
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            container.addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
                val w = (right - left).coerceAtLeast(1)
                val h = (bottom - top).coerceAtLeast(1)
                v.systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
            }
        }

        container.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (v === handleView) {
                    addedToWindow = true
                    onAttachedStateChanged?.invoke(true)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (!isDetaching && v === handleView && currentSettings.globalOverlayEnabled) {
                    addedToWindow = false
                    onAttachedStateChanged?.invoke(false)
                    reattachJob?.cancel()
                    reattachJob = scope.launch {
                        delay(300L)
                        if (!isDetaching && !addedToWindow && currentSettings.globalOverlayEnabled) {
                            attachEdgeHandle()
                        }
                    }
                }
            }
        })

        var startRawX = 0f
        var startRawY = 0f
        var startParamY = 0
        var moved = false
        var longPressed = false
        var longPressJob: Job? = null

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startParamY = params.y
                    moved = false
                    longPressed = false
                    longPressJob?.cancel()
                    longPressJob = scope.launch {
                        delay(420L)
                        if (!moved) {
                            longPressed = true
                            vibrateLight()
                            val triggered = ActionBubbleAccessibilityService.instance?.triggerActiveCloseCue() == true
                            if (!triggered) {
                                val fallbackCue = lastKnownFloatingCue
                                if (fallbackCue != null) {
                                    showOrUpdateFloatingClosePill(fallbackCue.copy(targetPaneIndex = 0))
                                } else if (EdgeOverlayStatus.isAppInMultiWindow.value) {
                                    showOrUpdateFloatingClosePill(
                                        EdgeOverlayStatus.FloatingWindowCue(
                                            packageName = "split:${context.packageName}",
                                            label = "Split Screen",
                                            bounds = null,
                                            isSplitScreen = true
                                        )
                                    )
                                } else {
                                    openSidePanel()
                                }
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startRawX
                    val dy = event.rawY - startRawY
                    if (abs(dy) > dp(6)) {
                        moved = true
                        longPressJob?.cancel()
                        params.y = (startParamY + dy.toInt()).coerceIn(
                            dp(48),
                            (screenHeightPx() - dp(120)).coerceAtLeast(dp(60))
                        )
                        runCatching { windowManager.updateViewLayout(container, params) }
                    } else if ((currentSettings.edgeSide == "LEFT" && dx > dp(18)) ||
                        (currentSettings.edgeSide == "RIGHT" && dx < -dp(18))
                    ) {
                        moved = true
                        longPressJob?.cancel()
                        openSidePanel()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPressJob?.cancel()
                    if (event.actionMasked == MotionEvent.ACTION_UP && !longPressed) {
                        val dx = event.rawX - startRawX
                        val dy = event.rawY - startRawY
                        if (!moved && abs(dx) < dp(12) && abs(dy) < dp(12)) {
                            openSidePanel()
                        } else if (abs(dy) > dp(6)) {
                            val frac = (params.y.toFloat() / screenHeightPx().coerceAtLeast(1)).coerceIn(0.12f, 0.82f)
                            scope.launch {
                                prefs.setEdgePosition(currentSettings.edgeSide, frac)
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }

        container.alpha = currentSettings.edgePanelOpacity.coerceIn(0.10f, 1f)
        val addResult = runCatching { windowManager.addView(container, params) }
        if (addResult.isSuccess) {
            handleView = container
            handleParams = params
            addedToWindow = true
            handleAddedAtMs = SystemClock.elapsedRealtime()
            onAttachedStateChanged?.invoke(true)
            return true
        }
        handleView = null
        handleParams = null
        addedToWindow = false
        handleAddedAtMs = 0L
        onAttachedStateChanged?.invoke(false)
        reattachJob?.cancel()
        reattachJob = scope.launch {
            delay(650L)
            if (!isDetaching && !addedToWindow && currentSettings.globalOverlayEnabled) {
                attachEdgeHandle()
            }
        }
        return false
    }

    private fun updateHandleAppearance() {
        val hv = handleView as? FrameLayout ?: return
        val hp = handleParams ?: return
        hv.alpha = currentSettings.edgePanelOpacity.coerceIn(0.10f, 1f)
        val pillWidthPx = dp(currentSettings.edgeHandleWidthDp.roundToInt().coerceIn(3, 10))
        val pillHeightPx = dp(currentSettings.edgeHandleHeightDp.roundToInt().coerceIn(36, 96))
        hp.height = dp((currentSettings.edgeHandleHeightDp + 14f).roundToInt().coerceAtLeast(64))
        if (hv.childCount > 0) {
            val pill = hv.getChildAt(0)
            pill.background = buildHandleDrawable()
            val lp = pill.layoutParams as FrameLayout.LayoutParams
            lp.width = pillWidthPx
            lp.height = pillHeightPx
            pill.layoutParams = lp
        }
        runCatching { windowManager.updateViewLayout(hv, hp) }
    }

    private fun updateHandlePosition() {
        val hv = handleView as? FrameLayout ?: return
        val hp = handleParams ?: return
        val isLeft = currentSettings.edgeSide == "LEFT"
        hp.gravity = Gravity.TOP or if (isLeft) Gravity.START else Gravity.END
        hp.y = (currentSettings.edgeYFraction * screenHeightPx()).toInt()
            .coerceIn(dp(48), (screenHeightPx() - dp(120)).coerceAtLeast(dp(60)))
        if (hv.childCount > 0) {
            val pill = hv.getChildAt(0)
            val lp = pill.layoutParams as FrameLayout.LayoutParams
            lp.gravity = if (isLeft) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.END or Gravity.CENTER_VERTICAL
            pill.layoutParams = lp
        }
        runCatching { windowManager.updateViewLayout(hv, hp) }
    }

    private fun closeSidePanel() {
        removeViewSafe(panelView)
        panelView = null
    }

    private fun openSidePanel(triggerClipboardSync: Boolean = true) {
        if (panelView != null) {
            closeSidePanel()
            return
        }
        val isLeft = currentSettings.edgeSide == "LEFT"
        val isDark = isOverlayDarkMode()
        val displayMode = currentSettings.edgePanelDisplayMode
        val isCompact = displayMode == "COMPACT"
        val isIconOnly = displayMode == "ICON_ONLY"

        val rootScrim = object : FrameLayout(context) {
            private var didSyncOnFocus = false

            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (hasWindowFocus && triggerClipboardSync && !didSyncOnFocus) {
                    didSyncOnFocus = true
                    ClipboardAutoSync.syncAsync(context)
                }
            }

            override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
                if (event?.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    closeSidePanel()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusableInTouchMode = true
            setBackgroundColor(Color.parseColor(if (isDark) "#55020814" else "#330F172A"))
            setOnClickListener { closeSidePanel() }
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (isDark) intArrayOf(Color.parseColor("#EE13263E"), Color.parseColor("#F50A1424"))
                else intArrayOf(Color.parseColor("#F5FFFFFF"), Color.parseColor("#EBF0F6FE"))
            ).apply {
                cornerRadius = dp(if (isIconOnly) 22 else 26).toFloat()
                setStroke(dp(1), Color.parseColor(if (isDark) "#59FFFFFF" else "#FFFFFFFF"))
            }
            val pad = if (isIconOnly) dp(8) else dp(11)
            setPadding(pad, pad, pad, pad)
            isClickable = true
        }

        val cycleModeAction = {
            val nextMode = when (displayMode) {
                "FULL" -> "COMPACT"
                "COMPACT" -> "ICON_ONLY"
                else -> "FULL"
            }
            currentSettings = currentSettings.copy(edgePanelDisplayMode = nextMode)
            scope.launch { prefs.setEdgePanelDisplayMode(nextMode) }
            closeSidePanel()
            openSidePanel(triggerClipboardSync = false)
        }

        if (isIconOnly) {
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val editBtn = makeChipButton("⚙", if (isDark) "#164E63" else "#DBEAFE", if (isDark) "#00E5C3" else "#1D4ED8") {
                closeSidePanel()
                launchAppRoute(Routes.ROUTE_BUBBLE_SETTINGS)
            }
            val closeBtn = makeChipButton("×", if (isDark) "#22334D" else "#E2ECF9", if (isDark) "#CBD5E1" else "#475569") {
                closeSidePanel()
            }
            header.addView(editBtn)
            header.addView(closeBtn)
            card.addView(header)
        } else {
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleTv = TextView(context).apply {
                text = if (isCompact) "EDGE" else "ACTION EDGE"
                textSize = if (isCompact) 10f else 11f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor(if (isDark) "#00E5C3" else "#2196F3"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val modeBtn = makeChipButton("◫", if (isDark) "#164E63" else "#DBEAFE", if (isDark) "#00E5C3" else "#1D4ED8") {
                cycleModeAction()
            }
            val flipBtn = makeChipButton("⇄", if (isDark) "#22334D" else "#E2ECF9", if (isDark) "#E2E8F0" else "#1E293B") {
                val nextSide = if (isLeft) "RIGHT" else "LEFT"
                scope.launch {
                    prefs.setEdgePosition(nextSide, currentSettings.edgeYFraction)
                }
                closeSidePanel()
            }
            val editBtn = makeChipButton("Edit", if (isDark) "#164E63" else "#DBEAFE", if (isDark) "#00E5C3" else "#1D4ED8") {
                closeSidePanel()
                launchAppRoute(Routes.ROUTE_BUBBLE_SETTINGS)
            }
            val closeBtn = makeChipButton("×", if (isDark) "#22334D" else "#E2ECF9", if (isDark) "#CBD5E1" else "#475569") { closeSidePanel() }

            header.addView(titleTv)
            header.addView(modeBtn)
            header.addView(flipBtn)
            if (!isCompact) {
                header.addView(editBtn)
            }
            header.addView(closeBtn)
            card.addView(header)
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(4)
            }
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            if (isIconOnly) {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }

        val activeAccessibility = ActionBubbleAccessibilityService.instance
        val isSplitCurrentlyActive = activeAccessibility?.isSplitScreenActiveNow() == true ||
            EdgeOverlayStatus.isAppInMultiWindow.value ||
            floatingCloseCue?.isSplitScreen == true

        if (isSplitCurrentlyActive) {
            list.addView(
                makePanelItem(
                    glyphKey = "CLOSE_SPLIT",
                    label = if (isCompact) "Exit Split" else "Close Split Screen",
                    badge = if (isCompact) null else "Exit",
                    accentHex = "#FF5C77",
                    displayMode = displayMode
                ) {
                    val splitHint = floatingCloseCue?.bounds
                    closeSidePanel()
                    hideFloatingClosePill(immediate = true)
                    val acc = ActionBubbleAccessibilityService.instance
                    if (acc == null) {
                        showToast("Enable Accessibility to close split screen")
                        ActionBubbleAccessibilityService.openAccessibilitySettings(context)
                    } else {
                        acc.closeSplitScreen(splitHint) { closed ->
                            if (!closed) {
                                showToast("Drag split bar to edge")
                            }
                        }
                    }
                }
            )
        } else {
            val activeFloating = activeAccessibility?.getActiveFloatingWindowInfo()
                ?: floatingCloseCue?.takeIf { !it.isSplitScreen }?.let { c ->
                    Triple(c.packageName, c.label, c.bounds ?: Rect())
                }
            if (activeFloating != null) {
                val (floatPkg, floatLabel, floatBounds) = activeFloating
                list.addView(
                    makePanelItem(
                        glyphKey = "FLOAT_APP",
                        label = if (isCompact) "Resize" else "Resize $floatLabel",
                        badge = if (isCompact) null else "Size",
                        accentHex = "#38BDF8",
                        displayMode = displayMode
                    ) {
                        closeSidePanel()
                        hideFloatingClosePill(immediate = true)
                        openFloatingResizeOverlay(
                            floatPkg,
                            floatLabel,
                            floatBounds.takeIf { !it.isEmpty }
                        )
                    }
                )
                list.addView(
                    makePanelItem(
                        glyphKey = "CLOSE_SPLIT",
                        label = if (isCompact) "Close Float" else "Close $floatLabel",
                        badge = if (isCompact) null else "Close",
                        accentHex = "#FF5C77",
                        displayMode = displayMode
                    ) {
                        closeSidePanel()
                        hideFloatingClosePill(immediate = true)
                        val acc = ActionBubbleAccessibilityService.instance
                        if (acc == null) {
                            showToast("Enable Accessibility to close")
                            ActionBubbleAccessibilityService.openAccessibilitySettings(context)
                        } else {
                            acc.closeFloatingWindow(floatPkg, floatBounds.takeIf { !it.isEmpty }) { closed ->
                                if (!closed) {
                                    showToast("Swipe bottom bar up to close")
                                }
                            }
                        }
                    }
                )
            }
        }

        list.addView(
            makePanelItem(
                glyphKey = "MINI_PAD",
                label = if (isCompact) "Mini-Pad" else "Floating Mini-Pad",
                badge = null,
                accentHex = "#7C6BFF",
                displayMode = displayMode
            ) {
                closeSidePanel()
                openFloatingMiniPad()
            }
        )

        fun triggerScreenRecordFromEdge() {
            closeSidePanel()
            if (ScreenRecordStore.state.value.isRecording) {
                ScreenRecorderService.stopRecording(context)
            } else {
                val opened = ScreenRecordRegionOverlay.openSelectorOverlay(
                    context = context,
                    mode = RegionOverlayMode.RECORD
                ) {
                    launchAppRoute(Routes.ROUTE_SCREEN_RECORDER)
                }
                if (!opened) {
                    launchAppRoute(Routes.ROUTE_SCREEN_RECORDER)
                }
            }
        }

        fun triggerScreenshotFromEdge(areaSelect: Boolean) {
            closeSidePanel()
            if (areaSelect) {
                val opened = ScreenRecordRegionOverlay.openSelectorOverlay(
                    context = context,
                    mode = RegionOverlayMode.SCREENSHOT
                ) {
                    launchAppRoute(Routes.ROUTE_VISUAL_MEMORY)
                }
                if (!opened) {
                    showToast("Enable Overlay or Accessibility for Area Shot")
                    launchAppRoute(Routes.ROUTE_VISUAL_MEMORY)
                }
            } else {
                QuickScreenshotHelper.captureScreen(
                    context = context.applicationContext,
                    cropRegion = ScreenRecordCropRegion.FULL_SCREEN
                )
            }
        }

        val actions = currentSettings.bubbleActions.mapNotNull { key ->
            AllBubbleActions.firstOrNull { it.key == key }
        }
        val hasScreenRecordInActions = actions.any { it.key == "SCREEN_RECORD" }
        val isRecActive = ScreenRecordStore.state.value.isRecording

        if (!hasScreenRecordInActions) {
            list.addView(
                makePanelItem(
                    glyphKey = "SCREEN_RECORD",
                    label = when {
                        isRecActive -> if (isCompact) "Stop Rec" else "Stop Screen Record"
                        isCompact -> "Record"
                        else -> "Screen Record (Area)"
                    },
                    badge = if (isRecActive) "REC" else null,
                    accentHex = "#F43F5E",
                    displayMode = displayMode
                ) {
                    triggerScreenRecordFromEdge()
                }
            )
        }

        actions.forEach { action ->
            if (action.key == "SCREENSHOT") {
                val shotRow = makePanelItem(
                    glyphKey = action.key,
                    label = if (isCompact) "Shot" else "Quick Screenshot",
                    badge = null,
                    accentHex = action.accentHex,
                    displayMode = displayMode
                ) {
                    triggerScreenshotFromEdge(areaSelect = false)
                }
                if (!isIconOnly && shotRow is LinearLayout) {
                    shotRow.addView(
                        makeChipButton(
                            label = "Area",
                            bgHex = if (isDark) "#164E63" else "#CCFBF1",
                            textHex = if (isDark) "#00E5C3" else "#0F766E"
                        ) {
                            triggerScreenshotFromEdge(areaSelect = true)
                        }
                    )
                    if (!isCompact) {
                        shotRow.addView(
                            makeChipButton(
                                label = "Vault",
                                bgHex = if (isDark) "#1E293B" else "#E2E8F0",
                                textHex = if (isDark) "#CBD5E1" else "#334155"
                            ) {
                                closeSidePanel()
                                launchAppRoute(Routes.ROUTE_VISUAL_MEMORY)
                            }
                        )
                    }
                }
                list.addView(shotRow)
                if (isIconOnly) {
                    list.addView(
                        makePanelItem(
                            glyphKey = "AREA_SHOT",
                            label = "Area Shot",
                            badge = null,
                            accentHex = action.accentHex,
                            displayMode = displayMode
                        ) {
                            triggerScreenshotFromEdge(areaSelect = true)
                        }
                    )
                }
            } else {
                val labelText = if (action.key == "SCREEN_RECORD" && isRecActive) {
                    if (isCompact) "Stop Rec" else "Stop Screen Record"
                } else if (isCompact) {
                    action.shortLabel
                } else {
                    action.label
                }
                list.addView(
                    makePanelItem(
                        glyphKey = action.key,
                        label = labelText,
                        badge = if (action.key == "SCREEN_RECORD" && isRecActive) "REC" else null,
                        accentHex = action.accentHex,
                        displayMode = displayMode
                    ) {
                        if (action.key == "SCREEN_RECORD") {
                            triggerScreenRecordFromEdge()
                        } else {
                            closeSidePanel()
                            launchAppRoute(action.route)
                        }
                    }
                )
            }
        }

        if (currentSettings.floatingApps.isNotEmpty()) {
            if (!isIconOnly) {
                list.addView(makeSectionLabel(if (isCompact) "FLOAT" else "FLOATING APPS", "#38BDF8"))
            }
            currentSettings.floatingApps.take(5).forEach { app ->
                list.addView(
                    makePanelItem(
                        glyphKey = "FLOAT_APP",
                        label = app.label,
                        badge = if (isCompact) null else "Float",
                        accentHex = "#38BDF8",
                        displayMode = displayMode,
                        monogramBadgeKind = "FLOAT"
                    ) {
                        closeSidePanel()
                        if (app.packageName == context.packageName) {
                            openFloatingMiniPad()
                        } else {
                            when (val res = AndroidSplitHelper.launchAppFloating(context, app.packageName, app.label, app.sizePreset)) {
                                is FloatingLaunchResult.LaunchedFloating -> showToast(res.message)
                                is FloatingLaunchResult.RequiresFreeformHint -> showToast(res.message)
                                is FloatingLaunchResult.Error -> showToast(res.message)
                            }
                        }
                    }
                )
            }
        } else if (!isIconOnly) {
            list.addView(
                makePanelItem(
                    glyphKey = "FLOAT_APP",
                    label = if (isCompact) "+ Float" else "+ Add Floating Apps",
                    badge = null,
                    accentHex = "#38BDF8",
                    displayMode = displayMode
                ) {
                    closeSidePanel()
                    launchAppRoute(Routes.ROUTE_SCREEN_SPLIT)
                }
            )
        }

        if (currentSettings.splitPairs.isNotEmpty()) {
            if (!isIconOnly) {
                list.addView(makeSectionLabel(if (isCompact) "SPLIT" else "SPLIT PAIRS", "#FFB347"))
            }
            currentSettings.splitPairs.take(3).forEach { pair ->
                list.addView(
                    makePanelItem(
                        glyphKey = "SCREEN_SPLIT",
                        label = pair.name,
                        badge = if (isCompact) null else "Split",
                        accentHex = "#FFB347",
                        displayMode = displayMode,
                        monogramBadgeKind = "SPLIT"
                    ) {
                        closeSidePanel()
                        when (
                            val res = AndroidSplitHelper.launchTwoAppsInSplit(
                                context,
                                pair.primaryPackage,
                                pair.primaryLabel,
                                pair.secondaryPackage,
                                pair.secondaryLabel
                            )
                        ) {
                            is SplitLaunchResult.LaunchedAdjacent -> showToast(res.message)
                            is SplitLaunchResult.RequiresSystemSplitHint -> showToast(res.message)
                            is SplitLaunchResult.Error -> showToast(res.message)
                        }
                    }
                )
            }
        }

        val pinned = currentClips.filter { it.isPinned }.take(5)
        val canAutoPaste = ActionBubbleAccessibilityService.instance != null
        if (pinned.isNotEmpty()) {
            if (!isIconOnly) {
                if (canAutoPaste) {
                    list.addView(
                        makeSectionLabel(
                            "CLIPS",
                            "#00E5C3"
                        )
                    )
                } else {
                    val clipsHeader = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(4), dp(8), dp(2), dp(4))
                    }
                    clipsHeader.addView(
                        TextView(context).apply {
                            text = "CLIPS"
                            textSize = 10f
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(Color.parseColor("#00E5C3"))
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        }
                    )
                    clipsHeader.addView(
                        makeChipButton(
                            label = if (isCompact) "Enable" else "Enable Paste",
                            bgHex = if (isDark) "#164E63" else "#DBEAFE",
                            textHex = if (isDark) "#00E5C3" else "#1D4ED8"
                        ) {
                            closeSidePanel()
                            ActionBubbleAccessibilityService.openAccessibilitySettings(context)
                        }
                    )
                    list.addView(clipsHeader)
                }
            }
            pinned.forEach { clip ->
                list.addView(
                    makePanelItem(
                        glyphKey = "CLIPBOARD",
                        label = clip.label,
                        badge = if (isCompact) null else if (canAutoPaste) "Paste" else "Copy",
                        accentHex = "#00E5C3",
                        displayMode = displayMode,
                        monogramBadgeKind = "CLIP"
                    ) {
                        pasteOrCopyClip(clip)
                    }
                )
            }
        }

        scroll.addView(list)
        card.addView(scroll)

        val panelWidthDp = when {
            isIconOnly -> 76
            isCompact -> 184
            else -> 248
        }
        val cardLp = FrameLayout.LayoutParams(
            dp(panelWidthDp),
            (screenHeightPx() * 0.64f).toInt().coerceAtMost(dp(500))
        ).apply {
            gravity = Gravity.CENTER_VERTICAL or if (isLeft) Gravity.START else Gravity.END
            marginStart = if (isLeft) dp(10) else 0
            marginEnd = if (isLeft) 0 else dp(10)
        }
        rootScrim.addView(card, cardLp)

        val panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        panelView = rootScrim
        runCatching { windowManager.addView(rootScrim, panelParams) }
        rootScrim.post { rootScrim.requestFocus() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openFloatingMiniPad() {
        if (miniPadView != null) {
            isMiniPadCollapsed = false
            miniPadParams?.let { p ->
                p.width = (miniPadCustomWidthPx ?: if (isMiniPadCompact) dp(236) else dp(292))
                    .coerceIn(dp(196), (screenWidthPx() - dp(16)).coerceAtLeast(dp(220)))
                p.height = miniPadCustomHeightPx
                    ?.coerceIn(dp(184), (screenHeightPx() - dp(48)).coerceAtLeast(dp(220)))
                    ?: WindowManager.LayoutParams.WRAP_CONTENT
            }
            rebuildMiniPad()
            return
        }
        isMiniPadCollapsed = false
        val initialW = (miniPadCustomWidthPx ?: if (isMiniPadCompact) dp(236) else dp(292))
            .coerceIn(dp(196), (screenWidthPx() - dp(16)).coerceAtLeast(dp(220)))
        val initialH = miniPadCustomHeightPx
            ?.coerceIn(dp(184), (screenHeightPx() - dp(48)).coerceAtLeast(dp(220)))
            ?: WindowManager.LayoutParams.WRAP_CONTENT
        val params = WindowManager.LayoutParams(
            initialW,
            initialH,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((screenWidthPx() - initialW) / 2).coerceAtLeast(dp(16))
            y = dp(120)
        }
        miniPadParams = params
        rebuildMiniPad()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun rebuildMiniPad() {
        val params = miniPadParams ?: return
        removeViewSafe(miniPadView)
        miniPadTimerDisplay = null

        val isDark = isOverlayDarkMode()
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (isDark) intArrayOf(Color.parseColor("#EC13263E"), Color.parseColor("#F20A1424"))
                else intArrayOf(Color.parseColor("#F6FFFFFF"), Color.parseColor("#ECF1F7FF"))
            ).apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.parseColor(if (isDark) "#66FFFFFF" else "#FFFFFFFF"))
            }
            setPadding(dp(12), dp(10), dp(12), dp(8))
        }

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = formatMiniPadHeaderTitle()
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(if (isDark) "#00E5C3" else "#2196F3"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        miniPadPillTitle = title
        val sizeBtn = if (!isMiniPadCollapsed) {
            makeChipButton(if (isMiniPadCompact) "L" else "S", if (isDark) "#164E63" else "#DBEAFE", if (isDark) "#00E5C3" else "#1D4ED8") {
                isMiniPadCompact = !isMiniPadCompact
                val presetW = if (isMiniPadCompact) dp(236) else dp(292)
                miniPadCustomWidthPx = presetW
                miniPadCustomHeightPx = null
                params.width = presetW
                params.height = WindowManager.LayoutParams.WRAP_CONTENT
                rebuildMiniPad()
            }
        } else null
        val toggleBtn = makeChipButton(if (isMiniPadCollapsed) "+" else "−", if (isDark) "#22334D" else "#E2ECF9", if (isDark) "#E2E8F0" else "#1E293B") {
            isMiniPadCollapsed = !isMiniPadCollapsed
            if (isMiniPadCollapsed) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
            params.width = when {
                isMiniPadCollapsed -> dp(176)
                else -> (miniPadCustomWidthPx ?: if (isMiniPadCompact) dp(236) else dp(292))
                    .coerceIn(dp(196), (screenWidthPx() - dp(16)).coerceAtLeast(dp(220)))
            }
            params.height = when {
                isMiniPadCollapsed -> WindowManager.LayoutParams.WRAP_CONTENT
                else -> miniPadCustomHeightPx
                    ?.coerceIn(dp(184), (screenHeightPx() - dp(48)).coerceAtLeast(dp(220)))
                    ?: WindowManager.LayoutParams.WRAP_CONTENT
            }
            rebuildMiniPad()
        }
        val closeBtn = makeChipButton("×", if (isDark) "#3F1D2B" else "#FFE4E9", if (isDark) "#FF5C77" else "#E11D48") {
            removeViewSafe(miniPadView)
            miniPadView = null
            miniPadTimerDisplay = null
            miniPadPillTitle = null
        }
        bar.addView(title)
        if (sizeBtn != null) bar.addView(sizeBtn)
        bar.addView(toggleBtn)
        bar.addView(closeBtn)

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        bar.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (startX + (event.rawX - downRawX).toInt())
                        .coerceIn(0, (screenWidthPx() - dp(120)).coerceAtLeast(0))
                    params.y = (startY + (event.rawY - downRawY).toInt())
                        .coerceIn(dp(24), (screenHeightPx() - dp(80)).coerceAtLeast(dp(40)))
                    runCatching { windowManager.updateViewLayout(container, params) }
                    true
                }
                else -> false
            }
        }
        container.addView(bar)

        if (!isMiniPadCollapsed) {
            val hasCustomHeight = params.height > 0
            val bodyScroll = ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                layoutParams = if (hasCustomHeight) {
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                } else {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
            }
            val bodyColumn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            }

            bodyColumn.addView(
                MiniPadContentBuilder.buildTabsRow(
                    context = context,
                    state = miniPadState,
                    isDark = isDark,
                    dp = ::dp,
                    onSelectTab = {
                        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        rebuildMiniPad()
                    }
                )
            )
            when (miniPadState.activeTab) {
                MiniPadTab.NOTES -> {
                    MiniPadContentBuilder.buildNotesTab(
                        context = context,
                        container = bodyColumn,
                        windowRoot = container,
                        params = params,
                        windowManager = windowManager,
                        scope = scope,
                        state = miniPadState,
                        isDark = isDark,
                        topClips = currentClips.filter { it.isPinned }.take(3),
                        dp = ::dp,
                        onInsertNote = { entity ->
                            scope.launch(Dispatchers.IO) {
                                db.knowledgeNoteDao().insert(entity)
                            }
                        },
                        makeSectionLabel = ::makeSectionLabel,
                        makePanelRow = ::makePanelRow,
                        onToast = ::showToast
                    )
                }
                MiniPadTab.CALC -> {
                    MiniPadContentBuilder.buildCalculatorTab(
                        context = context,
                        container = bodyColumn,
                        state = miniPadState,
                        isDark = isDark,
                        isCompact = isMiniPadCompact,
                        dp = ::dp,
                        onToast = ::showToast
                    )
                }
                MiniPadTab.TIMER -> {
                    MiniPadContentBuilder.buildTimerTab(
                        context = context,
                        container = bodyColumn,
                        windowRoot = container,
                        params = params,
                        windowManager = windowManager,
                        state = miniPadState,
                        isDark = isDark,
                        isCompact = isMiniPadCompact,
                        dp = ::dp,
                        onBindTimerView = { tv -> miniPadTimerDisplay = tv },
                        onToggleTimer = ::toggleMiniPadTimer,
                        onResetTimer = ::resetMiniPadTimer,
                        onSelectDurationSeconds = { secs ->
                            miniPadTimerJob?.cancel()
                            miniPadState.timerRunning = false
                            miniPadState.timerDurationSeconds = secs
                            miniPadState.timerRemainingSeconds = secs
                            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            rebuildMiniPad()
                        },
                        onRebuildRequested = {
                            if (!miniPadState.showCustomTimerEditor) {
                                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            }
                            rebuildMiniPad()
                        },
                        onToast = ::showToast
                    )
                }
            }
            bodyScroll.addView(bodyColumn)
            container.addView(bodyScroll)

            val footerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            }
            val resizeGrip = FrameLayout(context).apply {
                contentDescription = "Resize Mini-Pad"
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(24))
                val gripView = View(context).apply {
                    background = buildResizeGripDrawable(isDark)
                    layoutParams = FrameLayout.LayoutParams(dp(16), dp(16), Gravity.BOTTOM or Gravity.END)
                }
                addView(gripView)
            }

            var resizeDownX = 0f
            var resizeDownY = 0f
            var resizeStartW = 0
            var resizeStartH = 0
            var lockBodyWeightApplied = hasCustomHeight

            resizeGrip.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        resizeDownX = event.rawX
                        resizeDownY = event.rawY
                        resizeStartW = if (params.width > 0) params.width else container.width.coerceAtLeast(dp(200))
                        resizeStartH = if (params.height > 0) params.height else container.height.coerceAtLeast(dp(200))
                        if (!lockBodyWeightApplied) {
                            lockBodyWeightApplied = true
                            bodyScroll.layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                0,
                                1f
                            )
                            params.height = resizeStartH
                        }
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val minW = dp(170)
                        val maxW = (screenWidthPx() - dp(8)).coerceAtLeast(minW)
                        val minH = dp(156)
                        val maxH = (screenHeightPx() - dp(24)).coerceAtLeast(minH)

                        val targetW = (resizeStartW + (event.rawX - resizeDownX).toInt()).coerceIn(minW, maxW)
                        val targetH = (resizeStartH + (event.rawY - resizeDownY).toInt()).coerceIn(minH, maxH)
                        val shiftedX = params.x.coerceIn(dp(4), (screenWidthPx() - dp(4) - targetW).coerceAtLeast(dp(4)))
                        val shiftedY = params.y.coerceIn(dp(16), (screenHeightPx() - dp(12) - targetH).coerceAtLeast(dp(16)))
                        if (params.width != targetW || params.height != targetH || params.x != shiftedX || params.y != shiftedY) {
                            params.width = targetW
                            params.height = targetH
                            params.x = shiftedX
                            params.y = shiftedY
                            runCatching { windowManager.updateViewLayout(container, params) }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        miniPadCustomWidthPx = params.width
                        miniPadCustomHeightPx = params.height
                        isMiniPadCompact = params.width < dp(256)
                        sizeBtn?.text = if (isMiniPadCompact) "L" else "S"
                        true
                    }
                    else -> false
                }
            }

            footerRow.addView(resizeGrip)
            container.addView(footerRow)
        }

        miniPadView = container
        runCatching { windowManager.addView(container, params) }
    }

    private fun buildResizeGripDrawable(isDark: Boolean): Drawable {
        val gripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(if (isDark) "#AA00E5C3" else "#AA1D4ED8")
            strokeWidth = dp(2).toFloat().coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        return object : Drawable() {
            override fun draw(canvas: Canvas) {
                val b = bounds
                val w = b.width().toFloat()
                val h = b.height().toFloat()
                if (w <= 2f || h <= 2f) return
                canvas.drawLine(w * 0.30f, h * 0.90f, w * 0.90f, h * 0.30f, gripPaint)
                canvas.drawLine(w * 0.62f, h * 0.90f, w * 0.90f, h * 0.62f, gripPaint)
            }

            override fun setAlpha(alpha: Int) {
                gripPaint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                gripPaint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    private fun formatMiniPadHeaderTitle(): String {
        val countdown = MiniPadCalculatorEngine.formatCountdown(miniPadState.timerRemainingSeconds)
        return when {
            isMiniPadCollapsed && miniPadState.timerRunning -> "⏱ $countdown"
            isMiniPadCollapsed -> "Floating Pad"
            miniPadState.timerRunning -> "MINI-PAD • ⏱ $countdown"
            else -> "FLOATING MINI-PAD"
        }
    }

    private fun toggleMiniPadTimer() {
        if (miniPadState.timerRunning) {
            miniPadState.timerRunning = false
            miniPadTimerJob?.cancel()
            rebuildMiniPad()
            return
        }
        if (miniPadState.timerRemainingSeconds <= 0) {
            miniPadState.timerRemainingSeconds = miniPadState.timerDurationSeconds
        }
        miniPadState.timerRunning = true
        miniPadTimerJob?.cancel()
        miniPadTimerJob = scope.launch {
            while (miniPadState.timerRunning && miniPadState.timerRemainingSeconds > 0) {
                delay(1000L)
                if (!miniPadState.timerRunning) break
                miniPadState.timerRemainingSeconds = (miniPadState.timerRemainingSeconds - 1).coerceAtLeast(0)
                val formatted = MiniPadCalculatorEngine.formatCountdown(miniPadState.timerRemainingSeconds)
                miniPadTimerDisplay?.text = formatted
                miniPadPillTitle?.text = formatMiniPadHeaderTitle()
                if (miniPadState.timerRemainingSeconds == 0) {
                    miniPadState.timerRunning = false
                    triggerTimerCompletionFeedback()
                    rebuildMiniPad()
                }
            }
        }
        rebuildMiniPad()
    }

    private fun resetMiniPadTimer() {
        miniPadTimerJob?.cancel()
        miniPadState.timerRunning = false
        miniPadState.timerRemainingSeconds = miniPadState.timerDurationSeconds
        rebuildMiniPad()
    }

    @Suppress("DEPRECATION")
    private fun vibrateLight() {
        runCatching {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(28L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    vibrator.vibrate(28L)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun triggerTimerCompletionFeedback() {
        runCatching {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(450L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    vibrator.vibrate(450L)
                }
            }
        }
        showToast("Timer complete")
    }

    private fun makeChipButton(label: String, bgHex: String, textHex: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(textHex))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(8).toFloat()
            }
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(4) }
            setOnClickListener { onClick() }
        }
    }

    private fun makeSectionLabel(textStr: String, hex: String): TextView {
        return TextView(context).apply {
            text = textStr
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(hex))
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }
    }

    private fun makePanelItem(
        glyphKey: String,
        label: String,
        badge: String?,
        accentHex: String,
        displayMode: String,
        monogramBadgeKind: String? = null,
        onClick: () -> Unit
    ): View {
        val isDark = isOverlayDarkMode()
        val accent = runCatching { Color.parseColor(accentHex) }.getOrDefault(Color.CYAN)
        val iconTint = if (isDark) accent else Color.rgb(
            (Color.red(accent) * 0.72f).roundToInt(),
            (Color.green(accent) * 0.72f).roundToInt(),
            (Color.blue(accent) * 0.72f).roundToInt()
        )
        val isCompact = displayMode == "COMPACT"
        val isIconOnly = displayMode == "ICON_ONLY"

        val bgColor = if (isDark) {
            Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent))
        } else {
            Color.argb(235, 255, 255, 255)
        }
        val strokeColor = if (isDark) {
            Color.argb(85, Color.red(accent), Color.green(accent), Color.blue(accent))
        } else {
            Color.argb(130, Color.red(accent), Color.green(accent), Color.blue(accent))
        }

        if (isIconOnly) {
            val iconPx = if (monogramBadgeKind != null) dp(30) else dp(22)
            val bmp = if (monogramBadgeKind != null) {
                EdgeGlyphHelper.drawMonogramTileBitmap(
                    monogram = EdgeGlyphHelper.monogramForLabel(label),
                    badgeKind = monogramBadgeKind,
                    sizePx = iconPx,
                    tintColor = iconTint
                )
            } else {
                EdgeGlyphHelper.drawGlyphBitmap(glyphKey, iconPx, iconTint)
            }
            return FrameLayout(context).apply {
                background = GradientDrawable().apply {
                    setColor(bgColor)
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), strokeColor)
                }
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(6)
                }
                contentDescription = label
                addView(
                    ImageView(context).apply {
                        setImageBitmap(bmp)
                        layoutParams = FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
                    }
                )
                setOnClickListener { onClick() }
            }
        }

        val iconPx = dp(if (isCompact) 15 else 18)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(if (isCompact) 11 else 14).toFloat()
                setStroke(dp(1), strokeColor)
            }
            setPadding(dp(if (isCompact) 8 else 10), dp(if (isCompact) 6 else 9), dp(if (isCompact) 8 else 10), dp(if (isCompact) 6 else 9))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(if (isCompact) 5 else 6) }

            addView(
                ImageView(context).apply {
                    setImageBitmap(EdgeGlyphHelper.drawGlyphBitmap(glyphKey, iconPx, iconTint))
                    layoutParams = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                        marginEnd = dp(if (isCompact) 7 else 9)
                    }
                }
            )
            addView(TextView(context).apply {
                text = label
                textSize = if (isCompact) 11.5f else 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isDark) Color.WHITE else Color.parseColor("#1E293B"))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (!badge.isNullOrBlank()) {
                addView(TextView(context).apply {
                    text = badge
                    textSize = 10f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(iconTint)
                    setPadding(dp(6), 0, 0, 0)
                })
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makePanelRow(label: String, badge: String?, accentHex: String, onClick: () -> Unit): View =
        makePanelItem(
            glyphKey = "CLIPBOARD",
            label = label,
            badge = badge,
            accentHex = accentHex,
            displayMode = "FULL",
            onClick = onClick
        )

    private fun launchAppRoute(route: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(Routes.EXTRA_TARGET_ROUTE, route)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        context.startActivity(intent)
    }

    private fun pasteOrCopyClip(clip: ClipboardPinEntity) {
        ClipboardAutoSync.setPrimaryClip(context, clip.content)
        closeSidePanel()
        val accessibility = ActionBubbleAccessibilityService.instance
        if (accessibility != null) {
            accessibility.pasteTextIntoActiveApp(clip.content) { pasted ->
                if (pasted) {
                    showToast("Pasted: ${clip.label}")
                } else {
                    showToast("Copied — tap text box to paste")
                }
            }
        } else {
            val enabledInSettings = ActionBubbleAccessibilityService.isEnabled(context)
            showToast(
                if (enabledInSettings) "Copied — re-enable Accessibility to auto-paste"
                else "Copied — enable Accessibility for 1-tap paste"
            )
        }
    }

    private fun resolveSplitPaneRects(cue: EdgeOverlayStatus.FloatingWindowCue): Pair<Rect, Rect> {
        val screenW = screenWidthPx().coerceAtLeast(dp(240))
        val screenH = screenHeightPx().coerceAtLeast(dp(360))
        val div = cue.bounds?.takeIf { !it.isEmpty }
        val isHoriz = cue.isHorizontalSplit

        val p1 = cue.primaryBounds?.takeIf { !it.isEmpty } ?: if (isHoriz) {
            val topBottom = div?.top?.coerceIn(dp(100), screenH - dp(120)) ?: (screenH / 2)
            Rect(0, 0, screenW, topBottom)
        } else {
            val leftRight = div?.left?.coerceIn(dp(100), screenW - dp(120)) ?: (screenW / 2)
            Rect(0, 0, leftRight, screenH)
        }

        val p2 = cue.secondaryBounds?.takeIf { !it.isEmpty } ?: if (isHoriz) {
            val botTop = div?.bottom?.coerceIn(dp(100), screenH - dp(100)) ?: (screenH / 2)
            Rect(0, botTop, screenW, screenH)
        } else {
            val rightLeft = div?.right?.coerceIn(dp(100), screenW - dp(100)) ?: (screenW / 2)
            Rect(rightLeft, 0, screenW, screenH)
        }

        return p1 to p2
    }

    private fun buildCircularXBadgeView(
        contentDesc: String,
        onClick: () -> Unit
    ): FrameLayout {
        val isDark = isOverlayDarkMode()
        val circleSize = dp(34)
        val badge = FrameLayout(context).apply {
            contentDescription = contentDesc
            isClickable = true
            isFocusable = false
        }
        val circle = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(if (isDark) "#F21E293B" else "#FCFFFFFF"))
                setStroke(dp(1), Color.parseColor(if (isDark) "#AA94A3B8" else "#B8CBD5E1"))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(5).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(circleSize, circleSize, Gravity.CENTER)
        }
        val xIcon = object : View(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor(if (isDark) "#F8FAFC" else "#0F172A")
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat().coerceAtLeast(3f)
                strokeCap = Paint.Cap.ROUND
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val pad = width * 0.28f
                canvas.drawLine(pad, pad, width - pad, height - pad, paint)
                canvas.drawLine(width - pad, pad, pad, height - pad, paint)
            }
        }
        circle.addView(xIcon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        badge.addView(circle)
        badge.setOnClickListener {
            badge.isEnabled = false
            onClick()
        }
        return badge
    }

    private fun buildCircularResizeBadgeView(
        onClick: () -> Unit
    ): FrameLayout {
        val isDark = isOverlayDarkMode()
        val circleSize = dp(34)
        val badge = FrameLayout(context).apply {
            contentDescription = "Resize floating window"
            isClickable = true
            isFocusable = false
        }
        val circle = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(if (isDark) "#F2162E4D" else "#FCEFF6FF"))
                setStroke(dp(1), Color.parseColor(if (isDark) "#AA38BDF8" else "#AA3B82F6"))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(5).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(circleSize, circleSize, Gravity.CENTER)
        }
        val icon = View(context).apply {
            background = buildResizeGripDrawable(true)
            layoutParams = FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER)
        }
        circle.addView(icon)
        badge.addView(circle)
        badge.setOnClickListener {
            onClick()
        }
        return badge
    }

    private fun createCornerBadgeWindowParams(w: Int, h: Int, xPos: Int, yPos: Int): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            w,
            h,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            gravity = Gravity.TOP or Gravity.START
            x = xPos
            y = yPos
        }
    }

    private fun showOrUpdateFloatingClosePill(cue: EdgeOverlayStatus.FloatingWindowCue) {
        hideFloatingClosePill(immediate = true)
        floatingCloseCue = cue
        lastKnownFloatingCue = cue
        val isSplit = cue.isSplitScreen
        val screenW = screenWidthPx().coerceAtLeast(dp(240))
        val screenH = screenHeightPx().coerceAtLeast(dp(360))

        if (isSplit) {
            val badgeSize = dp(48)
            val (pane1Rect, pane2Rect) = resolveSplitPaneRects(cue)

            fun addSplitBadge(paneIndex: Int, paneRect: Rect, isFirstSlot: Boolean) {
                val targetX = (paneRect.right - badgeSize + dp(2))
                    .coerceIn(dp(4), (screenW - badgeSize - dp(4)).coerceAtLeast(dp(4)))
                val bottomInset = if (paneIndex == 2) dp(6) else dp(2)
                val targetY = (paneRect.bottom - badgeSize - bottomInset)
                    .coerceIn(dp(24), (screenH - badgeSize - dp(10)).coerceAtLeast(dp(24)))

                val badgeView = buildCircularXBadgeView(
                    contentDesc = if (paneIndex == 1) "Close top or left split pane" else "Close bottom or right split pane"
                ) {
                    val activeCue = floatingCloseCue ?: cue
                    val acc = ActionBubbleAccessibilityService.instance
                    if (acc == null) {
                        showToast("Enable Accessibility to close")
                        hideFloatingClosePill(immediate = true)
                        ActionBubbleAccessibilityService.openAccessibilitySettings(context)
                    } else {
                        hideFloatingClosePill(immediate = true)
                        acc.closeSplitPane(paneIndex, activeCue.bounds, activeCue.isHorizontalSplit) { closed ->
                            if (!closed) {
                                showToast("Drag split bar to edge")
                            }
                        }
                    }
                }
                val params = createCornerBadgeWindowParams(badgeSize, badgeSize, targetX, targetY)
                badgeView.alpha = 0f
                val added = runCatching { windowManager.addView(badgeView, params) }.isSuccess
                if (added) {
                    if (isFirstSlot) {
                        floatingCloseView = badgeView
                        floatingCloseParams = params
                    } else {
                        floatingCloseView2 = badgeView
                        floatingCloseParams2 = params
                    }
                    floatingCloseIsSplit = true
                    badgeView.animate().alpha(1f).setDuration(160L).start()
                }
            }

            when (cue.targetPaneIndex) {
                1 -> addSplitBadge(paneIndex = 1, paneRect = pane1Rect, isFirstSlot = true)
                2 -> addSplitBadge(paneIndex = 2, paneRect = pane2Rect, isFirstSlot = true)
                else -> {
                    addSplitBadge(paneIndex = 1, paneRect = pane1Rect, isFirstSlot = true)
                    addSplitBadge(paneIndex = 2, paneRect = pane2Rect, isFirstSlot = false)
                }
            }
        } else {
            val badgeSize = dp(48)
            val bounds = cue.bounds
            val closeX: Int
            val closeY: Int
            val resizeX: Int
            val resizeY: Int
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                closeX = (bounds.left - dp(2))
                    .coerceIn(dp(4), (screenW - badgeSize - dp(4)).coerceAtLeast(dp(4)))
                closeY = (bounds.bottom - badgeSize - dp(2))
                    .coerceIn(dp(24), (screenH - badgeSize - dp(10)).coerceAtLeast(dp(24)))
                resizeX = (bounds.right - badgeSize + dp(2))
                    .coerceIn(dp(4), (screenW - badgeSize - dp(4)).coerceAtLeast(dp(4)))
                resizeY = (bounds.bottom - badgeSize - dp(2))
                    .coerceIn(dp(24), (screenH - badgeSize - dp(10)).coerceAtLeast(dp(24)))
            } else {
                closeX = dp(12)
                closeY = ((screenH * 0.68f).toInt() - badgeSize).coerceIn(dp(24), (screenH - badgeSize - dp(10)).coerceAtLeast(dp(24)))
                resizeX = (screenW - badgeSize - dp(12)).coerceAtLeast(dp(4))
                resizeY = closeY
            }

            // Bottom-Left: Close (✕) badge
            val closeBadge = buildCircularXBadgeView(contentDesc = "Close floating window") {
                val activeCue = floatingCloseCue ?: cue
                val acc = ActionBubbleAccessibilityService.instance
                if (acc == null) {
                    showToast("Enable Accessibility to close")
                    hideFloatingClosePill(immediate = true)
                    ActionBubbleAccessibilityService.openAccessibilitySettings(context)
                } else {
                    acc.closeFloatingWindow(activeCue.packageName, activeCue.bounds) { closed ->
                        hideFloatingClosePill(immediate = true)
                        if (!closed) {
                            showToast("Swipe bottom bar up to close")
                        }
                    }
                }
            }
            val closeParams = createCornerBadgeWindowParams(badgeSize, badgeSize, closeX, closeY)
            closeBadge.alpha = 0f
            val closeAdded = runCatching { windowManager.addView(closeBadge, closeParams) }.isSuccess
            if (closeAdded) {
                floatingCloseView = closeBadge
                floatingCloseParams = closeParams
                floatingCloseIsSplit = false
                closeBadge.animate().alpha(1f).setDuration(160L).start()
            }

            // Bottom-Right: Resize (⤢) badge (kept on the opposite corner from Close)
            val resizeBadge = buildCircularResizeBadgeView {
                val activeCue = floatingCloseCue ?: cue
                hideFloatingClosePill(immediate = true)
                openFloatingResizeOverlay(activeCue.packageName, activeCue.label, activeCue.bounds)
            }
            val resizeParams = createCornerBadgeWindowParams(badgeSize, badgeSize, resizeX, resizeY)
            resizeBadge.alpha = 0f
            val resizeAdded = runCatching { windowManager.addView(resizeBadge, resizeParams) }.isSuccess
            if (resizeAdded) {
                floatingCloseView2 = resizeBadge
                floatingCloseParams2 = resizeParams
                floatingCloseIsSplit = false
                resizeBadge.animate().alpha(1f).setDuration(160L).start()
            }
        }

        val hideDelayMs = 2800L
        floatingCloseHideJob?.cancel()
        floatingCloseHideJob = scope.launch {
            delay(hideDelayMs)
            hideFloatingClosePill(immediate = false)
        }
    }

    private fun hideFloatingClosePill(immediate: Boolean) {
        floatingCloseHideJob?.cancel()
        floatingCloseHideJob = null
        val view1 = floatingCloseView
        val view2 = floatingCloseView2
        if (view1 == null && view2 == null) return
        if (immediate) {
            view1?.animate()?.cancel()
            view2?.animate()?.cancel()
            removeViewSafe(view1)
            removeViewSafe(view2)
            floatingCloseView = null
            floatingCloseParams = null
            floatingCloseView2 = null
            floatingCloseParams2 = null
            floatingCloseCue = null
            floatingCloseIsSplit = null
            return
        }
        view1?.animate()?.alpha(0f)?.setDuration(240L)?.start()
        view2?.animate()?.alpha(0f)?.setDuration(240L)?.start()
        floatingCloseHideJob = scope.launch {
            delay(250L)
            if (floatingCloseView === view1) {
                removeViewSafe(view1)
                floatingCloseView = null
                floatingCloseParams = null
            }
            if (floatingCloseView2 === view2) {
                removeViewSafe(view2)
                floatingCloseView2 = null
                floatingCloseParams2 = null
            }
            if (floatingCloseView == null && floatingCloseView2 == null) {
                floatingCloseCue = null
                floatingCloseIsSplit = null
            }
            floatingCloseHideJob = null
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openFloatingResizeOverlay(packageName: String, label: String, initialBounds: Rect?) {
        removeViewSafe(floatingResizeView)
        floatingResizeView = null

        val screenW = screenWidthPx().coerceAtLeast(dp(320))
        val screenH = screenHeightPx().coerceAtLeast(dp(480))
        val fallbackW = (screenW * 0.78f).toInt().coerceIn(dp(200), screenW - dp(24))
        val fallbackH = (screenH * 0.56f).toInt().coerceIn(dp(220), screenH - dp(80))
        val startBounds = if (initialBounds != null && initialBounds.width() > dp(90) && initialBounds.height() > dp(90)) {
            Rect(initialBounds)
        } else {
            val left = (screenW - fallbackW) / 2
            val top = (screenH - fallbackH) / 2
            Rect(left, top, left + fallbackW, top + fallbackH)
        }

        val isDark = isOverlayDarkMode()
        val minW = dp(150)
        val minH = dp(165)
        val edgePad = dp(4)
        val topPad = dp(20)
        val bottomPad = dp(10)

        val frameParams = WindowManager.LayoutParams(
            startBounds.width().coerceIn(minW, (screenW - edgePad * 2).coerceAtLeast(minW)),
            startBounds.height().coerceIn(minH, (screenH - topPad - bottomPad).coerceAtLeast(minH)),
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            gravity = Gravity.TOP or Gravity.START
            x = startBounds.left.coerceIn(edgePad, (screenW - width - edgePad).coerceAtLeast(edgePad))
            y = startBounds.top.coerceIn(topPad, (screenH - height - bottomPad).coerceAtLeast(topPad))
        }

        val frameRoot = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1800E5C3"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(2), Color.parseColor(if (isDark) "#00E5C3" else "#2196F3"))
            }
        }

        fun closeResizeOverlay() {
            removeViewSafe(floatingResizeView)
            floatingResizeView = null
        }

        val sizeLabelTv = TextView(context).apply {
            val wPct = (frameParams.width * 100f / screenW).roundToInt()
            val hPct = (frameParams.height * 100f / screenH).roundToInt()
            text = "${label.take(10)} • $wPct%×$hPct%"
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        fun updateSizeLabel() {
            val wPct = (frameParams.width * 100f / screenW).roundToInt()
            val hPct = (frameParams.height * 100f / screenH).roundToInt()
            sizeLabelTv.text = "${label.take(10)} • $wPct%×$hPct%"
        }

        // Draggable top bar to move the exact destination position anywhere on screen
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60F172A"))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(10), dp(6), dp(8), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply {
                setMargins(dp(8), dp(8), dp(8), 0)
            }
        }

        var moveDownX = 0f
        var moveDownY = 0f
        var moveInitX = 0
        var moveInitY = 0
        topBar.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    moveDownX = event.rawX
                    moveDownY = event.rawY
                    moveInitX = frameParams.x
                    moveInitY = frameParams.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxAllowedX = (screenW - frameParams.width - edgePad).coerceAtLeast(edgePad)
                    val maxAllowedY = (screenH - frameParams.height - bottomPad).coerceAtLeast(topPad)
                    frameParams.x = (moveInitX + (event.rawX - moveDownX).toInt()).coerceIn(edgePad, maxAllowedX)
                    frameParams.y = (moveInitY + (event.rawY - moveDownY).toInt()).coerceIn(topPad, maxAllowedY)
                    runCatching { windowManager.updateViewLayout(frameRoot, frameParams) }
                    true
                }
                else -> false
            }
        }

        val cancelBtn = makeChipButton("✕", "#3F1D2B", "#FF5C77") {
            closeResizeOverlay()
        }
        val applyBtn = makeChipButton("✓ Apply", "#00E5C3", "#0D1017") {
            val targetBounds = Rect(
                frameParams.x,
                frameParams.y,
                frameParams.x + frameParams.width,
                frameParams.y + frameParams.height
            )
            closeResizeOverlay()
            val acc = ActionBubbleAccessibilityService.instance
            if (acc == null) {
                showToast("Enable Accessibility to resize floating apps")
                ActionBubbleAccessibilityService.openAccessibilitySettings(context)
            } else {
                acc.resizeFloatingWindow(packageName, startBounds, targetBounds) { ok ->
                    if (!ok) {
                        showToast("Drag corner grip directly or enable Freeform")
                    }
                }
            }
        }
        topBar.addView(cancelBtn)
        topBar.addView(sizeLabelTv)
        topBar.addView(applyBtn)
        frameRoot.addView(topBar)

        // Bottom-Left anchored resize grip (keeps right edge locked!)
        val leftResizeGrip = FrameLayout(context).apply {
            contentDescription = "Resize floating window from left corner"
            layoutParams = FrameLayout.LayoutParams(dp(50), dp(50), Gravity.BOTTOM or Gravity.START)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC0F172A"))
                cornerRadius = dp(14).toFloat()
            }
            addView(View(context).apply {
                background = buildResizeGripDrawable(true)
                scaleX = -1f
                layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            })
        }

        var leftDownX = 0f
        var leftDownY = 0f
        var leftInitX = 0
        var leftInitW = 0
        var leftInitH = 0
        var leftFixedRight = 0
        leftResizeGrip.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    leftDownX = event.rawX
                    leftDownY = event.rawY
                    leftInitX = frameParams.x
                    leftInitW = frameParams.width
                    leftInitH = frameParams.height
                    leftFixedRight = frameParams.x + frameParams.width
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - leftDownX).toInt()
                    val dy = (event.rawY - leftDownY).toInt()
                    val maxLeft = (leftFixedRight - minW).coerceAtLeast(edgePad)
                    val newLeft = (leftInitX + dx).coerceIn(edgePad, maxLeft)
                    val newW = (leftFixedRight - newLeft).coerceIn(minW, (screenW - edgePad * 2).coerceAtLeast(minW))
                    val maxHFromTop = (screenH - bottomPad - frameParams.y).coerceAtLeast(minH)
                    val newH = (leftInitH + dy).coerceIn(minH, maxHFromTop)
                    frameParams.x = newLeft
                    frameParams.width = newW
                    frameParams.height = newH
                    updateSizeLabel()
                    runCatching { windowManager.updateViewLayout(frameRoot, frameParams) }
                    true
                }
                else -> false
            }
        }
        frameRoot.addView(leftResizeGrip)

        // Bottom-Right anchored resize grip (keeps left edge locked!)
        val rightResizeGrip = FrameLayout(context).apply {
            contentDescription = "Resize floating window from right corner"
            layoutParams = FrameLayout.LayoutParams(dp(50), dp(50), Gravity.BOTTOM or Gravity.END)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC0F172A"))
                cornerRadius = dp(14).toFloat()
            }
            addView(View(context).apply {
                background = buildResizeGripDrawable(true)
                layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            })
        }

        var rightDownX = 0f
        var rightDownY = 0f
        var rightInitW = 0
        var rightInitH = 0
        rightResizeGrip.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    rightDownX = event.rawX
                    rightDownY = event.rawY
                    rightInitW = frameParams.width
                    rightInitH = frameParams.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxWFromLeft = (screenW - edgePad - frameParams.x).coerceAtLeast(minW)
                    val maxHFromTop = (screenH - bottomPad - frameParams.y).coerceAtLeast(minH)
                    val newW = (rightInitW + (event.rawX - rightDownX).toInt()).coerceIn(minW, maxWFromLeft)
                    val newH = (rightInitH + (event.rawY - rightDownY).toInt()).coerceIn(minH, maxHFromTop)
                    frameParams.width = newW
                    frameParams.height = newH
                    updateSizeLabel()
                    runCatching { windowManager.updateViewLayout(frameRoot, frameParams) }
                    true
                }
                else -> false
            }
        }
        frameRoot.addView(rightResizeGrip)

        floatingResizeView = frameRoot
        val added = runCatching { windowManager.addView(frameRoot, frameParams) }.isSuccess
        if (!added) {
            floatingResizeView = null
        }
    }

    private fun showToast(msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    private fun removeViewSafe(view: View?) {
        if (view != null) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
    }
}
