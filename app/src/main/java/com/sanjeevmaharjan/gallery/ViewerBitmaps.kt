package com.sanjeevmaharjan.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Progressive viewer decoding.
 *
 * The viewer used to show a single `loadThumbnail(uri, 2048)` bitmap:
 * MediaStore thumbnails are a hint-sized cached preview, so photos
 * looked blurry full-screen and much worse zoomed, with a "Loading…"
 * placeholder until even that arrived.
 *
 * Now: the cached grid thumbnail paints instantly, then a direct
 * BitmapFactory decode of the original file swaps in at screen
 * resolution (capped, see [viewerDecodeCap]), neighbors preload at
 * screen resolution so swiping lands on a sharp image, and zooming
 * past ~2x upgrades the current photo to a higher cap. Decodes are
 * EXIF-orientation corrected (loadThumbnail did that implicitly;
 * BitmapFactory does not) and OOM-safe: a failed/oversized decode
 * retries at half the cap, then falls back to loadThumbnail.
 */

/** Decode budget for one viewer bitmap. */
data class ViewerDecodeCap(val maxDimension: Int, val maxPixels: Long)

/**
 * Cap by role: neighbors get screen resolution (instant sharp swipe,
 * bounded memory), the current photo gets up to ~2x screen linear
 * size, and a zoomed current photo gets more. Hard ceilings keep a
 * 100 MP photo from allocating hundreds of MB: 4096px / 16 MP is
 * ~64 MB worst case, zoom 6144px / 25 MP ~100 MB transiently for the
 * one photo on screen.
 */
fun viewerDecodeCap(
    screenMaxDimensionPx: Int,
    isCurrent: Boolean,
    zoomScale: Float
): ViewerDecodeCap {
    val screen = screenMaxDimensionPx.coerceIn(720, 3200)
    return when {
        isCurrent && zoomScale > 2f ->
            ViewerDecodeCap(maxOf(screen * 2, 4096).coerceAtMost(6144), 25_000_000L)
        isCurrent ->
            // Always 4096: a 4080x3072 Pixel photo must decode at
            // sample=1 (true full resolution). The old screen-based
            // cap (2560 on Pixel 9) forced sample=2 -> 2040px wide,
            // visibly soft full-screen.
            ViewerDecodeCap(4096, 16_000_000L)
        else ->
            ViewerDecodeCap(screen.coerceAtMost(2560), 8_000_000L)
    }
}

/**
 * Smallest power-of-two sample size whose decoded image fits [cap].
 * Pure and unit-tested. Unknown bounds (<= 0) sample by 1.
 */
fun viewerSampleSize(
    sourceWidth: Int,
    sourceHeight: Int,
    cap: ViewerDecodeCap
): Int {
    if (sourceWidth <= 0 || sourceHeight <= 0) return 1
    var sample = 1
    while (true) {
        val w = sourceWidth / sample
        val h = sourceHeight / sample
        if (maxOf(w, h) <= cap.maxDimension &&
            w.toLong() * h.toLong() <= cap.maxPixels
        ) return sample
        sample *= 2
    }
}

/**
 * Keys to evict from the viewer bitmap cache: keep the [keep] most
 * recent entries (current + neighbors), evict the rest oldest-first.
 * [keysOldestFirst] is insertion/access order. Pure, unit-tested.
 */
fun viewerCacheEvictions(keysOldestFirst: List<String>, keep: Int): List<String> =
    if (keysOldestFirst.size <= keep) emptyList()
    else keysOldestFirst.take(keysOldestFirst.size - keep)

/**
 * Small dedicated cache for viewer bitmaps so a few 16 MP photos do
 * not evict every grid thumbnail from [ThumbnailCache]. Holds the
 * current photo plus its neighbors (max [MAX_ENTRIES] entries,
 * access-ordered). Bitmaps are not recycled on eviction — Compose may
 * still be drawing one during a page transition; GC reclaims them.
 */
object ViewerBitmapCache {
    const val MAX_ENTRIES = 4

    private val entries = LinkedHashMap<String, Bitmap>(8, 0.75f, true)

