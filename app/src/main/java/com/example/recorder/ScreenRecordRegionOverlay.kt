package com.example.recorder

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.capture.QuickScreenshotHelper
import com.example.overlay.ActionBubbleAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class RegionOverlayMode {
    RECORD,
    SCREENSHOT
}

object ScreenRecordRegionOverlay {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var selectorView: View? = null
    private var pillView: View? = null
    private var pillParams: WindowManager.LayoutParams? = null
    private var pillTimeText: TextView? = null
    private var pillWindowManager: WindowManager? = null
    private var selectorWindowManager: WindowManager? = null
    private var shutterView: View? = null
    private var shutterWindowManager: WindowManager? = null

    fun canShowOverlay(context: Context): Boolean =
        ActionBubbleAccessibilityService.instance != null || Settings.canDrawOverlays(context)

    private fun resolveWindowManager(context: Context): WindowManager? {
        val host = ActionBubbleAccessibilityService.instance ?: context
        return host.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    }

    private fun resolveOverlayType(context: Context): Int? {
        if (ActionBubbleAccessibilityService.instance != null) {
            return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        }
        if (Settings.canDrawOverlays(context)) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
        }
        return null
    }

    @SuppressLint("ClickableViewAccessibility")
    fun openSelectorOverlay(
        context: Context,
        mode: RegionOverlayMode = RegionOverlayMode.RECORD,
        onOpenLibrary: (() -> Unit)? = null
    ): Boolean {
        val overlayType = resolveOverlayType(context) ?: return false
        val wm = resolveWindowManager(context) ?: return false
        closeSelectorOverlay()
        hideScreenshotShutterInternal()

        val dm = context.resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(320)
        val screenH = dm.heightPixels.coerceAtLeast(480)
        val density = dm.density
        fun dp(v: Int): Int = (v * density).roundToInt()

        val currentState = ScreenRecordStore.state.value
        var currentRegion = if (currentState.useRegion) currentState.cropRegion else ScreenRecordCropRegion.DEFAULT_REGION
        var withVoice = currentState.withVoice
        var isFullScreen = if (mode == RegionOverlayMode.SCREENSHOT) false else !currentState.useRegion

        val root = FrameLayout(context)
        val controlsBar = LinearLayout(context)
        val dimText = TextView(context)
        val voicePill = TextView(context)
        val presetViews = mutableMapOf<String, TextView>()

        fun updateControlsPosition(rectPx: RectF) {
            val lp = controlsBar.layoutParams as? FrameLayout.LayoutParams ?: return
            val barH = dp(104)
            val spaceBelow = screenH - rectPx.bottom - dp(24)
            val spaceAbove = rectPx.top - dp(40)
            val targetY = when {
                isFullScreen -> (screenH - barH - dp(44)).coerceAtLeast(dp(48))
                spaceBelow >= barH -> (rectPx.bottom + dp(12)).toInt()
                spaceAbove >= barH -> (rectPx.top - barH - dp(12)).toInt()
                else -> (screenH - barH - dp(28)).coerceAtLeast(dp(48))
            }
            lp.topMargin = targetY.coerceIn(dp(36), (screenH - barH - dp(16)).coerceAtLeast(dp(40)))
            controlsBar.layoutParams = lp
        }

        fun updateReadout() {
            val activeRegion = if (isFullScreen) ScreenRecordCropRegion.FULL_SCREEN else currentRegion
            val (outW, outH) = activeRegion.computeOutputSize(screenW, screenH)
            dimText.text = if (isFullScreen) "Full Screen ($outW×$outH)" else "Area: $outW×$outH"
        }

        fun refreshVoiceUi() {
            voicePill.text = if (withVoice) "🎙 Voice On" else "🔇 Silent"
            voicePill.background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor(if (withVoice) "#44FF5C77" else "#33334155"))
                setStroke(dp(1), Color.parseColor(if (withVoice) "#FF5C77" else "#6694A3B8"))
            }
            voicePill.setTextColor(Color.parseColor(if (withVoice) "#FFE4E6" else "#CBD5E1"))
        }

        val canvasView = object : View(context) {
            private val scrimPaint = Paint().apply {
                color = Color.parseColor("#88060B16")
                style = Paint.Style.FILL
            }
            private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#00E5C3")
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
            }
            private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = dp(4).toFloat()
                strokeCap = Paint.Cap.ROUND
            }
            private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#55FFFFFF")
                style = Paint.Style.STROKE
                strokeWidth = dp(1).toFloat()
                pathEffect = DashPathEffect(floatArrayOf(dp(6).toFloat(), dp(6).toFloat()), 0f)
            }

            private var activeMode = 0 // 0=none, 1=move, 2=TL, 3=TR, 4=BL, 5=BR, 6=newRect
            private var startX = 0f
            private var startY = 0f
            private var anchorRect = RectF()
            private val minSizePx = dp(96).toFloat()

            fun currentRectPx(): RectF {
                val r = if (isFullScreen) ScreenRecordCropRegion.FULL_SCREEN else currentRegion
                return RectF(
                    r.leftFrac * width.coerceAtLeast(screenW),
                    r.topFrac * height.coerceAtLeast(screenH),
                    r.rightFrac * width.coerceAtLeast(screenW),
                    r.bottomFrac * height.coerceAtLeast(screenH)
                )
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat().coerceAtLeast(1f)
                val h = height.toFloat().coerceAtLeast(1f)
                val rect = currentRectPx()

                // Dim outside selected region
                canvas.drawRect(0f, 0f, w, rect.top, scrimPaint)
                canvas.drawRect(0f, rect.bottom, w, h, scrimPaint)
                canvas.drawRect(0f, rect.top, rect.left, rect.bottom, scrimPaint)
                canvas.drawRect(rect.right, rect.top, w, rect.bottom, scrimPaint)

                if (!isFullScreen) {
                    val thirdW = rect.width() / 3f
                    val thirdH = rect.height() / 3f
                    canvas.drawLine(rect.left + thirdW, rect.top, rect.left + thirdW, rect.bottom, guidePaint)
                    canvas.drawLine(rect.left + thirdW * 2f, rect.top, rect.left + thirdW * 2f, rect.bottom, guidePaint)
                    canvas.drawLine(rect.left, rect.top + thirdH, rect.right, rect.top + thirdH, guidePaint)
                    canvas.drawLine(rect.left, rect.top + thirdH * 2f, rect.right, rect.top + thirdH * 2f, guidePaint)
                }

                canvas.drawRect(rect, borderPaint)

                val cLen = min(dp(22).toFloat(), min(rect.width(), rect.height()) * 0.25f)
                // Top-left
                canvas.drawLine(rect.left, rect.top, rect.left + cLen, rect.top, cornerPaint)
                canvas.drawLine(rect.left, rect.top, rect.left, rect.top + cLen, cornerPaint)
                // Top-right
                canvas.drawLine(rect.right - cLen, rect.top, rect.right, rect.top, cornerPaint)
                canvas.drawLine(rect.right, rect.top, rect.right, rect.top + cLen, cornerPaint)
                // Bottom-left
                canvas.drawLine(rect.left, rect.bottom - cLen, rect.left, rect.bottom, cornerPaint)
                canvas.drawLine(rect.left, rect.bottom, rect.left + cLen, rect.bottom, cornerPaint)
                // Bottom-right
                canvas.drawLine(rect.right - cLen, rect.bottom, rect.right, rect.bottom, cornerPaint)
                canvas.drawLine(rect.right, rect.bottom - cLen, rect.right, rect.bottom, cornerPaint)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                val w = width.toFloat().coerceAtLeast(screenW.toFloat())
                val h = height.toFloat().coerceAtLeast(screenH.toFloat())
                val hitR = dp(34).toFloat()

                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = event.x
                        startY = event.y
                        anchorRect = currentRectPx()
                        if (isFullScreen) {
                            isFullScreen = false
                            anchorRect = RectF(startX - dp(90), startY - dp(70), startX + dp(90), startY + dp(70))
                            activeMode = 6
                        } else {
                            activeMode = when {
                                abs(startX - anchorRect.left) <= hitR && abs(startY - anchorRect.top) <= hitR -> 2
                                abs(startX - anchorRect.right) <= hitR && abs(startY - anchorRect.top) <= hitR -> 3
                                abs(startX - anchorRect.left) <= hitR && abs(startY - anchorRect.bottom) <= hitR -> 4
                                abs(startX - anchorRect.right) <= hitR && abs(startY - anchorRect.bottom) <= hitR -> 5
                                anchorRect.contains(startX, startY) -> 1
                                else -> 6
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.x - startX
                        val dy = event.y - startY
                        val next = RectF(anchorRect)
                        when (activeMode) {
                            1 -> {
                                val boxW = anchorRect.width()
                                val boxH = anchorRect.height()
                                val newL = (anchorRect.left + dx).coerceIn(0f, max(0f, w - boxW))
                                val newT = (anchorRect.top + dy).coerceIn(0f, max(0f, h - boxH))
                                next.set(newL, newT, newL + boxW, newT + boxH)
                            }
                            2 -> {
                                next.left = (anchorRect.left + dx).coerceIn(0f, anchorRect.right - minSizePx)
                                next.top = (anchorRect.top + dy).coerceIn(0f, anchorRect.bottom - minSizePx)
                            }
                            3 -> {
                                next.right = (anchorRect.right + dx).coerceIn(anchorRect.left + minSizePx, w)
                                next.top = (anchorRect.top + dy).coerceIn(0f, anchorRect.bottom - minSizePx)
                            }
                            4 -> {
                                next.left = (anchorRect.left + dx).coerceIn(0f, anchorRect.right - minSizePx)
                                next.bottom = (anchorRect.bottom + dy).coerceIn(anchorRect.top + minSizePx, h)
                            }
                            5 -> {
                                next.right = (anchorRect.right + dx).coerceIn(anchorRect.left + minSizePx, w)
                                next.bottom = (anchorRect.bottom + dy).coerceIn(anchorRect.top + minSizePx, h)
                            }
                            6 -> {
                                val l = min(startX, event.x).coerceIn(0f, w - minSizePx)
                                val t = min(startY, event.y).coerceIn(0f, h - minSizePx)
                                val r = max(startX, event.x).coerceIn(l + minSizePx, w)
                                val b = max(startY, event.y).coerceIn(t + minSizePx, h)
                                next.set(l, t, r, b)
                            }
                        }
                        currentRegion = ScreenRecordCropRegion(
                            leftFrac = (next.left / w).coerceIn(0f, 1f),
                            topFrac = (next.top / h).coerceIn(0f, 1f),
                            rightFrac = (next.right / w).coerceIn(0f, 1f),
                            bottomFrac = (next.bottom / h).coerceIn(0f, 1f)
                        ).clamped()
                        isFullScreen = currentRegion.isFullScreen()
                        updateReadout()
                        updateControlsPosition(next)
                        invalidate()
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        activeMode = 0
                        ScreenRecordStore.updateSettings(
                            withVoice = withVoice,
                            useRegion = !isFullScreen,
                            cropRegion = currentRegion
                        )
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }
        }

        fun applyAspectPreset(key: String) {
            if (key == "FULL") {
                isFullScreen = true
            } else {
                isFullScreen = false
                val cx = (currentRegion.leftFrac + currentRegion.rightFrac) / 2f
                val cy = (currentRegion.topFrac + currentRegion.bottomFrac) / 2f
                val (targetWFrac, targetHFrac) = when (key) {
                    "16:9" -> {
                        val wf = 0.88f
                        val hf = (wf * screenW / (16f / 9f) / screenH).coerceIn(0.18f, 0.78f)
                        wf to hf
                    }
                    "9:16" -> {
                        val hf = 0.62f
                        val wf = (hf * screenH * (9f / 16f) / screenW).coerceIn(0.24f, 0.90f)
                        wf to hf
                    }
                    "1:1" -> {
                        val side = min(screenW * 0.76f, screenH * 0.48f)
                        (side / screenW) to (side / screenH)
                    }
                    else -> 0.80f to 0.50f
                }
                val halfW = targetWFrac / 2f
                val halfH = targetHFrac / 2f
                val l = (cx - halfW).coerceIn(0.02f, 0.98f - targetWFrac)
                val t = (cy - halfH).coerceIn(0.06f, 0.94f - targetHFrac)
                currentRegion = ScreenRecordCropRegion(l, t, l + targetWFrac, t + targetHFrac).clamped()
            }
            presetViews.forEach { (k, tv) ->
                val selected = k == key
                tv.setTextColor(Color.parseColor(if (selected) "#00E5C3" else "#CBD5E1"))
                tv.background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(Color.parseColor(if (selected) "#2B00E5C3" else "#221E293B"))
                    setStroke(dp(1), Color.parseColor(if (selected) "#00E5C3" else "#33475569"))
                }
            }
            ScreenRecordStore.updateSettings(withVoice = withVoice, useRegion = !isFullScreen, cropRegion = currentRegion)
            updateReadout()
            canvasView.invalidate()
            updateControlsPosition(
                RectF(
                    currentRegion.leftFrac * screenW,
                    currentRegion.topFrac * screenH,
                    currentRegion.rightFrac * screenW,
                    currentRegion.bottomFrac * screenH
                )
            )
        }

        controlsBar.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#EE141E30"), Color.parseColor("#F40D1524"))
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#6600E5C3"))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(10).toFloat()
            }
        }

        // Row 1: Presets + Size Readout
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dimText.apply {
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#00E5C3"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        topRow.addView(dimText)

        listOf("Free" to "FREE", "16:9" to "16:9", "9:16" to "9:16", "1:1" to "1:1", "Full" to "FULL").forEach { (label, key) ->
            val chip = TextView(context).apply {
                text = label
                textSize = 10.5f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(8), dp(4), dp(8), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(4) }
                setOnClickListener { applyAspectPreset(key) }
            }
            presetViews[key] = chip
            topRow.addView(chip)
        }
        controlsBar.addView(topRow)

        // Row 2: Voice Toggle, Record CTA, Library, Cancel
        val bottomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        voicePill.apply {
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), dp(7), dp(10), dp(7))
            visibility = if (mode == RegionOverlayMode.SCREENSHOT) View.GONE else View.VISIBLE
            setOnClickListener {
                withVoice = !withVoice
                ScreenRecordStore.updateSettings(withVoice = withVoice)
                refreshVoiceUi()
            }
        }
        bottomRow.addView(voicePill)

        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        bottomRow.addView(spacer)

        if (onOpenLibrary != null) {
            val libBtn = TextView(context).apply {
                text = if (mode == RegionOverlayMode.SCREENSHOT) "Vault" else "Videos"
                textSize = 11.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#CBD5E1"))
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.parseColor("#2B334155"))
                    setStroke(dp(1), Color.parseColor("#4464748B"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    closeSelectorOverlay()
                    onOpenLibrary()
                }
            }
            bottomRow.addView(libBtn)
        }

        val cancelBtn = TextView(context).apply {
            text = "✕"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(dp(11), dp(7), dp(11), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#2B334155"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener { closeSelectorOverlay() }
        }
        bottomRow.addView(cancelBtn)

        val isShotMode = mode == RegionOverlayMode.SCREENSHOT
        val recordBtn = TextView(context).apply {
            text = if (isShotMode) "📸 Capture" else "● Record"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (isShotMode) Color.parseColor("#06131F") else Color.WHITE)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor(if (isShotMode) "#00E5C3" else "#E11D48"))
            }
            setOnClickListener {
                val chosenRegion = if (isFullScreen) ScreenRecordCropRegion.FULL_SCREEN else currentRegion
                ScreenRecordStore.updateSettings(
                    withVoice = withVoice,
                    useRegion = !isFullScreen,
                    cropRegion = chosenRegion
                )
                closeSelectorOverlay()
                if (isShotMode) {
                    QuickScreenshotHelper.captureScreen(
                        context = context.applicationContext,
                        cropRegion = chosenRegion
                    )
                } else {
                    ScreenRecordPermissionActivity.launch(
                        context = context,
                        withVoice = withVoice,
                        cropRegion = chosenRegion
                    )
                }
            }
        }
        bottomRow.addView(recordBtn)
        controlsBar.addView(bottomRow)

        root.addView(
            canvasView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.addView(
            controlsBar,
            FrameLayout.LayoutParams(
                (screenW - dp(24)).coerceAtMost(dp(420)),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            )
        )

        refreshVoiceUi()
        applyAspectPreset(if (isFullScreen) "FULL" else "FREE")

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            gravity = Gravity.TOP or Gravity.START
        }

        val added = runCatching { wm.addView(root, params) }.isSuccess
        if (added) {
            selectorView = root
            selectorWindowManager = wm
            ScreenRecordStore.setSelectingRegion(true)
        } else {
            Toast.makeText(context, "Grant Overlay or Accessibility to select area", Toast.LENGTH_SHORT).show()
        }
        return added
    }

    fun closeSelectorOverlay() {
        val v = selectorView ?: return
        val wm = selectorWindowManager
        runCatching { wm?.removeViewImmediate(v) }
        selectorView = null
        selectorWindowManager = null
        ScreenRecordStore.setSelectingRegion(false)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showRecordingPill(context: Context, cropRegion: ScreenRecordCropRegion) {
        scope.launch {
            hideRecordingPillInternal()
            val overlayType = resolveOverlayType(context) ?: return@launch
            val wm = resolveWindowManager(context) ?: return@launch

            val dm = context.resources.displayMetrics
            val screenW = dm.widthPixels.coerceAtLeast(320)
            val screenH = dm.heightPixels.coerceAtLeast(480)
            val density = dm.density
            fun dp(v: Int): Int = (v * density).roundToInt()

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(7), dp(10), dp(7))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.parseColor("#F0182235"), Color.parseColor("#F50D1524"))
                ).apply {
                    cornerRadius = dp(20).toFloat()
                    setStroke(dp(1), Color.parseColor("#CCFF5C77"))
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    elevation = dp(8).toFloat()
                }
            }

            val dot = TextView(context).apply {
                text = "●"
                textSize = 11f
                setTextColor(Color.parseColor("#FF5C77"))
                setPadding(0, 0, dp(6), 0)
            }
            val timerTv = TextView(context).apply {
                text = "00:00"
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(0, 0, dp(10), 0)
            }
            val stopBtn = TextView(context).apply {
                text = "■ Stop"
                textSize = 11.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor("#E11D48"))
                }
                setOnClickListener {
                    ScreenRecorderService.stopRecording(context)
                }
            }
            container.addView(dot)
            container.addView(timerTv)
            container.addView(stopBtn)

            // Place outside crop region when possible so it doesn't appear inside the recorded area
            val initialY = when {
                !cropRegion.isFullScreen() && cropRegion.topFrac * screenH > dp(92) -> dp(38)
                !cropRegion.isFullScreen() && cropRegion.bottomFrac * screenH < screenH - dp(96) -> (screenH - dp(84))
                else -> dp(40)
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                gravity = Gravity.TOP or Gravity.START
                x = (screenW - dp(164)).coerceAtLeast(dp(12))
                y = initialY
            }

            var startRawX = 0f
            var startRawY = 0f
            var startParamX = 0
            var startParamY = 0
            container.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawX = ev.rawX
                        startRawY = ev.rawY
                        startParamX = params.x
                        startParamY = params.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = (startParamX + (ev.rawX - startRawX).toInt()).coerceIn(dp(6), max(dp(12), screenW - dp(140)))
                        params.y = (startParamY + (ev.rawY - startRawY).toInt()).coerceIn(dp(24), max(dp(48), screenH - dp(72)))
                        runCatching { wm.updateViewLayout(container, params) }
                        true
                    }
                    else -> false
                }
            }

            if (runCatching { wm.addView(container, params) }.isSuccess) {
                pillView = container
                pillParams = params
                pillTimeText = timerTv
                pillWindowManager = wm
            }
        }
    }

    fun updateRecordingPillTime(elapsedMs: Long) {
        scope.launch {
            val secTotal = (elapsedMs / 1000L).coerceAtLeast(0L)
            val m = secTotal / 60L
            val s = secTotal % 60L
            pillTimeText?.text = String.format("%02d:%02d", m, s)
        }
    }

    fun hideRecordingPill() {
        scope.launch {
            hideRecordingPillInternal()
        }
    }

    private fun hideRecordingPillInternal() {
        val v = pillView ?: return
        val wm = pillWindowManager
        runCatching { wm?.removeViewImmediate(v) }
        pillView = null
        pillParams = null
        pillTimeText = null
        pillWindowManager = null
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showScreenshotShutter(
        context: Context,
        onOpenVault: (() -> Unit)? = null
    ): Boolean {
        val overlayType = resolveOverlayType(context) ?: return false
        val wm = resolveWindowManager(context) ?: return false
        hideScreenshotShutterInternal()

        val dm = context.resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(320)
        val screenH = dm.heightPixels.coerceAtLeast(480)
        val density = dm.density
        fun dp(v: Int): Int = (v * density).roundToInt()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(7), dp(8), dp(7))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#F0142033"), Color.parseColor("#F50A1322"))
            ).apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.parseColor("#AA00E5C3"))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(8).toFloat()
            }
        }

        val shotBtn = TextView(context).apply {
            text = "📸 Shot"
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#06131F"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(Color.parseColor("#00E5C3"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener {
                hideScreenshotShutterInternal()
                QuickScreenshotHelper.captureScreen(
                    context = context.applicationContext,
                    cropRegion = ScreenRecordCropRegion.FULL_SCREEN
                ) {
                    scope.launch {
                        delay(520L)
                        if (shutterView == null && selectorView == null) {
                            showScreenshotShutter(context.applicationContext, onOpenVault)
                        }
                    }
                }
            }
        }

        val areaBtn = TextView(context).apply {
            text = "✂ Area"
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(Color.parseColor("#2B334155"))
                setStroke(dp(1), Color.parseColor("#5500E5C3"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener {
                hideScreenshotShutterInternal()
                openSelectorOverlay(
                    context = context,
                    mode = RegionOverlayMode.SCREENSHOT,
                    onOpenLibrary = onOpenVault
                )
            }
        }

        val closeBtn = TextView(context).apply {
            text = "✕"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(Color.parseColor("#26334155"))
            }
            setOnClickListener { hideScreenshotShutterInternal() }
        }

        container.addView(shotBtn)
        container.addView(areaBtn)
        container.addView(closeBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            gravity = Gravity.TOP or Gravity.START
            x = (screenW - dp(210)).coerceAtLeast(dp(12))
            y = dp(96)
        }

        var startRawX = 0f
        var startRawY = 0f
        var startParamX = 0
        var startParamY = 0
        container.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = ev.rawX
                    startRawY = ev.rawY
                    startParamX = params.x
                    startParamY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (startParamX + (ev.rawX - startRawX).toInt()).coerceIn(dp(6), max(dp(12), screenW - dp(190)))
                    params.y = (startParamY + (ev.rawY - startRawY).toInt()).coerceIn(dp(24), max(dp(48), screenH - dp(72)))
                    runCatching { wm.updateViewLayout(container, params) }
                    true
                }
                else -> false
            }
        }

        val added = runCatching { wm.addView(container, params) }.isSuccess
        if (added) {
            shutterView = container
            shutterWindowManager = wm
        }
        return added
    }

    fun hideScreenshotShutter() {
        scope.launch { hideScreenshotShutterInternal() }
    }

    private fun hideScreenshotShutterInternal() {
        val v = shutterView ?: return
        val wm = shutterWindowManager
        runCatching { wm?.removeViewImmediate(v) }
        shutterView = null
        shutterWindowManager = null
    }
}
