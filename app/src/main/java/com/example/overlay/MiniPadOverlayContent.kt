package com.example.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.example.clipboard.ClipboardAutoSync
import com.example.data.local.ClipboardPinEntity
import com.example.data.local.KnowledgeNoteEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

enum class MiniPadTab(val label: String) {
    NOTES("Notes"),
    CALC("Calc"),
    TIMER("Timer")
}

class MiniPadSessionState {
    var activeTab: MiniPadTab = MiniPadTab.NOTES
    var noteDraft: String = ""
    var calcExpression: String = ""
    var calcResult: String = "0"
    var timerDurationSeconds: Int = 25 * 60
    var timerRemainingSeconds: Int = 25 * 60
    var timerRunning: Boolean = false
    var showCustomTimerEditor: Boolean = false
}

object MiniPadCalculatorEngine {
    private val operators = setOf('+', '-', '*', '/')

    fun formatCountdown(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return "%02d:%02d".format(mins, secs)
    }

    fun appendToken(current: String, token: String): String {
        return when (token) {
            "C" -> ""
            "⌫" -> if (current.isNotEmpty()) current.dropLast(1) else ""
            "." -> {
                val segment = current.takeLastWhile { it !in operators && it != '%' }
                if (segment.contains('.')) current
                else if (segment.isEmpty()) "${current}0."
                else "$current."
            }
            "00" -> {
                if (current.isEmpty() || current.last() in operators) "${current}0"
                else "${current}00"
            }
            "%" -> {
                if (current.isEmpty() || current.last() in operators || current.last() == '%') current
                else "$current%"
            }
            "+", "-", "*", "/" -> {
                val ch = token[0]
                when {
                    current.isEmpty() -> if (ch == '-') "-" else ""
                    current.last() in operators -> {
                        if (current.length == 1 && current[0] == '-') current
                        else current.dropLast(1) + ch
                    }
                    else -> current + ch
                }
            }
            else -> current + token
        }
    }

    fun evaluateExpression(rawExpr: String): String {
        val expr = rawExpr
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(" ", "")
        if (expr.isBlank()) return "0"

        val trimmed = expr.trimEnd('+', '-', '*', '/')
        if (trimmed.isBlank() || trimmed == "-") return "0"

        return runCatching {
            val parser = ExpressionParser(trimmed)
            val value = parser.parseExpression()
            if (value.isNaN() || value.isInfinite()) return "Error"
            formatNumber(value)
        }.getOrElse { "Error" }
    }

    private fun formatNumber(value: Double): String {
        if (abs(value) < 1e-12) return "0"
        val bd = BigDecimal.valueOf(value)
            .setScale(8, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        return bd.toPlainString()
    }

    private class ExpressionParser(private val s: String) {
        private var pos = 0

        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> return x
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; x *= parseFactor() }
                    '/' -> {
                        pos++
                        val divisor = parseFactor()
                        if (abs(divisor) < 1e-12) throw ArithmeticException("Division by zero")
                        x /= divisor
                    }
                    else -> return x
                }
            }
            return x
        }

        private fun parseFactor(): Double {
            if (pos < s.length && s[pos] == '-') {
                pos++
                return -parseFactor()
            }
            if (pos < s.length && s[pos] == '+') {
                pos++
                return parseFactor()
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                pos++
            }
            if (start == pos) throw IllegalArgumentException("Unexpected token")
            var value = s.substring(start, pos).toDouble()
            while (pos < s.length && s[pos] == '%') {
                pos++
                value /= 100.0
            }
            return value
        }
    }
}

