package com.client.xvideos.l.ui.screens.screenFullScreen.model

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import androidx.annotation.Keep
import androidx.compose.ui.unit.IntSize
import coil3.Image
import coil3.toBitmap
import com.client.xvideos.l.model.Waifu2xNoiseLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.math.sqrt

private const val scale = 2

internal fun waifu2xInputSize(width: Int, height: Int, maxOutputMegapixels: Int?): IntSize {
    if (maxOutputMegapixels == null) return IntSize(width, height)
    val maxInputPixels = maxOutputMegapixels * 1_000_000L / (scale * scale)
    val ratio = sqrt(maxInputPixels.toDouble() / (width.toLong() * height)).coerceAtMost(1.0)
    val scaledWidth = (width * ratio).toInt().coerceIn(1, maxInputPixels.toInt().coerceAtLeast(1))
    val scaledHeight = (height * ratio).toInt().coerceIn(1, (maxInputPixels / scaledWidth).toInt().coerceAtLeast(1))
    return IntSize(scaledWidth, scaledHeight)
}

internal object LWaifu2x {
    private const val tileSize = 128
    private const val padding = 7
    private const val cacheLimit = 96L * 1024 * 1024
    private val job = Mutex()

    suspend fun enhance(
        context: Context,
        source: Any,
        image: Image,
        maxOutputMegapixels: Int? = null,
        noiseLevel: Waifu2xNoiseLevel = Waifu2xNoiseLevel.Level1,
        onProgress: (Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        job.withLock {
            val directory = File(context.cacheDir, "l-waifu2x")
            check(directory.isDirectory || directory.mkdirs()) { "Не удалось открыть кеш waifu2x" }
            val size = waifu2xInputSize(image.width, image.height, maxOutputMegapixels)
            val modelVersion = "upconv7-anime-noise${noiseLevel.value}-x2-v4"
            val sourceKey = if (source is File) "$source:${source.length()}:${source.lastModified()}" else source.toString()
            val key = MessageDigest.getInstance("SHA-256")
                .digest("$modelVersion:$size:$sourceKey".toByteArray())
                .joinToString("") { "%02x".format(it) }
            val destination = File(directory, "$key.png")
            if (destination.isFile && destination.length() > 0) {
                destination.setLastModified(System.currentTimeMillis())
                return@withLock destination
            }

            val input = image.toBitmap()
            val softwareInput = prepareInput(input, size)
            val result = try {
                try {
                    enhanceBitmap(context.assets, softwareInput, noiseLevel, useGpu = true, onProgress)
                } catch (_: InferenceException) {
                    onProgress(0)
                    enhanceBitmap(context.assets, softwareInput, noiseLevel, useGpu = false, onProgress)
                }
            } finally {
                if (softwareInput !== input) softwareInput.recycle()
            }
            try {
                save(destination, result)
            } finally {
                result.recycle()
            }
            trimCache(directory, destination)
            destination
        }
    }

    private fun prepareInput(input: Bitmap, size: IntSize): Bitmap {
        val bounded = if (input.width != size.width || input.height != size.height) {
            Bitmap.createScaledBitmap(input, size.width, size.height, true)
        } else {
            input
        }
        if (bounded.config != Bitmap.Config.HARDWARE) return bounded
        try {
            return bounded.copy(Bitmap.Config.ARGB_8888, false)
                ?: throw IOException("Не удалось прочитать пиксели картинки")
        } finally {
            if (bounded !== input) bounded.recycle()
        }
    }

    private suspend fun enhanceBitmap(
        assets: AssetManager,
        input: Bitmap,
        noiseLevel: Waifu2xNoiseLevel,
        useGpu: Boolean,
        onProgress: (Int) -> Unit,
    ): Bitmap {
        val handle = LWaifu2xNative.create(assets, noiseLevel.value, useGpu)
        if (handle == 0L) throw InferenceException()
        try {
            val width = input.width
            val height = input.height
            val paddedSide = tileSize + 2 * padding
            val source = IntArray(paddedSide * paddedSide)
            val tile = IntArray(paddedSide * paddedSide)
            val resultTile = IntArray(tileSize * tileSize * scale * scale)
            val total = ((width + tileSize - 1) / tileSize) * ((height + tileSize - 1) / tileSize)
            var completed = 0
            val output = Bitmap.createBitmap(width * scale, height * scale, Bitmap.Config.ARGB_8888)
            try {
                for (y in 0 until height step tileSize) {
                    for (x in 0 until width step tileSize) {
                        currentCoroutineContext().ensureActive()
                        val tileWidth = minOf(tileSize, width - x)
                        val tileHeight = minOf(tileSize, height - y)
                        val tileStride = tileWidth + 2 * padding
                        val sourceLeft = (x - padding).coerceAtLeast(0)
                        val sourceTop = (y - padding).coerceAtLeast(0)
                        val sourceWidth = minOf(x + tileWidth + padding, width) - sourceLeft
                        val sourceHeight = minOf(y + tileHeight + padding, height) - sourceTop
                        input.getPixels(source, 0, sourceWidth, sourceLeft, sourceTop, sourceWidth, sourceHeight)
                        for (row in 0 until tileHeight + 2 * padding) {
                            val sourceRow = (y + row - padding - sourceTop).coerceIn(0, sourceHeight - 1) * sourceWidth
                            for (column in 0 until tileStride) {
                                val sourceColumn = (x + column - padding - sourceLeft).coerceIn(0, sourceWidth - 1)
                                tile[row * tileStride + column] = source[sourceRow + sourceColumn]
                            }
                        }
                        if (!LWaifu2xNative.upscaleTile(handle, tile, tileWidth, tileHeight, resultTile)) {
                            throw InferenceException()
                        }
                        output.setPixels(
                            resultTile, 0, tileWidth * scale, x * scale, y * scale,
                            tileWidth * scale, tileHeight * scale,
                        )
                        onProgress(++completed * 100 / total)
                    }
                }
                return output
            } catch (failure: Throwable) {
                output.recycle()
                throw failure
            }
        } finally {
            LWaifu2xNative.destroy(handle)
        }
    }

    private suspend fun save(destination: File, result: Bitmap) {
        val temporary = File.createTempFile("waifu2x-", ".tmp", destination.parentFile)
        try {
            temporary.outputStream().buffered().use {
                if (!result.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("Не удалось сохранить результат")
            }
            currentCoroutineContext().ensureActive()
            Files.move(
                temporary.toPath(), destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            temporary.delete()
        }
    }

    private fun trimCache(directory: File, keep: File) {
        var space = cacheLimit - keep.length()
        directory.listFiles { file -> file.extension == "png" && file != keep }
            ?.sortedByDescending(File::lastModified)
            ?.forEach { file ->
                if (file.length() <= space) space -= file.length() else file.delete()
            }
    }

    private class InferenceException : IOException("Не удалось обработать картинку в waifu2x")
}

@Keep
internal object LWaifu2xNative {
    init {
        System.loadLibrary("lwaifu2x")
    }

    external fun create(assets: AssetManager, noiseLevel: Int, useGpu: Boolean): Long
    external fun destroy(handle: Long)
    external fun upscaleTile(handle: Long, source: IntArray, width: Int, height: Int, target: IntArray): Boolean
}
