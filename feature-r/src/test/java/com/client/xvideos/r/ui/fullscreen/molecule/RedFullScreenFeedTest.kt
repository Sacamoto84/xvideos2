package com.client.xvideos.r.ui.fullscreen.molecule

import com.client.xvideos.r.model.GifsInfo
import com.client.xvideos.r.model.URL1
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RedFullScreenFeedTest {

    private val sampleFallback = GifsInfo(
        id = "fallback",
        urls = URL1(hd = "file:///sample_0.mp4"),
    )

    private val samplePaged = GifsInfo(
        id = "paged",
        urls = URL1(hd = "file:///sample_1.mp4"),
    )

    @Test
    fun `стартовая страница использует fallbackItem пока список пейджинга пуст`() {
        val resolved = resolveFeedPageItem(
            currentItem = null,
            fallbackItem = sampleFallback,
            index = 2,
            startIndex = 2,
            showAppendError = false,
        )

        assertEquals(sampleFallback, resolved)
    }

    @Test
    fun `при появлении элемента списка используется currentItem в той же ветке`() {
        val resolved = resolveFeedPageItem(
            currentItem = samplePaged,
            fallbackItem = sampleFallback,
            index = 2,
            startIndex = 2,
            showAppendError = false,
        )

        assertEquals(samplePaged, resolved)
    }

    @Test
    fun `соседняя незагруженная страница и ошибка дозагрузки не подменяются fallbackItem`() {
        assertNull(
            resolveFeedPageItem(
                currentItem = null,
                fallbackItem = sampleFallback,
                index = 3,
                startIndex = 2,
                showAppendError = false,
            ),
        )
        assertNull(
            resolveFeedPageItem(
                currentItem = null,
                fallbackItem = sampleFallback,
                index = 2,
                startIndex = 2,
                showAppendError = true,
            ),
        )
    }
}
