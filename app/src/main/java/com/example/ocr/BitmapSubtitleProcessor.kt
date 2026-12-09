package com.example.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.Image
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

    /**
     * Extracts ONLY the user-selected ROI directly from a decoded YUV_420_888 Image
     * without allocating or converting the full-resolution video frame, then rotates
     * only the small cropped bitmap if the video carries rotation metadata.
     */
    fun extractRoiBitmapFromYuvImage(
        image: Image,
        displayRoi: SubtitleRoi,
        rotationDegrees: Int
    ): Bitmap {
        val active = image.cropRect
        val codedW = active.width().coerceAtLeast(2)
        val codedH = active.height().coerceAtLeast(2)
        val unrotatedRoi = mapDisplayRoiToCoded(displayRoi.normalized(), rotationDegrees)
        val pxRect = unrotatedRoi.toPixelRect(codedW, codedH)

        val cropW = pxRect.width().coerceAtLeast(2)
        val cropH = pxRect.height().coerceAtLeast(2)
        val startX = active.left + pxRect.left
        val startY = active.top + pxRect.top

        val planes = image.planes
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uvRowStride = uPlane.rowStride
        val uvPixelStride = uPlane.pixelStride

        val argb = IntArray(cropW * cropH)
        var outIdx = 0

        for (row in 0 until cropH) {
            val imgY = startY + row
            val yRowOffset = imgY * yRowStride
            val uvRowOffset = (imgY shr 1) * uvRowStride

            for (col in 0 until cropW) {
                val imgX = startX + col
                val yIdx = yRowOffset + imgX * yPixelStride
                val uvIdx = uvRowOffset + (imgX shr 1) * uvPixelStride

                val yVal = (yBuf.get(yIdx).toInt() and 0xFF) - 16
                val uVal = (uBuf.get(uvIdx).toInt() and 0xFF) - 128
                val vVal = (vBuf.get(uvIdx).toInt() and 0xFF) - 128

                val y1192 = if (yVal > 0) 1192 * yVal else 0
                var r = (y1192 + 1634 * vVal) shr 10
                var g = (y1192 - 833 * vVal - 400 * uVal) shr 10
                var b = (y1192 + 2066 * uVal) shr 10

                if (r < 0) r = 0 else if (r > 255) r = 255
                if (g < 0) g = 0 else if (g > 255) g = 255
                if (b < 0) b = 0 else if (b > 255) b = 255

                argb[outIdx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val rawCropped = Bitmap.createBitmap(argb, cropW, cropH, Bitmap.Config.ARGB_8888)
        if (rotationDegrees == 0) {
            return rawCropped
        }

        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        val rotated = Bitmap.createBitmap(rawCropped, 0, 0, cropW, cropH, matrix, false)
        if (rotated !== rawCropped) {
            rawCropped.recycle()
        }
        return rotated
    }

    fun mapDisplayRoiToCoded(roi: SubtitleRoi, rotationDegrees: Int): SubtitleRoi {
        return when (((rotationDegrees % 360) + 360) % 360) {
            90 -> SubtitleRoi(
                left = roi.top,
                top = 1f - roi.right,
                right = roi.bottom,
                bottom = 1f - roi.left
            )
            180 -> SubtitleRoi(
                left = 1f - roi.right,
                top = 1f - roi.bottom,
                right = 1f - roi.left,
                bottom = 1f - roi.top
            )
            270 -> SubtitleRoi(
                left = 1f - roi.bottom,
                top = roi.left,
                right = 1f - roi.top,
                bottom = roi.right
            )
            else -> roi
        }.normalized()
    }

    /**
     * Upscales small subtitle crops (minHeight >= 220px) and pads a 16px dark border
     * so characters near ROI edges segment cleanly without turning borders into | or !.
     */
    fun prepareNaturalOcrBitmap(
        cropped: Bitmap,
        minHeightPx: Int = 220,
        maxWidthPx: Int = 1440,
        padPx: Int = 16
    ): Bitmap {
        val w = cropped.width.coerceAtLeast(1)
        val h = cropped.height.coerceAtLeast(1)

        var scale = 1f
        if (h < minHeightPx) {
            scale = minHeightPx.toFloat() / h.toFloat()
        }
        if (w * scale > maxWidthPx) {
            scale = maxWidthPx.toFloat() / w.toFloat()
        }

        val targetW = (w * scale).roundToInt().coerceAtLeast(1)
        val targetH = (h * scale).roundToInt().coerceAtLeast(1)

        val scaled = if (abs(scale - 1f) < 0.05f) {
            cropped
        } else {
            Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
        }

        val out = Bitmap.createBitmap(
            scaled.width + padPx * 2,
            scaled.height + padPx * 2,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(scaled, padPx.toFloat(), padPx.toFloat(), null)

        if (scaled !== cropped && !scaled.isRecycled) {
            scaled.recycle()
        }
        return out
    }

    /**
     * Secondary contrast-boosted pass used when bright white/yellow subtitles sit over
     * noisy backgrounds. Uses gentler 1.32f contrast so thin Chinese strokes don't break into ! or ;.
     */
    fun enhanceContrastForSubtitles(source: Bitmap): Bitmap {
        val width = source.width.coerceAtLeast(1)
        val height = source.height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrast = 1.32f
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
