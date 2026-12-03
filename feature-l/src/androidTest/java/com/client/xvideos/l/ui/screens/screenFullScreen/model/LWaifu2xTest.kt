package com.client.xvideos.l.ui.screens.screenFullScreen.model

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.asImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LWaifu2xTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun doublesOddSizedImageAcrossTileBoundaryAndCachesResult() = runBlocking {
        val input = Bitmap.createBitmap(129, 19, Bitmap.Config.ARGB_8888)
        input.eraseColor(Color.rgb(210, 80, 35))
        val key = "test-${UUID.randomUUID()}"
        try {
            val progress = mutableListOf<Int>()
            val result = LWaifu2x.enhance(context, key, input.asImage(), onProgress = progress::add)
            try {
                val decoded = BitmapFactory.decodeFile(result.path)
                try {
                    assertEquals(258, decoded.width)
                    assertEquals(38, decoded.height)
                    assertNotEquals(Color.BLACK, decoded.getPixel(257, 19))
                    assertEquals(255, Color.alpha(decoded.getPixel(257, 19)))
                    assertEquals(100, progress.last())
                    val cached = LWaifu2x.enhance(context, key, input.asImage()) { error("Unexpected cache miss") }
                    assertEquals(result, cached)
                } finally {
                    decoded.recycle()
                }
            } finally {
                result.delete()
            }
        } finally {
            input.recycle()
        }
    }

    @Test
    fun cpuModelProcessesAnOddTileAndPreservesAlpha() {
        val width = 13
        val height = 11
        val source = IntArray((width + 14) * (height + 14)) { Color.argb(137, 210, 80, 35) }
        val target = IntArray(width * height * 4)
        val model = LWaifu2xNative.create(context.assets, useGpu = false)
        assertNotEquals(0L, model)
        try {
            assertTrue(LWaifu2xNative.upscaleTile(model, source, width, height, target))
            assertTrue(target.all { Color.alpha(it) == 137 && Color.red(it) > Color.blue(it) })
        } finally {
            LWaifu2xNative.destroy(model)
        }
    }
}
