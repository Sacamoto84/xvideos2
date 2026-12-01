package com.client.xvideos.common.videoplayer.export

import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import com.client.xvideos.common.videoplayer.filters.VideoFilterValues
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

internal data class ProcessedFrame(
    val buffer: ByteBuffer,
    val width: Int,
    val height: Int,
)

internal interface RgbaFrameProcessor {
    fun process(inputRgba: ByteBuffer, width: Int, height: Int): ProcessedFrame
    fun release()
}

/**
 * Базовая GL-программа для не-реалтаймовых CPU/GPU/NPU инференс-движков (ncnn, LiteRT).
 * Читает входной кадр из текстуры, передаёт его в [processor], загружает результат в текстуру
 * и выводит в целевой FBO с применением цветовых настроек.
 */
@OptIn(UnstableApi::class)
internal class RgbaProcessorShaderProgram(
    useHdr: Boolean,
    private val filterValues: VideoFilterValues,
    private val processorFactory: () -> RgbaFrameProcessor,
) : BaseGlShaderProgram(useHdr, 1) {

    private var width = 0
    private var height = 0
    private var inputBuffer: ByteBuffer? = null
    private var readFboId = 0
    private var uploadTexId = 0
    private var processor: RgbaFrameProcessor? = null

    private val outputProgram = GlProgram(VERTEX_SHADER, OUTPUT_COLOR_SHADER).apply {
        setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), 4)
    }

    private val color = floatArrayOf(
        filterValues.brightness / 250f,
        1f + filterValues.contrast / 125f,
        1f + filterValues.saturation / 100f,
        filterValues.hue * (Math.PI.toFloat() / 100f),
    )
    private val gamma = 2f.pow(-filterValues.gamma / 100f)

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        width = inputWidth
        height = inputHeight
        val capacity = inputWidth * inputHeight * 4
        if (inputBuffer == null || inputBuffer!!.capacity() < capacity) {
            inputBuffer = ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder())
        }
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val prevFbo = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
        val outputFbo = prevFbo[0]

        try {
            ensureGlResources()
            val inBuf = inputBuffer ?: error("Input buffer is not allocated")
            inBuf.clear()

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, readFboId)
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER,
                GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D,
                inputTexId,
                0,
            )
            GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, inBuf)

            val activeProcessor = processor ?: processorFactory().also { processor = it }
            val result = activeProcessor.process(inBuf, width, height)
            result.buffer.rewind()

            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, uploadTexId)
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                GLES20.GL_RGBA,
                result.width,
                result.height,
                0,
                GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE,
                result.buffer,
            )

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outputFbo)
            GLES20.glViewport(0, 0, width, height)
            outputProgram.use()
            outputProgram.setSamplerTexIdUniform("uTexture", uploadTexId, 0)
            outputProgram.setFloatsUniform("uColor", color)
            outputProgram.setFloatUniform("uGamma", gamma)
            outputProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (error: GlUtil.GlException) {
            throw VideoFrameProcessingException(error, presentationTimeUs)
        } catch (error: Exception) {
            throw VideoFrameProcessingException(error, presentationTimeUs)
        }
    }

    private fun ensureGlResources() {
        if (readFboId == 0) {
            val fbos = IntArray(1)
            GLES20.glGenFramebuffers(1, fbos, 0)
            readFboId = fbos[0]
        }
        if (uploadTexId == 0) {
            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            uploadTexId = textures[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, uploadTexId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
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
            processor?.release()
            processor = null
            if (readFboId != 0) {
                GLES20.glDeleteFramebuffers(1, intArrayOf(readFboId), 0)
                readFboId = 0
            }
            if (uploadTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(uploadTexId), 0)
                uploadTexId = 0
            }
            outputProgram.delete()
        } catch (error: GlUtil.GlException) {
            if (releaseError != null) {
                releaseError.addSuppressed(error)
            } else {
                throw VideoFrameProcessingException(error)
            }
        }
        if (releaseError != null) throw releaseError
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            varying vec2 vUv;
            void main() {
                gl_Position = aPosition;
                vUv = aPosition.xy * 0.5 + 0.5;
            }
        """

        private const val OUTPUT_COLOR_SHADER = """
            precision highp float;
            uniform sampler2D uTexture;
            uniform vec4 uColor;
            uniform float uGamma;
            varying vec2 vUv;

            void main() {
                vec4 src = texture2D(uTexture, vUv);
                vec3 rgb = src.rgb;
                float y = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
                vec2 chroma = vec2((rgb.b - y) / 1.8556, (rgb.r - y) / 1.5748);
                float c = cos(uColor.w);
                float s = sin(uColor.w);
                chroma = mat2(c, s, -s, c) * chroma * uColor.z;
                rgb = vec3(
                    y + 1.5748 * chroma.y,
                    y - 0.187324 * chroma.x - 0.468124 * chroma.y,
                    y + 1.8556 * chroma.x
                );
                rgb = (rgb - vec3(0.5)) * uColor.y + vec3(0.5 + uColor.x);
                gl_FragColor = vec4(pow(max(rgb, vec3(0.0)), vec3(uGamma)), src.a);
            }
        """
    }
}
