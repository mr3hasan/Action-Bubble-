package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "visual_memories")
data class VisualMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    val filePath: String,
    val tagsCsv: String = "",
    val category: String = "Screenshot",
    val dominantHexesCsv: String = "#00E5C3,#1E2534",
    val colorFamily: String = "Cyan",
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val fileSizeBytes: Long = 0L,
    val extractedText: String = "",
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "voice_memos")
data class VoiceMemoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val filePath: String,
    val durationMs: Long,
    val peaksCsv: String = "",
    val tag: String = "Quick Memo",
    val transcriptNote: String = "",
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "routine_items")
data class RoutineItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String = "Focus",
    val targetMinutes: Int = 25,
    val scheduledHour: Int = 8,
    val scheduledMinute: Int = 0,
    val colorHex: String = "#00E5C3",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "routine_logs")
data class RoutineLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineId: Long,
    val routineTitle: String,
    val category: String,
    val minutesSpent: Int,
    val dayEpoch: Long,
    val completedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "pattern_presets")
data class PatternPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val patternType: String = "DIAMOND",
    val primaryHex: String = "#00E5C3",
    val secondaryHex: String = "#7C6BFF",
    val backgroundHex: String = "#0D1017",
    val density: Float = 8f,
    val rotationDeg: Float = 0f,
    val strokeWidthDp: Float = 2.5f,
    val cornerRadiusDp: Float = 6f,
    val sourceImagePath: String? = null,
    val exportedFilePath: String? = null,
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "knowledge_notes")
data class KnowledgeNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val folder: String = "Ideas",
    val tagsCsv: String = "",
    val linkedAssetName: String = "",
    val linkedHex: String = "",
    val isPinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "mini_workflows")
data class MiniWorkflowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val iconKey: String = "bolt",
    val accentHex: String = "#00E5C3",
    val stepsCsv: String,
    val runCount: Int = 0,
    val lastRunAt: Long? = null,
    val isPinnedToBubble: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "reminder_capsules")
data class ReminderCapsuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val type: String = "REMINDER", // REMINDER or CAPSULE
    val triggerAtMillis: Long,
    val isCompleted: Boolean = false,
    val isUnlocked: Boolean = false,
    val repeatDaily: Boolean = false,
    val tag: String = "Personal",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "color_font_presets")
data class ColorFontPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val primaryHex: String,
    val secondaryHex: String,
    val backgroundHex: String,
    val surfaceHex: String,
    val displayFontKey: String = "space_grotesk",
    val bodyFontKey: String = "plus_jakarta",
    val sampleText: String = "Action Bubble Studio — আমার ক্রিয়েটিভ ওয়ার্কবেঞ্চ",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "clipboard_pins")
data class ClipboardPinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val content: String,
    val category: String = "Text", // Text, Link, Snippet, Contact
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "exported_pdfs")
data class PdfDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val filePath: String,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val qualityLabel: String = "Balanced",
    val createdAt: Long = System.currentTimeMillis()
)

