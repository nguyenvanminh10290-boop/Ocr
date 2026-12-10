package com.example.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withTranslation
import kotlin.math.roundToInt

data class OverlayTextLayer(
    val text: String,
    val template: SubtitleStyleTemplate,
    val position: SubtitlePosition,
    val textColorOverrideArgb: Int? = null
)

/**
 * Renders styled CapCut-like subtitles and free-form custom text overlays onto a transparent
 * ARGB_8888 bitmap matching video frame dimensions for Media3 Transformer export.
 */
object SubtitleOverlayRenderer {

    fun renderFrameOverlay(
        width: Int,
        height: Int,
        text: String,
        template: SubtitleStyleTemplate,
        position: SubtitlePosition,
        typeface: Typeface,
        textColorOverrideArgb: Int? = null
    ): Bitmap {
        val layers = if (text.isBlank()) {
            emptyList()
        } else {
            listOf(
                OverlayTextLayer(
                    text = text,
                    template = template,
                    position = position,
                    textColorOverrideArgb = textColorOverrideArgb
                )
            )
        }
        return renderCompositeOverlay(width, height, layers, typeface)
    }

    fun renderCompositeOverlay(
        width: Int,
        height: Int,
        layers: List<OverlayTextLayer>,
        typeface: Typeface
    ): Bitmap {
        val safeW = width.coerceAtLeast(64)
        val safeH = height.coerceAtLeast(64)
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        if (layers.isEmpty()) return bitmap

        val canvas = Canvas(bitmap)
        for (layer in layers) {
            drawTextLayer(
                canvas = canvas,
                safeW = safeW,
                safeH = safeH,
                layer = layer,
                typeface = typeface
            )
        }
        return bitmap
    }

    private fun drawTextLayer(
        canvas: Canvas,
        safeW: Int,
        safeH: Int,
        layer: OverlayTextLayer,
        typeface: Typeface
    ) {
        val trimmed = layer.text.trim()
        if (trimmed.isEmpty()) return

        val template = layer.template
        val displayText = if (template.isUppercase) trimmed.uppercase() else trimmed
        val safePos = layer.position.normalized()
        val densityScale = (minOf(safeW, safeH) / 720f).coerceIn(0.6f, 3.0f)
        val fontSizePx = 34f * densityScale * safePos.scaleFactor

        val resolvedTypeface = resolveStyledTypeface(typeface, template.isBold, template.isItalic)
        val textColor = layer.textColorOverrideArgb ?: template.textColorArgb

        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = resolvedTypeface
            this.textSize = fontSizePx
            this.color = textColor
            if (Color.alpha(template.shadowColorArgb) > 0 && template.shadowRadiusDp > 0f) {
                setShadowLayer(
                    template.shadowRadiusDp * densityScale,
                    0f,
                    2f * densityScale,
                    template.shadowColorArgb
                )
            }
        }

        val strokePaint = if (Color.alpha(template.strokeColorArgb) > 0 && template.strokeWidthDp > 0f) {
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = resolvedTypeface
                this.textSize = fontSizePx
                this.color = template.strokeColorArgb
                this.style = Paint.Style.STROKE
                this.strokeJoin = Paint.Join.ROUND
                this.strokeMiter = 10f
                this.strokeWidth = template.strokeWidthDp * 1.8f * densityScale
            }
        } else {
            null
        }

        val maxLayoutWidth = (safeW * 0.86f).roundToInt().coerceAtLeast(48)
        val layoutAlign = when (safePos.align) {
            SubtitleAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
            SubtitleAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            SubtitleAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

        val fillLayout = StaticLayout.Builder.obtain(
            displayText, 0, displayText.length, fillPaint, maxLayoutWidth
        )
            .setAlignment(layoutAlign)
            .setIncludePad(false)
            .setLineSpacing(4f * densityScale, 1.08f)
            .build()

        var maxLineW = 0f
        for (i in 0 until fillLayout.lineCount) {
            maxLineW = maxOf(maxLineW, fillLayout.getLineWidth(i))
        }
        val contentW = maxLineW.coerceIn(1f, maxLayoutWidth.toFloat())
        val contentH = fillLayout.height.toFloat().coerceAtLeast(1f)

        val padX = if (Color.alpha(template.backgroundColorArgb) > 0) 18f * densityScale else 10f * densityScale
        val padY = if (Color.alpha(template.backgroundColorArgb) > 0) 10f * densityScale else 6f * densityScale

        val boxW = contentW + padX * 2f
        val boxH = contentH + padY * 2f

        val centerX = (safePos.xFraction * safeW).coerceIn(boxW / 2f + 8f, (safeW - boxW / 2f - 8f).coerceAtLeast(boxW / 2f))
        val centerY = (safePos.yFraction * safeH).coerceIn(boxH / 2f + 8f, (safeH - boxH / 2f - 8f).coerceAtLeast(boxH / 2f))

        val boxLeft = centerX - boxW / 2f
        val boxTop = centerY - boxH / 2f

        if (Color.alpha(template.backgroundColorArgb) > 0) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = template.backgroundColorArgb
                style = Paint.Style.FILL
            }
            val radius = template.backgroundCornerRadiusDp * densityScale
            canvas.drawRoundRect(
                RectF(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH),
                radius,
                radius,
                bgPaint
            )
        }

        val layoutOriginX = when (safePos.align) {
            SubtitleAlign.LEFT -> boxLeft + padX
            SubtitleAlign.CENTER -> centerX - (maxLayoutWidth / 2f)
            SubtitleAlign.RIGHT -> (boxLeft + boxW - padX) - maxLayoutWidth
        }
        val layoutOriginY = boxTop + padY

        canvas.withTranslation(layoutOriginX, layoutOriginY) {
            if (strokePaint != null) {
                val strokeLayout = StaticLayout.Builder.obtain(
                    displayText, 0, displayText.length, strokePaint, maxLayoutWidth
                )
                    .setAlignment(layoutAlign)
                    .setIncludePad(false)
                    .setLineSpacing(4f * densityScale, 1.08f)
                    .build()
                strokeLayout.draw(this)
            }
            fillLayout.draw(this)
        }
    }

    private fun resolveStyledTypeface(base: Typeface, isBold: Boolean, isItalic: Boolean): Typeface {
        val style = when {
            isBold && isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return if (style == Typeface.NORMAL) base else Typeface.create(base, style)
    }
}
