package com.example.ui.screens

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.StudioSettings
import com.example.tile.ActionBubbleTileService
import com.example.ui.components.StudioTopBar
import com.example.ui.components.glassPanelStyle
import com.example.ui.components.hexToColor
import com.example.ui.components.iconForBubbleAction
import com.example.ui.theme.glass
import com.example.viewmodel.AllBubbleActions
import com.example.viewmodel.MAX_EDGE_PANEL_ACTIONS
import com.example.viewmodel.MIN_EDGE_PANEL_ACTIONS
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun BubbleSettingsScreen(
    settings: StudioSettings,
    onBack: () -> Unit,
    onToggleBubble: (Boolean) -> Unit,
    onToggleGlobalOverlay: (Boolean) -> Unit = {},
    onSetEdgeSide: (String) -> Unit,
    onToggleAction: (String) -> Unit,
    onMoveAction: (String, Int) -> Unit = { _, _ -> },
    onResetActions: () -> Unit = {},
    onSetThemeMode: (String) -> Unit,
    onSetPanelOpacity: (Float) -> Unit = {},
    onSetHandleSize: (Float, Float) -> Unit = { _, _ -> },
    onSetHandleColor: (String) -> Unit = {},
    onSetPanelDisplayMode: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        hasOverlayPermission = Settings.canDrawOverlays(context)
        if (hasOverlayPermission) {
            onToggleGlobalOverlay(true)
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        if (Settings.canDrawOverlays(context)) {
            onToggleGlobalOverlay(true)
        } else {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            overlayPermissionLauncher.launch(intent)
        }
    }

    fun enableGlobalOverlayWithPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        if (Settings.canDrawOverlays(context)) {
            hasOverlayPermission = true
            onToggleGlobalOverlay(true)
        } else {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            overlayPermissionLauncher.launch(intent)
        }
    }

    val activeDefinitions = remember(settings.bubbleActions) {
        settings.bubbleActions.mapNotNull { key -> AllBubbleActions.firstOrNull { it.key == key } }
    }
    val availableDefinitions = remember(settings.bubbleActions) {
        AllBubbleActions.filterNot { settings.bubbleActions.contains(it.key) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Side Edge Action Panel",
            subtitle = "System-wide overlay, floating apps & quick tools",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = onResetActions,
                    modifier = Modifier.testTag("reset_bubble_actions_btn")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Reset default panel tools")
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Global Overlay Across All Apps Card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanelStyle(
                            cornerRadius = 22.dp,
                            accentTint = if (settings.globalOverlayEnabled && hasOverlayPermission) MaterialTheme.colorScheme.primary else null
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Work Over All Apps", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (hasOverlayPermission)
                                            "Overlay granted — Side Edge & Floating Pad work over any app"
                                        else
                                            "Grant 'Display over other apps' so Edge Panel works everywhere",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = settings.globalOverlayEnabled && hasOverlayPermission,
                                onCheckedChange = { checked ->
                                    if (checked) enableGlobalOverlayWithPermission()
                                    else onToggleGlobalOverlay(false)
                                },
                                modifier = Modifier.testTag("switch_global_overlay")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!hasOverlayPermission) {
                                Button(
                                    onClick = { enableGlobalOverlayWithPermission() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Grant Overlay Permission")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val sbm = context.getSystemService(StatusBarManager::class.java)
                                        sbm?.requestAddTileService(
                                            ComponentName(context, ActionBubbleTileService::class.java),
                                            context.getString(R.string.tile_label),
                                            Icon.createWithResource(context, R.drawable.ic_tile_action_bubble),
                                            ContextCompat.getMainExecutor(context)
                                        ) { status ->
                                            val msg = when (status) {
                                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Added 'Action Edge' Quick Settings tile!"
                                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "'Action Edge' tile is already in Quick Settings"
                                                else -> "Drag 'Action Edge' from Quick Settings edit menu"
                                            }
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Pull down Quick Settings → Edit → drag 'Action Edge'",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Quick Tile")
                            }
                        }
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanelStyle(cornerRadius = 22.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("In-App Side Edge Handle", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Slim edge tab inside Action Bubble workspace",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.bubbleEnabled,
                            onCheckedChange = onToggleBubble,
                            modifier = Modifier.testTag("switch_bubble_enabled")
                        )
                    }
                }
            }

            item {
                val g = MaterialTheme.glass
                var sliderOpacity by remember { mutableFloatStateOf(settings.edgePanelOpacity) }
                var isDraggingOpacity by remember { mutableStateOf(false) }

                var sliderWidth by remember { mutableFloatStateOf(settings.edgeHandleWidthDp) }
                var sliderHeight by remember { mutableFloatStateOf(settings.edgeHandleHeightDp) }
                var isDraggingSize by remember { mutableStateOf(false) }

                LaunchedEffect(settings.edgePanelOpacity) {
                    if (!isDraggingOpacity) {
                        sliderOpacity = settings.edgePanelOpacity
                    }
                }
                LaunchedEffect(settings.edgeHandleWidthDp, settings.edgeHandleHeightDp) {
                    if (!isDraggingSize) {
                        sliderWidth = settings.edgeHandleWidthDp
                        sliderHeight = settings.edgeHandleHeightDp
                    }
                }

                LaunchedEffect(sliderOpacity, isDraggingOpacity) {
                    if (isDraggingOpacity) {
                        delay(140)
                        isDraggingOpacity = false
                        onSetPanelOpacity(sliderOpacity)
                    }
                }
                LaunchedEffect(sliderWidth, sliderHeight, isDraggingSize) {
                    if (isDraggingSize) {
                        delay(140)
                        isDraggingSize = false
                        onSetHandleSize(sliderWidth, sliderHeight)
                    }
                }

                val latestOpacity by rememberUpdatedState(sliderOpacity)
                val latestDraggingOpacity by rememberUpdatedState(isDraggingOpacity)
                val latestOnSetOpacity by rememberUpdatedState(onSetPanelOpacity)
                val latestWidth by rememberUpdatedState(sliderWidth)
                val latestHeight by rememberUpdatedState(sliderHeight)
                val latestDraggingSize by rememberUpdatedState(isDraggingSize)
                val latestOnSetSize by rememberUpdatedState(onSetHandleSize)
                DisposableEffect(Unit) {
                    onDispose {
                        if (latestDraggingOpacity) latestOnSetOpacity(latestOpacity)
                        if (latestDraggingSize) latestOnSetSize(latestWidth, latestHeight)
                    }
                }

                val previewBrush = if (settings.edgeHandleColorHex == "AURORA") {
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
                            Color.White.copy(alpha = 0.82f),
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.90f)
                        )
                    )
                } else {
                    val chosen = hexToColor(settings.edgeHandleColorHex, MaterialTheme.colorScheme.primary)
                    Brush.verticalGradient(
                        listOf(
                            chosen.copy(alpha = 0.96f),
                            Color.White.copy(alpha = 0.72f),
                            chosen.copy(alpha = 0.96f)
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanelStyle(cornerRadius = 22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Live Edge Handle Preview
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Live Edge Handle Preview", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${if (settings.edgeSide == "LEFT") "Left" else "Right"} • ${(sliderOpacity * 100).roundToInt()}% • ${sliderWidth.roundToInt()}dp×${sliderHeight.roundToInt()}dp",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(112.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        if (g.isDark) Color(0xFF0A1424) else Color(0xFFE7EFFA)
                                    )
                                    .border(
                                        1.dp,
                                        if (g.isDark) Color.White.copy(alpha = 0.14f) else Color.White,
                                        RoundedCornerShape(18.dp)
                                    )
                                    .testTag("edge_handle_live_preview")
                            ) {
                                // Simulated app content behind the edge bar
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(0.55f)
                                                .height(10.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.86f)
                                            .height(10.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.70f)
                                            .height(10.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                    )
                                    Text(
                                        text = "Simulated app screen behind Edge Handle",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                    )
                                }

                                // Live Edge Handle Bar
                                Box(
                                    modifier = Modifier
                                        .align(if (settings.edgeSide == "LEFT") Alignment.CenterStart else Alignment.CenterEnd)
                                        .padding(horizontal = 3.dp)
                                        .alpha(sliderOpacity.coerceIn(0.10f, 1.0f))
                                        .width(sliderWidth.coerceIn(3f, 10f).dp)
                                        .height(sliderHeight.coerceIn(36f, 96f).dp)
                                        .clip(CircleShape)
                                        .background(previewBrush)
                                        .border(0.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                )
                            }
                        }

                        // Edge Handle Opacity (10% - 100%)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Edge Handle Opacity", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Adjust only the edge tab transparency (down to 10%)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${(sliderOpacity * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = sliderOpacity,
                            onValueChange = { next ->
                                isDraggingOpacity = true
                                sliderOpacity = next.coerceIn(0.10f, 1.0f)
                            },
                            onValueChangeFinished = {
                                isDraggingOpacity = false
                                onSetPanelOpacity(sliderOpacity)
                            },
                            valueRange = 0.10f..1.0f,
                            modifier = Modifier.testTag("slider_edge_panel_opacity")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0.10f, 0.25f, 0.50f, 0.75f, 1.0f).forEach { preset ->
                                val pct = (preset * 100).roundToInt()
                                val selected = abs(sliderOpacity - preset) < 0.03f
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            isDraggingOpacity = false
                                            sliderOpacity = preset
                                            onSetPanelOpacity(preset)
                                        }
                                        .testTag("opacity_preset_$pct"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$pct%",
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        // Handle Thickness & Length
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Handle Thickness", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${sliderWidth.roundToInt()} dp",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = sliderWidth,
                            onValueChange = { next ->
                                isDraggingSize = true
                                sliderWidth = next.coerceIn(3f, 10f)
                            },
                            onValueChangeFinished = {
                                isDraggingSize = false
                                onSetHandleSize(sliderWidth, sliderHeight)
                            },
                            valueRange = 3f..10f,
                            modifier = Modifier.testTag("slider_edge_handle_width")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Handle Length", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${sliderHeight.roundToInt()} dp",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = sliderHeight,
                            onValueChange = { next ->
                                isDraggingSize = true
                                sliderHeight = next.coerceIn(36f, 96f)
                            },
                            onValueChangeFinished = {
                                isDraggingSize = false
                                onSetHandleSize(sliderWidth, sliderHeight)
                            },
                            valueRange = 36f..96f,
                            modifier = Modifier.testTag("slider_edge_handle_height")
                        )

                        // Edge Handle Color Swatches
                        Text("Handle Color", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val colorOptions = listOf(
                                "AURORA" to "Aurora",
                                "#00E5C3" to "Cyan",
                                "#7C6BFF" to "Violet",
                                "#38BDF8" to "Sky",
                                "#FFB347" to "Amber",
                                "#FF5C77" to "Coral",
                                "#FFFFFF" to "Frost"
                            )
                            colorOptions.forEach { (hexKey, label) ->
                                val selected = settings.edgeHandleColorHex.equals(hexKey, ignoreCase = true)
                                val swatchBrush = if (hexKey == "AURORA") {
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary,
                                            Color.White,
                                            MaterialTheme.colorScheme.secondary
                                        )
                                    )
                                } else {
                                    val c = hexToColor(hexKey)
                                    Brush.linearGradient(listOf(c, c))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(swatchBrush)
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                            shape = CircleShape
                                        )
                                        .clickable { onSetHandleColor(hexKey) }
                                        .testTag("handle_color_${label.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "$label handle color selected",
                                            tint = if (hexKey == "#FFFFFF" || hexKey == "AURORA") Color(0xFF0F172A) else Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        Text("Side Panel Layout", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "FULL" to "Full",
                                "COMPACT" to "Compact",
                                "ICON_ONLY" to "Icon Only"
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = settings.edgePanelDisplayMode == mode,
                                    onClick = { onSetPanelDisplayMode(mode) },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("panel_style_${mode.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text("Edge Handle Side", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf("LEFT" to "Left Edge", "RIGHT" to "Right Edge").forEach { (side, label) ->
                        FilterChip(
                            selected = settings.edgeSide == side,
                            onClick = { onSetEdgeSide(side) },
                            label = { Text(label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                Text("Glass Theme Style", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(
                        "DARK" to "Dark Glass",
                        "LIGHT" to "Light Glass",
                        "SYSTEM" to "Auto"
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Active in Side Panel (${activeDefinitions.size}/$MAX_EDGE_PANEL_ACTIONS)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Use ↑ ↓ to reorder or × to remove an option",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            itemsIndexed(activeDefinitions, key = { _, item -> "active_${item.key}" }) { index, action ->
                val accent = hexToColor(action.accentHex)
                val canRemove = activeDefinitions.size > MIN_EDGE_PANEL_ACTIONS
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .testTag("active_action_${action.key.lowercase()}"),
                    color = accent.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .border(1.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = iconForBubbleAction(action.key),
                                    contentDescription = action.label,
                                    tint = accent,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Text(
                                text = action.label,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onMoveAction(action.key, -1) },
                                enabled = index > 0,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowUpward,
                                    contentDescription = "Move ${action.label} up",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onMoveAction(action.key, 1) },
                                enabled = index < activeDefinitions.lastIndex,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowDownward,
                                    contentDescription = "Move ${action.label} down",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onToggleAction(action.key) },
                                enabled = canRemove,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("remove_action_${action.key.lowercase()}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove ${action.label}",
                                    tint = if (canRemove) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Other Tools (Tap + to Add)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Swap any of these tools into your Side Action Panel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(availableDefinitions, key = { "avail_${it.key}" }) { action ->
                val accent = hexToColor(action.accentHex)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onToggleAction(action.key) }
                        .testTag("customize_action_${action.key.lowercase()}"),
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = iconForBubbleAction(action.key),
                                    contentDescription = action.label,
                                    tint = accent,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Text(
                                text = action.label,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalIconButton(
                            onClick = { onToggleAction(action.key) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add ${action.label}",
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
