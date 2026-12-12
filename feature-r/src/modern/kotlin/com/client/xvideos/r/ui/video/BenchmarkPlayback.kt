package com.client.xvideos.r.ui.video

import android.os.SystemClock
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import io.github.ivorisnoob.smoothmotion.media3.FrameInterpolationStatus
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotionConfig
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicInteger

@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
internal fun BenchmarkPlayback(
    targetFps: Int,
    onResult: (PlaybackBenchmarkResult) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context, DefaultRenderersFactory(context)
            .experimentalSetEnableMediaCodecVideoRendererPrewarming(false)).build()
    }
    val smooth = remember {
        SmoothMotion.install(player, context, SmoothMotionConfig(
            maxFps = targetFps,
            redrawPausedFrameOnSurfaceChange = false,
        ))
    }

    DisposableEffect(player) {
        var started: Long? = null
        val outputFrames = AtomicInteger()
        player.setVideoFrameMetadataListener { _, _, _, _ -> outputFrames.incrementAndGet() }
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (started == null) started = SystemClock.elapsedRealtime()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState != Player.STATE_ENDED) return
                val counters = player.videoDecoderCounters?.also { it.ensureUpdated() }
                val elapsedMs = started?.let { SystemClock.elapsedRealtime() - it } ?: 0L
                val frames = outputFrames.get()
                val note = when (smooth.status.value) {
                    FrameInterpolationStatus.CannotKeepUp -> "SmoothMotion приостановил интерполяцию из-за нагрузки"
                    FrameInterpolationStatus.Hot -> "SmoothMotion ограничен температурой устройства"
                    FrameInterpolationStatus.BatterySaver -> "SmoothMotion ограничен энергосбережением"
                    else -> null
                }
                onResult(PlaybackBenchmarkResult(
                    elapsedMs = elapsedMs,
                    outputFps = if (elapsedMs > 0 && frames > 0) frames * 1_000.0 / elapsedMs else null,
                    dropped = counters?.droppedBufferCount,
                    generated = smooth.control.synthesized,
                    note = note,
                ))
            }

            override fun onPlayerError(error: PlaybackException) {
                onError("Ошибка воспроизведения · ${error.errorCodeName}")
            }
        }
        player.addListener(listener)
        player.volume = 0f
        player.setMediaItem(MediaItem.fromUri("asset:///interpolation-benchmark/1080x1920-30fps.mp4".toUri()))
        player.prepare()
        onDispose {
            player.removeListener(listener)
            smooth.release()
            player.release()
        }
    }
    LifecycleStartEffect(player) {
        player.playWhenReady = true
        onStopOrDispose { player.playWhenReady = false }
    }
    LaunchedEffect(player) {
        delay(35_000)
        onError("Воспроизведение не завершилось за 35 секунд")
    }
    AndroidView(
        factory = { SurfaceView(it).apply { keepScreenOn = true; player.setVideoSurfaceView(this) } },
        modifier = Modifier.height(180.dp).aspectRatio(9f / 16),
    )
}
