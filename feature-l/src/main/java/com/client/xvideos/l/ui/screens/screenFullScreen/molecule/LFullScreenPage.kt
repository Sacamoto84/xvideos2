package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.imageenhancement.FullscreenEnhancement
import com.client.xvideos.common.imageenhancement.ui.molecule.EnhanceableFullscreenPicture
import com.client.xvideos.common.videoplayer.ui.isZoomActive
import com.client.xvideos.l.model.PicsDetails
import com.client.xvideos.l.model.lAnimationVideoUrl
import com.client.xvideos.l.model.lFullScreenImageUrls
import com.client.xvideos.l.model.lPreviewImageUrl
import com.client.xvideos.l.model.safeAspectRatio
import kotlinx.coroutines.launch
import net.engawapg.lib.zoomable.rememberZoomState
import net.engawapg.lib.zoomable.zoomable

/**
 * Одна страница полноэкранного пейджера: видео или картинка с зумом.
 *
 * Выделено из `L_FullScreenImage.kt` (было 800 строк). Тело функции не менялось
 * — перенос дословный.
 */
@Composable
internal fun LFullScreenPage(
    pageItem: PicsDetails,
    page: Int,
    currentIndex: Int,
    /**
     * Только для settledPage — он меняется раз в свайп.
     * Ничего, что обновляется каждый кадр (currentPageOffsetFraction,
     * currentPage вместе с ним), здесь читать нельзя: страница уйдёт
     * в рекомпозицию на каждом кадре прокрутки.
     */
    pagerState: PagerState,
    rotate: Boolean,
    albumName: String,
    autoPlay: Boolean,
    seekDragEnabled: Boolean,
    resetZoomTrigger: Int = 0,
    pictureColorFilter: ColorFilter? = null,
    enhancement: FullscreenEnhancement,
    bottomThumbnailsVisible: Boolean = false,
    onZoomChanged: (Boolean) -> Unit = {},
    onToggleFullScreen: () -> Unit
) {
    val zoomState = rememberZoomState()
    val coroutineScope = rememberCoroutineScope()
    val isCurrentPage = currentIndex == page
    var pageHeight by remember { mutableIntStateOf(0) }
    var pictureHeight by remember { mutableIntStateOf(0) }

    // derivedStateOf, а не settledIndex параметром: чтение settledPage в scope
    // Content рекомпозило весь экран на каждый settle. Здесь рекомпозятся только
    // те страницы, у которых флаг реально поменялся.
    val isSettledPage by remember(page, pagerState) {
        derivedStateOf { pagerState.settledPage == page }
    }

    // Страница ушла из фокуса — снимаем зум. Пейджер держит соседние страницы
    // живыми, а увеличенная картинка рисуется graphicsLayer'ом без clip и
    // налезала на текущую страницу.
    // Ключ именно settled, а не current: currentPage флипается на середине свайпа,
    // и reset() (это snapTo, не анимация) схлопывал картинку прямо на глазах.
    LaunchedEffect(isSettledPage) { if (!isSettledPage) zoomState.reset() }

    val isZoomed by remember(zoomState) {
        derivedStateOf { isZoomActive(zoomState.scale) }
    }
    LaunchedEffect(isZoomed, isCurrentPage) {
        if (isCurrentPage) {
            onZoomChanged(isZoomed)
        }
    }

    LaunchedEffect(resetZoomTrigger) {
        if (resetZoomTrigger > 0 && isCurrentPage) {
            coroutineScope.launch {
                zoomState.changeScale(1.0f, Offset.Zero)
            }
        }
    }

    // clipToBounds по границам страницы: зум и поворот (rotationZ + scale в
    // UrlImage) рисуют за пределами layout-границ, из-за чего соседние страницы
    // накладывались друг на друга при прокрутке.
    Box(
        modifier = Modifier.fillMaxSize().clipToBounds()
            .then(if (enhancement.showDetails) Modifier.onSizeChanged { pageHeight = it.height } else Modifier),
        contentAlignment = Alignment.Center
    ) {
    // Повёрнутый на 90° кадр меняет стороны местами.
    val pageRatio = pageItem.safeAspectRatio().let { if (rotate) 1f / it else it }
    // Без fillMaxSize: при жёстких ограничениях aspectRatio брал полную ширину,
    // и портретный кадр на квадратном или альбомном окне уходил за верх и низ.
    Box(
        modifier = Modifier
            .aspectRatio(pageRatio, matchHeightConstraintsFirst = false)
            .then(if (enhancement.showDetails) Modifier.onSizeChanged { pictureHeight = it.height } else Modifier)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val videoUrl = pageItem.lAnimationVideoUrl()
            if (videoUrl != null) {
                val handleVideoZoomChanged: (Boolean) -> Unit = remember(isCurrentPage, onZoomChanged) {
                    { videoZoomed ->
                        if (isCurrentPage) {
                            onZoomChanged(videoZoomed)
                        }
                    }
                }
                LFullScreenVideo(
                    url = videoUrl,
                    previewUrl = pageItem.lPreviewImageUrl("large_thumbnail"),
                    albumName = albumName,
                    autoPlay = autoPlay,
                    isCurrentPage = isCurrentPage,
                    isPlayerActive = isSettledPage,
                    seekDragEnabled = seekDragEnabled,
                    rotate = rotate,
                    resetZoomTrigger = resetZoomTrigger,
                    onZoomChanged = handleVideoZoomChanged,
                    modifier = Modifier.fillMaxSize(),
                    onTap = onToggleFullScreen
                )
            } else {
                val imageUrls = remember(pageItem.url_to_original, pageItem.thumbnails) {
                    pageItem.lFullScreenImageUrls()
                }
                val thumbnailOverlap = if (enhancement.showDetails && bottomThumbnailsVisible) {
                    val gap = with(LocalDensity.current) {
                        ((pageHeight - pictureHeight).coerceAtLeast(0) / 2f).toDp()
                    }
                    (FullScreenThumbnailPanelHeight - gap).coerceAtLeast(0.dp)
                } else {
                    0.dp
                }
                val onZoomTap: (Offset) -> Unit = remember(onToggleFullScreen) {
                    { _ -> onToggleFullScreen() }
                }
                EnhanceableFullscreenPicture(
                    imageUrls = imageUrls,
                    enhancement = enhancement,
                    isSettledPage = isSettledPage,
                    albumName = albumName,
                    rotate = rotate,
                    autoPlay = autoPlay,
                    isAnimated = pageItem.is_animated,
                    colorFilter = pictureColorFilter,
                    thumbnailOverlap = thumbnailOverlap,
                    imageModifier = Modifier.zoomable(
                        zoomState = zoomState,
                        enableOneFingerZoom = false,
                        onDoubleTap = { position ->
                            coroutineScope.launch {
                                if (zoomState.scale > 1.0f) {
                                    zoomState.changeScale(1.0f, Offset.Zero)
                                } else {
                                    zoomState.changeScale(2.5f, position)
                                }
                            }
                        },
                        onTap = onZoomTap,
                    ),
                )
            }
        }
    }
    }
}

@Preview
@Composable
private fun LFullScreenPagePreview() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text("Fullscreen Page Preview", color = Color.White)
    }
}
