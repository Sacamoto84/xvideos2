package com.client.xvideos.r.common.export

import org.junit.Assert.assertEquals
import org.junit.Test

class InterpolationBenchmarkResultTest {
    @Test
    fun `один шаг дает три синтезированных кадра и один исходный на 120 fps`() {
        val result = result(meanMs = 160.0, targetFps = 120)
        assertEquals(4.8, result.secondsPerSourceSecond, 0.001)
        assertEquals(25.0, result.outputFramesPerSecond, 0.001)
        assertEquals(21, result.score)
    }

    @Test
    fun `100 баллов соответствуют обработке в реальном времени`() {
        val result = result(meanMs = 1000.0 / 30, targetFps = 60)
        assertEquals(1.0, result.secondsPerSourceSecond, 0.001)
        assertEquals(60.0, result.outputFramesPerSecond, 0.001)
        assertEquals(100, result.score)
    }

    private fun result(meanMs: Double, targetFps: Int) = EngineBenchmarkResult(
        targetFps = targetFps,
        firstIntervalMs = meanMs * 5,
        medianMs = meanMs,
        p95Ms = meanMs,
        meanMs = meanMs,
        lateIntervals = 0,
        intervals = 24,
    )
}
