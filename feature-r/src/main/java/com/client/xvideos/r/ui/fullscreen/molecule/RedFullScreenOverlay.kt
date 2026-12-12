@file:kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.client.xvideos.r.ui.fullscreen.molecule

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.client.xvideos.common.videoplayer.filters.VideoFiltersControl
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.client.xvideos.r.model.GifsInfo
import com.client.xvideos.r.ui.expand_menu_video.ExpandMenuVideoTags
import com.client.xvideos.r.ui.fullscreen.atom.UserAvatarWithBadges

@Composable
fun RedFullScreenOverlay(
    item: GifsInfo,
    profileImageUrl: String?,
    isInCollection: Boolean,
    isCreatorFollowed: Boolean,
    isLiked: Boolean,
    isDownloaded: Boolean,
    onAvatarClick: () -> Unit,
    onToggleRotate: () -> Unit,
    onTagClick: (String) -> Unit,
    actionsMenu: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    filtersExpanded: Boolean = false,
    onFiltersExpandedChange: ((Boolean) -> Unit)? = null,
    onSaveResult: (() -> Unit)? = null,
    interpolationControl: (@Composable () -> Unit)? = null,
    onEnterCleanMode: (() -> Unit)? = null,
) {
    val safeTop = WindowInsets.displayCutout.union(WindowInsets.statusBarsIgnoringVisibility)
    Box(modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(safeTop.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
                .padding(start = 4.dp)
        ) {
            UserAvatarWithBadges(
                profileImageUrl = profileImageUrl,
                isInCollection = isInCollection,
                isCreatorFollowed = isCreatorFollowed,
                isLiked = isLiked,
                isDownloaded = isDownloaded,
                onClick = onAvatarClick
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(safeTop.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                .padding(end = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            actionsMenu()

            ExpandMenuVideoTags(
                item = item,
                modifier = Modifier,
                onClick = onTagClick,
            )

            IconButton(onClick = onToggleRotate) {
                Icon(
                    Icons.Default.ScreenRotation,
                    contentDescription = "Повернуть видео",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            onFiltersExpandedChange?.let {
                VideoFiltersControl(filtersExpanded, it, showCas = true, onSaveResult = onSaveResult) {
                    interpolationControl?.invoke()
                }
            }

            if (onEnterCleanMode != null) {
                IconButton(onClick = onEnterCleanMode) {
                    Icon(Icons.Default.VisibilityOff, contentDescription = "Чистый режим", tint = Color.White)
                }
            }
        }
    }
}

@Preview
@Composable
private fun RedFullScreenOverlayPreview() {
    RedFullScreenOverlay(
        item = GifsInfo(id = "test", userName = "TestCreator"),
        profileImageUrl = null,
        isInCollection = false,
        isCreatorFollowed = true,
        isLiked = true,
        isDownloaded = false,
        onAvatarClick = {},
        onToggleRotate = {},
        onTagClick = {},
        actionsMenu = {}
    )
}
