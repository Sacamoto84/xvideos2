package com.client.xvideos.r.common.downloader

import com.client.xvideos.r.common.export.RifeExportModel
import com.client.xvideos.r.model.GifsInfo

internal data class RedDownloadRow(val item: GifsInfo, val size: Long?, val model: RifeExportModel? = null) {
    val sourceKey: String = downloadedVideoKey(item.userName, item.id)
    val key: String = model?.let { "$sourceKey/${it.name}" } ?: sourceKey
}

internal fun RedDownloadsScan.downloadRows(sort: DownloadSort): List<RedDownloadRow> = buildList {
    for (item in sortedItems(sort)) {
        if (showsOriginal(item)) add(RedDownloadRow(item, videoSize(item)))
        val copies = exportsFor(item)
        for (model in RifeExportModel.entries) {
            copies[model]?.let { add(RedDownloadRow(item, it, model)) }
        }
    }
}
