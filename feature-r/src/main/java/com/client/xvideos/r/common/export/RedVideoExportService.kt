package com.client.xvideos.r.common.export

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.client.xvideos.common.settings.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.client.xvideos.common.snackbar.SnackBar
import com.client.xvideos.r.common.downloader.DownloadRed
import com.client.xvideos.r.common.downloader.downloadedVideoKey
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
internal class RedVideoExportService : Service() {
    @Inject lateinit var exports: RedOfflineExports
    @Inject lateinit var downloads: DownloadRed

    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var task: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) {
            val export = task
            if (export?.isActive == true) {
                exports.markCancelling()
                export.cancel()
            } else if (export == null) {
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (task?.isCompleted == false) return START_NOT_STICKY
        val userName = intent?.getStringExtra(USER_NAME)
        val id = intent?.getStringExtra(VIDEO_ID)
        if (userName == null || id == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val key = downloadedVideoKey(userName, id)
        val modelName = intent.getStringExtra(MODEL)
        val model = RedExportModel.entries.firstOrNull { it.canGenerate && it.name.equals(modelName, ignoreCase = true) }
            ?: RedExportModel.REALTIME.takeIf { modelName == "REALTIME" }
        if (model == null) {
            exports.clear(key)
            stopSelf()
            return START_NOT_STICKY
        }
        val notifications = getSystemService(NotificationManager::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                notifications.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Экспорт видео R", NotificationManager.IMPORTANCE_LOW),
                )
            }
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID, notification(model, 0),
                if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } catch (error: Exception) {
            Timber.w(error, "Could not start R export service")
            exports.clear(key)
            SnackBar.error("Не удалось начать сохранение результата")
            stopSelf()
            return START_NOT_STICKY
        }
        task = launchExport(key, userName, id, model, intent.getIntExtra(INTERPOLATION_FPS, 0), notifications)
        return START_NOT_STICKY
    }

    private fun launchExport(
        key: String,
        userName: String,
        id: String,
        model: RedExportModel,
        interpolationFps: Int,
        notifications: NotificationManager,
    ): Job {
        val openSvpFlowOptions = if (model == RedExportModel.OPEN_SVPFLOW) {
            OpenSvpFlowOptions.decode(Settings.open_svpflow_options.field.value)
        } else OpenSvpFlowOptions.defaultProfile
        return scope.launch {
            var files: RedExportFiles? = null
            val started = SystemClock.elapsedRealtime()
            try {
                val paths = RedExportFiles(userName, id, model).also { files = it }
                withContext(Dispatchers.IO) {
                    require(paths.source.isFile && paths.sourceInfo.isFile) { "Исходный ролик не найден" }
                    check(!paths.output.exists()) { "Копия ${model.label} уже существует" }
                    paths.output.parentFile?.mkdirs()
                    paths.temporary.delete()
                }
                exportRedVideo(applicationContext, paths.source, paths.temporary, model, openSvpFlowOptions, interpolationFps) { percent ->
                    val old = exports.progress.value?.progress
                    if (old != null && percent > old) {
                        exports.update(key, percent)
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(
                                this@RedVideoExportService,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            notifications.notify(NOTIFICATION_ID, notification(model, percent))
                        }
                    }
                }
                withContext(Dispatchers.IO) {
                    paths.sourceInfo.copyTo(paths.outputInfo, overwrite = true)
                    ensureActive()
                    check(paths.temporary.renameTo(paths.output)) { "Не удалось сохранить результат обработки" }
                }
                downloads.refreshDownloadList()
                Timber.i("R realtime export %s completed in %d ms", model.label, SystemClock.elapsedRealtime() - started)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.w(error, "R realtime filter export failed")
                val reason = generateSequence<Throwable>(error) { it.cause }
                    .lastOrNull { !it.message.isNullOrBlank() }?.message
                SnackBar.error(reason ?: "Не удалось сохранить результат фильтров")
            } catch (error: LinkageError) {
                Timber.w(error, "%s unavailable", model.label)
                SnackBar.error("${model.label} недоступен на этом устройстве")
            } finally {
                withContext(NonCancellable) {
                    try {
                        withContext(Dispatchers.IO) {
                            files?.temporary?.delete()
                            files?.takeUnless { it.output.isFile }?.outputInfo?.delete()
                        }
                    } finally {
                        exports.clear(key)
                        stopSelf()
                    }
                }
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        task?.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(model: RedExportModel, percent: Int): Notification {
        val cancel = PendingIntent.getService(
            this, 0, Intent(this, RedVideoExportService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("${model.label} · сохранение")
            .setContentText(if (percent == 0) "Подготовка видео" else "$percent%")
            .setProgress(100, percent, percent == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Отменить", cancel)
            .build()
    }

    companion object {
        const val USER_NAME = "red_export_user_name"
        const val VIDEO_ID = "red_export_video_id"
        const val MODEL = "red_export_model"
        const val INTERPOLATION_FPS = "red_export_interpolation_fps"
        const val CANCEL = "com.client.xvideos.r.cancel_export"
        private const val CHANNEL = "red_video_export"
        private const val NOTIFICATION_ID = 425120
    }
}
