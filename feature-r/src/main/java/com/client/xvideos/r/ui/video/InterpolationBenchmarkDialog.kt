package com.client.xvideos.r.ui.video

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.client.xvideos.r.common.export.EngineBenchmarkResult
import com.client.xvideos.r.common.export.INTERPOLATION_BENCHMARK_SOURCE_FPS
import com.client.xvideos.r.common.export.InterpolationBenchmarkMode
import com.client.xvideos.r.common.export.OpenSvpFlowOptions
import com.client.xvideos.r.common.export.OpenSvpFlowPreset
import com.client.xvideos.r.common.export.RED_EXPORT_FPS
import com.client.xvideos.r.common.export.benchmarkInterpolationEngine
import kotlinx.coroutines.CancellationException
import java.util.Locale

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

    val title = benchmarkTitle(export, options)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1080×1920 · $INTERPOLATION_BENCHMARK_SOURCE_FPS → $fps fps")
                if (export) Text(openSvpFlowSubtitle(options))
                if (measuring) {
                    Text("Замер скорости обработки…")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                engineError?.let { Text(it) }
                benchmark?.let { result ->
                    Text("Score — ${result.score}", style = MaterialTheme.typography.titleMedium)
                    engineSummaryLines(result, intermediateFrames, export).forEach { Text(it) }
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
                    playbackSummaryLines(result).forEach { Text(it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

private fun engineSummaryLines(
    result: EngineBenchmarkResult,
    intermediateFrames: Int,
    export: Boolean,
): List<String> = buildList {
    add("Скорость обработки — ${decimal(result.outputFramesPerSecond)} выходных кадров/с")
    add("На 1 с исходного видео — ≈ ${decimal(result.secondsPerSourceSecond, 2)} с обработки")
    add("100 баллов — обработка 1 с видео за 1 с. Сравнивай Score при одинаковом целевом fps.")
    add(
        if (intermediateFrames == 1) {
            "Между двумя соседними исходными кадрами строится 1 промежуточный кадр."
        } else {
            "Между двумя соседними исходными кадрами строятся $intermediateFrames промежуточных кадра."
        }
    )
    add("На этот шаг — медиана ${decimal(result.medianMs)} мс, P95 ${decimal(result.p95Ms)} мс")
    add("Первый шаг с запуском — ${decimal(result.firstIntervalMs)} мс")
    if (export) {
        add("Скорость измерена без декодирования и кодирования MP4.")
    } else {
        val budgetMs = 1_000.0 / INTERPOLATION_BENCHMARK_SOURCE_FPS
        add("Дольше бюджета ${decimal(budgetMs)} мс — ${result.lateIntervals} из ${result.intervals} шагов")
    }
}

private fun playbackSummaryLines(result: PlaybackBenchmarkResult): List<String> = buildList {
    add("Вывод плеера — ${result.outputFps?.let { "${decimal(it)} кадров/с" } ?: "нет данных"}")
    add("Время воспроизведения — ${decimal(result.elapsedMs / 1000.0)} с")
    add("Пропущено плеером — ${result.dropped ?: "нет данных"}")
    add("Промежуточных кадров передано плееру — ${result.generated}")
    result.note?.let { add(it) }
}

private fun benchmarkTitle(export: Boolean, options: OpenSvpFlowOptions): String =
    if (export) "OpenSVPFlow · ${if (options.gpu) "GPU" else "CPU"} · fast ${options.fast}" else "SmoothMotion"

private fun openSvpFlowSubtitle(options: OpenSvpFlowOptions): String {
    val profile = OpenSvpFlowPreset.fromOptions(options)?.label ?: "Пользовательский"
    return "$profile · синтез ${options.processingPercent}% · блок ${options.blockSize}×${options.blockSize}"
}

private fun decimal(value: Double, digits: Int = 1): String = String.format(Locale.getDefault(), "%.${digits}f", value)
