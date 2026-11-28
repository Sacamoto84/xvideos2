package com.client.xvideos.r.common.export

import android.content.Context
import android.os.Build
import androidx.annotation.Keep
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.BuiltinNpuAcceleratorProvider
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.NpuCompatibilityChecker
import com.google.ai.edge.litert.TensorBuffer
import com.google.ai.edge.litert.TensorBufferType
import java.nio.ByteBuffer
import java.util.Properties
import timber.log.Timber

internal class AnvilEngine private constructor(
    private val environment: Environment,
    private val model: CompiledModel,
    private val inputs: List<TensorBuffer>,
    private val outputs: List<TensorBuffer>,
    val residualScale: Float,
    val residualZeroPoint: Int,
) : AutoCloseable {
    private var nativeNanos = 0L
    private var frames = 0

    fun run(input: ByteArray): ByteArray {
        inputs.single().writeInt8(input)
        model.run(inputs, outputs)
        nativeNanos += model.lastNativeInferenceDurationNanoseconds
        frames++
        return outputs.single().readInt8().also { check(it.size == SIDE * SIDE * 3) }
    }

    override fun close() {
        if (frames > 0) Timber.i("ANVIL-S generated %d frames, mean inference %.2f ms", frames, nativeNanos / 1e6 / frames)
        inputs.forEach(TensorBuffer::close)
        outputs.forEach(TensorBuffer::close)
        try {
            model.close()
        } finally {
            environment.close()
        }
    }

    companion object {
        const val SIDE = 384
        private const val MODEL = "anvil/anvil-s-int8.tflite"

        fun isSupported(): Boolean = Build.VERSION.SDK_INT >= 31 &&
            Build.SUPPORTED_ABIS.contains("arm64-v8a") && NpuCompatibilityChecker.Mediatek.isDeviceSupported()

        fun open(context: Context): AnvilEngine {
            val quantization = Properties().apply {
                context.assets.open("anvil/quantization.properties").use(::load)
            }
            val scale = quantization.getProperty("residual.scale").toFloat()
            val zeroPoint = quantization.getProperty("residual.zeroPoint").toInt()
            val provider = BuiltinNpuAcceleratorProvider(context, NpuCompatibilityChecker.Mediatek)
            val nativeLibraryDir = context.applicationInfo.nativeLibraryDir
            val environment = Environment.create(
                context, provider, mapOf(
                    Environment.Option.CompilerPluginLibraryDir to nativeLibraryDir,
                    Environment.Option.DispatchLibraryDir to nativeLibraryDir,
                ),
            )
            var model: CompiledModel? = null
            var inputs = emptyList<TensorBuffer>()
            var outputs = emptyList<TensorBuffer>()
            try {
                val compiled = CompiledModel.create(context.assets, MODEL, CompiledModel.Options(Accelerator.NPU), environment)
                model = compiled
                val inputTypes = compiled.getInputBufferRequirements("/Pad_output_0").supportedTypes
                val outputTypes = compiled.getOutputBufferRequirements("/out_conv/Conv_output_0").supportedTypes
                val neuronTypes = setOf(TensorBufferType.Ahwb, TensorBufferType.DmaBuf)
                check(inputTypes.any(neuronTypes::contains) && outputTypes.any(neuronTypes::contains)) {
                    "LiteRT не запустил ANVIL‑S на NPU MediaTek"
                }
                inputs = compiled.createInputBuffers()
                outputs = compiled.createOutputBuffers()
                return AnvilEngine(environment, compiled, inputs, outputs, scale, zeroPoint)
            } catch (error: Throwable) {
                inputs.forEach { runCatching(it::close) }
                outputs.forEach { runCatching(it::close) }
                runCatching { model?.close() }
                runCatching { environment.close() }
                throw error
            }
        }
    }
}

@Keep
internal object AnvilMotion {
    init {
        System.loadLibrary("rife_android")
    }

    external fun create(width: Int, height: Int): Long
    external fun destroy(handle: Long)
    external fun estimate(handle: Long, before: ByteBuffer, after: ByteBuffer, vectors: ByteBuffer): Boolean
    external fun packInput(atlas: ByteBuffer, input: ByteArray)
    external fun packResidual(residual: ByteArray, texture: ByteBuffer)
}
