package com.client.xvideos.r.common.downloader

import com.client.xvideos.common.AppPath
import com.client.xvideos.common.io.isUnsafeItemName
import com.client.xvideos.common.io.requireInside
import com.client.xvideos.common.io.writeTextAtomically
import com.client.xvideos.common.di.ApplicationScope
import com.client.xvideos.common.json.AppJson
import com.client.xvideos.common.kdownloader.KDownloader
import com.client.xvideos.common.snackbar.SnackBar
import com.client.xvideos.r.model.GifsInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import timber.log.Timber
import androidx.compose.runtime.Immutable
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Описание элемента готового загруженного кэша R.
 *
 * @property name Имя автора (соответствует имени подпапки).
 * @property id Уникальный идентификатор ролика (соответствует имени файла).
 * @property url URL источника скачивания.
 */
@Immutable
data class ItemsRedDownload(
    val name: String = "",     //Название креатора соответствует папке
    val id: String,            //Имя файла уникально
    val url: String = "",      //Создается на этапе закачки, и после успешной закачки не используется url mp4  //https://media.redgifs.com/VictoriousGlamorousStud.m4s
)

/**
 * Отчет о постановке недостающих файлов (видео и превью) в очередь загрузчика.
 *
 * @property queuedVideo Количество видеофайлов (.mp4), поставленных в очередь.
 * @property queuedPreview Количество изображений превью (.jpg), поставленных в очередь.
 * @property skippedNoVideoUrl Пропущено из-за отсутствия валидной ссылки на видео.
 * @property skippedNoPreviewUrl Пропущено из-за отсутствия валидной ссылки на превью.
 */
@Immutable
data class RedDownloadEnqueueReport(
    val queuedVideo: Int = 0,
    val queuedPreview: Int = 0,
    val skippedNoVideoUrl: Int = 0,
    val skippedNoPreviewUrl: Int = 0
) {
    /** Суммарное количество файлов, поставленных в очередь загрузки. */
    val totalQueued: Int get() = queuedVideo + queuedPreview

    /** Суммарное количество пропущенных файлов. */
    val totalSkipped: Int get() = skippedNoVideoUrl + skippedNoPreviewUrl

    /** Флаг наличия хотя бы одного файла, поставленного в очередь. */
    val hasQueued: Boolean get() = totalQueued > 0

    /** Флаг отсутствия пропущенных файлов при постановке в очередь. */
    val isClean: Boolean get() = totalSkipped == 0
}

/**
 * Низкоуровневый сервис скачивания медиафайлов R на базе [KDownloader].
 *
 * Сохраняет видео (`.mp4`), превью (`.jpg`) и метаданные (`.info`) в каталог `AppPath.r_cache_download/<userName>/`.
 *
 * @property kDownloader Движок многопоточного скачивания файлов.
 * @param scope Корутин-скоп для выполнения дисковых операций и колбэков.
 */
