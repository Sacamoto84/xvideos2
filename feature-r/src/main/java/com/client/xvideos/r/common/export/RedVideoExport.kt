package com.client.xvideos.r.common.export

import android.content.Context
import android.media.MediaFormat
import android.media.metrics.LogSessionId
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.client.xvideos.common.videoplayer.filters.createVideoFilterEffect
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

@OptIn(UnstableApi::class)
internal suspend fun exportRedVideo(
    context: Context,
    source: File,
    output: File,
    model: RedExportModel,
    openSvpFlowOptions: OpenSvpFlowOptions,
    interpolationFps: Int = 0,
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
            RedExportModel.REALTIME -> Unit
            RedExportModel.SMOOTH_MOTION -> Unit
            RedExportModel.OPEN_SVPFLOW -> {
                require(OpenSvpFlowOptions.isSupported(context)) { "OpenSVPFlow требует ARM64 и OpenGL ES 3.0" }
                require(!openSvpFlowOptions.gpu || OpenSvpFlowOptions.gpuAvailable()) { "Для экспорта на GPU требуется OpenCL" }
            }
            else -> error("Этот профиль доступен только для готовых копий")
        }
        ExportInput(width, height, durationUs)
    }

    val result = withContext(Dispatchers.Main.immediate) {
        val settings = VideoEncoderSettings.Builder()
            .setBitrate((input.width * input.height * 13).coerceIn(1_000_000, 27_000_000))
            .build()
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(settings)
            .setEnableFallback(false)
            .build()
        val effects = buildList {
            if (interpolationFps > 0) add(Video120Effect(input.durationUs, RedExportModel.SMOOTH_MOTION, openSvpFlowOptions, interpolationFps))
            add(createVideoFilterEffect(context, allowCas = true))
        }
        val export = EditedMediaItem.Builder(MediaItem.fromUri(source.toUri()))
            .setEffects(Effects(emptyList(), effects))
            .build()
        coroutineScope {
            val transformer = Transformer.Builder(context)
                .setEncoderFactory(object : Codec.EncoderFactory by encoderFactory {
                    override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec =
                        encoderFactory.createForVideoEncoding(
                            format.buildUpon().setFrameRate((interpolationFps.takeIf { it > 0 } ?: format.frameRate).toFloat()).build(),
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

    if (interpolationFps > 0) {
        val expected = (input.durationUs * interpolationFps + 999_999) / 1_000_000
        check(result.videoFrameCount > 0 && abs(result.videoFrameCount - expected) <= 2L) {
            "Экспорт записал ${result.videoFrameCount} кадров вместо ожидаемых $expected"
        }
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
