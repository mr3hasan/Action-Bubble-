package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.PatternPresetEntity
import com.example.ui.theme.glass
import kotlin.math.cos
import kotlin.math.sin

fun hexToColor(hex: String, fallback: Color = Color(0xFF00E5C3)): Color {
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
}

fun readableGlassAccent(accent: Color, isDark: Boolean): Color {
    if (isDark) return accent
    return if (accent.luminance() > 0.36f) lerp(accent, Color(0xFF0F172A), 0.38f) else accent
}

@Composable
fun GlassAmbientBackdrop(modifier: Modifier = Modifier) {
    val g = MaterialTheme.glass
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(g.backdropTop, g.backdropBottom)
            )
        )
        if (g.isDark) {
            // Aurora Frosted Dark Glass blooms (Reference 2)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(g.orbPrimary.copy(alpha = 0.58f), Color.Transparent),
                    center = Offset(size.width * 0.28f, size.height * 0.08f),
                    radius = size.maxDimension * 0.58f
                ),
                radius = size.maxDimension * 0.58f,
                center = Offset(size.width * 0.28f, size.height * 0.08f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(g.orbSecondary.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.22f),
                    radius = size.maxDimension * 0.48f
                ),
                radius = size.maxDimension * 0.48f,
                center = Offset(size.width * 0.88f, size.height * 0.22f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(g.orbTertiary.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(size.width * 0.16f, size.height * 0.72f),
                    radius = size.maxDimension * 0.52f
                ),
                radius = size.maxDimension * 0.52f,
                center = Offset(size.width * 0.16f, size.height * 0.72f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(g.orbPrimary.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.90f),
                    radius = size.maxDimension * 0.42f
                ),
                radius = size.maxDimension * 0.42f,
                center = Offset(size.width * 0.85f, size.height * 0.90f)
            )
        } else {
            // Soft Light Milk-Glass spheres & pastel mist (Reference 1)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(g.orbSecondary.copy(alpha = 0.75f), Color.Transparent),
                    center = Offset(size.width * 0.18f, size.height * 0.10f),
                    radius = size.maxDimension * 0.52f
                ),
                radius = size.maxDimension * 0.52f,
                center = Offset(size.width * 0.18f, size.height * 0.10f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(g.orbTertiary.copy(alpha = 0.82f), Color.Transparent),
                    center = Offset(size.width * 0.90f, size.height * 0.45f),
                    radius = size.maxDimension * 0.46f
                ),
                radius = size.maxDimension * 0.46f,
                center = Offset(size.width * 0.90f, size.height * 0.45f)
            )
            // Subtle floating glass orbs like Reference 1 corners
            drawCircle(
                color = Color.White.copy(alpha = 0.55f),
                radius = size.minDimension * 0.14f,
                center = Offset(size.width * 0.06f, size.height * 0.16f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.62f),
                radius = size.minDimension * 0.18f,
                center = Offset(size.width * 0.96f, size.height * 0.84f)
            )
        }
    }
}

@Composable
fun Modifier.glassPanelStyle(
    cornerRadius: Dp = 24.dp,
    accentTint: Color? = null,
    elevation: Dp = if (MaterialTheme.glass.isDark) 8.dp else 12.dp
): Modifier {
    val g = MaterialTheme.glass
    val shape: Shape = RoundedCornerShape(cornerRadius)
    val startColor = if (accentTint != null) {
        if (g.isDark) accentTint.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.88f)
    } else g.cardFillTop
    val endColor = g.cardFillBottom

    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            spotColor = g.cardShadow,
            ambientColor = g.cardShadow
        )
        .clip(shape)
        .background(
            Brush.verticalGradient(listOf(startColor, endColor))
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(listOf(g.cardBorderTop, g.cardBorderBottom)),
            shape = shape
        )
}

@Composable
fun GlassGradientPillButton(
    text: String,
    icon: ImageVector,
    startColor: Color,
    endColor: Color,
    contentColor: Color = Color.White,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val g = MaterialTheme.glass
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .shadow(
                elevation = 10.dp,
                shape = CircleShape,
                spotColor = endColor.copy(alpha = 0.55f),
                ambientColor = startColor.copy(alpha = 0.35f)
            )
            .clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(startColor, endColor)))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = if (g.isDark) 0.55f else 0.75f), Color.Transparent)
                ),
                shape = CircleShape
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("top_bar_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back"
                    )
                }
            }
        },
        actions = {
            OfflineBadgeChip()
            Spacer(modifier = Modifier.width(6.dp))
            actions()
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onBackground
        )
    )
}

