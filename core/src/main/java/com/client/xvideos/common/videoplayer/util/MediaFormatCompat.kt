package com.client.xvideos.common.videoplayer.util

import android.media.MediaFormat
import android.os.Build

fun MediaFormat.intOrDefault(key: String, default: Int): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) getInteger(key, default)
    else if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default)
    else default

fun MediaFormat.longOrDefault(key: String, default: Long): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) getLong(key, default)
    else if (containsKey(key)) runCatching { getLong(key) }.getOrDefault(default)
    else default

fun MediaFormat.numberOrNull(key: String): Number? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return getNumber(key)
    if (!containsKey(key)) return null
    return runCatching { getInteger(key) }.getOrNull()
        ?: runCatching { getFloat(key) }.getOrNull()
        ?: runCatching { getLong(key) }.getOrNull()
}
