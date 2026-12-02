package com.client.xvideos.r.common.export

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.client.xvideos.common.snackbar.SnackBar
import com.client.xvideos.r.common.downloader.downloadedVideoKey
import com.client.xvideos.r.model.GifsInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

internal data class RedExportProgress(
    val key: String,
    val model: RedExportModel,
    val progress: Int = 0,
    val startedAtElapsedRealtime: Long = SystemClock.elapsedRealtime(),
    val isCancelling: Boolean = false,
)

@Singleton
class RedOfflineExports @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val mutableProgress = MutableStateFlow<RedExportProgress?>(null)
    internal val progress = mutableProgress.asStateFlow()

    internal fun startRealtime(item: GifsInfo, interpolationFps: Int) {
        require(interpolationFps in listOf(0, 60, 90, 120))
        val model = RedExportModel.REALTIME
        val key = downloadedVideoKey(item.userName, item.id)
        if (!mutableProgress.compareAndSet(null, RedExportProgress(key, model))) {
            SnackBar.error("Дождитесь завершения текущего экспорта")
            return
        }
        try {
            val intent = Intent(context, RedVideoExportService::class.java)
                .putExtra(RedVideoExportService.USER_NAME, item.userName)
                .putExtra(RedVideoExportService.VIDEO_ID, item.id)
                .putExtra(RedVideoExportService.MODEL, model.name)
                .putExtra(RedVideoExportService.INTERPOLATION_FPS, interpolationFps)
            ContextCompat.startForegroundService(context, intent)
        } catch (error: Exception) {
            clear(key)
            SnackBar.error("Не удалось сохранить результат фильтров")
        }
    }

    internal fun cancel() {
        if (mutableProgress.value?.isCancelling != false) return
        try {
            context.startService(Intent(context, RedVideoExportService::class.java).setAction(RedVideoExportService.CANCEL))
        } catch (error: Exception) {
            SnackBar.error("Не удалось отменить сохранение")
        }
    }

    internal fun markCancelling() {
        val current = mutableProgress.value ?: return
        mutableProgress.compareAndSet(current, current.copy(isCancelling = true))
    }

    internal fun update(key: String, percent: Int) {
        val current = mutableProgress.value ?: return
        if (current.key == key && percent > current.progress) {
            mutableProgress.compareAndSet(current, current.copy(progress = percent))
        }
    }

    internal fun clear(key: String) {
        val current = mutableProgress.value ?: return
        if (current.key == key) mutableProgress.compareAndSet(current, null)
    }
}
