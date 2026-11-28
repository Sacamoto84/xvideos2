package com.client.xvideos.r.common.export

import android.content.Context
import android.opengl.GLES30 as GL
import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(UnstableApi::class)
internal class AnvilExportFrames(context: Context, override val width: Int, override val height: Int) : ExportFrameBuffers {
    private val side = AnvilEngine.SIDE
    private val scale = maxOf(width, height).toFloat()
    private val aspect = floatArrayOf(width / scale, height / scale)
    private val downsample = (maxOf(width, height) + 191) / 192
    private val lowWidth = (width + downsample - 1) / downsample
    private val lowHeight = (height + downsample - 1) / downsample
    private val columns = (lowWidth + BLOCK_SIZE - 1) / BLOCK_SIZE
    private val rows = (lowHeight + BLOCK_SIZE - 1) / BLOCK_SIZE
    private val lowSize = floatArrayOf(lowWidth.toFloat(), lowHeight.toFloat())
    private val gridScale = floatArrayOf(lowWidth / (columns * 8f), lowHeight / (rows * 8f))
    private var beforeSmall = ByteBuffer.allocateDirect(lowWidth * lowHeight * 4)
    private var afterSmall = ByteBuffer.allocateDirect(lowWidth * lowHeight * 4)
    private val vectors = ByteBuffer.allocateDirect(columns * rows * 4 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
    private val atlas = ByteBuffer.allocateDirect(side * side * 8)
    private val residual = ByteBuffer.allocateDirect(side * side * 4)
    private val modelInput = ByteArray(side * side * 6)
    private val ownedTextures = mutableListOf<GlTextureInfo>()
    private val previous: GlTextureInfo
    private val small: GlTextureInfo
    private val alignment: GlTextureInfo
    private val correction: GlTextureInfo
    override val output: GlTextureInfo
    private val motionTexture: Int
    private val program: GlProgram
    private val motion: Long
    private val engine: AnvilEngine
    private lateinit var current: GlTextureInfo
    private var usablePair: Boolean? = null

    init {
        var createdProgram: GlProgram? = null
        var createdMotion = 0L
        var createdMotionTexture = 0
        try {
            val version = GL.glGetString(GL.GL_VERSION).orEmpty()
            check(version.startsWith("OpenGL ES 3")) { "Для экспорта ANVIL‑S требуется OpenGL ES 3" }
            previous = texture(width, height)
            output = texture(width, height)
            small = texture(lowWidth, lowHeight)
            alignment = texture(side * 2, side)
            correction = texture(side, side)
            motionTexture = GlUtil.createTexture(columns, rows, true).also { createdMotionTexture = it }
            motion = AnvilMotion.create(lowWidth, lowHeight).also { createdMotion = it }
            program = GlProgram(ANVIL_VERTEX_SHADER, ANVIL_FRAGMENT_SHADER).also { createdProgram = it }
            program.setBufferAttribute("aPosition", QUAD, 2)
            program.setFloatsUniform("uAspect", aspect)
            program.setFloatsUniform("uLowSize", lowSize)
            program.setFloatsUniform("uGridScale", gridScale)
            engine = AnvilEngine.open(context)
        } catch (error: Throwable) {
            runCatching { createdProgram?.delete() }
            if (createdMotion != 0L) AnvilMotion.destroy(createdMotion)
            if (createdMotionTexture != 0) runCatching { GlUtil.deleteTexture(createdMotionTexture) }
            ownedTextures.forEach { runCatching(it::release) }
            if (error is LinkageError) throw IllegalStateException("Среда ANVIL‑S недоступна на этом устройстве", error)
            throw error
        }
    }

    override fun read(input: GlTextureInfo) {
        current = input
        usablePair = null
        copyExportTexture(input, small, GL.GL_LINEAR)
        readExportRgba(small, afterSmall)
    }

    override fun render(fraction: Float, phaseStep: Float) {
        when (fraction) {
            0f -> copyExportTexture(previous, output)
            1f -> copyExportTexture(current, output)
            else -> interpolate(fraction)
        }
    }

    private fun interpolate(fraction: Float) {
        val usable = usablePair ?: estimatePair().also { usablePair = it }
        if (!usable) {
            copyExportTexture(if (fraction < 0.5f) previous else current, output)
            return
        }
        // Only the small aligned RGB pair and the INT8 residual cross the GL/NPU boundary.
        draw(alignment, fraction, align = true)
        readExportRgba(alignment, atlas)
        AnvilMotion.packInput(atlas, modelInput)
        AnvilMotion.packResidual(engine.run(modelInput), residual)
        uploadExportRgba(correction, residual)
        draw(output, fraction, align = false)
    }

    private fun estimatePair(): Boolean {
        if (!AnvilMotion.estimate(motion, beforeSmall, afterSmall, vectors)) return false
        GL.glBindTexture(GL.GL_TEXTURE_2D, motionTexture)
        GL.glTexSubImage2D(GL.GL_TEXTURE_2D, 0, 0, 0, columns, rows, GL.GL_RGBA, GL.GL_FLOAT, vectors)
        GlUtil.checkGlError()
        return true
    }

    private fun draw(target: GlTextureInfo, fraction: Float, align: Boolean) {
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, target.fboId)
        GL.glViewport(0, 0, target.width, target.height)
        program.use()
        program.setSamplerTexIdUniform("uPrevious", previous.texId, 0)
        program.setSamplerTexIdUniform("uCurrent", current.texId, 1)
        program.setSamplerTexIdUniform("uMotion", motionTexture, 2)
        program.setSamplerTexIdUniform("uCorrection", correction.texId, 3)
        program.setFloatUniform("uFraction", fraction)
        program.setFloatUniform("uResidualScale", engine.residualScale)
        program.setFloatUniform("uResidualBias", 128f + engine.residualZeroPoint)
        program.setIntUniform("uAlign", if (align) 1 else 0)
        program.bindAttributesAndUniforms()
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    override fun swap() {
        copyExportTexture(current, previous)
        val old = beforeSmall
        beforeSmall = afterSmall
        afterSmall = old
    }

    override fun release() {
        try {
            engine.close()
        } finally {
            AnvilMotion.destroy(motion)
            try {
                program.delete()
            } finally {
                GlUtil.deleteTexture(motionTexture)
                ownedTextures.forEach(GlTextureInfo::release)
            }
        }
    }

    private fun texture(width: Int, height: Int): GlTextureInfo = createExportTexture(width, height).also(ownedTextures::add)

    private companion object {
        const val BLOCK_SIZE = 8
        val QUAD = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    }
}
