package com.xinghaifm.radio.data

import android.content.Context
import android.content.SharedPreferences
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.ThemePreference

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("xinghaifm_prefs", Context.MODE_PRIVATE)

    fun loadFavorites(): List<String> {
        val raw = prefs.getString(KEY_FAVORITES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun saveFavorites(ids: List<String>) {
        prefs.edit().putString(KEY_FAVORITES, ids.joinToString(",")).apply()
    }

    fun loadRecentIds(): List<String> {
        val raw = prefs.getString(KEY_RECENT, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun saveRecentIds(ids: List<String>) {
        prefs.edit().putString(KEY_RECENT, ids.take(12).joinToString(",")).apply()
    }

    fun loadLastStationId(): String? = prefs.getString(KEY_LAST_STATION, null)

    fun saveLastStationId(id: String) {
        prefs.edit().putString(KEY_LAST_STATION, id).apply()
    }

    fun loadEqPreset(): EqPreset {
        val id = prefs.getString(KEY_EQ_PRESET, EqPreset.BALANCED.id)
        return EqPreset.entries.firstOrNull { it.id == id } ?: EqPreset.BALANCED
    }

    fun saveEqPreset(preset: EqPreset) {
        prefs.edit().putString(KEY_EQ_PRESET, preset.id).apply()
    }

    fun loadBoostDb(): Int = prefs.getInt(KEY_BOOST_DB, 0).coerceIn(0, 6)

    fun saveBoostDb(db: Int) {
        prefs.edit().putInt(KEY_BOOST_DB, db.coerceIn(0, 6)).apply()
    }

    fun loadThemePreference(): ThemePreference {
        val id = prefs.getString(KEY_THEME, ThemePreference.SYSTEM.id)
        return ThemePreference.entries.firstOrNull { it.id == id } ?: ThemePreference.SYSTEM
    }

    fun saveThemePreference(theme: ThemePreference) {
        prefs.edit().putString(KEY_THEME, theme.id).apply()
    }

    fun loadGlassOpacity(): Float = prefs.getFloat(KEY_GLASS_OPACITY, 0.72f).coerceIn(0.35f, 0.95f)

    fun saveGlassOpacity(opacity: Float) {
        prefs.edit().putFloat(KEY_GLASS_OPACITY, opacity.coerceIn(0.35f, 0.95f)).apply()
    }

    fun loadLastWebDavUrl(): String = prefs.getString(KEY_WEBDAV_URL, "") ?: ""
    fun loadLastWebDavPath(): String = prefs.getString(KEY_WEBDAV_BASE_PATH, "/") ?: "/"
    fun loadLastWebDavUsername(): String = prefs.getString(KEY_WEBDAV_USER, "") ?: ""

    fun saveWebDavProfile(serverUrl: String, basePath: String, username: String) {
        prefs.edit()
            .putString(KEY_WEBDAV_URL, serverUrl)
            .putString(KEY_WEBDAV_BASE_PATH, basePath)
            .putString(KEY_WEBDAV_USER, username)
            .apply()
    }

    companion object {
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_RECENT = "recent_ids"
        private const val KEY_LAST_STATION = "last_station_id"
        private const val KEY_EQ_PRESET = "eq_preset"
        private const val KEY_BOOST_DB = "boost_db"
        private const val KEY_THEME = "theme_pref"
        private const val KEY_GLASS_OPACITY = "glass_opacity"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_BASE_PATH = "webdav_base_path"
        private const val KEY_WEBDAV_USER = "webdav_user"
    }
}
