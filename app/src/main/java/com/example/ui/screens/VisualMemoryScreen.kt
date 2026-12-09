package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.VisualMemoryEntity
import com.example.recorder.RegionOverlayMode
import com.example.recorder.ScreenRecordRegionOverlay
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar
import com.example.ui.components.glassPanelStyle
import com.example.ui.components.hexToColor
import java.io.File

private val ColorFamilyFilters = listOf(
    "All" to Color.Gray,
    "Cyan" to Color(0xFF00E5C3),
    "Blue" to Color(0xFF38BDF8),
    "Purple" to Color(0xFF7C6BFF),
    "Green" to Color(0xFF22C55E),
    "Yellow" to Color(0xFFFACC15),
    "Orange" to Color(0xFFFFB347),
    "Red" to Color(0xFFFF5C77),
    "Dark" to Color(0xFF1E293B),
    "Light" to Color(0xFFE2E8F0)
)

private val VisualCategories = listOf("All", "Screenshot", "UI Design", "Study", "Receipt", "Annotated", "Pattern")

@Composable
fun VisualMemoryScreen(
    memories: List<VisualMemoryEntity>,
    searchQuery: String,
    selectedColorFamily: String,
    selectedCategory: String,
    onSearchChange: (String) -> Unit,
    onColorFamilySelect: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onImportUri: (Uri, String, String, String, String) -> Unit,
    onSaveSketch: (Bitmap, String, String, String) -> Unit,
    onToggleFavorite: (VisualMemoryEntity) -> Unit,
    onUpdateMetadata: (VisualMemoryEntity, String, String, String, String) -> Unit,
    onScanOcr: (VisualMemoryEntity) -> Unit = {},
    onDelete: (VisualMemoryEntity) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var showSketchDialog by remember { mutableStateOf(false) }
    var selectedDetail by remember { mutableStateOf<VisualMemoryEntity?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) pendingUri = uri }
    )

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Visual Memory",
            subtitle = "${memories.size} visuals",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { showSketchDialog = true },
                    modifier = Modifier.testTag("open_sketch_capture")
                ) {
                    Icon(Icons.Default.Draw, contentDescription = "Quick Sketch Capture")
                }
                IconButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.testTag("import_screenshot_button")
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Import Screenshot")
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Smart Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search OCR, tags or #hex...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("smart_screenshot_search_input")
            )

            // Search by Color Family
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ColorFamilyFilters) { (name, dotColor) ->
                    val selected = selectedColorFamily == name
                    FilterChip(
                        selected = selected,
                        onClick = { onColorFamilySelect(name) },
                        label = { Text(name) },
                        leadingIcon = if (name != "All") {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                        .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                )
                            }
                        } else null
                    )
                }
            }

            // Category Filter
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VisualCategories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onCategorySelect(cat) },
                        label = { Text(cat) }
                    )
                }
            }

            // Screen Capture Quick Controls (Floating Shutter & Area Shot)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanelStyle(cornerRadius = 18.dp, accentTint = MaterialTheme.colorScheme.primary)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val opened = ScreenRecordRegionOverlay.showScreenshotShutter(context)
                                if (opened) {
                                    Toast.makeText(
                                        context,
                                        "Floating Shot ready — switch to any app and tap 📸 Shot",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Enable Side Edge / Overlay or Accessibility first",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_floating_shutter")
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Float Shutter", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                val opened = ScreenRecordRegionOverlay.openSelectorOverlay(
                                    context = context,
                                    mode = RegionOverlayMode.SCREENSHOT
                                )
                                if (!opened) {
                                    Toast.makeText(
                                        context,
                                        "Enable Side Edge / Overlay or Accessibility for Area Shot",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_area_screenshot")
                        ) {
                            Icon(Icons.Default.Fullscreen, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Area Shot", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        text = "Captures any standard screen to Visual Memory & Gallery. Banking/DRM apps enforce Android FLAG_SECURE.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Import & Sketch Quick Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_pick_screenshot")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import Shot")
                }
                OutlinedButton(
                    onClick = { showSketchDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_sketch_shot")
                ) {
                    Icon(Icons.Default.Brush, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Quick Sketch")
                }
            }

            if (memories.isEmpty()) {
                EmptyStudioState(
                    icon = Icons.Default.ImageSearch,
                    title = "No visuals yet",
                    tip = "",
                    actionLabel = "Import",
                    onAction = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    contentPadding = PaddingValues(bottom = 110.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(memories, key = { it.id }) { item ->
                        VisualMemoryGridCard(
                            item = item,
                            onClick = { selectedDetail = item },
                            onFavoriteClick = { onToggleFavorite(item) }
                        )
                    }
                }
            }
        }
    }

    pendingUri?.let { uri ->
        ImportScreenshotMetadataDialog(
            onDismiss = { pendingUri = null },
            onConfirm = { title, tags, category, notes ->
                onImportUri(uri, title, tags, category, notes)
                pendingUri = null
            }
        )
    }

    if (showSketchDialog) {
        QuickSketchCaptureDialog(
            onDismiss = { showSketchDialog = false },
            onSaveBitmap = { bmp, title, tags, notes ->
                onSaveSketch(bmp, title, tags, notes)
                showSketchDialog = false
            }
        )
    }

    selectedDetail?.let { item ->
        VisualMemoryDetailDialog(
            item = item,
            onDismiss = { selectedDetail = null },
            onCopyText = { text, msg ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Visual Memory Text", text))
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            },
            onScanOcr = {
                onScanOcr(item)
                selectedDetail = null
            },
            onShare = {
                OfflineMediaHelper.shareFile(context, item.filePath, "image/png", "Share Visual Memory")
            },
            onUpdate = { title, tags, cat, notes ->
                onUpdateMetadata(item, title, tags, notes, cat)
                selectedDetail = null
            },
            onDelete = {
                onDelete(item)
                selectedDetail = null
            }
        )
    }
}

