package com.client.xvideos.r.common.export

import com.client.xvideos.common.videoplayer.util.intOrDefault
import com.client.xvideos.common.videoplayer.util.longOrDefault
import android.content.Context
import android.media.MediaFormat
import android.media.metrics.LogSessionId
import android.os.Handler
import android.os.HandlerThread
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
        withVideoTrack(source) { extractor, index, format ->
            val width = format.getInteger(MediaFormat.KEY_WIDTH)
            val height = format.getInteger(MediaFormat.KEY_HEIGHT)
            require(width in 1..1920 && height in 1..1920 && width * height <= 1920 * 1080) {
                "Экспорт поддерживает SDR-видео до 1080p"
            }
            val colorTransfer = format.intOrDefault(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            require(colorTransfer != MediaFormat.COLOR_TRANSFER_ST2084 && colorTransfer != MediaFormat.COLOR_TRANSFER_HLG) {
                "Экспорт HDR пока недоступен"
            }
            val durationUs = format.longOrDefault(MediaFormat.KEY_DURATION, 0L)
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
            val sourceFps = if (interpolationFps > 0) {
                readVideoFrameRate(extractor, index, format, durationUs) { ensureActive() }
            } else null
            ExportInput(width, height, durationUs, resolveExportInterpolationFps(interpolationFps, sourceFps, durationUs))
        }
    }

    val exportThread = HandlerThread("RedVideoExport").apply { start() }
    val result = try {
        withContext(Handler(exportThread.looper).asCoroutineDispatcher()) {
            runRedTransformer(context, source, output, input, openSvpFlowOptions, onProgress)
        }
    } finally {
        exportThread.quitSafely()
    }

    if (input.interpolationFps > 0) {
        val expected = (input.durationUs * input.interpolationFps + 999_999) / 1_000_000
        check(result.videoFrameCount > 0 && abs(result.videoFrameCount - expected) <= 2L) {
            "Экспорт записал ${result.videoFrameCount} кадров вместо ожидаемых $expected"
        }
    }
}

@OptIn(UnstableApi::class)
private suspend fun runRedTransformer(
    context: Context,
    source: File,
    output: File,
    input: ExportInput,
    openSvpFlowOptions: OpenSvpFlowOptions,
    onProgress: (Int) -> Unit,
): ExportResult {
    val interpolationFps = input.interpolationFps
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
    return coroutineScope {
        val transformer = Transformer.Builder(context)
            .setEncoderFactory(object : Codec.EncoderFactory by encoderFactory {
                override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec =
                    encoderFactory.createForVideoEncoding(
                        if (interpolationFps > 0) format.buildUpon().setFrameRate(interpolationFps.toFloat()).build()
                        else format,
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
                    withContext(Dispatchers.Main.immediate) {
                        onProgress(progress.progress.coerceAtMost(99))
                    }
                }
                delay(500)
            }
        }
        try {
            transformer.awaitExport(export, output)
        } catch (cancelled: CancellationException) {
            // Media3 waits for its codecs to stop and requires its application looper.
            try {
                transformer.cancel()
            } catch (error: RuntimeException) {
                cancelled.addSuppressed(error)
            }
            throw cancelled
        } finally {
            poll.cancel()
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
        } catch (error: Exception) {
            if (continuation.isActive) continuation.resumeWithException(error)
        }
    }

internal fun resolveExportInterpolationFps(requestedFps: Int, sourceFps: Double?, durationUs: Long): Int {
    if (requestedFps <= 0 || sourceFps == null) return 0
    // Track duration is represented in whole microseconds.
    val roundingTolerance = requestedFps.toDouble() / durationUs
    return if (sourceFps + roundingTolerance < requestedFps) requestedFps else 0
}

private data class ExportInput(val width: Int, val height: Int, val durationUs: Long, val interpolationFps: Int)
