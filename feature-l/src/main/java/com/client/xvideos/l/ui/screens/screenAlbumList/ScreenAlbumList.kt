package com.client.xvideos.l.ui.screens.screenAlbumList

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.hilt.getScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.common.ui.scroll.AlbumListPager
import com.client.xvideos.common.ui.scroll.LazyGridPosition
import com.client.xvideos.common.theme.Theme
import com.client.xvideos.common.ui.atom.TopLoadingBar
import com.client.xvideos.common.util.getTopInsetDp
import com.client.xvideos.l.model.ALL_YEARS_LABEL
import com.client.xvideos.l.model.AlbumListFilter as LAlbumListFilter
import com.client.xvideos.l.ui.screens.screenAlbum.ScreenLAlbum
import com.client.xvideos.l.ui.screens.screenAlbumList.bottomBar.AlbumListBottomBar
import com.client.xvideos.l.ui.screens.screenAlbumList.molecule.AlbumListFilterOverlay
import com.client.xvideos.l.ui.screens.screenAlbumList.molecule.AlbumListPageGrid
import com.client.xvideos.l.ui.screens.screenAlbumList.molecule.AlbumListPageWithStatus
import com.client.xvideos.l.ui.screens.screenAlbumList.molecule.AllYearsAlbumGrid
import kotlinx.coroutines.launch
import net.engawapg.lib.zoomable.ExperimentalZoomableApi

object L_ScreenAlbumList : Screen {

    private fun readResolve(): Any = L_ScreenAlbumList

    override val key: ScreenKey = "L_ScreenAlbumList"

    fun create(filter: LAlbumListFilter?, title: String = ""): Screen = ScreenLAlbumList(filter, title)

    @Composable
    override fun Content() {
        ScreenAlbumListContent(initialFilter = null)
    }
}

private class ScreenLAlbumList(
    private val initialFilter: LAlbumListFilter?,
    private val title: String
) : Screen {
    override val key: ScreenKey = "ScreenLAlbumList:${initialFilter?.hashCode() ?: 0}:$title"

    @Composable
    override fun Content() {
        ScreenAlbumListContent(initialFilter = initialFilter, title = title)
    }
}

