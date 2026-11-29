package com.client.xvideos.common.videoplayer.filters

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFilterStateTest {

    @Test
    fun `отключение подставляет ноль только для выбранного фильтра`() {
        val saved = VideoFilterValues(brightness = 12, contrast = 6)
        val initial = VideoFilterState(saved)
        val bypassed = initial.toggle(VideoFilterParameter.Contrast)

        assertEquals(saved, bypassed.saved)
        assertEquals(VideoFilterValues(brightness = 12), bypassed.applied)
        assertEquals(initial, bypassed.toggle(VideoFilterParameter.Contrast))
    }

    @Test
    fun `изменение выключенного фильтра начинается с сохранённого значения`() {
        val initial = VideoFilterState(VideoFilterValues(saturation = -12, contrast = 6))
            .toggle(VideoFilterParameter.Saturation)
            .toggle(VideoFilterParameter.Contrast)
        val adjusted = initial.adjust(VideoFilterParameter.Contrast, 1)

        assertEquals(VideoFilterValues(saturation = -12, contrast = 7), adjusted.saved)
        assertEquals(VideoFilterValues(contrast = 7), adjusted.applied)
    }

    @Test
    fun `резкость ограничена диапазоном от минус пяти до пяти`() {
        val minimum = VideoFilterState(VideoFilterValues(sharpness = -5))
        val maximum = VideoFilterState(VideoFilterValues(sharpness = 5))

        assertEquals(minimum, minimum.adjust(VideoFilterParameter.Sharpness, -1))
        assertEquals(maximum, maximum.adjust(VideoFilterParameter.Sharpness, 1))
    }
}
