package com.client.xvideos.common.imageenhancement

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ImageEnhancementEntryPoint {
    fun imageEnhancement(): ImageEnhancement
    fun waifu2x(): Waifu2x
}
