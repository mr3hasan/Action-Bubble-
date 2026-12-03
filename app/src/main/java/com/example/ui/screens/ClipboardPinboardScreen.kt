package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ClipboardPinEntity
import com.example.data.local.OfflineMediaHelper
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar

private val ClipCategories = listOf("All", "Pinned", "Text", "Link", "Snippet", "Contact")

@Composable
fun ClipboardPinboardScreen(
    pins: List<ClipboardPinEntity>,
    onSavePin: (label: String, content: String, category: String, isPinned: Boolean) -> Unit,
    onTogglePin: (ClipboardPinEntity) -> Unit,
    onDeletePin: (ClipboardPinEntity) -> Unit,
    onSendToNote: (title: String, content: String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(pins, search, selectedFilter) {
        val q = search.trim().lowercase()
        pins.filter { item ->
            val matchCat = when (selectedFilter) {
                "All" -> true
                "Pinned" -> item.isPinned
                else -> item.category.equals(selectedFilter, ignoreCase = true)
            }
            val matchQ = q.isEmpty() ||
                item.label.lowercase().contains(q) ||
                item.content.lowercase().contains(q)
            matchCat && matchQ
        }
    }

    fun copyToSystemClipboard(text: String, msg: String = "Copied to clipboard") {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Action Bubble Clip", text))
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun captureFromSystemClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        if (!text.isNullOrBlank()) {
            onSavePin("", text, "Auto", true)
        } else {
            Toast.makeText(context, "System clipboard is empty", Toast.LENGTH_SHORT).show()
            showAddDialog = true
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Clipboard Pinboard",
            subtitle = "${pins.count { it.isPinned }} pinned • ${pins.size} saved clips",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("add_clipboard_pin_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Clipboard Snippet")
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { captureFromSystemClipboard() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("capture_system_clipboard_btn")
                ) {
                    Icon(Icons.Default.ContentPasteGo, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Capture Clipboard")
                }
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Snippet")
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search pinned clips, URLs, codes...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ClipCategories) { cat ->
                    FilterChip(
                        selected = selectedFilter == cat,
                        onClick = { selectedFilter = cat },
                        label = { Text(cat) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptyStudioState(
                    icon = Icons.Default.ContentPaste,
                    title = "Clipboard Pinboard is empty",
                    tip = "Tap Capture Clipboard to save whatever you copied, or save reusable links, addresses & snippets.",
                    actionLabel = "Add First Clip",
                    onAction = { showAddDialog = true }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { clip ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { copyToSystemClipboard(clip.content) }
                                .testTag("clipboard_item_${clip.id}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .border(
                                        1.dp,
                                        if (clip.isPinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                        RoundedCornerShape(18.dp)
                                    )
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = clip.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${clip.category} • ${OfflineMediaHelper.formatDateTime(clip.createdAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { copyToSystemClipboard(clip.content) }) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy")
                                    }
                                    IconButton(onClick = { onTogglePin(clip) }) {
                                        Icon(
                                            imageVector = if (clip.isPinned) Icons.Default.PushPin else Icons.Default.OutlinedFlag,
                                            contentDescription = "Pin",
                                            tint = if (clip.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onSendToNote(clip.label, clip.content) }) {
                                        Icon(Icons.Default.NoteAdd, contentDescription = "Save to Notes")
                                    }
                                    IconButton(onClick = { onDeletePin(clip) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                                Text(
                                    text = clip.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var label by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("Auto") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("New Clipboard Pin") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Label (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Clip text, URL, code, or contact...") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("Auto", "Text", "Link", "Snippet", "Contact")) { c ->
                            FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSavePin(label, content, category, true)
                        showAddDialog = false
                    },
                    enabled = content.isNotBlank()
                ) {
                    Text("Save & Pin")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}
