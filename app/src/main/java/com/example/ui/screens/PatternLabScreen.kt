package com.example.ui.screens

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.PatternPresetEntity
import com.example.ui.components.PatternCanvasPreview
import com.example.ui.components.StudioTopBar
import com.example.ui.components.hexToColor

private val PatternTypes = listOf("DIAMOND", "GRID", "WAVES", "HEX_DOTS", "MANDALA", "STRIPES")

private val PatternColorChoices = listOf(
    "#00E5C3", "#7C6BFF", "#FFB347", "#FF5C77", "#38BDF8",
    "#22C55E", "#F8FAFC", "#0D1017", "#151A24", "#1E1B4B"
)

@Composable
fun PatternLabScreen(
    presets: List<PatternPresetEntity>,
    onSavePreset: (PatternPresetEntity, Boolean) -> Unit,
    onDeletePreset: (PatternPresetEntity) -> Unit,
    onBack: () -> Unit
) {
    var name by remember { mutableStateOf("Studio Pattern") }
    var patternType by remember { mutableStateOf("DIAMOND") }
    var primaryHex by remember { mutableStateOf("#00E5C3") }
    var secondaryHex by remember { mutableStateOf("#7C6BFF") }
    var backgroundHex by remember { mutableStateOf("#0D1017") }
    var density by remember { mutableFloatStateOf(8f) }
    var rotationDeg by remember { mutableFloatStateOf(15f) }
    var strokeWidthDp by remember { mutableFloatStateOf(2.5f) }
    var cornerRadiusDp by remember { mutableFloatStateOf(6f) }

    val activePreset = remember(
        name, patternType, primaryHex, secondaryHex, backgroundHex,
        density, rotationDeg, strokeWidthDp, cornerRadiusDp
    ) {
        PatternPresetEntity(
            name = name.ifBlank { "Studio Pattern" },
            patternType = patternType,
            primaryHex = primaryHex,
            secondaryHex = secondaryHex,
            backgroundHex = backgroundHex,
            density = density,
            rotationDeg = rotationDeg,
            strokeWidthDp = strokeWidthDp,
            cornerRadiusDp = cornerRadiusDp
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Pattern Lab",
            subtitle = "Mobile Geometric Pattern Designer",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Live Pattern Preview Canvas
            item {
                PatternCanvasPreview(
                    preset = activePreset,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                        .testTag("pattern_lab_canvas")
                )
            }

            // Action Buttons: Save Preset + Export PNG
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSavePreset(activePreset, false) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_pattern_preset_btn")
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Preset")
                    }
                    Button(
                        onClick = { onSavePreset(activePreset, true) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_pattern_png_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export PNG")
                    }
                }
            }

            // Pattern Type Picker
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Symmetry Engine", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PatternTypes) { type ->
                            FilterChip(
                                selected = patternType == type,
                                onClick = { patternType = type },
                                label = { Text(type.replace("_", " ")) }
                            )
                        }
                    }
                }
            }

            // Controls Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Pattern Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("Density: ${density.toInt()} cells", style = MaterialTheme.typography.labelLarge)
                        Slider(value = density, onValueChange = { density = it }, valueRange = 3f..16f)

                        Text("Rotation: ${rotationDeg.toInt()}°", style = MaterialTheme.typography.labelLarge)
                        Slider(value = rotationDeg, onValueChange = { rotationDeg = it }, valueRange = 0f..180f)

                        Text("Stroke Weight: ${String.format("%.1f", strokeWidthDp)} dp", style = MaterialTheme.typography.labelLarge)
                        Slider(value = strokeWidthDp, onValueChange = { strokeWidthDp = it }, valueRange = 1f..7f)

                        Text("Corner Radius: ${cornerRadiusDp.toInt()} dp", style = MaterialTheme.typography.labelLarge)
                        Slider(value = cornerRadiusDp, onValueChange = { cornerRadiusDp = it }, valueRange = 0f..24f)

                        ColorChoiceRow("Primary Stroke", primaryHex) { primaryHex = it }
                        ColorChoiceRow("Secondary Stroke", secondaryHex) { secondaryHex = it }
                        ColorChoiceRow("Canvas Background", backgroundHex) { backgroundHex = it }
                    }
                }
            }

            // Saved Presets
            if (presets.isNotEmpty()) {
                item {
                    Text("Saved Pattern Presets", style = MaterialTheme.typography.titleMedium)
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(presets, key = { it.id }) { preset ->
                            Surface(
                                modifier = Modifier
                                    .width(150.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        name = preset.name
                                        patternType = preset.patternType
                                        primaryHex = preset.primaryHex
                                        secondaryHex = preset.secondaryHex
                                        backgroundHex = preset.backgroundHex
                                        density = preset.density
                                        rotationDeg = preset.rotationDeg
                                        strokeWidthDp = preset.strokeWidthDp
                                        cornerRadiusDp = preset.cornerRadiusDp
                                    },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    PatternCanvasPreview(
                                        preset = preset,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(90.dp)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = preset.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { onDeletePreset(preset) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Delete preset",
                                                modifier = Modifier.size(16.dp)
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
}

@Composable
private fun ColorChoiceRow(
    label: String,
    selectedHex: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("$label ($selectedHex)", style = MaterialTheme.typography.labelSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(PatternColorChoices) { hex ->
                val isSelected = selectedHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(hexToColor(hex))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) Color.White else Color.Gray.copy(alpha = 0.5f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(hex) }
                )
            }
        }
    }
}
