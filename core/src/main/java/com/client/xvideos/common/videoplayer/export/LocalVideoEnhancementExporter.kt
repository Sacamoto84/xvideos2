package com.client.xvideos.common.videoplayer.export

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.client.xvideos.common.videoplayer.filters.VideoFilterPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Экспорт улучшенной копии локального видеофайла через Media3 Transformer
 * с сохранением результата рядом с исходником и суффиксом выбранного движка.
 */
@OptIn(UnstableApi::class)
internal object LocalVideoEnhancementExporter {
    private const val PROGRESS_POLL_MS = 350L
    private const val MIN_BITRATE = 4_000_000
    private const val MAX_BITRATE = 35_000_000
    private const val DEFAULT_FRAME_RATE = 30

    fun resolveLocalFile(fileUrl: String): File? {
        if (fileUrl.isBlank()) return null
        val file = if (fileUrl.startsWith("file://")) {
            val path = Uri.parse(fileUrl).path ?: return null
            File(path)
        } else if (!fileUrl.contains("://")) {
            File(fileUrl)
        } else {
            return null
        }
        return file.takeIf { it.isFile }
    }

    fun buildOutputFile(source: File, engine: VideoExportEngine): File {
        val parent = source.parentFile ?: File(".")
        val baseName = source.nameWithoutExtension + engine.fileSuffix
        val candidate = File(parent, "$baseName.mp4")
        if (!candidate.exists()) return candidate
        var index = 1
        while (true) {
            val next = File(parent, "${baseName}_$index.mp4")
            if (!next.exists()) return next
            index++
        }
    }

    suspend fun export(
        context: Context,
        source: File,
        engine: VideoExportEngine,
        destination: File? = null,
        onState: (VideoExportState) -> Unit,
    ): File {
        val (durationUs, frameDurationUs) = withContext(Dispatchers.IO) { readVideoTiming(source) }
        val processingProgress = AtomicInteger(0)
        val reportProgress: (Float) -> Unit = { percent ->
            val boundedPercent = percent.coerceIn(0f, 99.9f)
            val updatedTenths = processingProgress.updateAndGet { previous ->
                maxOf(previous, (boundedPercent * 10f).roundToInt())
            }
            onState(VideoExportState.Processing(updatedTenths / 10f))
        }
        val onFrameProgress: (Long, Float) -> Unit = { presentationTimeUs, frameFraction ->
            if (durationUs > 0L) {
                val frameEndUs = presentationTimeUs + (frameDurationUs * frameFraction).toLong()
                reportProgress(frameEndUs.toFloat() * 100f / durationUs.toFloat())
            }
        }
        val filterValues = VideoFilterPreferences.get(context).appliedValues
        val effect: Effect = HeavyGlslExportEffect(filterValues)

        val bitrate = withContext(Dispatchers.IO) { computeTargetBitrate(source) }
        val outputFile = destination ?: buildOutputFile(source, engine)
        outputFile.parentFile?.mkdirs()
        val tmpOutput = File(outputFile.parentFile, ".${outputFile.name}.tmp")
        tmpOutput.delete()

        onState(VideoExportState.Processing(0f))
        try {
            try {
                runTransformer(context, source, tmpOutput, effect, bitrate, MimeTypes.VIDEO_H265) { pct ->
                    reportProgress(pct.toFloat())
                }
            } catch (_: ExportException) {
                tmpOutput.delete()
                runTransformer(context, source, tmpOutput, effect, bitrate, MimeTypes.VIDEO_H264) { pct ->
                    reportProgress(pct.toFloat())
                }
            }

            check(tmpOutput.isFile && tmpOutput.length() > 0L) { "Выходной файл пуст" }
            if (outputFile.exists()) outputFile.delete()
            check(tmpOutput.renameTo(outputFile)) { "Не удалось сохранить итоговый файл" }
            onState(VideoExportState.Completed(outputFile))
            return outputFile
        } catch (error: Throwable) {
            tmpOutput.delete()
            throw error
        }
    }

    private suspend fun runTransformer(
        context: Context,
        source: File,
        output: File,
        effect: Effect,
        bitrate: Int,
        videoMimeType: String,
        onProgress: (Int) -> Unit,
    ) {
        withContext(Dispatchers.Main.immediate) {
            val encoderSettings = VideoEncoderSettings.Builder()
                .setBitrate(bitrate)
                .build()
            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(encoderSettings)
                .setEnableFallback(true)
                .build()
            val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(source.toUri()))
                .setEffects(Effects(emptyList(), listOf(effect)))
                .build()

            coroutineScope {
                val transformer = Transformer.Builder(context)
                    .setEncoderFactory(encoderFactory)
                    .setVideoMimeType(videoMimeType)
                    .setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET)
                    .build()

                val pollJob = launch {
                    val holder = ProgressHolder()
                    while (true) {
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(holder.progress.coerceIn(0, 99))
                        }
                        delay(PROGRESS_POLL_MS)
                    }
                }
                try {
                    transformer.awaitExport(editedMediaItem, output)
                } finally {
                    pollJob.cancel()
                }
            }
        }
    }

    private fun readVideoTiming(source: File): VideoTiming {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(source.absolutePath)
            val format = (0 until extractor.trackCount)
                .asSequence()
                .map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }
            val durationUs = format?.getLong(MediaFormat.KEY_DURATION) ?: 0L
            val frameRate = format?.getInteger(MediaFormat.KEY_FRAME_RATE, DEFAULT_FRAME_RATE)
                ?.takeIf { it in 1..120 } ?: DEFAULT_FRAME_RATE
            VideoTiming(durationUs, 1_000_000L / frameRate)
        } finally {
            extractor.release()
        }
    }

    private data class VideoTiming(val durationUs: Long, val frameDurationUs: Long)

    private fun computeTargetBitrate(source: File): Int {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(source.absolutePath)
            var width = 1280
            var height = 720
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    width = format.getInteger(MediaFormat.KEY_WIDTH)
                    height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    break
                }
            }
            (width * height * 12).coerceIn(MIN_BITRATE, MAX_BITRATE)
        } catch (_: Exception) {
            12_000_000
        } finally {
            extractor.release()
        }
    }

    private suspend fun Transformer.awaitExport(item: EditedMediaItem, output: File): ExportResult =
        suspendCancellableCoroutine { continuation ->
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (continuation.isActive) continuation.resume(exportResult)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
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
}
