package com.example.viewmodel

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.repository.StudioRepository
import com.example.overlay.ActionBubbleAccessibilityService
import com.example.overlay.EdgePanelOverlayService
import com.example.split.FloatingAppItem
import com.example.ui.navigation.Routes
import com.example.widget.ActionBubbleWidgetProvider
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class BubbleActionDefinition(
    val key: String,
    val label: String,
    val shortLabel: String,
    val route: String,
    val accentHex: String
)

const val MAX_EDGE_PANEL_ACTIONS = 8
const val MIN_EDGE_PANEL_ACTIONS = 1

val AllBubbleActions = listOf(
    BubbleActionDefinition("SCREENSHOT", "Quick Screenshot", "Shot", Routes.ROUTE_VISUAL_MEMORY, "#00E5C3"),
    BubbleActionDefinition("SCREEN_RECORD", "Screen Recorder", "Record", Routes.ROUTE_SCREEN_RECORDER, "#F43F5E"),
    BubbleActionDefinition("VOICE_MEMO", "Voice Recorder", "Voice", Routes.ROUTE_VOICE_RECORDER, "#FF5C77"),
    BubbleActionDefinition("SCREEN_SPLIT", "Screen Split", "Split", Routes.ROUTE_SCREEN_SPLIT, "#7C6BFF"),
    BubbleActionDefinition("CLIPBOARD", "Clipboard Pinboard", "Clips", Routes.ROUTE_CLIPBOARD_PINBOARD, "#38BDF8"),
    BubbleActionDefinition("IMAGE_PDF", "Image to PDF", "PDF", Routes.ROUTE_IMAGE_TO_PDF, "#22C55E"),
    BubbleActionDefinition("MEASURE_MATE", "Measure, Level & Compass", "Measure", Routes.ROUTE_MEASURE_MATE, "#FFB347"),
    BubbleActionDefinition("QUICK_NOTE", "Knowledge Base", "Note", Routes.ROUTE_KNOWLEDGE_BASE, "#38BDF8"),
    BubbleActionDefinition("PATTERN_LAB", "Pattern Lab", "Pattern", Routes.ROUTE_PATTERN_LAB, "#22C55E"),
    BubbleActionDefinition("ROUTINE", "Routine Analyzer", "Routine", Routes.ROUTE_ROUTINE_ANALYZER, "#10B981"),
    BubbleActionDefinition("ASSETS", "Digital Asset Manager", "Assets", Routes.ROUTE_ASSET_MANAGER, "#00E5C3"),
    BubbleActionDefinition("WORKFLOW", "Mini Workflow", "Flow", Routes.ROUTE_MINI_WORKFLOW, "#00E5C3"),
    BubbleActionDefinition("CAPSULE", "Time Capsule", "Capsule", Routes.ROUTE_TIME_CAPSULE, "#FFB347"),
    BubbleActionDefinition("COLOR_LAB", "Color & Font Lab", "Lab", Routes.ROUTE_COLOR_FONT_LAB, "#7C6BFF")
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    val repository = StudioRepository(db)
    private val prefs = StudioPreferences(application)

    val settings: StateFlow<StudioSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, StudioSettings())

    val workflows: StateFlow<List<MiniWorkflowEntity>> = repository.miniWorkflows
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visualMemories: StateFlow<List<VisualMemoryEntity>> = repository.visualMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceMemos: StateFlow<List<VoiceMemoEntity>> = repository.voiceMemos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val routines: StateFlow<List<RoutineItemEntity>> = repository.routines
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val routineLogs: StateFlow<List<RoutineLogEntity>> = repository.routineLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<KnowledgeNoteEntity>> = repository.knowledgeNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val remindersCapsules: StateFlow<List<ReminderCapsuleEntity>> = repository.remindersAndCapsules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val patterns: StateFlow<List<PatternPresetEntity>> = repository.patternPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val clipboardPins: StateFlow<List<ClipboardPinEntity>> = repository.clipboardPins
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val exportedPdfs: StateFlow<List<PdfDocumentEntity>> = repository.exportedPdfs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeWorkflowRun = MutableStateFlow<MiniWorkflowEntity?>(null)
    val activeWorkflowRun: StateFlow<MiniWorkflowEntity?> = _activeWorkflowRun.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun setBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setBubbleEnabled(enabled) }
    }

    fun setGlobalOverlayEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val currentSettings = prefs.settingsFlow.first()
            val hasOverlay = Settings.canDrawOverlays(app)
            val isAccessibilitySettingOn = ActionBubbleAccessibilityService.isEnabled(app)
            val isAccessibilityConnected = ActionBubbleAccessibilityService.isConnected.value &&
                ActionBubbleAccessibilityService.instance != null
            val canUseAccessibilityHost = currentSettings.notificationFreeEdgeMode && isAccessibilityConnected

            if (enabled && !hasOverlay && !canUseAccessibilityHost) {
                if (currentSettings.notificationFreeEdgeMode && isAccessibilitySettingOn) {
                    prefs.setGlobalOverlayEnabled(true)
                    _statusBanner.value = "Accessibility paused — grant Overlay or toggle Accessibility OFF/ON"
                } else {
                    prefs.setGlobalOverlayEnabled(false)
                    _statusBanner.value = "Overlay or Accessibility permission required"
                }
                return@launch
            }
            prefs.setGlobalOverlayEnabled(enabled)
            if (enabled) {
                val attachedViaAccessibility = canUseAccessibilityHost &&
                    ActionBubbleAccessibilityService.instance?.ensureOverlayAttached() == true
                if (attachedViaAccessibility) {
                    EdgePanelOverlayService.stop(app)
                    _statusBanner.value = "Side Edge active in silent mode"
                } else if (hasOverlay) {
                    val started = EdgePanelOverlayService.startOrSync(app)
                    _statusBanner.value = if (started && currentSettings.notificationFreeEdgeMode && isAccessibilitySettingOn) {
                        "Side Edge active (overlay fallback)"
                    } else {
                        "Global Side Edge active"
                    }
                } else {
                    _statusBanner.value = "Toggle Accessibility OFF/ON to restore Side Edge"
                }
            } else {
                EdgePanelOverlayService.stop(app)
                _statusBanner.value = "Global Side Edge disabled"
            }
        }
    }

    fun setNotificationFreeEdgeMode(enabled: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            prefs.setNotificationFreeEdgeMode(enabled)
            val hasOverlay = Settings.canDrawOverlays(app)
            val currentSettings = prefs.settingsFlow.first()
            if (enabled) {
                val attachedViaAccessibility = ActionBubbleAccessibilityService.isConnected.value &&
                    ActionBubbleAccessibilityService.instance?.ensureOverlayAttached() == true
                if (attachedViaAccessibility) {
                    EdgePanelOverlayService.stop(app)
                    if (currentSettings.globalOverlayEnabled) {
                        _statusBanner.value = "Silent overlay mode enabled"
                    }
                } else if (currentSettings.globalOverlayEnabled && hasOverlay) {
                    EdgePanelOverlayService.startOrSync(app)
                    _statusBanner.value = "Using overlay fallback until Accessibility reconnects"
                }
            } else if (currentSettings.globalOverlayEnabled && hasOverlay) {
                EdgePanelOverlayService.startOrSync(app)
                _statusBanner.value = "Standard overlay mode enabled"
            }
        }
    }

    fun setVaultLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setVaultLockEnabled(enabled)
            _statusBanner.value = if (enabled) {
                "Vault Lock enabled"
            } else {
                "Vault Lock disabled"
            }
        }
    }

    fun syncGlobalOverlay() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val currentSettings = prefs.settingsFlow.first()
            val hasOverlay = Settings.canDrawOverlays(app)
            val accessibilityConnected = ActionBubbleAccessibilityService.isConnected.value &&
                ActionBubbleAccessibilityService.instance != null
            val useAccessibilityHost = currentSettings.notificationFreeEdgeMode && accessibilityConnected

            if (currentSettings.globalOverlayEnabled) {
                val attachedViaAccessibility = useAccessibilityHost &&
                    ActionBubbleAccessibilityService.instance?.ensureOverlayAttached() == true
                if (attachedViaAccessibility) {
                    EdgePanelOverlayService.stop(app)
                } else if (hasOverlay) {
                    EdgePanelOverlayService.startOrSync(app)
                } else {
                    EdgePanelOverlayService.stop(app)
                }
            } else {
                EdgePanelOverlayService.stop(app)
            }
        }
    }

    fun saveFloatingApp(item: FloatingAppItem) {
        viewModelScope.launch {
            prefs.saveFloatingApp(item)
            _statusBanner.value = "Pinned ${item.label} to Floating Apps"
        }
    }

    fun deleteFloatingApp(packageName: String) {
        viewModelScope.launch { prefs.deleteFloatingApp(packageName) }
    }

    fun setEdgePosition(side: String, yFraction: Float) {
        viewModelScope.launch { prefs.setEdgePosition(side, yFraction) }
    }

    fun setEdgePanelOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0.10f, 1.0f)
        viewModelScope.launch { prefs.setEdgePanelOpacity(clamped) }
    }

    fun setEdgeHandleSize(widthDp: Float, heightDp: Float) {
        viewModelScope.launch { prefs.setEdgeHandleSize(widthDp, heightDp) }
    }

    fun setEdgeHandleColor(colorHex: String) {
        viewModelScope.launch { prefs.setEdgeHandleColor(colorHex) }
    }

    fun setEdgePanelDisplayMode(mode: String) {
        val safeMode = when (mode) {
            "COMPACT" -> "COMPACT"
            "ICON_ONLY" -> "ICON_ONLY"
            else -> "FULL"
        }
        viewModelScope.launch { prefs.setEdgePanelDisplayMode(safeMode) }
    }

    fun toggleBubbleAction(actionKey: String) {
        viewModelScope.launch {
            val current = settings.value.bubbleActions.toMutableList()
            if (current.contains(actionKey)) {
                if (current.size > MIN_EDGE_PANEL_ACTIONS) {
                    current.remove(actionKey)
                    prefs.setBubbleActions(current)
                } else {
                    _statusBanner.value = "Keep at least $MIN_EDGE_PANEL_ACTIONS action in Side Panel"
                }
            } else {
                if (current.size < MAX_EDGE_PANEL_ACTIONS) {
                    current.add(actionKey)
                    prefs.setBubbleActions(current)
                } else {
                    _statusBanner.value = "Maximum $MAX_EDGE_PANEL_ACTIONS tools in Side Panel"
                }
            }
        }
    }

    fun moveBubbleAction(actionKey: String, delta: Int) {
        viewModelScope.launch {
            val current = settings.value.bubbleActions.toMutableList()
            val index = current.indexOf(actionKey)
            val target = index + delta
            if (index >= 0 && target in current.indices) {
                current.removeAt(index)
                current.add(target, actionKey)
                prefs.setBubbleActions(current)
            }
        }
    }

    fun resetBubbleActions() {
        viewModelScope.launch {
            prefs.setBubbleActions(StudioSettings().bubbleActions)
            _statusBanner.value = "Side Panel actions reset to default"
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun applyThemeCustomization(accentHex: String, fontKey: String) {
        viewModelScope.launch {
            prefs.setAccentAndFont(accentHex, fontKey)
            _statusBanner.value = "Applied theme style ($accentHex)"
        }
    }

    fun saveSplitPair(pair: com.example.split.SplitAppPair) {
        viewModelScope.launch {
            prefs.saveSplitPair(pair)
            _statusBanner.value = "Saved Split Pair: ${pair.name}"
        }
    }

    fun deleteSplitPair(pairId: String) {
        viewModelScope.launch { prefs.deleteSplitPair(pairId) }
    }

    fun showStatus(msg: String) {
        _statusBanner.value = msg
    }

    fun startWorkflow(workflow: MiniWorkflowEntity) {
        viewModelScope.launch {
            repository.updateMiniWorkflow(
                workflow.copy(
                    runCount = workflow.runCount + 1,
                    lastRunAt = System.currentTimeMillis()
                )
            )
            _activeWorkflowRun.value = workflow
        }
    }

    fun dismissWorkflowRunner() {
        _activeWorkflowRun.value = null
    }

    fun saveMiniWorkflow(
        name: String,
        description: String,
        iconKey: String,
        accentHex: String,
        steps: List<String>,
        pinToBubble: Boolean
    ) {
        if (name.isBlank() || steps.isEmpty()) return
        viewModelScope.launch {
            repository.saveMiniWorkflow(
                MiniWorkflowEntity(
                    name = name.trim(),
                    description = description.trim().ifBlank { "${steps.size}-step workflow" },
                    iconKey = iconKey,
                    accentHex = accentHex,
                    stepsCsv = steps.joinToString("|"),
                    isPinnedToBubble = pinToBubble
                )
            )
            _statusBanner.value = "Workflow '$name' saved"
        }
    }

    fun deleteMiniWorkflow(workflow: MiniWorkflowEntity) {
        viewModelScope.launch { repository.deleteMiniWorkflow(workflow) }
    }

    fun quickSaveNote(title: String, content: String, folder: String = "Quick Notes") {
        if (title.isBlank() && content.isBlank()) return
        viewModelScope.launch {
            repository.saveKnowledgeNote(
                KnowledgeNoteEntity(
                    title = title.trim().ifBlank { "Quick Bubble Note" },
                    content = content.trim(),
                    folder = folder,
                    tagsCsv = "bubble,quick"
                )
            )
            ActionBubbleWidgetProvider.refreshAll(getApplication())
            _statusBanner.value = "Saved to Knowledge Base"
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }
}
