package com.client.xvideos.l.net

import com.client.xvideos.l.model.AlbumListFilter
import com.client.xvideos.l.model.enum.AlbumType
import com.client.xvideos.l.model.enum.ContentId
import com.client.xvideos.l.model.enum.PictureCountRank
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.util.Locale

private val DEFAULT_FILTER = AlbumListFilter()

private fun albumListFilters(filter: AlbumListFilter): JsonArray = buildJsonArray {
    fun filter(name: String, value: String) = addJsonObject {
        put("name", name)
        put("value", value)
    }
    if (filter.album_type != AlbumType.All) filter("album_type", filter.album_type.value)
    if (filter.content_id != ContentId.All) filter("content_id", filter.content_id.value.toString())
    if (filter.picture_count_rank != PictureCountRank.All) {
        filter("picture_count_rank", filter.picture_count_rank.count.toString())
    }
    if (filter.searchQuery.isNotBlank()) filter("search_query", filter.searchQuery)
    if (filter.tagPlus.isNotEmpty() || filter.tagMinus.isNotEmpty()) {
        val tags = StringBuilder()
        filter.tagPlus.forEach { tags.append('+').append(it.replace(' ', '_').lowercase(Locale.ROOT)) }
        filter.tagMinus.forEach { tags.append('-').append(it.replace(' ', '_').lowercase(Locale.ROOT)) }
        filter("tagged", tags.toString())
    }
    if (filter.selection.isNotEmpty()) filter("selection", filter.selection)
    if (filter.genresPlus.isNotEmpty() || filter.genresMinus.isNotEmpty()) {
        val genres = StringBuilder()
        filter.genresPlus.forEach { genres.append('+').append(it.id) }
        filter.genresMinus.forEach { genres.append('-').append(it.id) }
        filter("genre_ids", genres.toString())
    }
    if (filter.audienceIds != DEFAULT_FILTER.audienceIds) filter("audience_ids", filter.audienceIds)
    if (filter.languageIds != DEFAULT_FILTER.languageIds) filter("language_ids", filter.languageIds)
}

internal fun albumListRequest(page: Int, filter: AlbumListFilter): String = buildJsonObject {
    put("items_per_page", filter.itemsPerPage)
    put("display", filter.display)
    put("filters", albumListFilters(filter))
    put("page", page)
}.toString()

internal fun albumAggregationsRequest(page: Int, filter: AlbumListFilter): String = buildJsonObject {
    put("display", filter.display)
    put("filters", albumListFilters(filter))
    put("page", page)
    putJsonArray("aggregations") {
        listOf("album_type", "audience_ids", "content_id", "genre_ids", "language_ids", "picture_count_rank", "tagged", "selection")
            .forEach { add(it) }
    }
}.toString()

internal fun albumTopHitsRequest(): String = buildJsonObject {
    put("display", "date_newest")
    put("filters", albumListFilters(AlbumListFilter(content_id = ContentId.Hentai)))
    put("page", 1)
    put("hits_from", "genre_ids")
}.toString()
