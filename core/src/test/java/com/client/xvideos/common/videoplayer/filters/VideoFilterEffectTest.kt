package com.client.xvideos.common.videoplayer.filters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class VideoFilterEffectTest {

    @Test
    fun `эффекты с одним источником настроек равны для InputVideoSink`() {
        val sharedKey = Any()
        val first = createVideoFilterEffectForTest(sharedKey) { VideoFilterValues.Neutral }
        val second = createVideoFilterEffectForTest(sharedKey) { VideoFilterValues(brightness = 15) }

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    @Test
    fun `эффекты с разными источниками настроек не равны`() {
        val first = createVideoFilterEffectForTest(Any()) { VideoFilterValues.Neutral }
        val second = createVideoFilterEffectForTest(Any()) { VideoFilterValues.Neutral }

        assertNotEquals(first, second)
    }
}
