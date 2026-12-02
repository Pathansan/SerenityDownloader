package com.serenity.downloader.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SerenitySettings(
    val maxConcurrentDownloads: Int = 2,
    val wifiOnly: Boolean = false,
    val defaultThreads: Int = 4
)

class SerenityPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("serenity_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<SerenitySettings> = _settings.asStateFlow()

    private fun load(): SerenitySettings = SerenitySettings(
        maxConcurrentDownloads = prefs.getInt(KEY_MAX_CONCURRENT, 2).coerceIn(1, 5),
        wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false),
        defaultThreads = prefs.getInt(KEY_DEFAULT_THREADS, 4).coerceIn(1, 16)
    )

    fun setMaxConcurrentDownloads(value: Int) {
        val clamped = value.coerceIn(1, 5)
        prefs.edit().putInt(KEY_MAX_CONCURRENT, clamped).apply()
        _settings.value = _settings.value.copy(maxConcurrentDownloads = clamped)
    }

    fun setWifiOnly(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY, enabled).apply()
        _settings.value = _settings.value.copy(wifiOnly = enabled)
    }

    fun setDefaultThreads(value: Int) {
        val clamped = value.coerceIn(1, 16)
        prefs.edit().putInt(KEY_DEFAULT_THREADS, clamped).apply()
        _settings.value = _settings.value.copy(defaultThreads = clamped)
    }

    private companion object {
        const val KEY_MAX_CONCURRENT = "max_concurrent_downloads"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_DEFAULT_THREADS = "default_threads"
    }
}
