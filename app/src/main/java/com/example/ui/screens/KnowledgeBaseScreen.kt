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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.example.data.local.KnowledgeNoteEntity
import com.example.data.local.OfflineMediaHelper
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.StudioTopBar

private val KnowledgeFolders = listOf("All", "Ideas", "Guides", "Study", "Snippets", "Quick Notes", "Clipboard Clips")

@Composable
fun KnowledgeBaseScreen(
    notes: List<KnowledgeNoteEntity>,
    onSaveNote: (KnowledgeNoteEntity?, String, String, String, String, String, String, Boolean) -> Unit,
    onTogglePin: (KnowledgeNoteEntity) -> Unit,
    onDeleteNote: (KnowledgeNoteEntity) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf("All") }
    var viewingNote by remember { mutableStateOf<KnowledgeNoteEntity?>(null) }
    var editingNote by remember { mutableStateOf<KnowledgeNoteEntity?>(null) }
    var prefillTitle by remember { mutableStateOf("") }
    var showEditor by remember { mutableStateOf(false) }

    val filteredNotes = remember(notes, searchQuery, selectedFolder) {
        val q = searchQuery.trim().lowercase()
        notes.filter { note ->
            val matchFolder = selectedFolder == "All" || note.folder.equals(selectedFolder, ignoreCase = true)
            val matchQuery = q.isEmpty() ||
                note.title.lowercase().contains(q) ||
                note.content.lowercase().contains(q) ||
                note.tagsCsv.lowercase().contains(q)
            matchFolder && matchQuery
        }
    }

    val backlinkRegex = remember { Regex("\\[\\[([^\\]]+)]]") }

    fun navigateToBacklink(linkTarget: String) {
        val match = notes.firstOrNull { it.title.equals(linkTarget.trim(), ignoreCase = true) }
            ?: notes.firstOrNull { it.title.contains(linkTarget.trim(), ignoreCase = true) }
        if (match != null) {
            viewingNote = match
        } else {
            viewingNote = null
            editingNote = null
            prefillTitle = linkTarget.trim()
            showEditor = true
            Toast.makeText(context, "Creating linked note: $linkTarget", Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopBar(
            title = "Personal Knowledge Base",
            subtitle = "${notes.size} offline notes & interactive [[backlinks]]",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = {
                        editingNote = null
                        prefillTitle = ""
                        showEditor = true
                    },
                    modifier = Modifier.testTag("create_knowledge_note_button")
                ) {
                    Icon(Icons.Default.NoteAdd, contentDescription = "New Note")
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search notes, [[backlinks]], #tags...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pkb_search_input")
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(KnowledgeFolders) { folder ->
                    FilterChip(
                        selected = selectedFolder == folder,
                        onClick = { selectedFolder = folder },
                        label = { Text(folder) }
                    )
                }
            }

            if (filteredNotes.isEmpty()) {
                EmptyStudioState(
                    icon = Icons.Default.MenuBook,
                    title = "No notes match",
                    tip = "Capture ideas, study notes, or code snippets offline and link concepts with [[Wiki Links]].",
                    actionLabel = "Create Note",
                    onAction = {
                        editingNote = null
                        prefillTitle = ""
                        showEditor = true
                    }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredNotes, key = { it.id }) { note ->
                        val links = remember(note.content) {
                            backlinkRegex.findAll(note.content).map { it.groupValues[1] }.distinct().toList()
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { viewingNote = note }
                                .testTag("pkb_note_card_${note.id}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .border(
                                        1.dp,
                                        if (note.isPinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                        RoundedCornerShape(18.dp)
                                    )
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = note.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${note.folder} • Updated ${OfflineMediaHelper.formatDateTime(note.updatedAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { onTogglePin(note) }) {
                                        Icon(
                                            imageVector = if (note.isPinned) Icons.Default.PushPin else Icons.Default.OutlinedFlag,
                                            contentDescription = "Pin Note",
                                            tint = if (note.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onDeleteNote(note) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                    }
                                }

                                Text(
                                    text = note.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (links.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(links) { link ->
                                            SuggestionChip(
                                                onClick = { navigateToBacklink(link) },
                                                icon = {
                                                    Icon(
                                                        Icons.Default.Link,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                },
                                                label = { Text(link, style = MaterialTheme.typography.labelSmall) },
                                                shape = CircleShape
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

    // Note Reader & Bidirectional Graph Dialog
    viewingNote?.let { note ->
        val outgoingLinks = remember(note.content) {
            backlinkRegex.findAll(note.content).map { it.groupValues[1] }.distinct().toList()
        }
        val incomingNotes = remember(note.title, notes) {
            notes.filter { other ->
                other.id != note.id &&
                    other.content.contains("[[${note.title}]]", ignoreCase = true)
            }
        }

        AlertDialog(
            onDismissRequest = { viewingNote = null },
            title = {
                Column {
                    Text(note.title)
                    Text(
                        text = "${note.folder} • ${OfflineMediaHelper.formatDateTime(note.updatedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(note.content, style = MaterialTheme.typography.bodyMedium)

                    if (outgoingLinks.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Linked Notes (Tap to open or create)", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(outgoingLinks) { link ->
                                AssistChip(
                                    onClick = { navigateToBacklink(link) },
                                    leadingIcon = { Icon(Icons.Default.ArrowOutward, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text(link) }
                                )
                            }
                        }
                    }

                    if (incomingNotes.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Referenced By (${incomingNotes.size})", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(incomingNotes, key = { it.id }) { src ->
                                AssistChip(
                                    onClick = { viewingNote = src },
                                    leadingIcon = { Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text(src.title) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    editingNote = note
                    prefillTitle = ""
                    viewingNote = null
                    showEditor = true
                }) {
                    Text("Edit")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(note.title, note.content))
                        Toast.makeText(context, "Copied note", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Copy")
                    }
                    TextButton(onClick = { viewingNote = null }) {
                        Text("Close")
                    }
                }
            }
        )
    }

    if (showEditor) {
        var title by remember(editingNote, prefillTitle) {
            mutableStateOf(editingNote?.title ?: prefillTitle)
        }
        var content by remember(editingNote) { mutableStateOf(editingNote?.content ?: "") }
        var folder by remember(editingNote) { mutableStateOf(editingNote?.folder ?: "Ideas") }
        var tags by remember(editingNote) { mutableStateOf(editingNote?.tagsCsv ?: "") }

        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (editingNote == null) "New Knowledge Note" else "Edit Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Note Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(KnowledgeFolders.drop(1)) { f ->
                            FilterChip(
                                selected = folder == f,
                                onClick = { folder = f },
                                label = { Text(f) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Content (use [[Topic]] for backlinks)") },
                        minLines = 5,
                        maxLines = 9,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tags,
                        onValueChange = { tags = it },
                        label = { Text("Tags (comma-separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveNote(
                            editingNote,
                            title,
                            content,
                            folder,
                            tags,
                            editingNote?.linkedAssetName ?: "",
                            editingNote?.linkedHex ?: "",
                            editingNote?.isPinned ?: false
                        )
                        showEditor = false
                    },
                    enabled = title.isNotBlank() || content.isNotBlank()
                ) {
                    Text("Save Note")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }) { Text("Cancel") }
            }
        )
    }
}
