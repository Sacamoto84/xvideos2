package com.client.xvideos.n.ui.atom

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import com.client.xvideos.l.ui.screens.screenFullScreen.molecule.EnhanceableFullscreenPicture
import com.client.xvideos.l.ui.screens.screenFullScreen.molecule.FullscreenEnhancement
import com.client.xvideos.l.ui.screens.screenFullScreen.molecule.FullscreenEnhancementControls
import kotlinx.coroutines.launch
import net.engawapg.lib.zoomable.rememberZoomState
import net.engawapg.lib.zoomable.zoomable

internal fun isEnhanceableNImage(ext: String, imageUrl: String): Boolean =
    !ext.equals("gif", ignoreCase = true) && !imageUrl.substringBefore('?').endsWith(".gif", ignoreCase = true)

@Composable
internal fun NFullscreenImagePage(
    url: String,
    ext: String,
    enhancement: FullscreenEnhancement,
    isSettledPage: Boolean,
    thumbnailOverlap: Dp,
    onTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val zoomState = rememberZoomState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(isSettledPage) {
        if (!isSettledPage) zoomState.reset()
    }
    Box(modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        EnhanceableFullscreenPicture(
            imageUrls = remember(url) { listOf(url) },
            enhancement = enhancement,
            isSettledPage = isSettledPage,
            allowEnhancement = isEnhanceableNImage(ext, url),
            thumbnailOverlap = thumbnailOverlap,
            imageModifier = Modifier.zoomable(
                zoomState = zoomState,
                enableOneFingerZoom = false,
                onDoubleTap = { position ->
                    scope.launch {
                        if (zoomState.scale > 1f) {
                            zoomState.changeScale(1f, Offset.Zero)
                        } else {
                            zoomState.changeScale(2.5f, position)
                        }
                    }
                },
                onTap = { onTap?.invoke() },
            ),
        )
    }
}

@Composable
internal fun NFullscreenEnhancementOverlay(enhancement: FullscreenEnhancement, modifier: Modifier = Modifier) {
    FullscreenEnhancementControls(
        enhancement,
        modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.End)),
    )
}
