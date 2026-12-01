package com.client.xvideos.common.videoplayer.export

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import com.client.xvideos.common.videoplayer.filters.VideoFilterValues
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Процессор улучшения кадров на базе LiteRT (NPU -> GPU -> CPU) с тайлингом.
 */
internal class LiteRtUpscaler(modelFile: File) : RgbaFrameProcessor {

    private val compiledModel: CompiledModel
    private val inputBuffers: List<TensorBuffer>
    private val outputBuffers: List<TensorBuffer>

    private val tileInW: Int
    private val tileInH: Int
    private val scale: Int
    private val inType: DataType
    private val outType: DataType
    private val inScale: Float
    private val inZeroPoint: Int
    private val outScale: Float
    private val outZeroPoint: Int

    private val floatInTile: FloatArray?
    private val byteInTile: ByteArray?
    private var outputBuffer: ByteBuffer? = null

    init {
        val meta = inspectModel(modelFile)
        tileInH = meta.tileInH
        tileInW = meta.tileInW
        scale = meta.scale
        inType = meta.inType
        outType = meta.outType
        inScale = meta.inScale
        inZeroPoint = meta.inZeroPoint
        outScale = meta.outScale
        outZeroPoint = meta.outZeroPoint

        compiledModel = createCompiledModel(modelFile)
        inputBuffers = compiledModel.createInputBuffers()
        outputBuffers = compiledModel.createOutputBuffers()

        val inElements = tileInH * tileInW * 3
        if (inType == DataType.FLOAT32) {
            floatInTile = FloatArray(inElements)
            byteInTile = null
        } else {
            floatInTile = null
            byteInTile = ByteArray(inElements)
        }
    }

    override fun process(inputRgba: ByteBuffer, width: Int, height: Int): ProcessedFrame {
        val outW = width * scale
        val outH = height * scale
        val requiredBytes = outW * outH * 4
        val outBuf = outputBuffer?.takeIf { it.capacity() >= requiredBytes }
            ?: ByteBuffer.allocateDirect(requiredBytes).order(ByteOrder.nativeOrder()).also { outputBuffer = it }

        val overlap = if (tileInW > 24 && tileInH > 24) TILE_OVERLAP else 0
        val stepX = (tileInW - overlap * 2).coerceAtLeast(1)
        val stepY = (tileInH - overlap * 2).coerceAtLeast(1)

        val inBuf = inputBuffers[0]
        val outTensorBuf = outputBuffers[0]

        var y = 0
        while (y < height) {
            val validH = min(stepY, height - y)
            val srcY0 = (y - overlap).coerceIn(0, (height - tileInH).coerceAtLeast(0))

            var x = 0
            while (x < width) {
                val validW = min(stepX, width - x)
                val srcX0 = (x - overlap).coerceIn(0, (width - tileInW).coerceAtLeast(0))

                fillInputTile(inputRgba, width, height, srcX0, srcY0, inBuf)
                compiledModel.run(inputBuffers, outputBuffers)
                copyOutputTile(outTensorBuf, outBuf, outW, x, y, srcX0, srcY0, validW, validH)

                x += stepX
            }
            y += stepY
        }

        outBuf.limit(requiredBytes)
        outBuf.position(0)
        return ProcessedFrame(outBuf, outW, outH)
    }

    private fun fillInputTile(
        inputRgba: ByteBuffer,
        width: Int,
        height: Int,
        srcX0: Int,
        srcY0: Int,
        target: TensorBuffer,
    ) {
        var idxOut = 0
        val floatArr = floatInTile
        val byteArr = byteInTile

        for (ty in 0 until tileInH) {
            val sy = (srcY0 + ty).coerceIn(0, height - 1)
            for (tx in 0 until tileInW) {
                val sx = (srcX0 + tx).coerceIn(0, width - 1)
                val idx = (sy * width + sx) * 4
                val r = inputRgba.get(idx).toInt() and 0xFF
                val g = inputRgba.get(idx + 1).toInt() and 0xFF
                val b = inputRgba.get(idx + 2).toInt() and 0xFF
                if (floatArr != null) {
                    floatArr[idxOut++] = r.toFloat()
                    floatArr[idxOut++] = g.toFloat()
                    floatArr[idxOut++] = b.toFloat()
                } else if (byteArr != null) {
                    byteArr[idxOut++] = quantizeChannel(r)
                    byteArr[idxOut++] = quantizeChannel(g)
                    byteArr[idxOut++] = quantizeChannel(b)
                }
            }
        }

        if (floatArr != null) {
            target.writeFloat(floatArr)
        } else if (byteArr != null) {
            target.writeInt8(byteArr)
        }
    }

    private fun quantizeChannel(value: Int): Byte = when (inType) {
        DataType.UINT8 -> {
            if (inScale > 0f) ((value / inScale) + inZeroPoint).roundToInt().coerceIn(0, 255).toByte()
            else value.toByte()
        }
        DataType.INT8 -> {
            if (inScale > 0f) ((value / inScale) + inZeroPoint).roundToInt().coerceIn(-128, 127).toByte()
            else (value - 128).toByte()
        }
        else -> value.toByte()
    }

