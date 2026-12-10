// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.model

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.PowerManager
import br.dev.jeronimo.silvertape.summarization.SummarizationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

enum class ThermalState {
    NORMAL,
    SEVERE_PAUSE,
    CRITICAL_STOP,
}

/**
 * Monitors thermal state, power-save mode, and memory trim callbacks (§6.3).
 */
class ThermalAndMemoryMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val getActiveEngine: () -> SummarizationEngine?,
) : ComponentCallbacks2 {
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    fun currentThermalState(): ThermalState {
        return when (powerManager.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN,
            -> ThermalState.CRITICAL_STOP
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalState.SEVERE_PAUSE
            else -> ThermalState.NORMAL
        }
    }

    fun isPowerSaveMode(): Boolean = powerManager.isPowerSaveMode

    fun register() {
        context.applicationContext.registerComponentCallbacks(this)
    }

    fun unregister() {
        context.applicationContext.unregisterComponentCallbacks(this)
    }

    override fun onTrimMemory(level: Int) {
        // 10 = legacy TRIM_MEMORY_RUNNING_LOW for Android 12-13; TRIM_MEMORY_UI_HIDDEN = 20
        if (level == 10 || level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            scope.launch { getActiveEngine()?.unload() }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Deprecated in API 34")
    override fun onLowMemory() {
        scope.launch { getActiveEngine()?.unload() }
    }
}
