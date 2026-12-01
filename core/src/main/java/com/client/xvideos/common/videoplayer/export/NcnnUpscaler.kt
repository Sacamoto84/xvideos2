package com.client.xvideos.common.videoplayer.export

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import com.client.xvideos.common.videoplayer.filters.VideoFilterValues
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * JNI-обёртка для инференса нейросетей апскейла/реставрации через ncnn (Vulkan FP16 / CPU).
 */
internal class NcnnUpscaler(
    paramFile: File,
    binFile: File,
    tryVulkan: Boolean = true,
) : RgbaFrameProcessor {

    private var handle: Long = nativeCreate(paramFile.absolutePath, binFile.absolutePath, tryVulkan)
    private var outputBuffer: ByteBuffer? = null

    init {
        check(handle != 0L) { "Не удалось загрузить модель ncnn" }
    }

    val isUsingVulkan: Boolean
        get() = handle != 0L && nativeIsVulkan(handle)

    override fun process(inputRgba: ByteBuffer, width: Int, height: Int): ProcessedFrame {
        check(handle != 0L) { "NcnnUpscaler уже освобождён" }
        // Резервируем буфер под масштаб до 4x (обычно 2x для realesr-animevideov3-x2).
        val maxCapacity = width * height * 4 * MAX_SCALE * MAX_SCALE
        val outBuf = outputBuffer?.takeIf { it.capacity() >= maxCapacity }
            ?: ByteBuffer.allocateDirect(maxCapacity).order(ByteOrder.nativeOrder()).also { outputBuffer = it }
        outBuf.clear()

        val scale = nativeProcessRgba(
            handle = handle,
            inputBuffer = inputRgba,
            width = width,
            height = height,
            outputBuffer = outBuf,
            outputCapacityBytes = outBuf.capacity(),
            tileSize = TILE_SIZE,
            pad = TILE_PAD,
        )
        check(scale > 0) { "Ошибка обработки кадра в ncnn: код $scale" }
        return ProcessedFrame(outBuf, width * scale, height * scale)
    }

    override fun release() {
        if (handle != 0L) {
            nativeRelease(handle)
            handle = 0L
        }
        outputBuffer = null
    }

    private external fun nativeCreate(paramPath: String, binPath: String, tryVulkan: Boolean): Long
    private external fun nativeIsVulkan(handle: Long): Boolean
    private external fun nativeProcessRgba(
        handle: Long,
        inputBuffer: ByteBuffer,
        width: Int,
        height: Int,
        outputBuffer: ByteBuffer,
        outputCapacityBytes: Int,
        tileSize: Int,
        pad: Int,
    ): Int

    private external fun nativeRelease(handle: Long)

    companion object {
        private const val TILE_SIZE = 256
        private const val TILE_PAD = 16
        private const val MAX_SCALE = 4

        init {
            System.loadLibrary("xvideos_enhancer")
        }
    }
}

@OptIn(UnstableApi::class)
internal class NcnnExportEffect(
    private val paramFile: File,
    private val binFile: File,
    private val filterValues: VideoFilterValues,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram = try {
        RgbaProcessorShaderProgram(useHdr, filterValues) {
            NcnnUpscaler(paramFile, binFile, tryVulkan = true)
        }
    } catch (error: Exception) {
        throw VideoFrameProcessingException(error)
    }
}
