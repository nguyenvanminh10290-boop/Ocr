package com.example.model

import android.graphics.Rect
import kotlin.math.roundToInt

/**
 * Normalized Region of Interest (0f..1f) overlaid on the video preview for hardcoded subtitles.
 */
data class SubtitleRoi(
    val left: Float = 0.08f,
    val top: Float = 0.77f,
    val right: Float = 0.92f,
    val bottom: Float = 0.95f
) {
    val widthFraction: Float get() = (right - left).coerceIn(0.05f, 1f)
    val heightFraction: Float get() = (bottom - top).coerceIn(0.04f, 1f)

    fun normalized(): SubtitleRoi {
        val minWidth = 0.12f
        val minHeight = 0.06f
        val clampedLeft = left.coerceIn(0f, 1f - minWidth)
        val clampedTop = top.coerceIn(0f, 1f - minHeight)
        val clampedRight = right.coerceIn(clampedLeft + minWidth, 1f)
        val clampedBottom = bottom.coerceIn(clampedTop + minHeight, 1f)
        return SubtitleRoi(clampedLeft, clampedTop, clampedRight, clampedBottom)
    }

    fun toPixelRect(imageWidth: Int, imageHeight: Int): Rect {
        val safe = normalized()
        val pxLeft = (safe.left * imageWidth).roundToInt().coerceIn(0, (imageWidth - 2).coerceAtLeast(0))
        val pxTop = (safe.top * imageHeight).roundToInt().coerceIn(0, (imageHeight - 2).coerceAtLeast(0))
        val pxRight = (safe.right * imageWidth).roundToInt().coerceIn(pxLeft + 1, imageWidth)
        val pxBottom = (safe.bottom * imageHeight).roundToInt().coerceIn(pxTop + 1, imageHeight)
        return Rect(pxLeft, pxTop, pxRight, pxBottom)
    }

    companion object {
        val BottomStandard = SubtitleRoi(left = 0.08f, top = 0.77f, right = 0.92f, bottom = 0.95f)
        val BottomLow = SubtitleRoi(left = 0.06f, top = 0.84f, right = 0.94f, bottom = 0.98f)
        val TopCaption = SubtitleRoi(left = 0.08f, top = 0.04f, right = 0.92f, bottom = 0.22f)
        val FullFrame = SubtitleRoi(left = 0.0f, top = 0.0f, right = 1.0f, bottom = 1.0f)
    }
}
