package com.client.xvideos.l.ui.screens.screenAlbumList.molecule

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.theme.Theme
import com.client.xvideos.common.ui.atom.ListLoadError
import com.client.xvideos.l.repository.withoutLNetworkDetails
import com.client.xvideos.l.ui.screens.screenAlbumList.AllYearsAlbumCatalog
import kotlinx.coroutines.flow.filterNotNull

@Composable
internal fun AllYearsAlbumGrid(
    catalog: AllYearsAlbumCatalog,
    title: String,
    topInset: Dp,
    haptic: HapticFeedback,
    columns: Int,
    onAlbumClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = catalog.gridPosition.rememberState()
    val loadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(catalog, gridState) {
        snapshotFlow {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val nearEnd = catalog.albums.isEmpty() || lastVisible >= catalog.albums.size - PREFETCH_ALBUMS
            catalog.next.takeIf { nearEnd && !catalog.isLoading && catalog.errorMessage == null }
        }.filterNotNull().collect { loadMore() }
    }

    AlbumListPageGrid(
        stateGrid = gridState,
        pageItems = catalog.albums,
        title = title,
        topInset = topInset,
        haptic = haptic,
        onAlbumClick = onAlbumClick,
        columns = columns,
        modifier = modifier,
        footer = { AllYearsAlbumFooter(catalog, onLoadMore) },
    )
}

@Composable
private fun AllYearsAlbumFooter(catalog: AllYearsAlbumCatalog, onRetry: () -> Unit) {
    val error = catalog.errorMessage
    when {
        error != null -> ListLoadError(
            message = "Не удалось загрузить альбомы за ${catalog.next?.year} год",
            details = error.withoutLNetworkDetails(),
            onRetry = onRetry,
        )
        catalog.isLoading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        catalog.next == null && catalog.albums.isEmpty() -> AllYearsFooterText("Альбомы не найдены")
        catalog.next == null && catalog.yearsAtServerLimit.isNotEmpty() -> {
            AllYearsFooterText("Лимит сервера в 5 000 альбомов достигнут для ${catalog.yearsAtServerLimit.joinToString()} гг.")
        }
    }
}

@Composable
private fun AllYearsFooterText(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        color = Theme.Text.primary,
        textAlign = TextAlign.Center,
    )
}

private const val PREFETCH_ALBUMS = 8
