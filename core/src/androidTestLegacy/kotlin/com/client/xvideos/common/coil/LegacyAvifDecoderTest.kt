package com.client.xvideos.common.coil

import android.graphics.Color
import android.os.Build
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LegacyAvifDecoderTest {
    @Test
    fun coilDecodesAvifAtThumbnailSize() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT < Build.VERSION_CODES.S)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val loader = ImageLoader.Builder(context)
            .components { addAvifDecoder() }
            .build()
        try {
            val request = ImageRequest.Builder(context)
                .data(Base64.decode(RED_AVIF, Base64.DEFAULT))
                .size(16, 12)
                .build()
            val result = loader.execute(request) as SuccessResult
            val bitmap = (result.image as BitmapImage).bitmap
            assertEquals(16, bitmap.width)
            assertEquals(12, bitmap.height)
            val pixel = bitmap.getPixel(8, 6)
            assertTrue(Color.red(pixel) > 225 && Color.green(pixel) < 30 && Color.blue(pixel) < 30)
        } finally {
            loader.shutdown()
        }
    }

    private companion object {
        // Однотонный красный AVIF 32×24, сгенерированный ffmpeg.
        const val RED_AVIF =
            "AAAAIGZ0eXBhdmlmAAAAAGF2aWZtaWYxbWlhZk1BMUIAAAD5bWV0YQAAAAAAAAAvaGRscgAAAAAAAAAAcGljdAAAAAAAAAAAAAAAA" +
                "FBpY3R1cmVIYW5kbGVyAAAAAA5waXRtAAAAAAABAAAAHmlsb2MAAAAARAAAAQABAAAAAQAAASEAAAAcAAAAKGlpbmYAAAAAAAEA" +
                "AAAaaW5mZQIAAAAAAQAAYXYwMUNvbG9yAAAAAGppcHJwAAAAS2lwY28AAAAUaXNwZQAAAAAAAAAgAAAAGAAAABBwaXhpAAAAAAM" +
                "ICAgAAAAMYXYxQ4EADAAAAAATY29scm5jbHgAAgACAAIAAAAAF2lwbWEAAAAAAAAAAQABBAECgwQAAAAkbWRhdAoGGBE/doAgM" +
                "hIYAAAAUAAAAuXXO98WvcwYXMg="
    }
}
