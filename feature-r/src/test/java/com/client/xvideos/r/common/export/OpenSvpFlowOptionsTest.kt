package com.client.xvideos.r.common.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenSvpFlowOptionsTest {
    @Test
    fun `пресет сохраняет вычислитель и распознается после восстановления`() {
        val options = OpenSvpFlowPreset.QUALITY.forBackend(gpu = true)
        val restored = OpenSvpFlowOptions.decode(options.encode())
        assertEquals(options, restored)
        assertEquals(OpenSvpFlowPreset.QUALITY, OpenSvpFlowPreset.fromOptions(restored))
        assertNull(OpenSvpFlowPreset.fromOptions(restored.copy(blockSize = 32)))
        assertEquals(OpenSvpFlowOptions.defaultProfile, OpenSvpFlowOptions.decode("{"))
    }

    @Test
    fun `новые копии создают только SmoothMotion и OpenSVPFlow`() {
        assertEquals(
            listOf(RedExportModel.SMOOTH_MOTION, RedExportModel.OPEN_SVPFLOW),
            RedExportModel.entries.filter { it.canGenerate },
        )
    }
}
