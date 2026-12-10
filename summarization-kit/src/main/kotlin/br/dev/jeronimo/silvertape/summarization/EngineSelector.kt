// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.summarization

import android.app.ActivityManager
import android.content.Context

sealed class EngineAvailability {
    data class Ready(val engine: SummarizationEngine) : EngineAvailability()
    data class NeedsModelDownload(val estimatedBytes: Long) : EngineAvailability()
    data class UnsupportedHardware(val totalRamBytes: Long, val minRamBytes: Long) : EngineAvailability()
}

/**
 * Selects the summarization engine (§4, §6.1).
 * Checks the ~5.3 GiB reported RAM floor (6 GB nominal) before allowing on-device inference.
 */
object EngineSelector {
    // 5.3 GiB reported floor for nominal 6 GB Android devices (§4)
    const val MIN_REPORTED_RAM_BYTES: Long = 5_690_000_000L

    fun totalDeviceRamBytes(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem
    }

    fun select(
        context: Context,
        forceSelfHosted: Boolean,
        isModelDownloaded: Boolean,
        expectedModelBytes: Long,
        createSelfHosted: () -> SummarizationEngine,
        createGeminiNano: (() -> SummarizationEngine?)? = null,
    ): EngineAvailability {
        val totalRam = totalDeviceRamBytes(context)
        if (totalRam < MIN_REPORTED_RAM_BYTES) {
            return EngineAvailability.UnsupportedHardware(totalRam, MIN_REPORTED_RAM_BYTES)
        }

        if (!forceSelfHosted) {
            createGeminiNano?.invoke()?.let { return EngineAvailability.Ready(it) }
        }

        return if (isModelDownloaded) {
            EngineAvailability.Ready(createSelfHosted())
        } else {
            EngineAvailability.NeedsModelDownload(expectedModelBytes)
        }
    }
}
