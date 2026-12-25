package com.sanjeevmaharjan.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import java.security.MessageDigest

/**
 * Thumbnail cache: in-memory LRU plus a size-capped disk cache in
 * cacheDir/thumbnails (JPEG). Disk is used only for thumbnails
 * (maxDimension <= [DISK_MAX_DIMENSION]); viewer-size bitmaps are
 * memory-only so a few big photos cannot evict everything / fill disk.
 *
 * Key = SHA-256 of uri + requested size + file size + date taken, so an
 * edited/replaced file (different size/date) misses instead of showing a
 * stale thumbnail. Eviction is oldest-modified-first until under the cap
 * (see [evictionCandidates], pure and unit-tested).
 */
object ThumbnailCache {
    const val DISK_MAX_DIMENSION = 512

    @Volatile
    private var diskDir: File? = null

    @Volatile
    private var capBytes: Long = 250L * 1_000_000L

    // ~1/8 of heap, capped at 64 MB, measured in KB.
    private val memory: LruCache<String, Bitmap> = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val sizeKb = (maxKb / 8).coerceIn(8 * 1024, 64 * 1024)
        object : LruCache<String, Bitmap>(sizeKb) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    /** Call once (and again when the cache-size setting changes). */
    fun configure(context: Context, cacheMb: Int) {
        diskDir = File(context.applicationContext.cacheDir, "thumbnails")
        capBytes = cacheMb.toLong() * 1_000_000L
    }

    fun get(key: String, maxDimension: Int): Bitmap? {
        memory.get(key)?.let { return it }
        if (maxDimension > DISK_MAX_DIMENSION) return null
        val file = diskFile(key) ?: return null
        if (!file.isFile) return null
        val bitmap = runCatching {
            BitmapFactory.decodeFile(file.absolutePath)
        }.getOrNull() ?: run {
            file.delete()
            return null
        }
        // Touch so eviction keeps recently used thumbnails.
        runCatching { file.setLastModified(System.currentTimeMillis()) }
        memory.put(key, bitmap)
        return bitmap
    }

    fun put(key: String, maxDimension: Int, bitmap: Bitmap) {
        memory.put(key, bitmap)
        if (maxDimension > DISK_MAX_DIMENSION) return
        val dir = diskDir ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "$key.jpg")
            val tmp = File(dir, "$key.tmp")
            tmp.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return
            }
            evictDisk(dir)
        }
    }

    fun diskSizeBytes(): Long =
        diskDir?.listFiles()?.sumOf { it.length() } ?: 0L

    fun clear() {
        memory.evictAll()
        diskDir?.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun diskFile(key: String): File? =
        diskDir?.let { File(it, "$key.jpg") }

    private fun evictDisk(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        val infos = files.map {
            CacheFileInfo(it.name, it.length(), it.lastModified())
        }
        val doomed = evictionCandidates(infos, capBytes).toSet()
        files.filter { it.name in doomed }
            .forEach { runCatching { it.delete() } }
    }
}

/** Pure cache-file description for eviction math. */
data class CacheFileInfo(
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
)

/**
 * Names to delete (oldest first) so total size fits [capBytes].
 * A single file larger than the cap is evicted too.
 */
fun evictionCandidates(files: List<CacheFileInfo>, capBytes: Long): List<String> {
    var total = files.sumOf { it.sizeBytes }
    if (total <= capBytes) return emptyList()
    val doomed = mutableListOf<String>()
    for (file in files.sortedBy { it.lastModifiedMillis }) {
        if (total <= capBytes) break
        doomed += file.name
        total -= file.sizeBytes
    }
    return doomed
}

/** Stable cache key; changes when the underlying file likely changed. */
fun thumbnailCacheKey(
    uriString: String,
    maxDimension: Int,
    sizeBytes: Long,
    dateTakenMillis: Long
): String {
    val raw = "$uriString|$maxDimension|$sizeBytes|$dateTakenMillis"
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(raw.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

fun MediaItem.thumbnailKey(maxDimension: Int): String =
    thumbnailCacheKey(uri.toString(), maxDimension, sizeBytes, dateTakenMillis)
