package com.client.xvideos.common.videoplayer.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.media3.common.Player
import com.client.xvideos.common.util.KeepScreenOn
import com.client.xvideos.common.videoplayer.model.PlayerPlaybackCallbacks
import com.client.xvideos.common.videoplayer.model.PlayerPlaybackConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun CmpPlaybackEffects(
    player: Player,
    config: PlayerPlaybackConfig,
    callbacks: State<PlayerPlaybackCallbacks>,
    isAppLockActive: Boolean,
) {
    val shouldPlay = !config.isPause && !isAppLockActive

    LaunchedEffect(player, config.isPause, isAppLockActive, config.seekRequest) {
        var lastPosition = Float.NaN
        while (isActive) {
            val position = (player.currentPosition / 1000f).coerceAtLeast(0f)
            if (position != lastPosition) {
                lastPosition = position
                callbacks.value.currentTime(position)
            }
            if (!shouldPlay) break
            delay(50)
        }
    }

    // При блокировке приложения немедленно снимаем воспроизведение и глушим звук.
    LaunchedEffect(player, config.isPause, isAppLockActive) {
        if (shouldPlay && player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0L)
        }
        player.playWhenReady = shouldPlay
    }
    LaunchedEffect(player, config.volume, isAppLockActive) {
        player.volume = if (isAppLockActive) 0f else config.volume
    }
    LaunchedEffect(player, config.speed) { player.setPlaybackSpeed(config.speed.speed) }
    // Номер запроса связывает перемотку с подтверждением на стороне MediaPlayerHost.
    LaunchedEffect(player, config.seekRequest) {
        config.seekRequest?.let { request ->
            player.seekTo((request.seconds * 1000).toLong())
            callbacks.value.seekApplied(request.id)
        }
    }

    KeepScreenOn(active = shouldPlay)
}
