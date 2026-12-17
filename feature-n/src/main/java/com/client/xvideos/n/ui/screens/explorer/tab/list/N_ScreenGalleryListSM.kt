package com.client.xvideos.n.ui.screens.explorer.tab.list

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.hilt.ScreenModelKey
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.n.model.NAlbumFilter
import com.client.xvideos.n.model.NSortType
import com.client.xvideos.n.model.NTagSort
import com.client.xvideos.n.model.NTagType
import com.client.xvideos.n.repository.NRepository
import com.client.xvideos.n.ui.screens.explorer.tab.search.NSubmittedSearch
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import javax.inject.Inject

/**
 * ScreenModel вкладки со списком свежей манги с постраничной пагинацией.
 */
@Stable
class N_ScreenGalleryListSM @Inject constructor(
    private val repository: NRepository
) : ScreenModel {

    val columns = Settings.n_galleriesTab_column_current_count.field

    var query by mutableStateOf("")
        private set
    var filter by mutableStateOf(NAlbumFilter.DEFAULT)
        private set
    private var submittedSearch by mutableStateOf(NSubmittedSearch("", NSortType.RECENT))
    val hasActiveSearch: Boolean get() = submittedSearch.isActive

    val pages = NGalleryPages(screenModelScope) { number ->
        submittedSearch.loadPage(repository, number, browseWhenEmpty = true)
    }

    fun setSortType(sort: NSortType) {
        applySearch(query, filter.copy(sort = sort))
    }

    fun applySearch(query: String, filter: NAlbumFilter) {
        this.query = query.trim()
        this.filter = filter
        val search = NSubmittedSearch(filter.buildQuery(this.query), filter.sort)
        if (submittedSearch == search) return
        submittedSearch = search
        pages.reset()
    }

    suspend fun loadTagPage(type: NTagType, sort: NTagSort, page: Int) =
        repository.getTagsPage(type, sort, page)

    suspend fun findTags(query: String, type: NTagType) =
        repository.searchTags(query, limit = 50, type = type)

    suspend fun findTagSuggestions(query: String, type: NTagType?) =
        repository.searchTags(query, limit = 8, type = type)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ScreenModuleNGalleryList {
    @Binds
    @IntoMap
    @ScreenModelKey(N_ScreenGalleryListSM::class)
    abstract fun bindN_ScreenGalleryListSM(model: N_ScreenGalleryListSM): ScreenModel
}
