package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.imageenhancement.rememberFullscreenEnhancement
import com.client.xvideos.common.imageenhancement.ui.molecule.FullscreenEnhancementControls
import com.client.xvideos.common.noRippleClickable
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.common.videoplayer.filters.VideoFiltersControl
import com.client.xvideos.l.model.lAnimationVideoUrl
import com.client.xvideos.l.ui.element.expandMenu.ExpandMenu
import com.client.xvideos.l.ui.element.expandMenu.ExpandMenuP2pHost
import com.client.xvideos.l.ui.element.expandMenu.ExpandMenuViewModel
import com.client.xvideos.l.ui.screens.screenFullScreen.atom.FullScreenPositionLabel
import com.client.xvideos.l.ui.screens.screenFullScreen.model.FullScreenUiState
import com.client.xvideos.l.ui.screens.screenFullScreen.model.LPictureFilters
import com.client.xvideos.l.ui.screens.screenFullScreen.util.checkerboardBackground
import kotlinx.coroutines.launch

@Composable
internal fun FullScreenImageContent(
    state: FullScreenUiState,
    pagerState: PagerState,
    lazyRowState: LazyListState,
    expandMenuViewModel: ExpandMenuViewModel,
    onDismissInfo: () -> Unit,
    onShowInfo: () -> Unit,
    onAlbumClick: (Long) -> Unit,
    onToggleFullScreen: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onCorruptCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var rotate by remember { mutableStateOf(false) }
    val currentItem = state.filteredPic.getOrNull(pagerState.settledPage) ?: state.item
    val hasVideo = currentItem.lAnimationVideoUrl() != null
    var showFilters by remember(currentItem, state.isFullScreen) { mutableStateOf(false) }
    val enhancement = rememberFullscreenEnhancement(currentItem)
    var pictureFilters by rememberSaveable(stateSaver = LPictureFilters.Saver) { mutableStateOf(LPictureFilters()) }
    val pictureColorFilter = remember(pictureFilters) { pictureFilters.toColorFilter() }
    val filterControl: @Composable (Modifier) -> Unit = { controlModifier ->
        if (hasVideo) {
            VideoFiltersControl(
                expanded = showFilters,
                onExpandedChange = { showFilters = it },
                showInterpolation = true,
                modifier = controlModifier,
            )
        } else if (!currentItem.is_animated) {
            Row(modifier = controlModifier, verticalAlignment = Alignment.CenterVertically) {
                FullscreenEnhancementControls(enhancement, onOpenSettings = { showFilters = false })
                LPictureFiltersControl(
                    expanded = showFilters,
                    onExpandedChange = { showFilters = it },
                    filters = pictureFilters,
                    onFiltersChange = { pictureFilters = it },
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .checkerboardBackground(squareSize = 12.dp, lightColor = Color(0xFF252525), darkColor = Color(0xFF181818))
            .noRippleClickable(onClick = onToggleFullScreen)
    ) {
        if (state.showInfoDialog) {
            LPictureInfoDialog(
                item = state.filteredPic.getOrNull(state.currentIndex) ?: state.item,
                position = state.currentIndex,
                total = state.filteredPic.size,
                onDismiss = onDismissInfo,
                onAlbumClick = onAlbumClick
            )
        }

        val pageContent: @Composable androidx.compose.foundation.pager.PagerScope.(Int) -> Unit = { page ->
            LFullScreenPage(
                pageItem = state.filteredPic.getOrNull(page) ?: state.item,
                page = page,
                currentIndex = state.currentIndex,
                pagerState = pagerState,
                rotate = rotate,
                albumName = state.albumName,
                autoPlay = state.autoPlay,
                seekDragEnabled = state.verticalPager,
                resetZoomTrigger = state.resetZoomTrigger,
                pictureColorFilter = pictureColorFilter,
                enhancement = enhancement,
                bottomThumbnailsVisible = !state.isFullScreen,
                onZoomChanged = onZoomChanged,
                onToggleFullScreen = onToggleFullScreen
            )
        }
        val pageKey: (Int) -> Any = { page -> "${state.filteredPic.getOrNull(page)?.url_to_original}#$page" }
        if (state.verticalPager) {
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                pageSpacing = 0.dp,
                beyondViewportPageCount = 1,
                key = pageKey,
                pageContent = pageContent
            )
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                pageSpacing = 0.dp,
                beyondViewportPageCount = 1,
                reverseLayout = false,
                key = pageKey,
                pageContent = pageContent
            )
        }

        FullScreenPositionLabel(
            position = state.currentIndex,
            total = state.filteredPic.size,
            modifier = Modifier.align(Alignment.TopStart)
        )

        val onRotateToggle = remember { { rotate = !rotate } }
        val onVerticalPagerToggle = remember(state.verticalPager) {
            { Settings.l_fullscreen_vertical_pager.setValue(!state.verticalPager) }
        }

        FullScreenTopControls(
            visible = !state.isFullScreen,
            verticalPager = state.verticalPager,
            onRotateToggle = onRotateToggle,
            onVerticalPagerToggle = onVerticalPagerToggle,
            onShowInfoDialog = onShowInfo,
            modifier = Modifier.align(Alignment.TopStart),
            filterContent = { filterControl(Modifier) },
            expandMenuContent = {
                ExpandMenu(
                    state.expandMenu,
                    state.filteredPic.getOrNull(pagerState.currentPage) ?: state.item,
                    state.idAlbum,
                    expandMenuViewModel,
                    isCollection = state.isCollection
                )
            }
        )

        if (state.isFullScreen) {
            filterControl(
                Modifier.align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.End)),
            )
        }

        ExpandMenuP2pHost(expandMenuViewModel)

        val onThumbnailClick = remember(coroutineScope, pagerState, onCorruptCancel) {
            { index: Int ->
                coroutineScope.launch { pagerState.scrollToPage(index) }
                onCorruptCancel()
            }
        }

        FullScreenBottomThumbnails(
            visible = !state.isFullScreen,
            lazyRowState = lazyRowState,
            filteredPic = state.filteredPic,
            currentIndex = state.currentIndex,
            albumName = state.albumName,
            onThumbnailClick = onThumbnailClick,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Preview
@Composable
private fun FullScreenImageContentPreview() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .checkerboardBackground(squareSize = 12.dp, lightColor = Color(0xFF252525), darkColor = Color(0xFF181818))
    )
}
