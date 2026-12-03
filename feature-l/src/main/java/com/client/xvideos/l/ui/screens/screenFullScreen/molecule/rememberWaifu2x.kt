package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.Image
import com.client.xvideos.common.coil.resolveUrlImageSource
import com.client.xvideos.l.ui.screens.screenFullScreen.model.LWaifu2x
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.io.File
import java.io.IOException

internal data class Waifu2xPreview(
    val file: File? = null,
    val message: String? = null,
    val onDisplayFailure: () -> Unit = {},
)

@Composable
internal fun rememberWaifu2x(
    url: String,
    albumName: String,
    image: Image?,
    enabled: Boolean,
    maxOutputMegapixels: Int?,
): Waifu2xPreview {
    if (!enabled || url.isBlank()) return Waifu2xPreview()
    if (image == null) return Waifu2xPreview(message = "Ожидание исходной картинки")

    val context = LocalContext.current.applicationContext
    var file by remember(url, albumName, maxOutputMegapixels) { mutableStateOf<File?>(null) }
    var progress by remember(url, albumName, maxOutputMegapixels) { mutableIntStateOf(0) }
    var error by remember(url, albumName, maxOutputMegapixels) { mutableStateOf<String?>(null) }
    LaunchedEffect(url, albumName, context, image, maxOutputMegapixels) {
        try {
            file = LWaifu2x.enhance(context, resolveUrlImageSource(url, albumName), image, maxOutputMegapixels) {
                progress = it
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            error = failure.message ?: "Не удалось улучшить картинку"
        } catch (_: OutOfMemoryError) {
            error = "Не хватает памяти. Уменьшите лимит waifu2x в настройках L"
        } catch (failure: Exception) {
            Timber.w(failure, "L waifu2x failed")
            error = "Не удалось улучшить картинку"
        } catch (failure: LinkageError) {
            Timber.w(failure, "L waifu2x unavailable")
            error = "waifu2x недоступен на этом устройстве"
        }
    }

    return Waifu2xPreview(
        file = file,
        message = error ?: if (file == null) "waifu2x · $progress%" else null,
        onDisplayFailure = {
            file = null
            error = "Не удалось открыть улучшенную картинку"
        },
    )
}
