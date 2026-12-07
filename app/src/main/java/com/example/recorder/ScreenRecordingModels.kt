package com.example.recorder

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Properties
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ScreenRecordCropRegion(
    val leftFrac: Float = 0.08f,
    val topFrac: Float = 0.16f,
    val rightFrac: Float = 0.92f,
    val bottomFrac: Float = 0.72f
) {
    val widthFrac: Float
        get() = (rightFrac - leftFrac).coerceIn(0.12f, 1f)

    val heightFrac: Float
        get() = (bottomFrac - topFrac).coerceIn(0.12f, 1f)

    fun isFullScreen(): Boolean =
        leftFrac <= 0.015f && topFrac <= 0.015f && rightFrac >= 0.985f && bottomFrac >= 0.985f

    fun clamped(minSpan: Float = 0.12f): ScreenRecordCropRegion {
        val safeMin = minSpan.coerceIn(0.08f, 0.5f)
        var l = leftFrac.coerceIn(0f, 1f - safeMin)
        var t = topFrac.coerceIn(0f, 1f - safeMin)
        var r = rightFrac.coerceIn(l + safeMin, 1f)
        var b = bottomFrac.coerceIn(t + safeMin, 1f)
        if (r - l < safeMin) l = (r - safeMin).coerceAtLeast(0f)
        if (b - t < safeMin) t = (b - safeMin).coerceAtLeast(0f)
        return ScreenRecordCropRegion(l, t, r, b)
    }

    fun computeOutputSize(
        screenWidthPx: Int,
        screenHeightPx: Int,
        maxLongSide: Int = 1280
    ): Pair<Int, Int> {
        val safeScreenW = screenWidthPx.coerceAtLeast(240)
        val safeScreenH = screenHeightPx.coerceAtLeast(240)
        val safeRegion = clamped()
        val rawW = (safeScreenW * safeRegion.widthFrac).roundToInt().coerceAtLeast(128)
        val rawH = (safeScreenH * safeRegion.heightFrac).roundToInt().coerceAtLeast(128)

        val longSide = max(rawW, rawH)
        val scale = if (longSide > maxLongSide) {
            maxLongSide.toFloat() / longSide.toFloat()
        } else {
            1f
        }
        val scaledW = (rawW * scale).roundToInt()
        val scaledH = (rawH * scale).roundToInt()

        val alignedW = (((scaledW + 8) / 16) * 16).coerceIn(128, maxLongSide)
        val alignedH = (((scaledH + 8) / 16) * 16).coerceIn(128, maxLongSide)
        return alignedW to alignedH
    }

    companion object {
        val FULL_SCREEN = ScreenRecordCropRegion(0f, 0f, 1f, 1f)
        val DEFAULT_REGION = ScreenRecordCropRegion(0.08f, 0.18f, 0.92f, 0.70f)
    }
}

data class ScreenRecordingItem(
    val filePath: String,
    val fileName: String,
    val durationMs: Long,
    val widthPx: Int,
    val heightPx: Int,
    val fileSizeBytes: Long,
    val hasAudio: Boolean,
    val isRegionCrop: Boolean,
    val createdAt: Long
)

data class ScreenRecorderState(
    val isRecording: Boolean = false,
    val isSelectingRegion: Boolean = false,
    val elapsedMs: Long = 0L,
    val withVoice: Boolean = true,
    val useRegion: Boolean = true,
    val cropRegion: ScreenRecordCropRegion = ScreenRecordCropRegion.DEFAULT_REGION,
    val lastSavedPath: String? = null,
    val statusMessage: String? = null
)

object ScreenRecordStore {
    private val _state = MutableStateFlow(ScreenRecorderState())
    val state: StateFlow<ScreenRecorderState> = _state.asStateFlow()

    private val _recordings = MutableStateFlow<List<ScreenRecordingItem>>(emptyList())
    val recordings: StateFlow<List<ScreenRecordingItem>> = _recordings.asStateFlow()

    fun updateSettings(
        withVoice: Boolean? = null,
        useRegion: Boolean? = null,
        cropRegion: ScreenRecordCropRegion? = null
    ) {
        val cur = _state.value
        _state.value = cur.copy(
            withVoice = withVoice ?: cur.withVoice,
            useRegion = useRegion ?: cur.useRegion,
            cropRegion = (cropRegion ?: cur.cropRegion).clamped()
        )
    }

    fun setSelectingRegion(selecting: Boolean) {
        _state.value = _state.value.copy(isSelectingRegion = selecting)
    }

    fun setRecordingProgress(isRecording: Boolean, elapsedMs: Long) {
        _state.value = _state.value.copy(
            isRecording = isRecording,
            elapsedMs = elapsedMs
        )
    }

