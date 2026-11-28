package com.client.xvideos.r.common.export

import android.content.Context
import android.opengl.GLES20 as GL
import androidx.annotation.OptIn
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import java.nio.ByteBuffer
import java.util.concurrent.Executor

internal const val RIFE_EXPORT_FPS = 120

@OptIn(UnstableApi::class)
internal class Video120Effect(private val durationUs: Long, private val model: RifeExportModel) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        if (useHdr) throw VideoFrameProcessingException("Экспорт HDR пока недоступен")
        return Video120Program(context, durationUs, model)
    }
}

/**
 * Retains two source images and one output texture. The consumer returns the texture
 * before the next timestamp is computed, so long exports stay bounded in memory.
 */
@OptIn(UnstableApi::class)
private class Video120Program(
    private val context: Context,
    private val durationUs: Long,
    private val model: RifeExportModel,
) : GlShaderProgram {
    private var inputListener: GlShaderProgram.InputListener = object : GlShaderProgram.InputListener {}
    private var outputListener: GlShaderProgram.OutputListener = object : GlShaderProgram.OutputListener {}
    private var reportError: (VideoFrameProcessingException) -> Unit = { throw it }
    private var buffers: ExportFrameBuffers? = null
    private var pendingInput: GlTextureInfo? = null
    private var pendingTimeUs = 0L
    private var previousTimeUs: Long? = null
    private var firstTimeUs = 0L
    private var outputFrame = 0L
    private var outputInUse = false
    private var endRequested = false
    private var ended = false
    private var failed = false

    override fun setInputListener(listener: GlShaderProgram.InputListener) {
        inputListener = listener
        inputListener.onReadyToAcceptInputFrame()
    }

    override fun setOutputListener(listener: GlShaderProgram.OutputListener) {
        outputListener = listener
    }

    override fun setErrorListener(executor: Executor, listener: GlShaderProgram.ErrorListener) {
        reportError = { error -> executor.execute { listener.onError(error) } }
    }

    override fun queueInputFrame(provider: GlObjectsProvider, texture: GlTextureInfo, timeUs: Long) {
        processSafely(timeUs) {
            val frames = buffers ?: when (model) {
                RifeExportModel.SMOOTH_MOTION -> SmoothMotionExportFrames(texture.width, texture.height)
                RifeExportModel.ANVIL -> AnvilExportFrames(context, texture.width, texture.height)
                else -> RifeExportFrames(texture.width, texture.height)
            }.also { buffers = it }
            check(texture.width == frames.width && texture.height == frames.height) {
                "Размер кадра изменился посередине файла"
            }
            if (previousTimeUs == null) firstTimeUs = timeUs
            pendingInput = texture
            pendingTimeUs = timeUs
            frames.read(texture)
            advance(frames)
        }
    }

    override fun releaseOutputFrame(texture: GlTextureInfo) {
        val frames = buffers ?: return
        if (!outputInUse || texture !== frames.output) return
        outputInUse = false
        processSafely(pendingTimeUs) { advance(frames) }
    }

    private fun advance(frames: ExportFrameBuffers) {
        if (outputInUse) return
        val timeUs = firstTimeUs + (outputFrame * 1_000_000 + RIFE_EXPORT_FPS / 2) / RIFE_EXPORT_FPS
        val source = pendingInput
        if (source != null) {
            val previous = previousTimeUs
            if (timeUs <= pendingTimeUs + TIMESTAMP_TOLERANCE_US) {
                val gap = pendingTimeUs - (previous ?: pendingTimeUs)
                val fraction = when {
                    previous == null || timeUs >= pendingTimeUs - TIMESTAMP_TOLERANCE_US -> 1f
                    timeUs <= previous || gap > MAX_MOTION_GAP_US -> 0f
                    else -> (timeUs - previous).toFloat() / gap
                }
                val phaseStep = if (gap > 0L) 1_000_000f / RIFE_EXPORT_FPS / gap else 1f
                emit(frames, fraction, phaseStep, timeUs)
                return
            }
            frames.swap()
            previousTimeUs = pendingTimeUs
            pendingInput = null
            inputListener.onInputFrameProcessed(source)
            if (!endRequested) inputListener.onReadyToAcceptInputFrame()
        }
        if (!endRequested || ended) return
        if (previousTimeUs != null && timeUs < durationUs) {
            emit(frames, 0f, 1f, timeUs)
        } else {
            ended = true
            outputListener.onCurrentOutputStreamEnded()
        }
    }

    private fun emit(frames: ExportFrameBuffers, fraction: Float, phaseStep: Float, timeUs: Long) {
        frames.render(fraction, phaseStep)
        outputFrame++
        outputInUse = true
        outputListener.onOutputFrameAvailable(frames.output, timeUs)
    }

    override fun signalEndOfCurrentInputStream() {
        endRequested = true
        val frames = buffers
        if (frames == null) outputListener.onCurrentOutputStreamEnded()
        else processSafely(pendingTimeUs) { advance(frames) }
    }

    override fun flush() {
        pendingInput = null
        previousTimeUs = null
        outputFrame = 0
        outputInUse = false
        endRequested = false
        ended = false
        buffers?.reset()
        inputListener.onFlush()
        inputListener.onReadyToAcceptInputFrame()
    }

    override fun release() {
        try {
            buffers?.release()
            buffers = null
        } catch (error: GlUtil.GlException) {
            throw VideoFrameProcessingException(error)
        }
    }

    private inline fun processSafely(timeUs: Long, run: () -> Unit) {
        if (failed) return
        try {
            run()
        } catch (error: Exception) {
            failed = true
            reportError(VideoFrameProcessingException(error, timeUs))
        }
    }

    private companion object {
        const val TIMESTAMP_TOLERANCE_US = 2L
        const val MAX_MOTION_GAP_US = 250_000L
    }
}

