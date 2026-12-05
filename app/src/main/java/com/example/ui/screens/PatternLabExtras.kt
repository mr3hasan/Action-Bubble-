package com.example.ui.screens

import android.app.WallpaperManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.PatternPresetEntity
import com.example.ui.components.PatternCanvasPreview
import com.example.ui.components.hexToColor
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class PatternStateSnapshot(
    val name: String,
    val patternType: String,
    val primaryHex: String,
    val secondaryHex: String,
    val backgroundHex: String,
    val density: Float,
    val rotationDeg: Float,
    val strokeWidthDp: Float,
    val cornerRadiusDp: Float,
    val sourceImagePath: String?
) {
    fun toPreset(): PatternPresetEntity = PatternPresetEntity(
        name = name.ifBlank { "Studio Pattern" },
        patternType = patternType,
        primaryHex = primaryHex,
        secondaryHex = secondaryHex,
        backgroundHex = backgroundHex,
        density = density,
        rotationDeg = rotationDeg,
        strokeWidthDp = strokeWidthDp,
        cornerRadiusDp = cornerRadiusDp,
        sourceImagePath = sourceImagePath
    )
}

data class PatternPalettePreset(
    val name: String,
    val primaryHex: String,
    val secondaryHex: String,
    val backgroundHex: String
)

val CuratedPatternPalettes = listOf(
    PatternPalettePreset("Cyber Aurora", "#00E5C3", "#7C6BFF", "#0D1017"),
    PatternPalettePreset("Sunset Gold", "#FFB347", "#FF5C77", "#181018"),
    PatternPalettePreset("Ocean Glass", "#38BDF8", "#818CF8", "#0A192F"),
    PatternPalettePreset("Emerald Mint", "#22C55E", "#14B8A6", "#071912"),
    PatternPalettePreset("Sakura Velvet", "#FB7185", "#F472B6", "#1F0D18"),
    PatternPalettePreset("Royal Indigo", "#A78BFA", "#38BDF8", "#131129"),
    PatternPalettePreset("Monochrome", "#F8FAFC", "#94A3B8", "#0F172A"),
    PatternPalettePreset("Warm Cream", "#0F766E", "#E11D48", "#F8FAFC")
)

val CuratedPatternTemplates = listOf(
    PatternPresetEntity(
        name = "Cyber Lattice",
        patternType = "DIAMOND",
        primaryHex = "#00E5C3",
        secondaryHex = "#7C6BFF",
        backgroundHex = "#0D1017",
        density = 8f,
        rotationDeg = 15f,
        strokeWidthDp = 2.5f,
        cornerRadiusDp = 6f
    ),
    PatternPresetEntity(
        name = "Prism Kaleido",
        patternType = "KALEIDOSCOPE",
        primaryHex = "#38BDF8",
        secondaryHex = "#F472B6",
        backgroundHex = "#0B1120",
        density = 7f,
        rotationDeg = 0f,
        strokeWidthDp = 2f,
        cornerRadiusDp = 8f
    ),
    PatternPresetEntity(
        name = "Mandala Bloom",
        patternType = "MANDALA",
        primaryHex = "#FFB347",
        secondaryHex = "#FF5C77",
        backgroundHex = "#181018",
        density = 6f,
        rotationDeg = 0f,
        strokeWidthDp = 2.2f,
        cornerRadiusDp = 12f
    ),
    PatternPresetEntity(
        name = "Isometric Tri",
        patternType = "TRIANGLES",
        primaryHex = "#22C55E",
        secondaryHex = "#38BDF8",
        backgroundHex = "#071912",
        density = 7f,
        rotationDeg = 0f,
        strokeWidthDp = 2f,
        cornerRadiusDp = 4f
    ),
    PatternPresetEntity(
        name = "Chevron Pulse",
        patternType = "CHEVRON",
        primaryHex = "#A78BFA",
        secondaryHex = "#00E5C3",
        backgroundHex = "#131129",
        density = 8f,
        rotationDeg = 0f,
        strokeWidthDp = 3f,
        cornerRadiusDp = 6f
    ),
    PatternPresetEntity(
        name = "Bauhaus Rings",
        patternType = "CIRCLES",
        primaryHex = "#F8FAFC",
        secondaryHex = "#38BDF8",
        backgroundHex = "#0F172A",
        density = 6f,
        rotationDeg = 22f,
        strokeWidthDp = 2.4f,
        cornerRadiusDp = 16f
    ),
    PatternPresetEntity(
        name = "Amber Ripples",
        patternType = "WAVES",
        primaryHex = "#FFB347",
        secondaryHex = "#FF5C77",
        backgroundHex = "#151A24",
        density = 7f,
        rotationDeg = 0f,
        strokeWidthDp = 3f,
        cornerRadiusDp = 12f
    ),
    PatternPresetEntity(
        name = "Hex Honeycomb",
        patternType = "HEX_DOTS",
        primaryHex = "#00E5C3",
        secondaryHex = "#38BDF8",
        backgroundHex = "#0A1424",
        density = 8f,
        rotationDeg = 30f,
        strokeWidthDp = 2.2f,
        cornerRadiusDp = 8f
    )
)

