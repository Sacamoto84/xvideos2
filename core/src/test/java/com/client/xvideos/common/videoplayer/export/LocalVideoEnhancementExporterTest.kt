package com.client.xvideos.common.videoplayer.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalVideoEnhancementExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `buildOutputFile добавляет суффикс _enhanced и не перезаписывает существующий файл`() {
        val dir = tempFolder.newFolder("videos")
        val source = File(dir, "sample.mp4").apply { writeText("video") }

        val engine = VideoExportEngine.HeavyGlsl
        val first = LocalVideoEnhancementExporter.buildOutputFile(source, engine)
        assertEquals(File(dir, "sample${engine.fileSuffix}.mp4"), first)

        first.writeText("enhanced")
        val second = LocalVideoEnhancementExporter.buildOutputFile(source, engine)
        assertEquals(File(dir, "sample${engine.fileSuffix}_1.mp4"), second)
    }

    @Test
    fun `resolveLocalFile отклоняет сетевые ссылки и несуществующие файлы`() {
        assertNull(LocalVideoEnhancementExporter.resolveLocalFile("https://example.com/video.mp4"))
        assertNull(LocalVideoEnhancementExporter.resolveLocalFile(""))
        assertNull(LocalVideoEnhancementExporter.resolveLocalFile(File(tempFolder.root, "missing.mp4").absolutePath))

        val local = tempFolder.newFile("clip.mp4")
        assertEquals(local, LocalVideoEnhancementExporter.resolveLocalFile(local.absolutePath))
    }
}
