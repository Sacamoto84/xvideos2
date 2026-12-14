package com.client.xvideos.n.model

data class NAlbumFilter(
    val sort: NSortType = NSortType.RECENT,
    val tags: List<NTagCondition> = emptyList(),
    val minPages: Int? = null,
    val maxPages: Int? = null,
    val minFavorites: Int? = null,
) : java.io.Serializable {
    val isDefault: Boolean
        get() = this == DEFAULT

    val isFiltered: Boolean
        get() = !isDefault

    fun buildQuery(text: String = ""): String = buildList {
        val query = text.trim()
        if (query.isNotEmpty()) add(query)
        tags.forEach { add(it.searchToken) }
        minPages?.let { add("pages:>=$it") }
        maxPages?.let { add("pages:<=$it") }
        minFavorites?.let { add("favorites:>=$it") }
    }.joinToString(" ")

    private fun readResolve(): Any = copy(tags = tags.filterNot { it.tag.isLanguageTag })

    companion object {
        // Сохраняет совместимость с черновиками фильтра в rememberSaveable.
        private const val serialVersionUID = 467985233623994538L
        val DEFAULT = NAlbumFilter()
    }
}

internal val NTag.isLanguageTag: Boolean
    get() = type.equals(NTagType.LANGUAGE.value, ignoreCase = true)

data class NTagCondition(val tag: NTag, val excluded: Boolean) : java.io.Serializable {
    val searchToken: String
        get() {
            val type = tag.type.ifBlank { "tag" }
            val name = tag.name.replace("\\", "\\\\").replace("\"", "\\\"")
            val prefix = if (excluded) "-" else ""
            return "$prefix$type:\"$name\""
        }
}

enum class NTagType(val value: String, val title: String) {
    TAG("tag", "Теги"),
    ARTIST("artist", "Авторы"),
    GROUP("group", "Группы"),
    PARODY("parody", "Серии"),
    CHARACTER("character", "Персонажи"),
    CATEGORY("category", "Категории"),
    LANGUAGE("language", "Языки")
}

enum class NTagSort(val value: String, val title: String) {
    POPULAR("popular", "По популярности"),
    NAME("name", "По имени")
}

data class NTagPage(val tags: List<NTag>, val totalPages: Int)
