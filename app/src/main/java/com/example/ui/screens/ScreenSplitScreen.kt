package com.example.ui.screens

import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.PatternPresetEntity
import com.example.data.local.VisualMemoryEntity
import com.example.overlay.ActionBubbleAccessibilityService
import com.example.overlay.EdgeOverlayStatus
import com.example.split.AndroidSplitHelper
import com.example.split.AndroidSplitHelper.findActivity
import com.example.split.FloatingAppItem
import com.example.split.FloatingLaunchResult
import com.example.split.InstalledAppInfo
import com.example.split.SplitAppPair
import com.example.split.SplitLaunchResult
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.PatternCanvasPreview
import com.example.ui.components.StudioTopBar
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.roundToInt

private val SplitPaneModes = listOf(
    "VISUAL" to "Visual Memory",
    "NOTE" to "Knowledge Note",
    "RULER" to "Measure Ruler",
    "PATTERN" to "Pattern Preview",
    "TIMER" to "Focus Timer"
)

@Composable
fun ScreenSplitScreen(
    visualMemories: List<VisualMemoryEntity>,
    patterns: List<PatternPresetEntity>,
    savedSplitPairs: List<SplitAppPair>,
    savedFloatingApps: List<FloatingAppItem> = emptyList(),
    onSaveSplitPair: (SplitAppPair) -> Unit,
    onDeleteSplitPair: (String) -> Unit,
    onSaveFloatingApp: (FloatingAppItem) -> Unit = {},
    onDeleteFloatingApp: (String) -> Unit = {},
    onQuickSaveNote: (String, String) -> Unit,
    onEnableGlobalOverlay: () -> Unit = {},
    onOpenEdgeSettings: () -> Unit = {},
    onBack: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Split & Floating Studio",
            subtitle = "2-App Split, Floating Pop-up & Dual Pane",
            onBack = onBack
        )

        TabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                text = { Text("2-App Split") },
                icon = { Icon(Icons.Default.Apps, contentDescription = null) }
            )
            Tab(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                text = { Text("Floating Apps") },
                icon = { Icon(Icons.Default.PictureInPictureAlt, contentDescription = null) }
            )
            Tab(
                selected = activeTab == 2,
                onClick = { activeTab = 2 },
                text = { Text("Dual Pane") },
                icon = { Icon(Icons.Default.Splitscreen, contentDescription = null) }
            )
        }

        when (activeTab) {
            0 -> AndroidTwoAppSplitTab(
                savedSplitPairs = savedSplitPairs,
                onSaveSplitPair = onSaveSplitPair,
                onDeleteSplitPair = onDeleteSplitPair
            )
            1 -> FloatingAppsLauncherTab(
                savedFloatingApps = savedFloatingApps,
                onSaveFloatingApp = onSaveFloatingApp,
                onDeleteFloatingApp = onDeleteFloatingApp,
                onEnableGlobalOverlay = onEnableGlobalOverlay,
                onOpenEdgeSettings = onOpenEdgeSettings
            )
            else -> InAppDualPaneWorkspace(
                visualMemories = visualMemories,
                patterns = patterns,
                onQuickSaveNote = onQuickSaveNote,
                onCloseDualPane = { activeTab = 0 }
            )
        }
    }
}

