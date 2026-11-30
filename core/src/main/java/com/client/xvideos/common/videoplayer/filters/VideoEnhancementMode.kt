package com.client.xvideos.common.videoplayer.filters

/**
 * Экспериментальные режимы real-time улучшения качества видео в Media3 GlEffect.
 */
enum class VideoEnhancementMode(val title: String) {
    Standard("Выкл"),
    DeblockDebandCas("Связка CAS"),
    CnnRestore("CNN 1x"),
    Anime4kRestore("Anime4K CNN"),
    ClarityCas("Clarity+CAS"),
    TemporalCas("Temporal+CAS"),
    ;

    fun next(): VideoEnhancementMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromName(name: String?): VideoEnhancementMode =
            entries.firstOrNull { it.name == name } ?: Standard
    }
}
