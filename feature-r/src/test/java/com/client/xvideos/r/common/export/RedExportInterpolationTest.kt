package com.client.xvideos.r.common.export

import org.junit.Assert.assertEquals
import org.junit.Test

class RedExportInterpolationTest {
    @Test
    fun `сохраняет частоту исходника при достижении цели или выше`() {
        assertEquals(0, resolveExportInterpolationFps(60, 60.0, 1_000_000))
        assertEquals(0, resolveExportInterpolationFps(60, 90.0, 1_000_000))
        assertEquals(0, resolveExportInterpolationFps(120, 120.0, 1_000_000))
    }

    @Test
    fun `учитывает округление длительности при совпадении частот`() {
        val durationUs = 1_016_667L
        val sourceFps = 61 * 1_000_000.0 / durationUs
        assertEquals(0, resolveExportInterpolationFps(60, sourceFps, durationUs))
    }

    @Test
    fun `интерполирует только при известной частоте ниже цели`() {
        assertEquals(60, resolveExportInterpolationFps(60, 30.0, 1_000_000))
        assertEquals(60, resolveExportInterpolationFps(60, 59.94, 1_000_000))
        assertEquals(120, resolveExportInterpolationFps(120, 90.0, 1_000_000))
        assertEquals(0, resolveExportInterpolationFps(60, null, 1_000_000))
        assertEquals(0, resolveExportInterpolationFps(0, 30.0, 1_000_000))
    }
}
