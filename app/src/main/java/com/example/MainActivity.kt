package com.example

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.clipboard.ClipboardAutoSync
import com.example.overlay.EdgeOverlayStatus
import com.example.security.VaultAuthHelper.findActivity
import com.example.ui.components.FloatingActionBubbleOverlay
import com.example.ui.components.GlassAmbientBackdrop
import com.example.ui.components.GlassBottomTab
import com.example.ui.components.GlassFloatingBottomBar
import com.example.ui.components.QuickNoteBubbleDialog
import com.example.ui.components.VaultLockGate
import com.example.ui.components.WorkflowRunnerDialog
import com.example.ui.components.routeForStep
import com.example.ui.navigation.Routes
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.viewmodel.KnowledgePlannerViewModel
import com.example.viewmodel.MemoryVaultViewModel
import com.example.viewmodel.StudioViewModel
import kotlinx.coroutines.flow.MutableStateFlow

private val BottomTabs = listOf(
    GlassBottomTab(Routes.ROUTE_HUB, "Hub", Icons.Filled.BubbleChart, Icons.Outlined.BubbleChart),
    GlassBottomTab(Routes.ROUTE_VAULT, "Vault", Icons.Filled.PermMedia, Icons.Outlined.PermMedia),
    GlassBottomTab(Routes.ROUTE_STUDIO, "Studio", Icons.Filled.AutoAwesomeMosaic, Icons.Outlined.AutoAwesomeMosaic),
    GlassBottomTab(Routes.ROUTE_PLANNER, "Planner", Icons.Filled.EventNote, Icons.Outlined.EventNote)
)

