package com.sanjeevmaharjan.gallery

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * OpenStreetMap tile fetching + caching, only ever invoked after the
 * user explicitly enables online map tiles (default off, see
 * GallerySettings.onlineMapTiles and the consent dialog in MapScreen).
 *
 * Follows the OSM tile usage policy
 * (operations.osmfoundation.org/policies/tiles):
 * - tiles from exactly https://tile.openstreetmap.org/{z}/{x}/{y}.png
 * - a valid, unique User-Agent naming the app (below)
 * - attribution "© OpenStreetMap contributors" is shown on the map
 *   (MapScreen) whenever tiles are displayed
 * - disk cache honored for at least 7 days (longer if the server's
 *   Cache-Control max-age says so); fresh cache entries are served
 *   without any network request
 * - only tiles visible in the viewport are requested — no prefetch,
 *   no bulk/offline download (enforced by the caller passing exactly
 *   the visible set, and a short settle delay before fetching)
 * - at most 2 concurrent download threads (semaphore below)
 *
 * Failures are remembered per tile for the session with exponential
 * backoff so a dead network never turns into a retry storm; the map
 * falls back to the offline graticule meanwhile.
 */
object TileCache {

    private const val USER_AGENT =
        "Gallery/0.4.0 (Android; +https://github.com/sanjeevmaharjan/gallery)"
    private const val TILE_URL = "https://tile.openstreetmap.org"
    private const val DISK_CAP_BYTES = 50L * 1024 * 1024
    private const val MEMORY_CAP_TILES = 96
    private const val FRESH_MILLIS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_TILE_BYTES = 2 * 1024 * 1024
    private const val FAILURE_BASE_BACKOFF_MILLIS = 60_000L
    private const val FAILURE_MAX_BACKOFF_MILLIS = 10 * 60_000L

    /** OSM policy: at most 2 concurrent tile downloads. */
    private val downloadSemaphore = Semaphore(2)

    // Memory LRU (LruCache is internally synchronized).
    private val memory = LruCache<MapTile, ImageBitmap>(MEMORY_CAP_TILES)

    private data class Failure(val atMillis: Long, val count: Int)

    // Session-only failure memory (tile -> last failure + streak).
    private val failures = mutableMapOf<MapTile, Failure>()

    private val writesSinceEvictionCheck = AtomicInteger(0)

    /** Memory-only peek (no disk, no network) for flicker-free redraws. */
    fun peekMemory(tile: MapTile): ImageBitmap? = memory.get(tile)

