package com.client.xvideos.l.repository

import android.content.ContextWrapper
import com.client.xvideos.common.AppPath
import com.client.xvideos.common.fileDB.folder.AppFileDatabase
import com.client.xvideos.l.CloudflareChallengeTest.Companion.SERVER_ERROR_PAGE
import com.client.xvideos.l.model.UserProfile
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Collections

/** Разделение cookie гостя и авторизованной сессии при запросах REST. */
class RepositoryAnonymousModeTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            val tempDir = Files.createTempDirectory("app_path_test_l_anon").toFile()
            val context = object : ContextWrapper(null) {
                override fun getFilesDir(): File = File(tempDir, "files").apply { mkdirs() }
                override fun getCacheDir(): File = File(tempDir, "cache").apply { mkdirs() }
            }
            AppPath.init(context)
        }

        private const val GET_URL = "${LusciousEndpoints.REST}album/get?id=42"
        private const val POST_URL = "${LusciousEndpoints.REST}album/list"
        private const val QUERY = """{"page":1}"""
        private const val API_OK = """{"data":{"a":1}}"""
        private val CREDENTIALS = UserProfile(email = "user@example.com", password = "secret")

        /** Домен сайта без поддомена: cookie на него видна и участникам, и анониму. */
        private val SITE_DOMAIN = Url(LusciousEndpoints.API).host.substringAfter('.')
    }

    private data class Recorded(
        val method: HttpMethod,
        val url: Url,
        val cookie: String?,
        val requestedWith: String?,
        val body: String?,
    )

    private class Server(
        private val loginStatus: HttpStatusCode = HttpStatusCode.OK,
        private val loginBody: String = "<html>welcome</html>",
        private val loginCookie: String? = null,
    ) {
        val requests: MutableList<Recorded> = Collections.synchronizedList(mutableListOf())

        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/login/") return@MockEngine respond("<form></form>")
            if (request.url.encodedPath.endsWith("/accounts/login/")) {
                val headers = if (loginCookie != null) {
                    headersOf(HttpHeaders.SetCookie, loginCookie)
                } else {
                    headersOf()
                }
                respond(loginBody, loginStatus, headers)
            } else {
                requests += Recorded(
                    method = request.method,
                    url = request.url,
                    cookie = request.headers[HttpHeaders.Cookie],
                    requestedWith = request.headers["X-Requested-With"],
                    body = (request.body as? TextContent)?.text,
                )
                respond(API_OK, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
    }

    private fun repository(server: Server, credentials: UserProfile = UserProfile()) = Repository(
        fileDb = AppFileDatabase(),
        credentials = { SavedProfile(credentials).snapshot },
        engineFactory = { server.engine },
        notifyAnonymousFallback = {},
    )

    @Test
    fun `чтение по GET работает без cookie`() = runBlocking {
        val server = Server()

        val result = repository(server).getSiteApi(GET_URL)

        assertEquals(API_OK, result.getOrNull())
        val request = server.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals(GET_URL, request.url.toString())
        assertEquals("XMLHttpRequest", request.requestedWith)
        assertNull(request.cookie)
    }

    @Test
    fun `после входа чтение по POST использует cookie сессии`() = runBlocking {
        val server = Server(loginCookie = "sessionid=s1; Domain=$SITE_DOMAIN; Path=/")

        repository(server, CREDENTIALS).postSiteApi(POST_URL, QUERY)

        val request = server.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals(POST_URL, request.url.toString())
        assertEquals(QUERY, request.body)
        assertEquals("XMLHttpRequest", request.requestedWith)
        assertTrue("ожидалась cookie сессии, пришло ${request.cookie}", request.cookie.orEmpty().contains("sessionid=s1"))
    }

    @Test
    fun `после неудачного входа запрос анонимный и без cookie`() = runBlocking {
        val server = Server(
            loginStatus = HttpStatusCode.InternalServerError,
            loginBody = SERVER_ERROR_PAGE,
            loginCookie = "csrftoken=c1; Domain=$SITE_DOMAIN; Path=/",
        )

        repository(server, CREDENTIALS).postSiteApi(POST_URL, QUERY)

        val request = server.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals(POST_URL, request.url.toString())
        assertNull(request.cookie)
    }

    @Test
    fun `без входа изменение избранного не отправляется`() = runBlocking {
        val server = Server()
        val result = repository(server).postSiteMutation("${LusciousEndpoints.REST}favorite/add", "{}")
        assertTrue(result.isFailure)
        assertTrue(server.requests.isEmpty())
    }
}
