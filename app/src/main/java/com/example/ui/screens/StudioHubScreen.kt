package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.local.PatternPresetEntity
import com.example.ui.components.StudioModuleCard
import com.example.ui.components.StudioTopBar
import com.example.ui.navigation.Routes
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.SkyBlue
import com.example.ui.theme.WarmAmber

@Composable
fun StudioHubScreen(
    patterns: List<PatternPresetEntity>,
    onNavigate: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Creative & Utility Studio",
            subtitle = "Design patterns, colors, typography & precision tools"
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                StudioModuleCard(
                    title = "Pattern Lab",
                    subtitle = "Mobile geometric pattern designer with 6 symmetry engines, live rotation/density & crisp PNG export.",
                    icon = Icons.Default.AutoAwesomeMosaic,
                    accentColor = SkyBlue,
                    badgeText = "${patterns.size} presets",
                    tagName = "studio_pattern_lab",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_PATTERN_LAB) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Color & Font Lab",
                    subtitle = "Generate harmonies, check WCAG contrast, extract image palettes & test English/Bengali font pairings.",
                    icon = Icons.Default.Palette,
                    accentColor = ElectricIndigo,
                    badgeText = "5 FONTS",
                    tagName = "studio_color_font_lab",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_COLOR_FONT_LAB) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Measure Mate, Level & Compass",
                    subtitle = "Calibrated mm/inch ruler, hardware Bubble Level, Magnetic Compass, 0°–180° protractor & unit converter.",
                    icon = Icons.Default.Straighten,
                    accentColor = WarmAmber,
                    badgeText = "SENSORS",
                    tagName = "studio_measure_mate",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_MEASURE_MATE) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Screen Split Workspace",
                    subtitle = "Dual-pane split screen inside Action Bubble! Pair Visual Memory with Notes, Ruler, Voice, or Pattern.",
                    icon = Icons.Default.Splitscreen,
                    accentColor = CyanTeal,
                    badgeText = "DUAL PANE",
                    tagName = "studio_screen_split",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_SCREEN_SPLIT) }
                )
            }
        }
    }
}
