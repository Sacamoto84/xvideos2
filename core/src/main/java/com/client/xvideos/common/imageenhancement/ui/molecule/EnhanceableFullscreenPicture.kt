package com.client.xvideos.common.imageenhancement.ui.molecule

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.client.xvideos.common.imageenhancement.PictureEnhancementSettings
import com.client.xvideos.common.imageenhancement.Waifu2xNoiseLevel
import com.client.xvideos.common.imageenhancement.rememberFullscreenEnhancement
import com.client.xvideos.common.imageenhancement.rememberPictureEnhancement
import com.client.xvideos.common.imageenhancement.rememberWaifu2x

private data class DisplayedFrame(val bitmap: Bitmap, val details: String)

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
    val waifu2xEnabled = enhancement.waifu2xEnabled
    val waifu2xLimit = enhancement.waifu2xLimit
    val waifu2xNoiseLevel = enhancement.waifu2xNoise
    val enhancementSettings = enhancement.settings
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        var imageUrlIndex by remember(imageUrls) { mutableIntStateOf(0) }
        val imageUrl = imageUrls.getOrNull(imageUrlIndex).orEmpty()
        var originalImage by remember(imageUrl) { mutableStateOf<Image?>(null) }
        var originalLoadFailed by remember(imageUrl) { mutableStateOf(false) }
        var displayedFrame by remember(imageUrl) { mutableStateOf<DisplayedFrame?>(null) }
        var displayedDetails by remember(imageUrl) { mutableStateOf<String?>(null) }
        val canEnhance = isSettledPage && allowEnhancement && !isAnimated && imageUrl.isNotBlank()
        val autoEnhancementEnabled = canEnhance && enhancementSettings.enabled
        val waifu2x = rememberWaifu2x(
            imageUrl, albumName, originalImage,
            enabled = waifu2xEnabled && canEnhance,
            maxOutputMegapixels = waifu2xLimit,
            noiseLevel = waifu2xNoiseLevel,
        )
        val waifu2xBitmap = waifu2x.bitmap
        // Wait for waifu2x so auto-enhancement analyzes only the image it will actually enhance.
        val autoEnhancementInput = if (waifu2x.processing || waifu2xBitmap != null) {
            remember(waifu2xBitmap) { waifu2xBitmap?.asImage() }
        } else {
            originalImage
        }
        val autoEnhancement = rememberPictureEnhancement(
            autoEnhancementInput, autoEnhancementEnabled, enhancementSettings,
        )
        val displayedEnhancement = autoEnhancement.bitmap
        val replacement = displayedEnhancement ?: waifu2xBitmap.takeUnless { autoEnhancement.processing }
        val pending = waifu2x.processing || autoEnhancement.processing
        val appliedSettings = autoEnhancement.appliedSettings
        val appliedWaifu2xNoise = waifu2xNoiseLevel.takeIf { waifu2xBitmap != null }
        val replacementFrame = remember(replacement, appliedSettings, appliedWaifu2xNoise, waifu2xLimit) {
            replacement?.let { DisplayedFrame(it, appliedEnhancementDetails(appliedSettings, appliedWaifu2xNoise, waifu2xLimit)) }
        }
        val frame = replacementFrame ?: displayedFrame.takeIf { pending }

        if (imageUrl.isNotBlank()) {
            UrlImage(
                rotate = rotate,
                colorFilter = if (isAnimated) null else colorFilter,
                contentScale = ContentScale.Fit,
                url = imageUrl,
                imageOverride = frame?.bitmap,
                keepPreviousImageWhileLoading = !isAnimated,
                modifier = Modifier.fillMaxSize().then(imageModifier),
                onImageLoaded = if (isAnimated || !allowEnhancement) null else { loaded ->
                    displayedFrame = frame
                    displayedDetails = frame?.details ?: appliedEnhancementDetails(null, null, null)
                    if (frame == null && originalImage == null) originalImage = loaded
                },
                onFailure = {
                    if (frame != null && frame.bitmap === displayedEnhancement) {
                        autoEnhancement.onDisplayFailure()
                    } else if (frame != null && frame.bitmap === waifu2xBitmap) {
                        waifu2x.onDisplayFailure()
                    } else if (frame != null) {
                        displayedFrame = null
                    } else if (imageUrlIndex < imageUrls.lastIndex) {
                        imageUrlIndex += 1
                        timber.log.Timber.w("Fullscreen image fallback ${imageUrlIndex}/${imageUrls.lastIndex}")
                    } else {
                        originalLoadFailed = true
                    }
                },
                albumName = albumName,
                autoPlay = autoPlay,
                isAnimated = isAnimated,
                isFullScreen = true,
            )
            val enhancementMessage = when {
                originalLoadFailed && (waifu2xEnabled && canEnhance || autoEnhancementEnabled) ->
                    "Исходная картинка не загрузилась"
                else -> waifu2x.message ?: autoEnhancement.message
            }
            val details = displayedDetails.takeIf { allowEnhancement && enhancement.showDetails && isSettledPage }
            if (details != null) {
                Surface(
                    modifier = Modifier.align(Alignment.BottomStart)
                        .windowInsetsPadding(
                            WindowInsets.displayCutout.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom),
                        )
                        .padding(start = 8.dp, end = 8.dp, bottom = thumbnailOverlap + 8.dp),
                    shape = MaterialTheme.shapes.small,
                    color = Color.Black.copy(alpha = 0.72f),
                    contentColor = Color.White,
                ) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        enhancementMessage?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                        Text(details, style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else if (enhancementMessage != null) {
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(enhancementMessage, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text("Нет ссылки на изображение", color = Color.Gray)
            }
        }
    }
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
    if (isEmpty()) append("Без автоулучшения")
}