    /**
     * Tile image from memory, fresh disk cache, or (last resort) the
     * network. Null when unavailable (offline, server error, or still
     * in failure backoff) — the caller shows the offline graticule.
     * A stale disk entry is served if revalidation fails.
     */
    suspend fun get(context: Context, tile: MapTile): ImageBitmap? {
        peekMemory(tile)?.let { return it }
        val file = tileFile(context, tile)
        val diskBytes = withContext(Dispatchers.IO) {
            runCatching {
                if (file.isFile) file.readBytes() else null
            }.getOrNull()
        }
        val diskImage = diskBytes?.let { decode(it) }
        if (diskImage != null && isFresh(file)) {
            remember(tile, diskImage)
            return diskImage
        }
        if (inFailureBackoff(tile)) {
            // No retry storm; stale cache beats a blank map.
            if (diskImage != null) remember(tile, diskImage)
            return diskImage
        }
        val downloaded = try {
            downloadSemaphore.withPermit { download(tile) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (downloaded == null) {
            recordFailure(tile)
            if (diskImage != null) remember(tile, diskImage)
            return diskImage
        }
        clearFailure(tile)
        val (bytes, maxAgeSeconds) = downloaded
        val image = decode(bytes)
        if (image == null) {
            recordFailure(tile)
            if (diskImage != null) remember(tile, diskImage)
            return diskImage
        }
        remember(tile, image)
        withContext(Dispatchers.IO) {
            runCatching { writeToDisk(file, bytes, maxAgeSeconds) }
        }
        return image
    }

    private fun remember(tile: MapTile, image: ImageBitmap) {
        memory.put(tile, image)
    }

    private fun decode(bytes: ByteArray): ImageBitmap? =
        runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?.asImageBitmap()
        }.getOrNull()

    private fun tileFile(context: Context, tile: MapTile): File {
        val dir = File(context.applicationContext.cacheDir, "map-tiles")
        return File(dir, "${tile.zoom}_${tile.x}_${tile.y}.png")
    }

    /**
     * Fresh for at least 7 days from fetch. writeToDisk folds any
     * longer server max-age into the file mtime, so this one check
     * covers both.
     */
    private fun isFresh(file: File): Boolean {
        val modified = file.lastModified()
        return modified > 0 &&
            System.currentTimeMillis() - modified < FRESH_MILLIS
    }

    private fun writeToDisk(file: File, bytes: ByteArray, maxAgeSeconds: Long?) {
        val dir = file.parentFile ?: return
        if (!dir.exists()) dir.mkdirs()
        val temp = File(dir, file.name + ".tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
        // Cache per headers or >= 7 days, whichever is longer: shift
        // mtime forward by the excess so isFresh() stays a 7-day check.
        val ttlMillis = maxOf(
            FRESH_MILLIS,
            (maxAgeSeconds ?: 0L) * 1000L
        )
        file.setLastModified(
            System.currentTimeMillis() + (ttlMillis - FRESH_MILLIS)
        )
        // Cap ~50 MB, oldest evicted first. Listing the directory on
        // every tile is wasteful; check periodically instead.
        if (writesSinceEvictionCheck.incrementAndGet() >= 16) {
            writesSinceEvictionCheck.set(0)
            evictOldest(dir)
        }
    }

    private fun evictOldest(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".png") }
            ?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= DISK_CAP_BYTES) break
            val length = file.length()
            if (file.delete()) total -= length
        }
    }

    private fun inFailureBackoff(tile: MapTile): Boolean {
        val failure = synchronized(failures) { failures[tile] } ?: return false
        val backoff = minOf(
            FAILURE_MAX_BACKOFF_MILLIS,
            FAILURE_BASE_BACKOFF_MILLIS shl (failure.count - 1).coerceAtMost(4)
        )
        return System.currentTimeMillis() - failure.atMillis < backoff
    }

    private fun recordFailure(tile: MapTile) {
        synchronized(failures) {
            val previous = failures[tile]
            failures[tile] = Failure(
                atMillis = System.currentTimeMillis(),
                count = (previous?.count ?: 0) + 1
            )
        }
    }

    private fun clearFailure(tile: MapTile) {
        synchronized(failures) { failures.remove(tile) }
    }

    /**
     * One tile over HTTPS. Returns bytes + Cache-Control max-age
     * (seconds, if sent), or null on any HTTP/network failure.
     * Cancellation disconnects the connection.
     */
    private suspend fun download(
        tile: MapTile
    ): Pair<ByteArray, Long?>? = withContext(Dispatchers.IO) {
        val url = URL("$TILE_URL/${tile.zoom}/${tile.x}/${tile.y}.png")
        val connection = url.openConnection() as HttpURLConnection
        val cancelHandle = currentCoroutineContext()[Job]
            ?.invokeOnCompletion { cause ->
                if (cause is CancellationException) {
                    runCatching { connection.disconnect() }
                }
            }
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "image/png")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return@withContext null
            }
            val maxAge = parseMaxAgeSeconds(
                connection.getHeaderField("Cache-Control")
            )
            val bytes = connection.inputStream.use { input ->
                val buffer = ByteArray(MAX_TILE_BYTES + 1)
                var total = 0
                while (true) {
                    val read = input.read(buffer, total, buffer.size - total)
                    if (read < 0) break
                    total += read
                    if (total > MAX_TILE_BYTES) return@withContext null
                    ensureActive()
                }
                buffer.copyOf(total)
            }
            ensureActive()
            bytes to maxAge
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline, DNS, TLS, timeout, reset by cancellation
            // disconnect: all just mean "tile unavailable".
            if (currentCoroutineContext()[Job]?.isActive == false) {
                throw CancellationException("Tile download cancelled")
            }
            null
        } finally {
            cancelHandle?.dispose()
            runCatching { connection.disconnect() }
        }
    }

    private fun parseMaxAgeSeconds(cacheControl: String?): Long? {
        if (cacheControl.isNullOrBlank()) return null
        return cacheControl.split(',')
            .map { it.trim() }
            .firstOrNull { it.startsWith("max-age=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim()
            ?.toLongOrNull()
            ?.coerceAtLeast(0L)
    }
}
