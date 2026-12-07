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
import com.example.ui.theme.*

@Composable
fun StudioHubScreen(
    patterns: List<PatternPresetEntity>,
    onNavigate: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Creative Studio",
            subtitle = "Patterns, colors & precision tools"
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                StudioModuleCard(
                    title = "Pattern Lab",
                    subtitle = "Geometric & photo patterns",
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
                    subtitle = "Harmonies, contrast & fonts",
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
                    title = "Measure Mate",
                    subtitle = "Ruler, level, compass & protractor",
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
                    title = "Screen Split & Float",
                    subtitle = "2-App split & floating apps",
                    icon = Icons.Default.Splitscreen,
                    accentColor = CyanTeal,
                    badgeText = "DUAL PANE",
                    tagName = "studio_screen_split",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_SCREEN_SPLIT) }
                )
            }
            item {
                StudioModuleCard(
                    title = "Screen Recorder",
                    subtitle = "Area selection, full screen & voice",
                    icon = AppIcons.Videocam,
                    accentColor = CoralRose,
                    badgeText = "AREA + MIC",
                    tagName = "studio_screen_recorder",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate(Routes.ROUTE_SCREEN_RECORDER) }
                )
            }
        }
    }
}
