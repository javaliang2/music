@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.xinghaifm.radio.player

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

data class MediaCacheStats(
    val usedBytes: Long = 0L,
    val maxBytes: Long = PlaybackCacheManager.MAX_CACHE_BYTES,
    val cachedEntryCount: Int = 0,
)

object PlaybackCacheManager {
    const val MAX_CACHE_BYTES: Long = 1024L * 1024L * 1024L // 1 GB
    const val TRACK_CACHE_KEY_PREFIX = "track:"

    @Volatile
    private var cacheInstance: SimpleCache? = null

    @Synchronized
    fun getCache(context: Context): SimpleCache {
        cacheInstance?.let { return it }
        val appContext = context.applicationContext
        val cacheDir = File(appContext.cacheDir, "media_audio_cache").apply {
            if (!exists()) mkdirs()
        }
        val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
        val databaseProvider = StandaloneDatabaseProvider(appContext)
        return SimpleCache(cacheDir, evictor, databaseProvider).also {
            cacheInstance = it
        }
    }

    fun getStats(context: Context): MediaCacheStats {
        val cache = getCache(context)
        val keys = runCatching { cache.keys.toList() }.getOrDefault(emptyList())
        return MediaCacheStats(
            usedBytes = cache.cacheSpace.coerceAtLeast(0L),
            maxBytes = MAX_CACHE_BYTES,
            cachedEntryCount = keys.size,
        )
    }

    fun clearCache(context: Context): MediaCacheStats {
        val cache = getCache(context)
        val keys = runCatching { cache.keys.toList() }.getOrDefault(emptyList())
        keys.forEach { key ->
            runCatching { cache.removeResource(key) }
        }
        return MediaCacheStats(
            usedBytes = cache.cacheSpace.coerceAtLeast(0L),
            maxBytes = MAX_CACHE_BYTES,
            cachedEntryCount = 0,
        )
    }
}