@OptIn(UnstableApi::class)
internal interface ExportFrameBuffers {
    val width: Int
    val height: Int
    val output: GlTextureInfo
    fun read(input: GlTextureInfo)
    fun render(fraction: Float, phaseStep: Float)
    fun swap()
    fun reset() = Unit
    fun release() = output.release()
}

@OptIn(UnstableApi::class)
private class RifeExportFrames(override val width: Int, override val height: Int) : ExportFrameBuffers {
    init {
        check(width in 1..1920 && height in 1..1920 && width * height <= 1920 * 1080) {
            "Экспорт поддерживает SDR-видео до 1080p"
        }
    }

    private val bytes = width * height * 4
    private var current: ByteBuffer = ByteBuffer.allocateDirect(bytes)
    private var previous: ByteBuffer = ByteBuffer.allocateDirect(bytes)
    private val generated = ByteBuffer.allocateDirect(bytes)
    private var newPair = true
    override val output = GlTextureInfo(GlUtil.createTexture(width, height, false), -1, -1, width, height)

    override fun read(input: GlTextureInfo) {
        newPair = true
        readExportRgba(input, current)
    }

    private fun interpolate(fraction: Float): ByteBuffer {
        val result = RifeEngine.interpolate(previous, current, generated, width, height, fraction, newPair)
        newPair = false
        return when (result) {
            1 -> generated
            0 -> if (fraction < 0.5f) previous else current
            -2 -> error("Practical-RIFE построил чёрный кадр. Копия не сохранена")
            else -> error("Practical-RIFE не смог построить кадр")
        }
    }

    override fun render(fraction: Float, phaseStep: Float) {
        val pixels = when (fraction) {
            0f -> previous
            1f -> current
            else -> interpolate(fraction)
        }
        uploadExportRgba(output, pixels)
    }

    override fun swap() {
        val old = previous
        previous = current
        current = old
    }
}

@OptIn(UnstableApi::class)
internal fun readExportRgba(texture: GlTextureInfo, pixels: ByteBuffer) {
    val temporary = texture.fboId < 0
    val fbo = if (temporary) GlUtil.createFboForTexture(texture.texId) else texture.fboId
    try {
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, fbo)
        GL.glReadPixels(0, 0, texture.width, texture.height, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, pixels)
        GlUtil.checkGlError()
    } finally {
        if (temporary) GlUtil.deleteFbo(fbo)
    }
}

@OptIn(UnstableApi::class)
internal fun uploadExportRgba(texture: GlTextureInfo, pixels: ByteBuffer) {
    GL.glBindTexture(GL.GL_TEXTURE_2D, texture.texId)
    GL.glTexSubImage2D(GL.GL_TEXTURE_2D, 0, 0, 0, texture.width, texture.height, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, pixels)
    GlUtil.checkGlError()
}