    fun setStatusMessage(msg: String?, savedPath: String? = _state.value.lastSavedPath) {
        _state.value = _state.value.copy(
            statusMessage = msg,
            lastSavedPath = savedPath
        )
    }

    fun clearStatusMessage() {
        _state.value = _state.value.copy(statusMessage = null)
    }

    fun recordingsDir(context: Context): File =
        File(context.filesDir, "screen_recordings").apply { mkdirs() }

    fun createOutputFile(context: Context, isRegion: Boolean): File {
        val prefix = if (isRegion) "rec_area" else "rec_full"
        return File(recordingsDir(context), "${prefix}_${System.currentTimeMillis()}.mp4")
    }

    private fun metaFileFor(mp4File: File): File =
        File(mp4File.parentFile, "${mp4File.nameWithoutExtension}.meta")

    fun saveRecordingMetadata(
        mp4File: File,
        durationMs: Long,
        widthPx: Int,
        heightPx: Int,
        hasAudio: Boolean,
        isRegionCrop: Boolean
    ) {
        runCatching {
            val props = Properties().apply {
                setProperty("durationMs", durationMs.coerceAtLeast(0L).toString())
                setProperty("widthPx", widthPx.toString())
                setProperty("heightPx", heightPx.toString())
                setProperty("hasAudio", hasAudio.toString())
                setProperty("isRegionCrop", isRegionCrop.toString())
                setProperty("createdAt", mp4File.lastModified().toString())
            }
            metaFileFor(mp4File).outputStream().use { props.store(it, null) }
        }
    }

    suspend fun refreshRecordings(context: Context): List<ScreenRecordingItem> = withContext(Dispatchers.IO) {
        val dir = recordingsDir(context)
        val files = dir.listFiles { f -> f.isFile && f.extension.equals("mp4", ignoreCase = true) && f.length() > 1024L }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

        val items = files.map { file ->
            val metaFile = metaFileFor(file)
            val props = Properties()
            if (metaFile.exists()) {
                runCatching { metaFile.inputStream().use { props.load(it) } }
            }
            var durationMs = props.getProperty("durationMs")?.toLongOrNull() ?: 0L
            var widthPx = props.getProperty("widthPx")?.toIntOrNull() ?: 0
            var heightPx = props.getProperty("heightPx")?.toIntOrNull() ?: 0
            var hasAudio = props.getProperty("hasAudio")?.toBooleanStrictOrNull() ?: false
            val isRegionCrop = props.getProperty("isRegionCrop")?.toBooleanStrictOrNull()
                ?: file.name.startsWith("rec_area")
            val createdAt = props.getProperty("createdAt")?.toLongOrNull() ?: file.lastModified()

            if (durationMs <= 0L || widthPx <= 0 || heightPx <= 0) {
                val retriever = MediaMetadataRetriever()
                runCatching {
                    retriever.setDataSource(file.absolutePath)
                    if (durationMs <= 0L) {
                        durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                    }
                    if (widthPx <= 0) {
                        widthPx = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                            ?.toIntOrNull() ?: 0
                    }
                    if (heightPx <= 0) {
                        heightPx = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                            ?.toIntOrNull() ?: 0
                    }
                    if (!metaFile.exists()) {
                        hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                            ?.equals("yes", ignoreCase = true) ?: false
                    }
                }
                runCatching { retriever.release() }
            }

            ScreenRecordingItem(
                filePath = file.absolutePath,
                fileName = file.name,
                durationMs = durationMs.coerceAtLeast(0L),
                widthPx = widthPx,
                heightPx = heightPx,
                fileSizeBytes = file.length(),
                hasAudio = hasAudio,
                isRegionCrop = isRegionCrop,
                createdAt = createdAt
            )
        }
        _recordings.value = items
        items
    }

    suspend fun deleteRecording(context: Context, filePath: String): Boolean = withContext(Dispatchers.IO) {
        val file = File(filePath)
        val meta = metaFileFor(file)
        if (meta.exists()) runCatching { meta.delete() }
        val deleted = !file.exists() || runCatching { file.delete() }.getOrDefault(false)
        refreshRecordings(context)
        deleted
    }

    suspend fun saveVideoToGallery(context: Context, filePath: String): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
        val src = File(filePath)
        if (!src.exists() || src.length() <= 1024L) return@withContext false
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, src.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ActionBubble")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext false
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(src).use { input ->
                    input.copyTo(out)
                }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        }.getOrDefault(false)
    }

    suspend fun extractVideoThumbnail(filePath: String): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) return@withContext null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val raw = retriever.getFrameAtTime(200_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return@withContext null
            val maxDim = 320
            val scale = min(1f, maxDim.toFloat() / max(raw.width, raw.height).coerceAtLeast(1))
            if (scale < 1f) {
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).toInt().coerceAtLeast(1),
                    (raw.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
