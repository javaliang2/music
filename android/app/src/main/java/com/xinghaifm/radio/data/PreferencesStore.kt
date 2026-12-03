package com.xinghaifm.radio.data

import android.content.Context
import android.content.SharedPreferences
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.LibrarySubTab
import com.xinghaifm.radio.model.ThemePreference
import org.json.JSONArray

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

    fun loadLibrarySubTab(): LibrarySubTab {
        val id = prefs.getString(KEY_LIBRARY_SUB_TAB, LibrarySubTab.LOCAL.id)
        return LibrarySubTab.entries.firstOrNull { it.id == id } ?: LibrarySubTab.LOCAL
    }

    fun saveLibrarySubTab(subTab: LibrarySubTab) {
        prefs.edit().putString(KEY_LIBRARY_SUB_TAB, subTab.id).apply()
    }

    fun loadLocalFolderUris(): List<String> = loadStringList(KEY_LOCAL_FOLDERS)

    fun saveLocalFolderUris(uris: List<String>) {
        saveStringList(KEY_LOCAL_FOLDERS, uris)
    }

    fun loadLocalFileUris(): List<String> = loadStringList(KEY_LOCAL_FILES)

    fun saveLocalFileUris(uris: List<String>) {
        saveStringList(KEY_LOCAL_FILES, uris)
    }

    fun loadAutoTrackCovers(): Boolean = prefs.getBoolean(KEY_AUTO_TRACK_COVERS, true)

    fun saveAutoTrackCovers(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_TRACK_COVERS, enabled).apply()
    }

    private fun loadStringList(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveStringList(key: String, values: List<String>) {
        val arr = JSONArray()
        values.distinct().forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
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
        private const val KEY_LIBRARY_SUB_TAB = "library_sub_tab"
        private const val KEY_LOCAL_FOLDERS = "local_folder_uris"
        private const val KEY_LOCAL_FILES = "local_file_uris"
        private const val KEY_AUTO_TRACK_COVERS = "auto_track_covers"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_BASE_PATH = "webdav_base_path"
        private const val KEY_WEBDAV_USER = "webdav_user"
    }
}
