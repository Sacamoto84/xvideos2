package com.client.xvideos.r.ui.explorer.tab.saved.tab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.hilt.getScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.client.xvideos.common.p2p.P2pSendSource
import com.client.xvideos.common.p2p.ui.P2pSendChooserDialog
import com.client.xvideos.common.p2p.ui.ScreenP2pSend
import com.client.xvideos.common.settings.Settings
import com.client.xvideos.common.theme.Theme
import com.client.xvideos.common.ui.adaptive.adaptiveContentWidth
import com.client.xvideos.common.ui.adaptive.adaptiveUserGridColumns
import com.client.xvideos.common.ui.atom.SavedTabHeader
import com.client.xvideos.common.ui.scroll.LazyGridFastScroll
import com.client.xvideos.common.ui.scroll.rememberVisibleRangePercentIgnoringFirstNForGrid
import com.client.xvideos.common.util.getTopInsetDp
import com.client.xvideos.common.util.formatBytes
import com.client.xvideos.r.common.downloader.DownloadSort
import com.client.xvideos.r.common.downloader.RedDownloadRow
import com.client.xvideos.r.common.downloader.RedDownloadsScan
import com.client.xvideos.r.common.downloader.downloadRows
import com.client.xvideos.r.common.downloader.downloadedVideoKey
import com.client.xvideos.common.share.useCaseShareFile
import com.client.xvideos.r.common.export.RedExportFiles
import com.client.xvideos.r.common.export.RedExportProgress
import com.client.xvideos.r.common.export.RifeExportModel
import com.client.xvideos.r.common.share.useCaseShareGifs
import com.client.xvideos.r.model.GifsInfo
import com.client.xvideos.r.ui.explorer.tab.saved.tab.model.DownloadView
import com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule.DownloadListItem
import com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule.DownloadExportActions
import com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule.DownloadVideoInfoDialog
import com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule.DownloadSortMenu
import com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule.DownloadViewMenu
import com.client.xvideos.r.ui.fullscreen.ScreenRedFullScreen
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.io.File

object R_Screen_Saved_DownloadTab : Screen {

    private fun readResolve(): Any = R_Screen_Saved_DownloadTab

    override val key: ScreenKey = "R_Screen_Saved_DownloadTab"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val vm = getScreenModel<ScreenSavedDownloadSM>()
        val context = LocalContext.current

        val downloads by vm.downloadRed.downloads.collectAsStateWithLifecycle()
        val exportProgress by vm.offlineExports.progress.collectAsStateWithLifecycle()
        val exportActions = remember(vm, context) {
            DownloadExportActions(
                start = vm.offlineExports::start,
                cancel = vm.offlineExports::cancel,
                share = { item, model -> useCaseShareFile(context, RedExportFiles(item.userName, item.id, model).output) },
                delete = vm::deleteExport,
            )
        }
        val savedView by Settings.r_download_view.field.collectAsStateWithLifecycle()
        val view = DownloadView.entries.firstOrNull { it.name == savedView } ?: DownloadView.DETAILS
        val savedSort by Settings.r_download_sort.field.collectAsStateWithLifecycle()
        val sort = DownloadSort.entries.firstOrNull { it.name == savedSort } ?: DownloadSort.DATE

        val onItemClickHandler = remember(navigator, sort) {
            { rows: List<RedDownloadRow>, index: Int ->
                navigator.push(
                    ScreenRedFullScreen(
                        item = rows[index].item,
                        startIndex = index,
                        downloadSort = sort,
                        downloadRows = rows,
                        downloadModel = rows[index].model,
                    ),
                )
            }
        }

        var chooserItem by remember { mutableStateOf<GifsInfo?>(null) }
        var informationFile by remember { mutableStateOf<File?>(null) }
        val onDismissChooser = remember { { chooserItem = null } }

        BackHandler(enabled = chooserItem != null, onBack = onDismissChooser)

        val onShareClickHandler = remember {
            { item: GifsInfo -> chooserItem = item }
        }

        chooserItem?.let { item ->
            val onSystemShare = remember(context, item) {
                { useCaseShareGifs(context, item) }
            }
            val onP2pShare = remember(navigator, vm, item) {
                {
                    vm.downloadRed.shareMetaByP2p(item) { bundle ->
                        navigator.push(ScreenP2pSend(P2pSendSource.Ready(bundle)))
                    }
                }
            }
            P2pSendChooserDialog(
                onSystem = onSystemShare,
                onP2p = onP2pShare,
                onDismiss = onDismissChooser,
            )
        }

        informationFile?.let { file ->
            DownloadVideoInfoDialog(file) { informationFile = null }
        }

        val onDeleteClickHandler = remember(vm) {
            { item: GifsInfo -> vm.delete(item) }
        }

