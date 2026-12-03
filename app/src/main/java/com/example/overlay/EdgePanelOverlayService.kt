package com.example.overlay

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.ClipboardPinEntity
import com.example.data.local.KnowledgeNoteEntity
import com.example.data.local.StudioPreferences
import com.example.data.local.StudioSettings
import com.example.split.AndroidSplitHelper
import com.example.split.FloatingLaunchResult
import com.example.split.SplitLaunchResult
import com.example.ui.navigation.Routes
import com.example.viewmodel.AllBubbleActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class EdgePanelOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var prefs: StudioPreferences
    private lateinit var db: AppDatabase

    private var currentSettings = StudioSettings()
    private var currentClips: List<ClipboardPinEntity> = emptyList()

    private var handleView: View? = null
    private var handleParams: WindowManager.LayoutParams? = null

    private var panelView: View? = null
    private var miniPadView: View? = null
    private var miniPadParams: WindowManager.LayoutParams? = null
    private var isMiniPadCollapsed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = StudioPreferences(this)
        db = AppDatabase.getInstance(this)

        startForegroundNotification()
        _isRunning.value = true

        scope.launch {
            val initial = prefs.settingsFlow.first()
            currentSettings = initial
            if (!initial.globalOverlayEnabled || !Settings.canDrawOverlays(this@EdgePanelOverlayService)) {
                stopSelf()
                return@launch
            }
            attachEdgeHandle()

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
                if (!settings.globalOverlayEnabled || !Settings.canDrawOverlays(this@EdgePanelOverlayService)) {
                    stopSelf()
                    return@collect
                }
                if (sideOrYChanged) {
                    updateHandlePosition()
                }
                if (handleStyleChanged) {
                    updateHandleAppearance()
                }
                if (panelView != null && panelVisualChanged) {
                    closeSidePanel()
                    openSidePanel()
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

    override fun onDestroy() {
        _isRunning.value = false
        removeViewSafe(panelView)
        removeViewSafe(miniPadView)
        removeViewSafe(handleView)
        panelView = null
        miniPadView = null
        handleView = null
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
                description = "Keeps the Side Edge Handle and Floating Mini-Pad active across apps"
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
            .setContentTitle("Action Bubble Edge Active")
            .setContentText("Swipe the side edge bar anytime for tools, floating apps & clips")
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun screenHeightPx(): Int = resources.displayMetrics.heightPixels

    private fun screenWidthPx(): Int = resources.displayMetrics.widthPixels

    private fun isOverlayDarkMode(): Boolean = when (currentSettings.themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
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
            val mid = Color.argb(200, ((Color.red(base) + 255) / 2), ((Color.green(base) + 255) / 2), ((Color.blue(base) + 255) / 2))
            intArrayOf(bright, mid, bright)
        }
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), Color.parseColor("#77FFFFFF"))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachEdgeHandle() {
        removeViewSafe(handleView)
        val container = FrameLayout(this)
        val pillWidthPx = dp(currentSettings.edgeHandleWidthDp.roundToInt().coerceIn(3, 10))
        val pillHeightPx = dp(currentSettings.edgeHandleHeightDp.roundToInt().coerceIn(36, 96))
        val hitHeightPx = dp((currentSettings.edgeHandleHeightDp + 14f).roundToInt().coerceAtLeast(64))

        val pill = View(this).apply {
            background = buildHandleDrawable()
        }

        val pillParams = FrameLayout.LayoutParams(pillWidthPx, pillHeightPx).apply {
            gravity = if (currentSettings.edgeSide == "LEFT") Gravity.START or Gravity.CENTER_VERTICAL else Gravity.END or Gravity.CENTER_VERTICAL
            marginStart = dp(2)
            marginEnd = dp(2)
        }
        container.addView(pill, pillParams)

        val params = WindowManager.LayoutParams(
            dp(24),
            hitHeightPx,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or if (currentSettings.edgeSide == "LEFT") Gravity.START else Gravity.END
            x = 0
            y = (currentSettings.edgeYFraction * screenHeightPx()).toInt()
                .coerceIn(dp(48), (screenHeightPx() - dp(120)).coerceAtLeast(dp(60)))
        }

        var startRawX = 0f
        var startRawY = 0f
        var startParamY = 0
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startParamY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startRawX
                    val dy = event.rawY - startRawY
                    if (abs(dy) > dp(6)) {
                        moved = true
                        params.y = (startParamY + dy.toInt()).coerceIn(
                            dp(48),
                            (screenHeightPx() - dp(120)).coerceAtLeast(dp(60))
                        )
                        runCatching { windowManager.updateViewLayout(container, params) }
                    } else if ((currentSettings.edgeSide == "LEFT" && dx > dp(18)) ||
                        (currentSettings.edgeSide == "RIGHT" && dx < -dp(18))
                    ) {
                        moved = true
                        openSidePanel()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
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
                    true
                }
                else -> false
            }
        }

        container.alpha = currentSettings.edgePanelOpacity.coerceIn(0.10f, 1f)
        handleView = container
        handleParams = params
        runCatching { windowManager.addView(container, params) }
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

    private fun openSidePanel() {
        if (panelView != null) {
            closeSidePanel()
            return
        }
        val isLeft = currentSettings.edgeSide == "LEFT"
        val isDark = isOverlayDarkMode()
        val displayMode = currentSettings.edgePanelDisplayMode
        val isCompact = displayMode == "COMPACT"
        val isIconOnly = displayMode == "ICON_ONLY"

        val rootScrim = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    closeSidePanel()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.parseColor(if (isDark) "#55020814" else "#330F172A"))
            isFocusableInTouchMode = true
            requestFocus()
            setOnClickListener { closeSidePanel() }
        }

        val card = LinearLayout(this).apply {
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
            openSidePanel()
        }

        // Header Row
        if (isIconOnly) {
            val header = LinearLayout(this).apply {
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
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleTv = TextView(this).apply {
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

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(4)
            }
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (isIconOnly) {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }

        // Floating Mini-Pad launcher (true window over other apps)
        list.addView(
            makePanelItem(
                glyphKey = "MINI_PAD",
                label = if (isCompact) "Mini-Pad" else "Pop Floating Mini-Pad",
                badge = if (isCompact) null else "Note & Clip",
                accentHex = "#7C6BFF",
                displayMode = displayMode
            ) {
                closeSidePanel()
                openFloatingMiniPad()
            }
        )

        // Active Edge Tools
        val actions = currentSettings.bubbleActions.mapNotNull { key ->
            AllBubbleActions.firstOrNull { it.key == key }
        }
        actions.forEach { action ->
            val labelText = if (isCompact) action.shortLabel else action.label
            list.addView(
                makePanelItem(
                    glyphKey = action.key,
                    label = labelText,
                    badge = null,
                    accentHex = action.accentHex,
                    displayMode = displayMode
                ) {
                    closeSidePanel()
                    launchAppRoute(action.route)
                }
            )
        }

        // Saved Floating Apps (Freeform Pop-up Launch)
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
                        when (val res = AndroidSplitHelper.launchAppFloating(this, app.packageName, app.label, app.sizePreset)) {
                            is FloatingLaunchResult.LaunchedFloating -> showToast(res.message)
                            is FloatingLaunchResult.RequiresFreeformHint -> showToast(res.message)
                            is FloatingLaunchResult.Error -> showToast(res.message)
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

        // Saved 2-App Split Pairs
        if (currentSettings.splitPairs.isNotEmpty()) {
            if (!isIconOnly) {
                list.addView(makeSectionLabel(if (isCompact) "SPLIT" else "2-APP SPLIT PAIRS", "#FFB347"))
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
                                this,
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

        // Pinned Clips 1-Tap Copy
        val pinned = currentClips.filter { it.isPinned }.take(3)
        if (pinned.isNotEmpty()) {
            if (!isIconOnly) {
                list.addView(makeSectionLabel(if (isCompact) "CLIPS" else "PINNED CLIPS (1-TAP COPY)", "#00E5C3"))
            }
            pinned.forEach { clip ->
                list.addView(
                    makePanelItem(
                        glyphKey = "CLIPBOARD",
                        label = clip.label,
                        badge = if (isCompact) null else "Copy",
                        accentHex = "#00E5C3",
                        displayMode = displayMode,
                        monogramBadgeKind = "CLIP"
                    ) {
                        copyText(clip.content, "Copied: ${clip.label}")
                        closeSidePanel()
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
            overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        panelView = rootScrim
        runCatching { windowManager.addView(rootScrim, panelParams) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openFloatingMiniPad() {
        if (miniPadView != null) {
            isMiniPadCollapsed = false
            rebuildMiniPad()
            return
        }
        isMiniPadCollapsed = false
        val params = WindowManager.LayoutParams(
            dp(292),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((screenWidthPx() - dp(292)) / 2).coerceAtLeast(dp(16))
            y = dp(120)
        }
        miniPadParams = params
        rebuildMiniPad()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun rebuildMiniPad() {
        val params = miniPadParams ?: return
        removeViewSafe(miniPadView)

        val isDark = isOverlayDarkMode()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (isDark) intArrayOf(Color.parseColor("#EC13263E"), Color.parseColor("#F20A1424"))
                else intArrayOf(Color.parseColor("#F6FFFFFF"), Color.parseColor("#ECF1F7FF"))
            ).apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.parseColor(if (isDark) "#66FFFFFF" else "#FFFFFFFF"))
            }
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        // Draggable Title Bar
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = if (isMiniPadCollapsed) "Floating Pad" else "FLOATING MINI-PAD"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(if (isDark) "#00E5C3" else "#2196F3"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val toggleBtn = makeChipButton(if (isMiniPadCollapsed) "+" else "−", if (isDark) "#22334D" else "#E2ECF9", if (isDark) "#E2E8F0" else "#1E293B") {
            isMiniPadCollapsed = !isMiniPadCollapsed
            params.width = if (isMiniPadCollapsed) dp(164) else dp(292)
            rebuildMiniPad()
        }
        val closeBtn = makeChipButton("×", if (isDark) "#3F1D2B" else "#FFE4E9", if (isDark) "#FF5C77" else "#E11D48") {
            removeViewSafe(miniPadView)
            miniPadView = null
        }
        bar.addView(title)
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
            val noteInput = EditText(this).apply {
                hint = "Quick floating note over any app..."
                setHintTextColor(Color.parseColor(if (isDark) "#94A3B8" else "#64748B"))
                setTextColor(if (isDark) Color.WHITE else Color.parseColor("#1E293B"))
                textSize = 13f
                minLines = 2
                maxLines = 4
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (isDark) "#24FFFFFF" else "#E8F0FA"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.parseColor(if (isDark) "#38FFFFFF" else "#C8D6EA"))
                }
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }

                setOnFocusChangeListener { v, hasFocus ->
                    if (hasFocus) {
                        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                        runCatching { windowManager.updateViewLayout(container, params) }
                        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                    }
                }
                setOnClickListener {
                    params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                    runCatching { windowManager.updateViewLayout(container, params) }
                    requestFocus()
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            container.addView(noteInput)

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }

            val saveNoteBtn = Button(this).apply {
                text = "Save Note"
                textSize = 11f
                isAllCaps = false
                setTextColor(Color.parseColor("#0D1017"))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#00E5C3"))
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(6) }
                setOnClickListener {
                    val content = noteInput.text?.toString()?.trim().orEmpty()
                    if (content.isNotBlank()) {
                        scope.launch(Dispatchers.IO) {
                            db.knowledgeNoteDao().insert(
                                KnowledgeNoteEntity(
                                    title = content.lineSequence().firstOrNull()?.take(28) ?: "Floating Note",
                                    content = content,
                                    folder = "Quick Notes",
                                    tagsCsv = "floating,overlay"
                                )
                            )
                        }
                        noteInput.setText("")
                        noteInput.clearFocus()
                        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        runCatching { windowManager.updateViewLayout(container, params) }
                        showToast("Saved note offline")
                    }
                }
            }

            val clipBtn = Button(this).apply {
                text = "Pin Clipboard"
                textSize = 11f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#334155"))
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
                setOnClickListener {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this@EdgePanelOverlayService)?.toString()?.trim()
                    if (!text.isNullOrBlank()) {
                        scope.launch(Dispatchers.IO) {
                            db.clipboardPinDao().insert(
                                ClipboardPinEntity(
                                    label = text.lineSequence().firstOrNull()?.take(26) ?: "Floating Clip",
                                    content = text,
                                    category = if (text.startsWith("http")) "Link" else "Text",
                                    isPinned = true
                                )
                            )
                        }
                        showToast("Pinned clipboard snippet!")
                    } else {
                        showToast("Clipboard is empty")
                    }
                }
            }
            btnRow.addView(saveNoteBtn)
            btnRow.addView(clipBtn)
            container.addView(btnRow)

            // Quick Pinned Clips inside Floating Pad
            val topClips = currentClips.filter { it.isPinned }.take(2)
            if (topClips.isNotEmpty()) {
                container.addView(makeSectionLabel("QUICK COPY", "#38BDF8"))
                topClips.forEach { clip ->
                    container.addView(makePanelRow(clip.label, "Copy", "#38BDF8") {
                        copyText(clip.content, "Copied: ${clip.label}")
                    })
                }
            }
        }

        miniPadView = container
        runCatching { windowManager.addView(container, params) }
    }

    private fun makeChipButton(label: String, bgHex: String, textHex: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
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
        return TextView(this).apply {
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
            return FrameLayout(this).apply {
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
                    ImageView(this@EdgePanelOverlayService).apply {
                        setImageBitmap(bmp)
                        layoutParams = FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
                    }
                )
                setOnClickListener { onClick() }
            }
        }

        val iconPx = dp(if (isCompact) 15 else 18)
        return LinearLayout(this).apply {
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
                ImageView(this@EdgePanelOverlayService).apply {
                    setImageBitmap(EdgeGlyphHelper.drawGlyphBitmap(glyphKey, iconPx, iconTint))
                    layoutParams = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                        marginEnd = dp(if (isCompact) 7 else 9)
                    }
                }
            )
            addView(TextView(this@EdgePanelOverlayService).apply {
                text = label
                textSize = if (isCompact) 11.5f else 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (isDark) Color.WHITE else Color.parseColor("#1E293B"))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (!badge.isNullOrBlank()) {
                addView(TextView(this@EdgePanelOverlayService).apply {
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
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(Routes.EXTRA_TARGET_ROUTE, route)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    private fun copyText(text: String, msg: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Action Bubble Clip", text))
        showToast(msg)
    }

    private fun showToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun removeViewSafe(view: View?) {
        if (view != null) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
    }

    companion object {
        private const val CHANNEL_ID = "edge_panel_overlay"
        private const val NOTIF_ID = 4401
        const val ACTION_STOP = "com.example.action.STOP_EDGE_OVERLAY"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun startOrSync(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, EdgePanelOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, EdgePanelOverlayService::class.java))
        }
    }
}