    private fun copyOutputTile(
        source: TensorBuffer,
        dstRgba: ByteBuffer,
        outW: Int,
        dstX: Int,
        dstY: Int,
        srcX0: Int,
        srcY0: Int,
        validW: Int,
        validH: Int,
    ) {
        val tileOutW = tileInW * scale
        val offsetX = (dstX - srcX0) * scale
        val offsetY = (dstY - srcY0) * scale
        val copyW = validW * scale
        val copyH = validH * scale

        val floatData = if (outType == DataType.FLOAT32) source.readFloat() else null
        val byteData = if (outType != DataType.FLOAT32) source.readInt8() else null

        for (row in 0 until copyH) {
            val ty = offsetY + row
            for (col in 0 until copyW) {
                val tx = offsetX + col
                val tileBase = (ty * tileOutW + tx) * 3
                val dstIdx = ((dstY * scale + row) * outW + (dstX * scale + col)) * 4
                if (floatData != null) {
                    dstRgba.put(dstIdx, floatData[tileBase].roundToInt().coerceIn(0, 255).toByte())
                    dstRgba.put(dstIdx + 1, floatData[tileBase + 1].roundToInt().coerceIn(0, 255).toByte())
                    dstRgba.put(dstIdx + 2, floatData[tileBase + 2].roundToInt().coerceIn(0, 255).toByte())
                } else if (byteData != null) {
                    dstRgba.put(dstIdx, dequantizeChannel(byteData[tileBase]))
                    dstRgba.put(dstIdx + 1, dequantizeChannel(byteData[tileBase + 1]))
                    dstRgba.put(dstIdx + 2, dequantizeChannel(byteData[tileBase + 2]))
                }
                dstRgba.put(dstIdx + 3, 255.toByte())
            }
        }
    }

    private fun dequantizeChannel(rawByte: Byte): Byte {
        val raw = when (outType) {
            DataType.UINT8 -> {
                val q = rawByte.toInt() and 0xFF
                if (outScale > 0f) ((q - outZeroPoint) * outScale).roundToInt() else q
            }
            DataType.INT8 -> {
                val q = rawByte.toInt()
                if (outScale > 0f) ((q - outZeroPoint) * outScale).roundToInt() else q + 128
            }
            else -> 0
        }
        return raw.coerceIn(0, 255).toByte()
    }

    override fun release() {
        inputBuffers.forEach { it.close() }
        outputBuffers.forEach { it.close() }
        compiledModel.close()
        outputBuffer = null
    }

    private fun inspectModel(modelFile: File): ModelMeta {
        val opts = Interpreter.Options().setNumThreads(1)
        Interpreter(modelFile, opts).use { interp ->
            val inTensor = interp.getInputTensor(0)
            val inShape = inTensor.shape()
            val dynamic = inShape.size < 4 || inShape[1] <= 0 || inShape[2] <= 0
            val tileH = if (dynamic) DEFAULT_DYNAMIC_TILE else inShape[1]
            val tileW = if (dynamic) DEFAULT_DYNAMIC_TILE else inShape[2]
            if (dynamic) {
                interp.resizeInput(0, intArrayOf(1, tileH, tileW, 3))
                interp.allocateTensors()
            }
            val outTensor = interp.getOutputTensor(0)
            val outShape = outTensor.shape()
            val modelScale = if (outShape.size >= 3 && tileW > 0) (outShape[2] / tileW).coerceAtLeast(1) else 1
            return ModelMeta(
                tileInH = tileH,
                tileInW = tileW,
                scale = modelScale,
                inType = inTensor.dataType(),
                outType = outTensor.dataType(),
                inScale = inTensor.quantizationParams().scale,
                inZeroPoint = inTensor.quantizationParams().zeroPoint,
                outScale = outTensor.quantizationParams().scale,
                outZeroPoint = outTensor.quantizationParams().zeroPoint,
            )
        }
    }

    private fun createCompiledModel(modelFile: File): CompiledModel {
        val path = modelFile.absolutePath
        val attempts = listOf(
            CompiledModel.Options(Accelerator.NPU, Accelerator.GPU, Accelerator.CPU),
            CompiledModel.Options(Accelerator.GPU, Accelerator.CPU),
            CompiledModel.Options(Accelerator.CPU).apply {
                cpuOptions = CompiledModel.CpuOptions(numThreads = CPU_THREADS)
            },
        )
        var lastError: Throwable? = null
        for (options in attempts) {
            try {
                return CompiledModel.create(path, options)
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw IllegalStateException("Не удалось инициализировать LiteRT модель", lastError)
    }

    private data class ModelMeta(
        val tileInH: Int,
        val tileInW: Int,
        val scale: Int,
        val inType: DataType,
        val outType: DataType,
        val inScale: Float,
        val inZeroPoint: Int,
        val outScale: Float,
        val outZeroPoint: Int,
    )

    companion object {
        private const val DEFAULT_DYNAMIC_TILE = 128
        private const val TILE_OVERLAP = 6
        private const val CPU_THREADS = 4
    }
}

@OptIn(UnstableApi::class)
internal class LiteRtExportEffect(
    private val modelFile: File,
    private val filterValues: VideoFilterValues,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram = try {
        RgbaProcessorShaderProgram(useHdr, filterValues) {
            LiteRtUpscaler(modelFile)
        }
    } catch (error: Exception) {
        throw VideoFrameProcessingException(error)
    }
}
