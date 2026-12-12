package com.client.xvideos.r.common.export

import com.client.xvideos.common.videoplayer.util.intOrDefault
import com.client.xvideos.common.videoplayer.util.longOrDefault
import com.client.xvideos.common.videoplayer.util.numberOrNull
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

internal data class LocalRedVideoInfo(
    val width: Int,
    val height: Int,
    val bytes: Long,
    val durationUs: Long,
    val mimeType: String,
    val frameRate: Double?,
)

internal fun readLocalRedVideoInfo(file: File): LocalRedVideoInfo = withVideoTrack(file) { extractor, index, format ->
    val durationUs = format.longOrDefault(MediaFormat.KEY_DURATION, 0L)
    val width = format.intOrDefault(MediaFormat.KEY_WIDTH, 0)
    val height = format.intOrDefault(MediaFormat.KEY_HEIGHT, 0)
    val rotation = format.intOrDefault(MediaFormat.KEY_ROTATION, 0)
    LocalRedVideoInfo(
        width = if (rotation % 180 == 0) width else height,
        height = if (rotation % 180 == 0) height else width,
        bytes = file.length(),
        durationUs = durationUs,
        mimeType = format.getString(MediaFormat.KEY_MIME).orEmpty(),
        frameRate = readVideoFrameRate(extractor, index, format, durationUs),
    )
}

internal inline fun readVideoFrameRate(
    extractor: MediaExtractor,
    index: Int,
    format: MediaFormat,
    durationUs: Long,
    checkCancellation: () -> Unit = {},
): Double? {
    if (durationUs > 0L) {
        extractor.selectTrack(index)
        var frames = 0L
        while (extractor.sampleTime >= 0L) {
            if (frames % 256 == 0L) checkCancellation()
            frames++
            if (!extractor.advance()) break
        }
        if (frames > 0L) return frames * 1_000_000.0 / durationUs
    }
    return format.numberOrNull(MediaFormat.KEY_FRAME_RATE)?.toDouble()?.takeIf { it.isFinite() && it > 0.0 }
}

internal fun <T> withVideoTrack(file: File, read: (MediaExtractor, Int, MediaFormat) -> T): T {
    require(file.isFile && file.length() > 0L) { "Видеофайл не найден" }
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.absolutePath)
        for (index in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(index)
            if (format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                return read(extractor, index, format)
            }
        }
        error("У файла нет видеодорожки")
    } finally {
        extractor.release()
    }
}
