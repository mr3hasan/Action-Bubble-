package com.example.data.local

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class ImportedImageResult(
    val filePath: String,
    val widthPx: Int,
    val heightPx: Int,
    val fileSizeBytes: Long,
    val dominantHexes: List<String>,
    val colorFamily: String,
    val extractedText: String = ""
)

object OfflineMediaHelper {

    suspend fun importImageFromUri(context: Context, uri: Uri): ImportedImageResult? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.filesDir, "visual_memory").apply { mkdirs() }
                val fileName = "vm_${System.currentTimeMillis()}.png"
                val outFile = File(dir, fileName)

                val originalBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: return@withContext null

                // Downscale softly if huge so local storage stays fast & crisp
                val maxDim = 1920
                val scale = min(
                    1f,
                    maxDim.toFloat() / maxOf(originalBitmap.width, originalBitmap.height).coerceAtLeast(1)
                )
                val targetBitmap = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        originalBitmap,
                        (originalBitmap.width * scale).toInt().coerceAtLeast(1),
                        (originalBitmap.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    originalBitmap
                }

                FileOutputStream(outFile).use { fos ->
                    targetBitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
                }

                val palette = extractDominantHexes(targetBitmap)
                val family = classifyColorFamily(palette.firstOrNull() ?: "#00E5C3")
                val ocrText = extractTextFromBitmap(targetBitmap)

                if (targetBitmap !== originalBitmap) originalBitmap.recycle()
                val w = targetBitmap.width
                val h = targetBitmap.height
                targetBitmap.recycle()

                ImportedImageResult(
                    filePath = outFile.absolutePath,
                    widthPx = w,
                    heightPx = h,
                    fileSizeBytes = outFile.length(),
                    dominantHexes = palette,
                    colorFamily = family,
                    extractedText = ocrText
                )
            }.getOrNull()
        }

    suspend fun saveBitmapAsVisualMemory(
        context: Context,
        bitmap: Bitmap,
        prefix: String = "sketch"
    ): ImportedImageResult? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "visual_memory").apply { mkdirs() }
            val outFile = File(dir, "${prefix}_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            val palette = extractDominantHexes(bitmap)
            val family = classifyColorFamily(palette.firstOrNull() ?: "#00E5C3")
            val ocrText = extractTextFromBitmap(bitmap)
            ImportedImageResult(
                filePath = outFile.absolutePath,
                widthPx = bitmap.width,
                heightPx = bitmap.height,
                fileSizeBytes = outFile.length(),
                dominantHexes = palette,
                colorFamily = family,
                extractedText = ocrText
            )
        }.getOrNull()
    }

    suspend fun extractTextFromFile(filePath: String): String = withContext(Dispatchers.IO) {
        val bmp = BitmapFactory.decodeFile(filePath) ?: return@withContext ""
        try {
            extractTextFromBitmap(bmp)
        } finally {
            bmp.recycle()
        }
    }

    suspend fun extractTextFromBitmap(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        runCatching {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    recognizer.close()
                    if (cont.isActive) {
                        cont.resume(visionText.text.trim())
                    }
                }
                .addOnFailureListener {
                    recognizer.close()
                    if (cont.isActive) {
                        cont.resume("")
                    }
                }
        }.onFailure {
            if (cont.isActive) cont.resume("")
        }
    }

    suspend fun exportPatternToPng(
        context: Context,
        preset: PatternPresetEntity,
        sizePx: Int = 1080
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val bgColor = parseHexSafe(preset.backgroundHex, AndroidColor.parseColor("#0D1017"))
            val primaryColor = parseHexSafe(preset.primaryHex, AndroidColor.parseColor("#00E5C3"))
            val secondaryColor = parseHexSafe(preset.secondaryHex, AndroidColor.parseColor("#7C6BFF"))

            canvas.drawColor(bgColor)

            canvas.save()
            canvas.rotate(preset.rotationDeg, sizePx / 2f, sizePx / 2f)

            val count = preset.density.toInt().coerceIn(3, 18)
            val cell = sizePx.toFloat() / count
            val strokePx = preset.strokeWidthDp * 3.2f
            val cornerPx = preset.cornerRadiusDp * 2.5f

            val paintPrimary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primaryColor
                style = Paint.Style.STROKE
                strokeWidth = strokePx
            }
            val paintSecondary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = secondaryColor
                style = Paint.Style.STROKE
                strokeWidth = strokePx * 0.85f
            }
            val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primaryColor
                alpha = 90
                style = Paint.Style.FILL
            }

            when (preset.patternType) {
                "GRID" -> {
                    for (r in -1..count + 1) {
                        for (c in -1..count + 1) {
                            val left = c * cell + cell * 0.14f
                            val top = r * cell + cell * 0.14f
                            val right = (c + 1) * cell - cell * 0.14f
                            val bottom = (r + 1) * cell - cell * 0.14f
                            val rect = RectF(left, top, right, bottom)
                            if ((r + c) % 2 == 0) {
                                canvas.drawRoundRect(rect, cornerPx, cornerPx, paintPrimary)
                            } else {
                                canvas.drawRoundRect(rect, cornerPx, cornerPx, paintSecondary)
                            }
                        }
                    }
                }
                "DIAMOND" -> {
                    for (r in -1..count + 1) {
                        for (c in -1..count + 1) {
                            val cx = (c + 0.5f) * cell
                            val cy = (r + 0.5f) * cell
                            val half = cell * 0.38f
                            val path = Path().apply {
                                moveTo(cx, cy - half)
                                lineTo(cx + half, cy)
                                lineTo(cx, cy + half)
                                lineTo(cx - half, cy)
                                close()
                            }
                            if ((r + c) % 2 == 0) {
                                canvas.drawPath(path, paintFill)
                                canvas.drawPath(path, paintPrimary)
                            } else {
                                canvas.drawPath(path, paintSecondary)
                            }
                        }
                    }
                }
                "WAVES" -> {
                    for (r in 0..count + 2) {
                        val baseY = r * cell
                        val path = Path()
                        var x = -cell
                        var first = true
                        while (x <= sizePx + cell) {
                            val y = baseY + sin((x / sizePx) * Math.PI * count) .toFloat() * (cell * 0.35f)
                            if (first) {
                                path.moveTo(x, y)
                                first = false
                            } else {
                                path.lineTo(x, y)
                            }
                            x += 12f
                        }
                        canvas.drawPath(path, if (r % 2 == 0) paintPrimary else paintSecondary)
                    }
                }
                "HEX_DOTS" -> {
                    for (r in -1..count + 1) {
                        for (c in -1..count + 1) {
                            val offsetX = if (r % 2 == 0) 0f else cell * 0.5f
                            val cx = c * cell + offsetX
                            val cy = r * cell
                            canvas.drawCircle(cx, cy, cell * 0.22f, paintFill)
                            canvas.drawCircle(cx, cy, cell * 0.34f, if ((r + c) % 2 == 0) paintPrimary else paintSecondary)
                        }
                    }
                }
                "MANDALA" -> {
                    val cx = sizePx / 2f
                    val cy = sizePx / 2f
                    val rings = count.coerceAtLeast(4)
                    val maxR = sizePx * 0.46f
                    for (ring in 1..rings) {
                        val radius = (ring.toFloat() / rings) * maxR
                        canvas.drawCircle(cx, cy, radius, if (ring % 2 == 0) paintPrimary else paintSecondary)
                        val petals = ring * 6
                        for (p in 0 until petals) {
                            val angle = (2.0 * Math.PI * p) / petals
                            val px = cx + cos(angle).toFloat() * radius
                            val py = cy + sin(angle).toFloat() * radius
                            canvas.drawCircle(px, py, (maxR / rings) * 0.28f, paintFill)
                        }
                    }
                }
                else -> { // STRIPES
                    for (i in -count..count * 2) {
                        val x = i * cell
                        canvas.drawLine(x, -sizePx.toFloat(), x + sizePx * 0.5f, sizePx * 2f, if (i % 2 == 0) paintPrimary else paintSecondary)
                    }
                }
            }
            canvas.restore()

            val dir = File(context.filesDir, "exported_patterns").apply { mkdirs() }
            val safeName = preset.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_')
            val file = File(dir, "pattern_${safeName.ifBlank { "art" }}_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            bitmap.recycle()
            file.absolutePath
        }.getOrNull()
    }

    fun extractDominantHexes(bitmap: Bitmap): List<String> {
        val scaled = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
        val buckets = mutableMapOf<Int, Int>()
        for (y in 0 until scaled.height) {
            for (x in 0 until scaled.width) {
                val pixel = scaled.getPixel(x, y)
                if (AndroidColor.alpha(pixel) < 128) continue
                // Quantize to 32-step buckets so similar shades group cleanly
                val r = (AndroidColor.red(pixel) / 32) * 32 + 16
                val g = (AndroidColor.green(pixel) / 32) * 32 + 16
                val b = (AndroidColor.blue(pixel) / 32) * 32 + 16
                val qColor = AndroidColor.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
                buckets[qColor] = (buckets[qColor] ?: 0) + 1
            }
        }
        if (scaled !== bitmap) scaled.recycle()

        val sorted = buckets.entries.sortedByDescending { it.value }.take(5).map { entry ->
            String.format("#%06X", 0xFFFFFF and entry.key)
        }
        return sorted.ifEmpty { listOf("#00E5C3", "#151A24") }
    }

    fun classifyColorFamily(hex: String): String {
        val color = parseHexSafe(hex, AndroidColor.CYAN)
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(color, hsv)
        val hue = hsv[0]
        val sat = hsv[1]
        val v = hsv[2]
        if (sat < 0.16f) {
            return if (v < 0.35f) "Dark" else "Light"
        }
        return when {
            hue < 18f || hue >= 340f -> "Red"
            hue < 45f -> "Orange"
            hue < 75f -> "Yellow"
            hue < 160f -> "Green"
            hue < 200f -> "Cyan"
            hue < 255f -> "Blue"
            else -> "Purple"
        }
    }

    fun parseHexSafe(hex: String, fallback: Int): Int =
        runCatching { AndroidColor.parseColor(hex) }.getOrDefault(fallback)

    data class GeneratedPdfResult(
        val filePath: String,
        val pageCount: Int,
        val fileSizeBytes: Long
    )

    suspend fun generatePdfFromImages(
        context: Context,
        title: String,
        imageInputs: List<Any>, // String filePath or Uri
        qualityPercent: Int,
        withMargin: Boolean
    ): GeneratedPdfResult? = withContext(Dispatchers.IO) {
        if (imageInputs.isEmpty()) return@withContext null
        val pdfDocument = PdfDocument()
        var pagesAdded = 0
        try {
            val pageW = 1240
            val pageH = 1754
            val margin = if (withMargin) 48f else 0f

            imageInputs.forEachIndexed { index, source ->
                val rawBmp = when (source) {
                    is String -> BitmapFactory.decodeFile(source)
                    is Uri -> context.contentResolver.openInputStream(source)?.use {
                        BitmapFactory.decodeStream(it)
                    }
                    else -> null
                } ?: return@forEachIndexed

                // Compress/downscale proportionally to control PDF footprint
                val maxSide = if (qualityPercent >= 85) 1600 else if (qualityPercent >= 65) 1240 else 900
                val scaleDown = min(1f, maxSide.toFloat() / maxOf(rawBmp.width, rawBmp.height).coerceAtLeast(1))
                val scaledBmp = if (scaleDown < 1f) {
                    Bitmap.createScaledBitmap(
                        rawBmp,
                        (rawBmp.width * scaleDown).toInt().coerceAtLeast(1),
                        (rawBmp.height * scaleDown).toInt().coerceAtLeast(1),
                        true
                    )
                } else rawBmp

                val baos = ByteArrayOutputStream()
                scaledBmp.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(35, 95), baos)
                val compressedBytes = baos.toByteArray()
                val pageBmp = BitmapFactory.decodeByteArray(compressedBytes, 0, compressedBytes.size)

                if (scaledBmp !== rawBmp) scaledBmp.recycle()
                rawBmp.recycle()

                if (pageBmp != null) {
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                    val page = pdfDocument.startPage(pageInfo)
                    val canvas = page.canvas
                    canvas.drawColor(AndroidColor.WHITE)

                    val availW = pageW - margin * 2f
                    val availH = pageH - margin * 2f
                    val fitScale = min(availW / pageBmp.width.coerceAtLeast(1), availH / pageBmp.height.coerceAtLeast(1))
                    val drawW = pageBmp.width * fitScale
                    val drawH = pageBmp.height * fitScale
                    val left = (pageW - drawW) / 2f
                    val top = (pageH - drawH) / 2f

                    canvas.drawBitmap(pageBmp, null, RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
                    pdfDocument.finishPage(page)
                    pageBmp.recycle()
                    pagesAdded++
                }
            }

            if (pagesAdded == 0) return@withContext null

            val dir = File(context.filesDir, "exported_pdfs").apply { mkdirs() }
            val safeName = title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "document" }
            val outFile = File(dir, "${safeName}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { fos ->
                pdfDocument.writeTo(fos)
            }
            GeneratedPdfResult(
                filePath = outFile.absolutePath,
                pageCount = pagesAdded,
                fileSizeBytes = outFile.length()
            )
        } catch (_: Exception) {
            null
        } finally {
            pdfDocument.close()
        }
    }

    fun openFileWithViewer(context: Context, filePath: String, mimeType: String): Boolean {
        val file = File(filePath)
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Open with"))
            true
        }.getOrDefault(false)
    }

    fun shareFile(context: Context, filePath: String, mimeType: String, chooserTitle: String) {
        val file = File(filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val min = totalSec / 60
        val sec = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", min, sec)
    }

    fun formatDateTime(millis: Long): String {
        val sdf = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        return sdf.format(Date(millis))
    }
}
