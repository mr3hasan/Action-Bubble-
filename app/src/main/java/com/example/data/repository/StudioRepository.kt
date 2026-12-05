package com.example.data.repository

import com.example.data.local.*
import kotlinx.coroutines.flow.Flow

class StudioRepository(private val db: AppDatabase) {
    private val visualMemoryDao = db.visualMemoryDao()
    private val voiceMemoDao = db.voiceMemoDao()
    private val routineDao = db.routineDao()
    private val patternPresetDao = db.patternPresetDao()
    private val knowledgeNoteDao = db.knowledgeNoteDao()
    private val miniWorkflowDao = db.miniWorkflowDao()
    private val reminderCapsuleDao = db.reminderCapsuleDao()
    private val colorFontPresetDao = db.colorFontPresetDao()
    private val clipboardPinDao = db.clipboardPinDao()
    private val pdfDocumentDao = db.pdfDocumentDao()

    val visualMemories: Flow<List<VisualMemoryEntity>> = visualMemoryDao.observeAll()
    val voiceMemos: Flow<List<VoiceMemoEntity>> = voiceMemoDao.observeAll()
    val routines: Flow<List<RoutineItemEntity>> = routineDao.observeRoutines()
    val routineLogs: Flow<List<RoutineLogEntity>> = routineDao.observeLogs()
    val patternPresets: Flow<List<PatternPresetEntity>> = patternPresetDao.observeAll()
    val knowledgeNotes: Flow<List<KnowledgeNoteEntity>> = knowledgeNoteDao.observeAll()
    val miniWorkflows: Flow<List<MiniWorkflowEntity>> = miniWorkflowDao.observeAll()
    val remindersAndCapsules: Flow<List<ReminderCapsuleEntity>> = reminderCapsuleDao.observeAll()
    val colorFontPresets: Flow<List<ColorFontPresetEntity>> = colorFontPresetDao.observeAll()
    val clipboardPins: Flow<List<ClipboardPinEntity>> = clipboardPinDao.observeAll()
    val exportedPdfs: Flow<List<PdfDocumentEntity>> = pdfDocumentDao.observeAll()

    suspend fun saveVisualMemory(item: VisualMemoryEntity) = visualMemoryDao.insert(item)
    suspend fun updateVisualMemory(item: VisualMemoryEntity) = visualMemoryDao.update(item)
    suspend fun deleteVisualMemory(item: VisualMemoryEntity) = visualMemoryDao.delete(item)

    suspend fun saveVoiceMemo(item: VoiceMemoEntity) = voiceMemoDao.insert(item)
    suspend fun updateVoiceMemo(item: VoiceMemoEntity) = voiceMemoDao.update(item)
    suspend fun deleteVoiceMemo(item: VoiceMemoEntity) = voiceMemoDao.delete(item)

    suspend fun saveRoutine(item: RoutineItemEntity) = routineDao.insertRoutine(item)
    suspend fun updateRoutine(item: RoutineItemEntity) = routineDao.updateRoutine(item)
    suspend fun deleteRoutine(item: RoutineItemEntity) = routineDao.deleteRoutine(item)
    suspend fun logRoutineCompletion(log: RoutineLogEntity) = routineDao.insertLog(log)

    suspend fun savePatternPreset(item: PatternPresetEntity) = patternPresetDao.insert(item)
    suspend fun updatePatternPreset(item: PatternPresetEntity) = patternPresetDao.update(item)
    suspend fun deletePatternPreset(item: PatternPresetEntity) = patternPresetDao.delete(item)

    suspend fun saveKnowledgeNote(note: KnowledgeNoteEntity) = knowledgeNoteDao.insert(note)
    suspend fun updateKnowledgeNote(note: KnowledgeNoteEntity) = knowledgeNoteDao.update(note)
    suspend fun deleteKnowledgeNote(note: KnowledgeNoteEntity) = knowledgeNoteDao.delete(note)

    suspend fun saveMiniWorkflow(workflow: MiniWorkflowEntity) = miniWorkflowDao.insert(workflow)
    suspend fun updateMiniWorkflow(workflow: MiniWorkflowEntity) = miniWorkflowDao.update(workflow)
    suspend fun deleteMiniWorkflow(workflow: MiniWorkflowEntity) = miniWorkflowDao.delete(workflow)

    suspend fun saveReminderCapsule(item: ReminderCapsuleEntity) = reminderCapsuleDao.insert(item)
    suspend fun updateReminderCapsule(item: ReminderCapsuleEntity) = reminderCapsuleDao.update(item)
    suspend fun deleteReminderCapsule(item: ReminderCapsuleEntity) = reminderCapsuleDao.delete(item)

    suspend fun saveColorFontPreset(preset: ColorFontPresetEntity) = colorFontPresetDao.insert(preset)
    suspend fun deleteColorFontPreset(preset: ColorFontPresetEntity) = colorFontPresetDao.delete(preset)

    suspend fun saveClipboardPin(item: ClipboardPinEntity): Long {
        val trimmed = item.content.trim()
        val existing = clipboardPinDao.findByContent(trimmed)
        return if (existing != null) {
            clipboardPinDao.update(
                existing.copy(
                    label = item.label.ifBlank { existing.label },
                    category = if (item.category != "Auto" && item.category.isNotBlank()) item.category else existing.category,
                    isPinned = item.isPinned || existing.isPinned,
                    createdAt = System.currentTimeMillis()
                )
            )
            existing.id
        } else {
            clipboardPinDao.insert(item.copy(content = trimmed))
        }
    }
    suspend fun updateClipboardPin(item: ClipboardPinEntity) = clipboardPinDao.update(item)
    suspend fun deleteClipboardPin(item: ClipboardPinEntity) = clipboardPinDao.delete(item)

    suspend fun savePdfDocument(item: PdfDocumentEntity) = pdfDocumentDao.insert(item)
    suspend fun deletePdfDocument(item: PdfDocumentEntity) = pdfDocumentDao.delete(item)
}
