package com.client.xvideos.r.common.export

import android.app.ActivityManager
import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class OpenSvpFlowOptions(
    val gpu: Boolean = false,
    val fast: Int = 0,
    val halfAnalysis: Boolean = true,
    val blockSize: Int = 16,
    val overlap: Int = 2,
    val pel: Int = 1,
    val exact: Boolean = true,
    val sceneBlend: Boolean = true,
    val processingPercent: Int = 100,
) {
    fun encode(): String = Json.encodeToString(serializer(), this)

    companion object {
        val defaultProfile = OpenSvpFlowOptions(fast = 1)

        fun decode(value: String): OpenSvpFlowOptions = if (value.isEmpty()) {
            defaultProfile
        } else {
            try {
                Json.decodeFromString(serializer(), value)
            } catch (_: SerializationException) {
                defaultProfile
            }
        }

        fun gpuAvailable(): Boolean = OpenSvpFlow.isSupported() && OpenSvpFlow.canUseGpu()

        fun isSupported(context: Context): Boolean = OpenSvpFlow.isSupported() &&
            (context.getSystemService(ActivityManager::class.java)?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x30000
    }
}

enum class OpenSvpFlowPreset(val label: String, private val options: OpenSvpFlowOptions) {
    FAST("Быстрый", OpenSvpFlowOptions(fast = 3, overlap = 1, exact = false, processingPercent = 50)),
    BALANCED("Баланс", OpenSvpFlowOptions.defaultProfile),
    QUALITY("Качество", OpenSvpFlowOptions(halfAnalysis = false, pel = 2, overlap = 3)),
    ;

    fun forBackend(gpu: Boolean) = options.copy(gpu = gpu)

    companion object {
        fun fromOptions(options: OpenSvpFlowOptions) = entries.firstOrNull { it.forBackend(options.gpu) == options }
    }
}
