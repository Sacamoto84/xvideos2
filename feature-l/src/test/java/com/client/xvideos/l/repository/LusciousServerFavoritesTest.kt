package com.client.xvideos.l.repository

import com.client.xvideos.l.model.AlbumDetails
import com.client.xvideos.l.model.PicsDetails
import com.client.xvideos.l.model.extractAnchorId
import kotlinx.serialization.json.decodeFromJsonElement
import com.client.xvideos.l.ui.screens.explorer.tab.saved.serverLikes.ScreenLServerLikesSM
import com.client.xvideos.l.ui.screens.explorer.tab.saved.subscribedAlbums.ScreenLSubscribedAlbumsSM
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LusciousServerFavoritesTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `ScreenLSubscribedAlbumsSM loads initial data and handles pagination`() = runTest {
        val fakeRepo = object : LusciousServerFavoritesRepository {
            override suspend fun getSessionUserId(): Result<String> = Result.success("123")

            override suspend fun getSubscribedAlbumsRaw(userId: String?, page: Int): Result<String> {
                return Result.success("""{"data":{"favorite":{"list_by_date":{"picture_sets":{"items":[]}}}}}""")
            }

            override suspend fun getSubscribedAlbums(page: Int): Result<List<AlbumDetails>> {
                return if (page == 1) {
                    Result.success(listOf(AlbumDetails(id = "1", title = "Album 1")))
                } else if (page == 2) {
                    Result.success(listOf(AlbumDetails(id = "2", title = "Album 2")))
                } else {
                    Result.success(emptyList())
                }
            }

            override suspend fun getServerLikedPicturesRaw(userId: String?, page: Int): Result<String> =
                Result.success("{}")

            override suspend fun getServerLikedPictures(page: Int): Result<List<PicsDetails>> =
                Result.success(emptyList())

            override suspend fun addFavorite(
                anchorId: String,
                anchorType: String,
                favoriteType: String
            ): Result<Unit> = Result.success(Unit)

            override suspend fun removeFavorite(
                anchorId: String,
                anchorType: String,
                favoriteType: String
            ): Result<Unit> = Result.success(Unit)

            override suspend fun resolvePictureId(
                albumId: String,
                mediaUrlOrFileName: String
            ): Result<String> = Result.success("123")
        }

        val sm = ScreenLSubscribedAlbumsSM(fakeRepo)
        advanceUntilIdle()

        assertEquals(1, sm.albums.value.size)
        assertEquals("Album 1", sm.albums.value.first().title)
        assertTrue(sm.hasMore)
        assertNull(sm.errorMessage.value)

        sm.loadNextPage()
        advanceUntilIdle()

        assertEquals(2, sm.albums.value.size)
        assertEquals("Album 2", sm.albums.value.last().title)

        sm.loadNextPage()
        advanceUntilIdle()

        assertEquals(2, sm.albums.value.size)
        assertFalse(sm.hasMore)

        sm.refresh()
        advanceUntilIdle()

        assertEquals(1, sm.albums.value.size)
        assertTrue(sm.hasMore)
    }

    @Test
    fun `ScreenLServerLikesSM loads initial pictures and syncs with host`() = runTest {
        val fakeRepo = object : LusciousServerFavoritesRepository {
            override suspend fun getSessionUserId(): Result<String> = Result.success("123")

            override suspend fun getSubscribedAlbumsRaw(userId: String?, page: Int): Result<String> =
                Result.success("{}")

            override suspend fun getSubscribedAlbums(page: Int): Result<List<AlbumDetails>> =
                Result.success(emptyList())

            override suspend fun getServerLikedPicturesRaw(userId: String?, page: Int): Result<String> =
                Result.success("{}")

            override suspend fun getServerLikedPictures(page: Int): Result<List<PicsDetails>> {
                return if (page == 1) {
                    Result.success(listOf(PicsDetails(url_to_original = "https://cdn/pic1.jpg")))
                } else if (page == 2) {
                    Result.success(listOf(PicsDetails(url_to_original = "https://cdn/pic2.jpg")))
                } else {
                    Result.success(emptyList())
                }
            }

            override suspend fun addFavorite(
                anchorId: String,
                anchorType: String,
                favoriteType: String
            ): Result<Unit> = Result.success(Unit)

            override suspend fun removeFavorite(
                anchorId: String,
                anchorType: String,
                favoriteType: String
            ): Result<Unit> = Result.success(Unit)

            override suspend fun resolvePictureId(
                albumId: String,
                mediaUrlOrFileName: String
            ): Result<String> = Result.success("123")
        }

        val sm = ScreenLServerLikesSM(fakeRepo)
        advanceUntilIdle()

        assertEquals(1, sm.pictures.value.size)
        assertEquals(1, sm.host.filteredPic.size)
        assertEquals("https://cdn/pic1.jpg", sm.pictures.value.first().url_to_original)
        assertTrue(sm.hasMore)
        assertNull(sm.errorMessage.value)

        sm.loadNextPage()
        advanceUntilIdle()

        assertEquals(2, sm.pictures.value.size)
        assertEquals(2, sm.host.filteredPic.size)
        assertEquals("https://cdn/pic2.jpg", sm.pictures.value.last().url_to_original)

        sm.refresh()
        advanceUntilIdle()

        assertEquals(1, sm.pictures.value.size)
        assertEquals(1, sm.host.filteredPic.size)
    }

    @Test
    fun `ScreenLServerLikesSM handles error and recovers on retry`() = runTest {
        var shouldFail = true
        val fakeRepo = object : LusciousServerFavoritesRepository {
            override suspend fun getSessionUserId(): Result<String> = Result.success("123")
            override suspend fun getSubscribedAlbumsRaw(userId: String?, page: Int): Result<String> = Result.success("{}")
            override suspend fun getSubscribedAlbums(page: Int): Result<List<AlbumDetails>> = Result.success(emptyList())
            override suspend fun getServerLikedPicturesRaw(userId: String?, page: Int): Result<String> = Result.success("{}")
            override suspend fun getServerLikedPictures(page: Int): Result<List<PicsDetails>> {
                return if (shouldFail) {
                    Result.failure(IllegalStateException("Network connection timeout"))
                } else {
                    Result.success(listOf(PicsDetails(url_to_original = "https://cdn/pic1.jpg")))
                }
            }
            override suspend fun addFavorite(
                anchorId: String,
                anchorType: String,
                favoriteType: String
            ): Result<Unit> = Result.success(Unit)

            override suspend fun removeFavorite(
                anchorId: String,
                anchorType: String,
                favoriteType: String
            ): Result<Unit> = Result.success(Unit)

            override suspend fun resolvePictureId(
                albumId: String,
                mediaUrlOrFileName: String
            ): Result<String> = Result.success("123")
        }

        val sm = ScreenLServerLikesSM(fakeRepo)
        advanceUntilIdle()

        assertTrue(sm.pictures.value.isEmpty())
        assertEquals("Network connection timeout", sm.errorMessage.value)

        shouldFail = false
        sm.loadInitial()
        advanceUntilIdle()

        assertEquals(1, sm.pictures.value.size)
        assertNull(sm.errorMessage.value)
    }

    @Test
    fun `FavoritesByDatePicture response with album object correctly decodes PicsDetails`() {
        val sampleResponse = """
        {
          "data": {
            "favorite": {
              "list_by_date": {
                "pictures": {
                  "info": {
                    "page": 1,
                    "has_next_page": false,
                    "has_previous_page": false,
                    "total_items": 1,
                    "total_pages": 1,
                    "items_per_page": 20
                  },
                  "items": [
                    {
                      "__typename": "Picture",
                      "id": "59362744",
                      "title": "Demon Latex Seductress",
                      "created": 1770995944.0,
                      "like_status": "like",
                      "width": 1920,
                      "height": 2803,
                      "resolution": "1920x2803",
                      "aspect_ratio": "1920:2803",
                      "url_to_original": null,
                      "url_to_video": null,
                      "is_animated": false,
                      "position": 42,
                      "url": "/pictures/album/millie_603323/id/59362744/",
                      "thumbnails": [
                        {
                          "width": 1680,
                          "height": 2453,
                          "size": "xMax",
                          "url": "https://cdni.luscious.net/test_xmax.jpg"
                        },
                        {
                          "width": 315,
                          "height": 460,
                          "size": "large_thumbnail",
                          "url": "https://cdni.luscious.net/test_thumb.jpg"
                        }
                      ],
                      "album": {
                        "id": "603323",
                        "url": "/albums/millie_603323/"
                      }
                    }
                  ]
                }
              }
            }
          }
        }
        """.trimIndent()

        val json = com.client.xvideos.l.net.json.LJson.parseToJsonElement(sampleResponse) as kotlinx.serialization.json.JsonObject
        val itemsElement = json["data"]?.let { it as kotlinx.serialization.json.JsonObject }
            ?.get("favorite")?.let { it as kotlinx.serialization.json.JsonObject }
            ?.get("list_by_date")?.let { it as kotlinx.serialization.json.JsonObject }
            ?.get("pictures")?.let { it as kotlinx.serialization.json.JsonObject }
            ?.get("items") as kotlinx.serialization.json.JsonArray

        val sanitized = kotlinx.serialization.json.buildJsonArray {
            itemsElement.forEach { elem ->
                if (elem is kotlinx.serialization.json.JsonObject) {
                    val albumElem = elem["album"]
                    val albumId = if (albumElem is kotlinx.serialization.json.JsonObject) {
                        (albumElem["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                    } else if (albumElem is kotlinx.serialization.json.JsonPrimitive) {
                        albumElem.content
                    } else {
                        null
                    }
                    add(kotlinx.serialization.json.buildJsonObject {
                        elem.forEach { (k, v) ->
                            if (k == "album") {
                                if (albumId != null) {
                                    put("album", kotlinx.serialization.json.JsonPrimitive(albumId))
                                } else {
                                    put("album", kotlinx.serialization.json.JsonPrimitive("null"))
                                }
                            } else {
                                put(k, v)
                            }
                        }
                    })
                } else {
                    add(elem)
                }
            }
        }

        val decoded = com.client.xvideos.l.net.json.LJson.decodeFromJsonElement<List<PicsDetails>>(sanitized)
        val normalized = com.client.xvideos.l.net.normalizePictureUrls(decoded)

        assertEquals(1, normalized.size)
        val item = normalized.first()
        assertEquals("603323", item.album)
        assertEquals(1920, item.width)
        assertEquals(2803, item.height)
        assertEquals("https://cdni.luscious.net/test_xmax.jpg", item.url_to_original)
        assertFalse(item.is_animated)
    }

    @Test
    fun `extractAnchorId extracts ID from id property, url, and fallback`() {
        val picWithId = PicsDetails(id = "62276966")
        assertEquals("62276966", picWithId.extractAnchorId())

        val picWithUrlField = PicsDetails(url = "/pictures/album/test/id/88888888/@name")
        assertEquals("88888888", picWithUrlField.extractAnchorId())

        val picWithOriginalUrl = PicsDetails(url_to_original = "/pictures/album/test/id/12345678/@name")
        assertEquals("12345678", picWithOriginalUrl.extractAnchorId())

        val picEmpty = PicsDetails()
        assertNull(picEmpty.extractAnchorId())
    }

    @Test
    fun `LSavedLikeMetadata preserves pictureId and pictureUrl through AppJson serialization`() {
        val metadata = com.client.xvideos.l.featured.saved.LSavedLikeMetadata(
            albumId = "603323",
            pictureId = "59362744",
            pictureUrl = "/pictures/album/test/id/59362744/@test",
            picture = PicsDetails(id = "59362744", width = 100, height = 200)
        )

        val jsonString = com.client.xvideos.common.json.AppJson.encodeToString(
            com.client.xvideos.l.featured.saved.LSavedLikeMetadata.serializer(),
            metadata
        )

        assertTrue(jsonString.contains("\"pictureId\": \"59362744\"") || jsonString.contains("\"pictureId\":\"59362744\""))

        val decoded = com.client.xvideos.common.json.AppJson.decodeFromString<com.client.xvideos.l.featured.saved.LSavedLikeMetadata>(jsonString)
        assertEquals("59362744", decoded.pictureId)
        assertEquals("/pictures/album/test/id/59362744/@test", decoded.pictureUrl)
        assertEquals("59362744", decoded.picture.id)
    }

    @Test
    fun `LSavedLikeMetadata backward compatibility with old JSON missing pictureId`() {
        val oldJson = """
        {
          "schemaVersion": 1,
          "savedAt": 1726000000000,
          "site": "luscious",
          "folderName": "603323_hash_slug",
          "mediaFileName": "media.jpg",
          "albumId": "603323",
          "picture": {
            "height": 2803,
            "width": 1920,
            "album": "603323"
          }
        }
        """.trimIndent()

        val decoded = com.client.xvideos.common.json.AppJson.decodeFromString<com.client.xvideos.l.featured.saved.LSavedLikeMetadata>(oldJson)
        assertNull(decoded.pictureId)
        assertNull(decoded.pictureUrl)
        assertNull(decoded.picture.id)
        assertEquals("603323", decoded.albumId)
    }

    @Test
    fun `extractSlugCandidate extracts ULID or slug from media URL or folder name`() {
        val url = "https://cdni.luscious.net/user/603323/millie_beachside_dem_01KHBSB2THB9YFJCQT22P9NGCS.1680x0.jpg?md5=xxx"
        assertEquals("01KHBSB2THB9YFJCQT22P9NGCS", extractSlugCandidate(url))

        val folder = "603323_3a8b4c5d6e7f_millie_beachside_dem_01KHBSB2THB9YFJCQT22P9NGCS"
        assertEquals("01KHBSB2THB9YFJCQT22P9NGCS", extractSlugCandidate(folder))

        val simpleName = "https://cdni.luscious.net/user/603323/simple_image_name.jpg"
        assertEquals("name", extractSlugCandidate(simpleName))
    }

    @Test
    fun `pictureMatchesSlug не принимает часть чужого имени за короткое имя файла`() {
        // Имя без длинного идентификатора даёт короткий ключ — «0012». Раньше он
        // искался подстрокой и находился в «…100127…» чужой картинки.
        fun picture(original: String) = kotlinx.serialization.json.buildJsonObject {
            put("url_to_original", kotlinx.serialization.json.JsonPrimitive(original))
        }

        assertFalse(pictureMatchesSlug(picture("https://cdn.example.com/user/1/album_100127_cover.jpg"), "0012"))
        assertFalse(pictureMatchesSlug(picture("https://cdn.example.com/user/1/photo_00123.jpg"), "0012"))
        assertTrue(pictureMatchesSlug(picture("https://cdn.example.com/user/1/photo_0012.jpg"), "0012"))
        assertTrue(pictureMatchesSlug(picture("https://cdn.example.com/user/1/photo_0012.315x0.jpg"), "0012"))
    }

    @Test
    fun `pictureMatchesSlug находит картинку по длинному идентификатору в миниатюре`() {
        val ulid = "01KHBSB2THB9YFJCQT22P9NGCS"
        val picture = kotlinx.serialization.json.buildJsonObject {
            put("thumbnails", kotlinx.serialization.json.buildJsonArray {
                add(kotlinx.serialization.json.buildJsonObject {
                    put("url", kotlinx.serialization.json.JsonPrimitive("https://cdn.example.com/user/1/name_$ulid.315x0.jpg"))
                })
            })
        }

        assertTrue(pictureMatchesSlug(picture, ulid))
        assertTrue(pictureMatchesSlug(picture, ulid.lowercase()))
    }

    @Test
    fun `ScreenLSubscribedAlbumsSM unlikeAlbum removes album from list and calls repository`() = runTest {
        var unlikedId: String? = null
        val fakeRepo = object : LusciousServerFavoritesRepository {
            override suspend fun getSessionUserId(): Result<String> = Result.success("123")
            override suspend fun getSubscribedAlbumsRaw(userId: String?, page: Int): Result<String> =
                Result.success("{}")
            override suspend fun getSubscribedAlbums(page: Int): Result<List<AlbumDetails>> =
                Result.success(listOf(AlbumDetails(id = "100", title = "To Remove"), AlbumDetails(id = "200", title = "Keep")))
            override suspend fun getServerLikedPicturesRaw(userId: String?, page: Int): Result<String> =
                Result.success("{}")
            override suspend fun getServerLikedPictures(page: Int): Result<List<PicsDetails>> =
                Result.success(emptyList())
            override suspend fun addFavorite(anchorId: String, anchorType: String, favoriteType: String): Result<Unit> =
                Result.success(Unit)
            override suspend fun removeFavorite(anchorId: String, anchorType: String, favoriteType: String): Result<Unit> {
                unlikedId = anchorId
                return Result.success(Unit)
            }
            override suspend fun resolvePictureId(albumId: String, mediaUrlOrFileName: String): Result<String> =
                Result.success("123")
        }

        val sm = ScreenLSubscribedAlbumsSM(fakeRepo)
        advanceUntilIdle()

        assertEquals(2, sm.albums.value.size)
        sm.unlikeAlbum(AlbumDetails(id = "100", title = "To Remove"))
        advanceUntilIdle()

        assertEquals("100", unlikedId)
        assertEquals(1, sm.albums.value.size)
        assertEquals("200", sm.albums.value.first().id)
    }

    @Test
    fun `ScreenLServerLikesSM unliking item removes it from host and pictures state, pagination does not restore it`() = runTest {
        val pic1 = PicsDetails(id = "101", url_to_original = "https://cdn/pic1.jpg")
        val pic2 = PicsDetails(id = "102", url_to_original = "https://cdn/pic2.jpg")
        val pic3 = PicsDetails(id = "103", url_to_original = "https://cdn/pic3.jpg")

        val fakeRepo = object : LusciousServerFavoritesRepository {
            override suspend fun getSessionUserId(): Result<String> = Result.success("123")
            override suspend fun getSubscribedAlbumsRaw(userId: String?, page: Int): Result<String> = Result.success("{}")
            override suspend fun getSubscribedAlbums(page: Int): Result<List<AlbumDetails>> = Result.success(emptyList())
            override suspend fun getServerLikedPicturesRaw(userId: String?, page: Int): Result<String> = Result.success("{}")
            override suspend fun getServerLikedPictures(page: Int): Result<List<PicsDetails>> {
                return if (page == 1) {
                    Result.success(listOf(pic1, pic2))
                } else if (page == 2) {
                    Result.success(listOf(pic3))
                } else {
                    Result.success(emptyList())
                }
            }
            override suspend fun addFavorite(anchorId: String, anchorType: String, favoriteType: String): Result<Unit> = Result.success(Unit)
            override suspend fun removeFavorite(anchorId: String, anchorType: String, favoriteType: String): Result<Unit> = Result.success(Unit)
            override suspend fun resolvePictureId(albumId: String, mediaUrlOrFileName: String): Result<String> = Result.success("123")
        }

        val sm = ScreenLServerLikesSM(fakeRepo)
        advanceUntilIdle()

        assertEquals(2, sm.pictures.value.size)
        assertEquals(2, sm.host.filteredPic.size)

        // Select the picture in host to ensure unliking clears selectedImage as well
        sm.host.selectedImage = pic1
        assertEquals(pic1, sm.host.selectedImage)

        // Unlike pic1
        sm.unlikePicture(pic1)

        assertEquals(1, sm.pictures.value.size)
        assertEquals("102", sm.pictures.value.first().id)
        assertEquals(1, sm.host.filteredPic.size)
        assertEquals("102", sm.host.filteredPic.first().id)
        assertNull(sm.host.selectedImage)

        // Now load next page - pic1 must not reappear!
        sm.loadNextPage()
        advanceUntilIdle()

        assertEquals(2, sm.pictures.value.size)
        assertEquals(listOf("102", "103"), sm.pictures.value.map { it.id })
        assertEquals(listOf("102", "103"), sm.host.filteredPic.map { it.id })
    }
}