@OptIn(ExperimentalZoomableApi::class)
@Composable
private fun Screen.ScreenAlbumListContent(
    initialFilter: LAlbumListFilter?,
    modifier: Modifier = Modifier,
    title: String = "",
) {
    val navigator = LocalNavigator.currentOrThrow
    val vm = getScreenModel<ScreenLAlbumListSM, ScreenLAlbumListSM.Factory> { factory ->
        factory.create(initialFilter)
    }
    val info by vm.info.collectAsStateWithLifecycle()
    val currentFilter by vm.filter.collectAsStateWithLifecycle()
    val requestsInFlight by vm.requestsInFlight.collectAsStateWithLifecycle()
    val filterGCount by vm.filterGenreStateCount.collectAsStateWithLifecycle()
    val filterTagsCount by vm.filterTaggedStateCount.collectAsStateWithLifecycle()
    // Выбор колонок — повторный тап по вкладке списка альбомов в проводнике L.
    val selectedColumns by Settings.l_gifsTab_column_current_count.field.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // С числом из ScreenModel, а не с единицы: пейджер создаётся на сохранённой
    // странице, и при одной странице первый замер прижал бы её к нулевой.
    var totalPages by remember { mutableIntStateOf(info?.totalPages ?: 1) }

    var showFilterDialog by remember { mutableStateOf(false) }
    val onFilterClose: () -> Unit = remember { { showFilterDialog = false } }

    BackHandler(enabled = showFilterDialog, onBack = onFilterClose)

    val topInset = getTopInsetDp()

    LaunchedEffect(info) { totalPages = info?.totalPages ?: 1 }

    // Пейджер — в композиции, в ScreenModel только страница: состояние пейджера
    // держало бы старую Activity. Число страниц читается лениво и растёт с ответом сети.
    val pagerState = if (currentFilter.isAllYears) null else vm.pagerPosition.rememberState { totalPages }
    val allYearsCatalog = vm.allYearsCatalog

    val onClickVisibleFilter: () -> Unit = remember(haptic) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            showFilterDialog = true
        }
    }
    val onPageChange: (Int) -> Unit = remember(vm, scope, haptic, pagerState) {
        { page ->
            if (pagerState != null) {
                scope.launch { pagerState.scrollToPage(page) }
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                vm.loadAlbumList(page)
            }
        }
    }
    val onAlbumClick: (Long) -> Unit = remember(navigator) {
        { albumId -> navigator.push(ScreenLAlbum(albumId)) }
    }
    val onFilterApply: (LAlbumListFilter) -> Unit = remember(vm) {
        { newFilter ->
            vm.screenModelScope.launch {
                vm.gridPositions.clear()
                vm.pagerPosition.scrollToPage(0)
                vm.filterUpdate(newFilter)
                vm.loadInitialData()
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (requestsInFlight > 0) {
                    TopLoadingBar()
                }
            },
            bottomBar = {
                AlbumListBottomBar(
                    onClickVisibleFilter = onClickVisibleFilter,
                    currentPage = pagerState?.currentPage ?: 0,
                    totalPages = info?.totalPages ?: 1,
                    allYearsStatus = ALL_YEARS_LABEL.takeIf { pagerState == null },
                    onChange = onPageChange
                )
            },
            containerColor = Theme.background
        ) { padding ->

            val gridModifier = Modifier.padding(bottom = padding.calculateBottomPadding())
            if (pagerState == null) {
                AllYearsAlbumGrid(
                    catalog = allYearsCatalog,
                    title = title,
                    topInset = topInset,
                    haptic = haptic,
                    columns = selectedColumns,
                    onAlbumClick = onAlbumClick,
                    onLoadMore = vm::loadMoreAlbumsFromYears,
                    modifier = gridModifier,
                )
            } else {
                PagedAlbumGrid(
                    vm = vm,
                    pagerState = pagerState,
                    title = title,
                    topInset = topInset,
                    haptic = haptic,
                    columns = selectedColumns,
                    onAlbumClick = onAlbumClick,
                    modifier = gridModifier,
                )
            }

        }

        AlbumListFilterOverlay(
            visible = showFilterDialog,
            filter = currentFilter,
            filterGCount = filterGCount,
            filterTagsCount = filterTagsCount,
            onClose = onFilterClose,
            onApply = onFilterApply
        )
    }
}

@Composable
private fun PagedAlbumGrid(
    vm: ScreenLAlbumListSM,
    pagerState: PagerState,
    title: String,
    topInset: Dp,
    haptic: HapticFeedback,
    columns: Int,
    onAlbumClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    AlbumListPager(state = pagerState, onLoadPage = vm::loadAlbumList, modifier = modifier) { page ->
        val pageState = vm.bigList[page]
        val pageItems = pageState?.albumListImplInfoAndList?.items.orEmpty()

        AlbumListPageWithStatus(
            status = pageState?.status,
            isEmpty = pageItems.isEmpty(),
            errorMessage = pageState?.errorMessage,
            onRetry = remember(vm, page) { { vm.loadAlbumList(page) } },
        ) {
            AlbumListPageGrid(
                stateGrid = vm.gridPositions.getOrPut(page) { LazyGridPosition() }.rememberState(),
                pageItems = pageItems,
                title = title,
                topInset = topInset,
                haptic = haptic,
                onAlbumClick = onAlbumClick,
                columns = columns,
            )
        }
    }
}

internal enum class AlbumListBackAction {
    DISMISS_FILTER,
    POP
}

internal fun resolveAlbumListBackAction(
    showFilterDialog: Boolean
): AlbumListBackAction {
    return if (showFilterDialog) AlbumListBackAction.DISMISS_FILTER else AlbumListBackAction.POP
}

@Preview
@Composable
private fun ScreenAlbumListPreview() {
    Box(modifier = Modifier.fillMaxSize().background(Color.Black))
}
