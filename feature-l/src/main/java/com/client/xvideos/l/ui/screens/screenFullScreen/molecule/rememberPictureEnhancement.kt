package com.client.xvideos.l.ui.screens.screenFullScreen.molecule

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.Image
import com.client.xvideos.l.ui.screens.screenFullScreen.model.LImageEnhancement
import com.client.xvideos.l.ui.screens.screenFullScreen.model.LPictureEnhancementSettings
import kotlinx.coroutines.CancellationException
import timber.log.Timber

internal data class PictureEnhancementPreview(
    val bitmap: Bitmap? = null,
    val message: String? = null,
    val onDisplayFailure: () -> Unit = {},
)

@Composable
internal fun rememberPictureEnhancement(
    image: Image?,
    enabled: Boolean,
    settings: LPictureEnhancementSettings,
): PictureEnhancementPreview {
    if (!enabled) return PictureEnhancementPreview()
    if (image == null) return PictureEnhancementPreview(message = "Ожидание исходной картинки")

    val context = LocalContext.current.applicationContext
    var bitmap by remember(image, settings) { mutableStateOf<Bitmap?>(null) }
    var error by remember(image, settings) { mutableStateOf<String?>(null) }
    LaunchedEffect(context, image, settings) {
        try {
            bitmap = LImageEnhancement.render(context, image, settings)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: OutOfMemoryError) {
            error = "Не хватает памяти для автоулучшения"
        } catch (failure: Exception) {
            Timber.w(failure, "L image enhancement failed")
            error = "Не удалось улучшить картинку"
        } catch (failure: LinkageError) {
            Timber.w(failure, "L image enhancement unavailable")
            error = "Автоулучшение недоступно"
        }
    }

    return PictureEnhancementPreview(
        bitmap = bitmap,
        message = error ?: if (bitmap == null) "Обработка · ${settings.mode.label}" else null,
        onDisplayFailure = {
            bitmap = null
            error = "Не удалось показать улучшенную картинку"
        },
    )
}
