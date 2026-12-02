package com.serenity.downloader.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class UserAgentPreset(val label: String, val value: String) {
    SERENITY("Serenity Default", "SerenityDownloader/1.0 (Android)"),
    ANDROID_CHROME(
        "Android Chrome",
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    ),
    DESKTOP_CHROME(
        "Desktop Chrome",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    )
}

data class SerenitySettings(
    val maxConcurrentDownloads: Int = 2,
    val wifiOnly: Boolean = false,
    val defaultThreads: Int = 4,
    val speedLimitKbps: Int = 0, // 0 = Unlimited
    val maxRetries: Int = 2,
    val clipboardDetection: Boolean = true,
    val autoExportToDownloads: Boolean = true,
    val userAgentPreset: UserAgentPreset = UserAgentPreset.ANDROID_CHROME,
    val defaultSaveFolderUri: String? = null,
    val defaultSaveFolderLabel: String? = null,
    val dynamicColors: Boolean = true,
    val categorizeSubfolders: Boolean = true
)

class SerenityPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("serenity_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<SerenitySettings> = _settings.asStateFlow()

    private fun load(): SerenitySettings {
        val uaName = prefs.getString(KEY_UA_PRESET, UserAgentPreset.ANDROID_CHROME.name)
        val uaPreset = runCatching { UserAgentPreset.valueOf(uaName!!) }
            .getOrDefault(UserAgentPreset.ANDROID_CHROME)

        return SerenitySettings(
            maxConcurrentDownloads = prefs.getInt(KEY_MAX_CONCURRENT, 2).coerceIn(1, 5),
            wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false),
            defaultThreads = prefs.getInt(KEY_DEFAULT_THREADS, 4).coerceIn(1, 16),
            speedLimitKbps = prefs.getInt(KEY_SPEED_LIMIT_KBPS, 0).coerceAtLeast(0),
            maxRetries = prefs.getInt(KEY_MAX_RETRIES, 2).coerceIn(0, 5),
            clipboardDetection = prefs.getBoolean(KEY_CLIPBOARD_DETECTION, true),
            autoExportToDownloads = prefs.getBoolean(KEY_AUTO_EXPORT, true),
            userAgentPreset = uaPreset,
            defaultSaveFolderUri = prefs.getString(KEY_SAVE_FOLDER_URI, null),
            defaultSaveFolderLabel = prefs.getString(KEY_SAVE_FOLDER_LABEL, null),
            dynamicColors = prefs.getBoolean(KEY_DYNAMIC_COLORS, true),
            categorizeSubfolders = prefs.getBoolean(KEY_CATEGORIZE_SUBFOLDERS, true)
        )
    }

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

    fun setSpeedLimitKbps(kbps: Int) {
        val clamped = kbps.coerceAtLeast(0)
        prefs.edit().putInt(KEY_SPEED_LIMIT_KBPS, clamped).apply()
        _settings.value = _settings.value.copy(speedLimitKbps = clamped)
    }

    fun setMaxRetries(retries: Int) {
        val clamped = retries.coerceIn(0, 5)
        prefs.edit().putInt(KEY_MAX_RETRIES, clamped).apply()
        _settings.value = _settings.value.copy(maxRetries = clamped)
    }

    fun setClipboardDetection(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CLIPBOARD_DETECTION, enabled).apply()
        _settings.value = _settings.value.copy(clipboardDetection = enabled)
    }

    fun setAutoExportToDownloads(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_EXPORT, enabled).apply()
        _settings.value = _settings.value.copy(autoExportToDownloads = enabled)
    }

    fun setUserAgentPreset(preset: UserAgentPreset) {
        prefs.edit().putString(KEY_UA_PRESET, preset.name).apply()
        _settings.value = _settings.value.copy(userAgentPreset = preset)
    }

    fun setDefaultSaveFolder(uri: String?, label: String?) {
        prefs.edit()
            .putString(KEY_SAVE_FOLDER_URI, uri)
            .putString(KEY_SAVE_FOLDER_LABEL, label)
            .apply()
        _settings.value = _settings.value.copy(
            defaultSaveFolderUri = uri,
            defaultSaveFolderLabel = label
        )
    }

    fun setDynamicColors(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLORS, enabled).apply()
        _settings.value = _settings.value.copy(dynamicColors = enabled)
    }

    fun setCategorizeSubfolders(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CATEGORIZE_SUBFOLDERS, enabled).apply()
        _settings.value = _settings.value.copy(categorizeSubfolders = enabled)
    }

    private companion object {
        const val KEY_MAX_CONCURRENT = "max_concurrent_downloads"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_DEFAULT_THREADS = "default_threads"
        const val KEY_SPEED_LIMIT_KBPS = "speed_limit_kbps"
        const val KEY_MAX_RETRIES = "max_retries"
        const val KEY_CLIPBOARD_DETECTION = "clipboard_detection"
        const val KEY_AUTO_EXPORT = "auto_export"
        const val KEY_UA_PRESET = "user_agent_preset"
        const val KEY_SAVE_FOLDER_URI = "save_folder_uri"
        const val KEY_SAVE_FOLDER_LABEL = "save_folder_label"
        const val KEY_DYNAMIC_COLORS = "dynamic_colors"
        const val KEY_CATEGORIZE_SUBFOLDERS = "categorize_subfolders"
    }
}
