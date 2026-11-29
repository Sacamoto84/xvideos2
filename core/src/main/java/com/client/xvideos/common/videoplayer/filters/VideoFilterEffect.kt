package com.client.xvideos.common.videoplayer.filters

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import kotlin.math.pow

@OptIn(UnstableApi::class)
fun createVideoFilterEffect(context: Context): Effect {
    val preferences = VideoFilterPreferences.get(context)
    return VideoFilterEffect(preferences) { preferences.appliedValues }
}

@OptIn(UnstableApi::class)
internal fun createVideoFilterEffectForTest(key: Any, values: () -> VideoFilterValues): Effect =
    VideoFilterEffect(key, values)

@OptIn(UnstableApi::class)
private class VideoFilterEffect(
    private val key: Any,
    private val values: () -> VideoFilterValues,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram = try {
        FilterShader(useHdr, values)
    } catch (error: GlUtil.GlException) {
        throw VideoFrameProcessingException(error)
    }

    override fun equals(other: Any?): Boolean =
        other === this || (other is VideoFilterEffect && other.key === key)

    override fun hashCode(): Int = System.identityHashCode(key)
}

@OptIn(UnstableApi::class)
private class FilterShader(useHdr: Boolean, private val values: () -> VideoFilterValues) :
    BaseGlShaderProgram(useHdr, 1) {
    private val program = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
    private val pixelSize = FloatArray(2)
    private val color = FloatArray(4)
    private val detail = FloatArray(2)

    init {
        program.setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), 4)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        pixelSize[0] = 1f / inputWidth
        pixelSize[1] = 1f / inputHeight
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val settings = values()
        color[0] = settings.brightness / 250f
        color[1] = (1f + settings.contrast / 125f)
        color[2] = (1f + settings.saturation / 100f)
        color[3] = settings.hue * (Math.PI.toFloat() / 100f)
        detail[0] = 2f.pow(-settings.gamma / 100f)
        detail[1] = settings.sharpness / 5f

        try {
            program.use()
            program.setSamplerTexIdUniform("uTexture", inputTexId, 0)
            program.setFloatsUniform("uPixel", pixelSize)
            program.setFloatsUniform("uColor", color)
            program.setFloatsUniform("uDetail", detail)
            program.setFloatUniform("uEnabled", if (settings == VideoFilterValues.Neutral) 0f else 1f)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (error: GlUtil.GlException) {
            throw VideoFrameProcessingException(error, presentationTimeUs)
        }
    }

    override fun release() {
        var releaseError: VideoFrameProcessingException? = null
        try {
            super.release()
        } catch (error: VideoFrameProcessingException) {
            releaseError = error
        }
        try {
            program.delete()
        } catch (error: GlUtil.GlException) {
            if (releaseError != null) {
                releaseError.addSuppressed(error)
            } else {
                throw VideoFrameProcessingException(error)
            }
        }
        if (releaseError != null) throw releaseError
    }
}

private const val VERTEX_SHADER = """
    attribute vec4 aPosition;
    varying vec2 vUv;
    void main() {
        gl_Position = aPosition;
        vUv = aPosition.xy * 0.5 + 0.5;
    }
"""

private const val FRAGMENT_SHADER = """
    precision highp float;
    uniform sampler2D uTexture;
    uniform vec2 uPixel;
    uniform vec4 uColor;
    uniform vec2 uDetail;
    uniform float uEnabled;
    varying vec2 vUv;

    void main() {
        vec4 source = texture2D(uTexture, vUv);
        if (uEnabled == 0.0) {
            gl_FragColor = source;
            return;
        }

        vec3 rgb = source.rgb;
        if (uDetail.y != 0.0) {
            vec3 neighbors = texture2D(uTexture, vUv + vec2(uPixel.x, 0.0)).rgb
                + texture2D(uTexture, vUv - vec2(uPixel.x, 0.0)).rgb
                + texture2D(uTexture, vUv + vec2(0.0, uPixel.y)).rgb
                + texture2D(uTexture, vUv - vec2(0.0, uPixel.y)).rgb;
            rgb += (rgb - neighbors * 0.25) * uDetail.y;
        }

        // Rotate chroma without changing luma, then apply saturation.
        float y = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        vec2 chroma = vec2((rgb.b - y) / 1.8556, (rgb.r - y) / 1.5748);
        float c = cos(uColor.w);
        float s = sin(uColor.w);
        chroma = mat2(c, s, -s, c) * chroma * uColor.z;
        rgb = vec3(y + 1.5748 * chroma.y,
                   y - 0.187324 * chroma.x - 0.468124 * chroma.y,
                   y + 1.8556 * chroma.x);
        rgb = (rgb - vec3(0.5)) * uColor.y + vec3(0.5 + uColor.x);
        gl_FragColor = vec4(pow(max(rgb, vec3(0.0)), vec3(uDetail.x)), source.a);
    }
"""
