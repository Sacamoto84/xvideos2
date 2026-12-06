package com.client.xvideos.l.net.graphQl

import com.client.xvideos.l.model.FilterGenre
import com.client.xvideos.l.net.json.LJson
import com.client.xvideos.l.repository.Repository
import com.client.xvideos.l.repository.LusciousEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import timber.log.Timber

/**
 * Глобальный реактивный поток справочника категорий, жанров, аудиторий и языков L.
 */
val mediaCategoriesFlow = MutableStateFlow<MediaCategories?>(null)

/**
 * Загружает и обновляет справочник медиа-категорий L через REST-запрос сайта.
 *
 * @param repository Репозиторий сетевых запросов.
 * @return Полученный справочник либо причина, по которой его нет.
 */
suspend fun refreshMediaCategories(repository: Repository): Result<MediaCategories> {
    Timber.d("refreshMediaCategories")

    val categories = repository.getSiteApi("${LusciousEndpoints.REST}luscious/site_bootstrap").mapCatching { raw ->
        LJson.decodeFromString<MediaCategories>(raw).also {
            check(it.isNotEmpty) { "Сайт L вернул пустой справочник категорий" }
        }
    }.getOrElse { e ->
        Timber.w("refreshMediaCategories failed: ${e.javaClass.simpleName}")
        return Result.failure(e)
    }

    if (mediaCategoriesFlow.value != categories) {
        withContext(Dispatchers.Main) {
            mediaCategoriesFlow.value = categories
        }
    }
    return Result.success(categories)
}

/**
 * Справочник категорий: жанры, пользовательские настройки фильтрации, языки, типы контента и аудитории.
 */
@Serializable
data class MediaCategories(
    @SerialName("genres")
    val genres: List<FilterGenre> = emptyList(),

    @SerialName("filter_settings")
    val filterSettings: FilterSettings = FilterSettings(),

    @SerialName("languages")
    val languages: List<Language> = emptyList(),

    @SerialName("content_types")
    val contentTypes: List<ContentType> = emptyList(),

    @SerialName("audiences")
    val audiences: List<Audience> = emptyList()
) {
    val isEmpty: Boolean
        get() = genres.isEmpty() && languages.isEmpty() && contentTypes.isEmpty() && audiences.isEmpty()

    val isNotEmpty: Boolean
        get() = !isEmpty
}

// Жанр и его ограничение по контенту переехали в model.FilterGenre: на них
// ссылается AlbumListFilter, то есть слой ниже сети.

/**
 * Настройки фильтрации пользователя из профиля L.
 */
@Serializable
data class FilterSettings(
    @SerialName("user_id")
    val userId: Long = 0L,

    @SerialName("has_custom_filters")
    val hasCustomFilters: Boolean = false,

    @SerialName("uses_default_warnings")
    val usesDefaultWarnings: Boolean = false,

    @SerialName("audience_ids")
    val audienceIds: List<String> = emptyList(),

    @SerialName("genres_blocked_ids")
    val genresBlockedIds: List<String> = emptyList(),

    @SerialName("genres_subscribed_ids")
    val genresSubscribedIds: List<String> = emptyList(),

    @SerialName("preferred_language_ids")
    val preferredLanguageIds: List<String> = emptyList(),

    @SerialName("default_dashboard_content_id")
    val defaultDashboardContentId: String = ""
) {
    val hasAudienceFilter: Boolean get() = audienceIds.isNotEmpty()
    val hasBlockedGenres: Boolean get() = genresBlockedIds.isNotEmpty()
    val hasSubscribedGenres: Boolean get() = genresSubscribedIds.isNotEmpty()
    val hasPreferredLanguages: Boolean get() = preferredLanguageIds.isNotEmpty()
}

/**
 * Язык контента альбома.
 */
@Serializable
data class Language(
    @SerialName("id")
    val id: String = "",

    @SerialName("title")
    val title: String = "",

    @SerialName("url")
    val url: String = ""
) {
    val isValid: Boolean get() = id.isNotBlank() && title.isNotBlank()

    companion object {
        val EMPTY = Language()
    }
}

/**
 * Тип медиаконтента (манга, картинки и т.д.).
 */
@Serializable
data class ContentType(
    @SerialName("id")
    val id: String = "",

    @SerialName("title")
    val title: String = "",

    @SerialName("url")
    val url: String = ""
) {
    val isValid: Boolean get() = id.isNotBlank() && title.isNotBlank()

    companion object {
        val EMPTY = ContentType()
    }
}

/**
 * Целевая аудитория альбома.
 */
@Serializable
data class Audience(
    @SerialName("id")
    val id: String = "",

    @SerialName("title")
    val title: String = "",

    @SerialName("description")
    val description: String = "",

    @SerialName("poster_url")
    val posterUrl: String? = null,

    @SerialName("url")
    val url: String = ""
) {
    val isValid: Boolean get() = id.isNotBlank() && title.isNotBlank()
    val hasDescription: Boolean get() = description.isNotBlank()
    val hasPoster: Boolean get() = !posterUrl.isNullOrBlank()

    companion object {
        val EMPTY = Audience()
    }
}
