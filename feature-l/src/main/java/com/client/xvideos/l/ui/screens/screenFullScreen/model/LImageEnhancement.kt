package com.client.xvideos.l.ui.screens.screenFullScreen.model

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.unit.IntSize
import androidx.annotation.Keep
import coil3.Image
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.nio.FloatBuffer

internal object LImageEnhancement {
    private const val previewSide = 256
    private const val portraitPreviewSide = 224
    private const val rowsPerBatch = 64
    private const val softwareCopyLimit = 16 * 1024 * 1024
    private val job = Mutex()
    private val sessions = mutableMapOf<LPictureEnhancementMode, OrtSession>()
    private var lastInput: InputAnalysis? = null

    private class InputAnalysis(input: Bitmap, val generation: Int) {
        val bitmap = WeakReference(input)
        var softwareCopy: Bitmap? = null
        var parameters: PreparedParameters? = null
    }

    private data class AnalysisSettings(
        val mode: LPictureEnhancementMode,
        val clip: Int? = null,
        val shadows: Int? = null,
        val highlights: Int? = null,
    )

    private data class PreparedParameters(
        val settings: AnalysisSettings,
        val values: FloatArray,
    )

    suspend fun render(context: Context, image: Image, settings: LPictureEnhancementSettings): Bitmap =
        withContext(Dispatchers.Default) {
            job.withLock {
                val input = image.toBitmap()
                val generation = input.generationId
                val cached = lastInput
                val inputAnalysis = if (cached?.bitmap?.get() === input && cached.generation == generation) {
                    cached
                } else {
                    cached?.softwareCopy?.recycle()
                    InputAnalysis(input, generation).also { lastInput = it }
                }
                val pixels = if (input.isHardwareBitmap()) {
                    inputAnalysis.softwareCopy ?: checkNotNull(input.copy(Bitmap.Config.ARGB_8888, false)).also {
                        if (it.allocationByteCount <= softwareCopyLimit) inputAnalysis.softwareCopy = it
                    }
                } else {
                    input
                }
                try {
                    val side = if (settings.mode.portrait) portraitPreviewSide else previewSide
                    val options = settings.options
                    val analysis = when (settings.mode) {
                        LPictureEnhancementMode.Clahe -> AnalysisSettings(settings.mode, clip = options.clip)
                        LPictureEnhancementMode.GuidedTone ->
                            AnalysisSettings(settings.mode, shadows = options.shadows, highlights = options.highlights)
                        else -> AnalysisSettings(settings.mode)
                    }
                    val preparedParameters = inputAnalysis.parameters
                    val parameters = if (preparedParameters?.settings == analysis) {
                        preparedParameters.values
                    } else {
                        val values = when (settings.mode) {
                            LPictureEnhancementMode.Off -> error("Image enhancement is disabled")
                            LPictureEnhancementMode.Clahe ->
                                LImageEnhancementNative.clahe(preview(pixels, IntSize(side, side)), options.clip / 100f)
                            LPictureEnhancementMode.GuidedTone ->
                                prepareGuidedTone(pixels, options.shadows, options.highlights)
                            LPictureEnhancementMode.ZeroDce -> {
                                val size = boundedSize(
                                    pixels, (maxOf(pixels.width, pixels.height) / 12).coerceIn(1, 256),
                                )
                                floatArrayOf(size.width.toFloat(), size.height.toFloat()) +
                                    predict(context, settings.mode, pixels, size)
                            }
                            else -> predict(context, settings.mode, pixels, IntSize(side, side))
                        }
                        inputAnalysis.parameters = PreparedParameters(analysis, values)
                        values
                    }
                    currentCoroutineContext().ensureActive()
                    apply(pixels, settings.mode, options, parameters)
                } finally {
                    if (pixels !== input && pixels !== inputAnalysis.softwareCopy) pixels.recycle()
                }
            }
        }

