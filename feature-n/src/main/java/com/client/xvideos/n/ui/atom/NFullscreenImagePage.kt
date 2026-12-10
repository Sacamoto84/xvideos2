package com.client.xvideos.n.ui.atom

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.client.xvideos.common.imageenhancement.FullscreenEnhancement
import com.client.xvideos.common.imageenhancement.rememberFullscreenEnhancement
import com.client.xvideos.common.imageenhancement.ui.molecule.EnhanceableFullscreenPicture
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


@Preview(widthDp = 240, heightDp = 320)
@Composable
private fun NFullscreenImagePagePreview() {
    NFullscreenImagePage(
        url = "", ext = "jpg", enhancement = rememberFullscreenEnhancement(pictureKey = null),
        isSettledPage = true, thumbnailOverlap = 0.dp, onTap = null,
    )
}
