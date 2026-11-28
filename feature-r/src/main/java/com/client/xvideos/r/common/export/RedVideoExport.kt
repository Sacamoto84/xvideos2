package com.client.xvideos.r.common.export

import android.content.Context
import android.graphics.Matrix
import android.media.MediaFormat
import android.media.metrics.LogSessionId
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.MatrixTransformation
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
internal suspend fun exportRedVideo(
    context: Context,
    source: File,
    output: File,
    model: RifeExportModel,
    onProgress: (Int) -> Unit,
) {
    val input = withContext(Dispatchers.IO) {
        val format = withVideoTrack(source) { _, _, track -> track }
        val width = format.getInteger(MediaFormat.KEY_WIDTH)
        val height = format.getInteger(MediaFormat.KEY_HEIGHT)
        require(width in 1..1920 && height in 1..1920 && width * height <= 1920 * 1080) {
            "Экспорт поддерживает SDR-видео до 1080p"
        }
        val colorTransfer = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        require(colorTransfer != MediaFormat.COLOR_TRANSFER_ST2084 && colorTransfer != MediaFormat.COLOR_TRANSFER_HLG) {
            "Экспорт HDR пока недоступен"
        }
        val durationUs = format.getLong(MediaFormat.KEY_DURATION, 0L)
        require(durationUs > 0L) { "Не удалось определить длительность видео" }
        when (model) {
            RifeExportModel.SMOOTH_MOTION -> Unit
            RifeExportModel.ANVIL -> require(AnvilEngine.isSupported()) { "ANVIL‑S требует поддерживаемый NPU MediaTek" }
            else -> RifeEngine.prepare(context, model)
        }
        ExportInput(width, height, durationUs)
    }

    val result = withContext(Dispatchers.Main.immediate) {
        val outputSize = exportSize(input.width, input.height, model.maxOutputSide)
        val settings = VideoEncoderSettings.Builder()
            .setBitrate((outputSize.width * outputSize.height * 13).coerceIn(1_000_000, 27_000_000))
            .build()
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(settings)
            .setEnableFallback(false)
            .build()
        val videoEffects = buildList<GlEffect> {
            model.maxOutputSide?.let { maxSide ->
                add(object : MatrixTransformation {
                    private val identity = Matrix()

                    override fun configure(inputWidth: Int, inputHeight: Int): Size =
                        exportSize(inputWidth, inputHeight, maxSide)

                    override fun getMatrix(presentationTimeUs: Long): Matrix = identity
                })
            }
            add(Video120Effect(input.durationUs, model))
        }
        val export = EditedMediaItem.Builder(MediaItem.fromUri(source.toUri()))
            .setEffects(Effects(emptyList(), videoEffects))
            .build()
        coroutineScope {
            val transformer = Transformer.Builder(context)
                .setEncoderFactory(object : Codec.EncoderFactory by encoderFactory {
                    override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec =
                        encoderFactory.createForVideoEncoding(
                            format.buildUpon().setFrameRate(RIFE_EXPORT_FPS.toFloat()).build(),
                            logSessionId,
                        )
                })
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET)
                .build()
            val poll = launch {
                val progress = ProgressHolder()
                while (true) {
                    if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progress.progress.coerceAtMost(99))
                    }
                    delay(500)
                }
            }
            try {
                transformer.awaitExport(export, output)
            } finally {
                poll.cancel()
            }
        }
    }

    val expected = (input.durationUs * RIFE_EXPORT_FPS + 999_999) / 1_000_000
    check(result.videoFrameCount > 0 && abs(result.videoFrameCount - expected) <= 2L) {
        "Экспорт записал ${result.videoFrameCount} кадров вместо ожидаемых $expected"
    }
}

@OptIn(UnstableApi::class)
private suspend fun Transformer.awaitExport(item: EditedMediaItem, output: File): ExportResult =
    suspendCancellableCoroutine { continuation ->
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                if (continuation.isActive) continuation.resume(exportResult)
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                if (continuation.isActive) continuation.resumeWithException(exportException)
            }
        }
        addListener(listener)
        try {
            start(item, output.absolutePath)
            continuation.invokeOnCancellation { cancel() }
        } catch (error: Exception) {
            if (continuation.isActive) continuation.resumeWithException(error)
        }
    }

private data class ExportInput(val width: Int, val height: Int, val durationUs: Long)

private fun exportSize(width: Int, height: Int, maxSide: Int?): Size {
    val sourceSide = maxOf(width, height)
    if (maxSide == null || sourceSide <= maxSide) return Size(width, height)
    val scale = maxSide.toDouble() / sourceSide
    return Size(
        (width * scale / 2).roundToInt().coerceAtLeast(1) * 2,
        (height * scale / 2).roundToInt().coerceAtLeast(1) * 2,
    )
}
