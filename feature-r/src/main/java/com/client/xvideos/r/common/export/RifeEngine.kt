package com.client.xvideos.r.common.export

import android.content.Context
import androidx.annotation.Keep
import java.io.File
import java.nio.ByteBuffer

@Keep
internal object RifeEngine {
    private var libraryLoaded = false

    @Synchronized
    fun prepare(context: Context, model: RifeExportModel) {
        if (!libraryLoaded) {
            System.loadLibrary("rife_android")
            libraryLoaded = true
        }
        val directory = File(context.cacheDir, "rife-models/7db9c18/${model.assetDirectory}")
        directory.mkdirs()
        copyAsset(context, directory, model, "flownet.param")
        copyAsset(context, directory, model, "flownet.bin")
        check(load(directory.absolutePath, model.padding)) { "Не удалось запустить ${model.label} на Vulkan" }
    }

    private fun copyAsset(context: Context, directory: File, model: RifeExportModel, name: String) {
        val file = File(directory, name)
        if (file.length() > 0L) return
        val temporary = File(directory, "$name.tmp")
        try {
            context.assets.open("${model.assetDirectory}/$name").use { input ->
                temporary.outputStream().use { input.copyTo(it) }
            }
            check(temporary.length() > 0L && temporary.renameTo(file))
        } finally {
            temporary.delete()
        }
    }

    private external fun load(modelDirectory: String, padding: Int): Boolean
    private external fun unload()

    @Synchronized
    fun release() {
        if (libraryLoaded) unload()
    }

    /** Returns 1 for a generated image, 0 for a cut or identical inputs, and a negative value on failure. */
    external fun interpolate(
        previous: ByteBuffer,
        current: ByteBuffer,
        generated: ByteBuffer,
        width: Int,
        height: Int,
        fraction: Float,
        newPair: Boolean,
    ): Int
}