fun generateRemixSnapshot(current: PatternStateSnapshot): PatternStateSnapshot {
    val proceduralTypes = listOf("DIAMOND", "KALEIDOSCOPE", "MANDALA", "TRIANGLES", "CHEVRON", "CIRCLES", "WAVES", "HEX_DOTS", "GRID")
    val nextType = if (current.patternType == "PHOTO" && !current.sourceImagePath.isNullOrBlank()) {
        "PHOTO"
    } else {
        proceduralTypes.filter { it != current.patternType }.random()
    }
    val palette = CuratedPatternPalettes.random()
    val nextDensity = if (nextType == "PHOTO") {
        (2..6).random().toFloat()
    } else {
        (5..12).random().toFloat()
    }
    val nextRot = listOf(0f, 15f, 30f, 45f, 60f, 90f).random()
    val nextStroke = listOf(1.5f, 2.0f, 2.5f, 3.2f, 4.0f).random()
    val nextCorner = listOf(2f, 6f, 10f, 16f, 22f).random()
    return current.copy(
        name = if (nextType == "PHOTO") current.name else "${palette.name.split(" ").first()} ${nextType.lowercase().replace("_", " ").replaceFirstChar { it.uppercase() }}",
        patternType = nextType,
        primaryHex = palette.primaryHex,
        secondaryHex = palette.secondaryHex,
        backgroundHex = palette.backgroundHex,
        density = nextDensity,
        rotationDeg = nextRot,
        strokeWidthDp = nextStroke,
        cornerRadiusDp = nextCorner
    )
}

@Composable
fun CustomColorPickerDialog(
    title: String,
    initialHex: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val parsed = remember(initialHex) {
        runCatching { android.graphics.Color.parseColor(initialHex) }.getOrDefault(android.graphics.Color.CYAN)
    }
    var red by remember { mutableFloatStateOf(android.graphics.Color.red(parsed).toFloat()) }
    var green by remember { mutableFloatStateOf(android.graphics.Color.green(parsed).toFloat()) }
    var blue by remember { mutableFloatStateOf(android.graphics.Color.blue(parsed).toFloat()) }

    val hexString = remember(red, green, blue) {
        String.format("#%02X%02X%02X", red.roundToInt().coerceIn(0, 255), green.roundToInt().coerceIn(0, 255), blue.roundToInt().coerceIn(0, 255))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom $title") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(hexToColor(hexString))
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                    Text(
                        text = hexString,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text("Red: ${red.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(value = red, onValueChange = { red = it }, valueRange = 0f..255f)
                Text("Green: ${green.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(value = green, onValueChange = { green = it }, valueRange = 0f..255f)
                Text("Blue: ${blue.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(value = blue, onValueChange = { blue = it }, valueRange = 0f..255f)
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(hexString) }) {
                Text("Apply Color")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PatternFullscreenDialog(
    preset: PatternPresetEntity,
    onDismiss: () -> Unit,
    onExportAssetVault: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isWorking by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060A12))
                .padding(16.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            PatternCanvasPreview(
                preset = preset,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
            )

            // Top header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black.copy(alpha = 0.58f)
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Fullscreen", tint = Color.White)
                }
            }

            // Bottom Action Bar
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xEE0F172A),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(8.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (!isWorking) {
                                    scope.launch {
                                        isWorking = true
                                        val saved = OfflineMediaHelper.savePatternToGallery(context, preset)
                                        isWorking = false
                                        Toast.makeText(
                                            context,
                                            if (saved) "Saved to Gallery" else "Exported to Assets",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        if (!saved) onExportAssetVault()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Gallery")
                        }
                        OutlinedButton(
                            onClick = {
                                if (!isWorking) {
                                    scope.launch {
                                        isWorking = true
                                        OfflineMediaHelper.sharePatternPng(context, preset)
                                        isWorking = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Share")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (!isWorking) {
                                    scope.launch {
                                        isWorking = true
                                        val ok = OfflineMediaHelper.setPatternAsWallpaper(
                                            context,
                                            preset,
                                            WallpaperManager.FLAG_SYSTEM
                                        )
                                        isWorking = false
                                        Toast.makeText(
                                            context,
                                            if (ok) "Home screen wallpaper applied" else "Could not set wallpaper",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Wallpaper, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Home Screen")
                        }
                        Button(
                            onClick = {
                                if (!isWorking) {
                                    scope.launch {
                                        isWorking = true
                                        val ok = OfflineMediaHelper.setPatternAsWallpaper(
                                            context,
                                            preset,
                                            WallpaperManager.FLAG_LOCK
                                        )
                                        isWorking = false
                                        Toast.makeText(
                                            context,
                                            if (ok) "Lock screen wallpaper applied" else "Could not set lock wallpaper",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Lock Screen")
                        }
                    }
                }
            }
        }
    }
}
