package com.client.xvideos.r.ui.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

@Composable
internal fun BenchmarkPlayback(
    targetFps: Int,
    onResult: (PlaybackBenchmarkResult) -> Unit,
    onError: (String) -> Unit,
) {
    LaunchedEffect(Unit) { onError("Тест SmoothMotion недоступен в Legacy") }
}
