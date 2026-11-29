package com.client.xvideos.common.videoplayer.stats

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import com.client.xvideos.common.settings.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

private const val SAMPLE_INTERVAL_MS = 500L

@OptIn(UnstableApi::class)
@Composable
fun ObserveExoPlayerFrameStats(
    player: ExoPlayer?,
    videoKey: Any?,
    active: Boolean,
) {
    val enabled by Settings.player_frame_drop_monitor.field.collectAsStateWithLifecycle()
    if (player == null || !active || !enabled) return

    val token = remember(player, videoKey) { Any() }
    val frameCount = remember(token) { AtomicInteger(0) }

    DisposableEffect(player, token) {
        PlayerFrameStatsMonitor.acquire(token)
        val listener = VideoFrameMetadataListener { _, _, _, _ -> frameCount.incrementAndGet() }
        player.setVideoFrameMetadataListener(listener)
        onDispose {
            player.clearVideoFrameMetadataListener(listener)
            PlayerFrameStatsMonitor.clear(token)
        }
    }

    LaunchedEffect(player, token) {
        var baselineDropped = player.videoDecoderCounters?.also { it.ensureUpdated() }?.droppedBufferCount ?: 0
        var prevFrames = 0
        var prevElapsedMs = 0L
        var lastSampleMs = SystemClock.elapsedRealtime()

        while (isActive) {
            delay(SAMPLE_INTERVAL_MS)
            val now = SystemClock.elapsedRealtime()
            val currFrames = frameCount.getAndSet(0)
            val currElapsedMs = (now - lastSampleMs).coerceAtLeast(1L)
            lastSampleMs = now

            val totalFrames = prevFrames + currFrames
            val totalElapsedMs = prevElapsedMs + currElapsedMs
            prevFrames = currFrames
            prevElapsedMs = currElapsedMs

            val fps = if (totalElapsedMs > 0L) (totalFrames * 1_000.0 / totalElapsedMs).roundToInt() else 0
            val currentDropped = player.videoDecoderCounters?.also { it.ensureUpdated() }?.droppedBufferCount ?: 0
            val (newBaseline, skipped) = computeVideoFrameDropDelta(currentDropped, baselineDropped)
            baselineDropped = newBaseline
            PlayerFrameStatsMonitor.update(token, droppedFrames = skipped, fps = fps)
        }
    }
}
