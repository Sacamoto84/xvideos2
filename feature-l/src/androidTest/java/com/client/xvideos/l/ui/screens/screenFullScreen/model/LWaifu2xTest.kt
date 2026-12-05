package com.client.xvideos.l.ui.screens.screenFullScreen.model

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.asImage
import com.client.xvideos.l.model.Waifu2xNoiseLevel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class LWaifu2xTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun vulkanMatchesCpuOnAColoredTile() {
        val width = 128
        val height = 128
        val stride = width + 14
        val source = IntArray(stride * (height + 14)) { index ->
            val x = index % stride
            val y = index / stride
            Color.rgb(27 + x, 51 + y, if (x + y < 130) 60 else 190)
        }
        val cpu = IntArray(width * height * 4)
        val gpu = IntArray(cpu.size)
        val gpuModel = LWaifu2xNative.create(context.assets, Waifu2xNoiseLevel.Level1.value, useGpu = true)
        assumeTrue("Vulkan is unavailable", gpuModel != 0L)
        try {
            val cpuModel = LWaifu2xNative.create(context.assets, Waifu2xNoiseLevel.Level1.value, useGpu = false)
            assertNotEquals(0L, cpuModel)
            try {
                assertTrue(LWaifu2xNative.upscaleTile(cpuModel, source, width, height, cpu))
                assertTrue(LWaifu2xNative.upscaleTile(gpuModel, source, width, height, gpu))
            } finally {
                LWaifu2xNative.destroy(cpuModel)
            }
        } finally {
            LWaifu2xNative.destroy(gpuModel)
        }
        val mismatches = cpu.indices.count { i ->
            abs(Color.red(cpu[i]) - Color.red(gpu[i])) > 16 ||
                abs(Color.green(cpu[i]) - Color.green(gpu[i])) > 16 ||
                abs(Color.blue(cpu[i]) - Color.blue(gpu[i])) > 16
        }
        assertTrue("Vulkan differs from CPU on $mismatches of ${cpu.size} pixels", mismatches < cpu.size / 100)
    }

    @Test
    fun doublesOddSizedImageAcrossTileBoundaryAndCachesResult() = runBlocking {
        val input = Bitmap.createBitmap(129, 19, Bitmap.Config.ARGB_8888)
        input.eraseColor(Color.rgb(210, 80, 35))
        val key = "test-${UUID.randomUUID()}"
        try {
            val progress = mutableListOf<Int>()
            val result = LWaifu2x.enhance(context, key, input.asImage(), onProgress = progress::add)
            assertEquals(258, result.width)
            assertEquals(38, result.height)
            assertNotEquals(Color.BLACK, result.getPixel(257, 19))
            assertEquals(255, Color.alpha(result.getPixel(257, 19)))
            assertEquals(100, progress.last())
            val cached = LWaifu2x.enhance(context, key, input.asImage()) { error("Unexpected cache miss") }
            assertSame(result, cached)
            val alternate = LWaifu2x.enhance(context, key, input.asImage(), noiseLevel = Waifu2xNoiseLevel.Off) {}
            assertNotSame(result, alternate)
            val previousPage = LWaifu2x.enhance(context, key, input.asImage()) { error("Unexpected cache miss") }
            assertSame(result, previousPage)
            LWaifu2x.enhance(context, "$key-next", input.asImage()) {}
            LWaifu2x.enhance(context, "$key-other", input.asImage()) {}
            val fromDisk = LWaifu2x.enhance(context, key, input.asImage()) { error("Unexpected disk cache miss") }
            assertNotSame(result, fromDisk)
            assertTrue(result.sameAs(fromDisk))
        } finally {
            input.recycle()
        }
    }

    @Test
    fun allCpuModelsProcessAnOddTileAndPreserveAlpha() {
        val width = 13
        val height = 11
        val source = IntArray((width + 14) * (height + 14)) { Color.argb(137, 210, 80, 35) }
        val target = IntArray(width * height * 4)
        for (level in Waifu2xNoiseLevel.entries) {
            val model = LWaifu2xNative.create(context.assets, level.value, useGpu = false)
            assertNotEquals(level.label, 0L, model)
            try {
                assertTrue(level.label, LWaifu2xNative.upscaleTile(model, source, width, height, target))
                assertTrue(level.label, target.all { Color.alpha(it) == 137 && Color.red(it) > Color.blue(it) })
            } finally {
                LWaifu2xNative.destroy(model)
            }
        }
    }
}
