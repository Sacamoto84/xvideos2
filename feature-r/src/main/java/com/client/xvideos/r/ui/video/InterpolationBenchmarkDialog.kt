package com.client.xvideos.r.ui.video

import android.os.SystemClock
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.client.xvideos.r.common.export.EngineBenchmarkResult
import com.client.xvideos.r.common.export.INTERPOLATION_BENCHMARK_SOURCE_FPS
import com.client.xvideos.r.common.export.InterpolationBenchmarkMode
import com.client.xvideos.r.common.export.OpenSvpFlowOptions
import com.client.xvideos.r.common.export.OpenSvpFlowPreset
import com.client.xvideos.r.common.export.RED_EXPORT_FPS
import com.client.xvideos.r.common.export.benchmarkInterpolationEngine
import io.github.ivorisnoob.smoothmotion.media3.FrameInterpolationStatus
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotionConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

@Composable
fun InterpolationBenchmarkDialog(
    mode: InterpolationBenchmarkMode,
    options: OpenSvpFlowOptions,
    targetFps: Int,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val export = mode == InterpolationBenchmarkMode.OPEN_SVPFLOW_EXPORT
    val fps = if (!export && (targetFps == 60 || targetFps == 90)) targetFps else RED_EXPORT_FPS
    val intermediateFrames = fps / INTERPOLATION_BENCHMARK_SOURCE_FPS - 1
    var measuring by remember { mutableStateOf(true) }
    var benchmark by remember { mutableStateOf<EngineBenchmarkResult?>(null) }
    var engineError by remember { mutableStateOf<String?>(null) }
    var runningPlayback by remember { mutableStateOf(false) }
    var playback by remember { mutableStateOf<PlaybackBenchmarkResult?>(null) }
    var playbackError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(mode, options, fps) {
        try {
            benchmark = benchmarkInterpolationEngine(context, mode, options, fps)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            engineError = error.message ?: "Не удалось измерить движок"
        } finally {
            measuring = false
        }
        if (!export && engineError == null) runningPlayback = true
    }

    val title = if (export) "OpenSVPFlow · ${if (options.gpu) "GPU" else "CPU"} · fast ${options.fast}" else "SmoothMotion"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1080×1920 · $INTERPOLATION_BENCHMARK_SOURCE_FPS → $fps fps")
                if (export) {
                    val profile = OpenSvpFlowPreset.fromOptions(options)?.label ?: "Пользовательский"
                    Text("$profile · синтез ${options.processingPercent}% · блок ${options.blockSize}×${options.blockSize}")
                }
                if (measuring) {
                    Text("Замер скорости обработки…")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                engineError?.let { Text(it) }
                benchmark?.let { result ->
                    Text("Score — ${result.score}", style = MaterialTheme.typography.titleMedium)
                    Text("Скорость обработки — ${decimal(result.outputFramesPerSecond)} выходных кадров/с")
                    Text("На 1 с исходного видео — ≈ ${decimal(result.secondsPerSourceSecond, 2)} с обработки")
                    Text("100 баллов — обработка 1 с видео за 1 с. Сравнивай Score при одинаковом целевом fps.")
                    Text(if (intermediateFrames == 1) {
                        "Между двумя соседними исходными кадрами строится 1 промежуточный кадр."
                    } else {
                        "Между двумя соседними исходными кадрами строятся $intermediateFrames промежуточных кадра."
                    })
                    Text("На этот шаг — медиана ${decimal(result.medianMs)} мс, P95 ${decimal(result.p95Ms)} мс")
                    Text("Первый шаг с запуском — ${decimal(result.firstIntervalMs)} мс")
                    if (export) {
                        Text("Скорость измерена без декодирования и кодирования MP4.")
                    } else {
                        val budgetMs = 1_000.0 / INTERPOLATION_BENCHMARK_SOURCE_FPS
                        Text("Дольше бюджета ${decimal(budgetMs)} мс — ${result.lateIntervals} из ${result.intervals} шагов")
                    }
                }
                if (runningPlayback) {
                    Text("Воспроизведение тестового ролика · 8 с")
                    BenchmarkPlayback(fps, onResult = {
                        playback = it
                        runningPlayback = false
                    }, onError = {
                        playbackError = it
                        runningPlayback = false
                    })
                }
                playbackError?.let { Text(it) }
                playback?.let { result ->
                    Text("Вывод плеера — ${result.outputFps?.let { "${decimal(it)} кадров/с" } ?: "нет данных"}")
                    Text("Время воспроизведения — ${decimal(result.elapsedMs / 1000.0)} с")
                    Text("Пропущено плеером — ${result.dropped ?: "нет данных"}")
                    Text("Промежуточных кадров передано плееру — ${result.generated}")
                    result.note?.let { Text(it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

private data class PlaybackBenchmarkResult(
    val elapsedMs: Long,
    val outputFps: Double?,
    val dropped: Int?,
    val generated: Long,
    val note: String?,
)

@OptIn(UnstableApi::class)
@Composable
private fun BenchmarkPlayback(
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

private fun decimal(value: Double, digits: Int = 1): String = String.format(Locale.getDefault(), "%.${digits}f", value)
