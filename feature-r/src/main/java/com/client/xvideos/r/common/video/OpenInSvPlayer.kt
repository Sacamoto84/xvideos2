package com.client.xvideos.r.common.video

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.client.xvideos.common.snackbar.SnackBar
import java.io.File

internal fun openInSvPlayer(context: Context, file: File) {
    if (!file.isFile || file.length() == 0L) {
        SnackBar.error("Файл повреждён или отсутствует")
        return
    }

    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setPackage("com.svpteam.svp")
            setDataAndType(uri, "video/mp4")
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        SnackBar.error("Установите SVPlayer для Android")
    } catch (_: IllegalArgumentException) {
        SnackBar.error("Не удалось передать видео в SVPlayer")
    } catch (_: SecurityException) {
        SnackBar.error("Не удалось передать видео в SVPlayer")
    }
}
