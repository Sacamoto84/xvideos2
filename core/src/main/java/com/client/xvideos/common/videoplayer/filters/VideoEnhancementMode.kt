package com.client.xvideos.common.videoplayer.filters

/**
 * Экспериментальные режимы real-time улучшения качества видео в Media3 GlEffect.
 */
enum class VideoEnhancementMode(
    val title: String,
    val usesSharpness: Boolean = true,
) {
    Standard("Выкл"),
    DeblockDebandCas("Связка CAS"),
    Anime4kRestore("Anime4K CNN", usesSharpness = false),
    HeavyGlsl("Тяжёлый GLSL"),
    TemporalCas("Temporal+CAS"),
    ClarityCas("Clarity+CAS"),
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
