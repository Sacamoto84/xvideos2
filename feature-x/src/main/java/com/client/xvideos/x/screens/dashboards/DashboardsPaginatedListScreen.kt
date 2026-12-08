package com.client.xvideos.x.screens.dashboards

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.theme.Theme
import com.client.xvideos.common.ui.atom.ListLoadError
import com.client.xvideos.common.ui.atom.TopLoadingBar
import com.client.xvideos.common.ui.lazy.viewportFractionCacheWindow
import com.client.xvideos.x.model.XCategory
import com.client.xvideos.x.feature.country.CountryState
import com.client.xvideos.x.model.ItemsX
import com.client.xvideos.x.normalizeXUrl
import com.client.xvideos.x.screens.dashboards.molecule.DashboardsPaginatedListContent
import com.client.xvideos.x.urlStart
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import com.client.xvideos.x.feature.saved.SavedLocalVideo

internal fun buildDashboardUrl(numberScreen: Int, category: XCategory = XCategory.STRAIGHT): String {
    val currentNumberScreen = numberScreen.coerceIn(0, 19999)
    // Страницы гетеро-ленты — /new/N, у других категорий — номер после их главной (/gay/N).
    // Нулевой номер сайт уводит редиректом на главную, поэтому первая страница — без него.
    val pagesPath = if (category == XCategory.STRAIGHT) "/new" else category.feedPath
    val raw = urlStart + if (currentNumberScreen == 0) category.feedPath else "$pagesPath/$currentNumberScreen"
    return normalizeXUrl(raw)
}

/**
 * Экран страницы пагинированного списка видео дашборда (Best, Top Rated, Newest).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DashboardsPaginatedListScreen(
    pageIndex: Int,
    category: XCategory,
    openVideoPlayer: (ItemsX) -> Unit,
    isFavorite: (Long) -> Boolean,
    onFavoriteAdd: (ItemsX) -> Unit,
    onFavoriteRemove: (ItemsX) -> Unit,
    onDownload: (ItemsX) -> Unit,
    loadPage: suspend (Int) -> ImmutableList<ItemsX>,
    modifier: Modifier = Modifier,
    onSaveToGallery: (ItemsX) -> Unit = {},
    cachedPage: (Int) -> ImmutableList<ItemsX>? = { null },
    localVideoOf: (ItemsX) -> SavedLocalVideo? = { null },
) {
    // Загруженная страница хранится в ScreenModel: возврат к ней (соседняя страница
    // пейджера, выход из плеера) показывает её сразу, без новой загрузки. После смены
    // категории ролики прежней не показываются: страница начинает с индикатора.
    var videoItems by remember(pageIndex, category) { mutableStateOf<ImmutableList<ItemsX>>(cachedPage(pageIndex) ?: persistentListOf()) }
    var hasError by remember(pageIndex) { mutableStateOf(false) }
    var isLoading by remember(pageIndex) { mutableStateOf(false) }
    var retryTrigger by remember(pageIndex) { mutableIntStateOf(0) }
    // Лента другой категории открывается сверху, а не с места прежней.
    val gridState = key(category) { rememberLazyGridState(cacheWindow = viewportFractionCacheWindow()) }

    LaunchedEffect(pageIndex, CountryState.userSelectionEpoch, category, retryTrigger) {
        hasError = false
        isLoading = true
        try {
            val items = loadPage(pageIndex)
            if (items.isEmpty()) {
                hasError = true
            } else {
                videoItems = items
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e("DashboardsPaginatedListScreen: ошибка загрузки pageIndex=$pageIndex: ${e.javaClass.simpleName}")
            hasError = true
        }
        // Не в finally: отменённая загрузка не должна гасить полосу перезапущенной.
        isLoading = false
    }

    val onRetry: () -> Unit = remember(pageIndex) { { retryTrigger++ } }

    Box(modifier = modifier.fillMaxSize()) {
        if (videoItems.isEmpty()) {
            if (hasError) {
                ListLoadError(
                    message = "Не удалось загрузить видео",
                    onRetry = onRetry,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).size(40.dp))
            }
        } else {
            DashboardsPaginatedListContent(
                items = videoItems,
                isFavorite = isFavorite,
                onFavoriteAdd = onFavoriteAdd,
                onFavoriteRemove = onFavoriteRemove,
                onDownload = onDownload,
                onSaveToGallery = onSaveToGallery,
                openVideoPlayer = openVideoPlayer,
                gridState = gridState,
                localVideoOf = localVideoOf,
            )
            if (hasError) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 360.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = Theme.Surface.level0,
                ) {
                    ListLoadError(message = "Не удалось обновить страницу", onRetry = onRetry)
                }
            }
        }
        if (isLoading) {
            TopLoadingBar(modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DashboardsPaginatedListScreenPreview() {
    DashboardsPaginatedListContent(
        items = persistentListOf(
            ItemsX(
                id = 1L,
                title = "Sample video",
                duration = "12:34",
                views = "1.2M",
                channel = "Old4k",
            )
        ),
        isFavorite = { false },
        onFavoriteAdd = {},
        onFavoriteRemove = {},
        onDownload = {},
        openVideoPlayer = {}
    )
}
