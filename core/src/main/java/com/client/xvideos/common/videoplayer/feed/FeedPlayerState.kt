package com.client.xvideos.common.videoplayer.feed

import android.content.Context
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlayerPool
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.TargetPreloadStatusControl
import com.client.xvideos.common.videoplayer.filters.createVideoFilterEffect
import com.client.xvideos.common.videoplayer.net.VideoHttpDataSource
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotionConfig
import timber.log.Timber

/**
 * Пул плееров + менеджер предзагрузки для вертикальной ленты.
 *
 * Раньше каждая страница пейджера создавала собственный `ExoPlayer`
 * (`rememberExoPlayerWithLifecycle`), и при `beyondViewportPageCount = 2` в памяти
 * жило до пяти плееров с декодерами. Здесь плееров ровно [poolCapacity], страницы
 * берут их из [playerPool] и возвращают при уходе из композиции, а соседние
 * элементы греет [preloadManager] без своих плееров.
 *
 * Все методы — только с главного потока (требование `PlayerPool`).
 */
@MainThread
@OptIn(UnstableApi::class, ExperimentalApi::class)
class FeedPlayerState(
    context: Context,
    private val poolCapacity: Int = DEFAULT_POOL_CAPACITY,
    enableInterpolation: Boolean = false,
) {
    private val appContext = context.applicationContext
    private val useSmoothMotion = enableInterpolation && SmoothMotion.isSupported(appContext)
    private val smoothMotionPlayers = mutableMapOf<ExoPlayer, SmoothMotion>()

    private val statusControl =
        object : TargetPreloadStatusControl<Int, DefaultPreloadManager.PreloadStatus> {
            var currentPlayingIndex: Int = C.INDEX_UNSET

            override fun getTargetPreloadStatus(rankingData: Int): DefaultPreloadManager.PreloadStatus {
                val tier = FeedPreloadPolicy.tierFor(rankingData, currentPlayingIndex, poolCapacity)
                // Длительность берём у самого уровня — так её нельзя перепутать
                // с чужой. Отличается только назначение отрезка: ближние уровни
                // держим в памяти, дальний — на диске.
                return when (tier) {
                    FeedPreloadTier.NEAR_LOADED, FeedPreloadTier.FAR_LOADED ->
                        DefaultPreloadManager.PreloadStatus.specifiedRangeLoaded(tier.durationMs)

                    FeedPreloadTier.CACHED_ONLY ->
                        DefaultPreloadManager.PreloadStatus.specifiedRangeCached(tier.durationMs)
                }
            }
        }

    // Не голая http-фабрика: `DefaultPreloadManager` подставляет её как есть,
    // вместо своего `DefaultDataSource.Factory`, и локальные файлы (скачанные
    // ролики отдаются голым путём, без схемы) ушли бы в Ktor как HTTP-запрос.
    // `DefaultDataSource` разбирает схему и уводит локальные файлы в
    // `FileDataSource`, а сеть — в Ktor.
    private val dataSourceFactory = DefaultDataSource.Factory(appContext, VideoHttpDataSource.factory())

    private val builder: DefaultPreloadManager.Builder =
        DefaultPreloadManager.Builder(appContext, statusControl)
            .setRenderersFactory(
                DefaultRenderersFactory(appContext)
                    // Media3 1.11.1 sends resize messages to both video renderers.
                    // An effects sink on the prewarming renderer has no display surface yet.
                    .experimentalSetEnableMediaCodecVideoRendererPrewarming(!useSmoothMotion)
            )
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 5_000,
                        /* maxBufferMs = */ 20_000,
                        /* bufferForPlaybackMs = */ 500,
                        /* bufferForPlaybackAfterRebufferMs = */
                        DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
                    )
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build()
            )
            .setCache(FeedVideoCache.get(appContext))
            .setDataSourceFactory(dataSourceFactory)

    /**
     * Пул плееров ленты.
     *
     * `PlayerPool.yield()` при возврате плеера сбрасывает только `playWhenReady`,
     * `stop()` и `clearMediaItems()`. Любое другое свойство (громкость,
     * видеоэффекты, скорость) пул не трогает — страница обязана выставлять их
     * **при получении** плеера, эффектом с ключом `player`.
     *
     * Именно при получении, а не через `playerTeardown` у `rememberPooledPlayer`.
     * Teardown выполняется внутри деактивации подкомпозиции Compose, в один момент
     * с отцеплением surface у `ContentFrame`: лишняя работа над плеером там роняет
     * операцию по таймауту (`ERROR_CODE_TIMEOUT`, `ExoPlaybackException: Unexpected
     * runtime error`), плеер уходит в `STATE_IDLE` и возвращается в пул сломанным.
     * Через несколько свайпов так вырождаются все плееры пула, и лента встаёт на
     * вечном спиннере. Проверено на устройстве: с `setVideoEffects` в teardown
     * таймаут ловится на 3-5 свайпе, без него за 20 свайпов не воспроизводится.
     */
    val playerPool: PlayerPool<ExoPlayer> = PlayerPool(poolCapacity) {
        builder.buildExoPlayer().apply {
            if (useSmoothMotion) {
                val smoothMotion = SmoothMotion.install(
                    this,
                    appContext,
                    SmoothMotionConfig(
                        enabled = false,
                        redrawPausedFrameOnSurfaceChange = false,
                    ),
                )
                smoothMotionPlayers[this] = smoothMotion
                if (smoothMotion.isSupported) {
                    effectsTracker.markSmoothMotionInstalled(this)
                }
            }
            repeatMode = Player.REPEAT_MODE_ONE
            videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
            setHandleAudioBecomingNoisy(true)
            // Держим кодеки прогретыми между страницами — иначе выигрыш от пула
            // съедается пересозданием декодера на каждом свайпе.
            setForegroundMode(true)
        }
    }

    val preloadManager: DefaultPreloadManager = builder.build()

    fun smoothMotionFor(player: ExoPlayer): SmoothMotion? {
        verifyMainThread()
        return smoothMotionPlayers[player]
    }

    /** Учёт отданного в прогрев. Вся арифметика — в [FeedPreloadRegistry]. */
    private val registry = FeedPreloadRegistry<MediaItem>()

    /**
     * Применить решение реестра к менеджеру прогрева.
     *
     * `Replace` снимает старый элемент перед добавлением нового: без этого
     * `BasePreloadManager` положил бы новый holder поверх старого через `put()`,
     * не освободив предыдущий.
     *
     * Имя не `apply`: так называется scope-функция стандартной библиотеки, и
     * затенять её членом класса — верный способ получить неочевидный вызов.
     */
    private fun applyAction(index: Int, action: PreloadAction<MediaItem>) {
        when (action) {
            is PreloadAction.None -> Unit
            is PreloadAction.Add -> preloadManager.add(action.item, index)
            is PreloadAction.Replace -> {
                preloadManager.remove(action.old)
                preloadManager.add(action.new, index)
            }
        }
    }

    /**
     * Ключ элемента для preload-менеджера. `mediaId` — позиция в ленте (по нему
     * менеджер удаляет элементы), `customCacheKey` — сам url, чтобы дисковый кеш
     * переживал перетасовку списка.
     *
     * `customCacheKey` ставим только прогрессивным потокам. Адаптивным его
     * запрещает `DownloadRequest` (`customCacheKey must be null for type: 2`), а
     * до него доходит `PreCacheHelper` на уровне прогрева `specifiedRangeCached` —
     * с ключом приложение падало на первом же дальнем элементе ленты. Плейлист
     * и сегменты HLS кешируются по своим адресам, отдельный ключ им не нужен.
     *
     * Тип определяет `Util.inferContentType` — то же, чем пользуется сам media3.
     * Проверка `endsWith(".m3u8")` ломалась бы на подписанном url с `?token=…`
     * и на редиректе, то есть ровно там, где краш и вернулся бы.
     */
    fun mediaItemFor(index: Int, url: String): MediaItem {
        val uri = url.toUri()
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(index.toString())
            .apply {
                if (Util.inferContentType(uri) == C.CONTENT_TYPE_OTHER) setCustomCacheKey(url)
            }
            .build()
    }

    /** Источник для страницы: уже прогретый, либо добавленный сейчас. */
    fun mediaSourceFor(mediaItem: MediaItem, index: Int): MediaSource {
        verifyMainThread()
        preloadManager.getMediaSource(mediaItem)?.let { return it }
        val action = registry.track(index, mediaItem)
        applyAction(index, action)
        // add() сам по себе только кладёт holder в карту. Без invalidate()
        // менеджер не пересобирает очередь приоритетов, и добавленный страницей
        // элемент не греется до следующего внешнего invalidate — а на одиночном
        // экране такого вызова нет вовсе.
        if (action !is PreloadAction.None) preloadManager.invalidate()
        val preloaded = preloadManager.getMediaSource(mediaItem)
        if (preloaded != null) return preloaded
        // Метод зовётся из playerSetup прямо во время свайпа. Уронить приложение
        // здесь нельзя: играем мимо прогрева тем же стеком датасорсов.
        Timber.w("preloadManager не отдал источник для ${mediaItem.mediaId} — играем мимо прогрева")
        return fallbackSourceFactory.createMediaSource(mediaItem)
    }

    /**
     * Запасная фабрика на случай, когда preload-менеджер не отдал источник.
     * Тот же [dataSourceFactory], что и у прогрева, — иначе локальные файлы
     * снова ушли бы в Ktor как HTTP-запрос.
     */
    private val fallbackSourceFactory: MediaSource.Factory =
        DefaultMediaSourceFactory(appContext).setDataSourceFactory(dataSourceFactory)

    fun updateCurrentPage(index: Int) {
        verifyMainThread()
        statusControl.currentPlayingIndex = index
        // Отдельный invalidate() не нужен: setCurrentPlayingIndex доходит до
        // SimpleRankingDataComparator, а тот при смене индекса синхронно дёргает
        // InvalidationListener, который BasePreloadManager в конструкторе повесил
        // на собственный invalidate().
        preloadManager.setCurrentPlayingIndex(index)
    }

    private val effectsTracker = FeedVideoEffectsTracker(
        filterEffectFactory = { createVideoFilterEffect(appContext, allowCas = true) },
    )

    /**
     * Синхронизирует видеоэффекты [player] без лишних повторных вызовов `setVideoEffects`.
     * Повторный вызов при уже живом видеографе блокирует поток плеера и на свайпе
     * приводит к `ERROR_CODE_TIMEOUT` на отцеплении surface.
     */
    fun applyVideoEffects(
        player: ExoPlayer,
        autoRotate: Boolean,
        enableVideoFilters: Boolean,
    ) {
        verifyMainThread()
        val smoothMotionEffect = smoothMotionPlayers[player]?.takeIf { it.isSupported }?.effect
        effectsTracker.apply(
            player = player,
            smoothMotionEffect = smoothMotionEffect,
            autoRotate = autoRotate,
            enableVideoFilters = enableVideoFilters,
        )
    }

    /**
     * Держать ли кодеки прогретыми.
     *
     * `setForegroundMode(true)` удерживает декодеры даже на снятом `playWhenReady`,
     * поэтому на уходе приложения в фон режим нужно снимать явно — иначе плееры
     * пула держат аппаратные декодеры всё время, пока приложение свёрнуто.
     */
    fun setForegroundMode(foreground: Boolean) {
        verifyMainThread()
        playerPool.executeForAll { setForegroundMode(foreground) }
    }

    /** Элементы вошли в окно вокруг текущей страницы. `urlAt` возвращает null, если элемент ещё не подгружен пейджингом. */
    fun addRange(indices: IntRange, urlAt: (Int) -> String?) {
        verifyMainThread()
        indices.forEach { index ->
            val url = urlAt(index)
            if (url == null) {
                registry.markPending(index)
                return@forEach
            }
            applyAction(index, registry.track(index, mediaItemFor(index, url)))
        }
        preloadManager.invalidate()
    }

    /** Догреть индексы, у которых url не было в момент входа в окно. */
    fun retryPending(urlAt: (Int) -> String?) {
        verifyMainThread()
        val waiting = registry.pendingIndices()
        if (waiting.isEmpty()) return
        var resolvedAny = false
        waiting.forEach { index ->
            val url = urlAt(index) ?: return@forEach
            applyAction(index, registry.track(index, mediaItemFor(index, url)))
            resolvedAny = true
        }
        if (resolvedAny) preloadManager.invalidate()
    }

    /** Элементы вышли из окна — снимаем с прогрева по собственному учёту. */
    fun removeRange(indices: IntRange) {
        verifyMainThread()
        indices.forEach { index ->
            val mediaItem = registry.forget(index) ?: return@forEach
            preloadManager.remove(mediaItem)
        }
    }

    /** Кеш ([FeedVideoCache]) намеренно не трогаем: он процессный. */
    fun release() {
        verifyMainThread()
        registry.clear()
        smoothMotionPlayers.values.forEach(SmoothMotion::release)
        smoothMotionPlayers.clear()
        effectsTracker.clear()
        playerPool.release()
        preloadManager.release()
    }

    /**
     * Тот же контракт, что у `PlayerPool.verifyMainThread()`: реестр прогрева и
     * `DefaultPreloadManager` не потокобезопасны, а нарушение видно не сразу —
     * оно всплывает рассинхроном учёта через десятки свайпов.
     */
    private fun verifyMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "FeedPlayerState: все методы только с главного потока"
        }
    }

    companion object {
        /**
         * Ёмкость пула ровно по числу живых страниц пейджера
         * (`beyondViewportPageCount = 1` даёт три страницы), без запаса — и этого
         * достаточно.
         *
         * Работает это так: наблюдаемо Compose в `applyChanges` вызывает
         * `onForgotten` уходящей страницы раньше `onRemembered` пришедшей, то есть
         * `PlayerPool.yield()` возвращает плеер в канал до того, как новая страница
         * начнёт его просить. Вдобавок `rememberPooledPlayer` зовёт `acquire()` из
         * `scope.launch`, то есть уже после кадра.
         *
         * Порядок вызовов внутри `applyChanges` — деталь реализации Compose, а не
         * контракт. Опираемся на прогон на устройстве: 20 свайпов подряд без
         * спиннера от исчерпания пула. Если порядок когда-нибудь изменится,
         * симптомом будет ровно спиннер на свайпе — поднимать ёмкость до четырёх
         * тогда и придётся, ценой памяти, ради снижения которой пул и вводился.
         */
        const val DEFAULT_POOL_CAPACITY = 3
    }
}
