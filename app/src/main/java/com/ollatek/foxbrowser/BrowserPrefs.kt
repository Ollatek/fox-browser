package com.ollatek.foxbrowser

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

object BrowserPrefs {
    private const val FILE = "fox_browser_settings"
    const val KEY_SEARCH_ENGINE = "search_engine"
    const val KEY_THEME = "theme"
    const val KEY_HOME_MODE = "home_mode"
    const val KEY_CUSTOM_HOME = "custom_home"
    const val KEY_COOKIES = "privacy_cookies"
    const val KEY_THIRD_PARTY_COOKIES = "privacy_third_party_cookies"
    const val KEY_JAVASCRIPT = "privacy_javascript"
    const val KEY_IMAGES = "privacy_images"
    const val KEY_HTTPS_ONLY = "security_https_only"
    const val KEY_SAFE_BROWSING = "security_safe_browsing"
    const val KEY_TRACKER_BLOCKING = "privacy_tracker_blocking"

    private fun store(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun searchEngine(context: Context): String =
        store(context).getString(KEY_SEARCH_ENGINE, "Google") ?: "Google"

    fun setSearchEngine(context: Context, value: String) {
        store(context).edit().putString(KEY_SEARCH_ENGINE, value).apply()
    }

    fun theme(context: Context): String =
        store(context).getString(KEY_THEME, "System") ?: "System"

    fun setTheme(context: Context, value: String) {
        store(context).edit().putString(KEY_THEME, value).apply()
    }

    fun homeMode(context: Context): String =
        store(context).getString(KEY_HOME_MODE, "Fox Home") ?: "Fox Home"

    fun customHome(context: Context): String =
        store(context).getString(KEY_CUSTOM_HOME, "") ?: ""

    fun setHomepage(context: Context, mode: String, url: String = "") {
        store(context).edit().putString(KEY_HOME_MODE, mode)
            .putString(KEY_CUSTOM_HOME, url).apply()
    }

    fun privacyEnabled(context: Context, key: String, default: Boolean): Boolean =
        store(context).getBoolean(key, default)

    fun setPrivacyEnabled(context: Context, key: String, enabled: Boolean) {
        store(context).edit().putBoolean(key, enabled).apply()
    }

    fun searchUrl(context: Context, query: String): String {
        val encoded = Uri.encode(query)
        val base = when (searchEngine(context)) {
            "Bing" -> "https://www.bing.com/search?q="
            "DuckDuckGo" -> "https://duckduckgo.com/?q="
            "Yahoo" -> "https://search.yahoo.com/search?p="
            else -> "https://www.google.com/search?q="
        }
        return base + encoded
    }
}
