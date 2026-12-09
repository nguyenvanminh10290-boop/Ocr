package com.example.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.example.model.SubtitleRoi
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

object BitmapSubtitleProcessor {

    fun cropToRoi(source: Bitmap, roi: SubtitleRoi): Bitmap {
        val rect = roi.toPixelRect(source.width, source.height)
        return Bitmap.createBitmap(
            source,
            rect.left,
            rect.top,
            rect.width().coerceAtLeast(1),
            rect.height().coerceAtLeast(1)
        )
    }

    fun scaleForOcr(cropped: Bitmap, minHeightPx: Int = 180, maxWidthPx: Int = 1440): Bitmap {
        val w = cropped.width.coerceAtLeast(1)
        val h = cropped.height.coerceAtLeast(1)

        var scale = 1f
        if (h < minHeightPx) {
            scale = minHeightPx.toFloat() / h.toFloat()
        }
        if (w * scale > maxWidthPx) {
            scale = maxWidthPx.toFloat() / w.toFloat()
        }

        if (abs(scale - 1f) < 0.05f) {
            return cropped
        }

        val targetW = (w * scale).roundToInt().coerceAtLeast(1)
        val targetH = (h * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
    }

    /**
     * Boosts luminance contrast in native Skia C++ via ColorMatrix so white/yellow
     * hardcoded Chinese subtitles separate crisply from video backgrounds.
     */
    fun enhanceContrastForSubtitles(source: Bitmap): Bitmap {
        val width = source.width.coerceAtLeast(1)
        val height = source.height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrast = 1.48f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayMatrix.postConcat(contrastMatrix)

        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayMatrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    fun computeLumaSignature(bitmap: Bitmap): ByteArray {
        val sampleW = 32
        val sampleH = 8
        val tiny = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, false)
        val pixels = IntArray(sampleW * sampleH)
        tiny.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
        if (tiny !== bitmap) {
            tiny.recycle()
        }

        val out = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val px = pixels[i]
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val luma = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
            out[i] = luma.toByte()
        }
        return out
    }

    fun meanAbsoluteDiff(a: ByteArray, b: ByteArray): Float {
        if (a.size != b.size || a.isEmpty()) return 255f
        var sum = 0L
        for (i in a.indices) {
            val va = a[i].toInt() and 0xFF
            val vb = b[i].toInt() and 0xFF
            sum += abs(va - vb)
        }
        return sum.toFloat() / max(1, a.size)
    }
}
