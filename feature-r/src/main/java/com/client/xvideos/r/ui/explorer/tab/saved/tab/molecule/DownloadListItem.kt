package com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.client.xvideos.common.AppPath
import com.client.xvideos.common.theme.Theme
import com.client.xvideos.common.util.formatBytesOrDefault
import com.client.xvideos.r.common.export.RedExportProgress
import com.client.xvideos.r.common.export.RedExportModel
import com.client.xvideos.r.common.export.RedExportFiles
import com.client.xvideos.r.common.video.openInSvPlayer
import com.client.xvideos.r.model.GifsInfo
import com.client.xvideos.r.ui.explorer.tab.saved.tab.atom.DownloadThumbnail
import com.client.xvideos.r.ui.explorer.tab.saved.tab.model.DownloadView
import com.client.xvideos.r.ui.video.player_row_mini.RED_VIDEO_PREVIEW_ASPECT_RATIO

internal data class DownloadExportActions(
    val start: (GifsInfo, RedExportModel) -> Unit,
    val cancel: () -> Unit,
    val share: (GifsInfo, RedExportModel) -> Unit,
    val delete: (GifsInfo, RedExportModel) -> Unit,
)

@Composable
internal fun DownloadListItem(
    item: GifsInfo,
    view: DownloadView,
    videoSize: Long?,
    onItemClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    model: RedExportModel? = null,
    onInformation: () -> Unit = {},
    exportedModels: Set<RedExportModel> = emptySet(),
    exportProgress: RedExportProgress? = null,
    exportActions: DownloadExportActions? = null,
) {
    val context = LocalContext.current
    val previewPath = if (LocalInspectionMode.current) null else remember(item.userName, item.id) {
        "${AppPath.r_cache_download}/${item.userName}/${item.id}.jpg"
    }
    val sizeText = formatBytesOrDefault(videoSize, "Нет видео")
    val shape = RoundedCornerShape(8.dp)
    val card = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(Theme.tabLevel3)
        .border(1.dp, Theme.R.colorBorderGray, shape)
        .clickable(onClick = onItemClick)
    val actions: @Composable (Modifier) -> Unit = { actionsModifier ->
        DownloadItemActions(
            modifier = actionsModifier,
            iconModifier = if (view == DownloadView.GRID) Modifier.offset(x = 8.dp) else Modifier,
            onOpen = onItemClick,
            onShare = onShareClick,
            onDelete = onDeleteClick,
            onInformation = onInformation,
            onOpenInSvPlayer = if (videoSize != null && previewPath != null) {
                {
                    val files = RedExportFiles(item.userName, item.id, model ?: RedExportModel.V425)
                    openInSvPlayer(context, if (model == null) files.source else files.output)
                }
            } else null,
            isCopy = model != null,
            onExport = exportActions?.takeIf { model == null && videoSize != null && exportProgress == null }
                ?.let { callbacks -> { model -> callbacks.start(item, model) } },
            exportedModels = exportedModels,
            onCancelExport = exportActions?.cancel?.takeIf { exportProgress != null },
        )
    }
    val labels: @Composable () -> Unit = {
        if (model != null) {
            Text(
                "120 fps · ${model.label}",
                modifier = Modifier.background(Color(0xFF28584E), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        } else if (exportProgress != null) {
            val progress = if (exportProgress.progress == 0) "подготовка" else "${exportProgress.progress}%"
            Text("${exportProgress.model.label} · $progress", color = Color.LightGray, fontSize = 13.sp)
        } else if (exportedModels.isNotEmpty()) {
            Text("Оригинал", color = Color.LightGray, fontSize = 13.sp)
        }
    }

    if (view == DownloadView.GRID) {
        Column(card) {
            Box(Modifier.fillMaxWidth().aspectRatio(RED_VIDEO_PREVIEW_ASPECT_RATIO)) {
                DownloadThumbnail(previewPath, Modifier.fillMaxSize())
                actions(Modifier.align(Alignment.TopEnd))
            }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                Text(sizeText, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                labels()
            }
        }
    } else {
        val thumbnailSize = 96.dp
        Row(
            modifier = card.heightIn(min = thumbnailSize),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DownloadThumbnail(previewPath, Modifier.width(thumbnailSize).aspectRatio(1f))
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(sizeText, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(item.userName, color = Color.LightGray, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("ID: ${item.id}", color = Color.LightGray, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                labels()
            }
            actions(Modifier)
        }
    }
}

@Preview
@Composable
private fun DownloadListItemPreview() {
    DownloadListItem(
        item = GifsInfo(id = "sample_1", userName = "author"),
        view = DownloadView.DETAILS,
        videoSize = 2_400_000L,
        onItemClick = {},
        onShareClick = {},
        onDeleteClick = {},
    )
}
