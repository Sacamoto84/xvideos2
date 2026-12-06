package com.client.xvideos.l.repository

/**
 * Адреса источника данных L.
 *
 * Лежат рядом с [Repository] — клиентом, который по ним и ходит, — а не внутри
 * `net.Luscious`. Раньше константы жили в `Luscious`, и `Repository` тянул их
 * оттуда, а `net` в ответ тянул сам `Repository`: два пакета одного слоя
 * ссылались друг на друга по кругу из-за трёх строк.
 */
object LusciousEndpoints {
    const val WEB = "https://www.luscious.net"
    const val REST = "$WEB/api/v1/"
    /** Прежняя точка входа GraphQL, которую распознаёт отладочная проба. */
    const val API = "$WEB/graphql/nobatch/"
    /** Базовый URL портала L. */
    const val HOME = "https://members.luscious.net"
    /** Страница авторизации пользователя с формой логина. */
    const val LOGIN = "$WEB/accounts/login/"

    /** Формирует канонический URL страницы альбома по слагу и ID. */
    fun albumUrl(slug: String, id: String): String = "$HOME/albums/${slug}_$id/"

    /** Проверяет, принадлежит ли URL к доменам L. */
    fun isLusciousUrl(url: String?): Boolean =
        !url.isNullOrBlank() && (url.startsWith(HOME) || url.startsWith("https://luscious.net") || url.startsWith(WEB))

    /** Проверяет, указывает ли URL на API сайта. */
    fun isApiUrl(url: String?): Boolean =
        url != null && (url.startsWith(REST) || url.startsWith(API) || url.startsWith("$HOME/graphql/nobatch/"))
}