    private fun boundedSize(input: Bitmap, longestSide: Int): IntSize {
        val longest = maxOf(input.width, input.height)
        val scale = minOf(1f, longestSide.toFloat() / longest)
        return IntSize(
            (input.width * scale).toInt().coerceAtLeast(1),
            (input.height * scale).toInt().coerceAtLeast(1),
        )
    }

    private fun prepareGuidedTone(input: Bitmap, shadows: Int, highlights: Int): FloatArray {
        val size = boundedSize(input, 448)
        return LImageEnhancementNative.prepareGuidedTone(
            preview(input, size), size.width, size.height, shadows / 100f, highlights / 100f,
        )
    }

    private fun preview(input: Bitmap, size: IntSize): IntArray {
        val scaled = Bitmap.createScaledBitmap(input, size.width, size.height, true)
        try {
            return IntArray(size.width * size.height).also {
                scaled.getPixels(it, 0, size.width, 0, 0, size.width, size.height)
            }
        } finally {
            if (scaled !== input) scaled.recycle()
        }
    }

    private fun predict(context: Context, mode: LPictureEnhancementMode, input: Bitmap, size: IntSize): FloatArray {
        val env = OrtEnvironment.getEnvironment()
        val session = sessions.getOrPut(mode) {
            if (mode.portrait) {
                // Keep one ResNet in memory when switching between portrait weights.
                sessions.keys.firstOrNull { it.portrait }?.let { sessions.remove(it)?.close() }
            }
            val asset = checkNotNull(mode.asset)
            val model = context.assets.open("image-enhancement/$asset").use { it.readBytes() }
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(2)
                env.createSession(model, options)
            }
        }
        val preview = preview(input, size)
        val channels = FloatArray(preview.size * 3)
        preview.forEachIndexed { index, color ->
            channels[index] = (color ushr 16 and 255) / 255f
            channels[preview.size + index] = (color ushr 8 and 255) / 255f
            channels[2 * preview.size + index] = (color and 255) / 255f
        }
        val shape = longArrayOf(1, 3, size.height.toLong(), size.width.toLong())
        OnnxTensor.createTensor(env, FloatBuffer.wrap(channels), shape).use { tensor ->
            session.run(mapOf("image" to tensor)).use { result ->
                val buffer = (result[0] as OnnxTensor).floatBuffer
                return FloatArray(buffer.remaining()).also { buffer.get(it) }
            }
        }
    }

    private suspend fun apply(
        input: Bitmap,
        mode: LPictureEnhancementMode,
        options: LPictureEnhancementOptions,
        parameters: FloatArray,
    ): Bitmap {
        val (width, height) = input.width to input.height
        val rows = IntArray(width * minOf(height, rowsPerBatch))
        val vibrance = options.vibrance / 100f
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            for (top in 0 until height step rowsPerBatch) {
                currentCoroutineContext().ensureActive()
                val count = minOf(rowsPerBatch, height - top)
                input.getPixels(rows, 0, width, 0, top, width, count)
                check(LImageEnhancementNative.applyRows(
                    mode.nativeId, rows, parameters, width, height, top, count,
                    options.strength / 100f, options.protectTones, vibrance,
                ))
                result.setPixels(rows, 0, width, 0, top, width, count)
            }
            return result
        } catch (failure: Throwable) {
            result.recycle()
            throw failure
        }
    }
}

internal fun Bitmap.isHardwareBitmap(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && config == Bitmap.Config.HARDWARE

@Keep
internal object LImageEnhancementNative {
    init {
        System.loadLibrary("lwaifu2x")
    }

    external fun clahe(pixels: IntArray, clipLimit: Float): FloatArray
    external fun prepareGuidedTone(
        pixels: IntArray, width: Int, height: Int, shadows: Float, highlights: Float,
    ): FloatArray
    external fun applyRows(
        mode: Int, rows: IntArray, parameters: FloatArray, width: Int,
        height: Int, startRow: Int, rowCount: Int, strength: Float, protect: Boolean, vibrance: Float,
    ): Boolean
}
