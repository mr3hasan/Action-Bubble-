package com.example.ui.screens

import android.app.WallpaperManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.example.ui.theme.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.PatternPresetEntity
import com.example.ui.components.PatternCanvasPreview
import com.example.ui.components.StudioTopBar
import com.example.ui.components.hexToColor
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private val PatternTypes = listOf(
    "PHOTO",
    "DIAMOND",
    "KALEIDOSCOPE",
    "MANDALA",
    "TRIANGLES",
    "CHEVRON",
    "CIRCLES",
    "GRID",
    "WAVES",
    "HEX_DOTS",
    "STRIPES"
)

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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember {
        mutableStateOf(
            PatternStateSnapshot(
                name = "Studio Pattern",
                patternType = "DIAMOND",
                primaryHex = "#00E5C3",
                secondaryHex = "#7C6BFF",
                backgroundHex = "#0D1017",
                density = 8f,
                rotationDeg = 15f,
                strokeWidthDp = 2.5f,
                cornerRadiusDp = 6f,
                sourceImagePath = null
            )
        )
    }
    var undoStack by remember { mutableStateOf<List<PatternStateSnapshot>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<PatternStateSnapshot>>(emptyList()) }

    fun applyStateChange(next: PatternStateSnapshot, recordHistory: Boolean = true) {
        if (next == state) return
        if (recordHistory) {
            undoStack = (undoStack + state).takeLast(25)
            redoStack = emptyList()
        }
        state = next
    }

    fun performUndo() {
        val prev = undoStack.lastOrNull() ?: return
        undoStack = undoStack.dropLast(1)
        redoStack = (redoStack + state).takeLast(25)
        state = prev
    }

    fun performRedo() {
        val next = redoStack.lastOrNull() ?: return
        redoStack = redoStack.dropLast(1)
        undoStack = (undoStack + state).takeLast(25)
        state = next
    }

    var isImportingPhoto by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var showFullscreenPreview by remember { mutableStateOf(false) }
    var editingColorTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // label to hex

    fun importCustomPhoto(uri: Uri, tempFileToDelete: File? = null) {
        scope.launch {
            isImportingPhoto = true
            val imported = OfflineMediaHelper.importPatternSourceFromUri(context, uri)
            tempFileToDelete?.let { runCatching { it.delete() } }
            isImportingPhoto = false
            if (imported != null) {
                val nextDensity = if (state.density > 6f || state.density < 1f) 3f else state.density
                applyStateChange(
                    state.copy(
                        name = if (state.name.isBlank() || state.name == "Studio Pattern") "Photo Pattern" else state.name,
                        patternType = "PHOTO",
                        sourceImagePath = imported.filePath,
                        density = nextDensity,
                        rotationDeg = 0f,
                        cornerRadiusDp = state.cornerRadiusDp.coerceAtLeast(10f),
                        primaryHex = imported.dominantHexes.firstOrNull() ?: state.primaryHex,
                        secondaryHex = imported.dominantHexes.getOrNull(1) ?: state.secondaryHex
                    )
                )
                Toast.makeText(context, "Photo applied to Pattern Lab", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Could not load selected image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) importCustomPhoto(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        val file = pendingCameraFile
        pendingCameraUri = null
        pendingCameraFile = null
        if (success && uri != null) {
            importCustomPhoto(uri, tempFileToDelete = file)
        } else {
            file?.let { runCatching { it.delete() } }
        }
    }

    fun launchGalleryPicker() {
        galleryLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun launchCameraCapture() {
        runCatching {
            val tmpFile = File(context.cacheDir, "pat_cam_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                tmpFile
            )
            pendingCameraFile = tmpFile
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingCameraFile?.let { f -> runCatching { f.delete() } }
            pendingCameraFile = null
            pendingCameraUri = null
            Toast.makeText(context, "Camera unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    val activePreset = remember(state) { state.toPreset() }

    fun ensureValidPhotoOrNotify(): Boolean {
        if (state.patternType == "PHOTO" && state.sourceImagePath.isNullOrBlank()) {
            Toast.makeText(context, "Select a photo first", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Pinned Top Workspace: Top Bar + Live Canvas + Export/Quick Actions + Symmetry Engine
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
        ) {
            StudioTopBar(
                title = "Pattern Lab",
                subtitle = "Pattern Studio",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = ::performUndo,
                        enabled = undoStack.isNotEmpty(),
                        modifier = Modifier.testTag("pattern_undo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(
                        onClick = ::performRedo,
                        enabled = redoStack.isNotEmpty(),
                        modifier = Modifier.testTag("pattern_redo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    IconButton(
                        onClick = { applyStateChange(generateRemixSnapshot(state)) },
                        modifier = Modifier.testTag("pattern_remix_btn")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "Remix Random Pattern")
                    }
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(198.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            RoundedCornerShape(18.dp)
                        )
                        .pointerInput(state.patternType) {
                            detectTransformGestures { _, _, zoom, rotation ->
                                if (zoom != 1f || rotation != 0f) {
                                    val minD = if (state.patternType == "PHOTO") 1f else 3f
                                    val maxD = if (state.patternType == "PHOTO") 12f else 16f
                                    val nextDensity = (state.density / zoom).coerceIn(minD, maxD)
                                    val nextRot = ((state.rotationDeg + rotation) % 180f + 180f) % 180f
                                    state = state.copy(density = nextDensity, rotationDeg = nextRot)
                                }
                            }
                        }
                        .testTag("pattern_lab_canvas")
                ) {
                    PatternCanvasPreview(
                        preset = activePreset,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Fullscreen / Wallpaper badge on top-right of canvas
                    FilledTonalIconButton(
                        onClick = { if (ensureValidPhotoOrNotify()) showFullscreenPreview = true },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(34.dp)
                            .testTag("pattern_fullscreen_btn"),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.52f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = "Fullscreen & Wallpaper",
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (isImportingPhoto) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    } else if (state.patternType == "PHOTO" && state.sourceImagePath.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Select Photo",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = ::launchGalleryPicker) {
                                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Gallery")
                                    }
                                    OutlinedButton(onClick = ::launchCameraCapture) {
                                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Camera")
                                    }
                                }
                            }
                        }
                    }
                }

                // Action Row: Save Preset + Export PNG + Share + Gallery + Wallpaper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            if (ensureValidPhotoOrNotify()) onSavePreset(activePreset, false)
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_pattern_preset_btn")
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Save", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            if (ensureValidPhotoOrNotify()) onSavePreset(activePreset, true)
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("export_pattern_png_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Export", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalIconButton(
                        onClick = {
                            if (!ensureValidPhotoOrNotify()) return@FilledTonalIconButton
                            scope.launch {
                                val saved = OfflineMediaHelper.savePatternToGallery(context, activePreset)
                                Toast.makeText(
                                    context,
                                    if (saved) "Saved to Gallery" else "Save failed",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("pattern_save_gallery_btn")
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = "Save to Phone Gallery", modifier = Modifier.size(18.dp))
                    }
                    FilledTonalIconButton(
                        onClick = {
                            if (!ensureValidPhotoOrNotify()) return@FilledTonalIconButton
                            scope.launch { OfflineMediaHelper.sharePatternPng(context, activePreset) }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("pattern_share_png_btn")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share PNG", modifier = Modifier.size(18.dp))
                    }
                    FilledTonalIconButton(
                        onClick = {
                            if (!ensureValidPhotoOrNotify()) return@FilledTonalIconButton
                            scope.launch {
                                val ok = OfflineMediaHelper.setPatternAsWallpaper(
                                    context,
                                    activePreset,
                                    WallpaperManager.FLAG_SYSTEM
                                )
                                Toast.makeText(
                                    context,
                                    if (ok) "Applied as wallpaper" else "Could not apply wallpaper",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("pattern_set_wallpaper_btn")
                    ) {
                        Icon(Icons.Default.Wallpaper, contentDescription = "Set Wallpaper", modifier = Modifier.size(18.dp))
                    }
                }

                // Symmetry Engine + Gallery & Camera Quick Actions
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Symmetry Engine", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(
                                onClick = ::launchGalleryPicker,
                                label = { Text("Gallery") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.PhotoLibrary,
                                        contentDescription = "Pick photo from Gallery",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("pattern_pick_gallery_btn")
                            )
                            AssistChip(
                                onClick = ::launchCameraCapture,
                                label = { Text("Camera") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.PhotoCamera,
                                        contentDescription = "Take photo with Camera",
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("pattern_take_photo_btn")
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PatternTypes) { type ->
                            val chipLabel = when (type) {
                                "PHOTO" -> "Custom Photo"
                                "KALEIDOSCOPE" -> "Kaleidoscope"
                                "HEX_DOTS" -> "Hex Dots"
                                else -> type.lowercase().replaceFirstChar { it.uppercase() }
                            }
                            FilterChip(
                                selected = state.patternType == type,
                                onClick = {
                                    if (type == "PHOTO" && state.sourceImagePath.isNullOrBlank()) {
                                        applyStateChange(state.copy(patternType = type))
                                        launchGalleryPicker()
                                    } else {
                                        val nextDensity = if (type != "PHOTO" && state.density < 3f) 8f else state.density
                                        applyStateChange(state.copy(patternType = type, density = nextDensity))
                                    }
                                },
                                label = { Text(chipLabel) }
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        // Scrollable Bottom Controls, Palettes, Quick Templates & Saved Presets
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Designer Color Palettes Strip + Swap Colors
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Color Palettes", style = MaterialTheme.typography.titleMedium)
                        AssistChip(
                            onClick = {
                                applyStateChange(
                                    state.copy(
                                        primaryHex = state.secondaryHex,
                                        secondaryHex = state.backgroundHex,
                                        backgroundHex = state.primaryHex
                                    )
                                )
                            },
                            label = { Text("Swap") },
                            leadingIcon = {
                                Icon(Icons.Default.SwapHoriz, contentDescription = "Swap Colors", modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CuratedPatternPalettes) { palette ->
                            val isSelected = state.primaryHex.equals(palette.primaryHex, true) &&
                                state.secondaryHex.equals(palette.secondaryHex, true) &&
                                state.backgroundHex.equals(palette.backgroundHex, true)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        applyStateChange(
                                            state.copy(
                                                primaryHex = palette.primaryHex,
                                                secondaryHex = palette.secondaryHex,
                                                backgroundHex = palette.backgroundHex
                                            )
                                        )
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(palette.primaryHex, palette.secondaryHex, palette.backgroundHex).forEach { hex ->
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(hexToColor(hex))
                                                .border(0.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                        )
                                    }
                                    Text(palette.name, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            // Precision Sliders & Custom Color Swatches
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
                            value = state.name,
                            onValueChange = { state = state.copy(name = it) },
                            label = { Text("Pattern Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (state.patternType == "PHOTO") {
                            val gridVal = state.density.toInt().coerceIn(1, 12)
                            Text("Quad-Mirror Grid: ${gridVal}×${gridVal}", style = MaterialTheme.typography.labelLarge)
                            Slider(
                                value = state.density.coerceIn(1f, 12f),
                                onValueChange = { state = state.copy(density = it) },
                                valueRange = 1f..12f
                            )
                        } else {
                            Text("Density: ${state.density.toInt()} cells", style = MaterialTheme.typography.labelLarge)
                            Slider(
                                value = state.density.coerceIn(3f, 16f),
                                onValueChange = { state = state.copy(density = it) },
                                valueRange = 3f..16f
                            )
                        }

                        Text("Rotation: ${state.rotationDeg.toInt()}°", style = MaterialTheme.typography.labelLarge)
                        Slider(
                            value = state.rotationDeg,
                            onValueChange = { state = state.copy(rotationDeg = it) },
                            valueRange = 0f..180f
                        )

                        Text(
                            text = if (state.patternType == "PHOTO") {
                                "Frame Border: ${String.format(Locale.US, "%.1f", state.strokeWidthDp)} dp"
                            } else {
                                "Stroke Weight: ${String.format(Locale.US, "%.1f", state.strokeWidthDp)} dp"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = state.strokeWidthDp,
                            onValueChange = { state = state.copy(strokeWidthDp = it) },
                            valueRange = 0f..7f
                        )

                        Text("Corner Radius: ${state.cornerRadiusDp.toInt()} dp", style = MaterialTheme.typography.labelLarge)
                        Slider(
                            value = state.cornerRadiusDp,
                            onValueChange = { state = state.copy(cornerRadiusDp = it) },
                            valueRange = 0f..24f
                        )

                        ColorChoiceRow(
                            label = "Primary Stroke",
                            selectedHex = state.primaryHex,
                            onSelect = { applyStateChange(state.copy(primaryHex = it)) },
                            onCustomClick = { editingColorTarget = "Primary Stroke" to state.primaryHex }
                        )
                        ColorChoiceRow(
                            label = "Secondary Stroke",
                            selectedHex = state.secondaryHex,
                            onSelect = { applyStateChange(state.copy(secondaryHex = it)) },
                            onCustomClick = { editingColorTarget = "Secondary Stroke" to state.secondaryHex }
                        )
                        ColorChoiceRow(
                            label = "Canvas Background",
                            selectedHex = state.backgroundHex,
                            onSelect = { applyStateChange(state.copy(backgroundHex = it)) },
                            onCustomClick = { editingColorTarget = "Canvas Background" to state.backgroundHex }
                        )
                    }
                }
            }

            // Ready-Made Curated Starter Templates
            item {
                Text("Designer Templates", style = MaterialTheme.typography.titleMedium)
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(CuratedPatternTemplates, key = { it.name }) { tpl ->
                        Surface(
                            modifier = Modifier
                                .width(136.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    applyStateChange(
                                        PatternStateSnapshot(
                                            name = tpl.name,
                                            patternType = tpl.patternType,
                                            primaryHex = tpl.primaryHex,
                                            secondaryHex = tpl.secondaryHex,
                                            backgroundHex = tpl.backgroundHex,
                                            density = tpl.density,
                                            rotationDeg = tpl.rotationDeg,
                                            strokeWidthDp = tpl.strokeWidthDp,
                                            cornerRadiusDp = tpl.cornerRadiusDp,
                                            sourceImagePath = null
                                        )
                                    )
                                },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                PatternCanvasPreview(
                                    preset = tpl,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(82.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = tpl.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // User Saved Presets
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
                                        applyStateChange(
                                            PatternStateSnapshot(
                                                name = preset.name,
                                                patternType = preset.patternType,
                                                primaryHex = preset.primaryHex,
                                                secondaryHex = preset.secondaryHex,
                                                backgroundHex = preset.backgroundHex,
                                                density = preset.density,
                                                rotationDeg = preset.rotationDeg,
                                                strokeWidthDp = preset.strokeWidthDp,
                                                cornerRadiusDp = preset.cornerRadiusDp,
                                                sourceImagePath = preset.sourceImagePath
                                            )
                                        )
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
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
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

    editingColorTarget?.let { (label, initialHex) ->
        CustomColorPickerDialog(
            title = label,
            initialHex = initialHex,
            onDismiss = { editingColorTarget = null },
            onConfirm = { pickedHex ->
                when (label) {
                    "Primary Stroke" -> applyStateChange(state.copy(primaryHex = pickedHex))
                    "Secondary Stroke" -> applyStateChange(state.copy(secondaryHex = pickedHex))
                    "Canvas Background" -> applyStateChange(state.copy(backgroundHex = pickedHex))
                }
                editingColorTarget = null
            }
        )
    }

    if (showFullscreenPreview) {
        PatternFullscreenDialog(
            preset = activePreset,
            onDismiss = { showFullscreenPreview = false },
            onExportAssetVault = { onSavePreset(activePreset, true) }
        )
    }
}

@Composable
private fun ColorChoiceRow(
    label: String,
    selectedHex: String,
    onSelect: (String) -> Unit,
    onCustomClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("$label ($selectedHex)", style = MaterialTheme.typography.labelSmall)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        .clickable(onClick = onCustomClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Custom $label",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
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
