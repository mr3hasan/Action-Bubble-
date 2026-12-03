package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.PdfDocumentEntity
import com.example.data.local.VisualMemoryEntity
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar
import java.io.File

private sealed interface PdfQueueItem {
    val key: String
    val model: Any

    data class UriSource(val uri: Uri) : PdfQueueItem {
        override val key: String get() = "uri_${uri}"
        override val model: Any get() = uri
    }

    data class FileSource(val memory: VisualMemoryEntity) : PdfQueueItem {
        override val key: String get() = "file_${memory.id}"
        override val model: Any get() = File(memory.filePath)
    }
}

@Composable
fun ImageToPdfScreen(
    visualMemories: List<VisualMemoryEntity>,
    exportedPdfs: List<PdfDocumentEntity>,
    isGenerating: Boolean,
    onGeneratePdf: (title: String, sources: List<Any>, qualityPercent: Int, qualityLabel: String, withMargin: Boolean) -> Unit,
    onDeletePdf: (PdfDocumentEntity) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val selectedQueue = remember { mutableStateListOf<PdfQueueItem>() }
    var docTitle by remember { mutableStateOf("ActionBubble_Document") }
    var qualityOption by remember { mutableStateOf("Balanced" to 72) }
    var withMargin by remember { mutableStateOf(true) }
    var showVaultPicker by remember { mutableStateOf(false) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        uris.forEach { uri ->
            val item = PdfQueueItem.UriSource(uri)
            if (selectedQueue.none { it.key == item.key }) {
                selectedQueue.add(item)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Image to PDF",
            subtitle = "Offline PDF creator & compressor",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Source Selection Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Build Offline PDF", style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    multiPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pdf_pick_gallery_btn")
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pick Photos")
                            }
                            OutlinedButton(
                                onClick = { showVaultPicker = true },
                                enabled = visualMemories.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pdf_pick_vault_btn")
                            ) {
                                Icon(Icons.Default.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("From Vault")
                            }
                        }

                        if (selectedQueue.isNotEmpty()) {
                            Text(
                                text = "Selected Pages (${selectedQueue.size}) — tap × to remove",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                itemsIndexed(selectedQueue, key = { _, it -> it.key }) { idx, item ->
                                    Box(
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                                    ) {
                                        AsyncImage(
                                            model = item.model,
                                            contentDescription = "Page ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(4.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.65f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                        IconButton(
                                            onClick = { selectedQueue.removeAt(idx) },
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(24.dp)
                                                .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = docTitle,
                            onValueChange = { docTitle = it },
                            label = { Text("PDF File Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("Compression Quality", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Compact" to 45, "Balanced" to 72, "Sharp" to 92).forEach { pair ->
                                FilterChip(
                                    selected = qualityOption.first == pair.first,
                                    onClick = { qualityOption = pair },
                                    label = { Text(pair.first) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Add clean A4 margins", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = withMargin, onCheckedChange = { withMargin = it })
                        }

                        Button(
                            onClick = {
                                val sources: List<Any> = selectedQueue.map {
                                    when (it) {
                                        is PdfQueueItem.UriSource -> it.uri
                                        is PdfQueueItem.FileSource -> it.memory.filePath
                                    }
                                }
                                onGeneratePdf(docTitle, sources, qualityOption.second, qualityOption.first, withMargin)
                                selectedQueue.clear()
                            },
                            enabled = selectedQueue.isNotEmpty() && !isGenerating,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("generate_pdf_button")
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Creating PDF...")
                            } else {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Create Offline PDF (${selectedQueue.size} pages)")
                            }
                        }
                    }
                }
            }

            item {
                Text("Saved Offline PDFs (${exportedPdfs.size})", style = MaterialTheme.typography.titleMedium)
            }

            if (exportedPdfs.isEmpty()) {
                item {
                    EmptyStudioState(
                        icon = Icons.Default.PictureAsPdf,
                        title = "No PDFs created yet",
                        tip = "Pick screenshots or photos above to compress and combine them into a clean offline PDF."
                    )
                }
            } else {
                items(exportedPdfs, key = { it.id }) { pdf ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pdf.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

    if (showVaultPicker) {
        AlertDialog(
            onDismissRequest = { showVaultPicker = false },
            title = { Text("Pick from Visual Memory") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visualMemories, key = { it.id }) { mem ->
                        val already = selectedQueue.any { it.key == "file_${mem.id}" }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val entry = PdfQueueItem.FileSource(mem)
                                    if (already) selectedQueue.removeAll { it.key == entry.key }
                                    else selectedQueue.add(entry)
                                }
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = File(mem.filePath),
                                contentDescription = mem.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Text(mem.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Checkbox(
                                checked = already,
                                onCheckedChange = {
                                    val entry = PdfQueueItem.FileSource(mem)
                                    if (already) selectedQueue.removeAll { it.key == entry.key }
                                    else selectedQueue.add(entry)
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showVaultPicker = false }) { Text("Done") }
            }
        )
    }
}
