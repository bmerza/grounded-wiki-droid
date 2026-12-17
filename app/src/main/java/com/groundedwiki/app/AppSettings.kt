package com.groundedwiki.app

import android.content.Context

/**
 * Small persisted settings for connecting to a running Grounded Wiki server.
 * The backend is the source of truth; this app is just a GUI client.
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("grounded_wiki_settings", Context.MODE_PRIVATE)

    fun getBaseUrl(): String = prefs.getString(KEY_BASE_URL, DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL

    fun setBaseUrl(value: String) {
        prefs.edit().putString(KEY_BASE_URL, normalizeBaseUrl(value)).apply()
    }

    fun getSelectedZimName(): String = prefs.getString(KEY_ZIM_NAME, "") ?: ""
    fun getSelectedZimUri(): String = prefs.getString(KEY_ZIM_URI, "") ?: ""

    fun setSelectedZim(name: String, uri: String) {
        prefs.edit().putString(KEY_ZIM_NAME, name).putString(KEY_ZIM_URI, uri).apply()
    }

    fun clearSelectedZim() {
        prefs.edit().remove(KEY_ZIM_NAME).remove(KEY_ZIM_URI).apply()
    }

    fun getUseOnDevice(): Boolean = prefs.getBoolean(KEY_USE_ON_DEVICE, false)

    fun setUseOnDevice(value: Boolean) {
        prefs.edit().putBoolean(KEY_USE_ON_DEVICE, value).apply()
    }

    companion object {
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_ZIM_NAME = "zim_name"
        private const val KEY_ZIM_URI = "zim_uri"
        private const val KEY_USE_ON_DEVICE = "use_on_device"
        // Android emulator's alias for the host machine loopback.
        const val DEFAULT_BASE_URL = "http://10.0.2.2:8080"

        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().removeSuffix("/")
            if (trimmed.isEmpty()) return DEFAULT_BASE_URL
            val withScheme =
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed
                else "http://$trimmed"
            // Keep only scheme://host[:port] to recover from accidental double-pastes.
            val match = Regex("""^(https?://[^/\s]+)""").find(withScheme)
            return (match?.groupValues?.get(1) ?: withScheme).removeSuffix("/")
        }
    }
}
