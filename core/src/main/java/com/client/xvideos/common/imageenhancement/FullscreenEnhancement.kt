package com.client.xvideos.common.imageenhancement

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@Stable
class FullscreenEnhancement internal constructor(internal val pictureKey: Any?) {
    internal var settings by mutableStateOf(PictureEnhancementSettings())
    var showDetails by mutableStateOf(false)
        internal set
    internal var waifu2xEnabled by mutableStateOf(false)
    internal var waifu2xNoise by mutableStateOf(Waifu2xNoiseLevel.Level1)
    internal var waifu2xLimit by mutableStateOf<Int?>(null)
}
