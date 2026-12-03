package com.client.xvideos.l.ui.screens.screenFullScreen.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LPictureFiltersTest {
    @Test
    fun originalDoesNotApplyAFilter() {
        assertNull(LPictureFilters().toColorFilter())
    }

    @Test
    fun grayscaleUsesTheSameLuminanceForEachColorChannel() {
        val matrix = LPictureFilters(saturation = 0f, contrast = 1.15f).colorMatrix()

        assertArrayEquals(matrix.values.copyOfRange(0, 5), matrix.values.copyOfRange(5, 10), 0.0001f)
        assertArrayEquals(matrix.values.copyOfRange(0, 5), matrix.values.copyOfRange(10, 15), 0.0001f)
    }

    @Test
    fun brightnessAndContrastPreserveAlphaAndPivotAroundMidGray() {
        val matrix = LPictureFilters(brightness = 0.1f, contrast = 1.2f).colorMatrix()

        assertEquals(127.5f + 25.5f, matrix[0, 0] * 127.5f + matrix[0, 4], 0.0001f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f), matrix.values.copyOfRange(15, 20), 0.0001f)
    }
}
