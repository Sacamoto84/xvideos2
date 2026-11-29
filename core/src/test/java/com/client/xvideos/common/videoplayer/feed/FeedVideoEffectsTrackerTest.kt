package com.client.xvideos.common.videoplayer.feed

import androidx.media3.common.Effect
import androidx.media3.exoplayer.ExoPlayer
import com.client.xvideos.common.videoplayer.filters.VideoFilterValues
import com.client.xvideos.common.videoplayer.filters.createVideoFilterEffectForTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

class FeedVideoEffectsTrackerTest {

    private data class FakeEffect(val tag: String) : Effect

    private class FakePlayer {
        val calls = mutableListOf<List<Effect>>()
        val instance: ExoPlayer = Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "setVideoEffects" -> {
                    @Suppress("UNCHECKED_CAST")
                    calls += args[0] as List<Effect>
                    null
                }
                "equals" -> proxy === args[0]
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FakeExoPlayer"
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    Double::class.javaPrimitiveType -> 0.0
                    else -> null
                }
            }
        } as ExoPlayer
    }

    private fun newTracker(): FeedVideoEffectsTracker = FeedVideoEffectsTracker(
        filterEffectFactory = { createVideoFilterEffectForTest("prefs") { VideoFilterValues.Neutral } },
        rotationEffectFactory = { degrees -> FakeEffect("rotate:$degrees") },
    )

    @Test
    fun `повторное использование плееров пула не вызывает setVideoEffects на свайпах`() {
        val tracker = newTracker()
        val pool = List(3) { idx ->
            val holder = FakePlayer()
            val sm = FakeEffect("sm:$idx")
            tracker.markSmoothMotionInstalled(holder.instance)
            holder to sm
        }

        // Имитация 12 свайпов по пулу из 3 плееров (playerSetup + LaunchedEffect на каждой странице)
        repeat(12) { pageIndex ->
            val (holder, sm) = pool[pageIndex % pool.size]
            // playerSetup
            tracker.apply(
                player = holder.instance,
                smoothMotionEffect = sm,
                autoRotate = false,
                enableVideoFilters = true,
            )
            // LaunchedEffect
            tracker.apply(
                player = holder.instance,
                smoothMotionEffect = sm,
                autoRotate = false,
                enableVideoFilters = true,
            )
        }

        // На каждом из 3 плееров setVideoEffects вызвался ровно один раз (до первого prepare)
        pool.forEach { (holder, _) ->
            assertEquals(1, holder.calls.size)
            assertEquals(3, holder.calls.single().size)
        }
    }

    @Test
    fun `смена autoRotate пересобирает эффекты ровно один раз`() {
        val tracker = newTracker()
        val holder = FakePlayer()
        val sm = FakeEffect("sm")
        tracker.markSmoothMotionInstalled(holder.instance)

        tracker.apply(holder.instance, sm, autoRotate = false, enableVideoFilters = true)
        assertEquals(1, holder.calls.size)

        // Включаем autoRotate -> true (-90f)
        tracker.apply(holder.instance, sm, autoRotate = true, enableVideoFilters = true)
        // Повторный проход того же состояния — no-op
        tracker.apply(holder.instance, sm, autoRotate = true, enableVideoFilters = true)
        assertEquals(2, holder.calls.size)
        assertEquals(FakeEffect("rotate:-90.0"), holder.calls[1].first())

        // Выключаем autoRotate -> false (0f)
        tracker.apply(holder.instance, sm, autoRotate = false, enableVideoFilters = true)
        assertEquals(3, holder.calls.size)
        assertEquals(FakeEffect("rotate:0.0"), holder.calls[2].first())
    }

    @Test
    fun `без SmoothMotion и фильтров при выключенном autoRotate эффекты не ставятся вообще`() {
        val tracker = newTracker()
        val holder = FakePlayer()

        repeat(6) {
            tracker.apply(holder.instance, smoothMotionEffect = null, autoRotate = false, enableVideoFilters = false)
        }

        assertEquals(0, holder.calls.size)
    }

    @Test
    fun `FeedVideoEffectsPolicy возвращает null при совпадении конфигурации`() {
        val first = FeedVideoEffectsPolicy.nextSpec(
            previous = FeedVideoEffectsSpec(rotationDegrees = null, includeSmoothMotion = true, includeVideoFilters = false),
            autoRotate = false,
            hasSmoothMotion = true,
            enableVideoFilters = true,
        )
        assertNotNull(first)
        assertEquals(0f, first?.rotationDegrees)

        val second = FeedVideoEffectsPolicy.nextSpec(
            previous = first,
            autoRotate = false,
            hasSmoothMotion = true,
            enableVideoFilters = true,
        )
        assertNull(second)

        val rotated = FeedVideoEffectsPolicy.nextSpec(
            previous = first,
            autoRotate = true,
            hasSmoothMotion = true,
            enableVideoFilters = true,
        )
        assertNotNull(rotated)
        assertEquals(-90f, rotated?.rotationDegrees)
    }
}
