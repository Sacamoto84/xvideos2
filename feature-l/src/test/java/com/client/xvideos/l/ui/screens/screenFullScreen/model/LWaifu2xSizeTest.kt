package com.client.xvideos.l.ui.screens.screenFullScreen.model

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LWaifu2xSizeTest {
    @Test
    fun unlimitedModeUsesTheFullInputEvenForLargeImages() {
        assertEquals(IntSize(5000, 6200), waifu2xInputSize(5000, 6200, maxOutputMegapixels = null))
    }

    @Test
    fun selectedLimitCapsOutputAndPreservesAspectRatio() {
        val input = waifu2xInputSize(3000, 4000, maxOutputMegapixels = 20)
        val outputPixels = input.width.toLong() * input.height * 4
        assertTrue(outputPixels in 19_950_000L..20_000_000L)
        assertEquals(0.75f, input.width.toFloat() / input.height, 0.001f)
    }

    @Test
    fun selectedLimitKeepsSmallInputAtItsOriginalSize() {
        assertEquals(IntSize(501, 327), waifu2xInputSize(501, 327, maxOutputMegapixels = 6))
    }
}
