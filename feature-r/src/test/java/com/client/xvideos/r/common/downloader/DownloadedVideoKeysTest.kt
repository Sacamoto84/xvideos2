package com.client.xvideos.r.common.downloader

import com.client.xvideos.r.common.export.RedExportFiles
import com.client.xvideos.r.common.export.RedExportModel
import com.client.xvideos.r.model.GifsInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadedVideoKeysTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun `ключ собирается из креатора и id`() {
        assertEquals("Creator/AbcDef", downloadedVideoKey("Creator", "AbcDef"))
    }

    @Test
    fun `ключи файлов берут креатора из имени папки`() {
        assertEquals("Creator/AbcDef", downloadedVideoKey(File("Creator/AbcDef.mp4")))
        assertEquals("Other/Xyz", downloadedVideoKey(File("Other/Xyz.mp4")))
    }

    @Test
    fun `файл без родительской папки не роняет разбор`() {
        assertEquals("/AbcDef", downloadedVideoKey(File("AbcDef.mp4")))
    }

    @Test
    fun `размеры готовы только для непустых видео и учитывают автора`() {
        val creator = tempDir.newFolder("Creator")
        val other = tempDir.newFolder("Other")
        File(creator, "abc.mp4").writeBytes(ByteArray(20))
        File(other, "abc.mp4").writeBytes(ByteArray(30))
        File(creator, "pending.mp4").createNewFile()
        val info = File(creator, "pending.info").apply { writeText("""{"userName":"Creator","id":"pending"}""") }
        File(creator, "pending.mp4.temp").writeBytes(ByteArray(40))
        File(creator, "pending.jpg").writeBytes(ByteArray(15))

        val scan = readRedDownloads(tempDir.root)

        assertEquals(mapOf("Creator/abc" to 20L, "Other/abc" to 30L), scan.videoSizes)
        assertEquals(scan.videoSizes.keys, scan.videoKeys)
        assertEquals("pending", scan.list.single().id)
        assertEquals(105L + info.length(), scan.totalBytes)
    }

    @Test
    fun `пустой каталог возвращает пустое множество ключей`() {
        val scan = readRedDownloads(tempDir.root)
        assertTrue(scan.videoKeys.isEmpty())
        assertEquals(0L, scan.totalBytes)
    }

    @Test
    fun `готовая копия 120 fps остаётся доступной после удаления оригинала`() {
        val files = RedExportFiles(tempDir.root, "author", "abc")
        files.source.parentFile!!.mkdirs()
        files.output.parentFile!!.mkdirs()
        files.source.writeBytes(ByteArray(20))
        files.sourceInfo.writeText("""{"userName":"author","id":"abc"}""")
        files.sourceInfo.copyTo(files.outputInfo)
        files.output.writeBytes(ByteArray(50))
        files.temporary.writeBytes(ByteArray(80))

        val withOriginal = readRedDownloads(tempDir.root)
        assertEquals(listOf("abc"), withOriginal.list.map { it.id })
        assertTrue(withOriginal.showsOriginal(withOriginal.list.single()))
        assertEquals(mapOf("author/abc" to 20L), withOriginal.videoSizes)
        assertEquals(mapOf("author/abc" to mapOf(RedExportModel.V425 to 50L)), withOriginal.exportSizes)
        assertEquals(70L + files.sourceInfo.length() + files.outputInfo.length(), withOriginal.totalBytes)

        files.source.delete()
        files.sourceInfo.delete()
        val copyOnly = readRedDownloads(tempDir.root)
        assertEquals(listOf("abc"), copyOnly.list.map { it.id })
        assertTrue(copyOnly.videoKeys.isEmpty())
        assertFalse(copyOnly.showsOriginal(copyOnly.list.single()))
        assertEquals(mapOf(RedExportModel.V425 to 50L), copyOnly.exportsFor(copyOnly.list.single()))
        assertEquals(listOf("author/abc/V425"), copyOnly.downloadRows(DownloadSort.DATE).map(RedDownloadRow::key))
    }

    @Test
    fun `просмотр загрузок использует тот же порядок оригиналов и копий что и список`() {
        val first = GifsInfo(userName = "author", id = "first")
        val second = GifsInfo(userName = "author", id = "second")
        val scan = RedDownloadsScan(
            list = listOf(second, first),
            videoSizes = mapOf("author/first" to 20L, "author/second" to 10L),
            totalBytes = 100L,
            exportSizes = mapOf("author/first" to mapOf(RedExportModel.ANVIL to 70L)),
        )

        assertEquals(
            listOf("author/second", "author/first", "author/first/ANVIL"),
            scan.downloadRows(DownloadSort.DATE).map(RedDownloadRow::key),
        )
    }

    @Test
    fun `копии разных моделей учитываются и удаляются отдельно`() {
        val original = RedExportFiles(tempDir.root, "author", "abc")
        val lite = RedExportFiles(tempDir.root, "author", "abc", RedExportModel.V425_LITE)
        val newer = RedExportFiles(tempDir.root, "author", "abc", RedExportModel.V426)
        val fast = RedExportFiles(tempDir.root, "author", "abc", RedExportModel.SMOOTH_MOTION)
        val anvil = RedExportFiles(tempDir.root, "author", "abc", RedExportModel.ANVIL)
        val lite512 = RedExportFiles(tempDir.root, "author", "abc", RedExportModel.V425_LITE_512)
        val openSvpFlow = RedExportFiles(tempDir.root, "author", "abc", RedExportModel.OPEN_SVPFLOW)
        original.output.parentFile!!.mkdirs()
        listOf(original, lite, newer, fast, anvil, lite512, openSvpFlow).forEachIndexed { index, files ->
            files.output.writeBytes(ByteArray(index + 1))
            files.outputInfo.writeText("""{"userName":"author","id":"abc"}""")
        }

        val all = readRedDownloads(tempDir.root)
        assertEquals(listOf("abc"), all.list.map { it.id })
        assertTrue(listOf(RedExportModel.V425, RedExportModel.V425_LITE, RedExportModel.V426, RedExportModel.V425_LITE_512)
            .none { it.canGenerate })
        assertEquals(
            mapOf(
                RedExportModel.V425 to 1L,
                RedExportModel.V425_LITE to 2L,
                RedExportModel.V426 to 3L,
                RedExportModel.SMOOTH_MOTION to 4L,
                RedExportModel.ANVIL to 5L,
                RedExportModel.V425_LITE_512 to 6L,
                RedExportModel.OPEN_SVPFLOW to 7L,
            ),
            all.exportsFor(all.list.single()),
        )
        original.output.delete()
        original.outputInfo.delete()
        val remaining = readRedDownloads(tempDir.root)
        assertEquals(
            mapOf(
                RedExportModel.V425_LITE to 2L,
                RedExportModel.V426 to 3L,
                RedExportModel.SMOOTH_MOTION to 4L,
                RedExportModel.ANVIL to 5L,
                RedExportModel.V425_LITE_512 to 6L,
                RedExportModel.OPEN_SVPFLOW to 7L,
            ),
            remaining.exportsFor(remaining.list.single()),
        )
    }

    @Test
    fun `файлы ролика для удаления включают остатки оборванной загрузки`() {
        val userDir = File("downloads", "author")

        val names = downloadedItemFiles(userDir, "abc").map { it.name }.sorted()

        assertEquals(listOf("abc.info", "abc.jpg", "abc.jpg.temp", "abc.mp4", "abc.mp4.temp"), names)
    }
}