class MainActivity : ComponentActivity() {
    private val pendingRouteFlow = MutableStateFlow<String?>(null)
    private var clipboardManager: ClipboardManager? = null
    private var wasInMultiWindow = false
    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        ClipboardAutoSync.syncAsync(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        runCatching { clipboardManager?.addPrimaryClipChangedListener(clipChangedListener) }
        pendingRouteFlow.value = intent?.getStringExtra(Routes.EXTRA_TARGET_ROUTE)
        syncMultiWindowState(isInMultiWindowMode, emitCue = isInMultiWindowMode)
        setContent {
            val pendingRoute by pendingRouteFlow.collectAsStateWithLifecycle()
            ActionBubbleApp(
                pendingRoute = pendingRoute,
                onPendingRouteConsumed = { pendingRouteFlow.value = null }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        syncMultiWindowState(isInMultiWindowMode, emitCue = false)
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        syncMultiWindowState(isInMultiWindowMode, emitCue = isInMultiWindowMode)
    }

    private fun syncMultiWindowState(inMultiWindow: Boolean, emitCue: Boolean) {
        val exitedMultiWindow = wasInMultiWindow && !inMultiWindow
        wasInMultiWindow = inMultiWindow
        EdgeOverlayStatus.setAppInMultiWindow(inMultiWindow)
        if (emitCue && inMultiWindow) {
            EdgeOverlayStatus.notifyFloatingWindowCue(
                packageName = "split:$packageName",
                label = "Split Screen",
                bounds = null,
                isSplitScreen = true
            )
        } else if (exitedMultiWindow) {
            EdgeOverlayStatus.requestHideFloatingClose()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            ClipboardAutoSync.syncAsync(this)
        }
    }

    override fun onDestroy() {
        EdgeOverlayStatus.setAppInMultiWindow(false)
        runCatching { clipboardManager?.removePrimaryClipChangedListener(clipChangedListener) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(Routes.EXTRA_TARGET_ROUTE)?.let { route ->
            pendingRouteFlow.value = route
        }
    }
}

@Composable
fun ActionBubbleApp(
    pendingRoute: String? = null,
    onPendingRouteConsumed: () -> Unit = {},
    studioVm: StudioViewModel = viewModel(),
    vaultVm: MemoryVaultViewModel = viewModel(),
    plannerVm: KnowledgePlannerViewModel = viewModel()
) {
    val settings by studioVm.settings.collectAsStateWithLifecycle()
    val workflows by studioVm.workflows.collectAsStateWithLifecycle()
    val visualMemories by vaultVm.allVisualMemories.collectAsStateWithLifecycle()
    val filteredVisuals by vaultVm.filteredVisualMemories.collectAsStateWithLifecycle()
    val searchQuery by vaultVm.searchQuery.collectAsStateWithLifecycle()
    val selectedColorFamily by vaultVm.selectedColorFamily.collectAsStateWithLifecycle()
    val selectedCategory by vaultVm.selectedCategory.collectAsStateWithLifecycle()
    val voiceMemos by vaultVm.voiceMemos.collectAsStateWithLifecycle()
    val audioState by vaultVm.audioState.collectAsStateWithLifecycle()
    val patterns by vaultVm.patternPresets.collectAsStateWithLifecycle()

    val routines by plannerVm.routines.collectAsStateWithLifecycle()
    val routineLogs by plannerVm.routineLogs.collectAsStateWithLifecycle()
    val notes by plannerVm.notes.collectAsStateWithLifecycle()
    val remindersCapsules by plannerVm.remindersCapsules.collectAsStateWithLifecycle()
    val colorFontPresets by plannerVm.colorFontPresets.collectAsStateWithLifecycle()
    val extractedPalette by plannerVm.extractedPalette.collectAsStateWithLifecycle()
    val clipboardPins by plannerVm.clipboardPins.collectAsStateWithLifecycle()
    val exportedPdfs by vaultVm.exportedPdfs.collectAsStateWithLifecycle()
    val isGeneratingPdf by vaultVm.isGeneratingPdf.collectAsStateWithLifecycle()

    val activeWorkflowRun by studioVm.activeWorkflowRun.collectAsStateWithLifecycle()
    val studioBanner by studioVm.statusBanner.collectAsStateWithLifecycle()
    val vaultToast by vaultVm.toastMessage.collectAsStateWithLifecycle()
    val plannerMsg by plannerVm.message.collectAsStateWithLifecycle()
    val isGlobalOverlayRunning by EdgeOverlayStatus.isAnyOverlayActive.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.ROUTE_HUB
    val snackbarHostState = remember { SnackbarHostState() }
    var showQuickNoteDialog by remember { mutableStateOf(false) }
    var isVaultUnlocked by remember { mutableStateOf(false) }

    LaunchedEffect(settings.vaultLockEnabled) {
        if (!settings.vaultLockEnabled) {
            isVaultUnlocked = false
        }
    }

    LaunchedEffect(studioBanner, vaultToast, plannerMsg) {
        val msg = studioBanner ?: vaultToast ?: plannerMsg
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            studioVm.clearStatusBanner()
            vaultVm.clearToast()
            plannerVm.clearMessage()
        }
    }

    fun navigateToRoute(route: String) {
        if (BottomTabs.any { it.route == route }) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        } else {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(pendingRoute) {
        val target = pendingRoute
        if (!target.isNullOrBlank()) {
            navigateToRoute(target)
            onPendingRouteConsumed()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> studioVm.syncGlobalOverlay()
                Lifecycle.Event.ON_STOP -> {
                    val changingConfig = context.findActivity()?.isChangingConfigurations == true
                    if (!changingConfig) {
                        isVaultUnlocked = false
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isTopLevelTab = BottomTabs.any { it.route == currentRoute }

    ActionBubbleTheme(
        themeMode = settings.themeMode,
        accentHex = settings.accentHex,
        displayFontKey = settings.displayFontKey
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            GlassAmbientBackdrop(modifier = Modifier.fillMaxSize())
            Scaffold(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (isTopLevelTab) {
                        GlassFloatingBottomBar(
                            tabs = BottomTabs,
                            currentRoute = currentRoute,
                            onSelect = ::navigateToRoute
                        )
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = Routes.ROUTE_HUB,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    composable(Routes.ROUTE_HUB) {
                        HubScreen(
                            settings = settings,
                            workflows = workflows,
                            visualMemories = visualMemories,
                            voiceMemos = voiceMemos,
                            routines = routines,
                            routineLogs = routineLogs,
                            notes = notes,
                            remindersCapsules = remindersCapsules,
                            clipboardPins = clipboardPins,
                            exportedPdfs = exportedPdfs,
                            onNavigate = ::navigateToRoute,
                            onRunWorkflow = studioVm::startWorkflow,
                            onToggleBubble = studioVm::setBubbleEnabled,
                            onToggleThemeMode = {
                                val nextMode = if (settings.themeMode == "LIGHT") "DARK" else "LIGHT"
                                studioVm.setThemeMode(nextMode)
                            }
                        )
                    }

                    composable(Routes.ROUTE_VAULT) {
                        VaultLockGate(
                            isLocked = settings.vaultLockEnabled && !isVaultUnlocked,
                            sectionName = "Memory & Asset Vault",
                            showBackButton = false,
                            onUnlocked = { isVaultUnlocked = true }
                        ) {
                            VaultHubScreen(
                                visualMemories = visualMemories,
                                voiceMemos = voiceMemos,
                                exportedPdfs = exportedPdfs,
                                vaultLockEnabled = settings.vaultLockEnabled,
                                onToggleVaultLock = { enabled ->
                                    if (enabled) isVaultUnlocked = true
                                    studioVm.setVaultLockEnabled(enabled)
                                },
                                onLockNow = { isVaultUnlocked = false },
                                onNavigate = ::navigateToRoute
                            )
                        }
                    }

                    composable(Routes.ROUTE_STUDIO) {
                        StudioHubScreen(
                            patterns = patterns,
                            onNavigate = ::navigateToRoute
                        )
                    }

                    composable(Routes.ROUTE_PLANNER) {
                        PlannerHubScreen(
                            routines = routines,
                            notes = notes,
                            workflows = workflows,
                            remindersCapsules = remindersCapsules,
                            clipboardPins = clipboardPins,
                            onNavigate = ::navigateToRoute
                        )
                    }

                    composable(Routes.ROUTE_VISUAL_MEMORY) {
                        VaultLockGate(
                            isLocked = settings.vaultLockEnabled && !isVaultUnlocked,
                            sectionName = "Visual Memory",
                            onUnlocked = { isVaultUnlocked = true },
                            onBack = { navController.popBackStack() }
                        ) {
                            VisualMemoryScreen(
                                memories = filteredVisuals,
                                searchQuery = searchQuery,
                                selectedColorFamily = selectedColorFamily,
                                selectedCategory = selectedCategory,
                                onSearchChange = vaultVm::updateSearchQuery,
                                onColorFamilySelect = vaultVm::selectColorFamily,
                                onCategorySelect = vaultVm::selectCategory,
                                onImportUri = vaultVm::importScreenshotUri,
                                onSaveSketch = vaultVm::saveSketchBitmap,
                                onToggleFavorite = vaultVm::toggleVisualFavorite,
                                onUpdateMetadata = vaultVm::updateVisualMetadata,
                                onScanOcr = vaultVm::scanOcrForExisting,
                                onDelete = vaultVm::deleteVisualMemory,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    composable(Routes.ROUTE_VOICE_RECORDER) {
                        VoiceRecorderScreen(
                            audioState = audioState,
                            memos = voiceMemos,
                            onStartRecording = vaultVm::startRecording,
                            onStopAndSaveRecording = vaultVm::stopAndSaveRecording,
                            onTogglePlay = vaultVm.audioEngine::togglePlay,
                            onToggleFavorite = vaultVm::toggleVoiceFavorite,
                            onDelete = vaultVm::deleteVoiceMemo,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_SCREEN_SPLIT) {
                        ScreenSplitScreen(
                            visualMemories = visualMemories,
                            patterns = patterns,
                            savedSplitPairs = settings.splitPairs,
                            savedFloatingApps = settings.floatingApps,
                            onSaveSplitPair = studioVm::saveSplitPair,
                            onDeleteSplitPair = studioVm::deleteSplitPair,
                            onSaveFloatingApp = studioVm::saveFloatingApp,
                            onDeleteFloatingApp = studioVm::deleteFloatingApp,
                            onQuickSaveNote = { title, body ->
                                studioVm.quickSaveNote(title, body, "Split Notes")
                            },
                            onEnableGlobalOverlay = { studioVm.setGlobalOverlayEnabled(true) },
                            onOpenEdgeSettings = { navigateToRoute(Routes.ROUTE_BUBBLE_SETTINGS) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_ROUTINE_ANALYZER) {
                        RoutineAnalyzerScreen(
                            routines = routines,
                            logs = routineLogs,
                            todayEpochDay = plannerVm.todayEpochDay(),
                            onAddRoutine = plannerVm::addRoutine,
                            onLogSession = plannerVm::logRoutineSession,
                            onDeleteRoutine = plannerVm::deleteRoutine,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_MEASURE_MATE) {
                        MeasureMateScreen(
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_PATTERN_LAB) {
                        PatternLabScreen(
                            presets = patterns,
                            onSavePreset = vaultVm::saveAndExportPattern,
                            onDeletePreset = vaultVm::deletePatternPreset,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_ASSET_MANAGER) {
                        VaultLockGate(
                            isLocked = settings.vaultLockEnabled && !isVaultUnlocked,
                            sectionName = "Digital Asset Manager",
                            onUnlocked = { isVaultUnlocked = true },
                            onBack = { navController.popBackStack() }
                        ) {
                            AssetManagerScreen(
                                visualMemories = visualMemories,
                                voiceMemos = voiceMemos,
                                patterns = patterns,
                                exportedPdfs = exportedPdfs,
                                onImportUri = vaultVm::importScreenshotUri,
                                onDeleteVisual = vaultVm::deleteVisualMemory,
                                onDeleteVoice = vaultVm::deleteVoiceMemo,
                                onDeletePdf = vaultVm::deletePdf,
                                onExportBackup = vaultVm::exportOfflineBackup,
                                onRestoreBackup = vaultVm::restoreOfflineBackup,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    composable(Routes.ROUTE_KNOWLEDGE_BASE) {
                        VaultLockGate(
                            isLocked = settings.vaultLockEnabled && !isVaultUnlocked,
                            sectionName = "Knowledge Base",
                            onUnlocked = { isVaultUnlocked = true },
                            onBack = { navController.popBackStack() }
                        ) {
                            KnowledgeBaseScreen(
                                notes = notes,
                                onSaveNote = plannerVm::saveNote,
                                onTogglePin = plannerVm::toggleNotePin,
                                onDeleteNote = plannerVm::deleteNote,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    composable(Routes.ROUTE_MINI_WORKFLOW) {
                        MiniWorkflowScreen(
                            workflows = workflows,
                            onRunWorkflow = studioVm::startWorkflow,
                            onCreateWorkflow = studioVm::saveMiniWorkflow,
                            onDeleteWorkflow = studioVm::deleteMiniWorkflow,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_TIME_CAPSULE) {
                        VaultLockGate(
                            isLocked = settings.vaultLockEnabled && !isVaultUnlocked,
                            sectionName = "Time Capsule",
                            onUnlocked = { isVaultUnlocked = true },
                            onBack = { navController.popBackStack() }
                        ) {
                            TimeCapsuleScreen(
                                items = remindersCapsules,
                                onCreateItem = plannerVm::createReminderOrCapsule,
                                onToggleComplete = plannerVm::toggleReminderComplete,
                                onUnlockCapsule = plannerVm::unlockCapsule,
                                onDeleteItem = plannerVm::deleteReminderCapsule,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    composable(Routes.ROUTE_COLOR_FONT_LAB) {
                        ColorFontLabScreen(
                            presets = colorFontPresets,
                            extractedPalette = extractedPalette,
                            currentAccentHex = settings.accentHex,
                            currentFontKey = settings.displayFontKey,
                            onExtractFromUri = plannerVm::extractColorsFromUri,
                            onSavePreset = plannerVm::saveColorFontPreset,
                            onDeletePreset = plannerVm::deleteColorFontPreset,
                            onApplyTheme = studioVm::applyThemeCustomization,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_BUBBLE_SETTINGS) {
                        BubbleSettingsScreen(
                            settings = settings,
                            onBack = { navController.popBackStack() },
                            onToggleBubble = studioVm::setBubbleEnabled,
                            onToggleGlobalOverlay = studioVm::setGlobalOverlayEnabled,
                            onToggleNotificationFreeMode = studioVm::setNotificationFreeEdgeMode,
                            onToggleVaultLock = { enabled ->
                                if (enabled) isVaultUnlocked = true
                                studioVm.setVaultLockEnabled(enabled)
                            },
                            onSetEdgeSide = { side ->
                                studioVm.setEdgePosition(side, settings.edgeYFraction)
                            },
                            onToggleAction = studioVm::toggleBubbleAction,
                            onMoveAction = studioVm::moveBubbleAction,
                            onResetActions = studioVm::resetBubbleActions,
                            onSetThemeMode = studioVm::setThemeMode,
                            onSetPanelOpacity = studioVm::setEdgePanelOpacity,
                            onSetHandleSize = studioVm::setEdgeHandleSize,
                            onSetHandleColor = studioVm::setEdgeHandleColor,
                            onSetPanelDisplayMode = studioVm::setEdgePanelDisplayMode
                        )
                    }

                    composable(Routes.ROUTE_CLIPBOARD_PINBOARD) {
                        ClipboardPinboardScreen(
                            pins = clipboardPins,
                            onSavePin = plannerVm::saveClipboardPin,
                            onTogglePin = plannerVm::toggleClipboardPin,
                            onDeletePin = plannerVm::deleteClipboardPin,
                            onSendToNote = { title, content ->
                                studioVm.quickSaveNote(title, content, "Clipboard Clips")
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_IMAGE_TO_PDF) {
                        ImageToPdfScreen(
                            visualMemories = visualMemories,
                            exportedPdfs = exportedPdfs,
                            isGenerating = isGeneratingPdf,
                            onGeneratePdf = vaultVm::generatePdfFromSelection,
                            onDeletePdf = vaultVm::deletePdf,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.ROUTE_SCREEN_RECORDER) {
                        ScreenRecorderScreen(
                            onBack = { navController.popBackStack() },
                            onOpenEdgeSettings = { navigateToRoute(Routes.ROUTE_BUBBLE_SETTINGS) }
                        )
                    }
                }
            }

            // Slim Side Edge Handle + Slide-Out Side Edge Action Panel (auto-yields to Global Overlay when active)
            FloatingActionBubbleOverlay(
                enabled = settings.bubbleEnabled && !isGlobalOverlayRunning,
                edgeSide = settings.edgeSide,
                edgeYFraction = settings.edgeYFraction,
                panelOpacity = settings.edgePanelOpacity,
                handleWidthDp = settings.edgeHandleWidthDp,
                handleHeightDp = settings.edgeHandleHeightDp,
                handleColorHex = settings.edgeHandleColorHex,
                panelDisplayMode = settings.edgePanelDisplayMode,
                activeActionKeys = settings.bubbleActions,
                splitPairs = settings.splitPairs,
                floatingApps = settings.floatingApps,
                clipboardPins = clipboardPins,
                onEdgePositionChanged = studioVm::setEdgePosition,
                onCycleDisplayMode = {
                    val nextMode = when (settings.edgePanelDisplayMode) {
                        "FULL" -> "COMPACT"
                        "COMPACT" -> "ICON_ONLY"
                        else -> "FULL"
                    }
                    studioVm.setEdgePanelDisplayMode(nextMode)
                },
                onNavigate = ::navigateToRoute,
                onQuickNoteClick = { showQuickNoteDialog = true },
                onCustomizeClick = { navigateToRoute(Routes.ROUTE_BUBBLE_SETTINGS) },
                onStatusMessage = studioVm::showStatus
            )

            if (showQuickNoteDialog) {
                QuickNoteBubbleDialog(
                    onDismiss = { showQuickNoteDialog = false },
                    onSave = { title, body -> studioVm.quickSaveNote(title, body) }
                )
            }

            activeWorkflowRun?.let { workflow ->
                WorkflowRunnerDialog(
                    workflow = workflow,
                    onDismiss = studioVm::dismissWorkflowRunner,
                    onExecuteStep = { stepCode ->
                        if (stepCode == "LOG_FOCUS_ROUTINE") {
                            routines.firstOrNull()?.let { r ->
                                plannerVm.logRoutineSession(r, 25)
                            }
                        } else {
                            routeForStep(stepCode)?.let { targetRoute ->
                                studioVm.dismissWorkflowRunner()
                                navigateToRoute(targetRoute)
                            }
                        }
                    }
                )
            }
        }
    }
}
