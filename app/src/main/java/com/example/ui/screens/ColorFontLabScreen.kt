package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ColorFontPresetEntity
import com.example.ui.components.StudioTopBar
import com.example.ui.components.hexToColor
import com.example.ui.theme.StudioFontOptions
import com.example.ui.theme.fontFamilyForKey
import kotlin.math.max
import kotlin.math.min

@Composable
fun ColorFontLabScreen(
    presets: List<ColorFontPresetEntity>,
    extractedPalette: List<String>,
    currentAccentHex: String,
    currentFontKey: String,
    onExtractFromUri: (Uri) -> Unit,
    onSavePreset: (String, String, String, String, String, String, String) -> Unit,
    onDeletePreset: (ColorFontPresetEntity) -> Unit,
    onApplyTheme: (String, String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) }

    // Color Studio State
    var hue by remember { mutableFloatStateOf(170f) }
    var saturation by remember { mutableFloatStateOf(0.88f) }
    var lightness by remember { mutableFloatStateOf(0.90f) }
    var bgHex by remember { mutableStateOf("#0D1017") }
    var presetName by remember { mutableStateOf("Custom Studio Kit") }

    // Font Studio State
    var selectedFontKey by remember { mutableStateOf(currentFontKey) }
    var sampleText by remember { mutableStateOf("Action Bubble — আমার ক্রিয়েটিভ স্টুডিও 2026") }
    var fontSizeSp by remember { mutableFloatStateOf(24f) }
    var letterSpacingSp by remember { mutableFloatStateOf(0f) }

    val primaryInt = remember(hue, saturation, lightness) {
        AndroidColor.HSVToColor(floatArrayOf(hue, saturation, lightness))
    }
    val primaryHex = remember(primaryInt) { String.format("#%06X", 0xFFFFFF and primaryInt) }
    val primaryColor = Color(primaryInt)
    val bgColor = hexToColor(bgHex)

    // Harmonies
    val harmonies = remember(hue, saturation, lightness) {
        listOf(
            "Complement" to hsvToHex((hue + 180f) % 360f, saturation, lightness),
            "Analogous A" to hsvToHex((hue + 30f) % 360f, saturation, lightness),
            "Analogous B" to hsvToHex((hue + 330f) % 360f, saturation, lightness),
            "Triad A" to hsvToHex((hue + 120f) % 360f, saturation, lightness),
            "Triad B" to hsvToHex((hue + 240f) % 360f, saturation, lightness)
        )
    }

    val contrastRatio = remember(primaryColor, bgColor) {
        val l1 = primaryColor.luminance() + 0.05f
        val l2 = bgColor.luminance() + 0.05f
        max(l1, l2) / min(l1, l2)
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onExtractFromUri(uri) }

    fun copyHex(hex: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Color HEX", hex))
        Toast.makeText(context, "Copied $hex", Toast.LENGTH_SHORT).show()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Color & Font Lab",
            subtitle = "Harmonies, WCAG contrast & local typography",
            onBack = onBack
        )

        TabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                text = { Text("Color Lab") },
                icon = { Icon(Icons.Default.ColorLens, contentDescription = null) }
            )
            Tab(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                text = { Text("Font Lab") },
                icon = { Icon(Icons.Default.TextFields, contentDescription = null) }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (activeTab == 0) {
                // Live Contrast & Swatch Card
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = bgColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = primaryHex,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = primaryColor,
                                    modifier = Modifier.clickable { copyHex(primaryHex) }
                                )
                                Surface(
                                    color = primaryColor,
                                    shape = CircleShape
                                ) {
                                    val badge = when {
                                        contrastRatio >= 7.0 -> "AAA ${String.format("%.1f", contrastRatio)}:1"
                                        contrastRatio >= 4.5 -> "AA ${String.format("%.1f", contrastRatio)}:1"
                                        else -> "LOW ${String.format("%.1f", contrastRatio)}:1"
                                    }
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (primaryColor.luminance() > 0.45f) Color.Black else Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Preview text on $bgHex surface — tap HEX to copy",
                                color = primaryColor.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }

                // HSV Sliders
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Hue: ${hue.toInt()}°", style = MaterialTheme.typography.labelLarge)
                            Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)

                            Text("Saturation: ${(saturation * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                            Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..1f)

                            Text("Brightness: ${(lightness * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                            Slider(value = lightness, onValueChange = { lightness = it }, valueRange = 0.1f..1f)

                            Text("Contrast Surface Background", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("#0D1017", "#1E2534", "#FFFFFF", "#F1F5F9").forEach { bg ->
                                    FilterChip(
                                        selected = bgHex == bg,
                                        onClick = { bgHex = bg },
                                        label = { Text(bg) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Harmonies
                item {
                    Text("Color Harmonies (tap to copy)", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(harmonies) { (label, hex) ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { copyHex(hex) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(hexToColor(hex))
                                    )
                                    Text(label, style = MaterialTheme.typography.labelSmall)
                                    Text(hex, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }

                // Image Palette Extractor
                item {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Colorize, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Extract Palette from Photo")
                    }
                    if (extractedPalette.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(extractedPalette) { hex ->
                                FilterChip(
                                    selected = false,
                                    onClick = { copyHex(hex) },
                                    label = { Text(hex) },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(hexToColor(hex))
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            } else {
                // Font Lab Specimen
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "LIVE SPECIMEN • ${StudioFontOptions.firstOrNull { it.key == selectedFontKey }?.displayName ?: "Space Grotesk"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = sampleText.ifBlank { "Action Bubble Studio" },
                                fontFamily = fontFamilyForKey(selectedFontKey),
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.32f).sp,
                                letterSpacing = letterSpacingSp.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryColor
                            )
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = sampleText,
                        onValueChange = { sampleText = it },
                        label = { Text("Test Text (English / বাংলা)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Font Size: ${fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge)
                            Slider(value = fontSizeSp, onValueChange = { fontSizeSp = it }, valueRange = 14f..42f)

                            Text("Letter Spacing: ${String.format("%.1f", letterSpacingSp)} sp", style = MaterialTheme.typography.labelLarge)
                            Slider(value = letterSpacingSp, onValueChange = { letterSpacingSp = it }, valueRange = -1.5f..6f)
                        }
                    }
                }

                item {
                    Text("Bundled Studio Font Families", style = MaterialTheme.typography.titleMedium)
                }

                items(StudioFontOptions, key = { it.key }) { option ->
                    val selected = selectedFontKey == option.key
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { selectedFontKey = option.key }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = option.displayName,
                                    fontFamily = option.family,
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(option.category, style = MaterialTheme.typography.labelSmall)
                            }
                            if (selected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            // Save & Apply Combination
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = presetName,
                            onValueChange = { presetName = it },
                            label = { Text("Color & Font Kit Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onSavePreset(
                                        presetName,
                                        primaryHex,
                                        harmonies.first().second,
                                        bgHex,
                                        "#151A24",
                                        selectedFontKey,
                                        sampleText
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Save Kit")
                            }
                            Button(
                                onClick = { onApplyTheme(primaryHex, selectedFontKey) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apply_color_font_theme_btn")
                            ) {
                                Text("Apply to App")
                            }
                        }
                    }
                }
            }

            if (presets.isNotEmpty()) {
                item {
                    Text("Saved Color & Font Kits", style = MaterialTheme.typography.titleMedium)
                }
                items(presets, key = { it.id }) { kit ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(hexToColor(kit.primaryHex))
                                )
                                Column {
                                    Text(
                                        text = kit.name,
                                        fontFamily = fontFamilyForKey(kit.displayFontKey),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "${kit.primaryHex} • ${kit.displayFontKey}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(onClick = { onApplyTheme(kit.primaryHex, kit.displayFontKey) }) {
                                Text("Apply")
                            }
                            IconButton(onClick = { onDeletePreset(kit) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun hsvToHex(h: Float, s: Float, v: Float): String {
    val c = AndroidColor.HSVToColor(floatArrayOf(h, s, v))
    return String.format("#%06X", 0xFFFFFF and c)
}