        SavedDownloadTabContent(
            downloads = downloads,
            view = view,
            onViewChange = { Settings.r_download_view.setValue(it.name) },
            sort = sort,
            onSortChange = { Settings.r_download_sort.setValue(it.name) },
            state = vm.position.rememberState(),
            topInset = getTopInsetDp(),
            onItemClick = onItemClickHandler,
            onShareClick = onShareClickHandler,
            onDeleteClick = onDeleteClickHandler,
            exportProgress = exportProgress,
            exportActions = exportActions,
            onInformation = { item, model ->
                val files = RedExportFiles(item.userName, item.id, model ?: RifeExportModel.V425)
                informationFile = if (model == null) files.source else files.output
            },
        )
    }
}

@Composable
private fun SavedDownloadTabContent(
    downloads: RedDownloadsScan,
    view: DownloadView,
    onViewChange: (DownloadView) -> Unit,
    sort: DownloadSort,
    onSortChange: (DownloadSort) -> Unit,
    state: LazyGridState,
    topInset: Dp,
    onItemClick: (List<RedDownloadRow>, Int) -> Unit,
    onShareClick: (GifsInfo) -> Unit,
    onDeleteClick: (GifsInfo) -> Unit,
    modifier: Modifier = Modifier,
    exportProgress: RedExportProgress? = null,
    exportActions: DownloadExportActions? = null,
    onInformation: (GifsInfo, RifeExportModel?) -> Unit = { _, _ -> },
) {
    val hazeState = remember { HazeState() }
    val rows = remember(downloads, sort) { downloads.downloadRows(sort) }
    val showGrid = view == DownloadView.GRID
    val columns = if (showGrid) adaptiveUserGridColumns(3) else 1
    val scrollPercent = rememberVisibleRangePercentIgnoringFirstNForGrid(state, numberOfColumns = columns)
    val scrollPercentProvider = remember(scrollPercent) { { scrollPercent.value } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SavedTabHeader(
                title = "Загрузки",
                topCutout = topInset,
                trailing = {
                    Text("Всего ${formatBytes(downloads.totalBytes)}", color = Color.LightGray, fontSize = 14.sp, maxLines = 1)
                    DownloadSortMenu(sort) { selected ->
                        if (selected != sort) {
                            onSortChange(selected)
                            state.requestScrollToItem(0)
                        }
                    }
                    DownloadViewMenu(view, onViewChange)
                },
            )
        },
        modifier = modifier
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                verticalArrangement = Arrangement.spacedBy(Theme.Content.itemSpacing),
                horizontalArrangement = Arrangement.spacedBy(Theme.Content.itemSpacing),
                state = state,
                modifier = Modifier.fillMaxSize().hazeSource(hazeState),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                itemsIndexed(items = rows, key = { _, row -> row.key }, contentType = { _, _ -> view }) { index, row ->
                    val (item, size, model) = row
                    DownloadListItem(
                        item = item,
                        view = view,
                        videoSize = size,
                        model = model,
                        onItemClick = { onItemClick(rows, index) },
                        onShareClick = {
                            if (model == null) onShareClick(item) else exportActions?.share?.invoke(item, model)
                        },
                        onDeleteClick = {
                            if (model == null) onDeleteClick(item) else exportActions?.delete?.invoke(item, model)
                        },
                        onInformation = { onInformation(item, model) },
                        exportedModels = downloads.exportsFor(item).keys,
                        exportProgress = exportProgress?.takeIf { model == null && it.key == row.sourceKey },
                        exportActions = exportActions,
                        modifier = if (showGrid) Modifier else Modifier.adaptiveContentWidth(),
                    )
                }
            }

            LazyGridFastScroll(
                hazeState = hazeState,
                state = state,
                modifier = Modifier.matchParentSize(),
                itemCount = { rows.size },
                visibleRange = scrollPercentProvider,
                sessionKey = sort to view,
            )
        }
    }
}

@Preview
@Composable
private fun SavedDownloadTabPreview() {
    val items = List(8) { GifsInfo(id = "sample_${it + 1}", userName = "author") }
    val videoSizes = items.mapIndexed { index, item ->
        downloadedVideoKey(item.userName, item.id) to (index + 1) * 1_500_000L
    }.toMap()
    var view by remember { mutableStateOf(DownloadView.DETAILS) }
    var sort by remember { mutableStateOf(DownloadSort.DATE) }
    SavedDownloadTabContent(
        downloads = RedDownloadsScan(items, videoSizes, totalBytes = videoSizes.values.sum()),
        view = view,
        onViewChange = { view = it },
        sort = sort,
        onSortChange = { sort = it },
        state = rememberLazyGridState(),
        topInset = 24.dp,
        onItemClick = { _, _ -> },
        onShareClick = {},
        onDeleteClick = {}
    )
}
