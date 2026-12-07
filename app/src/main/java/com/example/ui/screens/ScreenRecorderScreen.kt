package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.OfflineMediaHelper
import com.example.recorder.ScreenRecordCropRegion
import com.example.recorder.ScreenRecordPermissionActivity
import com.example.recorder.ScreenRecordRegionOverlay
import com.example.recorder.ScreenRecordStore
import com.example.recorder.ScreenRecorderService
import com.example.recorder.ScreenRecordingItem
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar
import com.example.ui.components.glassPanelStyle
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Composable
fun ScreenRecorderScreen(
    onBack: () -> Unit,
    onOpenEdgeSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by ScreenRecordStore.state.collectAsStateWithLifecycle()
    val recordings by ScreenRecordStore.recordings.collectAsStateWithLifecycle()

    var playingItem by remember { mutableStateOf<ScreenRecordingItem?>(null) }

    LaunchedEffect(Unit) {
        ScreenRecordStore.refreshRecordings(context)
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            ScreenRecordStore.clearStatusMessage()
        }
    }

    fun launchCaptureNow(withVoice: Boolean) {
        val crop = if (state.useRegion) state.cropRegion else ScreenRecordCropRegion.FULL_SCREEN
        ScreenRecordPermissionActivity.launch(
            context = context,
            withVoice = withVoice,
            cropRegion = crop
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            ScreenRecordStore.updateSettings(withVoice = true)
            launchCaptureNow(withVoice = true)
        } else {
            ScreenRecordStore.updateSettings(withVoice = false)
            Toast.makeText(context, "Mic denied — recording silent screen", Toast.LENGTH_SHORT).show()
            launchCaptureNow(withVoice = false)
        }
    }

    fun startRecordingFlow() {
        if (state.isRecording) {
            ScreenRecorderService.stopRecording(context)
            return
        }
        if (state.withVoice && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            launchCaptureNow(withVoice = state.withVoice)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Screen Recorder",
            subtitle = "${recordings.size} videos",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("screen_recorder_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.isRecording) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanelStyle(cornerRadius = 22.dp, accentTint = CoralRose)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(CoralRose)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Recording • ${OfflineMediaHelper.formatDuration(state.elapsedMs)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CoralRose,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${if (state.useRegion) "Selected Area" else "Full Screen"}${if (state.withVoice) " • Voice On" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { ScreenRecorderService.stopRecording(context) },
                                colors = ButtonDefaults.buttonColors(containerColor = CoralRose),
                                modifier = Modifier.testTag("stop_screen_record_btn")
                            ) {
                                Icon(AppIcons.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }
                    }
                }
            }

            // Capture Controls & Region Selector Card
            item {
                val dm = context.resources.displayMetrics
                val cropForSize = if (state.useRegion) state.cropRegion else ScreenRecordCropRegion.FULL_SCREEN
                val (outW, outH) = cropForSize.computeOutputSize(dm.widthPixels, dm.heightPixels)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanelStyle(cornerRadius = 24.dp, accentTint = CyanTeal)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(AppIcons.Videocam, contentDescription = null, tint = CoralRose)
                                Text("Capture Setup", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = "${outW}×${outH}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Mode Toggle: Select Area vs Full Screen
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ModePillChip(
                                label = "Select Area",
                                selected = state.useRegion,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("record_mode_area"),
                                onClick = { ScreenRecordStore.updateSettings(useRegion = true) }
                            )
                            ModePillChip(
                                label = "Full Screen",
                                selected = !state.useRegion,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("record_mode_full"),
                                onClick = { ScreenRecordStore.updateSettings(useRegion = false) }
                            )
                        }

                        if (state.useRegion) {
                            // Interactive mini region canvas
                            RegionPreviewEditor(
                                cropRegion = state.cropRegion,
                                onChange = { updated ->
                                    ScreenRecordStore.updateSettings(useRegion = true, cropRegion = updated)
                                }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "Center" to ScreenRecordCropRegion(0.10f, 0.22f, 0.90f, 0.70f),
                                    "Top" to ScreenRecordCropRegion(0.04f, 0.06f, 0.96f, 0.50f),
                                    "Bottom" to ScreenRecordCropRegion(0.04f, 0.48f, 0.96f, 0.92f),
                                    "Square" to ScreenRecordCropRegion(0.12f, 0.26f, 0.88f, 0.68f)
                                ).forEach { (presetName, presetRect) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            ScreenRecordStore.updateSettings(useRegion = true, cropRegion = presetRect)
                                        },
                                        label = { Text(presetName, maxLines = 1) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    val opened = ScreenRecordRegionOverlay.openSelectorOverlay(context)
                                    if (!opened) {
                                        Toast.makeText(
                                            context,
                                            "Enable Overlay or Accessibility to pick area over other apps",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        onOpenEdgeSettings()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pick_area_over_apps_btn")
                            ) {
                                Icon(AppIcons.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Select Area Over Screen")
                            }
                        }

                        // Voice Microphone Toggle
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (state.withVoice) AppIcons.Mic else AppIcons.MicOff,
                                    contentDescription = null,
                                    tint = if (state.withVoice) CoralRose else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column {
                                    Text("Record With Voice", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (state.withVoice) "Microphone enabled" else "Muted video",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = state.withVoice,
                                onCheckedChange = { enabled ->
                                    ScreenRecordStore.updateSettings(withVoice = enabled)
                                },
                                modifier = Modifier.testTag("switch_record_voice")
                            )
                        }

                        Button(
                            onClick = { startRecordingFlow() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.isRecording) CoralRose else MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("start_screen_record_btn")
                        ) {
                            Icon(
                                imageVector = if (state.isRecording) AppIcons.Stop else AppIcons.FiberManualRecord,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (state.isRecording) "Stop Recording" else "Start Recording",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (recordings.isEmpty()) {
                item {
                    EmptyStudioState(
                        icon = AppIcons.Movie,
                        title = "No Screen Recordings",
                        tip = "Select a screen area or full screen and record with or without voice."
                    )
                }
            } else {
                items(recordings, key = { it.filePath }) { item ->
                    ScreenRecordingRowCard(
                        item = item,
                        onPlay = { playingItem = item },
                        onSaveGallery = {
                            scope.launch {
                                val ok = ScreenRecordStore.saveVideoToGallery(context, item.filePath)
                                Toast.makeText(
                                    context,
                                    if (ok) "Saved to Movies/ActionBubble" else "Could not save to Gallery",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onShare = {
                            OfflineMediaHelper.shareFile(context, item.filePath, "video/mp4", "Share Screen Recording")
                        },
                        onDelete = {
                            scope.launch {
                                ScreenRecordStore.deleteRecording(context, item.filePath)
                            }
                        }
                    )
                }
            }
        }
    }

    playingItem?.let { item ->
        VideoPlayerDialog(
            item = item,
            onDismiss = { playingItem = null }
        )
    }
}

@Composable
private fun ModePillChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun RegionPreviewEditor(
    cropRegion: ScreenRecordCropRegion,
    onChange: (ScreenRecordCropRegion) -> Unit
) {
    val g = MaterialTheme.glass
    var activeHandle by remember { mutableIntStateOf(0) }
    val latestRegion by rememberUpdatedState(cropRegion)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (g.isDark) Color(0xFF0A1322) else Color(0xFFE7EFFA))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center
    ) {
        // Phone frame aspect preview (9:16)
        Box(
            modifier = Modifier
                .width(106.dp)
                .height(186.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (g.isDark) Color(0xFF142238) else Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val fx = (offset.x / w).coerceIn(0f, 1f)
                                val fy = (offset.y / h).coerceIn(0f, 1f)
                                val r = latestRegion
                                val tol = 0.14f
                                activeHandle = when {
                                    abs(fx - r.leftFrac) <= tol && abs(fy - r.topFrac) <= tol -> 2
                                    abs(fx - r.rightFrac) <= tol && abs(fy - r.topFrac) <= tol -> 3
                                    abs(fx - r.leftFrac) <= tol && abs(fy - r.bottomFrac) <= tol -> 4
                                    abs(fx - r.rightFrac) <= tol && abs(fy - r.bottomFrac) <= tol -> 5
                                    else -> 1
                                }
                            },
                            onDragEnd = { activeHandle = 0 },
                            onDragCancel = { activeHandle = 0 },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val dx = dragAmount.x / w
                                val dy = dragAmount.y / h
                                val r = latestRegion
                                val minSpan = 0.16f
                                val next = when (activeHandle) {
                                    1 -> {
                                        val rw = r.widthFrac
                                        val rh = r.heightFrac
                                        val nl = (r.leftFrac + dx).coerceIn(0f, max(0f, 1f - rw))
                                        val nt = (r.topFrac + dy).coerceIn(0f, max(0f, 1f - rh))
                                        ScreenRecordCropRegion(nl, nt, nl + rw, nt + rh)
                                    }
                                    2 -> r.copy(
                                        leftFrac = (r.leftFrac + dx).coerceIn(0f, r.rightFrac - minSpan),
                                        topFrac = (r.topFrac + dy).coerceIn(0f, r.bottomFrac - minSpan)
                                    )
                                    3 -> r.copy(
                                        rightFrac = (r.rightFrac + dx).coerceIn(r.leftFrac + minSpan, 1f),
                                        topFrac = (r.topFrac + dy).coerceIn(0f, r.bottomFrac - minSpan)
                                    )
                                    4 -> r.copy(
                                        leftFrac = (r.leftFrac + dx).coerceIn(0f, r.rightFrac - minSpan),
                                        bottomFrac = (r.bottomFrac + dy).coerceIn(r.topFrac + minSpan, 1f)
                                    )
                                    5 -> r.copy(
                                        rightFrac = (r.rightFrac + dx).coerceIn(r.leftFrac + minSpan, 1f),
                                        bottomFrac = (r.bottomFrac + dy).coerceIn(r.topFrac + minSpan, 1f)
                                    )
                                    else -> r
                                }.clamped(minSpan)
                                onChange(next)
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                val l = cropRegion.leftFrac * w
                val t = cropRegion.topFrac * h
                val r = cropRegion.rightFrac * w
                val b = cropRegion.bottomFrac * h

                // Dim outside selected box
                val scrim = Color(0x88040812)
                drawRect(scrim, Offset.Zero, Size(w, t))
                drawRect(scrim, Offset(0f, b), Size(w, h - b))
                drawRect(scrim, Offset(0f, t), Size(l, b - t))
                drawRect(scrim, Offset(r, t), Size(w - r, b - t))

                drawRect(
                    color = CyanTeal,
                    topLeft = Offset(l, t),
                    size = Size(r - l, b - t),
                    style = Stroke(width = 2.dp.toPx())
                )
                val dotR = 4.dp.toPx()
                listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { pt ->
                    drawCircle(Color.White, dotR, pt)
                }
            }
        }
    }
}

@Composable
private fun ScreenRecordingRowCard(
    item: ScreenRecordingItem,
    onPlay: () -> Unit,
    onSaveGallery: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var thumb by remember(item.filePath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.filePath) {
        thumb = ScreenRecordStore.extractVideoThumbnail(item.filePath)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanelStyle(cornerRadius = 20.dp)
            .clickable(onClick = onPlay)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 76.dp, height = 64.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = thumb
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = item.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Play video",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = OfflineMediaHelper.formatDateTime(item.createdAt),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${OfflineMediaHelper.formatDuration(item.durationMs)} • ${item.widthPx}×${item.heightPx} • ${OfflineMediaHelper.formatFileSize(item.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BadgePill(
                            text = if (item.isRegionCrop) "Selected Area" else "Full Screen",
                            tint = CyanTeal
                        )
                        BadgePill(
                            text = if (item.hasAudio) "Voice" else "Silent",
                            tint = if (item.hasAudio) CoralRose else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPlay,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onSaveGallery,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(AppIcons.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Gallery", maxLines = 1)
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = "Share recording")
                }
                IconButton(onClick = onDelete) {
                    Icon(AppIcons.DeleteOutline, contentDescription = "Delete recording", tint = CoralRose)
                }
            }
        }
    }
}

@Composable
private fun BadgePill(text: String, tint: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = tint,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
private fun VideoPlayerDialog(
    item: ScreenRecordingItem,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0B111E),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.widthPx}×${item.heightPx} • ${OfflineMediaHelper.formatDuration(item.durationMs)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close player", tint = Color.White)
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(Uri.fromFile(File(item.filePath)))
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                start()
                            }
                            setOnErrorListener { _, _, _ ->
                                OfflineMediaHelper.openFileWithViewer(ctx, item.filePath, "video/mp4")
                                true
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }
        }
    }
}
