package com.client.xvideos.r.common.export

import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.UnstableApi
import io.github.ivorisnoob.smoothmotion.core.ComputeMotionEngine
import io.github.ivorisnoob.smoothmotion.core.GlFrame
import io.github.ivorisnoob.smoothmotion.core.MotionGl

internal fun createSmoothMotionExportFrames(width: Int, height: Int): ExportFrameBuffers =
    SmoothMotionExportFrames(width, height)

/** The decoder's texture stays on the GPU throughout estimation and encoding. */
@OptIn(UnstableApi::class)
private class SmoothMotionExportFrames(override val width: Int, override val height: Int) : ExportFrameBuffers {
    private val motion = ComputeMotionEngine()
    private val previous: GlTextureInfo
    override val output: GlTextureInfo
    private lateinit var current: GlTextureInfo
    private var estimated = false

    init {
        check(MotionGl.glesVersion() >= 32) { "Для экспорта SmoothMotion требуется OpenGL ES 3.2" }
        var reference: GlTextureInfo? = null
        try {
            motion.build()
            motion.configure(width, height)
            reference = createExportTexture(width, height)
            previous = reference
            output = createExportTexture(width, height)
        } catch (error: Exception) {
            runCatching { reference?.release() }
            runCatching { motion.release() }
            throw error
        }
    }

    override fun read(input: GlTextureInfo) {
        current = input
        estimated = false
    }

    override fun render(fraction: Float, phaseStep: Float) {
        when (fraction) {
            0f -> copyExportTexture(previous, output)
            1f -> copyExportTexture(current, output)
            else -> {
                if (!estimated) {
                    motion.estimate(current.asFrame())
                    estimated = true
                }
                motion.compose(previous.asFrame(), current.asFrame(), output.asFrame(), fraction, phaseStep)
            }
        }
    }

    override fun swap() {
        copyExportTexture(current, previous)
        if (estimated) {
            motion.promoteCurrent()
        } else {
            motion.forgetHistory()
            motion.prepareReference(previous.asFrame())
        }
    }

    override fun reset() = motion.forgetHistory()

    override fun release() {
        try {
            motion.release()
        } finally {
            try {
                previous.release()
            } finally {
                output.release()
            }
        }
    }

    private fun GlTextureInfo.asFrame(): GlFrame = GlFrame(texId, fboId, width, height)
}
