package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ClipboardPinEntity
import com.example.data.local.MiniWorkflowEntity
import com.example.split.AndroidSplitHelper
import com.example.split.FloatingAppItem
import com.example.split.FloatingLaunchResult
import com.example.split.SplitAppPair
import com.example.overlay.EdgeGlyphHelper
import com.example.split.SplitLaunchResult
import com.example.ui.navigation.Routes
import com.example.ui.theme.glass
import com.example.viewmodel.AllBubbleActions
import com.example.viewmodel.BubbleActionDefinition
import kotlin.math.roundToInt

fun iconForBubbleAction(key: String): ImageVector = when (key) {
    "SCREENSHOT" -> Icons.Default.PhotoCamera
    "VOICE_MEMO" -> Icons.Default.Mic
    "SCREEN_SPLIT" -> Icons.Default.Splitscreen
    "CLIPBOARD" -> Icons.Default.ContentPaste
    "IMAGE_PDF" -> Icons.Default.PictureAsPdf
    "MEASURE_MATE" -> Icons.Default.Straighten
    "QUICK_NOTE" -> Icons.Default.EditNote
    "PATTERN_LAB" -> Icons.Default.AutoAwesomeMosaic
    "ROUTINE" -> Icons.Default.Analytics
    "ASSETS" -> Icons.Default.FolderSpecial
    "WORKFLOW" -> Icons.Default.Bolt
    "CAPSULE" -> Icons.Default.HourglassBottom
    "COLOR_LAB" -> Icons.Default.Palette
    else -> Icons.Default.BubbleChart
}

