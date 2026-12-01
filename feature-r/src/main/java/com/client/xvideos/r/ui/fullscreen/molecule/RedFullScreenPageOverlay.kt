package com.client.xvideos.r.ui.fullscreen.molecule

import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.client.xvideos.common.videoplayer.local.model.rememberVideoEnhanceExportController
import com.client.xvideos.common.videoplayer.local.molecule.VideoEnhanceExportDialog
import com.client.xvideos.common.videoplayer.export.VideoExportEngine
import com.client.xvideos.r.common.export.RedExportFiles
import com.client.xvideos.r.common.export.RedExportModel

@Composable
fun RedFullScreenPageOverlay(
    item: GifsInfo,
    player: RedFullScreenPlayerState,
    savedRed: SavedRed,
    downloadRed: DownloadRed,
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
    val enhanceController = rememberVideoEnhanceExportController(sourceFileUrl)
    val targetExportModel = RedExportModel.VIDEO_ENHANCEMENT_GLSL
    val targetExportFiles = remember(item.id, item.userName, targetExportModel) {
        RedExportFiles(item.userName, item.id, targetExportModel)
    }

    RedFullScreenOverlay(
        item = item,
        profileImageUrl = user?.profileImageUrl,
        isInCollection = isInCollection,
        isCreatorFollowed = isCreatorFollowed,
        isLiked = isLiked,
        isDownloaded = isDownloaded,
        onAvatarClick = { navigator.push(ScreenRedProfile(item.userName)) },
        onBack = onBack,
        filtersExpanded = showFilters,
        onFiltersExpandedChange = { showFilters = it },
        onEnhanceVideo = enhanceController.enhanceAction { player.play = false },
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
                allowPlaybackInterpolation = !isExport,
            )
        }
    )

    VideoEnhanceExportDialog(
        visible = enhanceController.isDialogVisible,
        selectedEngine = enhanceController.selectedEngine,
        exportState = enhanceController.exportState,
        onSelectEngine = enhanceController::selectEngine,
        onStartExport = {
            enhanceController.startExport(
                onBeforeStart = { player.play = false },
                destination = targetExportFiles.output,
                onCompleted = {
                    targetExportFiles.sourceInfo.copyTo(targetExportFiles.outputInfo, overwrite = true)
                    downloadRed.refreshDownloadList()
                },
            )
        },
        onCancelExport = enhanceController::cancelExport,
        onDismiss = enhanceController::dismissDialog,
        processingStartedAtElapsedRealtime = enhanceController.processingStartedAtElapsedRealtime,
    )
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
        onBack = {},
        onToggleRotate = {},
        onTagClick = {},
        actionsMenu = {}
    )
}
