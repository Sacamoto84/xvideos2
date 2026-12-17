package com.client.xvideos.n.ui.screens.explorer.tab.search

import androidx.compose.ui.text.input.TextFieldValue
import com.client.xvideos.n.model.NTag
import com.client.xvideos.n.model.NTagType
import com.client.xvideos.n.model.isLanguageTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class NTagAutocomplete(
    private val scope: CoroutineScope,
    private val findTags: suspend (String, NTagType?) -> Result<List<NTag>>
) {
    private val _suggestions = MutableStateFlow<List<NTag>>(emptyList())
    val suggestions = _suggestions.asStateFlow()
    private var searchJob: Job? = null

    fun update(previous: TextFieldValue, query: TextFieldValue) {
        if (previous.text == query.text && previous.selection == query.selection) return
        clear()
        if (!query.selection.collapsed) return
        val token = activeNTagToken(query.text, query.selection.start)
        if (token.searchTerm.length >= 2 && token.type != NTagType.LANGUAGE) {
            searchJob = scope.launch {
                delay(300)
                val result = findTags(token.searchTerm, token.type)
                ensureActive()
                _suggestions.value = result.getOrDefault(emptyList()).filterNot { it.isLanguageTag }
            }
        }
    }

    fun clear() {
        searchJob?.cancel()
        _suggestions.value = emptyList()
    }
}
