package com.example.viewmodel

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.repository.StudioRepository
import com.example.notifications.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.TimeUnit

class KnowledgePlannerViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val repository = StudioRepository(db)

    val routines: StateFlow<List<RoutineItemEntity>> = repository.routines
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val routineLogs: StateFlow<List<RoutineLogEntity>> = repository.routineLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<KnowledgeNoteEntity>> = repository.knowledgeNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val remindersCapsules: StateFlow<List<ReminderCapsuleEntity>> = repository.remindersAndCapsules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val colorFontPresets: StateFlow<List<ColorFontPresetEntity>> = repository.colorFontPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val clipboardPins: StateFlow<List<ClipboardPinEntity>> = repository.clipboardPins
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _extractedPalette = MutableStateFlow<List<String>>(emptyList())
    val extractedPalette: StateFlow<List<String>> = _extractedPalette.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun saveClipboardPin(label: String, content: String, category: String, isPinned: Boolean = true) {
        if (content.isBlank()) return
        viewModelScope.launch {
            val autoCategory = if (category == "Auto") {
                val trimmed = content.trim()
                when {
                    trimmed.startsWith("http://") || trimmed.startsWith("https://") -> "Link"
                    trimmed.contains("{") || trimmed.contains(";") || trimmed.contains("=") -> "Snippet"
                    else -> "Text"
                }
            } else category
            val autoLabel = label.trim().ifBlank {
                content.trim().lineSequence().firstOrNull()?.take(28) ?: "Clipped Item"
            }
            repository.saveClipboardPin(
                ClipboardPinEntity(
                    label = autoLabel,
                    content = content.trim(),
                    category = autoCategory,
                    isPinned = isPinned
                )
            )
            _message.value = "Saved to Clipboard Pinboard"
        }
    }

    fun toggleClipboardPin(item: ClipboardPinEntity) {
        viewModelScope.launch {
            repository.updateClipboardPin(item.copy(isPinned = !item.isPinned))
        }
    }

    fun deleteClipboardPin(item: ClipboardPinEntity) {
        viewModelScope.launch { repository.deleteClipboardPin(item) }
    }

    fun todayEpochDay(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return TimeUnit.MILLISECONDS.toDays(cal.timeInMillis)
    }

    fun addRoutine(title: String, category: String, targetMinutes: Int, hour: Int, minute: Int, colorHex: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.saveRoutine(
                RoutineItemEntity(
                    title = title.trim(),
                    category = category,
                    targetMinutes = targetMinutes.coerceIn(5, 240),
                    scheduledHour = hour.coerceIn(0, 23),
                    scheduledMinute = minute.coerceIn(0, 59),
                    colorHex = colorHex
                )
            )
            _message.value = "Routine '$title' added"
        }
    }

    fun logRoutineSession(routine: RoutineItemEntity, minutesSpent: Int = routine.targetMinutes) {
        viewModelScope.launch {
            repository.logRoutineCompletion(
                RoutineLogEntity(
                    routineId = routine.id,
                    routineTitle = routine.title,
                    category = routine.category,
                    minutesSpent = minutesSpent,
                    dayEpoch = todayEpochDay()
                )
            )
            _message.value = "Logged ${minutesSpent}m for ${routine.title}"
        }
    }

    fun deleteRoutine(routine: RoutineItemEntity) {
        viewModelScope.launch { repository.deleteRoutine(routine) }
    }

    fun saveNote(
        existing: KnowledgeNoteEntity?,
        title: String,
        content: String,
        folder: String,
        tagsCsv: String,
        linkedAssetName: String = "",
        linkedHex: String = "",
        isPinned: Boolean = false
    ) {
        if (title.isBlank() && content.isBlank()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (existing != null) {
                repository.updateKnowledgeNote(
                    existing.copy(
                        title = title.trim().ifBlank { "Untitled Note" },
                        content = content.trim(),
                        folder = folder,
                        tagsCsv = tagsCsv.trim(),
                        linkedAssetName = linkedAssetName,
                        linkedHex = linkedHex,
                        isPinned = isPinned,
                        updatedAt = now
                    )
                )
            } else {
                repository.saveKnowledgeNote(
                    KnowledgeNoteEntity(
                        title = title.trim().ifBlank { "Untitled Note" },
                        content = content.trim(),
                        folder = folder,
                        tagsCsv = tagsCsv.trim(),
                        linkedAssetName = linkedAssetName,
                        linkedHex = linkedHex,
                        isPinned = isPinned,
                        updatedAt = now,
                        createdAt = now
                    )
                )
            }
            _message.value = "Saved to Personal Knowledge Base"
        }
    }

    fun toggleNotePin(note: KnowledgeNoteEntity) {
        viewModelScope.launch {
            repository.updateKnowledgeNote(note.copy(isPinned = !note.isPinned))
        }
    }

    fun deleteNote(note: KnowledgeNoteEntity) {
        viewModelScope.launch { repository.deleteKnowledgeNote(note) }
    }

    fun createReminderOrCapsule(
        title: String,
        body: String,
        type: String,
        delayMinutes: Long,
        repeatDaily: Boolean,
        tag: String
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val triggerAt = System.currentTimeMillis() + (delayMinutes.coerceAtLeast(1L) * 60_000L)
            val id = repository.saveReminderCapsule(
                ReminderCapsuleEntity(
                    title = title.trim(),
                    body = body.trim().ifBlank { title.trim() },
                    type = type,
                    triggerAtMillis = triggerAt,
                    repeatDaily = repeatDaily,
                    tag = tag,
                    isUnlocked = false
                )
            )
            ReminderScheduler.schedule(
                context = getApplication(),
                id = id.toInt(),
                title = if (type == "CAPSULE") "Time Capsule Ready: $title" else "Reminder: $title",
                body = if (type == "CAPSULE") "Your sealed message is ready to unlock!" else body.ifBlank { title },
                triggerAtMillis = triggerAt,
                repeatDaily = repeatDaily
            )
            _message.value = if (type == "CAPSULE") {
                "Time Capsule sealed!"
            } else {
                "Offline reminder scheduled"
            }
        }
    }

    fun toggleReminderComplete(item: ReminderCapsuleEntity) {
        viewModelScope.launch {
            repository.updateReminderCapsule(item.copy(isCompleted = !item.isCompleted))
        }
    }

    fun unlockCapsule(item: ReminderCapsuleEntity) {
        viewModelScope.launch {
            repository.updateReminderCapsule(item.copy(isUnlocked = true))
        }
    }

    fun deleteReminderCapsule(item: ReminderCapsuleEntity) {
        viewModelScope.launch { repository.deleteReminderCapsule(item) }
    }

    fun saveColorFontPreset(
        name: String,
        primaryHex: String,
        secondaryHex: String,
        backgroundHex: String,
        surfaceHex: String,
        displayFontKey: String,
        sampleText: String
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.saveColorFontPreset(
                ColorFontPresetEntity(
                    name = name.trim(),
                    primaryHex = primaryHex,
                    secondaryHex = secondaryHex,
                    backgroundHex = backgroundHex,
                    surfaceHex = surfaceHex,
                    displayFontKey = displayFontKey,
                    sampleText = sampleText.trim().ifBlank { "Action Bubble Studio" }
                )
            )
            _message.value = "Saved '$name' to Color & Font Lab"
        }
    }

    fun deleteColorFontPreset(preset: ColorFontPresetEntity) {
        viewModelScope.launch { repository.deleteColorFontPreset(preset) }
    }

    fun extractColorsFromUri(uri: Uri) {
        viewModelScope.launch {
            val colors = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream)
                        val hexes = bmp?.let { OfflineMediaHelper.extractDominantHexes(it) } ?: emptyList()
                        bmp?.recycle()
                        hexes
                    } ?: emptyList()
                }.getOrDefault(emptyList())
            }
            _extractedPalette.value = colors
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
