package com.client.xvideos.r.common.export

import com.client.xvideos.common.AppPath
import java.io.File

internal const val RED_EXPORT_DIRECTORY = ".rife120"

internal class RedExportFiles(
    root: File,
    userName: String,
    id: String,
    model: RifeExportModel = RifeExportModel.V425,
) {
    init {
        require(isPathSegment(userName) && isPathSegment(id)) { "Недопустимое имя файла" }
    }

    private val folder = File(File(root, RED_EXPORT_DIRECTORY), userName)
    val source = File(File(root, userName), "$id.mp4")
    val sourceInfo = File(source.parentFile, "$id.info")
    private val outputName = id + model.fileSuffix
    val output = File(folder, "$outputName.mp4")
    // Keep the metadata filename for copies made before the model selector.
    val outputInfo = File(folder, if (model == RifeExportModel.V425) "$id.info" else "$outputName.info")
    val temporary = File(folder, "$outputName.partial")

    constructor(userName: String, id: String, model: RifeExportModel) :
        this(File(AppPath.r_cache_download), userName, id, model)
}

private fun isPathSegment(text: String): Boolean =
    text.isNotEmpty() && text != "." && text != ".." && text != RED_EXPORT_DIRECTORY &&
        text.none { it == '/' || it == '\\' || it == '\u0000' }
