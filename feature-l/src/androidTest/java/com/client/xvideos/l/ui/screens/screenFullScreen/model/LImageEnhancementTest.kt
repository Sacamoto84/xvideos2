package com.client.xvideos.l.ui.screens.screenFullScreen.model

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.asImage
import com.client.xvideos.l.model.Waifu2xNoiseLevel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class LImageEnhancementTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun allModesProduceDifferentResultsAtOriginalSize() = runBlocking {
        val source = sample()
        try {
            val outputs = mutableSetOf<Int>()
            val originalPixels = IntArray(source.width * source.height)
            source.getPixels(originalPixels, 0, source.width, 0, 0, source.width, source.height)
            for (mode in LPictureEnhancementMode.entries.filterNot { it == LPictureEnhancementMode.Off }) {
                val result = LImageEnhancement.render(context, source.asImage(), LPictureEnhancementSettings(mode))
                try {
                    assertEquals(source.width, result.width)
                    assertEquals(source.height, result.height)
                    assertEquals(Color.alpha(source.getPixel(10, 10)), Color.alpha(result.getPixel(10, 10)))
                    val pixels = IntArray(result.width * result.height)
                    result.getPixels(pixels, 0, result.width, 0, 0, result.width, result.height)
                    assertTrue("${mode.label} repeated another mode", outputs.add(pixels.contentHashCode()))
                    assertTrue("${mode.label} left the image unchanged", !pixels.contentEquals(originalPixels))
                } finally {
                    result.recycle()
                }
            }
        } finally {
            source.recycle()
        }
    }

    @Test
    fun autoEnhancementProcessesWaifu2xOutputAtItsFullSize() = runBlocking {
        val source = sample()
        val sourceFile = File.createTempFile("enhancement-source-", ".png", context.cacheDir)
        try {
            val file = LWaifu2x.enhance(
                context, sourceFile, source.asImage(), noiseLevel = Waifu2xNoiseLevel.Level1,
            ) {}
            try {
                val upscaled = checkNotNull(BitmapFactory.decodeFile(file.path))
                try {
                    val settings = LPictureEnhancementSettings(LPictureEnhancementMode.Clahe)
                    val result = LImageEnhancement.render(context, upscaled.asImage(), settings)
                    try {
                        assertEquals(source.width * 2, result.width)
                        assertEquals(source.height * 2, result.height)
                        assertNotEquals(upscaled.getPixel(90, 100), result.getPixel(90, 100))
                    } finally {
                        result.recycle()
                    }
                } finally {
                    upscaled.recycle()
                }
            } finally {
                file.delete()
            }
        } finally {
            sourceFile.delete()
            source.recycle()
        }
    }

    @Test
    fun toggleRestoresSelectedModeAndOptions() {
        val settings = LPictureEnhancementSettings(LPictureEnhancementMode.SvdLut)
            .withOptions(LPictureEnhancementOptions(strength = 31, protectTones = false))
        val paused = LPictureEnhancementSettings.decode(settings.toggled().encode())
        assertFalse(paused.enabled)
        assertEquals(settings, paused.toggled())
        assertEquals(LPictureEnhancementMode.Clahe, LPictureEnhancementSettings().toggled().mode)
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

    @Test
    fun svdlutMatchesPublishedSlicingWithFiveKWeights() = runBlocking {
        val source = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until height) {
                for (x in 0 until width) {
                    setPixel(x, y, Color.rgb(64 + x / 2, 36 + y / 2, 80 + (x + y) / 4))
                }
            }
        }
        try {
            val settings = LPictureEnhancementSettings(LPictureEnhancementMode.SvdLut)
                .withOptions(LPictureEnhancementOptions(strength = 100, protectTones = false))
            val result = LImageEnhancement.render(context, source.asImage(), settings)
            try {
                assertRgbNear(result.getPixel(64, 64), 94, 39, 137)
                assertRgbNear(result.getPixel(180, 140), 185, 110, 194)
                assertRgbNear(result.getPixel(255, 255), 216, 185, 223)
            } finally {
                result.recycle()
            }
        } finally {
            source.recycle()
        }
    }

    @Test
    fun savedSliderSettingsSurviveRemovalOfSpatialControl() {
        val settings = LPictureEnhancementSettings.decode(
            """{"mode":"SvdLut","spatial":{"strength":31,"protectTones":false,"spatial":42}}""",
        )
        assertEquals(LPictureEnhancementMode.SvdLut, settings.mode)
        assertEquals(31, settings.options.strength)
        assertEquals(false, settings.options.protectTones)
    }

    private fun assertRgbNear(color: Int, red: Int, green: Int, blue: Int) {
        assertTrue("Unexpected color ${color.toUInt().toString(16)}",
            abs(Color.red(color) - red) <= 2 && abs(Color.green(color) - green) <= 2 &&
                abs(Color.blue(color) - blue) <= 2)
    }

    private fun sample(): Bitmap = Bitmap.createBitmap(91, 77, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until height) {
            for (x in 0 until width) {
                setPixel(x, y, Color.argb(if (x < 15) 140 else 255, 40 + x, 25 + y, 80 + x / 2))
            }
        }
    }
}
