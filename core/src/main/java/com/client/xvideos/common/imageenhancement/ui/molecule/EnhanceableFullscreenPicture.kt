package com.client.xvideos.common.imageenhancement.ui.molecule

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.Image
import coil3.asImage
import com.client.xvideos.common.coil.UrlImage
import com.client.xvideos.common.imageenhancement.FullscreenEnhancement
import com.client.xvideos.common.imageenhancement.PictureEnhancementMode
import com.client.xvideos.common.imageenhancement.PictureEnhancementPreview
import com.client.xvideos.common.imageenhancement.PictureEnhancementSettings
import com.client.xvideos.common.imageenhancement.Waifu2xNoiseLevel
import com.client.xvideos.common.imageenhancement.Waifu2xPreview
import com.client.xvideos.common.imageenhancement.rememberFullscreenEnhancement
import com.client.xvideos.common.imageenhancement.rememberPictureEnhancement
import com.client.xvideos.common.imageenhancement.rememberWaifu2x
import timber.log.Timber

private const val originalPictureDetails = "Без автоулучшения"

private data class DisplayedFrame(val bitmap: Bitmap, val details: String)

private class FullscreenPictureDisplay {
    var originalImage by mutableStateOf<Image?>(null)
        private set
    var originalLoadFailed by mutableStateOf(false)
    var displayedFrame by mutableStateOf<DisplayedFrame?>(null)
        private set
    var displayedDetails by mutableStateOf<String?>(null)
        private set

    fun onImageLoaded(frame: DisplayedFrame?, image: Image) {
        displayedFrame = frame
        displayedDetails = frame?.details ?: originalPictureDetails
        if (frame == null && originalImage == null) originalImage = image
    }

    fun recoverEnhancedFrame(
        frame: DisplayedFrame?,
        autoEnhancement: PictureEnhancementPreview,
        waifu2x: Waifu2xPreview,
    ): Boolean {
        val bitmap = frame?.bitmap ?: return false
        when {
            bitmap === autoEnhancement.bitmap -> autoEnhancement.onDisplayFailure()
            bitmap === waifu2x.bitmap -> waifu2x.onDisplayFailure()
            else -> displayedFrame = null
        }
        return true
    }
}

@Preview(widthDp = 240, heightDp = 320)
@Composable
private fun EnhanceableFullscreenPicturePreview() {
    EnhanceableFullscreenPicture(
        imageUrls = listOf(""),
        enhancement = rememberFullscreenEnhancement(pictureKey = null),
        isSettledPage = true,
    )
}

