package com.example.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

import android.graphics.Typeface

object EdgeGlyphHelper {
    fun monogramForLabel(label: String): String {
        val tokens = label
            .trim()
            .split(Regex("[\\s+/\\-_]+"))
            .map { tok -> tok.filter { it.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return "••"
        return if (tokens.size >= 2) {
            "${tokens[0].first().uppercaseChar()}${tokens[1].first().uppercaseChar()}"
        } else {
            tokens[0].take(2).uppercase()
        }
    }

    fun drawMonogramTileBitmap(
        monogram: String,
        badgeKind: String,
        sizePx: Int,
        tintColor: Int
    ): Bitmap {
        val safeSize = sizePx.coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = safeSize.toFloat()

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            textAlign = Paint.Align.CENTER
            textSize = s * 0.44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val fm = textPaint.fontMetrics
        val baseline = s * 0.48f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(monogram.take(2), s * 0.48f, baseline, textPaint)

        // Small micro corner mark in bottom-right to distinguish Split / Float / Clip
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            style = Paint.Style.STROKE
            strokeWidth = (s * 0.06f).coerceAtLeast(1.5f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            alpha = 205
        }
        when (badgeKind) {
            "SPLIT" -> {
                canvas.drawRect(RectF(s * 0.72f, s * 0.70f, s * 0.94f, s * 0.80f), badgePaint)
                canvas.drawRect(RectF(s * 0.72f, s * 0.84f, s * 0.94f, s * 0.94f), badgePaint)
            }
            "FLOAT" -> {
                canvas.drawRect(RectF(s * 0.70f, s * 0.72f, s * 0.94f, s * 0.94f), badgePaint)
            }
            "CLIP" -> {
                canvas.drawLine(s * 0.72f, s * 0.78f, s * 0.92f, s * 0.78f, badgePaint)
                canvas.drawLine(s * 0.72f, s * 0.90f, s * 0.88f, s * 0.90f, badgePaint)
            }
        }
        return bmp
    }

    fun drawGlyphBitmap(key: String, sizePx: Int, tintColor: Int): Bitmap {
        val safeSize = sizePx.coerceAtLeast(24)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = safeSize.toFloat()
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            style = Paint.Style.STROKE
            strokeWidth = (s * 0.095f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            style = Paint.Style.FILL
        }

        when (key) {
            "SCREENSHOT" -> {
                canvas.drawRoundRect(RectF(s * 0.16f, s * 0.28f, s * 0.84f, s * 0.78f), s * 0.12f, s * 0.12f, stroke)
                canvas.drawLine(s * 0.34f, s * 0.28f, s * 0.40f, s * 0.18f, stroke)
                canvas.drawLine(s * 0.40f, s * 0.18f, s * 0.60f, s * 0.18f, stroke)
                canvas.drawLine(s * 0.60f, s * 0.18f, s * 0.66f, s * 0.28f, stroke)
                canvas.drawCircle(s * 0.50f, s * 0.53f, s * 0.14f, stroke)
            }
            "AREA_SHOT" -> {
                canvas.drawLine(s * 0.18f, s * 0.34f, s * 0.18f, s * 0.18f, stroke)
                canvas.drawLine(s * 0.18f, s * 0.18f, s * 0.34f, s * 0.18f, stroke)
                canvas.drawLine(s * 0.66f, s * 0.18f, s * 0.82f, s * 0.18f, stroke)
                canvas.drawLine(s * 0.82f, s * 0.18f, s * 0.82f, s * 0.34f, stroke)
                canvas.drawLine(s * 0.18f, s * 0.66f, s * 0.18f, s * 0.82f, stroke)
                canvas.drawLine(s * 0.18f, s * 0.82f, s * 0.34f, s * 0.82f, stroke)
                canvas.drawLine(s * 0.66f, s * 0.82f, s * 0.82f, s * 0.82f, stroke)
                canvas.drawLine(s * 0.82f, s * 0.66f, s * 0.82f, s * 0.82f, stroke)
                canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.12f, fill)
            }
            "SCREEN_RECORD" -> {
                canvas.drawRoundRect(RectF(s * 0.14f, s * 0.24f, s * 0.86f, s * 0.76f), s * 0.12f, s * 0.12f, stroke)
                canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.14f, fill)
            }
            "VOICE_MEMO" -> {
                canvas.drawRoundRect(RectF(s * 0.38f, s * 0.16f, s * 0.62f, s * 0.56f), s * 0.12f, s * 0.12f, stroke)
                canvas.drawArc(RectF(s * 0.26f, s * 0.34f, s * 0.74f, s * 0.68f), 0f, 180f, false, stroke)
                canvas.drawLine(s * 0.50f, s * 0.68f, s * 0.50f, s * 0.84f, stroke)
                canvas.drawLine(s * 0.36f, s * 0.84f, s * 0.64f, s * 0.84f, stroke)
            }
            "SCREEN_SPLIT" -> {
                canvas.drawRoundRect(RectF(s * 0.18f, s * 0.18f, s * 0.82f, s * 0.46f), s * 0.08f, s * 0.08f, stroke)
                canvas.drawRoundRect(RectF(s * 0.18f, s * 0.54f, s * 0.82f, s * 0.82f), s * 0.08f, s * 0.08f, stroke)
            }
            "CLIPBOARD" -> {
                canvas.drawRoundRect(RectF(s * 0.24f, s * 0.24f, s * 0.76f, s * 0.84f), s * 0.10f, s * 0.10f, stroke)
                canvas.drawRoundRect(RectF(s * 0.38f, s * 0.14f, s * 0.62f, s * 0.28f), s * 0.05f, s * 0.05f, fill)
                canvas.drawLine(s * 0.36f, s * 0.46f, s * 0.64f, s * 0.46f, stroke)
                canvas.drawLine(s * 0.36f, s * 0.62f, s * 0.58f, s * 0.62f, stroke)
            }
            "IMAGE_PDF" -> {
                canvas.drawRoundRect(RectF(s * 0.22f, s * 0.16f, s * 0.78f, s * 0.84f), s * 0.10f, s * 0.10f, stroke)
                canvas.drawLine(s * 0.35f, s * 0.44f, s * 0.65f, s * 0.44f, stroke)
                canvas.drawLine(s * 0.35f, s * 0.58f, s * 0.65f, s * 0.58f, stroke)
                canvas.drawLine(s * 0.35f, s * 0.72f, s * 0.52f, s * 0.72f, stroke)
            }
            "MEASURE_MATE" -> {
                canvas.drawRoundRect(RectF(s * 0.14f, s * 0.34f, s * 0.86f, s * 0.66f), s * 0.08f, s * 0.08f, stroke)
                canvas.drawLine(s * 0.32f, s * 0.34f, s * 0.32f, s * 0.48f, stroke)
                canvas.drawLine(s * 0.50f, s * 0.34f, s * 0.50f, s * 0.52f, stroke)
                canvas.drawLine(s * 0.68f, s * 0.34f, s * 0.68f, s * 0.48f, stroke)
            }
            "QUICK_NOTE" -> {
                canvas.drawLine(s * 0.22f, s * 0.30f, s * 0.72f, s * 0.30f, stroke)
                canvas.drawLine(s * 0.22f, s * 0.50f, s * 0.64f, s * 0.50f, stroke)
                canvas.drawLine(s * 0.22f, s * 0.70f, s * 0.48f, s * 0.70f, stroke)
                canvas.drawLine(s * 0.58f, s * 0.78f, s * 0.82f, s * 0.52f, stroke)
            }
            "PATTERN_LAB" -> {
                canvas.drawRoundRect(RectF(s * 0.18f, s * 0.18f, s * 0.45f, s * 0.45f), s * 0.06f, s * 0.06f, stroke)
                canvas.drawRoundRect(RectF(s * 0.55f, s * 0.18f, s * 0.82f, s * 0.45f), s * 0.06f, s * 0.06f, fill)
                canvas.drawRoundRect(RectF(s * 0.18f, s * 0.55f, s * 0.45f, s * 0.82f), s * 0.06f, s * 0.06f, fill)
                canvas.drawRoundRect(RectF(s * 0.55f, s * 0.55f, s * 0.82f, s * 0.82f), s * 0.06f, s * 0.06f, stroke)
            }
            "ROUTINE" -> {
                canvas.drawLine(s * 0.24f, s * 0.76f, s * 0.24f, s * 0.52f, stroke)
                canvas.drawLine(s * 0.50f, s * 0.76f, s * 0.50f, s * 0.26f, stroke)
                canvas.drawLine(s * 0.76f, s * 0.76f, s * 0.76f, s * 0.40f, stroke)
            }
            "ASSETS" -> {
                val p = Path().apply {
                    moveTo(s * 0.16f, s * 0.30f)
                    lineTo(s * 0.40f, s * 0.30f)
                    lineTo(s * 0.48f, s * 0.38f)
                    lineTo(s * 0.84f, s * 0.38f)
                    lineTo(s * 0.84f, s * 0.78f)
                    lineTo(s * 0.16f, s * 0.78f)
                    close()
                }
                canvas.drawPath(p, stroke)
            }
            "WORKFLOW" -> {
                val p = Path().apply {
                    moveTo(s * 0.56f, s * 0.14f)
                    lineTo(s * 0.26f, s * 0.54f)
                    lineTo(s * 0.50f, s * 0.54f)
                    lineTo(s * 0.42f, s * 0.86f)
                    lineTo(s * 0.74f, s * 0.44f)
                    lineTo(s * 0.50f, s * 0.44f)
                    close()
                }
                canvas.drawPath(p, fill)
            }
            "CAPSULE" -> {
                canvas.drawLine(s * 0.28f, s * 0.18f, s * 0.72f, s * 0.18f, stroke)
                canvas.drawLine(s * 0.28f, s * 0.82f, s * 0.72f, s * 0.82f, stroke)
                canvas.drawLine(s * 0.32f, s * 0.18f, s * 0.68f, s * 0.82f, stroke)
                canvas.drawLine(s * 0.68f, s * 0.18f, s * 0.32f, s * 0.82f, stroke)
            }
            "COLOR_LAB" -> {
                canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.32f, stroke)
                canvas.drawCircle(s * 0.40f, s * 0.42f, s * 0.07f, fill)
                canvas.drawCircle(s * 0.60f, s * 0.44f, s * 0.07f, fill)
                canvas.drawCircle(s * 0.44f, s * 0.62f, s * 0.07f, fill)
            }
            "MINI_PAD" -> {
                canvas.drawRoundRect(RectF(s * 0.18f, s * 0.20f, s * 0.82f, s * 0.80f), s * 0.12f, s * 0.12f, stroke)
                canvas.drawRoundRect(RectF(s * 0.44f, s * 0.46f, s * 0.74f, s * 0.72f), s * 0.06f, s * 0.06f, fill)
            }
            "FLOAT_APP" -> {
                canvas.drawRoundRect(RectF(s * 0.16f, s * 0.22f, s * 0.84f, s * 0.78f), s * 0.10f, s * 0.10f, stroke)
                canvas.drawRoundRect(RectF(s * 0.48f, s * 0.44f, s * 0.78f, s * 0.70f), s * 0.06f, s * 0.06f, fill)
            }
            "CLOSE_SPLIT" -> {
                canvas.drawRoundRect(RectF(s * 0.16f, s * 0.18f, s * 0.84f, s * 0.82f), s * 0.12f, s * 0.12f, stroke)
                canvas.drawLine(s * 0.36f, s * 0.36f, s * 0.64f, s * 0.64f, stroke)
                canvas.drawLine(s * 0.64f, s * 0.36f, s * 0.36f, s * 0.64f, stroke)
            }
            else -> {
                canvas.drawCircle(s * 0.36f, s * 0.38f, s * 0.12f, fill)
                canvas.drawCircle(s * 0.66f, s * 0.52f, s * 0.14f, stroke)
                canvas.drawCircle(s * 0.42f, s * 0.70f, s * 0.10f, fill)
            }
        }
        return bmp
    }
}
