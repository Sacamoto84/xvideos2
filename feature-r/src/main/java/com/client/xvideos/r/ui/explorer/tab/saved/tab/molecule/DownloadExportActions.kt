package com.client.xvideos.r.ui.explorer.tab.saved.tab.molecule

import com.client.xvideos.r.common.export.RedExportModel
import com.client.xvideos.r.model.GifsInfo

internal data class DownloadExportActions(
    val start: (GifsInfo, RedExportModel) -> Unit,
    val cancel: () -> Unit,
    val share: (GifsInfo, RedExportModel) -> Unit,
    val delete: (GifsInfo, RedExportModel) -> Unit,
)
