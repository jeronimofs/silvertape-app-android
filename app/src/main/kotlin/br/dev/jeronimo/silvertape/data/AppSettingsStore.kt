// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserSettings(
    val forceSelfHostedEngine: Boolean = false,
    val lookbackHours: Int = 24,
    val includeBoosts: Boolean = false,
    val includeCwBody: Boolean = false,
    val retentionDays: Int = 14,
)

class AppSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("silvertape_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    fun update(transform: (UserSettings) -> UserSettings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putBoolean(KEY_FORCE_SELF_HOSTED, next.forceSelfHostedEngine)
            .putInt(KEY_LOOKBACK_HOURS, next.lookbackHours)
            .putBoolean(KEY_INCLUDE_BOOSTS, next.includeBoosts)
            .putBoolean(KEY_INCLUDE_CW_BODY, next.includeCwBody)
            .putInt(KEY_RETENTION_DAYS, next.retentionDays)
            .apply()
        _settings.value = next
    }

    private fun load(): UserSettings = UserSettings(
        forceSelfHostedEngine = prefs.getBoolean(KEY_FORCE_SELF_HOSTED, false),
        lookbackHours = prefs.getInt(KEY_LOOKBACK_HOURS, 24),
        includeBoosts = prefs.getBoolean(KEY_INCLUDE_BOOSTS, false),
        includeCwBody = prefs.getBoolean(KEY_INCLUDE_CW_BODY, false),
        retentionDays = prefs.getInt(KEY_RETENTION_DAYS, 14),
    )

    private companion object {
        const val KEY_FORCE_SELF_HOSTED = "force_self_hosted"
        const val KEY_LOOKBACK_HOURS = "lookback_hours"
        const val KEY_INCLUDE_BOOSTS = "include_boosts"
        const val KEY_INCLUDE_CW_BODY = "include_cw_body"
        const val KEY_RETENTION_DAYS = "retention_days"
    }
}
