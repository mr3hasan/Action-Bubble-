package com.example.recorder

import android.annotation.SuppressLint
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt

class RegionScreenEncoder(
    private val mediaProjection: MediaProjection,
    private val screenWidthPx: Int,
    private val screenHeightPx: Int,
    private val densityDpi: Int,
    private val cropRegion: ScreenRecordCropRegion,
    private val recordVoice: Boolean,
    private val outputFile: File
) {
    private val safeRegion = cropRegion.clamped()
    val outputSize: Pair<Int, Int> = safeRegion.computeOutputSize(screenWidthPx, screenHeightPx, maxLongSide = 1280)
    val outputWidth: Int get() = outputSize.first
    val outputHeight: Int get() = outputSize.second

    var actualHasAudio: Boolean = false
        private set

    private val isRunning = AtomicBoolean(false)
    private val isStopped = AtomicBoolean(false)
    private val muxerLock = Object()

    private var muxer: MediaMuxer? = null
    private var muxerStarted = false
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var audioExpectTrack = false

    private var videoCodec: MediaCodec? = null
    private var videoInputSurface: Surface? = null
    private var audioCodec: MediaCodec? = null
    private var audioRecord: AudioRecord? = null

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null
    private var audioThread: Thread? = null

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var oesTextureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var virtualDisplaySurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null

    private var glProgram = 0
    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var uTexMatrixLoc = -1
    private var vertexBuf: FloatBuffer? = null
    private var texCoordBuf: FloatBuffer? = null
    private val stMatrix = FloatArray(16)

    @Volatile
    private var startTimeNs = 0L

    @Volatile
    private var lastFrameRenderedNs = 0L

    @Volatile
    private var hasReceivedFrame = false

    private val frameRepeatRunnable = object : Runnable {
        override fun run() {
            if (!isRunning.get()) return
            val now = System.nanoTime()
            if (hasReceivedFrame && now - lastFrameRenderedNs >= 90_000_000L) {
                renderCurrentFrame(updateTexImage = false)
            }
            glHandler?.postDelayed(this, 90L)
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (!isRunning.compareAndSet(false, true)) return
        isStopped.set(false)
        startTimeNs = System.nanoTime()

        outputFile.parentFile?.mkdirs()
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        val videoArea = outputWidth * outputHeight
        val bitrate = (videoArea * 4.5f).roundToInt().coerceIn(1_500_000, 6_000_000)
        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outputWidth, outputHeight).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
            configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            videoInputSurface = createInputSurface()
            start()
        }

        if (recordVoice) {
            setupAudioPipeline()
        }

        val thread = HandlerThread("ActionBubbleScreenGL").apply { start() }
        glThread = thread
        val handler = Handler(thread.looper)
        glHandler = handler

        val initLock = Object()
        var initReady = false
        var initError: Throwable? = null

        handler.post {
            try {
                initEglAndVirtualDisplay(handler)
                synchronized(initLock) {
                    initReady = true
                    initLock.notifyAll()
                }
            } catch (t: Throwable) {
                initError = t
                synchronized(initLock) {
                    initReady = true
                    initLock.notifyAll()
                }
            }
        }

        synchronized(initLock) {
            while (!initReady) {
                initLock.wait(3000L)
                if (!initReady) break
            }
        }

        initError?.let {
            stopInternal()
            throw it
        }

        if (audioExpectTrack) {
            startAudioLoop()
        }

        handler.postDelayed(frameRepeatRunnable, 120L)
    }

    @SuppressLint("MissingPermission")
    private fun setupAudioPipeline() {
        val sampleRate = 44100
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minBuf * 2, 8192)
            )
        }.getOrNull()

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record?.release() }
            return
        }

        val codec = runCatching {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
        }.getOrNull()

        if (codec == null) {
            runCatching { record.release() }
            return
        }

        val startedRec = runCatching {
            record.startRecording()
            record.recordingState == AudioRecord.RECORDSTATE_RECORDING
        }.getOrDefault(false)

        if (!startedRec) {
            runCatching { record.release() }
            runCatching { codec.stop(); codec.release() }
            return
        }

        audioRecord = record
        audioCodec = codec
        audioExpectTrack = true
        actualHasAudio = true
    }

    private fun startAudioLoop() {
        val record = audioRecord ?: return
        val codec = audioCodec ?: return
        val t = Thread({
            val pcmBuf = ByteArray(2048)
            val info = MediaCodec.BufferInfo()
            var lastAudioPtsUs = -1L

            while (isRunning.get()) {
                val read = runCatching { record.read(pcmBuf, 0, pcmBuf.size) }.getOrDefault(-1)
                if (read > 0) {
                    val inIdx = runCatching { codec.dequeueInputBuffer(10_000L) }.getOrDefault(-1)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        inBuf?.clear()
                        val copyLen = minOf(read, inBuf?.remaining() ?: 0)
                        if (copyLen > 0) {
                            inBuf?.put(pcmBuf, 0, copyLen)
                        }
                        var ptsUs = ((System.nanoTime() - startTimeNs) / 1000L).coerceAtLeast(0L)
                        if (ptsUs <= lastAudioPtsUs) ptsUs = lastAudioPtsUs + 1L
                        lastAudioPtsUs = ptsUs
                        runCatching {
                            codec.queueInputBuffer(inIdx, 0, copyLen, ptsUs, 0)
                        }
                    }
                }
                drainEncoder(codec, info, isVideo = false, endOfStream = false)
            }

            // Queue audio EOS
            val eosIdx = runCatching { codec.dequeueInputBuffer(50_000L) }.getOrDefault(-1)
            if (eosIdx >= 0) {
                val ptsUs = ((System.nanoTime() - startTimeNs) / 1000L).coerceAtLeast(lastAudioPtsUs + 1L)
                runCatching {
                    codec.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
            }
            drainEncoder(codec, info, isVideo = false, endOfStream = true)
        }, "ActionBubbleScreenAudio").apply { start() }
        audioThread = t
    }

    private fun initEglAndVirtualDisplay(handler: Handler) {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "Unable to get EGL14 display" }
        val versions = IntArray(2)
        check(EGL14.eglInitialize(display, versions, 0, versions, 1)) { "Unable to initialize EGL14" }
        eglDisplay = display

        val attribList = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        check(EGL14.eglChooseConfig(display, attribList, 0, configs, 0, configs.size, numConfigs, 0) && numConfigs[0] > 0) {
            "Unable to find recordable EGL config"
        }
        val config = configs[0]!!

        val ctxAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
            EGL14.EGL_NONE
        )
        val ctx = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        check(ctx != null && ctx != EGL14.EGL_NO_CONTEXT) { "Unable to create EGL context" }
        eglContext = ctx

        val surfAttribs = intArrayOf(EGL14.EGL_NONE)
        val surface = EGL14.eglCreateWindowSurface(display, config, videoInputSurface, surfAttribs, 0)
        check(surface != null && surface != EGL14.EGL_NO_SURFACE) { "Unable to create EGL window surface" }
        eglSurface = surface

        check(EGL14.eglMakeCurrent(display, surface, surface, ctx)) { "eglMakeCurrent failed" }

        setupGlQuadAndShader()

        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        oesTextureId = texIds[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(oesTextureId).apply {
            setDefaultBufferSize(screenWidthPx, screenHeightPx)
            setOnFrameAvailableListener({
                if (isRunning.get()) {
                    hasReceivedFrame = true
                    renderCurrentFrame(updateTexImage = true)
                }
            }, handler)
        }
        surfaceTexture = st
        val vdSurface = Surface(st)
        virtualDisplaySurface = vdSurface

        virtualDisplay = mediaProjection.createVirtualDisplay(
            "ActionBubbleRegionRec",
            screenWidthPx,
            screenHeightPx,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            vdSurface,
            null,
            handler
        )
    }

    private fun setupGlQuadAndShader() {
        val vertexCoords = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f
        )
        val uLeft = safeRegion.leftFrac
        val uRight = safeRegion.rightFrac
        val vBottom = 1f - safeRegion.bottomFrac
        val vTop = 1f - safeRegion.topFrac
        val texCoords = floatArrayOf(
            uLeft, vBottom,
            uRight, vBottom,
            uLeft, vTop,
            uRight, vTop
        )

        vertexBuf = ByteBuffer.allocateDirect(vertexCoords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(vertexCoords); position(0) }

        texCoordBuf = ByteBuffer.allocateDirect(texCoords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(texCoords); position(0) }

        val vsSrc = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uTexMatrix * aTexCoord).xy;
            }
        """.trimIndent()

        val fsSrc = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord);
            }
        """.trimIndent()

        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)

        glProgram = program
        aPositionLoc = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        uTexMatrixLoc = GLES20.glGetUniformLocation(program, "uTexMatrix")
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    private val videoBufferInfo = MediaCodec.BufferInfo()
    private var lastVideoPtsNs = 0L

    private fun renderCurrentFrame(updateTexImage: Boolean) {
        if (!isRunning.get()) return
        val st = surfaceTexture ?: return
        val vCodec = videoCodec ?: return

        if (updateTexImage) {
            runCatching { st.updateTexImage() }.onFailure { return }
        }
        st.getTransformMatrix(stMatrix)

        val nowNs = System.nanoTime()
        if (updateTexImage && nowNs - lastFrameRenderedNs < 22_000_000L && lastFrameRenderedNs > 0L) {
            // Skip bursts over ~45fps, but keep latest texture updated
            return
        }

        GLES20.glViewport(0, 0, outputWidth, outputHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        GLES20.glUseProgram(glProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, stMatrix, 0)

        vertexBuf?.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuf)

        texCoordBuf?.position(0)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordBuf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)

        var ptsNs = (nowNs - startTimeNs).coerceAtLeast(1_000L)
        if (ptsNs <= lastVideoPtsNs) {
            ptsNs = lastVideoPtsNs + 1_000_000L
        }
        lastVideoPtsNs = ptsNs
        lastFrameRenderedNs = nowNs

        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)

        drainEncoder(vCodec, videoBufferInfo, isVideo = true, endOfStream = false)
    }

    private fun drainEncoder(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        isVideo: Boolean,
        endOfStream: Boolean
    ) {
        val timeoutUs = if (endOfStream) 12_000L else 0L
        var loops = 0
        while (loops < 40) {
            loops++
            val outIdx = runCatching { codec.dequeueOutputBuffer(info, timeoutUs) }.getOrDefault(-1)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    if (loops > 20) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        val m = muxer ?: return
                        if (isVideo && videoTrackIndex < 0) {
                            videoTrackIndex = m.addTrack(codec.outputFormat)
                        } else if (!isVideo && audioTrackIndex < 0) {
                            audioTrackIndex = m.addTrack(codec.outputFormat)
                        }
                        if (!muxerStarted && videoTrackIndex >= 0 && (!audioExpectTrack || audioTrackIndex >= 0)) {
                            m.start()
                            muxerStarted = true
                        }
                    }
                }
                outIdx >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outIdx)
                    if (encodedData != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        synchronized(muxerLock) {
                            if (muxerStarted) {
                                val track = if (isVideo) videoTrackIndex else audioTrackIndex
                                if (track >= 0) {
                                    encodedData.position(info.offset)
                                    encodedData.limit(info.offset + info.size)
                                    runCatching { muxer?.writeSampleData(track, encodedData, info) }
                                }
                            }
                        }
                    }
                    runCatching { codec.releaseOutputBuffer(outIdx, false) }
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    fun stop(): Boolean {
        return stopInternal()
    }

    private fun stopInternal(): Boolean {
        if (!isStopped.compareAndSet(false, true)) {
            return muxerStarted && outputFile.exists() && outputFile.length() > 1024L
        }
        isRunning.set(false)

        val drainDone = Object()
        var videoDrained = false
        glHandler?.removeCallbacks(frameRepeatRunnable)
        glHandler?.post {
            runCatching { videoCodec?.signalEndOfInputStream() }
            videoCodec?.let { vc ->
                drainEncoder(vc, videoBufferInfo, isVideo = true, endOfStream = true)
            }
            releaseGlResources()
            synchronized(drainDone) {
                videoDrained = true
                drainDone.notifyAll()
            }
        }

        if (glHandler != null) {
            synchronized(drainDone) {
                if (!videoDrained) {
                    runCatching { drainDone.wait(1500L) }
                }
            }
        }

        runCatching { audioThread?.join(1500L) }
        audioThread = null

        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { mediaProjection.stop() }

        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioCodec?.stop() }
        runCatching { audioCodec?.release() }
        audioCodec = null

        runCatching { videoCodec?.stop() }
        runCatching { videoCodec?.release() }
        videoCodec = null
        runCatching { videoInputSurface?.release() }
        videoInputSurface = null

        var validFile = false
        synchronized(muxerLock) {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
                validFile = outputFile.exists() && outputFile.length() > 1024L
            }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
        }

        runCatching { glThread?.quitSafely() }
        glThread = null
        glHandler = null

        if (!validFile && outputFile.exists()) {
            runCatching { outputFile.delete() }
        }
        return validFile
    }

    private fun releaseGlResources() {
        runCatching { virtualDisplaySurface?.release() }
        virtualDisplaySurface = null
        runCatching { surfaceTexture?.setOnFrameAvailableListener(null) }
        runCatching { surfaceTexture?.release() }
        surfaceTexture = null

        if (oesTextureId != 0) {
            runCatching { GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0) }
            oesTextureId = 0
        }
        if (glProgram != 0) {
            runCatching { GLES20.glDeleteProgram(glProgram) }
            glProgram = 0
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            runCatching {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            }
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                runCatching { EGL14.eglDestroySurface(eglDisplay, eglSurface) }
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                runCatching { EGL14.eglDestroyContext(eglDisplay, eglContext) }
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            runCatching { EGL14.eglTerminate(eglDisplay) }
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}
