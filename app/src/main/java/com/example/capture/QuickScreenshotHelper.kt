package com.example.capture

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.example.data.local.AppDatabase
import com.example.data.local.OfflineMediaHelper
import com.example.data.local.VisualMemoryEntity
import com.example.overlay.ActionBubbleAccessibilityService
import com.example.recorder.ScreenRecordCropRegion
import com.example.recorder.ScreenRecordPermissionActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class PixelCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

sealed interface ScreenBitmapOutcome {
    data class Success(val bitmap: Bitmap) : ScreenBitmapOutcome
    data object BlockedSecureWindow : ScreenBitmapOutcome
    data object Unavailable : ScreenBitmapOutcome
}

object QuickScreenshotHelper {
    private val scope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }

    fun computePixelCropRect(
        bitmapWidth: Int,
        bitmapHeight: Int,
        cropRegion: ScreenRecordCropRegion
    ): PixelCropRect {
        val safeW = bitmapWidth.coerceAtLeast(1)
        val safeH = bitmapHeight.coerceAtLeast(1)
        val clamped = cropRegion.clamped()
        val left = (clamped.leftFrac * safeW).roundToInt().coerceIn(0, (safeW - 1).coerceAtLeast(0))
        val top = (clamped.topFrac * safeH).roundToInt().coerceIn(0, (safeH - 1).coerceAtLeast(0))
        val right = (clamped.rightFrac * safeW).roundToInt().coerceIn((left + 1).coerceAtMost(safeW), safeW)
        val bottom = (clamped.bottomFrac * safeH).roundToInt().coerceIn((top + 1).coerceAtMost(safeH), safeH)
        return PixelCropRect(
            left = left,
            top = top,
            width = (right - left).coerceAtLeast(1),
            height = (bottom - top).coerceAtLeast(1)
        )
    }

    fun isUniformPureBlackSample(pixels: IntArray): Boolean {
        if (pixels.isEmpty()) return false
        for (px in pixels) {
            if ((px and 0x00FFFFFF) != 0) return false
        }
        return true
    }

    fun isBitmapPureBlack(bitmap: Bitmap): Boolean {
        if (bitmap.width <= 0 || bitmap.height <= 0) return false
        val grid = 12
        val samples = IntArray(grid * grid)
        var idx = 0
        for (gy in 0 until grid) {
            val y = ((gy + 0.5f) / grid * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
            for (gx in 0 until grid) {
                val x = ((gx + 0.5f) / grid * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                samples[idx++] = bitmap.getPixel(x, y)
            }
        }
        return isUniformPureBlackSample(samples)
    }

    fun cropBitmap(bitmap: Bitmap, cropRegion: ScreenRecordCropRegion): Bitmap {
        if (cropRegion.isFullScreen()) return bitmap
        val rect = computePixelCropRect(bitmap.width, bitmap.height, cropRegion)
        if (rect.left == 0 && rect.top == 0 && rect.width == bitmap.width && rect.height == bitmap.height) {
            return bitmap
        }
        return runCatching {
            val cropped = Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.width, rect.height)
            if (cropped !== bitmap) {
                bitmap.recycle()
            }
            cropped
        }.getOrDefault(bitmap)
    }

    fun captureScreen(
        context: Context,
        cropRegion: ScreenRecordCropRegion = ScreenRecordCropRegion.FULL_SCREEN,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        val clamped = cropRegion.clamped()
        val acc = ActionBubbleAccessibilityService.instance
        if (acc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            scope.launch {
                // Allow edge panel or area selector overlay to disappear cleanly before capturing
                delay(260L)
                when (val outcome = acc.captureScreenBitmap()) {
                    is ScreenBitmapOutcome.Success -> {
                        val finalBitmap = withContext(Dispatchers.Default) {
                            cropBitmap(outcome.bitmap, clamped)
                        }
                        if (isBitmapPureBlack(finalBitmap)) {
                            finalBitmap.recycle()
                            showToast(appCtx, "Blocked by app security (Android FLAG_SECURE)")
                            onComplete?.invoke(false)
                        } else {
                            val ok = saveCapturedBitmap(
                                context = appCtx,
                                bitmap = finalBitmap,
                                isAreaShot = !clamped.isFullScreen()
                            )
                            onComplete?.invoke(ok)
                        }
                    }
                    ScreenBitmapOutcome.BlockedSecureWindow -> {
                        showToast(appCtx, "This app blocks screenshots (Android FLAG_SECURE)")
                        onComplete?.invoke(false)
                    }
                    ScreenBitmapOutcome.Unavailable -> {
                        ScreenRecordPermissionActivity.launchScreenshot(appCtx, clamped)
                        onComplete?.invoke(false)
                    }
                }
            }
        } else {
            ScreenRecordPermissionActivity.launchScreenshot(appCtx, clamped)
            onComplete?.invoke(false)
        }
    }

    suspend fun saveCapturedBitmap(
        context: Context,
        bitmap: Bitmap,
        isAreaShot: Boolean
    ): Boolean {
        val appCtx = context.applicationContext
        val prefix = if (isAreaShot) "area_shot" else "quick_shot"
        return try {
            val savedGallery = OfflineMediaHelper.saveBitmapToGallery(appCtx, bitmap, prefix)
            val savedVisual = OfflineMediaHelper.saveBitmapAsVisualMemory(appCtx, bitmap, prefix)
            if (savedVisual != null) {
                val now = System.currentTimeMillis()
                val titlePrefix = if (isAreaShot) "Area Shot" else "Screenshot"
                val entity = VisualMemoryEntity(
                    title = "$titlePrefix ${OfflineMediaHelper.formatDateTime(now)}",
                    notes = if (isAreaShot) "Captured via Area Shot" else "Captured via Quick Shot",
                    filePath = savedVisual.filePath,
                    tagsCsv = if (isAreaShot) "screenshot,area-shot" else "screenshot,quick-shot",
                    category = "Screenshot",
                    dominantHexesCsv = savedVisual.dominantHexes.joinToString(","),
                    colorFamily = savedVisual.colorFamily,
                    widthPx = savedVisual.widthPx,
                    heightPx = savedVisual.heightPx,
                    fileSizeBytes = savedVisual.fileSizeBytes,
                    extractedText = savedVisual.extractedText
                )
                withContext(Dispatchers.IO) {
                    AppDatabase.getInstance(appCtx).visualMemoryDao().insert(entity)
                }
                val dest = if (savedGallery) "Visual Memory & Gallery" else "Visual Memory"
                val ocrHint = if (savedVisual.extractedText.isNotBlank()) " + OCR" else ""
                showToast(appCtx, "$titlePrefix saved to $dest$ocrHint")
                true
            } else {
                showToast(appCtx, "Could not save screenshot")
                false
            }
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    fun showToast(context: Context, msg: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