    @Synchronized
    fun get(key: String): Bitmap? = entries[key]

    @Synchronized
    fun put(key: String, bitmap: Bitmap) {
        entries[key] = bitmap
        viewerCacheEvictions(entries.keys.toList(), MAX_ENTRIES)
            .forEach { entries.remove(it) }
    }

    @Synchronized
    fun clear() = entries.clear()
}

// Current-photo decodes never queue behind neighbor preloads: separate
// gates, neighbors strictly one at a time.
private val currentDecodeSemaphore = Semaphore(1)
private val neighborDecodeSemaphore = Semaphore(1)

/**
 * Decode [item] at [cap], through [ViewerBitmapCache]. Returns null
 * only when every strategy fails (caller keeps the preview).
 * The decode runs NonCancellable and always caches its result: pager
 * settle flips isCurrent and cancels the caller mid-decode, and a
 * discarded result left the photo stuck on the blurry preview.
 */
suspend fun loadViewerBitmap(
    context: Context,
    item: MediaItem,
    cap: ViewerDecodeCap,
    isCurrent: Boolean
): Bitmap? {
    val key = item.thumbnailKey(cap.maxDimension)
    ViewerBitmapCache.get(key)?.let { return it }
    val semaphore =
        if (isCurrent) currentDecodeSemaphore else neighborDecodeSemaphore
    // NonCancellable: the pager flips isCurrent during settle, which
    // cancels the loading effect mid-decode. The decode must still
    // finish and cache, or the sharp bitmap is discarded and the
    // retry queues behind a decode whose result was thrown away —
    // the photo then stays on the blurry preview.
    return withContext(NonCancellable) {
        semaphore.withPermit {
            ViewerBitmapCache.get(key)?.let { return@withPermit it }
            val bitmap = withContext(Dispatchers.IO) {
                decodeViewerBitmap(context.applicationContext, item.uri, cap)
            }
            if (bitmap != null) {
                ViewerBitmapCache.put(key, bitmap)
                Log.d(
                    "GalleryViewer",
                    "sharp ${item.name}: ${bitmap.width}x${bitmap.height} " +
                        "cap=${cap.maxDimension} current=$isCurrent"
                )
            } else {
                Log.d("GalleryViewer", "sharp decode failed: ${item.name}")
            }
            bitmap
        }
    }
}

private fun decodeViewerBitmap(
    context: Context,
    uri: Uri,
    cap: ViewerDecodeCap
): Bitmap? {
    // Retry ladder: full cap, then half cap (OOM / decoder limits),
    // then the old MediaStore thumbnail as last resort.
    var attemptCap = cap
    repeat(2) {
        try {
            decodeOriginal(context, uri, attemptCap)?.let { return it }
        } catch (e: OutOfMemoryError) {
            // Fall through to the smaller attempt.
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Corrupt/unsupported (some HEIC/RAW): try smaller, then
            // loadThumbnail below, which handles more formats.
        }
        attemptCap = ViewerDecodeCap(
            (attemptCap.maxDimension / 2).coerceAtLeast(720),
            (attemptCap.maxPixels / 4).coerceAtLeast(1_000_000L)
        )
    }
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(
                uri, Size(cap.maxDimension, cap.maxDimension), null
            )
        } else {
            null
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }
}

private fun decodeOriginal(
    context: Context,
    uri: Uri,
    cap: ViewerDecodeCap
): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    } ?: return null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val options = BitmapFactory.Options().apply {
        inSampleSize = viewerSampleSize(bounds.outWidth, bounds.outHeight, cap)
        // HARDWARE bitmaps cannot be read back / transformed by Matrix
        // on all paths; ARGB_8888 is the safe viewer config.
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null

    val orientation = try {
        resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (e: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }
    return applyExifOrientation(decoded, orientation)
}

/** Rotate/flip [bitmap] per EXIF [orientation]; returns it unchanged
 *  for normal/unknown orientation. */
fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f); matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f); matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        else -> return bitmap
    }
    return try {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    } catch (e: OutOfMemoryError) {
        bitmap
    }
}
