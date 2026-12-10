package com.client.xvideos.l.repository

import com.client.xvideos.common.fileDB.folder.AppFileDatabase
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.common.settings.element.SavedCredentials
import com.client.xvideos.common.snackbar.SnackBar
import com.client.xvideos.common.util.toMD5
import com.client.xvideos.l.KtorRequestHandler
import com.client.xvideos.l.LHttpResponse
import com.client.xvideos.l.LServerErrorException
import com.client.xvideos.l.LWrongCredentialsException
import com.client.xvideos.l.model.UserProfile
import com.client.xvideos.l.net.albumPicturesRequest
import com.client.xvideos.l.net.json.LJson
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import timber.log.Timber
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Состояние антибот-защиты (Cloudflare / HTML challenge) для отображения в UI и управления повторными попытками.
 *
 * @property active Активен ли режим ожидания кулдауна после получения HTML вместо JSON.
 * @property message Текстовое описание ошибки или причины блокировки.
 * @property retryAtMs Метка времени (UTC мс), до которой сетевые запросы заблокированы кулдауном.
 * @property retryDelayMs Длительность задержки перед повторной попыткой в миллисекундах.
 * @property requestHash Хэш запроса, вызвавшего срабатывание защиты.
 * @property updatedAtMs Время последнего обновления состояния защиты.
 */
data class LRepositoryProtectionUiState(
    val active: Boolean = false,
    val message: String = "",
    val retryAtMs: Long = 0L,
    val retryDelayMs: Long = 0L,
    val requestHash: String? = null,
    val updatedAtMs: Long = 0L
) {
    /**
     * Возвращает оставшееся время кулдауна в миллисекундах от текущего момента [nowMs].
     */
    fun remainingMs(nowMs: Long = System.currentTimeMillis()): Long {
        return (retryAtMs - nowMs).coerceAtLeast(0L)
    }
}

/**
 * Центральный сетевой репозиторий модуля L.
 *
 * Отвечает за:
 * - управление сессией пользователя и авторизацией в [KtorRequestHandler];
 * - вызовы REST API с текущей сессией;
 * - многоуровневое кэширование ответов (RAM LRU-кэш, постоянный ROM-кэш);
 * - обработку антибот-защиты (HTML challenge/Cloudflare) с экспоненциальным кулдауном;
 * - троттлинг сетевых запросов с минимальным интервалом;
 * - повторы запроса при обрыве соединения и отказе шлюза, с паузой вне очереди запросов.
 *
 * @param fileDb Локальная файловая база данных для доступа к ROM-кэшам.
 * @param credentials Сохранённые логин и пароль с номером записи, одним снимком;
 * пустой профиль — анонимный режим.
 * @param engineFactory Движок HTTP для тестов; `null` — боевой OkHttp.
 * @param notifyAnonymousFallback Сообщение пользователю, что вход не удался и запросы идут анонимно.
 * @param nowMs Текущее время в миллисекундах; подменяется в тестах.
 * @param retryBackoffMs Шаг паузы между повторами запроса; подменяется в тестах.
 */
