package com.client.xvideos.r.ui.fullscreen.molecule

import com.client.xvideos.common.videoplayer.util.effectiveInterpolationFps
import com.client.xvideos.common.videoplayer.util.supportedInterpolationFps

import androidx.compose.runtime.Composable
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import cafe.adriel.voyager.navigator.Navigator
import com.client.xvideos.r.common.UsersRed
import com.client.xvideos.r.common.block.BlockRed
import com.client.xvideos.r.common.downloader.DownloadRed
import com.client.xvideos.r.common.downloader.downloadedVideoKey
import com.client.xvideos.r.common.saved.SavedRed
import com.client.xvideos.r.common.search.R_SearchExplorer
import com.client.xvideos.r.model.GifsInfo
import com.client.xvideos.r.network.api.RedApi
import com.client.xvideos.r.ui.expand_menu_video.ExpandMenuVideo
import com.client.xvideos.r.ui.explorer.LocalRNavigationState
import com.client.xvideos.r.ui.fullscreen.model.RedFullScreenPlayerState
import com.client.xvideos.r.ui.profile.ScreenRedProfile
import com.client.xvideos.common.AppPath
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.client.xvideos.common.settings.Settings
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import com.client.xvideos.r.common.export.RedOfflineExports

@OptIn(UnstableApi::class)
@Composable
fun RedFullScreenPageOverlay(
    item: GifsInfo,
    player: RedFullScreenPlayerState,
    savedRed: SavedRed,
    downloadRed: DownloadRed,
    offlineExports: RedOfflineExports,
    block: BlockRed,
    redApi: RedApi,
    search: R_SearchExplorer,
    navigator: Navigator,
    onBack: () -> Unit,
    accountLikes: Boolean = false,
    accountCollectionId: String? = null,
    isExport: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val downloadList by downloadRed.downloadList.collectAsStateWithLifecycle()
    val downloadedVideoKeys by downloadRed.downloadedVideoKeys.collectAsStateWithLifecycle()
    val navigationState = LocalRNavigationState.current
    var showFilters by remember(item.id) { mutableStateOf(false) }
    val user = remember(item.userName) { UsersRed.listAllUsers.firstOrNull { it.username == item.userName } }
    // Списки SavedRed — SnapshotStateList: ключом remember они не годятся (сравнение по ссылке),
    // изменения содержимого отслеживает только derivedStateOf.
    val isInCollection by remember(savedRed, item.id) {
        derivedStateOf { savedRed.collections.collectionList.any { collection -> collection.items.any { it.id == item.id } } }
    }
    val isCreatorFollowed by remember(savedRed, item.userName) {
        derivedStateOf { savedRed.creators.list.any { it.username == item.userName } }
    }
    val isLiked by remember(savedRed, item.id) {
        derivedStateOf { savedRed.likes.list.any { it.id == item.id } }
    }
    val isDownloaded = remember(downloadList, item.id) {
        downloadList.any { it.id == item.id }
    }
    val sourceFileUrl = remember(item.id, item.userName, downloadedVideoKeys, isExport) {
        val key = downloadedVideoKey(item.userName, item.id)
        if (!isExport && downloadedVideoKeys?.contains(key) == true) {
            "${AppPath.r_cache_download}/${item.userName}/${item.id}.mp4"
        } else {
            ""
        }
    }
    val context = LocalContext.current
    val supportedInterpolation = remember(context) { SmoothMotion.isSupported(context) }
    val interpolationEnabled by Settings.video_frame_interpolation.field.collectAsStateWithLifecycle()
    val savedFps by Settings.video_frame_interpolation_max_fps.field.collectAsStateWithLifecycle()
    val fpsOptions = supportedInterpolationFps()
    val interpolationLimit = fpsOptions.effectiveInterpolationFps(savedFps) ?: 0
    val exportProgress by offlineExports.progress.collectAsStateWithLifecycle()
    val activeExport = exportProgress?.takeIf { it.key == downloadedVideoKey(item.userName, item.id) }
    var interpolationMenu by remember(item.id) { mutableStateOf(false) }

    RedFullScreenOverlay(
        item = item,
        profileImageUrl = user?.profileImageUrl,
        isInCollection = isInCollection,
        isCreatorFollowed = isCreatorFollowed,
        isLiked = isLiked,
        isDownloaded = isDownloaded,
        onAvatarClick = { navigator.push(ScreenRedProfile(item.userName)) },
        onEnterCleanMode = player::enterCleanMode,
        filtersExpanded = showFilters,
        onFiltersExpandedChange = { showFilters = it },
        onSaveResult = if (!isExport && sourceFileUrl.isNotBlank()) {{
            showFilters = false
            interpolationMenu = false
            player.play = false
            offlineExports.startRealtime(item, if (interpolationEnabled) interpolationLimit else 0)
        }} else null,
        interpolationControl = if (!isExport && supportedInterpolation && fpsOptions.isNotEmpty()) {{
            Column {
                TextButton(onClick = { interpolationMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.SlowMotionVideo, contentDescription = null)
                    Text(if (interpolationEnabled) "Интерполяция · ${interpolationLimit} fps" else "Интерполяция выключена")
                }
                DropdownMenu(expanded = interpolationMenu, onDismissRequest = { interpolationMenu = false }) {
                    (listOf(0) + fpsOptions).forEach { fps ->
                        DropdownMenuItem(
                            text = { Text(if (fps == 0) "Без интерполяции" else "$fps fps") },
                            leadingIcon = if ((if (interpolationEnabled) interpolationLimit else 0) == fps) {{ Icon(Icons.Default.Check, null) }} else null,
                            onClick = {
                                if (fps > 0) Settings.video_frame_interpolation_max_fps.setValue(fps)
                                Settings.video_frame_interpolation.setValue(fps > 0)
                                interpolationMenu = false
                            },
                        )
                    }
                }
            }
        }} else null,
        onToggleRotate = {
            player.autoRotate = !player.autoRotate
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        },
        onTagClick = { tag ->
            search.searchText.value = TextFieldValue(text = tag, selection = TextRange(tag.length))
            search.searchTextDone.value = tag
            navigationState.rootTab = 0
            // popAll, как в сетке: просмотр открывают и из профиля, ниши, коллекции —
            // pop() возвращал на них, а выдача по тегу оставалась под ними.
            navigator.popAll()
        },
        actionsMenu = {
            ExpandMenuVideo(
                item = item,
                modifier = Modifier,
                onClick = {},
                haptic = { haptic.performHapticFeedback(HapticFeedbackType.Confirm) },
                onRunLike = {},
                onRefresh = {},
                isCollection = false,
                block = { block },
                redApi = { redApi },
                savedRed = { savedRed },
                downloadRed = { downloadRed },
                accountLikes = accountLikes,
                accountCollectionId = accountCollectionId,
            )
        }
    )

    activeExport?.let { progress ->
        RedExportProgressDialog(
            progressPercent = progress.progress,
            startedAtElapsedRealtime = progress.startedAtElapsedRealtime,
            isCancelling = progress.isCancelling,
            onCancel = offlineExports::cancel,
        )
    }
}

@Preview
@Composable
private fun RedFullScreenPageOverlayPreview() {
    // Зависимости R собираются только через DI, поэтому превью показывает
    // разметку оверлея с готовыми флагами.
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
