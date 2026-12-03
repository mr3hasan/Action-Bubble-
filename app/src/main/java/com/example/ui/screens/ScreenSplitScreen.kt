package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.PatternPresetEntity
import com.example.data.local.VisualMemoryEntity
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
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID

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
                onDeleteFloatingApp = onDeleteFloatingApp
            )
            else -> InAppDualPaneWorkspace(
                visualMemories = visualMemories,
                patterns = patterns,
                onQuickSaveNote = onQuickSaveNote
            )
        }
    }
}

@Composable
private fun FloatingAppsLauncherTab(
    savedFloatingApps: List<FloatingAppItem>,
    onSaveFloatingApp: (FloatingAppItem) -> Unit,
    onDeleteFloatingApp: (String) -> Unit
) {
    val context = LocalContext.current
    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    var sizePreset by remember { mutableStateOf("MEDIUM") }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        installedApps = AndroidSplitHelper.loadLaunchableApps(context)
        loadingApps = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("FLOATING POP-UP WINDOW", style = MaterialTheme.typography.labelSmall, color = ElectricIndigo)
                    Text(
                        text = "Pick any app to launch in a floating window bounds or pin it to your Global Side Edge Panel for 1-tap floating over other apps.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("SMALL" to "Compact", "MEDIUM" to "Medium", "TALL" to "Tall").forEach { (key, label) ->
                            FilterChip(
                                selected = sizePreset == key,
                                onClick = { sizePreset = key },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f)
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
                Text("Pinned to Global Side Edge Panel (${savedFloatingApps.size})", style = MaterialTheme.typography.titleMedium)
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
                            Text("${app.sizePreset} window", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        FilledTonalButton(onClick = {
                            statusMsg = when (val res = AndroidSplitHelper.launchAppFloating(context, app.packageName, app.label, app.sizePreset)) {
                                is FloatingLaunchResult.LaunchedFloating -> res.message
                                is FloatingLaunchResult.RequiresFreeformHint -> res.message
                                is FloatingLaunchResult.Error -> res.message
                            }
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
                placeholder = { Text("Search apps to float or pin...") },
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
            val filtered = installedApps.filter {
                search.isBlank() || it.label.lowercase().contains(search.trim().lowercase())
            }
            items(filtered, key = { "float_avail_${it.packageName}" }) { app ->
                val isPinned = savedFloatingApps.any { it.packageName == app.packageName }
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
                            else onSaveFloatingApp(FloatingAppItem(app.packageName, app.label, sizePreset))
                        }) {
                            Icon(
                                imageVector = if (isPinned) Icons.Default.PushPin else Icons.Default.AddCircleOutline,
                                contentDescription = if (isPinned) "Unpin from Edge Panel" else "Pin to Edge Panel",
                                tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = {
                            statusMsg = when (val res = AndroidSplitHelper.launchAppFloating(context, app.packageName, app.label, sizePreset)) {
                                is FloatingLaunchResult.LaunchedFloating -> res.message
                                is FloatingLaunchResult.RequiresFreeformHint -> res.message
                                is FloatingLaunchResult.Error -> res.message
                            }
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
    val isInMultiWindow = activity?.isInMultiWindowMode == true

    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loadingApps by remember { mutableStateOf(true) }
    var app1 by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var app2 by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var pickingForSlot by remember { mutableStateOf<Int?>(null) }
    var pairName by remember { mutableStateOf("") }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var searchAppsQuery by remember { mutableStateOf("") }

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
                            text = if (isInMultiWindow) "ANDROID SPLIT-SCREEN ACTIVE" else "READY FOR 2-APP SPLIT",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isInMultiWindow) EmeraldMint else CyanTeal
                        )
                    }
                    Text(
                        text = if (isInMultiWindow) {
                            "Action Bubble is running in Split-Screen! Tap any app or Split Pair below to open it directly in the adjacent half."
                        } else {
                            "Choose 2 apps below and tap Launch Split. On standard phones, enter Split Screen once from Recents (app icon → Split screen) to pair Action Bubble side-by-side with any app."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                    Text("Pair Any Two Android Apps", style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppSlotCard(
                            slotLabel = "APP 1 (TOP / LEFT)",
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
                            slotLabel = "APP 2 (ADJACENT)",
                            app = app2,
                            accent = ElectricIndigo,
                            modifier = Modifier.weight(1f),
                            onClick = { pickingForSlot = 2 }
                        )
                    }

                    OutlinedTextField(
                        value = pairName,
                        onValueChange = { pairName = it },
                        label = { Text("Pair Name (optional)") },
                        placeholder = { Text("e.g., Study & Notes Split") },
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
                }
            }
        }

        // Saved Split Pairs
        if (savedSplitPairs.isNotEmpty()) {
            item {
                Text("Saved App Split Pairs", style = MaterialTheme.typography.titleMedium)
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
            Text("Installed Apps (Tap to Open Adjacent)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = searchAppsQuery,
                onValueChange = { searchAppsQuery = it },
                placeholder = { Text("Filter installed Android apps...") },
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
            val filtered = installedApps.filter {
                searchAppsQuery.isBlank() || it.label.lowercase().contains(searchAppsQuery.trim().lowercase())
            }
            if (filtered.isEmpty()) {
                item {
                    EmptyStudioState(
                        icon = Icons.Default.Apps,
                        title = "No matching apps found",
                        tip = "Try clearing the search query to see all launchable apps on your device."
                    )
                }
            } else {
                items(filtered, key = { it.packageName }) { app ->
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
    onQuickSaveNote: (String, String) -> Unit
) {
    var topPaneMode by remember { mutableStateOf("VISUAL") }
    var bottomPaneMode by remember { mutableStateOf("NOTE") }
    var splitRatio by remember { mutableFloatStateOf(0.46f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 92.dp)
    ) {
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        Column(modifier = Modifier.fillMaxSize()) {
            SplitPaneContainer(
                label = "TOP PANE",
                selectedMode = topPaneMode,
                onModeSelect = { topPaneMode = it },
                visualMemories = visualMemories,
                patterns = patterns,
                onQuickSaveNote = onQuickSaveNote,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(splitRatio.coerceIn(0.25f, 0.75f))
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .pointerInput(totalHeightPx) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaRatio = dragAmount.y / totalHeightPx
                            splitRatio = (splitRatio + deltaRatio).coerceIn(0.25f, 0.75f)
                        }
                    }
                    .testTag("screen_split_divider"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(58.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            SplitPaneContainer(
                label = "BOTTOM PANE",
                selectedMode = bottomPaneMode,
                onModeSelect = { bottomPaneMode = it },
                visualMemories = visualMemories,
                patterns = patterns,
                onQuickSaveNote = onQuickSaveNote,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight((1f - splitRatio).coerceIn(0.25f, 0.75f))
            )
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
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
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
                                "No screenshots saved yet. Import one in Visual Memory.",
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
                                    placeholder = { Text("Note title...") },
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
                                placeholder = { Text("Type notes while viewing top pane...") },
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
    }
}
