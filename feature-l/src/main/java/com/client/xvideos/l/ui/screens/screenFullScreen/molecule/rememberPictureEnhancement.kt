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
    val appliedSettings: LPictureEnhancementSettings? = null,
    val processing: Boolean = false,
    val message: String? = null,
    val onDisplayFailure: () -> Unit = {},
)

private data class RenderedEnhancement(val settings: LPictureEnhancementSettings, val bitmap: Bitmap)

@Composable
internal fun rememberPictureEnhancement(
    image: Image?,
    enabled: Boolean,
    settings: LPictureEnhancementSettings,
): PictureEnhancementPreview {
    val context = LocalContext.current.applicationContext
    val mode = settings.mode
    val options = settings.options
    var rendered by remember(image) { mutableStateOf<RenderedEnhancement?>(null) }
    val ready = rendered?.settings?.let { it.mode == mode && it.options == options } == true
    var error by remember(image, mode, options) { mutableStateOf<String?>(null) }
    LaunchedEffect(context, image, mode, options, enabled) {
        if (!enabled || image == null || ready) return@LaunchedEffect
        error = null
        try {
            val renderSettings = settings.copy(paused = false)
            rendered = RenderedEnhancement(renderSettings, LImageEnhancement.render(context, image, renderSettings))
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

    if (!enabled) return PictureEnhancementPreview()
    if (image == null) return PictureEnhancementPreview(processing = true, message = "Ожидание исходной картинки")

    val bitmap = if (error == null) rendered?.bitmap else null
    return PictureEnhancementPreview(
        bitmap = bitmap,
        appliedSettings = rendered?.settings.takeIf { bitmap != null },
        processing = !ready && error == null,
        message = error ?: if (!ready) "Обработка · ${settings.mode.label}" else null,
        onDisplayFailure = {
            if (bitmap != null && rendered?.bitmap === bitmap) {
                rendered = null
                if (ready) error = "Не удалось показать улучшенную картинку"
            }
        },
    )
}