@Singleton
class Downloader @Inject constructor(
    val kDownloader: KDownloader,
    @ApplicationScope private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    /**
     * Прогресс текущей загрузки:
     * - `0.0..1.0` — активный прогресс скачивания;
     * - `-2f` — состояние простоя (idle/готов);
     * - `-3f` — ошибка скачивания.
     */
    val percent = MutableStateFlow(-2f)

    init {
        // Остатки оборванных загрузок старше суток — раз за запуск, до первой
        // загрузки: уборка загрузчика раньше не вызывалась, и недокачанные
        // ролики копились на диске.
        kDownloader.cleanUp(KDownloader.STALE_DOWNLOAD_DAYS)
    }

    /** Проверяет, идет ли активный процесс скачивания. */
    fun isDownloading(): Boolean = percent.value in 0f..1f

    /** Проверяет, находится ли загрузчик в состоянии покоя. */
    fun isIdle(): Boolean = percent.value == -2f

    /** Проверяет, завершилась ли последняя загрузка ошибкой. */
    fun hasDownloadError(): Boolean = percent.value == -3f

    /**
     * Прогресс каждой активной загрузки видео по id. [percent] собирается из всех
     * сразу: параллельные загрузки не перетирают друг друга, а окончание одной не
     * выставляет «простой», пока идут остальные.
     */
    private val activeProgress = HashMap<String, Float>()

    /** Сериализует финализацию закачек (запись `.info`) и удаление из кэша. */
    private val cacheMutationMutex = Mutex()
    private val globalCacheGeneration = AtomicLong(0L)
    private val itemGenerations = ConcurrentHashMap<String, AtomicLong>()
    private val completionJobs = java.util.Collections.newSetFromMap(ConcurrentHashMap<TrackedCompletion, Boolean>())

    private class TrackedCompletion(val itemId: String, val job: Job)

    private fun itemGeneration(id: String): Long = itemGenerations[id]?.get() ?: 0L

    internal fun invalidateItem(id: String) {
        itemGenerations.computeIfAbsent(id) { AtomicLong(0L) }.incrementAndGet()
    }

    internal fun invalidateAll() {
        globalCacheGeneration.incrementAndGet()
    }

    internal suspend fun joinCompletionJobs(id: String) {
        completionJobs.filter { it.itemId == id }.forEach { it.job.join() }
    }

    internal suspend fun joinAllCompletionJobs() {
        completionJobs.forEach { it.job.join() }
    }

    internal suspend fun <T> withCacheLock(block: suspend () -> T): T = cacheMutationMutex.withLock {
        block()
    }

    private fun launchTrackedCompletion(itemId: String, block: suspend () -> Unit): Job {
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            block()
        }
        val entry = TrackedCompletion(itemId, job)
        completionJobs.add(entry)
        job.invokeOnCompletion { completionJobs.remove(entry) }
        job.start()
        return job
    }

    internal fun onVideoProgress(id: String, value: Float) = synchronized(activeProgress) {
        activeProgress[id] = value
        percent.value = activeProgress.values.average().toFloat()
    }

    internal fun onVideoFinished(id: String, failed: Boolean) = synchronized(activeProgress) {
        activeProgress.remove(id)
        percent.value = when {
            activeProgress.isNotEmpty() -> activeProgress.values.average().toFloat()
            failed -> -3f
            else -> -2f
        }
    }

    /** Состояние до постановки в очередь: меняем, только если ничего не качается. */
    internal fun setIdleState(value: Float) = synchronized(activeProgress) {
        if (activeProgress.isEmpty()) percent.value = value
    }

    /**
     * Скачивает медиафайл [item] (видео и превью), если он еще не присутствует на диске.
     * По завершении атомарно создает файл метаданных `<id>.info` и вызывает [onComplete].
     *
     * @param item Загружаемый медиаэлемент.
     * @param onComplete Коллбэк завершения загрузки.
     */
    fun downloadRedName(item: GifsInfo, onComplete: () -> Unit = {}) {

        val videoUrl = item.downloadVideoUrl()
        if (videoUrl == null || item.userName.isBlank() || item.id.isBlank()) {
            //Toast("Ошибка в названии файла или креатор")
            setIdleState(-3f)
            return
        }

        if (isUnsafeItemName(item.userName) || isUnsafeItemName(item.id)) {
            setIdleState(-3f)
            SnackBar.error("Недопустимое имя файла или креатора")
            return
        }

        val rootDir = File(AppPath.r_cache_download)
        val creatorDir = File(rootDir, item.userName)
        try {
            requireInside(rootDir, creatorDir)
        } catch (e: Exception) {
            Timber.w(e, "Downloader: недопустимый путь к папке креатора: ${item.userName}")
            setIdleState(-3f)
            SnackBar.error("Недопустимый путь к папке креатора")
            return
        }

        setIdleState(-2f)

        //Проверка того что в кеше есть запись с этим именем и кретором

        //Записи нет можно скачивать
        if (!findVideoInDownload(item.id, item.userName)) {

            val creatorPath = creatorDir.absolutePath
            creatorDir.mkdirs()

            val previewFile = File(creatorPath, "${item.id}.jpg")
            if (!previewFile.exists() || previewFile.length() == 0L) {
                enqueuePreview(item, creatorPath, showSnackBarErrors = false, onEvent = {})
            }

            val startGlobalGen = globalCacheGeneration.get()
            val startItemGen = itemGeneration(item.id)
            val request = kDownloader.newRequestBuilder(videoUrl, creatorPath, "${item.id}.mp4").tag(item.id).build()

            kDownloader.enqueue(
                request,
                onStart = {
                    Timber.i("Downloader: запуск закачки id=${item.id}")
                    onVideoProgress(item.id, 0f)
                },

                onError = {
                    // При сбое сети текст — toString() исключения: после двоеточия в нём хост.
                    Timber.e("Downloader: ошибка закачки id=${item.id}: ${it.substringBefore(':')}")
                    onVideoFinished(item.id, failed = true)
                    SnackBar.error("Ошибка закачки: $it")
                },
                // Отмена — не сбой: ролик удалили, пока он качался. Раньше она
                // приходила в onError и показывалась как «Ошибка закачки».
                onCancelled = {
                    Timber.i("Downloader: закачка отменена id=${item.id}")
                    onVideoFinished(item.id, failed = false)
                },

                onProgress = { it1 -> onVideoProgress(item.id, it1 / 100f) },
                onCompleted = {
                    Timber.i("Downloader: завершено скачивание id=${item.id}")
                    launchTrackedCompletion(item.id) {
                        var completedOk = false
                        cacheMutationMutex.withLock {
                            if (globalCacheGeneration.get() != startGlobalGen ||
                                itemGeneration(item.id) != startItemGen
                            ) {
                                onVideoFinished(item.id, failed = false)
                                return@withLock
                            }
                            val videoFile = File(creatorPath, "${item.id}.mp4")
                            if (!videoFile.exists() || videoFile.length() == 0L) {
                                videoFile.delete()
                                onVideoFinished(item.id, failed = true)
                                withContext(Dispatchers.Main) {
                                    SnackBar.error("Ошибка: скачанный файл пуст")
                                }
                                return@withLock
                            }
                            onVideoFinished(item.id, failed = false)
                            runCatching {
                                val text = AppJson.encodeToString(item)
                                File(creatorPath, "${item.id}.info").writeTextAtomically(text)
                            }.onFailure {
                                Timber.e(it, "Downloader: ошибка записи .info для ${item.id}")
                            }
                            completedOk = true
                        }
                        if (completedOk) {
                            withContext(Dispatchers.Main) {
                                SnackBar.success("Скачивание завершено")
                                onComplete()
                            }
                        }
                    }
                },
            )
        } else {
            SnackBar.info("Файл есть в кеше")
            scope.launch(Dispatchers.Main) {
                onComplete()
            }
        }

    }

    /**
     * Проверяет наличие видео и превью для [item], и докачивает только недостающие файлы.
     *
     * @param item Медиаэлемент.
     * @param onComplete Обновление списка после добавления видео.
     * @param onEvent Лог-коллбэк событий.
     * @param showSnackBarErrors Показывать ли сообщения об ошибках в снэкбаре.
     * @return [RedDownloadEnqueueReport] со статистикой постановки в очередь.
     */
    internal fun downloadMissingFiles(
        item: GifsInfo,
        onComplete: () -> Unit = {},
        onEvent: (String) -> Unit = {},
        showSnackBarErrors: Boolean = true,
        pending: MutableList<Deferred<Unit>>? = null
    ): RedDownloadEnqueueReport {
        if (item.id.isBlank() || item.userName.isBlank()) {
            return RedDownloadEnqueueReport()
        }
        if (isUnsafeItemName(item.userName) || isUnsafeItemName(item.id)) {
            return RedDownloadEnqueueReport()
        }

        val rootDir = File(AppPath.r_cache_download)
        val creatorDir = File(rootDir, item.userName)
        try {
            requireInside(rootDir, creatorDir)
        } catch (e: Exception) {
            Timber.w(e, "Downloader: недопустимый путь к папке креатора: ${item.userName}")
            return RedDownloadEnqueueReport()
        }

        val creatorPath = creatorDir.absolutePath
        creatorDir.mkdirs()

        val videoFile = File(creatorPath, "${item.id}.mp4")
        val previewFile = File(creatorPath, "${item.id}.jpg")
        val needPreview = !previewFile.exists() || previewFile.length() == 0L
        val willEnqueuePreview = needPreview && item.previewUrl() != null
        val needVideo = !videoFile.exists() || videoFile.length() == 0L
        val willEnqueueVideo = needVideo && item.downloadVideoUrl() != null

        var queuedVideo = 0
        var queuedPreview = 0
        var skippedNoVideoUrl = 0
        var skippedNoPreviewUrl = 0

        if (needPreview) {
            if (!willEnqueuePreview) {
                skippedNoPreviewUrl++
            } else {
                val finished = if (pending != null) CompletableDeferred<Unit>().also(pending::add) else null
                val previewOnComplete = if (!willEnqueueVideo) onComplete else ({})
                enqueuePreview(item, creatorPath, showSnackBarErrors, onEvent, finished, previewOnComplete)
                queuedPreview++
            }
        }

        if (needVideo) {
            if (!willEnqueueVideo) {
                skippedNoVideoUrl++
            } else {
                val finished = if (pending != null) CompletableDeferred<Unit>().also(pending::add) else null
                enqueueVideo(item, creatorPath, videoFile, showSnackBarErrors, onEvent, onComplete, finished)
                queuedVideo++
            }
        }

        if (queuedVideo == 0 && queuedPreview == 0) {
            scope.launch(Dispatchers.Main) {
                onComplete()
            }
        }

        return RedDownloadEnqueueReport(
            queuedVideo = queuedVideo,
            queuedPreview = queuedPreview,
            skippedNoVideoUrl = skippedNoVideoUrl,
            skippedNoPreviewUrl = skippedNoPreviewUrl
        )
    }

    /**
     * Вариант [downloadMissingFiles] для фонового восстановления поврежденных или незавершенных загрузок (без всплывающих снэкбаров).
     */
    internal fun downloadMissingFilesForRecovery(
        item: GifsInfo,
        onComplete: () -> Unit = {},
        onEvent: (String) -> Unit = {},
        pending: MutableList<Deferred<Unit>>? = null
    ): RedDownloadEnqueueReport {
        return downloadMissingFiles(
            item = item,
            onComplete = onComplete,
            onEvent = onEvent,
            showSnackBarErrors = false,
            pending = pending
        )
    }

    /**
     * Быстрая проверка наличия непустого `.mp4` файла в локальной папке загрузок `<r_cache_download>/<name>/<id>.mp4`.
     *
     * @param id Идентификатор медиафайла.
     * @param name Имя автора.
     * @return true, если файл существует и имеет размер более 0 байт.
     */
    fun findVideoInDownload(id: String, name: String): Boolean {
        if (id.isBlank() || name.isBlank()) return false
        if (isUnsafeItemName(name) || isUnsafeItemName(id)) return false
        val baseDir = File(AppPath.r_cache_download)
        val userDir = File(baseDir, name)
        val file = File(userDir, "$id.mp4")
        return try {
            requireInside(baseDir, userDir)
            requireInside(userDir, file)
            file.exists() && file.length() > 0L
        } catch (e: Exception) {
            Timber.w(e, "Downloader.findVideoInDownload -> Попытка выхода за пределы r_cache_download")
            false
        }
    }

    /**
     * Ставит в очередь загрузчика скачивание картинки превью (`.jpg`).
     */
    private fun enqueuePreview(
        item: GifsInfo,
        dirPath: String,
        showSnackBarErrors: Boolean,
        onEvent: (String) -> Unit,
        finished: CompletableDeferred<Unit>? = null,
        onComplete: () -> Unit = {}
    ) {
        val previewUrl = item.previewUrl() ?: return
        val requestImage = kDownloader.newRequestBuilder(previewUrl, dirPath, "${item.id}.jpg").tag(item.id).build()
        kDownloader.enqueue(
            requestImage,
            onStart = { onEvent("R Download: старт preview ${item.id}") },
            onError = { error ->
                onEvent("R Download: preview не скачан ${item.id}: $error")
                if (showSnackBarErrors) {
                    SnackBar.error("Ошибка загрузки preview: $error")
                }
                finished?.complete(Unit)
            },
            onCompleted = {
                onEvent("R Download: preview готов ${item.id}")
                finished?.complete(Unit)
                scope.launch(Dispatchers.Main) {
                    onComplete()
                }
            },
            onCancelled = {
                onEvent("R Download: preview отменён ${item.id}")
                finished?.complete(Unit)
            },
        )
    }

    /**
     * Ставит в очередь загрузчика скачивание основного видеофайла (`.mp4`).
     */
    private fun enqueueVideo(
        item: GifsInfo,
        dirPath: String,
        videoFile: File,
        showSnackBarErrors: Boolean,
        onEvent: (String) -> Unit,
        onComplete: () -> Unit,
        finished: CompletableDeferred<Unit>?
    ) {
        val videoUrl = item.downloadVideoUrl() ?: return
        val startGlobalGen = globalCacheGeneration.get()
        val startItemGen = itemGeneration(item.id)
        val request = kDownloader.newRequestBuilder(videoUrl, dirPath, "${item.id}.mp4").tag(item.id).build()
        kDownloader.enqueue(
            request,
            onStart = { onVideoProgress(item.id, 0f) },
            onError = {
                onVideoFinished(item.id, failed = true)
                onEvent("R Download: video не скачан ${item.id}: $it")
                if (showSnackBarErrors) {
                    SnackBar.error("Ошибка закачки: $it")
                }
                finished?.complete(Unit)
            },
            onCancelled = {
                onVideoFinished(item.id, failed = false)
                onEvent("R Download: video отменён ${item.id}")
                finished?.complete(Unit)
            },
            onProgress = { progress -> onVideoProgress(item.id, progress / 100f) },
            onCompleted = {
                launchTrackedCompletion(item.id) {
                    var completedOk = false
                    cacheMutationMutex.withLock {
                        if (globalCacheGeneration.get() != startGlobalGen ||
                            itemGeneration(item.id) != startItemGen
                        ) {
                            onVideoFinished(item.id, failed = false)
                            return@withLock
                        }
                        if (!videoFile.exists() || videoFile.length() == 0L) {
                            videoFile.delete()
                            onVideoFinished(item.id, failed = true)
                            onEvent("R Download: video пустой или повреждён ${item.id}")
                            if (showSnackBarErrors) {
                                withContext(Dispatchers.Main) {
                                    SnackBar.error("Ошибка: скачанный файл пуст")
                                }
                            }
                            return@withLock
                        }
                        onVideoFinished(item.id, failed = false)
                        onEvent("R Download: video готов ${item.id}")
                        val infoFile = File(dirPath, "${item.id}.info")
                        if (!infoFile.exists() || infoFile.length() == 0L) {
                            runCatching {
                                infoFile.writeTextAtomically(AppJson.encodeToString(item))
                            }.onFailure {
                                Timber.e(it, "Downloader: ошибка записи .info для ${item.id}")
                            }
                        }
                        completedOk = true
                    }
                    if (completedOk) {
                        withContext(Dispatchers.Main) {
                            onComplete()
                        }
                    }
                }.invokeOnCompletion { finished?.complete(Unit) }
            }
        )
    }
}

/**
 * Выбирает наиболее качественный доступный URL для скачивания видео (HD -> SD -> Silent).
 */
internal fun GifsInfo.downloadVideoUrl(): String? {
    return urls.hd?.takeIf { it.isNotBlank() }
        ?: urls.sd.takeIf { it.isNotBlank() }
        ?: urls.silent?.takeIf { it.isNotBlank() }
}

/**
 * Выбирает лучший URL для превью (Poster -> Thumbnail).
 */
internal fun GifsInfo.previewUrl(): String? {
    return urls.poster?.takeIf { it.isNotBlank() }
        ?: urls.thumbnail.takeIf { it.isNotBlank() }
}