@Composable
private fun FloatingAppsLauncherTab(
    savedFloatingApps: List<FloatingAppItem>,
    onSaveFloatingApp: (FloatingAppItem) -> Unit,
    onDeleteFloatingApp: (String) -> Unit,
    onEnableGlobalOverlay: () -> Unit,
    onOpenEdgeSettings: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val isOverlayHostActive by EdgeOverlayStatus.isAnyOverlayActive.collectAsStateWithLifecycle()

    var hasFreeform by remember { mutableStateOf(AndroidSplitHelper.isFreeformSupported(context)) }
    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    var sizePreset by remember { mutableStateOf("MEDIUM") }
    var customWidthPct by remember { mutableFloatStateOf(78f) }
    var customHeightPct by remember { mutableFloatStateOf(56f) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    val activeSizePreset = remember(sizePreset, customWidthPct, customHeightPct) {
        if (sizePreset == "CUSTOM") {
            "CUSTOM:${customWidthPct.roundToInt().coerceIn(45, 92)}x${customHeightPct.roundToInt().coerceIn(35, 86)}"
        } else {
            sizePreset
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasFreeform = AndroidSplitHelper.isFreeformSupported(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        installedApps = AndroidSplitHelper.loadLaunchableApps(context)
        loadingApps = false
    }

    fun launchPopMiniStudioOverlay() {
        val canOverlayHost = Settings.canDrawOverlays(context) || ActionBubbleAccessibilityService.isEnabled(context)
        if (isOverlayHostActive) {
            EdgeOverlayStatus.requestOpenMiniPad()
            statusMsg = "Floating Mini-Pad active"
        } else if (canOverlayHost) {
            onEnableGlobalOverlay()
            coroutineScope.launch {
                delay(420L)
                EdgeOverlayStatus.requestOpenMiniPad()
                statusMsg = "Floating Mini-Pad active"
            }
        } else {
            Toast.makeText(
                context,
                "Overlay permission required",
                Toast.LENGTH_SHORT
            ).show()
            onOpenEdgeSettings()
        }
    }

    fun handleFloatApp(packageName: String, label: String, preset: String) {
        if (packageName == context.packageName) {
            launchPopMiniStudioOverlay()
            return
        }
        statusMsg = when (val res = AndroidSplitHelper.launchAppFloating(context, packageName, label, preset)) {
            is FloatingLaunchResult.LaunchedFloating -> res.message
            is FloatingLaunchResult.RequiresFreeformHint -> res.message
            is FloatingLaunchResult.Error -> res.message
        }
    }

    val pinnedPackages = remember(savedFloatingApps) {
        savedFloatingApps.map { it.packageName }.toSet()
    }
    val filteredFloatingApps = remember(installedApps, search) {
        val q = search.trim().lowercase()
        if (q.isBlank()) installedApps else installedApps.filter { it.label.lowercase().contains(q) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (hasFreeform) EmeraldMint.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (hasFreeform) EmeraldMint else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                            RoundedCornerShape(20.dp)
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (hasFreeform) "FLOATING WINDOW READY" else "FREEFORM WINDOW",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasFreeform) EmeraldMint else ElectricIndigo
                    )
                    Text(
                        text = if (hasFreeform) "Freeform mode enabled" else "Freeform mode disabled",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!hasFreeform) {
                        OutlinedButton(
                            onClick = {
                                val opened = AndroidSplitHelper.openFreeformDeveloperSettings(context)
                                if (!opened) {
                                    statusMsg = "Developer Options unavailable"
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Enable freeform windows",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_freeform_dev_settings_btn")
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Enable Freeform")
                        }
                    }
                    Button(
                        onClick = { launchPopMiniStudioOverlay() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("launch_floating_mini_pad_btn")
                    ) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Mini-Pad")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "SMALL" to "Compact",
                            "MEDIUM" to "Medium",
                            "TALL" to "Tall",
                            "CUSTOM" to "Custom"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = sizePreset == key,
                                onClick = {
                                    sizePreset = key
                                    when (key) {
                                        "SMALL" -> {
                                            customWidthPct = 68f
                                            customHeightPct = 46f
                                        }
                                        "MEDIUM" -> {
                                            customWidthPct = 78f
                                            customHeightPct = 56f
                                        }
                                        "TALL" -> {
                                            customWidthPct = 84f
                                            customHeightPct = 72f
                                        }
                                    }
                                },
                                label = {
                                    Text(
                                        label,
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelSmall,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (sizePreset == "CUSTOM") {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Width: ${customWidthPct.roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Height: ${customHeightPct.roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Slider(
                                value = customWidthPct,
                                onValueChange = { customWidthPct = it },
                                valueRange = 45f..92f,
                                modifier = Modifier.testTag("floating_custom_width_slider")
                            )
                            Slider(
                                value = customHeightPct,
                                onValueChange = { customHeightPct = it },
                                valueRange = 35f..86f,
                                modifier = Modifier.testTag("floating_custom_height_slider")
                            )
                        }
                    }
                }
            }
        }

        statusMsg?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { statusMsg = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        if (savedFloatingApps.isNotEmpty()) {
            item {
                Text("Pinned Floating Apps (${savedFloatingApps.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(savedFloatingApps, key = { "pinned_float_${it.packageName}" }) { app ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, tint = ElectricIndigo)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                AndroidSplitHelper.formatSizePresetLabel(app.sizePreset),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FilledTonalButton(onClick = {
                            handleFloatApp(app.packageName, app.label, app.sizePreset)
                        }) {
                            Text("Float")
                        }
                        IconButton(onClick = { onDeleteFloatingApp(app.packageName) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Unpin", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search apps...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (loadingApps) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            items(filteredFloatingApps, key = { "float_avail_${it.packageName}" }) { app ->
                val isPinned = app.packageName in pinnedPackages
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (app.iconBitmap != null) {
                            Image(
                                bitmap = app.iconBitmap.asImageBitmap(),
                                contentDescription = app.label,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        } else {
                            Icon(Icons.Default.Android, contentDescription = app.label, modifier = Modifier.size(38.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = {
                            if (isPinned) onDeleteFloatingApp(app.packageName)
                            else onSaveFloatingApp(FloatingAppItem(app.packageName, app.label, activeSizePreset))
                        }) {
                            Icon(
                                imageVector = if (isPinned) Icons.Default.PushPin else Icons.Default.AddCircleOutline,
                                contentDescription = if (isPinned) "Unpin from Edge Panel" else "Pin to Edge Panel",
                                tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = {
                            handleFloatApp(app.packageName, app.label, activeSizePreset)
                        }) {
                            Text("Float")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidTwoAppSplitTab(
    savedSplitPairs: List<SplitAppPair>,
    onSaveSplitPair: (SplitAppPair) -> Unit,
    onDeleteSplitPair: (String) -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val appInMultiWindow by EdgeOverlayStatus.isAppInMultiWindow.collectAsStateWithLifecycle()
    val isInMultiWindow = appInMultiWindow || activity?.isInMultiWindowMode == true

    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(true) }
    var app1 by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var app2 by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var pickingForSlot by remember { mutableStateOf<Int?>(null) }
    var pairName by remember { mutableStateOf("") }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var searchAppsQuery by remember { mutableStateOf("") }
    var customSplitRatio by remember { mutableFloatStateOf(0.50f) }

    LaunchedEffect(Unit) {
        installedApps = AndroidSplitHelper.loadLaunchableApps(context)
        loadingApps = false
        if (app1 == null) {
            app1 = installedApps.firstOrNull { it.packageName == context.packageName }
                ?: installedApps.firstOrNull()
        }
        if (app2 == null) {
            app2 = installedApps.firstOrNull { it.packageName != context.packageName }
        }
    }

    val filteredSplitApps = remember(installedApps, searchAppsQuery) {
        val q = searchAppsQuery.trim().lowercase()
        if (q.isBlank()) installedApps else installedApps.filter { it.label.lowercase().contains(q) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Multi-window Status Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isInMultiWindow) EmeraldMint.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (isInMultiWindow) EmeraldMint else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            RoundedCornerShape(20.dp)
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isInMultiWindow) Icons.Default.CheckCircle else Icons.Default.Splitscreen,
                            contentDescription = null,
                            tint = if (isInMultiWindow) EmeraldMint else CyanTeal
                        )
                        Text(
                            text = if (isInMultiWindow) "SPLIT-SCREEN ACTIVE" else "2-APP SPLIT",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isInMultiWindow) EmeraldMint else CyanTeal
                        )
                    }
                    Text(
                        text = if (isInMultiWindow) "Split-screen active" else "Select two apps to pair",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isInMultiWindow) {
                        val accConnected by ActionBubbleAccessibilityService.isConnected.collectAsStateWithLifecycle()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    val acc = ActionBubbleAccessibilityService.instance
                                    if (acc != null) {
                                        acc.closeSplitScreen(null) { closed ->
                                            if (!closed) {
                                                feedbackMessage = "Drag split bar to edge to close"
                                            }
                                        }
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Enable Accessibility to auto-close split",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        ActionBubbleAccessibilityService.openAccessibilitySettings(context)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("close_split_screen_btn")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (accConnected) "Close Split" else "Exit Split (Enable)")
                            }
                            if (!accConnected && activity != null) {
                                OutlinedButton(
                                    onClick = { activity.finishAndRemoveTask() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("close_this_pane_btn")
                                ) {
                                    Text("Close This App")
                                }
                            }
                        }
                    }
                }
            }
        }

        feedbackMessage?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { feedbackMessage = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // 2-App Split Pair Builder
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Pair Apps", style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppSlotCard(
                            slotLabel = "PRIMARY",
                            app = app1,
                            accent = CyanTeal,
                            modifier = Modifier.weight(1f),
                            onClick = { pickingForSlot = 1 }
                        )
                        Icon(
                            imageVector = Icons.Default.CompareArrows,
                            contentDescription = "Split with",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        AppSlotCard(
                            slotLabel = "ADJACENT",
                            app = app2,
                            accent = ElectricIndigo,
                            modifier = Modifier.weight(1f),
                            onClick = { pickingForSlot = 2 }
                        )
                    }

                    OutlinedTextField(
                        value = pairName,
                        onValueChange = { pairName = it },
                        label = { Text("Pair Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val a1 = app1 ?: return@OutlinedButton
                                val a2 = app2 ?: return@OutlinedButton
                                val autoName = pairName.trim().ifBlank { "${a1.label} + ${a2.label}" }
                                onSaveSplitPair(
                                    SplitAppPair(
                                        id = UUID.randomUUID().toString(),
                                        name = autoName,
                                        primaryPackage = a1.packageName,
                                        primaryLabel = a1.label,
                                        secondaryPackage = a2.packageName,
                                        secondaryLabel = a2.label
                                    )
                                )
                                pairName = ""
                            },
                            enabled = app1 != null && app2 != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Pair")
                        }

                        Button(
                            onClick = {
                                val a1 = app1 ?: return@Button
                                val a2 = app2 ?: return@Button
                                val res = AndroidSplitHelper.launchTwoAppsInSplit(
                                    context = context,
                                    primaryPackage = a1.packageName,
                                    primaryLabel = a1.label,
                                    secondaryPackage = a2.packageName,
                                    secondaryLabel = a2.label
                                )
                                feedbackMessage = when (res) {
                                    is SplitLaunchResult.LaunchedAdjacent -> res.message
                                    is SplitLaunchResult.RequiresSystemSplitHint -> res.message
                                    is SplitLaunchResult.Error -> res.message
                                }
                            },
                            enabled = app1 != null && app2 != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("launch_two_app_split_btn")
                        ) {
                            Icon(Icons.Default.Splitscreen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Launch Split")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val topPct = (customSplitRatio * 100f).roundToInt().coerceIn(15, 85)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Custom Freeform Ratio",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "$topPct% / ${100 - topPct}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricIndigo,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = customSplitRatio,
                            onValueChange = { customSplitRatio = it },
                            valueRange = 0.15f..0.85f,
                            modifier = Modifier.testTag("custom_freeform_split_slider")
                        )
                        FilledTonalButton(
                            onClick = {
                                val a1 = app1 ?: return@FilledTonalButton
                                val a2 = app2 ?: return@FilledTonalButton
                                val res = AndroidSplitHelper.launchTwoAppsFreeformSplit(
                                    context = context,
                                    primaryPackage = a1.packageName,
                                    primaryLabel = a1.label,
                                    secondaryPackage = a2.packageName,
                                    secondaryLabel = a2.label,
                                    topRatio = customSplitRatio
                                )
                                feedbackMessage = when (res) {
                                    is FloatingLaunchResult.LaunchedFloating -> res.message
                                    is FloatingLaunchResult.RequiresFreeformHint -> res.message
                                    is FloatingLaunchResult.Error -> res.message
                                }
                            },
                            enabled = app1 != null && app2 != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("launch_freeform_ratio_split_btn")
                        ) {
                            Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Free Resize Split ($topPct/${100 - topPct})")
                        }
                    }
                }
            }
        }

        // Saved Split Pairs
        if (savedSplitPairs.isNotEmpty()) {
            item {
                Text("Saved Pairs", style = MaterialTheme.typography.titleMedium)
            }
            items(savedSplitPairs, key = { it.id }) { pair ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Splitscreen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pair.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${pair.primaryLabel}  ⇄  ${pair.secondaryLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = {
                            val res = AndroidSplitHelper.launchTwoAppsInSplit(
                                context = context,
                                primaryPackage = pair.primaryPackage,
                                primaryLabel = pair.primaryLabel,
                                secondaryPackage = pair.secondaryPackage,
                                secondaryLabel = pair.secondaryLabel
                            )
                            feedbackMessage = when (res) {
                                is SplitLaunchResult.LaunchedAdjacent -> res.message
                                is SplitLaunchResult.RequiresSystemSplitHint -> res.message
                                is SplitLaunchResult.Error -> res.message
                            }
                        }) {
                            Text("Split")
                        }
                        IconButton(onClick = { onDeleteSplitPair(pair.id) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete pair", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // Quick Launch Any Installed App Adjacent
        item {
            Text("Installed Apps", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = searchAppsQuery,
                onValueChange = { searchAppsQuery = it },
                placeholder = { Text("Search apps...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (loadingApps) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            if (filteredSplitApps.isEmpty()) {
                item {
                    EmptyStudioState(
                        icon = Icons.Default.Apps,
                        title = "No matching apps",
                        tip = ""
                    )
                }
            } else {
                items(filteredSplitApps, key = { it.packageName }) { app ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                val res = AndroidSplitHelper.launchSingleAppAdjacent(context, app.packageName, app.label)
                                feedbackMessage = when (res) {
                                    is SplitLaunchResult.LaunchedAdjacent -> res.message
                                    is SplitLaunchResult.RequiresSystemSplitHint -> res.message
                                    is SplitLaunchResult.Error -> res.message
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (app.iconBitmap != null) {
                                Image(
                                    bitmap = app.iconBitmap.asImageBitmap(),
                                    contentDescription = app.label,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Icon(Icons.Default.Android, contentDescription = app.label, modifier = Modifier.size(38.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = "Open Adjacent",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    pickingForSlot?.let { slot ->
        AppPickerDialog(
            title = if (slot == 1) "Select App 1 (Primary)" else "Select App 2 (Adjacent)",
            apps = installedApps,
            onSelect = { chosen ->
                if (slot == 1) app1 = chosen else app2 = chosen
                pickingForSlot = null
            },
            onDismiss = { pickingForSlot = null }
        )
    }
}

@Composable
private fun AppSlotCard(
    slotLabel: String,
    app: InstalledAppInfo?,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.10f)
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(slotLabel, style = MaterialTheme.typography.labelSmall, color = accent, maxLines = 1)
            if (app?.iconBitmap != null) {
                Image(
                    bitmap = app.iconBitmap.asImageBitmap(),
                    contentDescription = app.label,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                )
            } else {
                Icon(Icons.Default.AddCircleOutline, contentDescription = "Pick app", tint = accent, modifier = Modifier.size(36.dp))
            }
            Text(
                text = app?.label ?: "Choose App",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppPickerDialog(
    title: String,
    apps: List<InstalledAppInfo>,
    onSelect: (InstalledAppInfo) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter { it.label.lowercase().contains(query.trim().lowercase()) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelect(app) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (app.iconBitmap != null) {
                                Image(
                                    bitmap = app.iconBitmap.asImageBitmap(),
                                    contentDescription = app.label,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun InAppDualPaneWorkspace(
    visualMemories: List<VisualMemoryEntity>,
    patterns: List<PatternPresetEntity>,
    onQuickSaveNote: (String, String) -> Unit,
    onCloseDualPane: () -> Unit = {}
) {
    var topPaneMode by remember { mutableStateOf("VISUAL") }
    var bottomPaneMode by remember { mutableStateOf("NOTE") }
    var splitRatio by remember { mutableFloatStateOf(0.46f) }
    var isDraggingDivider by remember { mutableStateOf(false) }
    var topPaneVisible by remember { mutableStateOf(true) }
    var bottomPaneVisible by remember { mutableStateOf(true) }
    var showTopPaneClose by remember { mutableStateOf(true) }
    var showBottomPaneClose by remember { mutableStateOf(true) }

    LaunchedEffect(showTopPaneClose) {
        if (showTopPaneClose) {
            delay(2800L)
            showTopPaneClose = false
        }
    }

    LaunchedEffect(showBottomPaneClose) {
        if (showBottomPaneClose) {
            delay(2800L)
            showBottomPaneClose = false
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 92.dp)
    ) {
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        Column(modifier = Modifier.fillMaxSize()) {
            if (!topPaneVisible || !bottomPaneVisible) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    AssistChip(
                        onClick = {
                            topPaneVisible = true
                            bottomPaneVisible = true
                            showTopPaneClose = true
                            showBottomPaneClose = true
                        },
                        leadingIcon = {
                            Icon(Icons.Default.ViewAgenda, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Restore 2-Pane") }
                    )
                }
            }

            if (topPaneVisible) {
                SplitPaneContainer(
                    label = "TOP PANE",
                    selectedMode = topPaneMode,
                    onModeSelect = { topPaneMode = it },
                    visualMemories = visualMemories,
                    patterns = patterns,
                    onQuickSaveNote = onQuickSaveNote,
                    showCloseBadge = showTopPaneClose,
                    onRevealCloseBadge = { showTopPaneClose = true },
                    onClosePane = {
                        showTopPaneClose = false
                        if (bottomPaneVisible) {
                            topPaneVisible = false
                        } else {
                            onCloseDualPane()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (bottomPaneVisible) splitRatio.coerceIn(0.12f, 0.88f) else 1f)
                )
            }

            if (topPaneVisible && bottomPaneVisible) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onLongPress = {
                                    showTopPaneClose = true
                                    showBottomPaneClose = true
                                },
                                onTap = {
                                    val next = !(showTopPaneClose || showBottomPaneClose)
                                    showTopPaneClose = next
                                    showBottomPaneClose = next
                                }
                            )
                        }
                        .pointerInput(totalHeightPx) {
                            detectDragGestures(
                                onDragStart = {
                                    isDraggingDivider = true
                                    showTopPaneClose = true
                                    showBottomPaneClose = true
                                },
                                onDragEnd = { isDraggingDivider = false },
                                onDragCancel = { isDraggingDivider = false }
                            ) { change, dragAmount ->
                                change.consume()
                                val deltaRatio = dragAmount.y / totalHeightPx
                                splitRatio = (splitRatio + deltaRatio).coerceIn(0.12f, 0.88f)
                            }
                        }
                        .testTag("screen_split_divider"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primary)
                    )

                    if (isDraggingDivider) {
                        val topPct = (splitRatio * 100f).roundToInt().coerceIn(12, 88)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp)
                        ) {
                            Text(
                                text = "$topPct% / ${100 - topPct}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            if (bottomPaneVisible) {
                SplitPaneContainer(
                    label = "BOTTOM PANE",
                    selectedMode = bottomPaneMode,
                    onModeSelect = { bottomPaneMode = it },
                    visualMemories = visualMemories,
                    patterns = patterns,
                    onQuickSaveNote = onQuickSaveNote,
                    showCloseBadge = showBottomPaneClose,
                    onRevealCloseBadge = { showBottomPaneClose = true },
                    onClosePane = {
                        showBottomPaneClose = false
                        if (topPaneVisible) {
                            bottomPaneVisible = false
                        } else {
                            onCloseDualPane()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (topPaneVisible) (1f - splitRatio).coerceIn(0.12f, 0.88f) else 1f)
                )
            }
        }
    }
}

@Composable
private fun SplitPaneContainer(
    label: String,
    selectedMode: String,
    onModeSelect: (String) -> Unit,
    visualMemories: List<VisualMemoryEntity>,
    patterns: List<PatternPresetEntity>,
    onQuickSaveNote: (String, String) -> Unit,
    showCloseBadge: Boolean,
    onRevealCloseBadge: () -> Unit,
    onClosePane: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val downPos = down.position
                    val timedOut = withTimeoutOrNull(420L) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val active = event.changes.firstOrNull { it.id == down.id }
                            if (active == null || !active.pressed) {
                                return@withTimeoutOrNull false
                            }
                            val movedDist = hypot(active.position.x - downPos.x, active.position.y - downPos.y)
                            if (movedDist > 24f) {
                                return@withTimeoutOrNull false
                            }
                        }
                    }
                    if (timedOut == null) {
                        onRevealCloseBadge()
                    }
                }
            },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
                items(SplitPaneModes) { (key, title) ->
                    FilterChip(
                        selected = selectedMode == key,
                        onClick = { onModeSelect(key) },
                        label = { Text(title) }
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Box(modifier = Modifier.fillMaxSize()) {
                when (selectedMode) {
                    "VISUAL" -> {
                        if (visualMemories.isEmpty()) {
                            Text(
                                "No visuals saved",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        } else {
                            var index by remember { mutableIntStateOf(0) }
                            val current = visualMemories[index.coerceIn(0, visualMemories.lastIndex)]
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(current.title, style = MaterialTheme.typography.labelLarge)
                                    Row {
                                        IconButton(
                                            onClick = { index = (index - 1).coerceAtLeast(0) },
                                            modifier = Modifier.size(30.dp)
                                        ) { Icon(Icons.Default.ChevronLeft, contentDescription = "Previous") }
                                        IconButton(
                                            onClick = { index = (index + 1).coerceAtMost(visualMemories.lastIndex) },
                                            modifier = Modifier.size(30.dp)
                                        ) { Icon(Icons.Default.ChevronRight, contentDescription = "Next") }
                                    }
                                }
                                AsyncImage(
                                    model = File(current.filePath),
                                    contentDescription = current.title,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }
                        }
                    }

                    "NOTE" -> {
                        var title by remember { mutableStateOf("") }
                        var body by remember { mutableStateOf("") }
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it },
                                    placeholder = { Text("Title") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(onClick = {
                                    onQuickSaveNote(title.ifBlank { "Split Screen Note" }, body)
                                    title = ""
                                    body = ""
                                }) {
                                    Text("Save")
                                }
                            }
                            OutlinedTextField(
                                value = body,
                                onValueChange = { body = it },
                                placeholder = { Text("Write a note...") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }

                    "RULER" -> CalibratedRulerPane(modifier = Modifier.fillMaxSize())

                    "PATTERN" -> {
                        val preset = patterns.firstOrNull() ?: PatternPresetEntity(name = "Studio Grid")
                        PatternCanvasPreview(
                            preset = preset,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    "TIMER" -> {
                        var secondsLeft by remember { mutableIntStateOf(25 * 60) }
                        var running by remember { mutableStateOf(false) }

                        LaunchedEffect(running) {
                            while (running && secondsLeft > 0) {
                                delay(1000L)
                                secondsLeft--
                            }
                            if (secondsLeft == 0) running = false
                        }

                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = OfflineMediaHelper.formatDuration(secondsLeft * 1000L),
                                style = MaterialTheme.typography.displayLarge
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { running = !running }) {
                                    Text(if (running) "Pause" else "Start 25m")
                                }
                                OutlinedButton(onClick = {
                                    running = false
                                    secondsLeft = 25 * 60
                                }) { Text("Reset") }
                            }
                        }
                    }
                }
            }
            }

            AnimatedVisibility(
                visible = showCloseBadge,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClosePane)
                        .testTag("dual_pane_close_${label.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 4.dp,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close $label",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
