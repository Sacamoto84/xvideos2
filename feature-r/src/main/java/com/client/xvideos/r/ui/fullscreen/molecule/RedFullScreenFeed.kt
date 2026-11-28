package com.client.xvideos.r.ui.fullscreen.molecule

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.lifecycle.SlidingWindowEffect
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.navigator.Navigator
import com.client.xvideos.common.videoplayer.feed.rememberFeedPlayerState
import com.client.xvideos.r.common.downloader.DownloadRed
import com.client.xvideos.r.model.GifsInfo
import com.client.xvideos.r.network.toRUserMessage
import com.client.xvideos.r.ui.fullscreen.ExportedRedVideo
import com.client.xvideos.r.ui.fullscreen.model.RedFullScreenPlayerState
import com.client.xvideos.r.ui.fullscreen.peekUrl
import com.client.xvideos.r.ui.ui.lazyrow123.molecule.RListLoadError
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import kotlin.math.max

@OptIn(UnstableApi::class)
@Suppress("LongMethod")
@Composable
internal fun RedFullScreenFeed(
    pager: Flow<PagingData<GifsInfo>>,
    startIndex: Int,
    fallbackItem: GifsInfo,
    player: RedFullScreenPlayerState,
    downloadRed: DownloadRed,
    navigator: Navigator,
    pageOverlay: @Composable (item: GifsInfo, isExport: Boolean, onBack: () -> Unit) -> Unit,
    onPageChanged: (Int) -> Unit,
    downloadExports: Map<Int, ExportedRedVideo> = emptyMap(),
) {
    val listGifs = pager.collectAsLazyPagingItems()
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)
    val downloadedKeys by downloadRed.downloadedVideoKeys.collectAsStateWithLifecycle()
    val resolveUrl by rememberUpdatedState<(Int) -> String?> { i ->
        downloadExports[i]?.path ?: listGifs.peekUrl(i, downloadedKeys)
    }
    val append = listGifs.loadState.append
    val appendExtra = if (append !is LoadState.NotLoading && listGifs.itemCount > 0) 1 else 0
    val pagerCount = max(startIndex + 1, listGifs.itemCount + appendExtra)
    val pagerState = rememberPagerState(initialPage = startIndex.coerceAtLeast(0)) { pagerCount.coerceAtLeast(1) }
    var isVideoBuffering by remember { mutableStateOf(false) }

    val feedState = rememberFeedPlayerState()

    key(feedState) {
        SlidingWindowEffect(
            itemCountProvider = { listGifs.itemCount },
            currentItemProvider = { pagerState.currentPage },
            maxLookbehind = 2,
            maxLookahead = 4,
            batchSize = 3,
            onRangeEnterWindow = { range ->
                feedState.addRange(range) { i ->
                    resolveUrl(i)
                }
            },
            onRangeLeaveWindow = { range ->
                feedState.removeRange(range)
            },
        )
    }

    // keysLoaded в ключах: пока набор скачанных не прочитан, peekUrl отдаёт null и
    // индексы окна ждут. Набор пришёл — эффект перезапускается и догревает их
    // (проход 208, C1).
    val keysLoaded = downloadedKeys != null
    LaunchedEffect(listGifs, feedState, keysLoaded) {
        snapshotFlow { listGifs.itemCount }
            .distinctUntilChanged()
            .collect {
                feedState.retryPending(resolveUrl)
            }
    }

    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var resetZoomTrigger by remember { mutableIntStateOf(0) }

    val handleBack: () -> Unit = remember(navigator) {
        {
            if (isCurrentPageZoomed) {
                resetZoomTrigger++
            } else {
                navigator.pop()
            }
        }
    }

    BackHandler(enabled = isCurrentPageZoomed) {
        resetZoomTrigger++
    }
    BackHandler(enabled = !isCurrentPageZoomed, onBack = handleBack)

    LaunchedEffect(pagerState, listGifs, feedState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                isCurrentPageZoomed = false
                feedState.updateCurrentPage(page)
                feedState.retryPending(resolveUrl)
                if (page >= listGifs.itemCount) isVideoBuffering = false
                currentOnPageChanged(page)
                player.playPauseFeedback.clear()
                player.play = true
                player.currentPlayerTime = 0f
                player.currentPlayerDuration = 0
                player.enableAB = false
                player.resetSpeed()
            }
    }

    RedFullScreenFeedScaffold(player = player, downloadRed = downloadRed, isVideoBuffering = isVideoBuffering) { bottomPadding ->
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !isCurrentPageZoomed,
            beyondViewportPageCount = 1
        ) { index ->
            val currentItem = if (index < listGifs.itemCount) listGifs[index] else null
            val isCurrentPage = pagerState.currentPage == index

            if (currentItem != null) {
                RedFullScreenPage(
                    item = currentItem,
                    player = player,
                    feedState = feedState,
                    downloadedKeys = downloadedKeys,
                    index = index,
                    bottomPadding = bottomPadding,
                    play = player.play && isCurrentPage,
                    isCurrentPage = isCurrentPage,
                    showOverlay = isCurrentPage,
                    onBuffering = { buffering ->
                        if (isCurrentPage) {
                            isVideoBuffering = buffering
                        }
                    },
                    onZoomChanged = { zoomed ->
                        if (isCurrentPage) {
                            isCurrentPageZoomed = zoomed
                        }
                    },
                    resetZoomTrigger = if (isCurrentPage) resetZoomTrigger else 0,
                    exportedVideo = downloadExports[index],
                    overlay = { pageOverlay(currentItem, index in downloadExports, handleBack) }
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (append is LoadState.Error && index == listGifs.itemCount && appendExtra != 0) {
                        RListLoadError(message = append.error.toRUserMessage(), onRetry = listGifs::retry)
                    } else if (index == startIndex) {
                        RedFullScreenPage(
                            item = fallbackItem,
                            player = player,
                            feedState = feedState,
                            downloadedKeys = downloadedKeys,
                            index = index,
                            bottomPadding = bottomPadding,
                            play = player.play && isCurrentPage,
                            isCurrentPage = isCurrentPage,
                            showOverlay = isCurrentPage,
                            onBuffering = { buffering ->
                                if (isCurrentPage) {
                                    isVideoBuffering = buffering
                                }
                            },
                            onZoomChanged = { zoomed ->
                                if (isCurrentPage) {
                                    isCurrentPageZoomed = zoomed
                                }
                            },
                            resetZoomTrigger = if (isCurrentPage) resetZoomTrigger else 0,
                            exportedVideo = downloadExports[index],
                            overlay = { pageOverlay(fallbackItem, index in downloadExports, handleBack) }
                        )
                    } else {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
            }
        }
    }
}

@Preview
@Composable
private fun RedFullScreenFeedPreview() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("RedFullScreenFeed", color = Color.White)
    }
}
