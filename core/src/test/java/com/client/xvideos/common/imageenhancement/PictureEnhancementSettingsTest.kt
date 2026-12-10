package com.client.xvideos.common.imageenhancement

import org.junit.Assert.assertEquals
import org.junit.Test

class PictureEnhancementSettingsTest {
    @Test
    fun removedModeFallsBackWithoutResettingOtherSettings() {
        for (mode in listOf("HdrNet", "CsrNet", "LocalLaplacian")) {
            val settings = PictureEnhancementSettings.decode(
                """{"mode":"$mode","laplacian":{"strength":22,"detail":35},"clahe":{"strength":43}}""",
            )
            assertEquals(PictureEnhancementMode.Off, settings.mode)
            assertEquals(43, settings.clahe.strength)
        }
    }
}
