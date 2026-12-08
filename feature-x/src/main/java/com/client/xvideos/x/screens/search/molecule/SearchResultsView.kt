package com.client.xvideos.x.screens.search.molecule

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.client.xvideos.common.ui.atom.ListLoadError
import com.client.xvideos.x.model.ItemsX
import com.client.xvideos.x.screens.dashboards.molecule.DashboardsPaginatedListContent
import kotlinx.collections.immutable.toImmutableList
import com.client.xvideos.x.feature.saved.SavedLocalVideo

/**
 * Одна страница выдачи поиска видеороликов.
 *
 * @param items Ролики страницы; `null` — страница ещё не загружена.
 * @param isError Страница не загрузилась: сообщение и «Повторить».
 * @param gridState Прокрутка сетки этой страницы (позиция хранится в ScreenModel).
 */
@Composable
fun SearchResultsView(
    items: List<ItemsX>?,
    isError: Boolean,
    onRetry: () -> Unit,
    isFavorite: (Long) -> Boolean,
    onFavoriteAdd: (ItemsX) -> Unit,
    onFavoriteRemove: (ItemsX) -> Unit,
    onDownload: (ItemsX) -> Unit,
    onSaveToGallery: (ItemsX) -> Unit,
    openVideoPlayer: (ItemsX) -> Unit,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    localVideoOf: (ItemsX) -> SavedLocalVideo? = { null },
) {
    Box(modifier = modifier.fillMaxSize()) {
        when {
            isError -> ListLoadError(
                message = "Не удалось загрузить результаты поиска",
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize(),
            )
            items == null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color(0xFFFF9900), modifier = Modifier.size(36.dp))
                }
            }
            items.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "По данному запросу ничего не найдено",
                        color = Color.Gray,
                        fontSize = 14.sp
                    )
                }
            }
            else -> {
                val immutableItems = remember(items) { items.toImmutableList() }
                DashboardsPaginatedListContent(
                    items = immutableItems,
                    isFavorite = isFavorite,
                    onFavoriteAdd = onFavoriteAdd,
                    onFavoriteRemove = onFavoriteRemove,
                    onDownload = onDownload,
                    openVideoPlayer = openVideoPlayer,
                    onSaveToGallery = onSaveToGallery,
                    gridState = gridState,
                    contentPadding = PaddingValues(top = 2.dp, bottom = 4.dp),
                    localVideoOf = localVideoOf,
                )
            }
        }
    }
}

@Preview
@Composable
private fun SearchResultsViewPreview() {
    SearchResultsView(
        items = emptyList(),
        isError = false,
        onRetry = {},
        isFavorite = { false },
        onFavoriteAdd = {},
        onFavoriteRemove = {},
        onDownload = {},
        onSaveToGallery = {},
        openVideoPlayer = {},
        gridState = rememberLazyGridState(),
    )
}
