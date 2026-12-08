package com.client.xvideos.l.ui.screens.explorer.tab.albumSearch

import androidx.compose.runtime.Stable
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.hilt.ScreenModelKey
import com.client.xvideos.common.ui.scroll.LazyListPosition
import com.client.xvideos.l.model.AlbumListFilter
import com.client.xvideos.l.model.Landing_page_albumSection
import com.client.xvideos.l.model.Landing_page_albumType
import com.client.xvideos.l.net.Luscious
import com.client.xvideos.l.repository.toLUserMessage
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

@Stable
class ScreenLAlbumSearchSM @Inject constructor(
    val luscious: Luscious
) : ScreenModel {

    val listPosition = LazyListPosition()

    private val _searchText = MutableStateFlow("")
    val searchText: StateFlow<String> = _searchText.asStateFlow()

    private val _result = MutableStateFlow<Landing_page_albumType?>(null)
    val result: StateFlow<Landing_page_albumType?> = _result.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError = _loadError.asStateFlow()

    private var searchJob: Job? = null

    /**
     * Запрос, по которому запущен последний поиск и показаны результаты.
     * «Показать все» у раздела строится по нему, а не по тексту поля: поле к
     * этому моменту уже могли править под следующий запрос.
     */
    var searchedQuery: String = ""
        private set

    fun updateSearchText(text: String) {
        _searchText.value = text
    }

    fun clearSearchText() {
        _searchText.value = ""
    }

    fun search() = search(_searchText.value.trim())

    fun retrySearch() {
        if (_loadError.value != null) search(searchedQuery)
    }

    private fun search(query: String) {
        if (query.isBlank()) return
        _loadError.value = null
        searchedQuery = query
        searchJob?.cancel()
        searchJob = screenModelScope.launch {
            _isLoading.value = true
            try {
                val response = withContext(Dispatchers.IO) { luscious.getLandingPageAlbumSearch(query) }
                _result.value = response.getOrElse {
                    Timber.e("ScreenLAlbumSearchSM search: ${it.javaClass.simpleName}")
                    _loadError.value = it.toLUserMessage()
                    null
                }
            } finally {
                if (searchJob === coroutineContext[Job]) {
                    _isLoading.value = false
                }
            }
        }
    }

    fun createFilter(section: Landing_page_albumSection): AlbumListFilter =
        createAlbumSearchFilter(section, searchedQuery)

    override fun onDispose() {
        super.onDispose()
        searchJob?.cancel()
        _isLoading.value = false
        Timber.d("ScreenLAlbumSearchSM onDispose")
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ScreenModuleLAlbumSearch {
    @Binds
    @IntoMap
    @ScreenModelKey(ScreenLAlbumSearchSM::class)
    abstract fun bindHiltSearchScreenModelFactory(hiltListScreenModel: ScreenLAlbumSearchSM): ScreenModel
}