object MiniPadContentBuilder {
    fun buildTabsRow(
        context: Context,
        state: MiniPadSessionState,
        isDark: Boolean,
        dp: (Int) -> Int,
        onSelectTab: (MiniPadTab) -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isDark) "#1AFFFFFF" else "#DCE8F7"))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(3), dp(3), dp(3), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }

            MiniPadTab.entries.forEach { tab ->
                val selected = state.activeTab == tab
                addView(
                    TextView(context).apply {
                        text = tab.label
                        textSize = 11.5f
                        setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        setTextColor(
                            when {
                                selected && isDark -> Color.parseColor("#0D1017")
                                selected -> Color.WHITE
                                isDark -> Color.parseColor("#CBD5E1")
                                else -> Color.parseColor("#334155")
                            }
                        )
                        background = GradientDrawable().apply {
                            setColor(
                                when {
                                    selected && isDark -> Color.parseColor("#00E5C3")
                                    selected -> Color.parseColor("#2196F3")
                                    else -> Color.TRANSPARENT
                                }
                            )
                            cornerRadius = dp(9).toFloat()
                        }
                        setPadding(dp(6), dp(6), dp(6), dp(6))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        setOnClickListener {
                            if (state.activeTab != tab) {
                                state.activeTab = tab
                                onSelectTab(tab)
                            }
                        }
                    }
                )
            }
        }
    }

    fun buildNotesTab(
        context: Context,
        container: LinearLayout,
        windowRoot: View = container,
        params: WindowManager.LayoutParams,
        windowManager: WindowManager,
        scope: CoroutineScope,
        state: MiniPadSessionState,
        isDark: Boolean,
        topClips: List<ClipboardPinEntity>,
        dp: (Int) -> Int,
        onInsertNote: (KnowledgeNoteEntity) -> Unit,
        makeSectionLabel: (String, String) -> TextView,
        makePanelRow: (String, String?, String, () -> Unit) -> View,
        onToast: (String) -> Unit
    ) {
        val noteInput = EditText(context).apply {
            hint = "Quick note..."
            if (state.noteDraft.isNotEmpty()) {
                setText(state.noteDraft)
                setSelection(state.noteDraft.length)
            }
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

            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    state.noteDraft = s?.toString().orEmpty()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })

            setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                    runCatching { windowManager.updateViewLayout(windowRoot, params) }
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            setOnClickListener {
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                runCatching { windowManager.updateViewLayout(windowRoot, params) }
                requestFocus()
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        container.addView(noteInput)

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val saveNoteBtn = Button(context).apply {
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
                    onInsertNote(
                        KnowledgeNoteEntity(
                            title = content.lineSequence().firstOrNull()?.take(28) ?: "Floating Note",
                            content = content,
                            folder = "Quick Notes",
                            tagsCsv = "floating,overlay"
                        )
                    )
                    state.noteDraft = ""
                    noteInput.setText("")
                    noteInput.clearFocus()
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    runCatching { windowManager.updateViewLayout(windowRoot, params) }
                    onToast("Saved note")
                }
            }
        }

        val clipBtn = Button(context).apply {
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
                scope.launch {
                    val synced = ClipboardAutoSync.syncFromSystemClipboard(context)
                    onToast(if (synced) "Clipboard synced" else "Clipboard empty")
                }
            }
        }
        btnRow.addView(saveNoteBtn)
        btnRow.addView(clipBtn)
        container.addView(btnRow)

        if (topClips.isNotEmpty()) {
            container.addView(makeSectionLabel("QUICK PASTE", "#38BDF8"))
            topClips.forEach { clip ->
                container.addView(makePanelRow(clip.label, "Paste", "#38BDF8") {
                    val current = noteInput.text
                    val start = noteInput.selectionStart.coerceAtLeast(0)
                    val end = noteInput.selectionEnd.coerceAtLeast(start)
                    if (current != null) current.replace(start, end, clip.content)
                    else noteInput.setText(clip.content)
                    ClipboardAutoSync.setPrimaryClip(context, clip.content)
                    onToast("Inserted: ${clip.label}")
                })
            }
        }
    }

    fun buildCalculatorTab(
        context: Context,
        container: LinearLayout,
        state: MiniPadSessionState,
        isDark: Boolean,
        isCompact: Boolean,
        dp: (Int) -> Int,
        onToast: (String) -> Unit
    ) {
        val displayCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isDark) "#20FFFFFF" else "#E6EFFC"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor(if (isDark) "#35FFFFFF" else "#C8D6EA"))
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val exprTv = TextView(context).apply {
            text = state.calcExpression.ifBlank { "0" }
            textSize = 12f
            gravity = Gravity.END
            maxLines = 1
            setTextColor(Color.parseColor(if (isDark) "#94A3B8" else "#64748B"))
        }
        val resultTv = TextView(context).apply {
            text = state.calcResult
            textSize = if (isCompact) 20f else 24f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.END
            maxLines = 1
            setTextColor(Color.parseColor(if (isDark) "#00E5C3" else "#0F172A"))
        }
        displayCard.addView(exprTv)
        displayCard.addView(resultTv)
        container.addView(displayCard)

        val rows = listOf(
            listOf("C" to "C", "⌫" to "⌫", "%" to "%", "÷" to "/"),
            listOf("7" to "7", "8" to "8", "9" to "9", "×" to "*"),
            listOf("4" to "4", "5" to "5", "6" to "6", "−" to "-"),
            listOf("1" to "1", "2" to "2", "3" to "3", "+" to "+"),
            listOf("00" to "00", "0" to "0", "." to ".", "=" to "=")
        )
        val keyHeight = dp(if (isCompact) 32 else 36)

        rows.forEach { row ->
            val rowLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5) }
            }
            row.forEachIndexed { idx, (label, token) ->
                val isOp = token in listOf("/", "*", "-", "+", "%")
                val isEq = token == "="
                val isClear = token == "C" || token == "⌫"
                val bgColor = when {
                    isEq -> Color.parseColor("#00E5C3")
                    isOp -> Color.parseColor(if (isDark) "#294066" else "#DBEAFE")
                    isClear -> Color.parseColor(if (isDark) "#3A2234" else "#FFE4E9")
                    else -> Color.parseColor(if (isDark) "#1E2D45" else "#FFFFFF")
                }
                val fgColor = when {
                    isEq -> Color.parseColor("#0D1017")
                    isOp -> Color.parseColor(if (isDark) "#38BDF8" else "#1D4ED8")
                    isClear -> Color.parseColor(if (isDark) "#FF5C77" else "#E11D48")
                    isDark -> Color.WHITE
                    else -> Color.parseColor("#1E293B")
                }
                rowLayout.addView(
                    TextView(context).apply {
                        text = label
                        textSize = if (isCompact) 13f else 14f
                        setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        setTextColor(fgColor)
                        background = GradientDrawable().apply {
                            setColor(bgColor)
                            cornerRadius = dp(10).toFloat()
                        }
                        layoutParams = LinearLayout.LayoutParams(0, keyHeight, 1f).apply {
                            if (idx < row.lastIndex) marginEnd = dp(5)
                        }
                        setOnClickListener {
                            if (token == "=") {
                                val evaluated = MiniPadCalculatorEngine.evaluateExpression(state.calcExpression)
                                state.calcResult = evaluated
                                if (evaluated != "Error") {
                                    state.calcExpression = evaluated
                                }
                            } else {
                                state.calcExpression = MiniPadCalculatorEngine.appendToken(state.calcExpression, token)
                                state.calcResult = if (state.calcExpression.isBlank()) "0"
                                else MiniPadCalculatorEngine.evaluateExpression(state.calcExpression)
                            }
                            exprTv.text = state.calcExpression
                                .replace("*", "×")
                                .replace("/", "÷")
                                .ifBlank { "0" }
                            resultTv.text = state.calcResult
                        }
                    }
                )
            }
            container.addView(rowLayout)
        }

        container.addView(
            Button(context).apply {
                text = "Copy Result"
                textSize = 11.5f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#7C6BFF"))
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(34)
                ).apply { topMargin = dp(7) }
                setOnClickListener {
                    val toCopy = state.calcResult.takeIf { it != "Error" } ?: "0"
                    ClipboardAutoSync.setPrimaryClip(context, toCopy)
                    onToast("Copied: $toCopy")
                }
            }
        )
    }

    fun buildTimerTab(
        context: Context,
        container: LinearLayout,
        windowRoot: View = container,
        params: WindowManager.LayoutParams,
        windowManager: WindowManager,
        state: MiniPadSessionState,
        isDark: Boolean,
        isCompact: Boolean,
        dp: (Int) -> Int,
        onBindTimerView: (TextView) -> Unit,
        onToggleTimer: () -> Unit,
        onResetTimer: () -> Unit,
        onSelectDurationSeconds: (Int) -> Unit,
        onRebuildRequested: () -> Unit,
        onToast: (String) -> Unit
    ) {
        val presetSeconds = setOf(5 * 60, 15 * 60, 25 * 60, 45 * 60)
        val isCustomActive = state.timerDurationSeconds !in presetSeconds

        val timerCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isDark) "#20FFFFFF" else "#E6EFFC"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor(if (isDark) "#4000E5C3" else "#C8D6EA"))
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val statusTv = TextView(context).apply {
            text = if (state.timerRunning) "FOCUS ACTIVE" else "FOCUS TIMER"
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(if (isDark) "#38BDF8" else "#1D4ED8"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val customToggleBtn = TextView(context).apply {
            val activeHighlight = state.showCustomTimerEditor || isCustomActive
            text = if (state.showCustomTimerEditor) "Close" else "Custom"
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(
                when {
                    activeHighlight -> Color.parseColor("#00E5C3")
                    isDark -> Color.parseColor("#CBD5E1")
                    else -> Color.parseColor("#334155")
                }
            )
            background = GradientDrawable().apply {
                setColor(
                    Color.parseColor(
                        when {
                            activeHighlight -> "#2600E5C3"
                            isDark -> "#1E2D45"
                            else -> "#FFFFFF"
                        }
                    )
                )
                cornerRadius = dp(8).toFloat()
                if (activeHighlight) setStroke(dp(1), Color.parseColor("#00E5C3"))
            }
            setPadding(dp(8), dp(3), dp(8), dp(3))
            setOnClickListener {
                state.showCustomTimerEditor = !state.showCustomTimerEditor
                if (!state.showCustomTimerEditor) {
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    runCatching { windowManager.updateViewLayout(windowRoot, params) }
                }
                onRebuildRequested()
            }
        }
        headerRow.addView(statusTv)
        headerRow.addView(customToggleBtn)

        val countdownTv = TextView(context).apply {
            text = MiniPadCalculatorEngine.formatCountdown(state.timerRemainingSeconds)
            textSize = if (isCompact) 28f else 34f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor(if (isDark) "#00E5C3" else "#0F172A"))
            setPadding(0, dp(4), 0, dp(2))
            setOnClickListener {
                if (!state.showCustomTimerEditor) {
                    state.showCustomTimerEditor = true
                    onRebuildRequested()
                }
            }
        }
        onBindTimerView(countdownTv)

        timerCard.addView(headerRow)
        timerCard.addView(countdownTv)
        container.addView(timerCard)

        if (state.showCustomTimerEditor) {
            val editorCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (isDark) "#18273E" else "#F1F6FD"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.parseColor(if (isDark) "#4500E5C3" else "#93C5FD"))
                }
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(7) }
            }

            val currentMins = (state.timerDurationSeconds / 60).coerceIn(0, 999)
            val currentSecs = (state.timerDurationSeconds % 60).coerceIn(0, 59)

            fun makeNumInput(initialVal: Int, maxLen: Int, hintLabel: String): EditText {
                return EditText(context).apply {
                    setText("%02d".format(initialVal))
                    hint = hintLabel
                    inputType = InputType.TYPE_CLASS_NUMBER
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    filters = arrayOf(InputFilter.LengthFilter(maxLen))
                    gravity = Gravity.CENTER
                    textSize = if (isCompact) 13f else 14f
                    setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                    setTextColor(if (isDark) Color.WHITE else Color.parseColor("#0F172A"))
                    setHintTextColor(Color.parseColor(if (isDark) "#94A3B8" else "#64748B"))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor(if (isDark) "#22344F" else "#FFFFFF"))
                        cornerRadius = dp(9).toFloat()
                        setStroke(dp(1), Color.parseColor(if (isDark) "#3A5070" else "#CBD5E1"))
                    }
                    setPadding(dp(4), dp(5), dp(4), dp(5))
                    setOnFocusChangeListener { v, hasFocus ->
                        if (hasFocus) {
                            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                            runCatching { windowManager.updateViewLayout(windowRoot, params) }
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                            imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                            selectAll()
                        }
                    }
                    setOnClickListener {
                        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                        runCatching { windowManager.updateViewLayout(windowRoot, params) }
                        requestFocus()
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                    }
                }
            }

            val minInput = makeNumInput(currentMins, 3, "MM")
            val secInput = makeNumInput(currentSecs, 2, "SS")

            fun adjustMinutes(deltaMin: Int) {
                val m = minInput.text?.toString()?.toIntOrNull() ?: 0
                val s = (secInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, 59)
                val nextMin = (m + deltaMin).coerceIn(if (s == 0) 1 else 0, 999)
                minInput.setText("%02d".format(nextMin))
                minInput.setSelection(minInput.text.length)
            }

            fun makeStepChip(label: String, onClick: () -> Unit): TextView {
                return TextView(context).apply {
                    text = label
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor(if (isDark) "#00E5C3" else "#1D4ED8"))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor(if (isDark) "#22344F" else "#E0ECFF"))
                        cornerRadius = dp(9).toFloat()
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                    setOnClickListener { onClick() }
                }
            }

            val inputsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            inputsRow.addView(makeStepChip("−") { adjustMinutes(-1) })
            inputsRow.addView(
                minInput.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                        marginStart = dp(6)
                    }
                }
            )
            inputsRow.addView(
                TextView(context).apply {
                    text = ":"
                    textSize = 14f
                    setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor(if (isDark) "#CBD5E1" else "#475569"))
                    setPadding(dp(4), 0, dp(4), 0)
                }
            )
            inputsRow.addView(
                secInput.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                        marginEnd = dp(6)
                    }
                }
            )
            inputsRow.addView(makeStepChip("+") { adjustMinutes(1) })
            editorCard.addView(inputsRow)

            val labelsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2) }
            }
            labelsRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(40), 1) })
            labelsRow.addView(
                TextView(context).apply {
                    text = "Min"
                    textSize = 9.5f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor(if (isDark) "#94A3B8" else "#64748B"))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            labelsRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(14), 1) })
            labelsRow.addView(
                TextView(context).apply {
                    text = "Sec"
                    textSize = 9.5f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor(if (isDark) "#94A3B8" else "#64748B"))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            labelsRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(40), 1) })
            editorCard.addView(labelsRow)

            fun applyCustomTime() {
                val m = (minInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, 999)
                val s = (secInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, 59)
                val total = m * 60 + s
                if (total <= 0) {
                    onToast("Enter at least 1 second")
                    return
                }
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(minInput.windowToken, 0)
                imm.hideSoftInputFromWindow(secInput.windowToken, 0)
                minInput.clearFocus()
                secInput.clearFocus()
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                runCatching { windowManager.updateViewLayout(windowRoot, params) }
                state.showCustomTimerEditor = false
                onSelectDurationSeconds(total)
            }

            secInput.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    applyCustomTime()
                    true
                } else {
                    false
                }
            }

            val applyRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(7) }
            }
            applyRow.addView(
                Button(context).apply {
                    text = "Set Time"
                    textSize = 11f
                    isAllCaps = false
                    setTextColor(Color.parseColor("#0D1017"))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#00E5C3"))
                        cornerRadius = dp(9).toFloat()
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(32), 1.4f).apply { marginEnd = dp(6) }
                    setOnClickListener { applyCustomTime() }
                }
            )
            applyRow.addView(
                Button(context).apply {
                    text = "Cancel"
                    textSize = 11f
                    isAllCaps = false
                    setTextColor(if (isDark) Color.WHITE else Color.parseColor("#1E293B"))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor(if (isDark) "#29384F" else "#E2E8F0"))
                        cornerRadius = dp(9).toFloat()
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
                    setOnClickListener {
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.hideSoftInputFromWindow(minInput.windowToken, 0)
                        imm.hideSoftInputFromWindow(secInput.windowToken, 0)
                        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        runCatching { windowManager.updateViewLayout(windowRoot, params) }
                        state.showCustomTimerEditor = false
                        onRebuildRequested()
                    }
                }
            )
            editorCard.addView(applyRow)
            container.addView(editorCard)
        }

        val presetsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        listOf(5, 15, 25, 45).forEachIndexed { idx, mins ->
            val selected = state.timerDurationSeconds == mins * 60
            presetsRow.addView(
                TextView(context).apply {
                    text = "${mins}m"
                    textSize = 11.5f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(
                        if (selected) Color.parseColor("#00E5C3")
                        else if (isDark) Color.parseColor("#CBD5E1")
                        else Color.parseColor("#334155")
                    )
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor(if (selected) "#2600E5C3" else if (isDark) "#1E2D45" else "#FFFFFF"))
                        cornerRadius = dp(9).toFloat()
                        if (selected) setStroke(dp(1), Color.parseColor("#00E5C3"))
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                        if (idx < 3) marginEnd = dp(5)
                    }
                    setOnClickListener {
                        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        runCatching { windowManager.updateViewLayout(windowRoot, params) }
                        state.showCustomTimerEditor = false
                        onSelectDurationSeconds(mins * 60)
                    }
                }
            )
        }
        container.addView(presetsRow)

        val controlsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        controlsRow.addView(
            Button(context).apply {
                text = if (state.timerRunning) "Pause" else "Start Focus"
                textSize = 11.5f
                isAllCaps = false
                setTextColor(Color.parseColor("#0D1017"))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (state.timerRunning) "#FFB347" else "#00E5C3"))
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.4f).apply { marginEnd = dp(6) }
                setOnClickListener { onToggleTimer() }
            }
        )
        controlsRow.addView(
            Button(context).apply {
                text = "Reset"
                textSize = 11.5f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#334155"))
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
                setOnClickListener { onResetTimer() }
            }
        )
        container.addView(controlsRow)
    }
}
