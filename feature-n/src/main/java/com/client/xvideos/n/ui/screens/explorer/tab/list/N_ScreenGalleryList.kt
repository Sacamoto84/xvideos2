package com.client.xvideos.n.ui.screens.explorer.tab.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.hilt.getScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.client.xvideos.common.util.getTopInsetDp
import com.client.xvideos.n.model.NSortType
import com.client.xvideos.n.ui.atom.NFilterButton
import com.client.xvideos.n.ui.molecule.NGalleryPager
import com.client.xvideos.n.ui.molecule.NSortMenuButton
import com.client.xvideos.n.ui.screens.explorer.tab.list.atom.NFeedSortIcon
import com.client.xvideos.n.ui.screens.explorer.tab.search.NTagAutocomplete
import com.client.xvideos.n.ui.screens.explorer.tab.search.atom.NSearchField
import com.client.xvideos.n.ui.screens.explorer.tab.search.molecule.NAlbumFilterSheet
import com.client.xvideos.n.ui.screens.explorer.tab.search.molecule.NTagSuggestionsRow
import com.client.xvideos.n.ui.screens.explorer.tab.search.replaceActiveNTagToken
import com.client.xvideos.n.ui.screens.gallery.ScreenNGallery
import kotlinx.collections.immutable.toImmutableList

/**
 * Вкладка ленты свежей манги раздела nhentai.
 */
object N_ScreenGalleryList : Screen {

    private fun readResolve(): Any = N_ScreenGalleryList

    override val key: ScreenKey = "N_ScreenGalleryList"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val vm = getScreenModel<N_ScreenGalleryListSM>()

        val columns by vm.columns.collectAsStateWithLifecycle()
        var showSearch by rememberSaveable { mutableStateOf(false) }

        NGalleryPager(
            pages = vm.pages,
            columns = columns,
            onGalleryClick = { id -> navigator.push(ScreenNGallery(id)) },
            emptyMessage = if (vm.hasActiveSearch) "Ничего не найдено" else "Нет работ",
            allowChallenge = !showSearch,
            gridTopInset = getTopInsetDp(),
            leadingContent = {
                NSortMenuButton(
                    options = remember { NSortType.entries.map { it.title }.toImmutableList() },
                    selectedIndex = vm.filter.sort.ordinal,
                    onSelectIndex = { vm.setSortType(NSortType.entries[it]) },
                    contentDescription = "Сортировка",
                    modeIcon = { index -> NFeedSortIcon(NSortType.entries[index]) }
                )
            },
            trailingContent = {
                NFilterButton(
                    onClick = { showSearch = true },
                    hasActiveFilter = vm.hasActiveSearch,
                    label = "Поиск и фильтры"
                )
            }
        )

        if (showSearch) {
            val scope = rememberCoroutineScope()
            val autocomplete = remember(scope, vm) { NTagAutocomplete(scope, vm::findTagSuggestions) }
            val suggestions by autocomplete.suggestions.collectAsStateWithLifecycle()
            var draftQuery by rememberSaveable(vm.query, stateSaver = TextFieldValue.Saver) {
                mutableStateOf(TextFieldValue(vm.query, TextRange(vm.query.length)))
            }

            NAlbumFilterSheet(
                initialFilter = vm.filter,
                onDismiss = { showSearch = false },
                onApply = { filter ->
                    vm.applySearch(draftQuery.text, filter)
                    showSearch = false
                },
                loadTagPage = vm::loadTagPage,
                findTags = vm::findTags,
                onResetQuery = {
                    draftQuery = TextFieldValue()
                    autocomplete.clear()
                },
                searchContent = { apply ->
                    NSearchField(
                        query = draftQuery,
                        onQueryChange = { query ->
                            autocomplete.update(draftQuery, query)
                            draftQuery = query
                        },
                        placeholder = "Название или тег",
                        onSearch = apply
                    )
                    NTagSuggestionsRow(suggestions = suggestions, onTagClick = { tag ->
                        if (tag in autocomplete.suggestions.value) {
                            draftQuery = replaceActiveNTagToken(draftQuery, tag)
                            autocomplete.clear()
                        }
                    })
                }
            )
        }
    }
}
