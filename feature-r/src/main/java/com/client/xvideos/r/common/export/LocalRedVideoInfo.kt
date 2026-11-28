package com.client.xvideos.r.common.export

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
    val durationUs = format.getLong(MediaFormat.KEY_DURATION, 0L)
    val width = format.getInteger(MediaFormat.KEY_WIDTH, 0)
    val height = format.getInteger(MediaFormat.KEY_HEIGHT, 0)
    val rotation = format.getInteger(MediaFormat.KEY_ROTATION, 0)
    val averageRate = if (durationUs > 0L) {
        extractor.selectTrack(index)
        var frames = 0L
        while (extractor.sampleTime >= 0L) {
            frames++
            if (!extractor.advance()) break
        }
        (frames * 1_000_000.0 / durationUs).takeIf { frames > 0L }
    } else {
        null
    }
    LocalRedVideoInfo(
        width = if (rotation % 180 == 0) width else height,
        height = if (rotation % 180 == 0) height else width,
        bytes = file.length(),
        durationUs = durationUs,
        mimeType = format.getString(MediaFormat.KEY_MIME).orEmpty(),
        frameRate = averageRate ?: format.getNumber(MediaFormat.KEY_FRAME_RATE)?.toDouble()?.takeIf { it > 0.0 },
    )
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
