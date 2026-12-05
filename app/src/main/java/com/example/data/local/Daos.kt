package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VisualMemoryDao {
    @Query("SELECT * FROM visual_memories ORDER BY isFavorite DESC, createdAt DESC")
    fun observeAll(): Flow<List<VisualMemoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: VisualMemoryEntity): Long

    @Update
    suspend fun update(item: VisualMemoryEntity)

    @Delete
    suspend fun delete(item: VisualMemoryEntity)
}

@Dao
interface VoiceMemoDao {
    @Query("SELECT * FROM voice_memos ORDER BY isFavorite DESC, createdAt DESC")
    fun observeAll(): Flow<List<VoiceMemoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: VoiceMemoEntity): Long

    @Update
    suspend fun update(item: VoiceMemoEntity)

    @Delete
    suspend fun delete(item: VoiceMemoEntity)
}

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routine_items WHERE isActive = 1 ORDER BY scheduledHour ASC, scheduledMinute ASC")
    fun observeRoutines(): Flow<List<RoutineItemEntity>>

    @Query("SELECT * FROM routine_logs ORDER BY completedAt DESC")
    fun observeLogs(): Flow<List<RoutineLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutine(item: RoutineItemEntity): Long

    @Update
    suspend fun updateRoutine(item: RoutineItemEntity)

    @Delete
    suspend fun deleteRoutine(item: RoutineItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: RoutineLogEntity): Long
}

@Dao
interface PatternPresetDao {
    @Query("SELECT * FROM pattern_presets ORDER BY isFavorite DESC, createdAt DESC")
    fun observeAll(): Flow<List<PatternPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PatternPresetEntity): Long

    @Update
    suspend fun update(item: PatternPresetEntity)

    @Delete
    suspend fun delete(item: PatternPresetEntity)
}

@Dao
interface KnowledgeNoteDao {
    @Query("SELECT * FROM knowledge_notes ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<KnowledgeNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: KnowledgeNoteEntity): Long

    @Update
    suspend fun update(note: KnowledgeNoteEntity)

    @Delete
    suspend fun delete(note: KnowledgeNoteEntity)
}

@Dao
interface MiniWorkflowDao {
    @Query("SELECT * FROM mini_workflows ORDER BY isPinnedToBubble DESC, runCount DESC, createdAt DESC")
    fun observeAll(): Flow<List<MiniWorkflowEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(workflow: MiniWorkflowEntity): Long

    @Update
    suspend fun update(workflow: MiniWorkflowEntity)

    @Delete
    suspend fun delete(workflow: MiniWorkflowEntity)
}

@Dao
interface ReminderCapsuleDao {
    @Query("SELECT * FROM reminder_capsules ORDER BY isCompleted ASC, triggerAtMillis ASC")
    fun observeAll(): Flow<List<ReminderCapsuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ReminderCapsuleEntity): Long

    @Update
    suspend fun update(item: ReminderCapsuleEntity)

    @Delete
    suspend fun delete(item: ReminderCapsuleEntity)
}

@Dao
interface ColorFontPresetDao {
    @Query("SELECT * FROM color_font_presets ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ColorFontPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(preset: ColorFontPresetEntity): Long

    @Delete
    suspend fun delete(preset: ColorFontPresetEntity)
}

@Dao
interface ClipboardPinDao {
    @Query("SELECT * FROM clipboard_pins ORDER BY isPinned DESC, createdAt DESC")
    fun observeAll(): Flow<List<ClipboardPinEntity>>

    @Query("SELECT * FROM clipboard_pins WHERE content = :content LIMIT 1")
    suspend fun findByContent(content: String): ClipboardPinEntity?

    @Query("SELECT * FROM clipboard_pins ORDER BY isPinned DESC, createdAt DESC LIMIT 1")
    suspend fun getLatest(): ClipboardPinEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ClipboardPinEntity): Long

    @Update
    suspend fun update(item: ClipboardPinEntity)

    @Delete
    suspend fun delete(item: ClipboardPinEntity)
}

@Dao
interface PdfDocumentDao {
    @Query("SELECT * FROM exported_pdfs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PdfDocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PdfDocumentEntity): Long

    @Delete
    suspend fun delete(item: PdfDocumentEntity)
}

