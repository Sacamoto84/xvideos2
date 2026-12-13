package com.client.xvideos.common.coil

import android.graphics.Bitmap
import android.os.Build
import coil3.ComponentRegistry
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.util.component1
import coil3.util.component2
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8
import org.aomedia.avif.android.AvifDecoder
import java.nio.ByteBuffer
import kotlin.math.roundToInt

internal fun ComponentRegistry.Builder.addAvifDecoder() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) add(LegacyAvifDecoder.factory)
}

private class LegacyAvifDecoder(
    private val source: ImageSource,
    private val options: Options,
) : Decoder {

    @OptIn(ExperimentalCoilApi::class)
    override suspend fun decode(): DecodeResult = decodeSlots.withPermit {
        val encoded = source.source().readByteArray().toDirectBuffer()
        val length = encoded.remaining()
        val info = AvifDecoder.Info()
        check(AvifDecoder.getInfo(encoded, length, info) && info.width > 0 && info.height > 0) {
            "Invalid AVIF header"
        }

        val (dstWidth, dstHeight) = DecodeUtils.computeDstSize(
            info.width, info.height, options.size, options.scale, options.maxBitmapSize,
        )
        val multiplier = DecodeUtils.computeSizeMultiplier(
            info.width, info.height, dstWidth, dstHeight, options.scale, options.maxBitmapSize,
        ).let { if (options.precision == Precision.INEXACT) it.coerceAtMost(1.0) else it }
        val width = (info.width * multiplier).roundToInt().coerceAtLeast(1)
        val height = (info.height * multiplier).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (!AvifDecoder.decode(encoded, length, bitmap, DECODE_THREADS)) {
            bitmap.recycle()
            error("Could not decode AVIF image")
        }
        DecodeResult(bitmap.asImage(), isSampled = width != info.width || height != info.height)
    }

    companion object {
        private const val DECODE_THREADS = 1
        private const val MAX_HEADER_BYTES = 64 * 1024
        private val fileType = "ftyp".encodeUtf8()
        private val decodeSlots = Semaphore(4)

        val factory = Decoder.Factory { result, options, _ ->
            if (result.source.source().isAvif()) LegacyAvifDecoder(result.source, options) else null
        }

        private fun BufferedSource.isAvif(): Boolean {
            if (!rangeEquals(4L, fileType)) return false
            // Проверяем весь бокс ftyp: признак AVIF может быть в списке совместимых форматов.
            val boxSize = peek().readInt().toLong() and 0xFFFF_FFFFL
            if (boxSize !in 16L..MAX_HEADER_BYTES.toLong() || !request(boxSize)) return false
            return AvifDecoder.isAvifImage(peek().readByteArray(boxSize).toDirectBuffer())
        }

        private fun ByteArray.toDirectBuffer(): ByteBuffer = ByteBuffer.allocateDirect(size).apply {
            put(this@toDirectBuffer)
            position(0)
        }
    }
}
