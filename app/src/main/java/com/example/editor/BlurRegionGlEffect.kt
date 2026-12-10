package com.example.editor

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.example.model.SubtitleRoi

/**
 * Media3 GlEffect that blurs (plus subtle frosted scrim) a normalized screen-space rectangle
 * to obscure hardcoded Chinese subtitles in the original video without black bars.
 */
@OptIn(UnstableApi::class)
class BlurRegionGlEffect(
    private val roi: SubtitleRoi,
    private val intensity: Float
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return BlurRegionShaderProgram(
            useHdr = useHdr,
            roi = roi.normalized(),
            intensity = intensity.coerceIn(0.15f, 1.0f)
        )
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return intensity <= 0.02f
    }
}

@OptIn(UnstableApi::class)
private class BlurRegionShaderProgram(
    useHdr: Boolean,
    private val roi: SubtitleRoi,
    private val intensity: Float
) : BaseGlShaderProgram(useHdr, 1) {

    private var frameWidth = 1080
    private var frameHeight = 1920
    private val glProgram: GlProgram

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                4
            )
            val identity = GlUtil.create4x4IdentityMatrix()
            glProgram.setFloatsUniform("uTransformationMatrix", identity)
            glProgram.setFloatsUniform("uTexTransformationMatrix", identity)

            // Convert screen-top-origin ROI (0=top, 1=bottom) into GL texture coordinates (0=bottom, 1=top)
            val glBottom = (1f - roi.bottom).coerceIn(0f, 1f)
            val glTop = (1f - roi.top).coerceIn(0f, 1f)
            glProgram.setFloatsUniform(
                "uBlurRect",
                floatArrayOf(roi.left, glBottom, roi.right, glTop)
            )
            glProgram.setFloatUniform("uIntensity", intensity)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        frameWidth = inputWidth.coerceAtLeast(1)
        frameHeight = inputHeight.coerceAtLeast(1)
        return Size(frameWidth, frameHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            glProgram.setFloatsUniform(
                "uTexelSize",
                floatArrayOf(1f / frameWidth.toFloat(), 1f / frameHeight.toFloat())
            )
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        runCatching { glProgram.delete() }
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            uniform mat4 uTransformationMatrix;
            uniform mat4 uTexTransformationMatrix;
            varying vec2 vTexSamplingCoord;
            void main() {
              gl_Position = uTransformationMatrix * aFramePosition;
              vec4 texturePosition = vec4(
                aFramePosition.x * 0.5 + 0.5,
                aFramePosition.y * 0.5 + 0.5,
                0.0,
                1.0
              );
              vTexSamplingCoord = (uTexTransformationMatrix * texturePosition).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec4 uBlurRect;
            uniform vec2 uTexelSize;
            uniform float uIntensity;
            varying vec2 vTexSamplingCoord;

            void main() {
              vec4 baseColor = texture2D(uTexSampler, vTexSamplingCoord);
              float edgeX = min(
                smoothstep(uBlurRect.x - 0.012, uBlurRect.x + 0.012, vTexSamplingCoord.x),
                1.0 - smoothstep(uBlurRect.z - 0.012, uBlurRect.z + 0.012, vTexSamplingCoord.x)
              );
              float edgeY = min(
                smoothstep(uBlurRect.y - 0.012, uBlurRect.y + 0.012, vTexSamplingCoord.y),
                1.0 - smoothstep(uBlurRect.w - 0.012, uBlurRect.w + 0.012, vTexSamplingCoord.y)
              );
              float mask = clamp(edgeX * edgeY, 0.0, 1.0);
              if (mask <= 0.005) {
                gl_FragColor = baseColor;
                return;
              }

              float radius = mix(4.0, 22.0, uIntensity);
              vec4 sum = vec4(0.0);
              float total = 0.0;
              for (int dx = -2; dx <= 2; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                  vec2 offset = vec2(float(dx), float(dy)) * uTexelSize * radius;
                  vec2 coord = clamp(vTexSamplingCoord + offset, vec2(0.002), vec2(0.998));
                  float w = 1.0 - 0.12 * (abs(float(dx)) + abs(float(dy)));
                  sum += texture2D(uTexSampler, coord) * w;
                  total += w;
                }
              }
              vec4 blurred = sum / max(total, 0.001);
              // Subtle frosted neutralization so strong high-contrast strokes disappear cleanly
              vec4 frosted = mix(blurred, vec4(blurred.rgb * 0.78 + vec3(0.07), blurred.a), 0.25 * uIntensity);
              gl_FragColor = mix(baseColor, frosted, mask);
            }
        """
    }
}
