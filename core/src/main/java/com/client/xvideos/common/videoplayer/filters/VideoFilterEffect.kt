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
import com.client.xvideos.common.videoplayer.export.HeavyGlslPipeline
import kotlin.math.pow

@OptIn(UnstableApi::class)
fun createVideoFilterEffect(
    context: Context,
    allowCas: Boolean = false,
    enabled: (() -> Boolean)? = null,
): Effect {
    val preferences = VideoFilterPreferences.get(context)
    return VideoFilterEffect(
        key = enabled ?: preferences,
        allowCas = allowCas,
        enabled = enabled ?: { true },
        preferCas = { preferences.preferCas },
        enhancementMode = { preferences.appliedEnhancementMode },
        enhancementSettings = { preferences.appliedEnhancementSettings },
        values = { preferences.appliedValues },
    )
}

@OptIn(UnstableApi::class)
internal fun createVideoFilterEffectForTest(key: Any, values: () -> VideoFilterValues): Effect =
    VideoFilterEffect(key, values = values)

@OptIn(UnstableApi::class)
private class VideoFilterEffect(
    private val key: Any,
    private val allowCas: Boolean = false,
    private val enabled: () -> Boolean = { true },
    private val preferCas: () -> Boolean = { false },
    private val enhancementMode: () -> VideoEnhancementMode = { VideoEnhancementMode.Standard },
    private val enhancementSettings: () -> VideoEnhancementSettings = { VideoEnhancementSettings.Default },
    private val values: () -> VideoFilterValues,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram = try {
        FilterShader(useHdr, { allowCas && !useHdr && preferCas() }, enabled, enhancementMode, enhancementSettings, values)
    } catch (error: GlUtil.GlException) {
        throw VideoFrameProcessingException(error)
    }

    override fun equals(other: Any?): Boolean =
        other === this || (other is VideoFilterEffect && other.key === key && other.allowCas == allowCas)

    override fun hashCode(): Int = 31 * System.identityHashCode(key) + allowCas.hashCode()
}

