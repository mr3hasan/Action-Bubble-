package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.audio.AudioEngineState
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.VoiceMemoEntity
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar
import com.example.ui.theme.CoralRose
import com.example.ui.theme.CyanTeal

@Composable
fun VoiceRecorderScreen(
    audioState: AudioEngineState,
    memos: List<VoiceMemoEntity>,
    onStartRecording: () -> Unit,
    onStopAndSaveRecording: (title: String, tag: String, note: String) -> Unit,
    onTogglePlay: (String) -> Unit,
    onToggleFavorite: (VoiceMemoEntity) -> Unit,
    onDelete: (VoiceMemoEntity) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedBanner by remember { mutableStateOf(false) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var memoTitle by remember { mutableStateOf("") }
    var memoTag by remember { mutableStateOf("Quick Memo") }
    var memoNote by remember { mutableStateOf("") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            permissionDeniedBanner = false
            onStartRecording()
        } else {
            permissionDeniedBanner = true
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Voice Recorder",
            subtitle = "Offline AAC Audio Studio • ${memos.size} clips",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (permissionDeniedBanner) {
                item {
                    Surface(
                        color = CoralRose.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.MicOff, contentDescription = null, tint = CoralRose)
                            Text(
                                text = "Microphone permission is required to record offline voice memos.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (audioState.errorMessage != null) {
                item {
                    Surface(
                        color = CoralRose.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = audioState.errorMessage,
                            color = CoralRose,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Recorder Deck Card
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (audioState.isRecording) CoralRose.copy(alpha = 0.6f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                RoundedCornerShape(24.dp)
                            )
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = if (audioState.isRecording) "RECORDING LIVE (OFFLINE)" else "READY TO CAPTURE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (audioState.isRecording) CoralRose else MaterialTheme.colorScheme.primary
                        )

                        Text(
                            text = OfflineMediaHelper.formatDuration(audioState.recordingDurationMs),
                            style = MaterialTheme.typography.displayLarge
                        )

                        // Live Waveform Canvas
                        val bars = if (audioState.liveAmplitudes.isNotEmpty()) {
                            audioState.liveAmplitudes
                        } else {
                            List(32) { 0.12f }
                        }
                        val barColor = if (audioState.isRecording) CoralRose else MaterialTheme.colorScheme.primary
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                        ) {
                            val count = bars.size.coerceAtLeast(1)
                            val slotW = size.width / count
                            val barW = (slotW * 0.56f).coerceAtLeast(3f)
                            bars.forEachIndexed { idx, amp ->
                                val barH = (amp.coerceIn(0.08f, 1f) * size.height)
                                val x = idx * slotW + (slotW - barW) / 2f
                                val y = (size.height - barH) / 2f
                                drawRoundRect(
                                    color = barColor.copy(alpha = if (audioState.isRecording) 0.9f else 0.35f),
                                    topLeft = Offset(x, y),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                            }
                        }

                        // Record / Stop Button
                        Button(
                            onClick = {
                                if (audioState.isRecording) {
                                    showSaveDialog = true
                                } else if (hasMicPermission) {
                                    onStartRecording()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (audioState.isRecording) CoralRose else MaterialTheme.colorScheme.primary
                            ),
                            shape = CircleShape,
                            modifier = Modifier
                                .height(56.dp)
                                .fillMaxWidth()
                                .testTag("voice_record_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (audioState.isRecording) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = if (audioState.isRecording) "Stop Recording" else "Start Recording"
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (audioState.isRecording) "Stop & Save Memo" else "Start Voice Recording")
                        }
                    }
                }
            }

            item {
                Text("Saved Offline Voice Memos", style = MaterialTheme.typography.titleMedium)
            }

            if (memos.isEmpty()) {
                item {
                    EmptyStudioState(
                        icon = Icons.Default.GraphicEq,
                        title = "No voice memos yet",
                        tip = "Tap Start Voice Recording above to capture ideas, lectures, or reminders completely offline."
                    )
                }
            } else {
                items(memos, key = { it.id }) { memo ->
                    val isThisPlaying = audioState.playingFilePath == memo.filePath && audioState.isPlaying
                    val isThisLoaded = audioState.playingFilePath == memo.filePath
                    val peaks = remember(memo.peaksCsv) {
                        memo.peaksCsv.split(",").mapNotNull { it.toFloatOrNull() }.ifEmpty { List(24) { 0.3f } }
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .border(
                                    1.dp,
                                    if (isThisLoaded) CyanTeal.copy(alpha = 0.6f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    RoundedCornerShape(18.dp)
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                FilledIconButton(
                                    onClick = { onTogglePlay(memo.filePath) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isThisPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isThisPlaying) "Pause" else "Play"
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = memo.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${memo.tag} • ${OfflineMediaHelper.formatDuration(memo.durationMs)} • ${OfflineMediaHelper.formatDateTime(memo.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onToggleFavorite(memo) }) {
                                    Icon(
                                        imageVector = if (memo.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = "Favorite",
                                        tint = if (memo.isFavorite) Color(0xFFFFB347) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    OfflineMediaHelper.shareFile(context, memo.filePath, "audio/mp4", "Share Voice Memo")
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = "Share Audio")
                                }
                                IconButton(onClick = { onDelete(memo) }) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            // Mini static waveform
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(26.dp)
                            ) {
                                val slotW = size.width / peaks.size.coerceAtLeast(1)
                                val barW = (slotW * 0.55f).coerceAtLeast(2.5f)
                                val progressRatio = if (isThisLoaded && audioState.playbackDurationMs > 0) {
                                    audioState.playbackProgressMs.toFloat() / audioState.playbackDurationMs.toFloat()
                                } else 0f
                                peaks.forEachIndexed { idx, p ->
                                    val barH = (p.coerceIn(0.12f, 1f) * size.height)
                                    val x = idx * slotW
                                    val y = (size.height - barH) / 2f
                                    val active = idx.toFloat() / peaks.size <= progressRatio && isThisLoaded
                                    drawRoundRect(
                                        color = if (active) CyanTeal else Color.Gray.copy(alpha = 0.45f),
                                        topLeft = Offset(x, y),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(3f, 3f)
                                    )
                                }
                            }

                            if (memo.transcriptNote.isNotBlank()) {
                                Text(
                                    text = memo.transcriptNote,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = {
                showSaveDialog = false
                onStopAndSaveRecording(memoTitle, memoTag, memoNote)
                memoTitle = ""
                memoNote = ""
            },
            title = { Text("Save Voice Memo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = memoTitle,
                        onValueChange = { memoTitle = it },
                        label = { Text("Memo Title") },
                        placeholder = { Text("e.g., Design Idea") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("Quick Memo", "Idea", "Study", "Meeting", "Diary")) { t ->
                            FilterChip(
                                selected = memoTag == t,
                                onClick = { memoTag = t },
                                label = { Text(t) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = memoNote,
                        onValueChange = { memoNote = it },
                        label = { Text("Summary / Notes (optional)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSaveDialog = false
                    onStopAndSaveRecording(memoTitle, memoTag, memoNote)
                    memoTitle = ""
                    memoNote = ""
                }) {
                    Text("Save Offline")
                }
            }
        )
    }
}
