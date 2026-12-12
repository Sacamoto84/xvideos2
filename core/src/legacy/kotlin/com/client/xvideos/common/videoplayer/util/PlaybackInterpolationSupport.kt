package com.client.xvideos.common.videoplayer.util

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer

@Suppress("UNUSED_PARAMETER")
fun isPlaybackInterpolationSupported(context: Context): Boolean = false

@Suppress("UNUSED_PARAMETER")
internal fun installPlaybackInterpolation(player: ExoPlayer, context: Context): PlaybackInterpolation? = null
