package com.client.xvideos.common.videoplayer.util

import androidx.media3.common.Player
import java.util.concurrent.TimeUnit

internal fun createPlayerListener(
    isSliding: () -> Boolean,
    totalTime: (Int) -> Unit,
    loadingState: (Boolean) -> Unit,
    didEndVideo: () -> Unit,
    poster: (Boolean) -> Unit,
): Player.Listener {

    return object : Player.Listener {

        override fun onRenderedFirstFrame() {
            poster(false)
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (!isSliding()) {
                totalTime(
                    TimeUnit.MILLISECONDS.toSeconds(player.duration).coerceAtLeast(0L).toInt()
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    loadingState(true)
                }

                Player.STATE_READY -> {
                    loadingState(false)
                }

                Player.STATE_ENDED -> {
                    loadingState(false)
                    didEndVideo()
                }

                Player.STATE_IDLE -> {
                    loadingState(false)
                }
            }
        }

    }
}
