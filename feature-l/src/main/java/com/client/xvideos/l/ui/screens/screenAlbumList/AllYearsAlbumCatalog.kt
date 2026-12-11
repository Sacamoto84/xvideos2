package com.client.xvideos.l.ui.screens.screenAlbumList

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.client.xvideos.common.ui.scroll.LazyGridPosition
import com.client.xvideos.l.model.Album
import com.client.xvideos.l.model.albumCatalogYears
import com.client.xvideos.l.net.AlbumListImplInfoAndList

internal data class AlbumYearPage(val year: Int, val page: Int = 1)

internal class AllYearsAlbumCatalog {
    val gridPosition = LazyGridPosition()

    private val seenIds = HashSet<Long>()
    private val loadedAlbums = mutableStateListOf<Album>()
    val albums: List<Album> get() = loadedAlbums

    private val cappedYears = mutableStateListOf<Int>()
    val yearsAtServerLimit: List<Int> get() = cappedYears

    var next by mutableStateOf<AlbumYearPage?>(AlbumYearPage(albumCatalogYears.first))
        private set
    var isLoading by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)

    /** После ошибки курсор остаётся на той же странице. В список попадают только доступные для открытия альбомы. */
    fun append(response: AlbumListImplInfoAndList): Boolean {
        val current = checkNotNull(next)
        val newAlbums = response.items.filter { album -> album.id.toLongOrNull()?.let(seenIds::add) == true }
        loadedAlbums.addAll(newAlbums)

        val info = response.info
        if (current.page == 1 && info.totalItems >= SERVER_ALBUM_LIMIT) {
            cappedYears.add(current.year)
        }
        next = when {
            info.hasNextPage && current.page < info.totalPages -> current.copy(page = current.page + 1)
            current.year > albumCatalogYears.last -> AlbumYearPage(current.year - 1)
            else -> null
        }
        return newAlbums.isNotEmpty()
    }

    private companion object {
        const val SERVER_ALBUM_LIMIT = 5000
    }
}