@OptIn(UnstableApi::class)
private class FilterShader(
    private val useHdr: Boolean,
    private val useCas: () -> Boolean,
    private val enabled: () -> Boolean,
    private val enhancementMode: () -> VideoEnhancementMode,
    private val enhancementSettings: () -> VideoEnhancementSettings,
    private val values: () -> VideoFilterValues,
) :
    BaseGlShaderProgram(useHdr, 1) {
    private val program = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
    private val enhancementPipeline = VideoEnhancementPipeline()
    private var heavyGlslPipeline: HeavyGlslPipeline? = null
    private var width = 0
    private var height = 0
    private val pixelSize = FloatArray(2)
    private val color = FloatArray(4)
    private val detail = FloatArray(2)

    init {
        program.setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), 4)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        width = inputWidth
        height = inputHeight
        pixelSize[0] = 1f / inputWidth
        pixelSize[1] = 1f / inputHeight
        enhancementPipeline.configure(inputWidth, inputHeight)
        heavyGlslPipeline?.configure(inputWidth, inputHeight)
        return Size(inputWidth, inputHeight)
    }

    override fun flush() {
        super.flush()
        enhancementPipeline.releaseFbos()
        val mode = if (useHdr || !enabled()) VideoEnhancementMode.Standard else enhancementMode()
        enhancementPipeline.onModeChanged(mode)
        if (mode != VideoEnhancementMode.HeavyGlsl) {
            heavyGlslPipeline?.release()
            heavyGlslPipeline = null
        } else {
            heavyGlslPipeline?.releaseFbos()
        }
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val active = enabled()
        val settings = if (active) values() else VideoFilterValues.Neutral
        color[0] = settings.brightness / 250f
        color[1] = (1f + settings.contrast / 125f)
        color[2] = (1f + settings.saturation / 100f)
        color[3] = settings.hue * (Math.PI.toFloat() / 100f)
        detail[0] = 2f.pow(-settings.gamma / 100f)
        detail[1] = settings.sharpness / 5f

        val mode = if (useHdr || !active) VideoEnhancementMode.Standard else enhancementMode()
        enhancementPipeline.onModeChanged(mode)
        if (mode != VideoEnhancementMode.HeavyGlsl && heavyGlslPipeline != null) {
            heavyGlslPipeline?.release()
            heavyGlslPipeline = null
        }
        if (mode != VideoEnhancementMode.Standard) {
            drawEnhancementMode(mode, settings, inputTexId, presentationTimeUs)
            return
        }

        try {
            program.use()
            program.setSamplerTexIdUniform("uTexture", inputTexId, 0)
            program.setFloatsUniform("uPixel", pixelSize)
            program.setFloatsUniform("uColor", color)
            program.setFloatsUniform("uDetail", detail)
            program.setFloatUniform("uCas", if (settings.sharpness > 0 && useCas()) 1f else 0f)
            program.setFloatUniform("uEnabled", if (settings == VideoFilterValues.Neutral) 0f else 1f)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (error: GlUtil.GlException) {
            throw VideoFrameProcessingException(error, presentationTimeUs)
        }
    }

    private fun drawEnhancementMode(
        mode: VideoEnhancementMode,
        settings: VideoFilterValues,
        inputTexId: Int,
        presentationTimeUs: Long,
    ) {
        try {
            if (mode == VideoEnhancementMode.HeavyGlsl) {
                val pipeline = heavyGlslPipeline ?: HeavyGlslPipeline(values).also {
                    it.configure(width, height)
                    heavyGlslPipeline = it
                }
                pipeline.drawFrame(inputTexId, presentationTimeUs)
                return
            }
            val enh = enhancementSettings()
            val casStrength = if (settings.sharpness > 0) {
                detail[1].coerceAtLeast(0.9f)
            } else {
                ((settings.sharpness + 5) / 5f) * 0.9f
            }
            val modeStrength = when (mode) {
                VideoEnhancementMode.DeblockDebandCas -> enh.deblock / 10f
                VideoEnhancementMode.Anime4kRestore -> (enh.cnnGain / 10f) * 0.9f
                VideoEnhancementMode.TemporalCas -> enh.temporalDenoise / 10f
                VideoEnhancementMode.ClarityCas -> (enh.clarity / 10f) * 0.9f
                VideoEnhancementMode.HeavyGlsl, VideoEnhancementMode.Standard -> 0f
            }
            enhancementPipeline.draw(mode, inputTexId, color, detail[0], casStrength, modeStrength)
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
            enhancementPipeline.release()
            heavyGlslPipeline?.release()
            heavyGlslPipeline = null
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
    uniform float uCas;
    varying vec2 vUv;

    // FidelityFX CAS sharpen-only, green coefficient and four axial neighbors.
    // The license is in assets/licenses/fidelityfx-cas.txt.
    vec3 sharpenCas(vec3 center, vec3 left, vec3 right, vec3 up, vec3 down, float strength) {
        // Media3 playback uses the SDR transfer. Approximate its inverse with gamma 2.
        center *= center;
        left *= left;
        right *= right;
        up *= up;
        down *= down;
        float low = min(center.g, min(min(left.g, right.g), min(up.g, down.g)));
        float high = max(center.g, max(max(left.g, right.g), max(up.g, down.g)));
        float headroom = clamp(min(low, 1.0 - high) / max(high, 0.000001), 0.0, 1.0);
        // Above level 5, boost the sharpening blend while keeping the CAS kernel bounded.
        float w = -sqrt(headroom) / mix(8.0, 5.0, min(strength, 1.0));
        vec3 sharpened = (center + (left + right + up + down) * w) / (1.0 + 4.0 * w);
        return sqrt(clamp(mix(center, sharpened, strength), 0.0, 1.0));
    }

    void main() {
        vec4 source = texture2D(uTexture, vUv);
        if (uEnabled == 0.0) {
            gl_FragColor = source;
            return;
        }

        vec3 rgb = source.rgb;
        if (uDetail.y != 0.0) {
            vec3 left = texture2D(uTexture, vUv - vec2(uPixel.x, 0.0)).rgb;
            vec3 right = texture2D(uTexture, vUv + vec2(uPixel.x, 0.0)).rgb;
            vec3 up = texture2D(uTexture, vUv + vec2(0.0, uPixel.y)).rgb;
            vec3 down = texture2D(uTexture, vUv - vec2(0.0, uPixel.y)).rgb;
            if (uCas == 1.0) {
                rgb = sharpenCas(rgb, left, right, up, down, uDetail.y);
            } else {
                rgb += (rgb - (left + right + up + down) * 0.25) * uDetail.y;
            }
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
