package com.client.xvideos.l.ui.screens.screenFullScreen.model

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.asImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LImageEnhancementTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun allThreeModesProduceDifferentResultsAtOriginalSize() = runBlocking {
        val source = sample()
        try {
            val outputs = mutableSetOf<Int>()
            for (mode in LPictureEnhancementMode.entries.filterNot { it == LPictureEnhancementMode.Off }) {
                val result = LImageEnhancement.render(context, source.asImage(), LPictureEnhancementSettings(mode))
                try {
                    assertEquals(source.width, result.width)
                    assertEquals(source.height, result.height)
                    assertEquals(Color.alpha(source.getPixel(10, 10)), Color.alpha(result.getPixel(10, 10)))
                    val pixels = IntArray(result.width * result.height)
                    result.getPixels(pixels, 0, result.width, 0, 0, result.width, result.height)
                    assertTrue("${mode.label} repeated another mode", outputs.add(pixels.contentHashCode()))
                    assertTrue("${mode.label} left the image unchanged", result.getPixel(45, 50) != source.getPixel(45, 50))
                } finally {
                    result.recycle()
                }
            }
        } finally {
            source.recycle()
        }
    }

    @Test
    fun zeroStrengthLeavesColorsUnchangedAndToneProtectionKeepsWhiteAndBlack() = runBlocking {
        val source = sample()
        source.setPixel(0, 0, Color.BLACK)
        source.setPixel(1, 0, Color.WHITE)
        try {
            val settings = LPictureEnhancementSettings(LPictureEnhancementMode.SvdLut)
            val protected = LImageEnhancement.render(context, source.asImage(), settings)
            val unchanged = LImageEnhancement.render(
                context, source.asImage(), settings.withOptions(settings.options.copy(strength = 0)),
            )
            try {
                assertEquals(Color.BLACK, protected.getPixel(0, 0))
                assertEquals(Color.WHITE, protected.getPixel(1, 0))
                assertEquals(source.getPixel(45, 50), unchanged.getPixel(45, 50))
            } finally {
                protected.recycle()
                unchanged.recycle()
            }
        } finally {
            source.recycle()
        }
    }

    private fun sample(): Bitmap = Bitmap.createBitmap(91, 77, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until height) {
            for (x in 0 until width) {
                setPixel(x, y, Color.argb(if (x < 15) 140 else 255, 40 + x, 25 + y, 80 + x / 2))
            }
        }
    }
}
