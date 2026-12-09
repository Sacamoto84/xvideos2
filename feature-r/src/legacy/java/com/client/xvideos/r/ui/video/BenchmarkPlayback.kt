package com.client.xvideos.r.ui.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

@Composable
@Suppress("UNUSED_PARAMETER")
internal fun BenchmarkPlayback(
    targetFps: Int,
    onResult: (PlaybackBenchmarkResult) -> Unit,
    onError: (String) -> Unit,
) {
    LaunchedEffect(Unit) { onError("SmoothMotion недоступен в сборке для Android 6") }
}
