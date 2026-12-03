package com.client.xvideos.l.ui.screens.screenFullScreen.model

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.Keep
import coil3.Image
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer

internal object LImageEnhancement {
    private const val previewSide = 256
    private const val rowsPerBatch = 64
    private val job = Mutex()
    private val sessions = mutableMapOf<LPictureEnhancementMode, OrtSession>()

    suspend fun render(context: Context, image: Image, settings: LPictureEnhancementSettings): Bitmap =
        withContext(Dispatchers.Default) {
            job.withLock {
                val input = image.toBitmap()
                val pixels = if (input.config == Bitmap.Config.HARDWARE) {
                    checkNotNull(input.copy(Bitmap.Config.ARGB_8888, false))
                } else {
                    input
                }
                try {
                    val preview = preview(pixels)
                    val options = settings.options
                    val parameters = when (settings.mode) {
                        LPictureEnhancementMode.Off -> error("Image enhancement is disabled")
                        LPictureEnhancementMode.Clahe ->
                            LImageEnhancementNative.clahe(preview, options.clip / 100f)
                        LPictureEnhancementMode.AdaptiveLut, LPictureEnhancementMode.SvdLut ->
                            predict(context, settings.mode, preview)
                    }
                    currentCoroutineContext().ensureActive()
                    apply(pixels, settings.mode, options, parameters)
                } finally {
                    if (pixels !== input) pixels.recycle()
                }
            }
        }

    private fun preview(input: Bitmap): IntArray {
        val scaled = Bitmap.createScaledBitmap(input, previewSide, previewSide, true)
        try {
            return IntArray(previewSide * previewSide).also {
                scaled.getPixels(it, 0, previewSide, 0, 0, previewSide, previewSide)
            }
        } finally {
            if (scaled !== input) scaled.recycle()
        }
    }

    private fun predict(context: Context, mode: LPictureEnhancementMode, preview: IntArray): FloatArray {
        val env = OrtEnvironment.getEnvironment()
        val session = sessions.getOrPut(mode) {
            val asset = if (mode == LPictureEnhancementMode.AdaptiveLut) "adaptive-lut.onnx" else "svdlut.onnx"
            val model = context.assets.open("image-enhancement/$asset").use { it.readBytes() }
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(2)
                env.createSession(model, options)
            }
        }
        val channels = FloatArray(preview.size * 3)
        preview.forEachIndexed { index, color ->
            channels[index] = (color ushr 16 and 255) / 255f
            channels[preview.size + index] = (color ushr 8 and 255) / 255f
            channels[2 * preview.size + index] = (color and 255) / 255f
        }
        val shape = longArrayOf(1, 3, previewSide.toLong(), previewSide.toLong())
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
        val extra = if (mode == LPictureEnhancementMode.Clahe) options.vibrance / 100f else options.spatial / 100f
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            for (top in 0 until height step rowsPerBatch) {
                currentCoroutineContext().ensureActive()
                val count = minOf(rowsPerBatch, height - top)
                input.getPixels(rows, 0, width, 0, top, width, count)
                check(LImageEnhancementNative.applyRows(
                    mode.nativeId, rows, parameters, width, height, top, count,
                    options.strength / 100f, options.protectTones, extra,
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

@Keep
internal object LImageEnhancementNative {
    init {
        System.loadLibrary("lwaifu2x")
    }

    external fun clahe(pixels: IntArray, clipLimit: Float): FloatArray
    external fun applyRows(
        mode: Int, rows: IntArray, parameters: FloatArray, width: Int,
        height: Int, startRow: Int, rowCount: Int, strength: Float, protect: Boolean, extra: Float,
    ): Boolean
}
