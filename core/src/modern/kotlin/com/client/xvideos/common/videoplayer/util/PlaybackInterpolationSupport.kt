package com.client.xvideos.common.videoplayer.util

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotionConfig

@OptIn(UnstableApi::class)
fun isPlaybackInterpolationSupported(context: Context): Boolean = SmoothMotion.isSupported(context)

@OptIn(UnstableApi::class)
internal fun installPlaybackInterpolation(player: ExoPlayer, context: Context): PlaybackInterpolation =
    SmoothMotionPlayback(SmoothMotion.install(
        player, context, SmoothMotionConfig(enabled = false, redrawPausedFrameOnSurfaceChange = false),
    ))

@OptIn(UnstableApi::class)
private class SmoothMotionPlayback(private val motion: SmoothMotion) : PlaybackInterpolation {
    override val isSupported get() = motion.isSupported
    override val effect get() = motion.effect
    override val videoAspectRatio get() = motion.videoAspectRatio
    override var maxFps
        get() = motion.maxFps
        set(value) { motion.maxFps = value }
    override var enabled
        get() = motion.enabled
        set(value) { motion.enabled = value }

    override fun release() = motion.release()
}
