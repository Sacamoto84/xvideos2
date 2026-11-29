package com.client.xvideos.common.videoplayer.stats

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerFrameStatsMonitorTest {

    @After
    fun tearDown() {
        PlayerFrameStatsMonitor.reset()
    }

    @Test
    fun `счётчик сбрасывается при смене активного видео и не затирается старым`() {
        val firstToken = Any()
        val secondToken = Any()

        PlayerFrameStatsMonitor.acquire(firstToken)
        PlayerFrameStatsMonitor.update(firstToken, droppedFrames = 7, fps = 60)
        assertEquals(PlayerFrameStats(droppedFrames = 7, fps = 60), PlayerFrameStatsMonitor.stats.value)

        PlayerFrameStatsMonitor.acquire(secondToken)
        assertEquals(PlayerFrameStats(droppedFrames = 0, fps = 0), PlayerFrameStatsMonitor.stats.value)

        // Задержанное обновление или закрытие старого плеера не влияет на новое видео.
        PlayerFrameStatsMonitor.update(firstToken, droppedFrames = 99, fps = 30)
        PlayerFrameStatsMonitor.clear(firstToken)
        assertEquals(PlayerFrameStats(droppedFrames = 0, fps = 0), PlayerFrameStatsMonitor.stats.value)

        PlayerFrameStatsMonitor.update(secondToken, droppedFrames = 2, fps = 120)
        assertEquals(PlayerFrameStats(droppedFrames = 2, fps = 120), PlayerFrameStatsMonitor.stats.value)

        PlayerFrameStatsMonitor.clear(secondToken)
        assertNull(PlayerFrameStatsMonitor.stats.value)
    }

    @Test
    fun `дельта пропущенных кадров корректно считается при переиспользовании и сбросе декодера`() {
        // Пулированный плеер уже имел 5 пропусков на предыдущем видео.
        assertEquals(5 to 0, computeVideoFrameDropDelta(currentDropped = 5, baselineDropped = 5))
        assertEquals(5 to 3, computeVideoFrameDropDelta(currentDropped = 8, baselineDropped = 5))

        // Декодер пересоздался для нового видео, и его счётчик обнулился.
        assertEquals(0 to 2, computeVideoFrameDropDelta(currentDropped = 2, baselineDropped = 5))
    }
}
