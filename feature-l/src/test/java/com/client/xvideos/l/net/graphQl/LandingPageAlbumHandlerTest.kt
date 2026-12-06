package com.client.xvideos.l.net.graphQl

import android.content.ContextWrapper
import com.client.xvideos.common.AppPath
import com.client.xvideos.common.fileDB.folder.AppFileDatabase
import com.client.xvideos.l.net.loadAlbumSearch
import com.client.xvideos.l.net.loadAlbumTag
import com.client.xvideos.l.repository.Repository
import com.client.xvideos.l.repository.RepositoryUriConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class LandingPageAlbumHandlerTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            val tempDir = Files.createTempDirectory("app_path_test_landing").toFile()
            val context = object : ContextWrapper(null) {
                override fun getFilesDir(): File = File(tempDir, "files").apply { mkdirs() }
                override fun getCacheDir(): File = File(tempDir, "cache").apply { mkdirs() }
            }
            AppPath.init(context)
        }
    }

    private class FakeRepository(
        private val response: Result<String> = Result.success(
            """{"info":{"total_items":50},"items":[{"id":"12"},{"id":"34"}]}"""
        ),
    ) : Repository(AppFileDatabase()) {
        val requests = mutableListOf<String>()

        override suspend fun postSiteApi(url: String, data: String, config: RepositoryUriConfig): Result<String> {
            check(url.endsWith("/album/list"))
            requests += data
            return response
        }
    }

    @Test
    fun `поиск загружает отдельные превью манги и картинок с лимитом`() = runBlocking {
        val repo = FakeRepository()
        val result = loadAlbumSearch("  art  ", limit = 1, repo).getOrThrow()

        assertEquals("art", result.title)
        assertEquals(listOf("Manga", "Pictures"), result.sections.map { it.title })
        assertEquals(listOf(50, 50), result.sections.map { it.count })
        assertTrue(result.sections.all { it.items.map { album -> album.id } == listOf("12") })
        assertTrue(repo.requests.all { it.contains(""""name":"search_query","value":"art"""") })
        assertTrue(repo.requests[0].contains(""""name":"album_type","value":"manga""""))
        assertTrue(repo.requests[1].contains(""""name":"album_type","value":"pictures""""))
    }

    @Test
    fun `поиск экранирует пользовательский текст в JSON`() = runBlocking {
        val repo = FakeRepository()
        val query = """art "quoted" test"""
        loadAlbumSearch(query, limit = 5, repo).getOrThrow()
        for (request in repo.requests) {
            assertTrue(request.contains(""""name":"search_query","value":"art \"quoted\" test""""))
        }
    }

    @Test
    fun `тег применяется к каждой категории`() = runBlocking {
        val repo = FakeRepository()
        val result = loadAlbumTag("  Fan Art  ", repo).getOrThrow()

        assertEquals("Fan Art", result.title)
        assertEquals(3, result.sections.size)
        assertTrue(repo.requests.all { it.contains(""""name":"tagged","value":"+fan_art"""") })
        assertTrue(repo.requests.last().contains(""""name":"content_id","value":"6""""))
    }

    @Test
    fun `пустые параметры не отправляются`() = runBlocking {
        val repo = FakeRepository()
        assertTrue(loadAlbumSearch(" ", 9, repo).isFailure)
        assertTrue(loadAlbumTag(" ", repo).isFailure)
        assertTrue(repo.requests.isEmpty())
    }

    @Test
    fun `ошибка REST доходит до экрана тега и поиска`() = runBlocking {
        val error = IOException("нет сети")
        val repo = FakeRepository(Result.failure(error))
        assertEquals(error, loadAlbumTag("art", repo).exceptionOrNull())
        assertEquals(error, loadAlbumSearch("art", 9, repo).exceptionOrNull())
    }
}
