package com.client.xvideos.common.imageenhancement

import android.graphics.Bitmap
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
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.io.IOException

@Composable
internal fun rememberWaifu2x(
    url: String,
    albumName: String,
    image: Image?,
    enabled: Boolean,
    maxOutputMegapixels: Int?,
    noiseLevel: Waifu2xNoiseLevel,
): Waifu2xPreview {
    if (!enabled || url.isBlank()) return Waifu2xPreview()
    if (image == null) return Waifu2xPreview(processing = true, message = "Ожидание исходной картинки")

    val context = LocalContext.current.applicationContext
    var bitmap by remember(url, albumName, image, maxOutputMegapixels, noiseLevel) { mutableStateOf<Bitmap?>(null) }
    var progress by remember(url, albumName, image, maxOutputMegapixels, noiseLevel) { mutableIntStateOf(0) }
    var error by remember(url, albumName, image, maxOutputMegapixels, noiseLevel) { mutableStateOf<String?>(null) }
    LaunchedEffect(url, albumName, context, image, maxOutputMegapixels, noiseLevel) {
        try {
            val engine = EntryPointAccessors.fromApplication(context, ImageEnhancementEntryPoint::class.java).waifu2x()
            bitmap = engine.enhance(context, resolveUrlImageSource(url, albumName), image, maxOutputMegapixels, noiseLevel) {
                progress = it
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            error = failure.message ?: "Не удалось улучшить картинку"
        } catch (_: OutOfMemoryError) {
            error = "Не хватает памяти. Уменьшите лимит waifu2x в настройках L"
        } catch (failure: Exception) {
            Timber.w(failure, "waifu2x failed")
            error = "Не удалось улучшить картинку"
        } catch (failure: LinkageError) {
            Timber.w(failure, "waifu2x unavailable")
            error = "waifu2x недоступен на этом устройстве"
        }
    }

    return Waifu2xPreview(
        bitmap = bitmap,
        processing = bitmap == null && error == null,
        message = error ?: if (bitmap == null) "waifu2x · $progress%" else null,
        onDisplayFailure = {
            bitmap = null
            error = "Не удалось открыть улучшенную картинку"
        },
    )
}
