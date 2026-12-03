package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioEngineState
import com.example.audio.OfflineAudioEngine
import com.example.data.local.*
import com.example.data.repository.StudioRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

class MemoryVaultViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val repository = StudioRepository(db)
    val audioEngine = OfflineAudioEngine(application)

    val audioState: StateFlow<AudioEngineState> = audioEngine.state

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedColorFamily = MutableStateFlow("All")
    val selectedColorFamily: StateFlow<String> = _selectedColorFamily.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    val allVisualMemories: StateFlow<List<VisualMemoryEntity>> = repository.visualMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredVisualMemories: StateFlow<List<VisualMemoryEntity>> = combine(
        allVisualMemories,
        _searchQuery,
        _selectedColorFamily,
        _selectedCategory
    ) { items, query, colorFam, category ->
        val q = query.trim().lowercase()
        items.filter { item ->
            val matchesQuery = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.notes.lowercase().contains(q) ||
                item.tagsCsv.lowercase().contains(q) ||
                item.dominantHexesCsv.lowercase().contains(q) ||
                item.category.lowercase().contains(q) ||
                item.extractedText.lowercase().contains(q)
            val matchesColor = colorFam == "All" || item.colorFamily.equals(colorFam, ignoreCase = true)
            val matchesCategory = category == "All" || item.category.equals(category, ignoreCase = true)
            matchesQuery && matchesColor && matchesCategory
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceMemos: StateFlow<List<VoiceMemoEntity>> = repository.voiceMemos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val patternPresets: StateFlow<List<PatternPresetEntity>> = repository.patternPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val exportedPdfs: StateFlow<List<PdfDocumentEntity>> = repository.exportedPdfs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isGeneratingPdf = MutableStateFlow(false)
    val isGeneratingPdf: StateFlow<Boolean> = _isGeneratingPdf.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    fun generatePdfFromSelection(
        title: String,
        sources: List<Any>,
        qualityPercent: Int,
        qualityLabel: String,
        withMargin: Boolean
    ) {
        if (sources.isEmpty()) return
        viewModelScope.launch {
            _isGeneratingPdf.value = true
            val res = OfflineMediaHelper.generatePdfFromImages(
                context = getApplication(),
                title = title.ifBlank { "ActionBubble_Doc" },
                imageInputs = sources,
                qualityPercent = qualityPercent,
                withMargin = withMargin
            )
            _isGeneratingPdf.value = false
            if (res != null) {
                repository.savePdfDocument(
                    PdfDocumentEntity(
                        title = title.trim().ifBlank { "Document ${OfflineMediaHelper.formatDateTime(System.currentTimeMillis())}" },
                        filePath = res.filePath,
                        pageCount = res.pageCount,
                        fileSizeBytes = res.fileSizeBytes,
                        qualityLabel = qualityLabel
                    )
                )
                _toastMessage.value = "PDF created (${res.pageCount} pages, ${OfflineMediaHelper.formatFileSize(res.fileSizeBytes)})"
            } else {
                _toastMessage.value = "Could not generate PDF"
            }
        }
    }

    fun deletePdf(pdf: PdfDocumentEntity) {
        viewModelScope.launch {
            runCatching { File(pdf.filePath).delete() }
            repository.deletePdfDocument(pdf)
            _toastMessage.value = "PDF deleted"
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectColorFamily(family: String) {
        _selectedColorFamily.value = family
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
    }

    fun importScreenshotUri(uri: Uri, title: String, tags: String, category: String, notes: String) {
        viewModelScope.launch {
            val result = OfflineMediaHelper.importImageFromUri(getApplication(), uri)
            if (result != null) {
                repository.saveVisualMemory(
                    VisualMemoryEntity(
                        title = title.trim().ifBlank { "Screenshot ${OfflineMediaHelper.formatDateTime(System.currentTimeMillis())}" },
                        notes = notes.trim(),
                        filePath = result.filePath,
                        tagsCsv = tags.trim(),
                        category = category,
                        dominantHexesCsv = result.dominantHexes.joinToString(","),
                        colorFamily = result.colorFamily,
                        widthPx = result.widthPx,
                        heightPx = result.heightPx,
                        fileSizeBytes = result.fileSizeBytes,
                        extractedText = result.extractedText
                    )
                )
                val ocrHint = if (result.extractedText.isNotBlank()) " + OCR text indexed" else ""
                _toastMessage.value = "Saved (${result.colorFamily}$ocrHint)"
            } else {
                _toastMessage.value = "Could not import image"
            }
        }
    }

    fun saveSketchBitmap(bitmap: Bitmap, title: String, tags: String, notes: String) {
        viewModelScope.launch {
            val result = OfflineMediaHelper.saveBitmapAsVisualMemory(getApplication(), bitmap, "shot_sketch")
            bitmap.recycle()
            if (result != null) {
                repository.saveVisualMemory(
                    VisualMemoryEntity(
                        title = title.trim().ifBlank { "Annotated Shot" },
                        notes = notes.trim(),
                        filePath = result.filePath,
                        tagsCsv = tags.trim().ifBlank { "sketch,annotated" },
                        category = "Annotated",
                        dominantHexesCsv = result.dominantHexes.joinToString(","),
                        colorFamily = result.colorFamily,
                        widthPx = result.widthPx,
                        heightPx = result.heightPx,
                        fileSizeBytes = result.fileSizeBytes,
                        extractedText = result.extractedText
                    )
                )
                _toastMessage.value = "Annotated shot saved offline"
            }
        }
    }

    fun scanOcrForExisting(item: VisualMemoryEntity) {
        viewModelScope.launch {
            val text = OfflineMediaHelper.extractTextFromFile(item.filePath)
            repository.updateVisualMemory(item.copy(extractedText = text))
            _toastMessage.value = if (text.isNotBlank()) {
                "Indexed ${text.length} OCR characters"
            } else {
                "No readable text detected in image"
            }
        }
    }

    fun exportOfflineBackup(targetUri: Uri?) {
        viewModelScope.launch {
            val res = OfflineBackupHelper.exportToZipUri(getApplication(), targetUri, db)
            _toastMessage.value = if (res != null) {
                "Backed up ${res.recordCount} items (${OfflineMediaHelper.formatFileSize(res.fileSizeBytes)})"
            } else {
                "Backup failed"
            }
        }
    }

    fun restoreOfflineBackup(sourceUri: Uri) {
        viewModelScope.launch {
            val count = OfflineBackupHelper.restoreFromZipUri(getApplication(), sourceUri, db)
            _toastMessage.value = if (count > 0) {
                "Restored $count items offline"
            } else {
                "No new items found in backup"
            }
        }
    }

    fun toggleVisualFavorite(item: VisualMemoryEntity) {
        viewModelScope.launch {
            repository.updateVisualMemory(item.copy(isFavorite = !item.isFavorite))
        }
    }

    fun updateVisualMetadata(item: VisualMemoryEntity, title: String, tags: String, notes: String, category: String) {
        viewModelScope.launch {
            repository.updateVisualMemory(
                item.copy(
                    title = title.trim().ifBlank { item.title },
                    tagsCsv = tags.trim(),
                    notes = notes.trim(),
                    category = category
                )
            )
            _toastMessage.value = "Updated screenshot tags"
        }
    }

    fun deleteVisualMemory(item: VisualMemoryEntity) {
        viewModelScope.launch {
            runCatching { File(item.filePath).delete() }
            repository.deleteVisualMemory(item)
            _toastMessage.value = "Deleted from Visual Memory"
        }
    }

    fun startRecording() {
        audioEngine.startRecording()
    }

    fun stopAndSaveRecording(title: String, tag: String, note: String) {
        val recorded = audioEngine.stopRecording() ?: return
        viewModelScope.launch {
            repository.saveVoiceMemo(
                VoiceMemoEntity(
                    title = title.trim().ifBlank { "Voice Memo ${OfflineMediaHelper.formatDateTime(System.currentTimeMillis())}" },
                    filePath = recorded.filePath,
                    durationMs = recorded.durationMs,
                    peaksCsv = recorded.peaksCsv,
                    tag = tag.ifBlank { "Quick Memo" },
                    transcriptNote = note.trim()
                )
            )
            _toastMessage.value = "Voice memo saved offline"
        }
    }

    fun toggleVoiceFavorite(memo: VoiceMemoEntity) {
        viewModelScope.launch {
            repository.updateVoiceMemo(memo.copy(isFavorite = !memo.isFavorite))
        }
    }

    fun renameVoiceMemo(memo: VoiceMemoEntity, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            repository.updateVoiceMemo(memo.copy(title = newTitle.trim()))
        }
    }

    fun deleteVoiceMemo(memo: VoiceMemoEntity) {
        viewModelScope.launch {
            if (audioState.value.playingFilePath == memo.filePath) {
                audioEngine.stopPlayback()
            }
            runCatching { File(memo.filePath).delete() }
            repository.deleteVoiceMemo(memo)
        }
    }

    fun saveAndExportPattern(
        preset: PatternPresetEntity,
        exportToAssetVault: Boolean
    ) {
        viewModelScope.launch {
            val exportedPath = if (exportToAssetVault) {
                OfflineMediaHelper.exportPatternToPng(getApplication(), preset)
            } else {
                preset.exportedFilePath
            }
            val saved = preset.copy(exportedFilePath = exportedPath)
            repository.savePatternPreset(saved)

            if (exportToAssetVault && exportedPath != null) {
                val file = File(exportedPath)
                repository.saveVisualMemory(
                    VisualMemoryEntity(
                        title = "${preset.name} (Pattern PNG)",
                        notes = "Exported from Pattern Lab • ${preset.patternType}",
                        filePath = exportedPath,
                        tagsCsv = "pattern,${preset.patternType.lowercase()},design",
                        category = "Pattern",
                        dominantHexesCsv = "${preset.primaryHex},${preset.secondaryHex},${preset.backgroundHex}",
                        colorFamily = OfflineMediaHelper.classifyColorFamily(preset.primaryHex),
                        widthPx = 1080,
                        heightPx = 1080,
                        fileSizeBytes = file.length()
                    )
                )
                _toastMessage.value = "Pattern exported to Digital Asset Manager"
            } else {
                _toastMessage.value = "Pattern preset saved"
            }
        }
    }

    fun deletePatternPreset(preset: PatternPresetEntity) {
        viewModelScope.launch {
            preset.exportedFilePath?.let { runCatching { File(it).delete() } }
            repository.deletePatternPreset(preset)
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        audioEngine.release()
    }
}
