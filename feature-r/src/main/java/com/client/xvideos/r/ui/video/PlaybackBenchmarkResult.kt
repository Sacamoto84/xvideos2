package com.client.xvideos.r.ui.video

internal data class PlaybackBenchmarkResult(
    val elapsedMs: Long,
    val outputFps: Double?,
    val dropped: Int?,
    val generated: Long,
    val note: String?,
)
