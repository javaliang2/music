package com.xinghaifm.radio.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.xinghaifm.radio.model.PinnedWebDavFolder
import com.xinghaifm.radio.model.SavedWebDavProfile
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureCredentialStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("xinghaifm_secure_creds", Context.MODE_PRIVATE)

    fun loadProfiles(): List<SavedWebDavProfile> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val url = obj.optString("serverUrl").trim()
                    if (id.isEmpty() || url.isEmpty()) continue
                    add(
                        SavedWebDavProfile(
                            id = id,
                            name = obj.optString("name").ifBlank { url },
                            serverUrl = url,
                            basePath = obj.optString("basePath", "/").ifBlank { "/" },
                            username = obj.optString("username", ""),
                            hasSavedPassword = obj.optString("encPass").isNotBlank(),
                            autoConnect = obj.optBoolean("autoConnect", true),
                            lastPath = obj.optString("lastPath", "/").ifBlank { "/" },
                        )
                    )
                }
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to parse saved WebDAV profiles JSON", err)
        }.getOrDefault(emptyList())
    }

    /**
     * Returns decrypted password, `""` if no password was stored, or `null` if stored ciphertext
     * exists but Android Keystore decryption failed (e.g. invalidated key).
     */
    fun getDecryptedPasswordOrNull(profileId: String): String? {
        val arr = readRawArray(KEY_PROFILES)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("id") == profileId) {
                val enc = obj.optString("encPass")
                val iv = obj.optString("iv")
                if (enc.isBlank() || iv.isBlank()) return ""
                return decrypt(enc, iv)
            }
        }
        return ""
    }

    fun getDecryptedPassword(profileId: String): String = getDecryptedPasswordOrNull(profileId).orEmpty()

    fun getActiveProfileId(): String? = prefs.getString(KEY_ACTIVE_PROFILE_ID, null)

    fun setActiveProfileId(profileId: String?) {
        prefs.edit().putString(KEY_ACTIVE_PROFILE_ID, profileId).apply()
    }

    fun saveProfile(
        id: String,
        name: String,
        serverUrl: String,
        basePath: String,
        username: String,
        password: String?,
        savePassword: Boolean,
        autoConnect: Boolean,
        lastPath: String = "/",
    ): List<SavedWebDavProfile> {
        val existingArr = readRawArray(KEY_PROFILES)
        val updatedArr = JSONArray()

        val (encPass, ivStr) = if (savePassword && !password.isNullOrEmpty()) {
            encrypt(password) ?: ("" to "")
        } else {
            "" to ""
        }

        val newObj = JSONObject().apply {
            put("id", id)
            put("name", name.ifBlank { serverUrl })
            put("serverUrl", serverUrl)
            put("basePath", basePath.ifBlank { "/" })
            put("username", username)
            put("encPass", encPass)
            put("iv", ivStr)
            put("autoConnect", autoConnect)
            put("lastPath", lastPath.ifBlank { "/" })
        }

        updatedArr.put(newObj)
        for (i in 0 until existingArr.length()) {
            val item = existingArr.optJSONObject(i) ?: continue
            if (item.optString("id") != id) {
                updatedArr.put(item)
            }
        }

        prefs.edit()
            .putString(KEY_PROFILES, updatedArr.toString())
            .putString(KEY_ACTIVE_PROFILE_ID, id)
            .apply()
        return loadProfiles()
    }

    fun updateProfileLastPath(profileId: String, lastPath: String) {
        val arr = readRawArray(KEY_PROFILES)
        var changed = false
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("id") == profileId) {
                obj.put("lastPath", lastPath.ifBlank { "/" })
                changed = true
                break
            }
        }
        if (changed) {
            prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
        }
    }

    fun deleteProfile(profileId: String): List<SavedWebDavProfile> {
        val arr = readRawArray(KEY_PROFILES)
        val filtered = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("id") != profileId) {
                filtered.put(obj)
            }
        }
        val editor = prefs.edit().putString(KEY_PROFILES, filtered.toString())
        if (getActiveProfileId() == profileId) {
            editor.remove(KEY_ACTIVE_PROFILE_ID)
        }
        editor.apply()

        // Remove pinned folders belonging to this profile
        val remainingPins = loadPinnedFolders().filterNot { it.profileId == profileId }
        savePinnedFolders(remainingPins)
        return loadProfiles()
    }

    fun loadPinnedFolders(): List<PinnedWebDavFolder> {
        val raw = prefs.getString(KEY_PINNED_FOLDERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val profileId = obj.optString("profileId")
                    val path = obj.optString("path")
                    val label = obj.optString("label")
                    if (profileId.isNotBlank() && path.isNotBlank()) {
                        add(PinnedWebDavFolder(profileId, path, label.ifBlank { path }))
                    }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to parse pinned WebDAV folders JSON", err)
        }.getOrDefault(emptyList())
    }

    fun togglePinnedFolder(profileId: String, path: String, label: String): List<PinnedWebDavFolder> {
        val current = loadPinnedFolders().toMutableList()
        val existingIdx = current.indexOfFirst { it.profileId == profileId && it.path == path }
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
        } else {
            current.add(0, PinnedWebDavFolder(profileId, path, label))
        }
        savePinnedFolders(current)
        return current
    }

    private fun savePinnedFolders(list: List<PinnedWebDavFolder>) {
        val arr = JSONArray()
        list.take(24).forEach { pin ->
            arr.put(
                JSONObject().apply {
                    put("profileId", pin.profileId)
                    put("path", pin.path)
                    put("label", pin.label)
                }
            )
        }
        prefs.edit().putString(KEY_PINNED_FOLDERS, arr.toString()).apply()
    }

    private fun readRawArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return runCatching { JSONArray(raw) }
            .onFailure { err -> Log.w(TAG, "Failed to read JSON array for $key", err) }
            .getOrDefault(JSONArray())
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): Pair<String, String>? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val encB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        encB64 to ivB64
    }.onFailure { err ->
        Log.e(TAG, "WebDAV credential encryption failed", err)
    }.getOrNull()

    private fun decrypt(encB64: String, ivB64: String): String? = runCatching {
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val cipherBytes = Base64.decode(encB64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(cipherBytes)
        String(plain, StandardCharsets.UTF_8)
    }.onFailure { err ->
        Log.e(TAG, "WebDAV credential decryption failed", err)
    }.getOrNull()

    companion object {
        private const val TAG = "SecureCredentialStore"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "xinghaifm_webdav_aes_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_PROFILES = "webdav_profiles_v1"
        private const val KEY_ACTIVE_PROFILE_ID = "webdav_active_profile_id"
        private const val KEY_PINNED_FOLDERS = "webdav_pinned_folders_v1"
    }
}