open class Repository(
    fileDb: AppFileDatabase,
    private val credentials: () -> SavedCredentials = ::savedCredentials,
    private val engineFactory: (() -> HttpClientEngine)? = null,
    private val notifyAnonymousFallback: (String) -> Unit = SnackBar::warning,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val retryBackoffMs: Long = RETRY_BACKOFF_MS,
) {

    @Volatile
    private var handler = createHandler()

    @Volatile
    private var activeRomCacheScope: String = "anon"

    private val authMutex = Mutex()

    /**
     * Профиль, вход по которому не удался. Пока сохранены те же логин и пароль
     * и не наступило [loginRetryAtMs], запросы идут анонимно без новых попыток
     * входа. Читается и пишется только под [authMutex].
     */
    private var anonymousFallbackFor: UserProfile? = null
    private var anonymousLoginFailure: Throwable? = null

    /**
     * Когда вход по [anonymousFallbackFor] пробуют снова. [Long.MAX_VALUE] —
     * никогда: сервер отверг логин или пароль. После временного отказа (нет
     * сети, сервер упал) это [L_LOGIN_RETRY_INTERVAL_MS] от попытки: раньше и
     * такой отказ запоминался до перезапуска, и приложение, открытое без сети,
     * оставалось анонимным, когда сеть уже вернулась.
     * Читается и пишется только под [authMutex].
     */
    private var loginRetryAtMs = Long.MAX_VALUE

    /**
     * Номер записи профиля, под который приведена сессия; `null` — запросов
     * ещё не было. Читается и пишется только под [authMutex].
     */
    private var seenCredentialsRevision: Int? = null

    private val requestMutex = Mutex()

    /** Растёт при каждой очистке RAM-кэша. Читается и пишется только под замком [ramCache]. */
    private var ramCacheGeneration = 0

    /**
     * Ответы запросов в памяти. Читается и пишется только под `synchronized`
     * на самом себе: операции с ним не приостанавливаются, и отмена корутины
     * не может застать очистку на полпути. Раньше кэш охранял `Mutex`, и
     * запрос, отменённый в его ожидании, оставлял в кэше ответы прежнего
     * режима входа — после выхода их получал аноним.
     */
    private val ramCache = object : LinkedHashMap<String, String>(RAM_CACHE_MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > RAM_CACHE_MAX_ENTRIES
        }
    }

    @Volatile
    private var lastNetworkRequestAtMs = 0L

    // AtomicLong, а не @Volatile: cooldown продлевают параллельные запросы,
    // и "сравнил-записал" на volatile терял большее значение.
    private val htmlChallengeCooldownUntilMs = AtomicLong(0L)

    /**
     * Состояние антибот-защиты для экрана альбома.
     *
     * `StateFlow`, а не `mutableStateOf`: слой данных не должен зависеть от
     * рантайма Compose. Сторож слоёв это не ловил — он сравнивает только
     * импорты своего раздела и про `androidx.compose` ничего не знает. Писалось
     * оно к тому же из фоновых корутин, то есть snapshot-состояние менялось вне
     * главного потока.
     */
    private val _protectionUiState = MutableStateFlow(LRepositoryProtectionUiState())
    val protectionUiState: StateFlow<LRepositoryProtectionUiState> = _protectionUiState.asStateFlow()

    private val cacheUrlStringRomDao = fileDb.cacheUrlStringRom
    private val lAlbumBundleCacheDao = fileDb.lAlbumBundleCache

    /**
     * Номер записи сохранённого профиля. По нему зависимые от аккаунта данные
     * узнают, что профиль перезаписан и они больше не годятся.
     */
    open fun profileRevision(): Int = credentials().revision

    internal suspend fun sessionLoginNetworkFailure(revision: Int): IOException? = authMutex.withLock {
        if (seenCredentialsRevision == revision) anonymousLoginFailure as? IOException else null
    }

    /** Сбрасывает cookie сессии, которую сайт не распознал. */
    internal suspend fun handleRejectedSession(revision: Int, retry: Boolean): Boolean = authMutex.withLock {
        if (!handler.loggedIn || seenCredentialsRevision != revision) return@withLock false
        val saved = credentials()
        if (saved.revision != revision || !saved.isComplete) return@withLock false

        val profile = UserProfile(email = saved.login.trim(), password = saved.password)
        dropSession()
        if (retry) {
            Timber.i("L session rejected by site API; renewing once")
            logInIfNeeded(profile)
        } else {
            fallBackToAnonymous(profile, LSessionRequiredException())
        }
        handler.loggedIn
    }

    private fun createHandler(): KtorRequestHandler {
        return KtorRequestHandler(
            timeoutMillis = 15000,
            engineOverride = engineFactory?.invoke(),
        )
    }

    /**
     * Сохранённый профиль перезаписан или пуст: забывает неудачный вход и,
     * если клиент ещё вошедший, закрывает его сессию. Вызывать под [authMutex].
     *
     * Так работает выход: настройки только стирают логин и пароль, а следующий
     * запрос приходит сюда. Раньше сессию закрывал отдельный `logout()`, но
     * настройки его не вызывали — после «Выйти» запросы до перезапуска шли от
     * имени прежнего пользователя, и RAM-кэш отдавал его ответы.
     *
     * Память о неудачном входе сбрасывается всегда: иначе «выйти и ввести те
     * же логин и пароль» после отказа сервера не давало новой попытки.
     *
     * Клиент меняется под [requestMutex]: без него close() старого клиента
     * приходился на середину выполняющегося запроса. От смены клиента до
     * очистки кэша нет точек приостановки: отмена вызывающего не оставит новый
     * клиент со старым кэшем.
     *
     * Признак антибот-защиты здесь не трогаем: пауза запросов от выхода не
     * проходит, и следующий запрос её ждёт. Раньше выход гасил признак, экран
     * альбома переставал показывать ожидание, а список молча висел до конца
     * паузы. Признак снимет первый успешный ответ.
     */
    private suspend fun dropSession() {
        anonymousFallbackFor = null
        anonymousLoginFailure = null
        loginRetryAtMs = Long.MAX_VALUE
        if (!handler.loggedIn) return

        requestMutex.withLock {
            val oldHandler = handler
            handler = createHandler()
            activeRomCacheScope = "anon"
            oldHandler.close()
            clearRamCache()
        }
    }

    /**
     * Приводит сессию в соответствие с сохранёнными логином и паролем: входит,
     * если они заданы, и закрывает сессию, если их стёрли или перезаписали
     * ([dropSession]).
     *
     * Неудачный вход не закрывает раздел: запросы идут анонимно, как после
     * «Пропустить», а пользователь получает одно предупреждение. Снова вход
     * пробуют после смены логина или пароля либо, если отказ был временным,
     * когда наступит [loginRetryAtMs]. Раньше отказ входа возвращался ошибкой
     * из каждого запроса и вход повторялся на каждом запросе — при сломанной
     * авторизации на сервере L не открывался вовсе, хотя анонимные запросы
     * проходили.
     */
    private suspend fun ensureAuthenticated(): Result<Unit> {
        return try {
            authMutex.withLock {
                // Значения и номер записи приходят одним снимком: между ними
                // нет окна, в котором запись дала бы новый профиль со старым
                // номером и лишний сброс сессии на следующем запросе.
                val saved = credentials()
                val profile = UserProfile(email = saved.login.trim(), password = saved.password)
                // Профиль перезаписали — прежняя сессия и память о неудачном
                // входе к нему не относятся, даже если логин и пароль те же.
                // Раньше сброс шёл только по пустому профилю, а «Выйти» и
                // «Войти» в настройках идут подряд, без запроса между ними:
                // пустого профиля репозиторий не видел, новый вход уходил с
                // cookie прежнего пользователя, а отвергнутые данные не
                // пробовались снова. Номер — единственный признак: стереть
                // профиль, не записав его, в приложении нельзя.
                if (saved.revision != seenCredentialsRevision) dropSession()
                seenCredentialsRevision = saved.revision
                val loginAllowed = profile != anonymousFallbackFor || nowMs() >= loginRetryAtMs
                // Без логина или пароля работаем анонимно (сервер отдаёт меньше
                // альбомов), с ними — входим.
                if (profile.isValid && loginAllowed) logInIfNeeded(profile)
                activeRomCacheScope = if (handler.loggedIn) "rev_${saved.revision}" else "anon"
                SUCCESS_UNIT
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "L API login error")
            Result.failure(e)
        }
    }

    /** Входит по [profile], если сессии с ним ещё нет. Вызывать под [authMutex]. */
    private suspend fun logInIfNeeded(profile: UserProfile) {
        handler.setCredentials(profile.email, profile.password)
        if (handler.loggedIn) return

        val login = handler.login()
        login.onSuccess {
            anonymousFallbackFor = null
            anonymousLoginFailure = null
        }
            .onFailure { fallBackToAnonymous(profile, it) }
        // Ключ RAM-кэша — только тело запроса, а вошедшему и анониму сервер
        // отвечает по-разному: после входа анонимные ответы не годятся. Ответы
        // прежнего аккаунта к этому моменту уже убрал [dropSession]: смена
        // логина или пароля — это запись профиля.
        if (login.isSuccess) clearRamCache()
    }

    /**
     * Запоминает неудачный вход и предупреждает пользователя — один раз на
     * профиль: повторная неудача после паузы предупреждение не дублирует.
     * Вызывать под [authMutex].
     */
    private fun fallBackToAnonymous(profile: UserProfile, cause: Throwable) {
        val alreadyNotified = profile == anonymousFallbackFor
        anonymousFallbackFor = profile
        anonymousLoginFailure = cause
        loginRetryAtMs = if (cause is LWrongCredentialsException) {
            Long.MAX_VALUE
        } else {
            nowMs() + L_LOGIN_RETRY_INTERVAL_MS
        }
        Timber.w("L login failed, continuing anonymously: ${cause.javaClass.simpleName}")
        if (alreadyNotified) return
        val reason = cause.message?.replaceFirstChar { it.lowercase() } ?: cause.javaClass.simpleName
        notifyAnonymousFallback("Вход в L не удался: $reason. Работаем без авторизации")
    }

    /**
     * Запрашивает данные с использованием постоянного ROM-кэша (с проверкой срока жизни).
     */
    private fun romCacheKey(data: String): String = "$activeRomCacheScope:$data".toMD5()

    private suspend fun getFromCacheRom(
        data: String,
        load: suspend (String) -> Result<String>,
    ): Result<String> {
        return try {
            val cacheKey = romCacheKey(data)
            val res = cacheUrlStringRomDao.get(cacheKey)
            if (res != null) {
                val ageMs = System.currentTimeMillis() - res.timeCreate
                val cached = if (ageMs in 0L..ROM_CACHE_MAX_AGE_MS) {
                    validateJsonResponse(res.content)
                } else {
                    Timber.d("L API CACHE_ROM stale entry, ageMs:$ageMs")
                    Result.failure(IllegalStateException("stale"))
                }
                if (cached.isSuccess) {
                    return cached
                }
                cacheUrlStringRomDao.delete(cacheKey)
            }
            val checkedResponse = load(cacheKey)
            if (checkedResponse.isFailure) return checkedResponse

            cacheUrlStringRomDao.put(cacheKey, checkedResponse.getOrThrow())
            checkedResponse
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "L API CACHE_ROM error")
            Result.failure(e)
        }
    }

    /**
     * Запрашивает данные с использованием оперативного RAM-кэша в памяти.
     */
    private suspend fun getFromCacheRam(
        data: String,
        load: suspend (String) -> Result<String>,
    ): Result<String> {
        return try {
            val cacheKey = data.toMD5()
            val lookup = lookupRamCache(cacheKey)
            val res = lookup.content
            if (res != null) {
                val cached = validateJsonResponse(res)
                if (cached.isSuccess) {
                    return cached
                }
                Timber.w("L API CACHE_RAM malformed cache: ${cached.exceptionOrNull()?.javaClass?.simpleName}")
                deleteRamCache(cacheKey)
            }
            val checkedResponse = load(cacheKey)
            if (checkedResponse.isFailure) return checkedResponse

            putRamCache(cacheKey, checkedResponse.getOrThrow(), lookup.generation)
            checkedResponse
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "L API CACHE_RAM error")
            Result.failure(e)
        }
    }

    private suspend fun loadJson(
        cacheId: String,
        config: RepositoryUriConfig,
        load: suspend (String) -> Result<String>,
    ): Result<String> = when (config) {
        RepositoryUriConfig.DIRECT -> load(cacheId.toMD5())
        RepositoryUriConfig.CACHE_ROM -> getFromCacheRom(cacheId, load)
        RepositoryUriConfig.CACHE_RAM -> getFromCacheRam(cacheId, load)
    }

    /** GET сайта с текущей сессией. Ответ может содержать данные профиля. */
    internal open suspend fun getSiteApi(url: String): Result<String> {
        require(url.startsWith(LusciousEndpoints.REST))
        ensureAuthenticated().getOrElse { return Result.failure(it) }
        return requestJsonValidated(url.toMD5()) { handler.getSiteApi(url) }
    }

    /** POST чтения данных сайта. Ключ кэша учитывает адрес и параметры запроса. */
    internal open suspend fun postSiteApi(
        url: String,
        data: String,
        config: RepositoryUriConfig = RepositoryUriConfig.DIRECT,
    ): Result<String> {
        require(url.startsWith(LusciousEndpoints.REST))
        ensureAuthenticated().getOrElse { return Result.failure(it) }
        return loadJson("$url:$data", config) { requestHash ->
            requestJsonValidated(requestHash) { handler.postSiteApi(url, data) }
        }
    }

    internal suspend fun deleteSitePostCache(url: String, data: String, config: RepositoryUriConfig) {
        deleteCache("$url:$data", config)
    }

    /** Изменение данных аккаунта отправляется один раз с текущей авторизованной сессией. */
    internal open suspend fun postSiteMutation(url: String, data: String): Result<String> {
        require(url.startsWith(LusciousEndpoints.REST))
        val revision = profileRevision()
        ensureAuthenticated().getOrElse { return Result.failure(it) }
        val session = handler
        if (!session.loggedIn) {
            return Result.failure(
                sessionLoginNetworkFailure(revision) ?: IllegalStateException("Войдите в L, чтобы изменить избранное")
            )
        }
        return requestJsonValidated(url.toMD5(), retry = false) {
            check(session === handler && revision == profileRevision()) {
                "Профиль L изменился во время запроса"
            }
            session.postSiteApi(url, data)
        }
    }

    internal open suspend fun getAlbumPicturesPage(
        albumId: Int,
        page: Int,
        config: RepositoryUriConfig,
    ): Result<String> {
        ensureAuthenticated().getOrElse { return Result.failure(it) }
        val url = "${LusciousEndpoints.REST}picture/list_in_album"
        val data = albumPicturesRequest(albumId, page)
        return loadJson("$url:$data", config) { requestHash ->
            requestJsonValidated(requestHash) { handler.postSiteApi(url, data) }
                .mapCatching { raw ->
                    val json = LJson.parseToJsonElement(raw) as? JsonObject
                    check(json?.get("info") is JsonObject && json["items"] is JsonArray) {
                        "Сайт L вернул страницу без списка картинок или данных о страницах"
                    }
                    raw
                }
        }
    }

    private suspend fun requestJsonValidated(
        requestHash: String,
        retry: Boolean = true,
        send: suspend () -> LHttpResponse,
    ): Result<String> {
        var lastFailure: Result<String>? = null

        val maxAttempts = if (retry) HTML_CHALLENGE_RETRY_ATTEMPTS else 1
        for (attempt in 0 until maxAttempts) {
            val response = try {
                fetchJsonThrottled(retry, send)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return Result.failure(e)
            }

            val checkedResponse = validateJsonResponse(response)
            if (checkedResponse.isSuccess) {
                clearHtmlChallengeUiState()
                return checkedResponse
            }

            val error = checkedResponse.exceptionOrNull()
            if (!error.isHtmlChallengeResponse()) {
                return checkedResponse
            }

            lastFailure = checkedResponse
            val delayMs = htmlChallengeRetryDelay(attempt)
            scheduleHtmlChallengeCooldown(
                delayMs = delayMs,
                requestHash = requestHash,
                message = error?.message ?: HTML_INSTEAD_OF_JSON_PREFIX
            )
            Timber.w("L API HTML challenge response, retry after ${delayMs}ms")
        }

        return lastFailure ?: Result.failure(IllegalStateException(HTML_INSTEAD_OF_JSON_PREFIX))
    }

    /**
     * Сетевой запрос с повторами при обрыве соединения и отказе шлюза.
     *
     * Пауза перед повтором идёт вне [requestMutex]. Раньше повторял плагин
     * Ktor внутри замка: один неудачный запрос держал очередь раздела, и без
     * сети три страницы пейджера получали ошибку через 15, 30 и 46 секунд.
     *
     * @throws LServerErrorException сервер ответил 5xx, и это не проверка Cloudflare.
     */
    private suspend fun fetchJsonThrottled(
        retry: Boolean,
        send: suspend () -> LHttpResponse,
    ): String {
        var attempt = 0
        while (true) {
            val canRetry = retry && attempt < MAX_RETRIES
            val response = try {
                requestMutex.withLock { sendThrottled(send) }
            } catch (e: IOException) {
                if (!canRetry || !e.isWorthRetrying()) throw e
                Timber.w("L API network failure, retry #${attempt + 1}: ${e.javaClass.simpleName}")
                null
            }
            if (response != null && (!canRetry || response.statusCode !in RETRY_STATUS_CODES)) {
                return response.bodyOrServerError()
            }
            attempt++
            delay(retryBackoffMs * attempt)
        }
    }

    /** Одна попытка запроса с минимальным интервалом после предыдущей. Вызывать под [requestMutex]. */
    private suspend fun sendThrottled(send: suspend () -> LHttpResponse): LHttpResponse {
        val now = System.currentTimeMillis()
        val intervalWaitMs = MIN_NETWORK_REQUEST_INTERVAL_MS - (now - lastNetworkRequestAtMs)
        val challengeWaitMs = htmlChallengeCooldownUntilMs.get() - now
        val waitMs = maxOf(intervalWaitMs, challengeWaitMs, 0L)
        if (waitMs > 0) delay(waitMs)

        return try {
            send()
        } finally {
            lastNetworkRequestAtMs = System.currentTimeMillis()
        }
    }

    /**
     * Повтор имеет смысл только после обрыва уже работавшего соединения. Нет
     * сети, сервер не принимает соединение или не ответил за таймаут —
     * следующая попытка упрётся в то же самое, а пользователь ждёт ошибку.
     */
    private fun IOException.isWorthRetrying(): Boolean = when (this) {
        is UnknownHostException,
        is ConnectException,
        is InterruptedIOException,
        is HttpRequestTimeoutException -> false
        else -> true
    }

    /**
     * Устанавливает кулдаун ожидания после обнаружения антибот-челленджа.
     */
    private fun scheduleHtmlChallengeCooldown(
        delayMs: Long,
        requestHash: String,
        message: String
    ) {
        val cooldownUntil = System.currentTimeMillis() + delayMs
        val effectiveCooldown = htmlChallengeCooldownUntilMs.updateAndGet { current ->
            maxOf(current, cooldownUntil)
        }
        _protectionUiState.value = LRepositoryProtectionUiState(
            active = true,
            message = message,
            retryAtMs = effectiveCooldown,
            retryDelayMs = delayMs,
            requestHash = requestHash,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Сбрасывает флаг активности защиты после успешного получения ответа.
     */
    private fun clearHtmlChallengeUiState() {
        if (!_protectionUiState.value.active) return
        _protectionUiState.value = LRepositoryProtectionUiState(
            active = false,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    private fun htmlChallengeRetryDelay(attempt: Int): Long {
        return HTML_CHALLENGE_RETRY_DELAYS_MS.getOrElse(attempt) {
            HTML_CHALLENGE_RETRY_DELAYS_MS.last()
        }
    }

    /**
     * Проверяет полученный текст ответа на корректность формата JSON и отсутствие корневых ошибок API.
     */
    private fun validateJsonResponse(response: String): Result<String> {
        val normalized = response.trim()
        if (!normalized.startsWith("{") && !normalized.startsWith("[")) {
            val message = if (normalized.startsWith("<!DOCTYPE", ignoreCase = true) || normalized.startsWith("<html", ignoreCase = true)) {
                "$HTML_INSTEAD_OF_JSON_PREFIX: ${normalized.previewForLog()}"
            } else {
                "Server returned non-JSON response: ${normalized.previewForLog()}"
            }
            // Превью ответа в журнал не идёт: в разметке и данных сервера есть адреса.
            Timber.w("L API ${message.substringBefore(':')} (${normalized.length} chars)")
            return Result.failure(IllegalStateException(message))
        }

        return runCatching {
            val json = LJson.parseToJsonElement(normalized)
            val hasErrors = when (val errors = (json as? JsonObject)?.get("errors")) {
                null, JsonNull -> false
                is JsonArray -> errors.isNotEmpty()
                else -> true
            }
            if (hasErrors) {
                error("Сайт L вернул ошибку в ответе")
            }
            normalized
        }.onFailure {
            Timber.w("L API malformed JSON response: ${normalized.length} chars (${it.message?.substringBefore(':')})")
        }
    }

    /**
     * Удаляет закэшированный ответ для переданного тела запроса [data] в соответствии с [config].
     */
    private suspend fun deleteCache(data: String, config: RepositoryUriConfig) {
        if (config == RepositoryUriConfig.DIRECT) return
        when (config) {
            RepositoryUriConfig.CACHE_RAM -> deleteRamCache(data.toMD5())
            RepositoryUriConfig.CACHE_ROM -> cacheUrlStringRomDao.delete(romCacheKey(data))
            RepositoryUriConfig.DIRECT -> Unit
        }
    }

    /**
     * Считывает закэшированный бандл альбома из локальной БД по ID [albumId], проверяя возраст кэша.
     */
    suspend fun getAlbumBundleCache(albumId: Int, maxAgeMs: Long): String? {
        val key = albumId.toString()
        val entry = lAlbumBundleCacheDao.get(key) ?: return null
        val ageMs = System.currentTimeMillis() - entry.timeCreate
        if (ageMs < 0L || ageMs > maxAgeMs) {
            lAlbumBundleCacheDao.delete(key)
            return null
        }
        return entry.content
    }

    /**
     * Сохраняет бандл альбома [content] в кэш БД по [albumId].
     */
    suspend fun putAlbumBundleCache(albumId: Int, content: String) {
        lAlbumBundleCacheDao.put(albumId.toString(), content)
    }

    /**
     * Удаляет запись бандла альбома из кэша БД по [albumId].
     */
    suspend fun deleteAlbumBundleCache(albumId: Int) {
        lAlbumBundleCacheDao.delete(albumId.toString())
    }

    /** Запись кэша и поколение кэша на момент чтения. */
    private class RamCacheLookup(val content: String?, val generation: Int)

    private fun lookupRamCache(cacheKey: String): RamCacheLookup {
        return synchronized(ramCache) { RamCacheLookup(ramCache[cacheKey], ramCacheGeneration) }
    }

    /**
     * Кладёт ответ в кэш, если кэш с момента [generation] не очищался.
     *
     * Очистка означает смену режима входа. Запрос, отправленный до неё, приносит
     * ответ прежнего режима: без этой проверки он ложился в только что очищенный
     * кэш и отдавался уже вошедшему (или вышедшему) пользователю.
     */
    private fun putRamCache(cacheKey: String, content: String, generation: Int) {
        synchronized(ramCache) {
            if (generation == ramCacheGeneration) ramCache[cacheKey] = content
        }
    }

    private fun deleteRamCache(cacheKey: String) {
        synchronized(ramCache) { ramCache.remove(cacheKey) }
    }

    /** Очищает кэш при смене режима входа. Не приостанавливается — см. [ramCache]. */
    private fun clearRamCache() {
        synchronized(ramCache) {
            ramCache.clear()
            ramCacheGeneration++
        }
    }

    private fun String.previewForLog(): String {
        return replace(LOG_PREVIEW_WHITESPACE_REGEX, " ").take(200)
    }

    private fun Throwable?.isHtmlChallengeResponse(): Boolean {
        val message = this?.message ?: return false
        return message.startsWith(HTML_INSTEAD_OF_JSON_PREFIX)
    }


    private companion object {
        val SUCCESS_UNIT = Result.success(Unit)
        // Без 500: это отказ приложения сервера, а не шлюза. Пять повторов с
        // паузами на упавшем сервере только оттягивали ошибку на экране.
        val RETRY_STATUS_CODES = setOf(413, 429, 502, 503, 504)
        const val MAX_RETRIES = 5
        val LOG_PREVIEW_WHITESPACE_REGEX = Regex("\\s+")
        const val MIN_NETWORK_REQUEST_INTERVAL_MS = 300L
        const val HTML_CHALLENGE_RETRY_ATTEMPTS = 3
        const val RAM_CACHE_MAX_ENTRIES = 256
        // CACHE_ROM держит только справочник категорий (MediaCategoriesBootstrap),
        // он меняется редко, но не никогда — раньше запись жила вечно.
        const val ROM_CACHE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
        val HTML_CHALLENGE_RETRY_DELAYS_MS = longArrayOf(5_000L, 10_000L, 15_000L)
    }

}

/**
 * Политика кэширования для выполнения запросов через REST API.
 */
enum class RepositoryUriConfig {
    /** Прямой сетевой запрос без кэширования. */
    DIRECT,
    /** Временный LRU-кэш в оперативной памяти (очищается при перезапуске процесса). */
    CACHE_RAM,
    /** Постоянный файловый кэш в локальной базе данных ROM. */
    CACHE_ROM
}

/** Через сколько после временного отказа входа [Repository] пробует войти снова. */
internal const val L_LOGIN_RETRY_INTERVAL_MS = 60_000L

/** Шаг паузы между повторами запроса: перед повтором N ждём N таких шагов. */
private const val RETRY_BACKOFF_MS = 1000L

/** Логин и пароль L из настроек приложения. */
private fun savedCredentials(): SavedCredentials = Settings.l_profile.field.value
