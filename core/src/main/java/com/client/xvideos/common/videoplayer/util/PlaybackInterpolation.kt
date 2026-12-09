package com.client.xvideos.common.videoplayer.util

import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.StateFlow

@androidx.annotation.OptIn(UnstableApi::class)
interface PlaybackInterpolation {
    val isSupported: Boolean
    @get:androidx.annotation.OptIn(UnstableApi::class)
    val effect: Effect
    val videoAspectRatio: StateFlow<Float?>
    var maxFps: Int
    var enabled: Boolean

    fun release()
}
