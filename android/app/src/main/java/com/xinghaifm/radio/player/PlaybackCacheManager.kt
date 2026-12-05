@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.xinghaifm.radio.player

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

data class MediaCacheStats(
    val usedBytes: Long = 0L,
    val maxBytes: Long = PlaybackCacheManager.DEFAULT_MAX_CACHE_BYTES,
    val activeMaxBytes: Long = PlaybackCacheManager.DEFAULT_MAX_CACHE_BYTES,
    val cachedEntryCount: Int = 0,
)

object PlaybackCacheManager {
    const val DEFAULT_MAX_CACHE_BYTES: Long = 1024L * 1024L * 1024L // 1 GB
    const val MAX_CACHE_BYTES: Long = DEFAULT_MAX_CACHE_BYTES
    const val TRACK_CACHE_KEY_PREFIX = "track:"

    val CACHE_SIZE_OPTIONS: List<Long> = listOf(
        512L * 1024L * 1024L,        // 512 MB
        1024L * 1024L * 1024L,       // 1 GB
        2L * 1024L * 1024L * 1024L,  // 2 GB
        4L * 1024L * 1024L * 1024L,  // 4 GB
    )

    private const val PREFS_NAME = "xinghaifm_prefs"
    private const val KEY_MEDIA_CACHE_MAX_BYTES = "media_cache_max_bytes"

    @Volatile
    private var cacheInstance: SimpleCache? = null

    @Volatile
    private var activeCacheMaxBytes: Long = DEFAULT_MAX_CACHE_BYTES

    fun normalizeMaxBytes(bytes: Long): Long =
        CACHE_SIZE_OPTIONS.minByOrNull { kotlin.math.abs(it - bytes) } ?: DEFAULT_MAX_CACHE_BYTES

    fun getConfiguredMaxBytes(context: Context): Long {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getLong(KEY_MEDIA_CACHE_MAX_BYTES, DEFAULT_MAX_CACHE_BYTES)
        return normalizeMaxBytes(saved)
    }

    fun setConfiguredMaxBytes(context: Context, maxBytes: Long): Long {
        val normalized = normalizeMaxBytes(maxBytes)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_MEDIA_CACHE_MAX_BYTES, normalized).apply()
        return normalized
    }

    @Synchronized
    fun getCache(context: Context): SimpleCache {
        cacheInstance?.let { return it }
        val appContext = context.applicationContext
        val cacheDir = File(appContext.cacheDir, "media_audio_cache").apply {
            if (!exists()) mkdirs()
        }
        val configuredMax = getConfiguredMaxBytes(appContext)
        activeCacheMaxBytes = configuredMax
        val evictor = LeastRecentlyUsedCacheEvictor(configuredMax)
        val databaseProvider = StandaloneDatabaseProvider(appContext)
        return SimpleCache(cacheDir, evictor, databaseProvider).also {
            cacheInstance = it
        }
    }

    fun getStats(context: Context): MediaCacheStats {
        val cache = getCache(context)
        val configuredMax = getConfiguredMaxBytes(context)
        val keys = runCatching { cache.keys.toList() }.getOrDefault(emptyList())
        return MediaCacheStats(
            usedBytes = cache.cacheSpace.coerceAtLeast(0L),
            maxBytes = configuredMax,
            activeMaxBytes = activeCacheMaxBytes,
            cachedEntryCount = keys.size,
        )
    }

    fun clearCache(context: Context): MediaCacheStats {
        val cache = getCache(context)
        val configuredMax = getConfiguredMaxBytes(context)
        val keys = runCatching { cache.keys.toList() }.getOrDefault(emptyList())
        keys.forEach { key ->
            runCatching { cache.removeResource(key) }
        }
        return MediaCacheStats(
            usedBytes = cache.cacheSpace.coerceAtLeast(0L),
            maxBytes = configuredMax,
            activeMaxBytes = activeCacheMaxBytes,
            cachedEntryCount = 0,
        )
    }
}
