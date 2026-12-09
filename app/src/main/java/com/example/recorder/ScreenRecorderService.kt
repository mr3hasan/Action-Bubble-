package com.example.recorder

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.capture.QuickScreenshotHelper
import com.example.data.local.OfflineMediaHelper
import com.example.ui.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

class ScreenRecorderService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var encoder: RegionScreenEncoder? = null
    private var mediaProjection: MediaProjection? = null
    private var timerJob: Job? = null
    private var startElapsedMs: Long = 0L
    private var currentOutputFile: File? = null
    private var currentCropRegion = ScreenRecordCropRegion.FULL_SCREEN
    private var isStopping = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            scope.launch {
                stopAndFinalize()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                scope.launch { stopAndFinalize() }
                return START_NOT_STICKY
            }
            ACTION_CAPTURE_SCREENSHOT -> {
                if (encoder != null) {
                    Toast.makeText(this, "Stop active recording first", Toast.LENGTH_SHORT).show()
                    return START_STICKY
                }
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val region = ScreenRecordCropRegion(
                    leftFrac = intent.getFloatExtra(EXTRA_CROP_LEFT, 0f),
                    topFrac = intent.getFloatExtra(EXTRA_CROP_TOP, 0f),
                    rightFrac = intent.getFloatExtra(EXTRA_CROP_RIGHT, 1f),
                    bottomFrac = intent.getFloatExtra(EXTRA_CROP_BOTTOM, 1f)
                ).clamped()

                startAsForeground(withMic = false, isScreenshot = true)
                scope.launch {
                    captureSingleScreenshotFrame(resultCode, resultData, region)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (encoder != null) {
                    return START_STICKY
                }
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                val requestedVoice = intent.getBooleanExtra(EXTRA_WITH_VOICE, true)
                val micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                val recordVoice = requestedVoice && micGranted

                currentCropRegion = ScreenRecordCropRegion(
                    leftFrac = intent.getFloatExtra(EXTRA_CROP_LEFT, 0f),
                    topFrac = intent.getFloatExtra(EXTRA_CROP_TOP, 0f),
                    rightFrac = intent.getFloatExtra(EXTRA_CROP_RIGHT, 1f),
                    bottomFrac = intent.getFloatExtra(EXTRA_CROP_BOTTOM, 1f)
                ).clamped()

                startAsForeground(withMic = recordVoice)

                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val projection = runCatching { mpm.getMediaProjection(resultCode, resultData) }.getOrNull()
                if (projection == null) {
                    ScreenRecordStore.setStatusMessage("Screen capture permission failed")
                    stopSelf()
                    return START_NOT_STICKY
                }
                mediaProjection = projection
                projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))

                val (screenW, screenH, dpi) = currentScreenMetrics()
                val isRegion = !currentCropRegion.isFullScreen()
                val outFile = ScreenRecordStore.createOutputFile(this, isRegion)
                currentOutputFile = outFile

                val enc = RegionScreenEncoder(
                    mediaProjection = projection,
                    screenWidthPx = screenW,
                    screenHeightPx = screenH,
                    densityDpi = dpi,
                    cropRegion = currentCropRegion,
                    recordVoice = recordVoice,
                    outputFile = outFile
                )

                val started = runCatching { enc.start() }
                if (started.isFailure) {
                    runCatching { enc.stop() }
                    runCatching { projection.unregisterCallback(projectionCallback) }
                    runCatching { projection.stop() }
                    ScreenRecordStore.setStatusMessage("Unable to start screen recording")
                    Toast.makeText(this, "Unable to start screen recording", Toast.LENGTH_SHORT).show()
                    stopSelf()
                    return START_NOT_STICKY
                }

                encoder = enc
                isStopping = false
                startElapsedMs = System.currentTimeMillis()
                ScreenRecordStore.setRecordingProgress(true, 0L)
                ScreenRecordRegionOverlay.showRecordingPill(this, currentCropRegion)

                timerJob?.cancel()
                timerJob = scope.launch {
                    while (encoder != null && !isStopping) {
                        val elapsed = (System.currentTimeMillis() - startElapsedMs).coerceAtLeast(0L)
                        ScreenRecordStore.setRecordingProgress(true, elapsed)
                        ScreenRecordRegionOverlay.updateRecordingPillTime(elapsed)
                        delay(500L)
                    }
                }
                return START_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun startAsForeground(withMic: Boolean, isScreenshot: Boolean = false) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.screen_record_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active screen capture controls"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(
                Routes.EXTRA_TARGET_ROUTE,
                if (isScreenshot) Routes.ROUTE_VISUAL_MEMORY else Routes.ROUTE_SCREEN_RECORDER
            )
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            if (isScreenshot) 923 else 921,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_action_bubble)
            .setContentTitle(if (isScreenshot) "Capturing Screenshot" else "Recording Screen")
            .setContentText(
                when {
                    isScreenshot -> "Saving screen capture to Visual Memory"
                    withMic -> "Capturing screen & voice"
                    else -> "Capturing screen"
                }
            )
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)

        if (!isScreenshot) {
            val stopIntent = Intent(this, ScreenRecorderService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPending = PendingIntent.getService(
                this,
                922,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Stop", stopPending)
        }

        val notification: Notification = builder.build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fgsType = if (!isScreenshot && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && withMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            startForeground(NOTIF_ID, notification, fgsType)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private suspend fun captureSingleScreenshotFrame(
        resultCode: Int,
        resultData: Intent,
        cropRegion: ScreenRecordCropRegion
    ) {
        // Let system projection dialog & translucent activity finish closing
        delay(340L)

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = runCatching { mpm.getMediaProjection(resultCode, resultData) }.getOrNull()
        if (projection == null) {
            QuickScreenshotHelper.showToast(this, "Screenshot permission failed")
            return
        }

        val (screenW, screenH, dpi) = currentScreenMetrics()
        val captureThread = HandlerThread("ActionBubbleShot").apply { start() }
        val captureHandler = Handler(captureThread.looper)
        val imageReader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2)
        val callback = object : MediaProjection.Callback() {
            override fun onStop() = Unit
        }
        runCatching { projection.registerCallback(callback, Handler(Looper.getMainLooper())) }

        var virtualDisplay: VirtualDisplay? = null
        val capturedBitmap: Bitmap? = try {
            withTimeoutOrNull(3200L) {
                suspendCancellableCoroutine<Bitmap?> { cont ->
                    val handled = AtomicBoolean(false)
                    imageReader.setOnImageAvailableListener({ reader ->
                        if (!handled.compareAndSet(false, true)) return@setOnImageAvailableListener
                        val img = runCatching { reader.acquireLatestImage() }.getOrNull()
                        val bmp = if (img != null) {
                            try {
                                val plane = img.planes[0]
                                val buffer = plane.buffer
                                val pixelStride = plane.pixelStride
                                val rowStride = plane.rowStride
                                val rowPadding = (rowStride - pixelStride * screenW).coerceAtLeast(0)
                                val paddedWidth = screenW + (rowPadding / pixelStride.coerceAtLeast(1))
                                val raw = Bitmap.createBitmap(paddedWidth, screenH, Bitmap.Config.ARGB_8888)
                                raw.copyPixelsFromBuffer(buffer)
                                if (paddedWidth != screenW) {
                                    val trimmed = Bitmap.createBitmap(raw, 0, 0, screenW, screenH)
                                    raw.recycle()
                                    trimmed
                                } else {
                                    raw
                                }
                            } catch (_: Throwable) {
                                null
                            } finally {
                                runCatching { img.close() }
                            }
                        } else {
                            null
                        }
                        if (cont.isActive) {
                            cont.resume(bmp)
                        } else {
                            bmp?.recycle()
                        }
                    }, captureHandler)

                    virtualDisplay = runCatching {
                        projection.createVirtualDisplay(
                            "ActionBubbleShotDisplay",
                            screenW,
                            screenH,
                            dpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                            imageReader.surface,
                            null,
                            captureHandler
                        )
                    }.getOrNull()

                    if (virtualDisplay == null && handled.compareAndSet(false, true) && cont.isActive) {
                        cont.resume(null)
                    }
                }
            }
        } finally {
            runCatching { imageReader.setOnImageAvailableListener(null, null) }
            runCatching { virtualDisplay?.release() }
            runCatching { imageReader.close() }
            runCatching { projection.unregisterCallback(callback) }
            runCatching { projection.stop() }
            runCatching { captureThread.quitSafely() }
        }

        if (capturedBitmap == null) {
            QuickScreenshotHelper.showToast(this, "Could not capture screen frame")
            return
        }

        if (QuickScreenshotHelper.isBitmapPureBlack(capturedBitmap)) {
            capturedBitmap.recycle()
            QuickScreenshotHelper.showToast(this, "This app blocks screenshots (Android FLAG_SECURE)")
            return
        }

        val finalBmp = withContext(Dispatchers.Default) {
            QuickScreenshotHelper.cropBitmap(capturedBitmap, cropRegion)
        }
        QuickScreenshotHelper.saveCapturedBitmap(
            context = applicationContext,
            bitmap = finalBmp,
            isAreaShot = !cropRegion.isFullScreen()
        )
    }

    private suspend fun stopAndFinalize() {
        if (isStopping) return
        isStopping = true
        timerJob?.cancel()
        timerJob = null
        ScreenRecordRegionOverlay.hideRecordingPill()

        val activeEncoder = encoder
        encoder = null
        val projection = mediaProjection
        mediaProjection = null
        val outFile = currentOutputFile
        currentOutputFile = null
        val durationMs = (System.currentTimeMillis() - startElapsedMs).coerceAtLeast(0L)

        runCatching { projection?.unregisterCallback(projectionCallback) }

        val valid = withContext(Dispatchers.IO) {
            activeEncoder?.stop() ?: false
        }

        if (valid && outFile != null && outFile.exists()) {
            val isRegion = !currentCropRegion.isFullScreen()
            ScreenRecordStore.saveRecordingMetadata(
                mp4File = outFile,
                durationMs = durationMs,
                widthPx = activeEncoder?.outputWidth ?: 0,
                heightPx = activeEncoder?.outputHeight ?: 0,
                hasAudio = activeEncoder?.actualHasAudio ?: false,
                isRegionCrop = isRegion
            )
            ScreenRecordStore.saveVideoToGallery(this, outFile.absolutePath)
            ScreenRecordStore.refreshRecordings(this)
            val durLabel = OfflineMediaHelper.formatDuration(durationMs)
            ScreenRecordStore.setStatusMessage("Saved screen video ($durLabel)", outFile.absolutePath)
            Toast.makeText(this, "Screen recording saved ($durLabel)", Toast.LENGTH_SHORT).show()
        } else {
            ScreenRecordStore.setRecordingProgress(false, 0L)
            ScreenRecordStore.setStatusMessage("Recording cancelled")
        }

        ScreenRecordStore.setRecordingProgress(false, 0L)
        stopSelf()
    }

    private fun currentScreenMetrics(): Triple<Int, Int, Int> {
        val dm = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dmService = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dmService?.getDisplay(Display.DEFAULT_DISPLAY)
        val dpi = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Triple(bounds.width().coerceAtLeast(320), bounds.height().coerceAtLeast(480), dpi)
        } else {
            @Suppress("DEPRECATION")
            display?.getRealMetrics(dm)
            val w = if (dm.widthPixels > 0) dm.widthPixels else resources.displayMetrics.widthPixels
            val h = if (dm.heightPixels > 0) dm.heightPixels else resources.displayMetrics.heightPixels
            Triple(w.coerceAtLeast(320), h.coerceAtLeast(480), dpi)
        }
    }

    override fun onDestroy() {
        timerJob?.cancel()
        ScreenRecordRegionOverlay.hideRecordingPill()
        if (encoder != null && !isStopping) {
            runCatching { encoder?.stop() }
            encoder = null
        }
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        ScreenRecordStore.setRecordingProgress(false, 0L)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "screen_recorder_channel"
        private const val NOTIF_ID = 4488
        const val ACTION_START = "com.example.recorder.ACTION_START"
        const val ACTION_STOP = "com.example.recorder.ACTION_STOP"
        const val ACTION_CAPTURE_SCREENSHOT = "com.example.recorder.ACTION_CAPTURE_SCREENSHOT"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_WITH_VOICE = "extra_with_voice"
        const val EXTRA_CROP_LEFT = "extra_crop_left"
        const val EXTRA_CROP_TOP = "extra_crop_top"
        const val EXTRA_CROP_RIGHT = "extra_crop_right"
        const val EXTRA_CROP_BOTTOM = "extra_crop_bottom"

        fun startRecording(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            withVoice: Boolean,
            cropRegion: ScreenRecordCropRegion
        ) {
            val clamped = cropRegion.clamped()
            val intent = Intent(context, ScreenRecorderService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
                putExtra(EXTRA_WITH_VOICE, withVoice)
                putExtra(EXTRA_CROP_LEFT, clamped.leftFrac)
                putExtra(EXTRA_CROP_TOP, clamped.topFrac)
                putExtra(EXTRA_CROP_RIGHT, clamped.rightFrac)
                putExtra(EXTRA_CROP_BOTTOM, clamped.bottomFrac)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun captureScreenshot(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            cropRegion: ScreenRecordCropRegion
        ) {
            val clamped = cropRegion.clamped()
            val intent = Intent(context, ScreenRecorderService::class.java).apply {
                action = ACTION_CAPTURE_SCREENSHOT
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
                putExtra(EXTRA_WITH_VOICE, false)
                putExtra(EXTRA_CROP_LEFT, clamped.leftFrac)
                putExtra(EXTRA_CROP_TOP, clamped.topFrac)
                putExtra(EXTRA_CROP_RIGHT, clamped.rightFrac)
                putExtra(EXTRA_CROP_BOTTOM, clamped.bottomFrac)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopRecording(context: Context) {
            val intent = Intent(context, ScreenRecorderService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
