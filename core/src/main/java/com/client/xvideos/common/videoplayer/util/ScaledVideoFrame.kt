package com.client.xvideos.common.videoplayer.util

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import kotlin.math.roundToInt

fun MediaMetadataRetriever.getScaledVideoFrame(
    timeUs: Long,
    option: Int,
    width: Int,
    height: Int,
): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        return getScaledFrameAtTime(timeUs, option, width, height)
    }

    val frame = getFrameAtTime(timeUs, option) ?: return null
    val scale = minOf(width.toFloat() / frame.width, height.toFloat() / frame.height)
    val scaledWidth = (frame.width * scale).roundToInt().coerceAtLeast(1)
    val scaledHeight = (frame.height * scale).roundToInt().coerceAtLeast(1)
    if (frame.width == scaledWidth && frame.height == scaledHeight) return frame

    return try {
        Bitmap.createScaledBitmap(frame, scaledWidth, scaledHeight, true)
    } finally {
        frame.recycle()
    }
}
