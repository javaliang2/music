package com.xinghaifm.radio.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.LocalFolderEntry
import com.xinghaifm.radio.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LocalMusicScanner(private val context: Context) {

    private val audioExtensions = setOf(
        "mp3", "flac", "wav", "aac", "m4a", "ogg", "opus", "wma", "alac", "ape", "dsf", "dff", "aiff"
    )

    fun requiredAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, requiredAudioPermission()) ==
            PackageManager.PERMISSION_GRANTED

    fun resolveFolderLabel(treeUriString: String): String {
        val uri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return "已选目录"
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull().orEmpty()
        if (docId.isNotBlank()) {
            val cleaned = docId.substringAfter(':', docId).trim('/')
            if (cleaned.isNotBlank()) {
                return cleaned.substringAfterLast('/').ifBlank { cleaned }
            }
        }
        return uri.lastPathSegment?.substringAfter(':', "")?.ifBlank { null } ?: "本地目录"
    }

    fun toFolderEntries(folderUris: List<String>): List<LocalFolderEntry> =
        folderUris.map { uri -> LocalFolderEntry(uri = uri, label = resolveFolderLabel(uri)) }

    suspend fun scanLibrary(
        folderUris: List<String>,
        fileUris: List<String>,
        includeMediaStore: Boolean = true,
        cachedMeta: Map<String, CachedTrackMeta> = emptyMap(),
        filterShortAudio: Boolean = true,
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        val merged = linkedMapOf<String, AudioTrack>()
        val sigToUri = hashMapOf<String, String>()
        val minDurationMs = if (filterShortAudio) 30_000L else 5_000L

        fun applyCachedMeta(track: AudioTrack): AudioTrack {
            val cached = cachedMeta[track.uri] ?: return track
            return track.copy(
                title = track.title.ifBlank { cached.title }.let {
                    if (cached.title.isNotBlank() && track.artist.isBlank() && cached.artist.isNotBlank()) cached.title else it
                },
                artist = track.artist.ifBlank { cached.artist },
                album = track.album.ifBlank { cached.album },
                durationMs = if (track.durationMs > 0L) track.durationMs else cached.durationMs,
            )
        }

        fun addTrack(rawTrack: AudioTrack) {
            val track = applyCachedMeta(rawTrack)
            if (filterShortAudio && track.durationMs in 1L..29_999L) return
            val sig = if (track.sizeBytes > 0L) {
                "${track.title.lowercase()}|${track.extension.lowercase()}|${track.sizeBytes}"
            } else {
                track.uri
            }
            val existingKey = when {
                track.uri in merged -> track.uri
                track.sizeBytes > 0L -> sigToUri[sig]
                else -> null
            }
            if (existingKey != null) {
                val existing = merged[existingKey] ?: return
                val combined = existing.copy(
                    artist = existing.artist.ifBlank { track.artist },
                    album = existing.album.ifBlank { track.album },
                    durationMs = if (existing.durationMs > 0L) existing.durationMs else track.durationMs,
                    lrcUri = existing.lrcUri ?: track.lrcUri,
                )
                if (combined != existing) {
                    merged[existingKey] = combined
                }
                return
            }
            merged[track.uri] = track
            if (track.sizeBytes > 0L) {
                sigToUri[sig] = track.uri
            }
        }

        if (includeMediaStore && hasAudioPermission()) {
            scanMediaStore(minDurationMs).forEach(::addTrack)
        }
        folderUris.forEach { treeStr ->
            scanSafTree(treeStr).forEach(::addTrack)
        }
        fileUris.forEach { fileStr ->
            resolveSingleDocument(fileStr)?.let(::addTrack)
        }

        merged.values.sortedWith(
            compareBy<AudioTrack> { it.title.lowercase() }.thenBy { it.artist.lowercase() }
        )
    }

    suspend fun enrichMissingMetadata(
        tracks: List<AudioTrack>,
        existingCache: Map<String, CachedTrackMeta>,
        limit: Int = 80,
    ): Pair<List<AudioTrack>, Map<String, CachedTrackMeta>> = withContext(Dispatchers.IO) {
        val updatedCache = existingCache.toMutableMap()
        var inspected = 0
        val enriched = tracks.map { track ->
            if (track.uri in updatedCache) {
                val c = updatedCache[track.uri]!!
                return@map track.copy(
                    title = if (c.title.isNotBlank()) c.title else track.title,
                    artist = track.artist.ifBlank { c.artist },
                    album = track.album.ifBlank { c.album },
                    durationMs = if (track.durationMs > 0L) track.durationMs else c.durationMs,
                )
            }
            val needsEnrich = track.durationMs == 0L || track.album.isBlank()
            if (!needsEnrich || inspected >= limit) {
                return@map track
            }
            inspected += 1
            val extracted = extractBasicMetadata(track)
            if (extracted != null) {
                updatedCache[track.uri] = extracted
                track.copy(
                    title = if (extracted.title.isNotBlank()) extracted.title else track.title,
                    artist = track.artist.ifBlank { extracted.artist },
                    album = track.album.ifBlank { extracted.album },
                    durationMs = if (track.durationMs > 0L) track.durationMs else extracted.durationMs,
                )
            } else {
                track
            }
        }
        enriched to updatedCache
    }

    private fun extractBasicMetadata(track: AudioTrack): CachedTrackMeta? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(track.uri))
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()
            CachedTrackMeta(
                title = title.ifBlank { track.title },
                artist = artist.ifBlank { track.artist },
                album = album.ifBlank { track.album },
                durationMs = dur.coerceAtLeast(0L),
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scanMediaStore(minDurationMs: Long): List<AudioTrack> {
        val results = mutableListOf<AudioTrack>()
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        val selection =
            "(${MediaStore.Audio.Media.DURATION} >= ? OR ${MediaStore.Audio.Media.DURATION} IS NULL OR ${MediaStore.Audio.Media.DURATION} = 0)"
        val selectionArgs = arrayOf(minDurationMs.toString())
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            resolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                }

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val displayName = cursor.getString(nameIdx).orEmpty()
                    val mime = cursor.getString(mimeIdx).orEmpty().lowercase()
                    val ext = displayName.substringAfterLast('.', "").lowercase()
                        .ifBlank { mimeToExt(mime) }

                    if (ext !in audioExtensions && !mime.startsWith("audio/")) continue

                    val sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    if (sizeBytes == 0L) continue

                    val durationMs = cursor.getLong(durIdx).coerceAtLeast(0L)
                    if (durationMs in 1L until minDurationMs) continue
                    if (durationMs == 0L && sizeBytes < 40_000L) continue

                    val rawTitle = cursor.getString(titleIdx).orEmpty().trim()
                    val rawArtist = cursor.getString(artistIdx).orEmpty().trim()
                    val rawAlbum = cursor.getString(albumIdx).orEmpty().trim()
                    val parsed = parseTitleArtistFromFilename(displayName)

                    val title = rawTitle.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                        ?: parsed.second
                    val artist = rawArtist.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                        ?: parsed.first
                    val album = rawAlbum.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                        .orEmpty()

                    val folderLabel = if (relPathIdx >= 0) {
                        val rawPath = cursor.getString(relPathIdx).orEmpty()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            rawPath.trim('/').substringAfterLast('/').ifBlank { "本机音乐" }
                        } else {
                            runCatching { File(rawPath).parentFile?.name }.getOrNull() ?: "本机音乐"
                        }
                    } else {
                        "本机音乐"
                    }

                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    results.add(
                        AudioTrack(
                            id = "local_ms_$id",
                            title = title,
                            artist = artist,
                            album = album,
                            extension = ext.uppercase().ifBlank { "AUDIO" },
                            sizeBytes = sizeBytes,
                            durationMs = durationMs,
                            uri = contentUri,
                            folderLabel = folderLabel,
                            source = TrackSource.LOCAL,
                        )
                    )
                }
            }
        }
        return results
    }

    private fun scanSafTree(treeUriString: String): List<AudioTrack> {
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return emptyList()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val rootLabel = resolveFolderLabel(treeUriString)

        val resolver = context.contentResolver
        val tracks = mutableListOf<AudioTrack>()
        val queue = ArrayDeque<Pair<String, Int>>()
        val visitedDirs = hashSetOf<String>()
        queue.add(rootDocId to 0)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        while (queue.isNotEmpty() && tracks.size < 2500) {
            val (docId, depth) = queue.removeFirst()
            if (!visitedDirs.add(docId) || depth > 6) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val folderLrcMap = mutableMapOf<String, String>()
            val folderAudioItems = mutableListOf<Triple<String, String, Long>>() // docUri, displayName, size

            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext() && tracks.size + folderAudioItems.size < 2500) {
                        val childId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                        if (childId.isBlank()) continue
                        val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        if (displayName.startsWith(".")) continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty().lowercase() else ""
                        val sizeBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            queue.add(childId to (depth + 1))
                            continue
                        }

                        val ext = displayName.substringAfterLast('.', "").lowercase()
                            .ifBlank { mimeToExt(mime) }
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()

                        if (ext == "lrc") {
                            val base = displayName.substringBeforeLast('.').trim().lowercase()
                            if (base.isNotEmpty()) folderLrcMap[base] = docUri
                            continue
                        }

                        if (ext !in audioExtensions && !mime.startsWith("audio/")) continue
                        folderAudioItems.add(Triple(docUri, displayName, sizeBytes))
                    }
                }
            }

            folderAudioItems.forEach { (docUri, displayName, sizeBytes) ->
                val ext = displayName.substringAfterLast('.', "").lowercase()
                val baseName = displayName.substringBeforeLast('.').trim()
                val (artist, title) = parseTitleArtistFromFilename(displayName)
                val lrcUri = folderLrcMap[baseName.lowercase()] ?: folderLrcMap[title.lowercase()]
                tracks.add(
                    AudioTrack(
                        id = "local_saf_${docUri.hashCode()}",
                        title = title,
                        artist = artist,
                        extension = ext.uppercase().ifBlank { "AUDIO" },
                        sizeBytes = sizeBytes,
                        durationMs = 0L,
                        uri = docUri,
                        folderLabel = rootLabel,
                        source = TrackSource.LOCAL,
                        lrcUri = lrcUri,
                    )
                )
            }
        }
        return tracks
    }

    private fun resolveSingleDocument(fileUriString: String): AudioTrack? {
        val uri = runCatching { Uri.parse(fileUriString) }.getOrNull() ?: return null
        val resolver = context.contentResolver
        var displayName = ""
        var sizeBytes = 0L

        val ok = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx).orEmpty()
                        if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                        true
                    } else {
                        false
                    }
                } ?: false
        }.getOrDefault(false)

        if (!ok && displayName.isBlank()) {
            displayName = uri.lastPathSegment?.substringAfterLast('/') ?: return null
        }

        val mime = resolver.getType(uri).orEmpty().lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()
            .ifBlank { mimeToExt(mime) }
        val (artist, title) = parseTitleArtistFromFilename(displayName)

        return AudioTrack(
            id = "local_file_${fileUriString.hashCode()}",
            title = title,
            artist = artist,
            extension = ext.uppercase().ifBlank { "AUDIO" },
            sizeBytes = sizeBytes,
            durationMs = 0L,
            uri = fileUriString,
            folderLabel = "手动导入",
            source = TrackSource.LOCAL,
        )
    }

    suspend fun loadEmbeddedArtwork(uriString: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uriString))
            val bytes = retriever.embeddedPicture ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > 512) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            bmp?.asImageBitmap()
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun parseTitleArtistFromFilename(displayName: String): Pair<String, String> {
        val base = displayName.substringBeforeLast('.').trim().ifBlank { displayName }
        val parts = base.split(" - ", limit = 2)
        return if (parts.size == 2) {
            parts[0].trim() to parts[1].trim()
        } else {
            "" to base
        }
    }

    private fun mimeToExt(mime: String): String = when {
        mime.contains("mpeg") -> "mp3"
        mime.contains("flac") -> "flac"
        mime.contains("wav") || mime.contains("wave") -> "wav"
        mime.contains("aac") -> "aac"
        mime.contains("mp4") || mime.contains("m4a") -> "m4a"
        mime.contains("ogg") || mime.contains("vorbis") -> "ogg"
        mime.contains("opus") -> "opus"
        else -> ""
    }
}
