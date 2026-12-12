package com.client.xvideos.r.common.export

import android.content.Context
import android.opengl.GLES30
import android.os.Build
import android.os.Process
import androidx.annotation.Keep
import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

@Keep
internal object OpenSvpFlow {
    private val available by lazy {
        Build.VERSION.SDK_INT >= 29 && Process.is64Bit() && "arm64-v8a" in Build.SUPPORTED_64_BIT_ABIS &&
            runCatching { System.loadLibrary("red_open_svpflow") }.isSuccess
    }

    fun isSupported(): Boolean = available

    external fun canUseGpu(): Boolean
    external fun open(
        pluginDirectory: String, width: Int, height: Int, gpu: Boolean, fast: Int,
        halfAnalysis: Boolean, blockSize: Int, overlap: Int, pel: Int, exact: Boolean, sceneBlend: Boolean,
    ): Long
    external fun prepare(handle: Long, previous: ByteBuffer, current: ByteBuffer): Boolean
    external fun render(handle: Long, fraction: Float, output: ByteBuffer): Boolean
    external fun close(handle: Long)
}

@OptIn(UnstableApi::class)
internal class OpenSvpFlowExportFrames(
    context: Context,
    override val width: Int,
    override val height: Int,
    options: OpenSvpFlowOptions,
) : ExportFrameBuffers {
    private val processingWidth = (width * options.processingPercent.coerceIn(50, 100) / 100).coerceAtLeast(1)
    private val processingHeight = (height * options.processingPercent.coerceIn(50, 100) / 100).coerceAtLeast(1)
    private val pixelBytes = processingWidth * processingHeight * 4
    private var previousPixels = ByteBuffer.allocateDirect(pixelBytes)
    private var currentPixels = ByteBuffer.allocateDirect(pixelBytes)
    private val generatedPixels = ByteBuffer.allocateDirect(pixelBytes)
    private val ownedTextures = ArrayList<GlTextureInfo>(3)
    private val previous: GlTextureInfo
    private val scaled: GlTextureInfo?
    override val output: GlTextureInfo
    private val handle: Long
    private lateinit var current: GlTextureInfo
    private var previousPixelsReady = false
    private var pairReady = false

    init {
        check(OpenSvpFlow.isSupported()) { "Среда OpenSVPFlow недоступна на этом устройстве" }
        handle = OpenSvpFlow.open(
            context.applicationInfo.nativeLibraryDir, processingWidth, processingHeight, options.gpu, options.fast,
            options.halfAnalysis, options.blockSize, options.overlap, options.pel, options.exact, options.sceneBlend,
        )
        check(handle != 0L) { "Не удалось запустить OpenSVPFlow" }
        try {
            previous = texture(width, height)
            output = texture(width, height)
            scaled = if (processingWidth != width || processingHeight != height) texture(processingWidth, processingHeight) else null
        } catch (error: Exception) {
            ownedTextures.forEach { runCatching(it::release) }
            OpenSvpFlow.close(handle)
            throw error
        }
    }

    private fun texture(width: Int, height: Int): GlTextureInfo = createExportTexture(width, height).also(ownedTextures::add)

    private fun readPixels(texture: GlTextureInfo, pixels: ByteBuffer) {
        val input = if (scaled == null) texture else {
            copyExportTexture(texture, scaled, GLES30.GL_LINEAR)
            scaled
        }
        readExportRgba(input, pixels)
    }

    override fun read(input: GlTextureInfo) {
        current = input
        pairReady = false
    }

    override fun render(fraction: Float, phaseStep: Float) {
        when (fraction) {
            0f -> copyExportTexture(previous, output)
            1f -> copyExportTexture(current, output)
            else -> {
                if (!pairReady) {
                    if (!previousPixelsReady) readPixels(previous, previousPixels)
                    readPixels(current, currentPixels)
                    check(OpenSvpFlow.prepare(handle, previousPixels, currentPixels)) {
                        "OpenSVPFlow не удалось подготовить пару кадров"
                    }
                    pairReady = true
                }
                check(OpenSvpFlow.render(handle, fraction, generatedPixels)) {
                    "OpenSVPFlow не удалось создать промежуточный кадр"
                }
                uploadExportRgba(scaled ?: output, generatedPixels)
                if (scaled != null) copyExportTexture(scaled, output, GLES30.GL_LINEAR)
            }
        }
    }

    override fun swap() {
        copyExportTexture(current, previous)
        previousPixelsReady = pairReady
        if (pairReady) {
            val old = previousPixels
            previousPixels = currentPixels
            currentPixels = old
        }
    }

    override fun reset() {
        previousPixelsReady = false
        pairReady = false
    }

    override fun release() {
        OpenSvpFlow.close(handle)
        val failures = ownedTextures.mapNotNull { runCatching(it::release).exceptionOrNull() }
        if (failures.isNotEmpty()) throw failures.first()
    }
}