/** A picture shared by the L album, the N reader and the N saved-picture viewer. */
@Composable
fun EnhanceableFullscreenPicture(
    imageUrls: List<String>,
    enhancement: FullscreenEnhancement,
    isSettledPage: Boolean,
    imageModifier: Modifier = Modifier,
    albumName: String = "",
    rotate: Boolean = false,
    autoPlay: Boolean = false,
    isAnimated: Boolean = false,
    allowEnhancement: Boolean = true,
    colorFilter: ColorFilter? = null,
    thumbnailOverlap: Dp = 0.dp,
) {
    val waifu2xLimit = enhancement.waifu2xLimit
    val waifu2xNoiseLevel = enhancement.waifu2xNoise
    val enhancementSettings = enhancement.settings
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        var imageUrlIndex by remember(imageUrls) { mutableIntStateOf(0) }
        val imageUrl = imageUrls.getOrNull(imageUrlIndex).orEmpty()
        if (imageUrl.isBlank()) {
            Text("Нет ссылки на изображение", color = Color.Gray)
            return@Box
        }

        val display = remember(imageUrl) { FullscreenPictureDisplay() }
        val supportsEnhancement = allowEnhancement && !isAnimated
        val canEnhance = isSettledPage && supportsEnhancement
        val waifu2xEnabled = canEnhance && enhancement.waifu2xEnabled
        val autoEnhancementEnabled = canEnhance && enhancementSettings.enabled
        val waifu2x = rememberWaifu2x(
            imageUrl, albumName, display.originalImage,
            enabled = waifu2xEnabled,
            maxOutputMegapixels = waifu2xLimit,
            noiseLevel = waifu2xNoiseLevel,
        )
        val waifu2xBitmap = waifu2x.bitmap
        // Wait for waifu2x so auto-enhancement analyzes only the image it will actually enhance.
        val autoEnhancementInput = if (waifu2x.processing || waifu2xBitmap != null) {
            remember(waifu2xBitmap) { waifu2xBitmap?.asImage() }
        } else {
            display.originalImage
        }
        val autoEnhancement = rememberPictureEnhancement(
            autoEnhancementInput, autoEnhancementEnabled, enhancementSettings,
        )
        val replacement = autoEnhancement.bitmap ?: waifu2xBitmap.takeUnless { autoEnhancement.processing }
        val pending = waifu2x.processing || autoEnhancement.processing
        val appliedSettings = autoEnhancement.appliedSettings
        val appliedWaifu2xNoise = waifu2xNoiseLevel.takeIf { waifu2xBitmap != null }
        val replacementFrame = remember(replacement, appliedSettings, appliedWaifu2xNoise, waifu2xLimit) {
            replacement?.let { DisplayedFrame(it, appliedEnhancementDetails(appliedSettings, appliedWaifu2xNoise, waifu2xLimit)) }
        }
        val frame = replacementFrame ?: display.displayedFrame.takeIf { pending }

        UrlImage(
            rotate = rotate,
            colorFilter = if (isAnimated) null else colorFilter,
            contentScale = ContentScale.Fit,
            url = imageUrl,
            imageOverride = frame?.bitmap,
            keepPreviousImageWhileLoading = !isAnimated,
            modifier = Modifier.fillMaxSize().then(imageModifier),
            onImageLoaded = if (supportsEnhancement) { image -> display.onImageLoaded(frame, image) } else null,
            onFailure = {
                if (!display.recoverEnhancedFrame(frame, autoEnhancement, waifu2x)) {
                    if (imageUrlIndex < imageUrls.lastIndex) {
                        imageUrlIndex += 1
                        Timber.w("Fullscreen image fallback $imageUrlIndex/${imageUrls.lastIndex}")
                    } else {
                        display.originalLoadFailed = true
                    }
                }
            },
            albumName = albumName,
            autoPlay = autoPlay,
            isAnimated = isAnimated,
            isFullScreen = true,
        )
        val message = enhancementMessage(
            display.originalLoadFailed, waifu2xEnabled || autoEnhancementEnabled, waifu2x, autoEnhancement,
        )
        val showDetails = allowEnhancement && enhancement.showDetails && isSettledPage
        PictureEnhancementStatus(display.displayedDetails.takeIf { showDetails }, message, thumbnailOverlap)
    }
}

private fun enhancementMessage(
    originalLoadFailed: Boolean,
    enhancementEnabled: Boolean,
    waifu2x: Waifu2xPreview,
    autoEnhancement: PictureEnhancementPreview,
): String? = if (originalLoadFailed && enhancementEnabled) {
    "Исходная картинка не загрузилась"
} else {
    waifu2x.message ?: autoEnhancement.message
}

private fun appliedEnhancementDetails(
    settings: PictureEnhancementSettings?,
    waifu2xNoiseLevel: Waifu2xNoiseLevel?,
    waifu2xLimit: Int?,
): String = buildString {
    if (settings != null) {
        val options = settings.options
        append(settings.mode.label)
        append(" · сила ${options.strength}% · защита ч/б ")
        append(if (options.protectTones) "вкл." else "выкл.")
        when (settings.mode) {
            PictureEnhancementMode.Clahe ->
                append("\nЛокальный контраст ${options.clip}% · насыщенность ${options.vibrance}%")
            PictureEnhancementMode.GuidedTone ->
                append("\nТени ${options.shadows}% · света ${options.highlights}%")
            else -> Unit
        }
    }
    if (waifu2xNoiseLevel != null) {
        if (isNotEmpty()) append('\n')
        append("waifu2x 2× · ${waifu2xNoiseLevel.label}")
        if (waifu2xLimit != null) append(" · до $waifu2xLimit Мп")
    }
    if (isEmpty()) append(originalPictureDetails)
}
