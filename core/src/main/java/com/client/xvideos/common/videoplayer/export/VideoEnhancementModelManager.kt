package com.client.xvideos.common.videoplayer.export

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext

internal data class NcnnModelFiles(
    val paramFile: File,
    val binFile: File,
)

/**
 * Проверяет наличие локальных весов для нейросетевых движков и скачивает их при необходимости.
 */
internal object VideoEnhancementModelManager {
    private const val NCNN_PARAM_URL =
        "https://raw.githubusercontent.com/upscayl/custom-models/main/models/realesr-animevideov3-x2.param"
    private const val NCNN_BIN_URL =
        "https://raw.githubusercontent.com/upscayl/custom-models/main/models/realesr-animevideov3-x2.bin"
    private const val LITERT_ARCHIVE_URL =
        "https://github.com/margaretmz/esrgan-e2e-tflite-tutorial/releases/download/v0.1.0/esrgan_int8.tar.gz"

    private const val TAR_BLOCK_SIZE = 512
    private const val DOWNLOAD_BUFFER_SIZE = 32 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    fun isModelReady(context: Context, engine: VideoExportEngine): Boolean = when (engine) {
        VideoExportEngine.HeavyGlsl -> true
        VideoExportEngine.NcnnVulkan -> ncnnModelFiles(context).let {
            it.paramFile.isFile && it.paramFile.length() > 0L && it.binFile.isFile && it.binFile.length() > 0L
        }
        VideoExportEngine.LiteRtInt8 -> liteRtModelFile(context).let {
            it.isFile && it.length() > 0L
        }
    }

    fun ncnnModelFiles(context: Context): NcnnModelFiles {
        val dir = File(context.filesDir, "enhancement_models/ncnn")
        return NcnnModelFiles(
            paramFile = File(dir, "realesr-animevideov3-x2.param"),
            binFile = File(dir, "realesr-animevideov3-x2.bin"),
        )
    }

    fun liteRtModelFile(context: Context): File =
        File(context.filesDir, "enhancement_models/litert/esrgan_int8.tflite")

    suspend fun ensureNcnnModel(
        context: Context,
        onProgress: (Int) -> Unit,
    ): NcnnModelFiles = withContext(Dispatchers.IO) {
        val files = ncnnModelFiles(context)
        files.paramFile.parentFile?.mkdirs()
        if (!files.paramFile.isFile || files.paramFile.length() == 0L) {
            downloadFile(NCNN_PARAM_URL, files.paramFile) { pct -> onProgress((pct * 0.05f).toInt()) }
        }
        if (!files.binFile.isFile || files.binFile.length() == 0L) {
            downloadFile(NCNN_BIN_URL, files.binFile) { pct -> onProgress(5 + (pct * 0.95f).toInt()) }
        }
        onProgress(100)
        files
    }

    suspend fun ensureLiteRtModel(
        context: Context,
        onProgress: (Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val target = liteRtModelFile(context)
        if (target.isFile && target.length() > 0L) {
            onProgress(100)
            return@withContext target
        }
        target.parentFile?.mkdirs()
        val archiveFile = File(target.parentFile, "esrgan_int8.tar.gz.tmp")
        try {
            downloadFile(LITERT_ARCHIVE_URL, archiveFile) { pct -> onProgress((pct * 0.85f).toInt()) }
            extractTfliteFromTarGz(archiveFile, target)
            onProgress(100)
        } finally {
            archiveFile.delete()
        }
        target
    }

    private suspend fun downloadFile(
        url: String,
        target: File,
        onProgress: (Int) -> Unit,
    ) {
        val tmp = File(target.parentFile, "${target.name}.download")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
        }
        try {
            connection.connect()
            val code = connection.responseCode
            check(code in 200..299) { "Ошибка загрузки модели: HTTP $code" }
            val total = connection.contentLengthLong
            var downloaded = 0L
            val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
            connection.inputStream.use { input ->
                FileOutputStream(tmp).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0L) {
                            onProgress(((downloaded * 100L) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "Не удалось сохранить модель: ${target.name}" }
        } finally {
            tmp.delete()
            connection.disconnect()
        }
    }

    private fun extractTfliteFromTarGz(archiveFile: File, target: File) {
        val tmpOut = File(target.parentFile, "${target.name}.tmp")
        try {
            GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { tarStream ->
                val header = ByteArray(TAR_BLOCK_SIZE)
                while (readFully(tarStream, header) == TAR_BLOCK_SIZE) {
                    if (header.all { it == 0.toByte() }) break
                    val name = extractTarString(header, 0, 100)
                    val sizeOctal = extractTarString(header, 124, 12)
                    val entrySize = sizeOctal.trim().toLongOrNull(8) ?: 0L
                    val typeFlag = header[156].toInt().toChar()
                    val isRegularFile = typeFlag == '0' || typeFlag == '\u0000'
                    val isTargetEntry = isRegularFile &&
                        name.endsWith(".tflite") &&
                        !name.substringAfterLast('/').startsWith("._")

                    if (isTargetEntry && entrySize > 0L) {
                        FileOutputStream(tmpOut).use { out ->
                            copyExactBytes(tarStream, out, entrySize)
                        }
                        if (target.exists()) target.delete()
                        check(tmpOut.renameTo(target)) { "Не удалось распаковать модель LiteRT" }
                        return
                    } else {
                        skipExactBytes(tarStream, entrySize)
                    }

                    val remainder = (entrySize % TAR_BLOCK_SIZE).toInt()
                    if (remainder > 0) {
                        skipExactBytes(tarStream, (TAR_BLOCK_SIZE - remainder).toLong())
                    }
                }
            }
            error("В архиве не найден .tflite файл")
        } finally {
            tmpOut.delete()
        }
    }

    private fun extractTarString(header: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = offset + length
        while (end < limit && header[end] != 0.toByte()) end++
        return String(header, offset, end - offset, Charsets.US_ASCII)
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun copyExactBytes(input: InputStream, output: FileOutputStream, totalBytes: Long) {
        val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
        var remaining = totalBytes
        while (remaining > 0L) {
            val toRead = minOf(remaining, buffer.size.toLong()).toInt()
            val read = input.read(buffer, 0, toRead)
            check(read > 0) { "Неожиданный конец архива модели" }
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun skipExactBytes(input: InputStream, totalBytes: Long) {
        var remaining = totalBytes
        val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
        while (remaining > 0L) {
            val toRead = minOf(remaining, buffer.size.toLong()).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            remaining -= read
        }
    }
}
