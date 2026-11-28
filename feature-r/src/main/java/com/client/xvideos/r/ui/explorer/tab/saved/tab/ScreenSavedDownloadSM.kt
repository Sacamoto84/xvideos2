package com.client.xvideos.r.ui.explorer.tab.saved.tab

import androidx.compose.runtime.Stable
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.hilt.ScreenModelKey
import com.client.xvideos.common.ui.scroll.LazyGridPosition
import com.client.xvideos.r.common.downloader.DownloadRed
import com.client.xvideos.common.snackbar.SnackBar
import com.client.xvideos.r.common.export.RedExportFiles
import com.client.xvideos.r.common.export.RedOfflineExports
import com.client.xvideos.r.common.export.RifeExportModel
import com.client.xvideos.r.model.GifsInfo
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Stable
class ScreenSavedDownloadSM @Inject constructor(
    val downloadRed: DownloadRed,
    internal val offlineExports: RedOfflineExports,
) : ScreenModel {
    val position = LazyGridPosition()

    fun delete(item: GifsInfo) {
        downloadRed.delete(item)
    }

    internal fun deleteExport(item: GifsInfo, model: RifeExportModel) {
        screenModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                val files = RedExportFiles(item.userName, item.id, model)
                if (files.output.exists() && !files.output.delete()) return@withContext false
                files.outputInfo.delete()
                true
            }
            if (removed) downloadRed.refreshDownloadList() else SnackBar.error("Не удалось удалить копию 120 fps")
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ScreenModuleRedSavedDownload {
    @Binds
    @IntoMap
    @ScreenModelKey(ScreenSavedDownloadSM::class)
    abstract fun bindScreenRedSavedDownloadScreenModel(hiltListScreenModel: ScreenSavedDownloadSM): ScreenModel
}