@Composable
private fun VisualMemoryGridCard(
    item: VisualMemoryEntity,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit
) {
    val swatches = remember(item.dominantHexesCsv) {
        item.dominantHexesCsv.split(",").filter { it.isNotBlank() }.take(4)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("visual_memory_card_${item.id}"),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                RoundedCornerShape(18.dp)
            )
        ) {
            Box {
                AsyncImage(
                    model = File(item.filePath),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(128.dp)
                )
                if (item.extractedText.isNotBlank()) {
                    Text(
                        text = "OCR",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xBB0F172A))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                IconButton(
                    onClick = onFavoriteClick,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Icon(
                        imageVector = if (item.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Favorite",
                        tint = if (item.isFavorite) Color(0xFFFFB347) else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    swatches.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(hexToColor(hex))
                                .border(0.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = item.colorFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (item.tagsCsv.isNotBlank()) {
                    Text(
                        text = item.tagsCsv.split(",").joinToString(" ") { "#${it.trim()}" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportScreenshotMetadataDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, tags: String, category: String, notes: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Screenshot") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Index Visual Memory") },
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
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("Tags") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VisualCategories.drop(1)) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(title, tags, category, notes) }) {
                Text("Save Visual")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private data class DrawStroke(
    val points: List<Offset>,
    val color: Color,
    val widthPx: Float
)

@Composable
private fun QuickSketchCaptureDialog(
    onDismiss: () -> Unit,
    onSaveBitmap: (Bitmap, String, String, String) -> Unit
) {
    var strokes by remember { mutableStateOf<List<DrawStroke>>(emptyList()) }
    var currentPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var selectedColor by remember { mutableStateOf(Color(0xFF00E5C3)) }
    var canvasSize by remember { mutableStateOf(IntSize(600, 600)) }
    var title by remember { mutableStateOf("Quick Sketch Shot") }

    val brushColors = listOf(
        Color(0xFF00E5C3),
        Color(0xFFFFB347),
        Color(0xFFFF5C77),
        Color(0xFF7C6BFF),
        Color.White
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick Sketch & Annotate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Sketch Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        brushColors.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        width = if (selectedColor == c) 2.5.dp else 1.dp,
                                        color = if (selectedColor == c) Color.White else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = c }
                            )
                        }
                    }
                    TextButton(onClick = { strokes = emptyList() }) { Text("Clear") }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(selectedColor) {
                            detectDragGestures(
                                onDragStart = { start -> currentPoints = listOf(start) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentPoints = currentPoints + change.position
                                },
                                onDragEnd = {
                                    if (currentPoints.size > 1) {
                                        strokes = strokes + DrawStroke(currentPoints, selectedColor, 8f)
                                    }
                                    currentPoints = emptyList()
                                }
                            )
                        }
                ) {
                    fun drawPathFrom(pts: List<Offset>, color: Color, width: Float) {
                        if (pts.size < 2) return
                        val path = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            pts.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    strokes.forEach { drawPathFrom(it.points, it.color, it.widthPx) }
                    drawPathFrom(currentPoints, selectedColor, 8f)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val w = canvasSize.width.coerceAtLeast(400)
                val h = canvasSize.height.coerceAtLeast(300)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = AndroidCanvas(bmp)
                c.drawColor(android.graphics.Color.parseColor("#0F172A"))
                strokes.forEach { s ->
                    if (s.points.size >= 2) {
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = s.color.toArgb()
                            strokeWidth = s.widthPx
                            style = Paint.Style.STROKE
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                        }
                        val path = AndroidPath().apply {
                            moveTo(s.points.first().x, s.points.first().y)
                            s.points.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        c.drawPath(path, p)
                    }
                }
                onSaveBitmap(bmp, title, "sketch,capture", "Created in Quick Sketch pad")
            }) {
                Text("Save Shot")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun VisualMemoryDetailDialog(
    item: VisualMemoryEntity,
    onDismiss: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onScanOcr: () -> Unit,
    onShare: () -> Unit,
    onUpdate: (String, String, String, String) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember(item) { mutableStateOf(item.title) }
    var tags by remember(item) { mutableStateOf(item.tagsCsv) }
    var notes by remember(item) { mutableStateOf(item.notes) }
    val swatches = remember(item.dominantHexesCsv) {
        item.dominantHexesCsv.split(",").filter { it.isNotBlank() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Visual Memory Inspector") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    AsyncImage(
                        model = File(item.filePath),
                        contentDescription = item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.25f))
                    )
                }
                item {
                    Text(
                        text = "${item.widthPx}×${item.heightPx}px • ${OfflineMediaHelper.formatFileSize(item.fileSizeBytes)} • ${item.colorFamily}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Indexed OCR Text", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (item.extractedText.isNotBlank()) {
                                        TextButton(onClick = { onCopyText(item.extractedText, "Copied OCR text") }) {
                                            Text("Copy")
                                        }
                                    }
                                    TextButton(onClick = onScanOcr) {
                                        Text(if (item.extractedText.isBlank()) "Scan OCR" else "Re-scan")
                                    }
                                }
                            }
                            Text(
                                text = item.extractedText.ifBlank { "No OCR text" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                item {
                    Text("Palette", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(swatches) { hex ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onCopyText(hex, "Copied $hex") }
                                    .padding(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(hexToColor(hex))
                                        .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                )
                                Text(hex, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = tags,
                        onValueChange = { tags = it },
                        label = { Text("Tags") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share")
                        }
                        OutlinedButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onUpdate(title, tags, item.category, notes) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
