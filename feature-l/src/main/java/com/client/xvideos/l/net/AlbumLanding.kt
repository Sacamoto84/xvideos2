package com.client.xvideos.l.net

import com.client.xvideos.l.model.ALBUM_SEARCH_RELEVANCE
import com.client.xvideos.l.model.AlbumListFilter
import com.client.xvideos.l.model.Landing_page_albumSection
import com.client.xvideos.l.model.Landing_page_albumType
import com.client.xvideos.l.model.enum.AlbumType
import com.client.xvideos.l.model.enum.ContentId
import com.client.xvideos.l.repository.Repository

internal suspend fun loadAlbumSearch(
    search: String,
    limit: Int,
    repository: Repository,
): Result<Landing_page_albumType> {
    val query = search.trim()
    if (query.isBlank()) return Result.failure(IllegalArgumentException("Введите поисковый запрос"))
    val filter = AlbumListFilter(
        display = ALBUM_SEARCH_RELEVANCE,
        searchQuery = query,
        itemsPerPage = limit.coerceAtLeast(1),
    )
    return loadAlbumLanding(
        title = query,
        sections = listOf("Manga" to filter.copy(album_type = AlbumType.Manga), "Pictures" to filter),
        repository = repository,
    )
}

internal suspend fun loadAlbumTag(tag: String, repository: Repository): Result<Landing_page_albumType> {
    val query = tag.trim()
    if (query.isBlank()) return Result.failure(IllegalArgumentException("Тег альбома пуст"))
    val filter = AlbumListFilter(display = "date_trending", tagPlus = listOf(query), itemsPerPage = 9)
    return loadAlbumLanding(
        title = query,
        sections = listOf(
            "Hentai Manga" to filter.copy(album_type = AlbumType.Manga, content_id = ContentId.Hentai),
            "Hentai Pictures" to filter.copy(content_id = ContentId.Hentai),
            "Porn Pictures" to filter.copy(content_id = ContentId.RealPeople),
        ),
        repository = repository,
    )
}

private suspend fun loadAlbumLanding(
    title: String,
    sections: List<Pair<String, AlbumListFilter>>,
    repository: Repository,
): Result<Landing_page_albumType> {
    val previews = mutableListOf<Landing_page_albumSection>()
    for ((sectionTitle, filter) in sections) {
        val page = getAlbumListImpl(1, filter, repository).getOrElse { return Result.failure(it) }
        if (page.items.isEmpty()) continue
        previews += Landing_page_albumSection(
            title = sectionTitle,
            count = page.info.totalItems,
            itemType = "album",
            url = page.info.urlComplete,
            items = page.items.take(filter.itemsPerPage),
        )
    }
    return Result.success(Landing_page_albumType(title, previews))
}
