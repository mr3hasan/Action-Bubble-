package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.PatternPresetEntity
import com.example.data.local.PdfDocumentEntity
import com.example.data.local.VisualMemoryEntity
import com.example.data.local.VoiceMemoEntity
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar
import java.io.File

private sealed interface UnifiedAsset {
    val sortTime: Long
    val title: String

    data class ImageAsset(val entity: VisualMemoryEntity) : UnifiedAsset {
        override val sortTime: Long get() = entity.createdAt
        override val title: String get() = entity.title
    }

    data class AudioAsset(val entity: VoiceMemoEntity) : UnifiedAsset {
        override val sortTime: Long get() = entity.createdAt
        override val title: String get() = entity.title
    }

    data class PdfAsset(val entity: PdfDocumentEntity) : UnifiedAsset {
        override val sortTime: Long get() = entity.createdAt
        override val title: String get() = entity.title
    }
}

@Composable
fun AssetManagerScreen(
    visualMemories: List<VisualMemoryEntity>,
    voiceMemos: List<VoiceMemoEntity>,
    patterns: List<PatternPresetEntity>,
    exportedPdfs: List<PdfDocumentEntity> = emptyList(),
    onImportUri: (Uri, String, String, String, String) -> Unit,
    onDeleteVisual: (VisualMemoryEntity) -> Unit,
    onDeleteVoice: (VoiceMemoEntity) -> Unit,
    onDeletePdf: (PdfDocumentEntity) -> Unit = {},
    onExportBackup: (Uri?) -> Unit = {},
    onRestoreBackup: (Uri) -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var filterTab by remember { mutableStateOf("All") }
    var search by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onImportUri(uri, "Imported Asset", "asset,vault", "Screenshot", "Added via Digital Asset Manager")
        }
    }

    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) onExportBackup(uri)
    }

    val backupRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onRestoreBackup(uri)
    }

    val allAssets = remember(visualMemories, voiceMemos, exportedPdfs, filterTab, search) {
        val merged = buildList {
            if (filterTab == "All" || filterTab == "Images" || filterTab == "Patterns") {
                visualMemories
                    .filter { if (filterTab == "Patterns") it.category == "Pattern" else true }
                    .forEach { add(UnifiedAsset.ImageAsset(it)) }
            }
            if (filterTab == "All" || filterTab == "Audio") {
                voiceMemos.forEach { add(UnifiedAsset.AudioAsset(it)) }
            }
            if (filterTab == "All" || filterTab == "PDFs") {
                exportedPdfs.forEach { add(UnifiedAsset.PdfAsset(it)) }
            }
        }.sortedByDescending { it.sortTime }

        val q = search.trim().lowercase()
        if (q.isEmpty()) merged else merged.filter { it.title.lowercase().contains(q) }
    }

    val totalBytes = remember(visualMemories, voiceMemos, exportedPdfs) {
        val imgBytes = visualMemories.sumOf { it.fileSizeBytes }
        val audioBytes = voiceMemos.sumOf { runCatching { File(it.filePath).length() }.getOrDefault(0L) }
        val pdfBytes = exportedPdfs.sumOf { it.fileSizeBytes }
        imgBytes + audioBytes + pdfBytes
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Digital Asset Manager",
            subtitle = "${visualMemories.size + voiceMemos.size + exportedPdfs.size} files • ${patterns.size} patterns",
            onBack = onBack,
            actions = {
                IconButton(onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Default.UploadFile, contentDescription = "Import Asset")
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Offline Vault Footprint", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = OfflineMediaHelper.formatFileSize(totalBytes),
                                    style = MaterialTheme.typography.headlineMedium
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${visualMemories.size} Images • ${exportedPdfs.size} PDFs", style = MaterialTheme.typography.bodyMedium)
                                Text("${voiceMemos.size} AAC Audio Clips", style = MaterialTheme.typography.bodyMedium)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    backupExportLauncher.launch("action_bubble_backup_${System.currentTimeMillis()}.zip")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_zip_backup_btn")
                            ) {
                                Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Backup (.zip)")
                            }
                            OutlinedButton(
                                onClick = {
                                    backupRestoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("restore_zip_backup_btn")
                            ) {
                                Icon(Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Restore (.zip)")
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Filter images, PDFs, audio & patterns...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("asset_manager_search")
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("All", "Images", "PDFs", "Patterns", "Audio")) { tab ->
                        FilterChip(
                            selected = filterTab == tab,
                            onClick = { filterTab = tab },
                            label = { Text(tab) }
                        )
                    }
                }
            }

            if (allAssets.isEmpty()) {
                item {
                    EmptyStudioState(
                        icon = Icons.Default.FolderOpen,
                        title = "Vault is empty",
                        tip = "Import screenshots, create PDFs, export Pattern Lab PNGs, or record Voice Memos to manage all assets here."
                    )
                }
            } else {
                items(allAssets, key = {
                    when (it) {
                        is UnifiedAsset.ImageAsset -> "img_${it.entity.id}"
                        is UnifiedAsset.AudioAsset -> "aud_${it.entity.id}"
                        is UnifiedAsset.PdfAsset -> "pdf_${it.entity.id}"
                    }
                }) { asset ->
                    when (asset) {
                        is UnifiedAsset.ImageAsset -> {
                            val item = asset.entity
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AsyncImage(
                                        model = File(item.filePath),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(62.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${item.category} • ${item.widthPx}×${item.heightPx} • ${OfflineMediaHelper.formatFileSize(item.fileSizeBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        OfflineMediaHelper.shareFile(context, item.filePath, "image/png", "Share Asset")
                                    }) {
                                        Icon(Icons.Default.Share, contentDescription = "Share Asset")
                                    }
                                    IconButton(onClick = { onDeleteVisual(item) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }

                        is UnifiedAsset.AudioAsset -> {
                            val item = asset.entity
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(62.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.AudioFile, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "AAC Audio • ${OfflineMediaHelper.formatDuration(item.durationMs)} • ${item.tag}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        OfflineMediaHelper.shareFile(context, item.filePath, "audio/mp4", "Share Audio Asset")
                                    }) {
                                        Icon(Icons.Default.Share, contentDescription = "Share Audio")
                                    }
                                    IconButton(onClick = { onDeleteVoice(item) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }

                        is UnifiedAsset.PdfAsset -> {
                            val pdf = asset.entity
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(62.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pdf.title, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${pdf.pageCount} pages • ${OfflineMediaHelper.formatFileSize(pdf.fileSizeBytes)} • ${pdf.qualityLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        OfflineMediaHelper.openFileWithViewer(context, pdf.filePath, "application/pdf")
                                    }) {
                                        Icon(Icons.Default.OpenInNew, contentDescription = "Open PDF")
                                    }
                                    IconButton(onClick = {
                                        OfflineMediaHelper.shareFile(context, pdf.filePath, "application/pdf", "Share PDF")
                                    }) {
                                        Icon(Icons.Default.Share, contentDescription = "Share PDF")
                                    }
                                    IconButton(onClick = { onDeletePdf(pdf) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete PDF", tint = MaterialTheme.colorScheme.error)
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
