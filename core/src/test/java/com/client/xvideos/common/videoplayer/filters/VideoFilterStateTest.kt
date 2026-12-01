package com.client.xvideos.common.videoplayer.filters

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFilterStateTest {

    @Test
    fun `переключение на CAS сохраняет силу резкости и временное отключение`() {
        val values = VideoFilterValues(sharpness = 20)
        val standard = VideoFilterState(values).toggle(VideoFilterParameter.Sharpness)
        val cas = standard.copy(preferCas = true)

        assertEquals(values, cas.saved)
        assertEquals(VideoFilterValues.Neutral, cas.applied)
        assertEquals(VideoFilterState(values, preferCas = true), cas.toggle(VideoFilterParameter.Sharpness))
    }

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
    fun `резкость ограничена диапазоном от минус пяти до двадцати`() {
        val minimum = VideoFilterState(VideoFilterValues(sharpness = -5))
        val maximum = VideoFilterState(VideoFilterValues(sharpness = 20))
        val previousMaximum = VideoFilterState(VideoFilterValues(sharpness = 10), preferCas = true)

        assertEquals(minimum, minimum.adjust(VideoFilterParameter.Sharpness, -1))
        assertEquals(maximum, maximum.adjust(VideoFilterParameter.Sharpness, 1))
        assertEquals(11, previousMaximum.adjust(VideoFilterParameter.Sharpness, 1).applied.sharpness)
    }

    @Test
    fun `резкость плюс двадцать сохраняется и восстанавливается`() {
        val saved = VideoFilterValues(sharpness = 20)

        assertEquals(saved, VideoFilterValues.decode(saved.encode()))
        assertEquals(saved, VideoFilterValues.decode("0,0,0,0,0,21"))
    }

    @Test
    fun `режимы улучшения переключаются по кругу и восстанавливаются по имени`() {
        assertEquals(VideoEnhancementMode.DeblockDebandCas, VideoEnhancementMode.Standard.next())
        assertEquals(VideoEnhancementMode.Anime4kRestore, VideoEnhancementMode.DeblockDebandCas.next())
        assertEquals(VideoEnhancementMode.HeavyGlsl, VideoEnhancementMode.Anime4kRestore.next())
        assertEquals(VideoEnhancementMode.TemporalCas, VideoEnhancementMode.HeavyGlsl.next())
        assertEquals(VideoEnhancementMode.ClarityCas, VideoEnhancementMode.TemporalCas.next())
        assertEquals(VideoEnhancementMode.Standard, VideoEnhancementMode.ClarityCas.next())

        assertEquals(VideoEnhancementMode.Anime4kRestore, VideoEnhancementMode.fromName("Anime4kRestore"))
        assertEquals(VideoEnhancementMode.HeavyGlsl, VideoEnhancementMode.fromName("HeavyGlsl"))
        assertEquals(VideoEnhancementMode.ClarityCas, VideoEnhancementMode.fromName("ClarityCas"))
        assertEquals(VideoEnhancementMode.Standard, VideoEnhancementMode.fromName("unknown"))
        assertEquals(VideoEnhancementMode.Standard, VideoEnhancementMode.fromName(null))
    }

    @Test
    fun `временное отключение улучшения сохраняет выбранный режим и сбрасывается при смене`() {
        val active = VideoFilterState(VideoFilterValues.Neutral, enhancementMode = VideoEnhancementMode.Anime4kRestore)
        val bypassed = active.toggleEnhancement()

        assertEquals(VideoEnhancementMode.Anime4kRestore, bypassed.enhancementMode)
        assertEquals(VideoEnhancementMode.Standard, bypassed.appliedEnhancementMode)
        assertEquals(VideoEnhancementMode.Anime4kRestore, bypassed.toggleEnhancement().appliedEnhancementMode)

        val cycled = bypassed.cycleEnhancement()
        assertEquals(VideoEnhancementMode.HeavyGlsl, cycled.enhancementMode)
        assertEquals(VideoEnhancementMode.HeavyGlsl, cycled.appliedEnhancementMode)
    }

    @Test
    fun `режимные параметры сопоставляются со своим режимом и сохраняются`() {
        assertEquals(null, VideoEnhancementParameter.forMode(VideoEnhancementMode.Standard))
        assertEquals(VideoEnhancementParameter.Deblock, VideoEnhancementParameter.forMode(VideoEnhancementMode.DeblockDebandCas))
        assertEquals(VideoEnhancementParameter.CnnGain, VideoEnhancementParameter.forMode(VideoEnhancementMode.Anime4kRestore))
        assertEquals(VideoEnhancementParameter.TemporalDenoise, VideoEnhancementParameter.forMode(VideoEnhancementMode.TemporalCas))
        assertEquals(VideoEnhancementParameter.Clarity, VideoEnhancementParameter.forMode(VideoEnhancementMode.ClarityCas))

        assertEquals(false, VideoEnhancementMode.Anime4kRestore.usesSharpness)
        assertEquals(true, VideoEnhancementMode.ClarityCas.usesSharpness)

        val settings = VideoEnhancementSettings(deblock = 15, cnnGain = 0, temporalDenoise = 20, clarity = 5)
        assertEquals(settings, VideoEnhancementSettings.decode(settings.encode()))
        assertEquals(VideoEnhancementSettings.Default, VideoEnhancementSettings.decode("bad"))
    }

    @Test
    fun `изменение и временное отключение режимного параметра`() {
        val initial = VideoFilterState(VideoFilterValues.Neutral)
        val adjusted = initial.adjustEnhancementParameter(VideoEnhancementParameter.Clarity, 5)
        assertEquals(15, adjusted.enhancementSettings.clarity)
        assertEquals(15, adjusted.appliedEnhancementSettings.clarity)

        val bypassed = adjusted.toggleEnhancementParameter(VideoEnhancementParameter.Clarity)
        assertEquals(15, bypassed.enhancementSettings.clarity)
        assertEquals(0, bypassed.appliedEnhancementSettings.clarity)

        val restored = bypassed.adjustEnhancementParameter(VideoEnhancementParameter.Clarity, 1)
        assertEquals(16, restored.appliedEnhancementSettings.clarity)
    }
}
