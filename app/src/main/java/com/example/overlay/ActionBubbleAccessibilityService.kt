package com.example.overlay

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.clipboard.ClipboardAutoSync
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

class ActionBubbleAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastEditableNode: AccessibilityNodeInfo? = null
    private var clipSyncDebounceJob: Job? = null
    private var overlaySyncJob: Job? = null
    private var overlayController: EdgeOverlayWindowController? = null
    private var lastSettings = StudioSettings()

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        ClipboardAutoSync.syncAsync(this)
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
            db = db
        )
        overlayController = controller

        overlaySyncJob = scope.launch {
            prefs.settingsFlow.collect { settings ->
                lastSettings = settings
                val shouldHostNotificationFree = settings.globalOverlayEnabled && settings.notificationFreeEdgeMode
                if (shouldHostNotificationFree) {
                    val attached = if (controller.isAttached) true else controller.attach(settings)
                    if (attached) {
                        EdgeOverlayStatus.setAccessibilityActive(true)
                        EdgePanelOverlayService.stop(this@ActionBubbleAccessibilityService)
                    } else {
                        EdgeOverlayStatus.setAccessibilityActive(false)
                        if (Settings.canDrawOverlays(this@ActionBubbleAccessibilityService)) {
                            EdgePanelOverlayService.startOrSync(this@ActionBubbleAccessibilityService)
                        }
                    }
                } else {
                    if (controller.isAttached) {
                        controller.detach()
                    }
                    EdgeOverlayStatus.setAccessibilityActive(false)
                    if (settings.globalOverlayEnabled && !settings.notificationFreeEdgeMode && Settings.canDrawOverlays(this@ActionBubbleAccessibilityService)) {
                        EdgePanelOverlayService.startOrSync(this@ActionBubbleAccessibilityService)
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayController?.onConfigurationChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            lastSettings.globalOverlayEnabled &&
            lastSettings.notificationFreeEdgeMode
        ) {
            val ctrl = overlayController
            if (ctrl != null && !ctrl.isAttached) {
                val attached = ctrl.attach(lastSettings)
                EdgeOverlayStatus.setAccessibilityActive(attached)
            }
        }

        val pkg = event.packageName?.toString()
        if (pkg == packageName) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val src = event.source
                if (src != null && src.isEditable && src.isVisibleToUser) {
                    lastEditableNode = src
                } else {
                    val activeFocus = runCatching {
                        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    }.getOrNull()
                    if (activeFocus != null && activeFocus.packageName?.toString() != packageName && activeFocus.isEditable) {
                        lastEditableNode = activeFocus
                    }
                }
            }
        }

        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
        ) {
            clipSyncDebounceJob?.cancel()
            clipSyncDebounceJob = scope.launch {
                delay(280L)
                ClipboardAutoSync.syncFromSystemClipboard(this@ActionBubbleAccessibilityService)
            }
        }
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
        overlaySyncJob?.cancel()
        overlaySyncJob = null
        overlayController?.detach()
        overlayController = null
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

    fun pasteTextIntoActiveApp(text: String, onResult: (Boolean) -> Unit) {
        ClipboardAutoSync.setPrimaryClip(this, text)
        scope.launch {
            delay(170L)
            var pasted = performPasteOnFocusedNode(text)
            if (!pasted) {
                delay(120L)
                pasted = performPasteOnFocusedNode(text)
            }
            onResult(pasted)
        }
    }

    private fun performPasteOnFocusedNode(text: String): Boolean {
        val target = findTargetEditableNode() ?: return false
        ClipboardAutoSync.setPrimaryClip(this, text)

        if (target.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
            return true
        }

        val supportsSetText = target.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
        if (!supportsSetText && !target.isEditable) {
            return false
        }

        val isHintShowing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && target.isShowingHintText
        val existing = if (isHintShowing) "" else target.text?.toString().orEmpty()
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
            findEditableInTree(activeRoot)?.let { return it }
        }

        val windowList = runCatching { windows }.getOrNull().orEmpty()
        for (win in windowList.sortedByDescending { it.isActive }) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == packageName) continue
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && isPasteable(focused)) {
                return focused
            }
        }

        val cached = lastEditableNode
        if (cached != null && runCatching { cached.refresh() }.getOrDefault(false)) {
            if (cached.packageName?.toString() != packageName && isPasteable(cached)) {
                return cached
            }
        }

        for (win in windowList.sortedByDescending { it.isActive }) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == packageName) continue
            findEditableInTree(root)?.let { return it }
        }
        return null
    }

    private fun isPasteable(node: AccessibilityNodeInfo): Boolean {
        if (!node.isVisibleToUser || !node.isEnabled) return false
        return node.isEditable || node.actionList.any {
            it.id == AccessibilityNodeInfo.ACTION_PASTE || it.id == AccessibilityNodeInfo.ACTION_SET_TEXT
        }
    }

    private fun findEditableInTree(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isFocused && isPasteable(node)) return node
        for (i in 0 until node.childCount) {
            findEditableInTree(node.getChild(i))?.let { return it }
        }
        return null
    }

    companion object {
        @Volatile
        var instance: ActionBubbleAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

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
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
