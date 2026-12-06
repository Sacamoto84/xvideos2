package com.client.xvideos.l.repository

import android.content.ContextWrapper
import com.client.xvideos.common.AppPath
import com.client.xvideos.common.fileDB.folder.AppFileDatabase
import com.client.xvideos.l.CloudflareChallengeTest.Companion.SERVER_ERROR_PAGE
import com.client.xvideos.l.LServerErrorException
import com.client.xvideos.l.model.UserProfile
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Поведение [Repository] при сбоях сети: временный отказ входа не оставляет
 * сессию анонимной до перезапуска, а повторы запроса не держат очередь раздела.
 */
class RepositoryNetworkFailureTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            val tempDir = Files.createTempDirectory("app_path_test_l_network").toFile()
            val context = object : ContextWrapper(null) {
                override fun getFilesDir(): File = File(tempDir, "files").apply { mkdirs() }
                override fun getCacheDir(): File = File(tempDir, "cache").apply { mkdirs() }
            }
            AppPath.init(context)
        }

        private const val TEST_URL = "${LusciousEndpoints.REST}album/list"
        private const val API_OK = """{"data":{"a":1}}"""
        private const val WRONG_CREDENTIALS_PAGE =
            "<html><body>The username and/or password you specified are not correct.</body></html>"
        private val CREDENTIALS = UserProfile(email = "user@example.com", password = "secret")
        private val JSON = headersOf(HttpHeaders.ContentType, "application/json")
        private val HTML = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8")
        private const val SESSION_COOKIE = "sessionid=first"
        private val HTML_WITH_SESSION_COOKIE = headersOf(
            HttpHeaders.ContentType to listOf("text/html; charset=utf-8"),
            HttpHeaders.SetCookie to listOf("$SESSION_COOKIE; Path=/"),
        )

        /** Пауза перед повтором в тестах: больше интервала между запросами, но не секунды. */
        private const val TEST_BACKOFF_MS = 500L

        private val OPERATION_IN_BODY = Regex("\"operationName\":\"([A-Za-z0-9_]+)\"")

        private fun query(name: String) = """{"operationName":"$name","query":"query $name { a }","variables":{}}"""
    }

    /** Подставной сервер: вход и API отвечают так, как велит тест; вызовы записываются. */
    private class FakeServer {
        @Volatile
        var login: suspend MockRequestHandleScope.() -> HttpResponseData = LOGIN_OK

        @Volatile
        var api: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData =
            { respond(API_OK, HttpStatusCode.OK, JSON) }

        val loginCalls = AtomicInteger()
        val loginRequests: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())
        val apiCalls: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())

        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/login/") return@MockEngine respond("<form></form>")
            if (request.url.encodedPath.endsWith("/accounts/login/")) {
                loginCalls.incrementAndGet()
                loginRequests += request
                login()
            } else {
                apiCalls += request
                api(request)
            }
        }

        companion object {
            val LOGIN_OK: suspend MockRequestHandleScope.() -> HttpResponseData =
                { respond("<html><body>welcome</body></html>", HttpStatusCode.OK, HTML) }
        }
    }

    /** Имя операции запроса: у анонимного GET оно в адресе, у POST вошедшего — в теле. */
    private fun HttpRequestData.operation(): String? =
        url.parameters["operationName"]
            ?: OPERATION_IN_BODY.find((body as? TextContent)?.text.orEmpty())?.groupValues?.get(1)

    /** Время для [Repository]: тест двигает его сам, чтобы не ждать паузу повторного входа. */
    private var now = 1_000_000L

    /** @param onClientCreated зовётся, когда репозиторий создаёт HTTP-клиент: первый раз и при смене сессии. */
    private fun repository(
        server: FakeServer,
        saved: SavedProfile = SavedProfile(),
        notices: MutableList<String> = mutableListOf(),
        backoffMs: Long = TEST_BACKOFF_MS,
        onClientCreated: () -> Unit = {},
    ) = Repository(
        fileDb = AppFileDatabase(),
        credentials = { saved.snapshot },
        engineFactory = {
            onClientCreated()
            server.engine
        },
        notifyAnonymousFallback = { notices += it },
        nowMs = { now },
        retryBackoffMs = backoffMs,
    )

    @Test
    fun `страница альбома запрашивается через REST и сохраняется в кэш только после успеха`() = runBlocking {
        val validPage = """{"info":{"total_pages":2},"items":[]}"""
        val server = FakeServer().apply {
            api = {
                when (apiCalls.size) {
                    1 -> respond("{}", HttpStatusCode.BadRequest, JSON)
                    2 -> respond("{}", HttpStatusCode.OK, JSON)
                    else -> respond(validPage, HttpStatusCode.OK, JSON)
                }
            }
        }
        val repository = repository(server)
        val config = RepositoryUriConfig.CACHE_RAM

        assertEquals(
            "Сайт L отклонил запрос (HTTP 400)",
            repository.getAlbumPicturesPage(621815, 1, config).exceptionOrNull().toLUserMessage(),
        )
        assertTrue(repository.getAlbumPicturesPage(621815, 1, config).isFailure)
        repeat(2) { assertEquals(validPage, repository.getAlbumPicturesPage(621815, 1, config).getOrThrow()) }
        assertEquals(validPage, repository.getAlbumPicturesPage(621815, 2, config).getOrThrow())

        assertEquals(4, server.apiCalls.size)
        for (request in server.apiCalls) {
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/v1/picture/list_in_album", request.url.encodedPath)
            assertNull(request.headers[HttpHeaders.Cookie])
        }
        assertEquals(
            """{"display":"position","filters":[{"name":"album_id","value":"621815"}],"page":2,"items_per_page":50}""",
            (server.apiCalls.last().body as TextContent).text,
        )
    }

    // --- Вход ---

    @Test
    fun `серверное избранное отправляет запрос с cookie и не повторяет сбойную запись`() = runBlocking {
        val server = FakeServer().apply {
            login = { respond("<html>welcome</html>", HttpStatusCode.OK, HTML_WITH_SESSION_COOKIE) }
            api = { request ->
                if (request.url.encodedPath.endsWith("/add")) {
                    respond("""{"status":"ok"}""", HttpStatusCode.OK, JSON)
                } else {
                    respond("{}", HttpStatusCode.BadGateway, JSON)
                }
            }
        }
        val favorites = LusciousServerFavoritesRepositoryImpl(repository(server, SavedProfile(CREDENTIALS)))

        assertTrue(favorites.likeAlbum("25").isSuccess)
        assertTrue(favorites.unlikePicture("42").exceptionOrNull() is LServerErrorException)
        assertEquals(listOf("/api/v1/favorite/add", "/api/v1/favorite/remove"), server.apiCalls.map { it.url.encodedPath })
        assertTrue(server.apiCalls.all { it.method == HttpMethod.Post && it.headers[HttpHeaders.Cookie] == SESSION_COOKIE })
        assertEquals(
            listOf(
                """{"anchor_id":"25","anchor_type":"album","favorite_type":"like"}""",
                """{"anchor_id":"42","anchor_type":"picture","favorite_type":"like"}""",
            ),
            server.apiCalls.map { (it.body as TextContent).text },
        )
    }

    @Test
    fun `после сбоя сети при входе вход повторяется, когда пауза прошла`() = runBlocking {
        val server = FakeServer().apply { login = { throw UnknownHostException("нет сети") } }
        val repository = repository(server, SavedProfile(CREDENTIALS))

        repository.postSiteApi(TEST_URL, query("A"))
        server.login = { respond("<html>welcome</html>", HttpStatusCode.OK, HTML_WITH_SESSION_COOKIE) }
        now += L_LOGIN_RETRY_INTERVAL_MS
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals(2, server.loginCalls.get())
        assertEquals(SESSION_COOKIE, server.apiCalls.last().headers[HttpHeaders.Cookie])
    }

    @Test
    fun `до конца паузы вход после сбоя сети не повторяется`() = runBlocking {
        val server = FakeServer().apply { login = { throw UnknownHostException("нет сети") } }
        val repository = repository(server, SavedProfile(CREDENTIALS))

        repository.postSiteApi(TEST_URL, query("A"))
        now += L_LOGIN_RETRY_INTERVAL_MS - 1
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals(1, server.loginCalls.get())
    }

    @Test
    fun `после отказа сервера при входе вход повторяется, когда пауза прошла`() = runBlocking {
        val server = FakeServer().apply {
            login = { respond(SERVER_ERROR_PAGE, HttpStatusCode.InternalServerError, HTML) }
        }
        val repository = repository(server, SavedProfile(CREDENTIALS))

        repository.postSiteApi(TEST_URL, query("A"))
        now += L_LOGIN_RETRY_INTERVAL_MS
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals(2, server.loginCalls.get())
    }

    @Test
    fun `отвергнутые логин и пароль не пробуются снова и после паузы`() = runBlocking {
        val server = FakeServer().apply {
            login = { respond(WRONG_CREDENTIALS_PAGE, HttpStatusCode.OK, HTML) }
        }
        val repository = repository(server, SavedProfile(CREDENTIALS))

        repository.postSiteApi(TEST_URL, query("A"))
        now += L_LOGIN_RETRY_INTERVAL_MS
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals(1, server.loginCalls.get())
    }

    @Test
    fun `ответ 403 на вход не считается входом`() = runBlocking {
        // Раньше неудачей были только страница защиты, 5xx и текст о неверном
        // пароле: любой другой ответ, в том числе 403 и 429, считался входом.
        val server = FakeServer().apply {
            login = { respond("<html><body>Forbidden</body></html>", HttpStatusCode.Forbidden, HTML) }
        }
        val notices = mutableListOf<String>()
        val repository = repository(server, SavedProfile(CREDENTIALS), notices)

        repository.postSiteApi(TEST_URL, query("A"))

        assertNull("после отказа запрос идёт анонимно", server.apiCalls.single().headers[HttpHeaders.Cookie])
        assertEquals("об отказе входа сообщается", 1, notices.size)
    }

    @Test
    fun `после ответа 429 вход повторяется, когда пауза прошла`() = runBlocking {
        val server = FakeServer().apply {
            login = { respond("<html><body>Too Many Requests</body></html>", HttpStatusCode.TooManyRequests, HTML) }
        }
        val repository = repository(server, SavedProfile(CREDENTIALS))

        repository.postSiteApi(TEST_URL, query("A"))
        now += L_LOGIN_RETRY_INTERVAL_MS
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals(2, server.loginCalls.get())
    }

    @Test
    fun `повторный сбой входа не показывает второе предупреждение`() = runBlocking {
        val server = FakeServer().apply { login = { throw UnknownHostException("нет сети") } }
        val notices = mutableListOf<String>()
        val repository = repository(server, SavedProfile(CREDENTIALS), notices)

        repository.postSiteApi(TEST_URL, query("A"))
        now += L_LOGIN_RETRY_INTERVAL_MS
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals(1, notices.size)
    }

    // --- Выход ---

    @Test
    fun `после очистки логина и пароля запросы идут анонимно`() = runBlocking {
        val server = FakeServer().apply { login = { respond("<html>welcome</html>", HttpStatusCode.OK, HTML_WITH_SESSION_COOKIE) } }
        val saved = SavedProfile(CREDENTIALS)
        val repository = repository(server, saved)

        repository.postSiteApi(TEST_URL, query("A"))
        saved.save(UserProfile())
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals("выход не должен обращаться ко входу", 1, server.loginCalls.get())
        assertEquals("до выхода запрос идёт от вошедшего", SESSION_COOKIE, server.apiCalls.first().headers[HttpHeaders.Cookie])
        assertNull("после выхода запрос идёт анонимно", server.apiCalls.last().headers[HttpHeaders.Cookie])
    }

    @Test
    fun `после выхода и ввода тех же данных вход пробуют снова`() = runBlocking {
        val server = FakeServer().apply {
            login = { respond(WRONG_CREDENTIALS_PAGE, HttpStatusCode.OK, HTML) }
        }
        val saved = SavedProfile(CREDENTIALS)
        val repository = repository(server, saved)

        repository.postSiteApi(TEST_URL, query("A"))
        // Как в настройках: «Выйти» и «Войти» идут подряд, запросов между ними нет.
        saved.save(UserProfile())
        saved.save(CREDENTIALS)
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals(2, server.loginCalls.get())
    }

    @Test
    fun `вход под другим аккаунтом сразу после выхода идёт без cookie прежней сессии`() = runBlocking {
        val server = FakeServer().apply {
            login = { respond("<html><body>welcome</body></html>", HttpStatusCode.OK, HTML_WITH_SESSION_COOKIE) }
        }
        val saved = SavedProfile(CREDENTIALS)
        val repository = repository(server, saved)

        repository.postSiteApi(TEST_URL, query("A"))
        saved.save(UserProfile())
        saved.save(CREDENTIALS.copy(email = "other@example.com"))
        repository.postSiteApi(TEST_URL, query("B"))

        assertEquals("cookie сессии не дошла до запроса вошедшего", SESSION_COOKIE, server.apiCalls.first().headers[HttpHeaders.Cookie])
        assertEquals(2, server.loginRequests.size)
        assertNull(
            "вход нового аккаунта ушёл с cookie прежней сессии",
            server.loginRequests.last().headers[HttpHeaders.Cookie],
        )
    }

    @Test
    fun `после сорванного входа другим аккаунтом cookie первой сессии не остаётся`() = runBlocking {
        val server = FakeServer().apply {
            login = { respond("<html><body>welcome</body></html>", HttpStatusCode.OK, HTML_WITH_SESSION_COOKIE) }
        }
        val saved = SavedProfile(CREDENTIALS)
        val repository = repository(server, saved)

        repository.postSiteApi(TEST_URL, query("A"))
        // «Выйти» и «Войти» другим аккаунтом подряд; его вход срывается по сети,
        // и клиент остаётся не вошедшим.
        saved.save(UserProfile())
        saved.save(CREDENTIALS.copy(email = "other@example.com"))
        server.login = { throw UnknownHostException("нет сети") }
        repository.postSiteApi(TEST_URL, query("B"))
        // Снова «Выйти», запрос видит пустой профиль, затем входит третий аккаунт.
        saved.save(UserProfile())
        repository.postSiteApi(TEST_URL, query("C"))
        saved.save(CREDENTIALS.copy(email = "third@example.com"))
        server.login = FakeServer.LOGIN_OK
        repository.postSiteApi(TEST_URL, query("D"))

        assertEquals(3, server.loginRequests.size)
        assertNull(
            "вход третьего аккаунта ушёл с cookie первой сессии",
            server.loginRequests.last().headers[HttpHeaders.Cookie],
        )
    }

    @Test
    fun `выход во время паузы антибот-защиты не гасит её признак`() = runBlocking {
        val server = FakeServer().apply {
            api = { respond("<html><body>Just a moment...</body></html>", HttpStatusCode.OK, HTML) }
        }
        val saved = SavedProfile(CREDENTIALS)
        val clientsCreated = MutableStateFlow(0)
        val repository = repository(server, saved, onClientCreated = { clientsCreated.update { it + 1 } })

        // Сервер ответил HTML-проверкой: признак поднят, запрос ждёт паузу перед повтором.
        val challenged = async(Dispatchers.Default) { repository.postSiteApi(TEST_URL, query("A")) }
        repository.protectionUiState.first { it.active }
        challenged.cancel()
        challenged.join()

        saved.save(UserProfile())
        val afterLogout = async(Dispatchers.Default) { repository.postSiteApi(TEST_URL, query("B")) }
        // Второй клиент создаёт выход: с этой точки сброс сессии заведомо идёт,
        // и признаку хватает короткого ожидания, чтобы погаснуть, если его гасят.
        clientsCreated.first { it == 2 }
        val cleared = withTimeoutOrNull(300) { repository.protectionUiState.first { !it.active } }
        afterLogout.cancel()
        afterLogout.join()

        assertNull("выход погасил признак защиты, хотя пауза запросов ещё идёт", cleared)
    }

    // --- Кэш в памяти ---

    @Test
    fun `отмена запроса при смене клиента не оставляет в кэше ответ вошедшего`() = runBlocking {
        val server = FakeServer()
        val saved = SavedProfile(CREDENTIALS)
        var interrupted: Job? = null
        val repository = repository(server, saved, onClientCreated = { interrupted?.cancel() })
        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)

        // Запрос отменяется в тот момент, когда выход уже сменил клиент, но кэш
        // ещё не очищен. Смена клиента и очистка кэша — одно неделимое
        // действие: между ними нет точки, где отмена остановила бы выход.
        saved.save(UserProfile())
        val request = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { repository.postSiteApi(TEST_URL, query("B")) }
        interrupted = request
        request.join()
        interrupted = null
        assertTrue("запрос должен быть отменён при смене клиента", request.isCancelled)

        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)

        assertEquals(
            "ответ вошедшего остался в кэше и отдан после выхода",
            2,
            server.apiCalls.count { it.operation() == "A" },
        )
    }

    @Test
    fun `после входа ответ, закэшированный анонимно, запрашивается заново`() = runBlocking {
        val server = FakeServer().apply { login = { throw UnknownHostException("нет сети") } }
        val repository = repository(server, SavedProfile(CREDENTIALS))

        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)
        server.login = FakeServer.LOGIN_OK
        now += L_LOGIN_RETRY_INTERVAL_MS
        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)

        assertEquals(2, server.apiCalls.size)
    }

    @Test
    fun `после смены логина ответ прежнего аккаунта запрашивается заново`() = runBlocking {
        val server = FakeServer()
        val saved = SavedProfile(CREDENTIALS)
        val repository = repository(server, saved)

        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)
        saved.save(CREDENTIALS.copy(email = "other@example.com"))
        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)

        assertEquals(2, server.apiCalls.size)
    }

    @Test
    fun `после смены аккаунта с сорванным входом ответ прежнего аккаунта не отдаётся`() = runBlocking {
        val server = FakeServer()
        val saved = SavedProfile(CREDENTIALS)
        val repository = repository(server, saved)

        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)
        // Вход нового аккаунта срывается: кэш после входа не чистится, и ответ
        // прежнего аккаунта убирает только сброс сессии по номеру записи.
        server.login = { throw UnknownHostException("нет сети") }
        saved.save(CREDENTIALS.copy(email = "other@example.com"))
        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)

        assertEquals(2, server.apiCalls.size)
        assertNull("второй запрос идёт анонимно", server.apiCalls.last().headers[HttpHeaders.Cookie])
    }

    @Test
    fun `после выхода ответ вошедшего пользователя запрашивается заново`() = runBlocking {
        val server = FakeServer()
        val saved = SavedProfile(CREDENTIALS)
        val repository = repository(server, saved)

        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)
        saved.save(UserProfile())
        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)

        assertEquals(2, server.apiCalls.size)
    }

    @Test
    fun `без смены режима повторный запрос берётся из кэша`() = runBlocking {
        val server = FakeServer()
        val repository = repository(server)

        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)
        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)

        assertEquals(1, server.apiCalls.size)
    }

    @Test
    fun `ответ запроса, начатого до входа, после входа в кэш не попадает`() = runBlocking {
        val anonymousSent = CompletableDeferred<Unit>()
        val answerAnonymous = CompletableDeferred<Unit>()
        val held = AtomicBoolean()
        val server = FakeServer().apply {
            login = { throw UnknownHostException("нет сети") }
            api = { request ->
                if (request.operation() == "A" && held.compareAndSet(false, true)) {
                    anonymousSent.complete(Unit)
                    answerAnonymous.await()
                }
                respond(API_OK, HttpStatusCode.OK, JSON)
            }
        }
        val repository = repository(server, SavedProfile(CREDENTIALS))

        // Анонимный запрос ушёл и ждёт ответа.
        val inFlight = async(Dispatchers.Default) { repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM) }
        anonymousSent.await()
        // Соседний запрос тем временем выполняет вход — кэш при этом очищается.
        server.login = FakeServer.LOGIN_OK
        now += L_LOGIN_RETRY_INTERVAL_MS
        val afterLogin = async(Dispatchers.Default) { repository.postSiteApi(TEST_URL, query("B")) }
        while (server.loginCalls.get() < 2) delay(10)
        delay(200)
        // Анонимный ответ приходит уже после очистки.
        answerAnonymous.complete(Unit)
        inFlight.await()
        afterLogin.await()

        repository.postSiteApi(TEST_URL, query("A"), RepositoryUriConfig.CACHE_RAM)

        assertEquals(
            "анонимный ответ остался в кэше и отдан вошедшему",
            2,
            server.apiCalls.count { it.operation() == "A" },
        )
    }

    // --- Повторы запроса ---

    @Test
    fun `без сети ошибка приходит с первой попытки`() = runBlocking {
        val server = FakeServer().apply { api = { throw UnknownHostException("нет сети") } }

        val error = repository(server).postSiteApi(TEST_URL, query("A")).exceptionOrNull()

        assertTrue("ожидалась UnknownHostException, пришло $error", error is UnknownHostException)
        assertEquals(1, server.apiCalls.size)
    }

    @Test
    fun `таймаут соединения не повторяется`() = runBlocking {
        val server = FakeServer().apply { api = { throw SocketTimeoutException("timeout") } }

        val error = repository(server).postSiteApi(TEST_URL, query("A")).exceptionOrNull()

        assertTrue("ожидалась SocketTimeoutException, пришло $error", error is SocketTimeoutException)
        assertEquals(1, server.apiCalls.size)
    }

    @Test
    fun `обрыв соединения повторяется, и запрос проходит`() = runBlocking {
        val failed = AtomicBoolean()
        val server = FakeServer().apply {
            api = {
                if (failed.compareAndSet(false, true)) throw IOException("Connection reset")
                respond(API_OK, HttpStatusCode.OK, JSON)
            }
        }

        val result = repository(server).postSiteApi(TEST_URL, query("A"))

        assertEquals(API_OK, result.getOrNull())
        assertEquals(2, server.apiCalls.size)
    }

    @Test
    fun `502 на всех попытках — ошибка сервера после шести запросов`() = runBlocking {
        val server = FakeServer().apply {
            api = { respond(SERVER_ERROR_PAGE, HttpStatusCode.BadGateway, HTML) }
        }

        val error = repository(server, backoffMs = 1).postSiteApi(TEST_URL, query("A")).exceptionOrNull()

        assertTrue("ожидалась LServerErrorException, пришло $error", error is LServerErrorException)
        assertEquals(6, server.apiCalls.size)
    }

    @Test
    fun `пауза перед повтором не задерживает соседний запрос`() = runBlocking {
        val failed = AtomicBoolean()
        val firstAnswered = CompletableDeferred<Unit>()
        val server = FakeServer().apply {
            api = { request ->
                val isFirst = request.operation() == "A" && failed.compareAndSet(false, true)
                if (isFirst) {
                    firstAnswered.complete(Unit)
                    respond(SERVER_ERROR_PAGE, HttpStatusCode.BadGateway, HTML)
                } else {
                    respond(API_OK, HttpStatusCode.OK, JSON)
                }
            }
        }
        val repository = repository(server)

        val first = async(Dispatchers.Default) { repository.postSiteApi(TEST_URL, query("A")) }
        firstAnswered.await()
        val second = async(Dispatchers.Default) { repository.postSiteApi(TEST_URL, query("B")) }

        assertTrue(first.await().isSuccess)
        assertTrue(second.await().isSuccess)
        assertEquals(listOf("A", "B", "A"), server.apiCalls.map { it.operation() })
    }
}
