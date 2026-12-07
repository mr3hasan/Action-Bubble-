package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.*
import com.example.ui.components.GlassGradientPillButton
import com.example.ui.components.StudioModuleCard
import com.example.ui.components.glassPanelStyle
import com.example.ui.components.hexToColor
import com.example.ui.components.iconForBubbleAction
import com.example.ui.components.readableGlassAccent
import com.example.ui.navigation.Routes
import com.example.ui.theme.*
import com.example.viewmodel.AllBubbleActions
import java.io.File

@Composable
fun HubScreen(
    settings: StudioSettings,
    workflows: List<MiniWorkflowEntity>,
    visualMemories: List<VisualMemoryEntity>,
    voiceMemos: List<VoiceMemoEntity>,
    routines: List<RoutineItemEntity>,
    routineLogs: List<RoutineLogEntity>,
    notes: List<KnowledgeNoteEntity>,
    remindersCapsules: List<ReminderCapsuleEntity>,
    clipboardPins: List<ClipboardPinEntity> = emptyList(),
    exportedPdfs: List<PdfDocumentEntity> = emptyList(),
    onNavigate: (String) -> Unit,
    onRunWorkflow: (MiniWorkflowEntity) -> Unit,
    onToggleBubble: (Boolean) -> Unit,
    onToggleThemeMode: () -> Unit = {}
) {
    val activeBubbleItems = remember(settings.bubbleActions) {
        settings.bubbleActions.mapNotNull { key -> AllBubbleActions.firstOrNull { it.key == key } }
    }
    val sealedCapsulesCount = remember(remindersCapsules) {
        remindersCapsules.count { it.type == "CAPSULE" && !it.isUnlocked }
    }
    val todayFocusMins = remember(routineLogs) {
        val todayStart = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        routineLogs.filter { it.completedAt >= todayStart }.sumOf { it.minutesSpent }
    }
    val pinnedClipsCount = remember(clipboardPins) { clipboardPins.count { it.isPinned } }

    val g = MaterialTheme.glass
    val focusGoalMins = 60
    val focusProgress = (todayFocusMins.toFloat() / focusGoalMins).coerceIn(0.06f, 1f)
    val focusPercent = ((todayFocusMins * 100) / focusGoalMins).coerceIn(0, 100)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("hub_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 126.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Glassmorphic Hero Dashboard Card (Reference 1 & 2)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanelStyle(cornerRadius = 28.dp, elevation = if (g.isDark) 14.dp else 16.dp)
            ) {
                if (g.isDark) {
                    Image(
                        painter = painterResource(id = R.drawable.img_studio_hero),
                        contentDescription = "Action Bubble Studio Hero",
                        contentScale = ContentScale.Crop,
                        alpha = 0.24f,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0x550F2940),
                                        Color(0xB80A1526)
                                    )
                                )
                            )
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val pillBg = if (g.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFEEF4FC)
                            val pillBorder = if (g.isDark) g.cardBorderTop else Color(0xFFC2D3EA)
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(pillBg)
                                    .border(1.dp, pillBorder, CircleShape)
                                    .clickable { onToggleThemeMode() }
                                    .testTag("toggle_glass_theme_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (g.isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                                    contentDescription = "Switch Dark Glass or Light Glass theme",
                                    tint = if (g.isDark) WarmAmber else ElectricIndigo,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(pillBg)
                                    .border(1.dp, pillBorder, CircleShape)
                                    .clickable { onToggleBubble(!settings.bubbleEnabled) }
                                    .testTag("toggle_bubble_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (settings.bubbleEnabled) Icons.Default.BubbleChart else Icons.Default.DoNotDisturbOn,
                                    contentDescription = "Toggle Floating Action Bubble",
                                    tint = if (settings.bubbleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(pillBg)
                                    .border(1.dp, pillBorder, CircleShape)
                                    .clickable { onNavigate(Routes.ROUTE_BUBBLE_SETTINGS) }
                                    .testTag("bubble_settings_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Customize Action Bubble",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Action Bubble Studio",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Today's Focus",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${todayFocusMins}m / ${focusGoalMins}m ($focusPercent%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        // Glowing Progress Pill Bar
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(CircleShape)
                                .background(g.progressTrack)
                                .border(0.75.dp, g.cardBorderTop.copy(alpha = 0.4f), CircleShape)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(focusProgress)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(g.progressFillStart, g.progressFillEnd)
                                        )
                                    )
                            )
                        }
                    }

                    // 3 Frosted Metric Glass Tiles (like Reference 2's 3 glass tiles)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassHeroStatTile(
                            count = "${visualMemories.size}",
                            label = "Visuals",
                            icon = Icons.Default.ImageSearch,
                            accent = CyanTeal,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Routes.ROUTE_VISUAL_MEMORY) }
                        )
                        GlassHeroStatTile(
                            count = "${voiceMemos.size}",
                            label = "Voice",
                            icon = Icons.Default.Mic,
                            accent = CoralRose,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Routes.ROUTE_VOICE_RECORDER) }
                        )
                        GlassHeroStatTile(
                            count = "${notes.size}",
                            label = "Notes",
                            icon = Icons.Default.MenuBook,
                            accent = ElectricIndigo,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Routes.ROUTE_KNOWLEDGE_BASE) }
                        )
                    }
                }
            }
        }

        // Luminous Dual Action Pills (Reference 2 Quick Action buttons)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassGradientPillButton(
                    text = "Split & Float",
                    icon = Icons.Default.PictureInPictureAlt,
                    startColor = g.ctaCoolStart,
                    endColor = g.ctaCoolEnd,
                    contentColor = if (g.isDark) Color(0xFF06202B) else Color.White,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(Routes.ROUTE_SCREEN_SPLIT) }
                )
                GlassGradientPillButton(
                    text = "Edge & Glass",
                    icon = Icons.Default.Layers,
                    startColor = g.ctaWarmStart,
                    endColor = g.ctaWarmEnd,
                    contentColor = Color.White,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(Routes.ROUTE_BUBBLE_SETTINGS) }
                )
            }
        }

        // Quick Action Bubble Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Side Edge Action Panel",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    TextButton(onClick = { onNavigate(Routes.ROUTE_BUBBLE_SETTINGS) }) {
                        Text("Customize")
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(activeBubbleItems, key = { it.key }) { action ->
                        val accent = hexToColor(action.accentHex)
                        Box(
                            modifier = Modifier
                                .glassPanelStyle(cornerRadius = 18.dp, accentTint = accent, elevation = if (g.isDark) 4.dp else 8.dp)
                                .clickable { onNavigate(action.route) }
                                .testTag("quick_chip_${action.key.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = iconForBubbleAction(action.key),
                                    contentDescription = action.label,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = action.shortLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Mini Workflows Row
        if (workflows.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Mini Workflows",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        TextButton(onClick = { onNavigate(Routes.ROUTE_MINI_WORKFLOW) }) {
                            Text("All Flows")
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(workflows, key = { it.id }) { flow ->
                            val accent = hexToColor(flow.accentHex)
                            Box(
                                modifier = Modifier
                                    .width(210.dp)
                                    .glassPanelStyle(cornerRadius = 22.dp, accentTint = accent, elevation = if (g.isDark) 6.dp else 10.dp)
                                    .clickable { onRunWorkflow(flow) }
                                    .testTag("workflow_card_${flow.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Bolt,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        val runInk = readableGlassAccent(accent, g.isDark)
                                        Text(
                                            text = "RUN",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = runInk,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(runInk.copy(alpha = 0.14f))
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = flow.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = flow.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Complete Suite Grid
        item {
            Text(
                text = "All Modules",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioModuleCard(
                        title = "Visual Memory",
                        subtitle = "OCR, colors & tags",
                        icon = Icons.Default.ImageSearch,
                        accentColor = CyanTeal,
                        badgeText = "${visualMemories.size}",
                        tagName = "module_visual_memory",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_VISUAL_MEMORY) }
                    )
                    StudioModuleCard(
                        title = "Voice Recorder",
                        subtitle = "Audio & waveform",
                        icon = Icons.Default.Mic,
                        accentColor = CoralRose,
                        badgeText = "${voiceMemos.size}",
                        tagName = "module_voice_recorder",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_VOICE_RECORDER) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioModuleCard(
                        title = "Screen Split & Float",
                        subtitle = "Split & floating apps",
                        icon = Icons.Default.Splitscreen,
                        accentColor = ElectricIndigo,
                        badgeText = "FLOAT",
                        tagName = "module_screen_split",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_SCREEN_SPLIT) }
                    )
                    StudioModuleCard(
                        title = "Routine Analyzer",
                        subtitle = "Habits & timer",
                        icon = Icons.Default.Analytics,
                        accentColor = EmeraldMint,
                        badgeText = "${routines.size} habits",
                        tagName = "module_routine_analyzer",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_ROUTINE_ANALYZER) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioModuleCard(
                        title = "Measure Mate",
                        subtitle = "Ruler, level & compass",
                        icon = Icons.Default.Straighten,
                        accentColor = WarmAmber,
                        badgeText = "4 TOOLS",
                        tagName = "module_measure_mate",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_MEASURE_MATE) }
                    )
                    StudioModuleCard(
                        title = "Pattern Lab",
                        subtitle = "Patterns & PNG",
                        icon = Icons.Default.AutoAwesomeMosaic,
                        accentColor = SkyBlue,
                        badgeText = "DESIGN",
                        tagName = "module_pattern_lab",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_PATTERN_LAB) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioModuleCard(
                        title = "Knowledge Base",
                        subtitle = "Notes & [[links]]",
                        icon = Icons.Default.MenuBook,
                        accentColor = SkyBlue,
                        badgeText = "${notes.size}",
                        tagName = "module_knowledge_base",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_KNOWLEDGE_BASE) }
                    )
                    StudioModuleCard(
                        title = "Asset Manager",
                        subtitle = "Files & ZIP backup",
                        icon = Icons.Default.FolderSpecial,
                        accentColor = CyanTeal,
                        badgeText = "${visualMemories.size + voiceMemos.size + exportedPdfs.size}",
                        tagName = "module_asset_manager",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_ASSET_MANAGER) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioModuleCard(
                        title = "Time Capsule",
                        subtitle = "Reminders & capsules",
                        icon = Icons.Default.HourglassBottom,
                        accentColor = WarmAmber,
                        badgeText = if (sealedCapsulesCount > 0) "$sealedCapsulesCount sealed" else "READY",
                        tagName = "module_time_capsule",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_TIME_CAPSULE) }
                    )
                    StudioModuleCard(
                        title = "Color & Font Lab",
                        subtitle = "Palettes & fonts",
                        icon = Icons.Default.Palette,
                        accentColor = ElectricIndigo,
                        badgeText = "LAB",
                        tagName = "module_color_font_lab",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_COLOR_FONT_LAB) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioModuleCard(
                        title = "Clipboard Pinboard",
                        subtitle = "Pinned clips & links",
                        icon = Icons.Default.ContentPaste,
                        accentColor = SkyBlue,
                        badgeText = "$pinnedClipsCount pinned",
                        tagName = "module_clipboard_pinboard",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_CLIPBOARD_PINBOARD) }
                    )
                    StudioModuleCard(
                        title = "Image to PDF",
                        subtitle = "Photos to A4 PDF",
                        icon = Icons.Default.PictureAsPdf,
                        accentColor = EmeraldMint,
                        badgeText = if (exportedPdfs.isNotEmpty()) "${exportedPdfs.size} PDF" else "PDF",
                        tagName = "module_image_to_pdf",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(Routes.ROUTE_IMAGE_TO_PDF) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioModuleCard(
                        title = "Screen Recorder",
                        subtitle = "Area crop & voice",
                        icon = AppIcons.Videocam,
                        accentColor = CoralRose,
                        badgeText = "AREA + MIC",
                        tagName = "module_screen_recorder",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onNavigate(Routes.ROUTE_SCREEN_RECORDER) }
                    )
                }
            }
        }

        // Recent Visual Memory Strip
        if (visualMemories.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent Visual Memories",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        TextButton(onClick = { onNavigate(Routes.ROUTE_VISUAL_MEMORY) }) {
                            Text("See All")
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(visualMemories.take(6), key = { it.id }) { item ->
                            Box(
                                modifier = Modifier
                                    .width(136.dp)
                                    .glassPanelStyle(cornerRadius = 18.dp, elevation = if (g.isDark) 4.dp else 8.dp)
                                    .clickable { onNavigate(Routes.ROUTE_VISUAL_MEMORY) }
                            ) {
                                Column {
                                    AsyncImage(
                                        model = File(item.filePath),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(94.dp)
                                    )
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.colorFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassHeroStatTile(
    count: String,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val g = MaterialTheme.glass
    val iconInk = readableGlassAccent(accent, g.isDark)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (g.isDark) Color.White.copy(alpha = 0.09f)
                else Color(0xFFF2F6FC)
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        g.cardBorderTop,
                        if (g.isDark) g.cardBorderBottom else Color(0xFFC2D3EA)
                    )
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconInk.copy(alpha = if (g.isDark) 0.22f else 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconInk,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = count,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

