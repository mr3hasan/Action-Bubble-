package com.example.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class AudioEngineState(
    val isRecording: Boolean = false,
    val recordingDurationMs: Long = 0L,
    val liveAmplitudes: List<Float> = emptyList(),
    val playingFilePath: String? = null,
    val isPlaying: Boolean = false,
    val playbackProgressMs: Long = 0L,
    val playbackDurationMs: Long = 0L,
    val errorMessage: String? = null
)

data class RecordedAudioResult(
    val filePath: String,
    val durationMs: Long,
    val peaksCsv: String
)

class OfflineAudioEngine(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.Main)
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var recordingJob: Job? = null
    private var playbackJob: Job? = null
    private var activeRecordingFile: File? = null
    private var recordingStartMs: Long = 0L
    private val recordedPeaks = mutableListOf<Float>()

    private val _state = MutableStateFlow(AudioEngineState())
    val state: StateFlow<AudioEngineState> = _state.asStateFlow()

    fun startRecording(): Boolean {
        stopPlayback()
        return try {
            val dir = File(context.filesDir, "voice_memos").apply { mkdirs() }
            val outFile = File(dir, "memo_${System.currentTimeMillis()}.m4a")
            activeRecordingFile = outFile
            recordedPeaks.clear()

            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(128000)
            mr.setAudioSamplingRate(44100)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            recordingStartMs = System.currentTimeMillis()
            _state.value = _state.value.copy(
                isRecording = true,
                recordingDurationMs = 0L,
                liveAmplitudes = emptyList(),
                errorMessage = null
            )

            recordingJob?.cancel()
            recordingJob = scope.launch {
                while (_state.value.isRecording) {
                    val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    val norm = (amp / 32767f).coerceIn(0.05f, 1f)
                    recordedPeaks.add(norm)
                    val elapsed = System.currentTimeMillis() - recordingStartMs
                    _state.value = _state.value.copy(
                        recordingDurationMs = elapsed,
                        liveAmplitudes = recordedPeaks.takeLast(48)
                    )
                    delay(80L)
                }
            }
            true
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                isRecording = false,
                errorMessage = "Could not access microphone on this device."
            )
            cleanupRecorder()
            false
        }
    }

    fun stopRecording(): RecordedAudioResult? {
        recordingJob?.cancel()
        val duration = (System.currentTimeMillis() - recordingStartMs).coerceAtLeast(500L)
        val file = activeRecordingFile
        return try {
            recorder?.apply {
                stop()
                release()
            }
            recorder = null
            _state.value = _state.value.copy(isRecording = false, recordingDurationMs = 0L)
            if (file != null && file.exists()) {
                val sampled = downsamplePeaks(recordedPeaks, 32)
                RecordedAudioResult(
                    filePath = file.absolutePath,
                    durationMs = duration,
                    peaksCsv = sampled.joinToString(",") { String.format("%.2f", it) }
                )
            } else {
                null
            }
        } catch (_: Exception) {
            cleanupRecorder()
            _state.value = _state.value.copy(isRecording = false, recordingDurationMs = 0L)
            null
        }
    }

    private fun cleanupRecorder() {
        runCatching { recorder?.release() }
        recorder = null
    }

    fun togglePlay(filePath: String) {
        val current = _state.value
        if (current.playingFilePath == filePath && player != null) {
            if (current.isPlaying) {
                player?.pause()
                _state.value = current.copy(isPlaying = false)
            } else {
                player?.start()
                _state.value = current.copy(isPlaying = true)
            }
            return
        }

        stopPlayback()
        val file = File(filePath)
        if (!file.exists()) {
            _state.value = _state.value.copy(errorMessage = "Audio file not found.")
            return
        }

        try {
            val mp = MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
                start()
            }
            player = mp
            mp.setOnCompletionListener {
                stopPlayback()
            }
            _state.value = _state.value.copy(
                playingFilePath = filePath,
                isPlaying = true,
                playbackProgressMs = 0L,
                playbackDurationMs = mp.duration.toLong(),
                errorMessage = null
            )

            playbackJob?.cancel()
            playbackJob = scope.launch {
                while (player != null) {
                    val p = player ?: break
                    _state.value = _state.value.copy(
                        playbackProgressMs = runCatching { p.currentPosition.toLong() }.getOrDefault(0L),
                        isPlaying = runCatching { p.isPlaying }.getOrDefault(false)
                    )
                    delay(100L)
                }
            }
        } catch (_: Exception) {
            stopPlayback()
            _state.value = _state.value.copy(errorMessage = "Unable to play audio file.")
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        _state.value = _state.value.copy(
            playingFilePath = null,
            isPlaying = false,
            playbackProgressMs = 0L,
            playbackDurationMs = 0L
        )
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    private fun downsamplePeaks(peaks: List<Float>, targetCount: Int): List<Float> {
        if (peaks.isEmpty()) return List(targetCount) { 0.25f }
        if (peaks.size <= targetCount) return peaks
        val step = peaks.size.toFloat() / targetCount
        return List(targetCount) { idx ->
            val pos = (idx * step).toInt().coerceIn(0, peaks.lastIndex)
            peaks[pos]
        }
    }

    fun release() {
        recordingJob?.cancel()
        playbackJob?.cancel()
        cleanupRecorder()
        stopPlayback()
    }
}