@Composable
fun OfflineBadgeChip(modifier: Modifier = Modifier) {
    val g = MaterialTheme.glass
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(
                if (g.isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else Color.White.copy(alpha = 0.82f)
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(g.cardBorderTop, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))),
                shape = CircleShape
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CloudOff,
            contentDescription = "Offline mode",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = "OFFLINE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun StudioModuleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    tagName: String,
    badgeText: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val g = MaterialTheme.glass
    Box(
        modifier = modifier
            .glassPanelStyle(cornerRadius = 24.dp, accentTint = accentColor)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tagName)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .shadow(
                            elevation = if (g.isDark) 4.dp else 8.dp,
                            shape = RoundedCornerShape(14.dp),
                            spotColor = accentColor.copy(alpha = 0.45f)
                        )
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (g.isDark) {
                                Brush.linearGradient(
                                    listOf(accentColor.copy(alpha = 0.28f), accentColor.copy(alpha = 0.12f))
                                )
                            } else {
                                Brush.linearGradient(
                                    listOf(accentColor.copy(alpha = 0.92f), accentColor.copy(alpha = 0.72f))
                                )
                            }
                        )
                        .border(
                            1.dp,
                            Color.White.copy(alpha = if (g.isDark) 0.28f else 0.75f),
                            RoundedCornerShape(14.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = if (g.isDark) accentColor else Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (badgeText != null) {
                    val badgeInk = readableGlassAccent(accentColor, g.isDark)
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeInk,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(badgeInk.copy(alpha = if (g.isDark) 0.16f else 0.13f))
                            .border(0.75.dp, badgeInk.copy(alpha = 0.35f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PatternCanvasPreview(
    preset: PatternPresetEntity,
    modifier: Modifier = Modifier
) {
    val bgColor = hexToColor(preset.backgroundHex, Color(0xFF0D1017))
    val primaryColor = hexToColor(preset.primaryHex, Color(0xFF00E5C3))
    val secondaryColor = hexToColor(preset.secondaryHex, Color(0xFF7C6BFF))

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
    ) {
        val count = preset.density.toInt().coerceIn(3, 18)
        val cell = minOf(size.width, size.height) / count
        val strokePx = preset.strokeWidthDp.dp.toPx()
        val cornerPx = preset.cornerRadiusDp.dp.toPx()

        rotate(degrees = preset.rotationDeg, pivot = Offset(size.width / 2f, size.height / 2f)) {
            when (preset.patternType) {
                "GRID" -> {
                    val cols = (size.width / cell).toInt() + 2
                    val rows = (size.height / cell).toInt() + 2
                    for (r in -1..rows) {
                        for (c in -1..cols) {
                            val pad = cell * 0.14f
                            val topLeft = Offset(c * cell + pad, r * cell + pad)
                            val rectSize = Size(cell - pad * 2f, cell - pad * 2f)
                            drawRoundRect(
                                color = if ((r + c) % 2 == 0) primaryColor else secondaryColor,
                                topLeft = topLeft,
                                size = rectSize,
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                                style = Stroke(width = strokePx)
                            )
                        }
                    }
                }
                "DIAMOND" -> {
                    val cols = (size.width / cell).toInt() + 2
                    val rows = (size.height / cell).toInt() + 2
                    for (r in -1..rows) {
                        for (c in -1..cols) {
                            val cx = (c + 0.5f) * cell
                            val cy = (r + 0.5f) * cell
                            val half = cell * 0.38f
                            val path = Path().apply {
                                moveTo(cx, cy - half)
                                lineTo(cx + half, cy)
                                lineTo(cx, cy + half)
                                lineTo(cx - half, cy)
                                close()
                            }
                            if ((r + c) % 2 == 0) {
                                drawPath(path, color = primaryColor.copy(alpha = 0.25f))
                                drawPath(path, color = primaryColor, style = Stroke(width = strokePx))
                            } else {
                                drawPath(path, color = secondaryColor, style = Stroke(width = strokePx * 0.85f))
                            }
                        }
                    }
                }
                "WAVES" -> {
                    val rows = (size.height / cell).toInt() + 2
                    for (r in 0..rows) {
                        val baseY = r * cell
                        val path = Path()
                        var x = -cell
                        var first = true
                        while (x <= size.width + cell) {
                            val y = baseY + sin((x / size.width) * Math.PI * count).toFloat() * (cell * 0.35f)
                            if (first) {
                                path.moveTo(x, y)
                                first = false
                            } else {
                                path.lineTo(x, y)
                            }
                            x += 8f
                        }
                        drawPath(
                            path = path,
                            color = if (r % 2 == 0) primaryColor else secondaryColor,
                            style = Stroke(width = strokePx)
                        )
                    }
                }
                "HEX_DOTS" -> {
                    val cols = (size.width / cell).toInt() + 2
                    val rows = (size.height / cell).toInt() + 2
                    for (r in -1..rows) {
                        for (c in -1..cols) {
                            val offsetX = if (r % 2 == 0) 0f else cell * 0.5f
                            val center = Offset(c * cell + offsetX, r * cell)
                            drawCircle(
                                color = primaryColor.copy(alpha = 0.28f),
                                radius = cell * 0.22f,
                                center = center
                            )
                            drawCircle(
                                color = if ((r + c) % 2 == 0) primaryColor else secondaryColor,
                                radius = cell * 0.34f,
                                center = center,
                                style = Stroke(width = strokePx)
                            )
                        }
                    }
                }
                "MANDALA" -> {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = minOf(size.width, size.height) * 0.45f
                    val rings = count.coerceAtLeast(4)
                    for (ring in 1..rings) {
                        val radius = (ring.toFloat() / rings) * maxR
                        drawCircle(
                            color = if (ring % 2 == 0) primaryColor else secondaryColor,
                            radius = radius,
                            center = center,
                            style = Stroke(width = strokePx)
                        )
                        val petals = ring * 6
                        for (p in 0 until petals) {
                            val angle = (2.0 * Math.PI * p) / petals
                            val px = center.x + cos(angle).toFloat() * radius
                            val py = center.y + sin(angle).toFloat() * radius
                            drawCircle(
                                color = primaryColor.copy(alpha = 0.32f),
                                radius = (maxR / rings) * 0.26f,
                                center = Offset(px, py)
                            )
                        }
                    }
                }
                else -> {
                    val cols = (size.width / cell).toInt() + 2
                    for (i in -cols..cols * 2) {
                        val x = i * cell
                        drawLine(
                            color = if (i % 2 == 0) primaryColor else secondaryColor,
                            start = Offset(x, -size.height),
                            end = Offset(x + size.width * 0.5f, size.height * 2f),
                            strokeWidth = strokePx
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyStudioState(
    icon: ImageVector,
    title: String,
    tip: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = tip,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

data class GlassBottomTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun GlassFloatingBottomBar(
    tabs: List<GlassBottomTab>,
    currentRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = MaterialTheme.glass
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .shadow(
                    elevation = if (g.isDark) 16.dp else 18.dp,
                    shape = RoundedCornerShape(30.dp),
                    spotColor = g.cardShadow,
                    ambientColor = g.cardShadow
                )
                .clip(RoundedCornerShape(30.dp))
                .background(Brush.verticalGradient(listOf(g.navBarTop, g.navBarBottom)))
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(listOf(g.cardBorderTop, g.cardBorderBottom)),
                    shape = RoundedCornerShape(30.dp)
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = currentRoute == tab.route
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            if (selected) {
                                Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = if (g.isDark) 0.24f else 0.16f),
                                        g.navActivePill
                                    )
                                )
                            } else {
                                Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            }
                        )
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = 0.75.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = if (g.isDark) 0.45f else 0.30f),
                                    shape = RoundedCornerShape(22.dp)
                                )
                            } else Modifier
                        )
                        .clickable(role = Role.Tab) { onSelect(tab.route) }
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                        .testTag("bottom_tab_${tab.label.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