@Composable
fun FloatingActionBubbleOverlay(
    enabled: Boolean,
    edgeSide: String,
    edgeYFraction: Float,
    panelOpacity: Float = 0.90f,
    handleWidthDp: Float = 5f,
    handleHeightDp: Float = 56f,
    handleColorHex: String = "AURORA",
    panelDisplayMode: String = "FULL",
    activeActionKeys: List<String>,
    splitPairs: List<SplitAppPair>,
    floatingApps: List<FloatingAppItem> = emptyList(),
    clipboardPins: List<ClipboardPinEntity> = emptyList(),
    onEdgePositionChanged: (side: String, yFraction: Float) -> Unit,
    onCycleDisplayMode: () -> Unit = {},
    onNavigate: (String) -> Unit,
    onQuickNoteClick: () -> Unit,
    onCustomizeClick: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    if (!enabled) return
    val context = LocalContext.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }
        val safeHandleWidth = handleWidthDp.coerceIn(3f, 10f)
        val safeHandleHeight = handleHeightDp.coerceIn(36f, 96f)
        val hitHeightDp = (safeHandleHeight + 14f).coerceAtLeast(64f)
        val handleHitWidthPx = with(density) { 28.dp.toPx() }
        val handleHitHeightPx = with(density) { hitHeightDp.dp.toPx() }
        val minY = with(density) { 32.dp.toPx() }
        val maxY = (maxH - handleHitHeightPx - with(density) { 80.dp.toPx() }).coerceAtLeast(minY + 1f)

        var expanded by remember { mutableStateOf(false) }
        var draggingY by remember(edgeYFraction, maxH) {
            mutableFloatStateOf((edgeYFraction * maxH).coerceIn(minY, maxY))
        }
        var dragAccumX by remember { mutableFloatStateOf(0f) }

        val isLeftEdge = edgeSide == "LEFT"
        val clampedOpacity = panelOpacity.coerceIn(0.10f, 1.0f)
        val isCompact = panelDisplayMode == "COMPACT"
        val isIconOnly = panelDisplayMode == "ICON_ONLY"

        val animatedY by animateFloatAsState(
            targetValue = draggingY.coerceIn(minY, maxY),
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "edge_handle_y"
        )

        val actions = remember(activeActionKeys) {
            activeActionKeys.mapNotNull { key -> AllBubbleActions.firstOrNull { it.key == key } }
        }
        val pinnedClips = remember(clipboardPins) {
            clipboardPins.filter { it.isPinned }.take(2)
        }

        val g = MaterialTheme.glass
        // Scrim when Side Edge Action Panel is open
        if (expanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (g.isDark) Color(0x66040A16) else Color.Black.copy(alpha = 0.20f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { expanded = false }
            )
        }

        // Slide-out Side Edge Action Panel
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + slideInHorizontally(
                initialOffsetX = { fullWidth -> if (isLeftEdge) -fullWidth else fullWidth },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ),
            exit = fadeOut() + slideOutHorizontally(
                targetOffsetX = { fullWidth -> if (isLeftEdge) -fullWidth else fullWidth },
                animationSpec = spring(stiffness = Spring.StiffnessMedium)
            ),
            modifier = Modifier
                .align(if (isLeftEdge) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(
                    start = if (isLeftEdge) 8.dp else 0.dp,
                    end = if (isLeftEdge) 0.dp else 8.dp,
                    top = 24.dp,
                    bottom = 84.dp
                )
        ) {
            val panelWidth = when {
                isIconOnly -> 72.dp
                isCompact -> 174.dp
                else -> 236.dp
            }
            val panelCorner = if (isIconOnly) 22.dp else 26.dp
            val panelShape = RoundedCornerShape(panelCorner)
            val fillTop = if (g.isDark) Color(0xEE142740) else Color.White.copy(alpha = 0.95f)
            val fillBottom = if (g.isDark) Color(0xF60A1322) else Color(0xFFF0F6FE).copy(alpha = 0.92f)
            val panelModifier = Modifier
                .width(panelWidth)
                .heightIn(max = 480.dp)
                .shadow(
                    elevation = 20.dp,
                    shape = panelShape,
                    spotColor = if (g.isDark) Color(0xAA020612) else g.cardShadow,
                    ambientColor = if (g.isDark) Color(0x88020612) else g.cardShadow
                )
                .clip(panelShape)
                .background(Brush.verticalGradient(listOf(fillTop, fillBottom)))
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(listOf(g.cardBorderTop, g.cardBorderBottom)),
                    shape = panelShape
                )

            Box(modifier = panelModifier) {
                Column(
                    modifier = Modifier.padding(if (isIconOnly) 8.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isIconOnly) 6.dp else 7.dp),
                    horizontalAlignment = if (isIconOnly) Alignment.CenterHorizontally else Alignment.Start
                ) {
                    // Panel Header
                    if (isIconOnly) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    expanded = false
                                    onCustomizeClick()
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("edge_panel_customize_chip")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Customize Side Edge Panel",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isCompact) "EDGE" else "SIDE PANEL",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = if (isCompact) 10.sp else 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = onCycleDisplayMode,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .testTag("edge_panel_mode_cycle")
                                ) {
                                    Icon(
                                        imageVector = if (isCompact) Icons.Default.GridView else Icons.Default.ViewAgenda,
                                        contentDescription = "Cycle Panel Size",
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val newSide = if (isLeftEdge) "RIGHT" else "LEFT"
                                        onEdgePositionChanged(newSide, (animatedY / maxH).coerceIn(0.12f, 0.82f))
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SwapHoriz,
                                        contentDescription = "Flip Side Edge",
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                        .clickable {
                                            expanded = false
                                            onCustomizeClick()
                                        }
                                        .padding(horizontal = if (isCompact) 6.dp else 8.dp, vertical = 4.dp)
                                        .testTag("edge_panel_customize_chip"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = "Customize Side Edge Panel",
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    if (!isCompact) {
                                        Text(
                                            text = "Edit",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(if (isIconOnly) 6.dp else 5.dp),
                        horizontalAlignment = if (isIconOnly) Alignment.CenterHorizontally else Alignment.Start
                    ) {
                        items(actions, key = { it.key }) { action ->
                            EdgePanelActionItem(
                                action = action,
                                displayMode = panelDisplayMode,
                                onClick = {
                                    expanded = false
                                    onNavigate(action.route)
                                }
                            )
                        }

                        if (splitPairs.isNotEmpty()) {
                            item {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 3.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                )
                                if (!isIconOnly) {
                                    Text(
                                        text = if (isCompact) "SPLIT" else "2-APP SPLIT PAIRS",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = if (isCompact) 9.sp else 10.sp,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            items(splitPairs.take(3), key = { it.id }) { pair ->
                                val launchSplit = {
                                    expanded = false
                                    when (
                                        val res = AndroidSplitHelper.launchTwoAppsInSplit(
                                            context = context,
                                            primaryPackage = pair.primaryPackage,
                                            primaryLabel = pair.primaryLabel,
                                            secondaryPackage = pair.secondaryPackage,
                                            secondaryLabel = pair.secondaryLabel
                                        )
                                    ) {
                                        is SplitLaunchResult.LaunchedAdjacent -> onStatusMessage(res.message)
                                        is SplitLaunchResult.RequiresSystemSplitHint -> onStatusMessage(res.message)
                                        is SplitLaunchResult.Error -> onStatusMessage(res.message)
                                    }
                                }
                                if (isIconOnly) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                                            .clickable(onClick = launchSplit)
                                            .padding(4.dp)
                                    ) {
                                        Text(
                                            text = EdgeGlyphHelper.monogramForLabel(pair.name),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Splitscreen,
                                            contentDescription = pair.name,
                                            tint = MaterialTheme.colorScheme.secondary.copy(alpha = 0.85f),
                                            modifier = Modifier
                                                .size(11.dp)
                                                .align(Alignment.BottomEnd)
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                                            .clickable(onClick = launchSplit)
                                            .padding(horizontal = if (isCompact) 8.dp else 10.dp, vertical = if (isCompact) 6.dp else 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Splitscreen,
                                            contentDescription = pair.name,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(if (isCompact) 14.dp else 16.dp)
                                        )
                                        Text(
                                            text = pair.name,
                                            fontSize = if (isCompact) 11.5.sp else 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (!isCompact) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = "Launch split pair",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (floatingApps.isNotEmpty()) {
                            item {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 3.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                )
                                if (!isIconOnly) {
                                    Text(
                                        text = if (isCompact) "FLOAT" else "FLOATING APPS",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = if (isCompact) 9.sp else 10.sp,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            items(floatingApps.take(4), key = { "float_${it.packageName}" }) { app ->
                                val launchFloat = {
                                    expanded = false
                                    when (
                                        val res = AndroidSplitHelper.launchAppFloating(
                                            context = context,
                                            packageName = app.packageName,
                                            appLabel = app.label,
                                            sizePreset = app.sizePreset
                                        )
                                    ) {
                                        is FloatingLaunchResult.LaunchedFloating -> onStatusMessage(res.message)
                                        is FloatingLaunchResult.RequiresFreeformHint -> onStatusMessage(res.message)
                                        is FloatingLaunchResult.Error -> onStatusMessage(res.message)
                                    }
                                }
                                if (isIconOnly) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
                                            .clickable(onClick = launchFloat)
                                            .padding(4.dp)
                                    ) {
                                        Text(
                                            text = EdgeGlyphHelper.monogramForLabel(app.label),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.PictureInPictureAlt,
                                            contentDescription = app.label,
                                            tint = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f),
                                            modifier = Modifier
                                                .size(11.dp)
                                                .align(Alignment.BottomEnd)
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
                                            .clickable(onClick = launchFloat)
                                            .padding(horizontal = if (isCompact) 8.dp else 10.dp, vertical = if (isCompact) 6.dp else 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PictureInPictureAlt,
                                            contentDescription = app.label,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(if (isCompact) 14.dp else 16.dp)
                                        )
                                        Text(
                                            text = app.label,
                                            fontSize = if (isCompact) 11.5.sp else 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        if (pinnedClips.isNotEmpty()) {
                            item {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 3.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                )
                                if (!isIconOnly) {
                                    Text(
                                        text = if (isCompact) "CLIPS" else "PINNED CLIPS (1-TAP COPY)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = if (isCompact) 9.sp else 10.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            items(pinnedClips, key = { "clip_${it.id}" }) { clip ->
                                val copyClip = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Action Bubble Clip", clip.content))
                                    expanded = false
                                    onStatusMessage("Copied: ${clip.label}")
                                }
                                if (isIconOnly) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                            .clickable(onClick = copyClip)
                                            .padding(4.dp)
                                    ) {
                                        Text(
                                            text = EdgeGlyphHelper.monogramForLabel(clip.label),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = clip.label,
                                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                            modifier = Modifier
                                                .size(11.dp)
                                                .align(Alignment.BottomEnd)
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f))
                                            .clickable(onClick = copyClip)
                                            .padding(horizontal = if (isCompact) 8.dp else 10.dp, vertical = if (isCompact) 6.dp else 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = clip.label,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(if (isCompact) 14.dp else 15.dp)
                                        )
                                        Text(
                                            text = clip.label,
                                            fontSize = if (isCompact) 11.5.sp else 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    if (isIconOnly) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f))
                                .clickable {
                                    expanded = false
                                    onQuickNoteClick()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FlashOn,
                                contentDescription = "Instant Quick Note",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
                                .clickable {
                                    expanded = false
                                    onQuickNoteClick()
                                }
                                .padding(horizontal = if (isCompact) 8.dp else 10.dp, vertical = if (isCompact) 7.dp else 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FlashOn,
                                contentDescription = "Instant Quick Note",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isCompact) "Quick Note" else "Instant Quick Note",
                                fontSize = if (isCompact) 11.5.sp else 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Ultra-slim Side Edge Handle (responds to panelOpacity, size & color)
        val handleX = if (isLeftEdge) 0 else (maxW - handleHitWidthPx).roundToInt()
        val handleBrush = if (handleColorHex == "AURORA") {
            Brush.verticalGradient(
                listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
                    Color.White.copy(alpha = 0.82f),
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.90f)
                )
            )
        } else {
            val chosen = hexToColor(handleColorHex, MaterialTheme.colorScheme.primary)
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
                .offset { IntOffset(handleX, animatedY.roundToInt()) }
                .width(28.dp)
                .height(hitHeightDp.dp)
                .pointerInput(edgeSide, maxW, maxH) {
                    detectDragGestures(
                        onDragStart = { dragAccumX = 0f },
                        onDragEnd = {
                            val threshold = 42f
                            if (isLeftEdge && dragAccumX > threshold) {
                                expanded = true
                            } else if (!isLeftEdge && dragAccumX < -threshold) {
                                expanded = true
                            } else {
                                onEdgePositionChanged(edgeSide, (draggingY / maxH).coerceIn(0.12f, 0.82f))
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragAccumX += dragAmount.x
                            draggingY = (draggingY + dragAmount.y).coerceIn(minY, maxY)
                        }
                    )
                }
                .clickable { expanded = !expanded }
                .testTag("floating_action_bubble"),
            contentAlignment = if (isLeftEdge) Alignment.CenterStart else Alignment.CenterEnd
        ) {
            // Customizable vertical edge pill
            Box(
                modifier = Modifier
                    .padding(
                        start = if (isLeftEdge) 2.dp else 0.dp,
                        end = if (isLeftEdge) 0.dp else 2.dp
                    )
                    .alpha(clampedOpacity)
                    .width(safeHandleWidth.dp)
                    .height(safeHandleHeight.dp)
                    .clip(CircleShape)
                    .background(handleBrush)
                    .border(0.5.dp, Color.White.copy(alpha = 0.50f), CircleShape)
            )
        }
    }
}

@Composable
private fun EdgePanelActionItem(
    action: BubbleActionDefinition,
    displayMode: String,
    onClick: () -> Unit
) {
    val g = MaterialTheme.glass
    val rawAccent = hexToColor(action.accentHex)
    val accent = readableGlassAccent(rawAccent, g.isDark)
    when (displayMode) {
        "ICON_ONLY" -> {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(rawAccent.copy(alpha = if (g.isDark) 0.16f else 0.14f))
                    .border(0.75.dp, rawAccent.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onClick)
                    .testTag("bubble_action_${action.key.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconForBubbleAction(action.key),
                    contentDescription = action.label,
                    tint = accent,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        "COMPACT" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(rawAccent.copy(alpha = 0.11f))
                    .clickable(onClick = onClick)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
                    .testTag("bubble_action_${action.key.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = iconForBubbleAction(action.key),
                    contentDescription = action.label,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = action.shortLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        else -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(rawAccent.copy(alpha = 0.11f))
                    .clickable(onClick = onClick)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("bubble_action_${action.key.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = iconForBubbleAction(action.key),
                    contentDescription = action.label,
                    tint = accent,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = action.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun QuickNoteBubbleDialog(
    onDismiss: () -> Unit,
    onSave: (title: String, content: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Instant Edge Note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Capture idea, snippet or thought...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(title, content)
                    onDismiss()
                },
                enabled = title.isNotBlank() || content.isNotBlank()
            ) {
                Text("Save Offline")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun WorkflowRunnerDialog(
    workflow: MiniWorkflowEntity,
    onDismiss: () -> Unit,
    onExecuteStep: (String) -> Unit
) {
    val steps = remember(workflow.stepsCsv) {
        workflow.stepsCsv.split("|").filter { it.isNotBlank() }
    }
    var currentIndex by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = hexToColor(workflow.accentHex))
                Text(workflow.name)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(workflow.description, style = MaterialTheme.typography.bodyMedium)
                steps.forEachIndexed { idx, step ->
                    val isCurrent = idx == currentIndex
                    val isDone = idx < currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable {
                                currentIndex = idx + 1
                                onExecuteStep(step)
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Step ${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stepDisplayName(step),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Icon(
                            imageVector = if (isDone) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                            contentDescription = "Run step",
                            tint = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (currentIndex < steps.size) {
                Button(onClick = {
                    val step = steps[currentIndex]
                    currentIndex++
                    onExecuteStep(step)
                }) {
                    Text("Run Next Step")
                }
            } else {
                Button(onClick = onDismiss) { Text("Done") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

fun stepDisplayName(stepCode: String): String = when (stepCode) {
    "OPEN_VISUAL_MEMORY" -> "Open Visual Memory & Screenshot"
    "OPEN_VOICE_RECORDER" -> "Open Offline Voice Recorder"
    "OPEN_SCREEN_SPLIT" -> "Launch Screen Split Workspace"
    "OPEN_CLIPBOARD" -> "Open Clipboard Pinboard"
    "OPEN_IMAGE_PDF" -> "Open Image to PDF"
    "OPEN_MEASURE_MATE" -> "Open Measure Mate Tools"
    "OPEN_PATTERN_LAB" -> "Open Pattern Lab Designer"
    "OPEN_KNOWLEDGE_BASE" -> "Open Personal Knowledge Base"
    "OPEN_COLOR_FONT_LAB" -> "Open Color & Font Lab"
    "OPEN_TIME_CAPSULE" -> "Open Reminder & Time Capsule"
    "LOG_FOCUS_ROUTINE" -> "Log 25m Focus Routine Session"
    else -> stepCode.replace("_", " ")
}

fun routeForStep(stepCode: String): String? = when (stepCode) {
    "OPEN_VISUAL_MEMORY" -> Routes.ROUTE_VISUAL_MEMORY
    "OPEN_VOICE_RECORDER" -> Routes.ROUTE_VOICE_RECORDER
    "OPEN_SCREEN_SPLIT" -> Routes.ROUTE_SCREEN_SPLIT
    "OPEN_CLIPBOARD" -> Routes.ROUTE_CLIPBOARD_PINBOARD
    "OPEN_IMAGE_PDF" -> Routes.ROUTE_IMAGE_TO_PDF
    "OPEN_MEASURE_MATE" -> Routes.ROUTE_MEASURE_MATE
    "OPEN_PATTERN_LAB" -> Routes.ROUTE_PATTERN_LAB
    "OPEN_KNOWLEDGE_BASE" -> Routes.ROUTE_KNOWLEDGE_BASE
    "OPEN_COLOR_FONT_LAB" -> Routes.ROUTE_COLOR_FONT_LAB
    "OPEN_TIME_CAPSULE" -> Routes.ROUTE_TIME_CAPSULE
    else -> null
}
