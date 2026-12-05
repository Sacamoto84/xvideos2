package com.client.xvideos.l.ui.screens.screenFullScreen.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LPictureEnhancementSettingsTest {
    @Test
    fun removedModeFallsBackWithoutResettingOtherSettings() {
        for (mode in listOf("HdrNet", "CsrNet", "LocalLaplacian")) {
            val settings = LPictureEnhancementSettings.decode(
                """{"mode":"$mode","laplacian":{"strength":22,"detail":35},"clahe":{"strength":43}}""",
            )
            assertEquals(LPictureEnhancementMode.Off, settings.mode)
            assertEquals(43, settings.clahe.strength)
        }
    }
}
