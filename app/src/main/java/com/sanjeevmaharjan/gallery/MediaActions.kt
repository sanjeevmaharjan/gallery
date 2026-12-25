package com.sanjeevmaharjan.gallery

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.File

/**
 * MediaStore write operations: trash/restore, rename, move, copy, saving
 * edited copies, and EXIF reading.
 *
 * On Android 11+ (API 30+) modifying media the app does not own needs a
 * system consent dialog: callers launch the [PendingIntent] returned by
 * [trashRequest]/[writeRequest] via StartIntentSenderForResult, then run
 * the actual update (rename/move) once the user approves. Trash/restore
 * take effect as soon as the user approves the request itself.
 */
object MediaActions {

    /** API 30+ consent request to trash (true) or restore (false) items. */
    fun trashRequest(context: Context, items: List<MediaItem>, trash: Boolean): PendingIntent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createTrashRequest(
                context.contentResolver, items.map { it.uri }, trash
            )
        } else null

    /** API 30+ consent request to permanently delete (e.g. from trash). */
    fun deleteRequest(context: Context, items: List<MediaItem>): PendingIntent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createDeleteRequest(
                context.contentResolver, items.map { it.uri }
            )
        } else null

    /** API 30+ consent request to modify (rename/move) items. */
    fun writeRequest(context: Context, items: List<MediaItem>): PendingIntent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createWriteRequest(
                context.contentResolver, items.map { it.uri }
            )
        } else null

    /** Pre-API-30 fallback: delete directly. Returns how many were deleted. */
    fun deleteDirectly(context: Context, items: List<MediaItem>): Int =
        items.count { item ->
            runCatching { context.contentResolver.delete(item.uri, null, null) }
                .getOrDefault(0) > 0
        }

    fun rename(context: Context, item: MediaItem, newName: String): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
        }
        return runCatching {
            context.contentResolver.update(item.uri, values, null, null) > 0
        }.getOrDefault(false)
    }

    /**
     * Move = change RELATIVE_PATH (API 29+). [relativePath] is like
     * "Pictures/Camera". Returns how many items moved.
     */
    fun move(context: Context, items: List<MediaItem>, relativePath: String): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        return items.count { item ->
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            }
            runCatching {
                context.contentResolver.update(item.uri, values, null, null) > 0
            }.getOrDefault(false)
        }
    }

    /** Copy bytes into a new MediaStore entry under [relativePath]. */
    fun copy(context: Context, items: List<MediaItem>, relativePath: String): Int =
        items.count { item -> copyOne(context, item, relativePath) }

    private fun copyOne(context: Context, item: MediaItem, relativePath: String): Boolean {
        val collection = if (item.isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
            if (item.mimeType.isNotEmpty()) {
                put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val target = resolver.insert(collection, values) ?: return false
        val ok = runCatching {
            resolver.openInputStream(item.uri)?.use { input ->
                resolver.openOutputStream(target)?.use { output ->
                    input.copyTo(output)
                } ?: error("no output stream")
            } ?: error("no input stream")
            true
        }.getOrDefault(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, if (ok) 0 else 1)
            }
            runCatching { resolver.update(target, done, null, null) }
        }
        if (!ok) runCatching { resolver.delete(target, null, null) }
        return ok
    }

    /** Save an edited bitmap as a new JPEG in Pictures/GalleryEdited. */
    fun saveEditedBitmap(context: Context, bitmap: Bitmap, baseName: String): Boolean {
        val name = baseName.substringBeforeLast('.') + "_edited.jpg"
        return saveBitmapToMediaStore(context, bitmap, name, "Pictures/GalleryEdited")
    }

    /** Save a restored vault photo back to Pictures/GalleryVault. */
    fun saveRestoredBitmap(context: Context, bitmap: Bitmap, name: String): Boolean =
        saveBitmapToMediaStore(context, bitmap, name, "Pictures/GalleryVault")

    /** Save restored vault bytes (any type) back to Pictures/GalleryVault. */
    fun saveRestoredBytes(
        context: Context,
        bytes: ByteArray,
        name: String,
        mimeType: String,
        isVideo: Boolean
    ): Boolean {
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            if (mimeType.isNotEmpty()) put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/GalleryVault")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val target = resolver.insert(collection, values) ?: return false
        val ok = runCatching {
            resolver.openOutputStream(target)?.use { it.write(bytes) }
                ?: error("no output stream")
            true
        }.getOrDefault(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, if (ok) 0 else 1)
            }
            runCatching { resolver.update(target, done, null, null) }
        }
        if (!ok) runCatching { resolver.delete(target, null, null) }
        return ok
    }

    private fun saveBitmapToMediaStore(
        context: Context,
        bitmap: Bitmap,
        name: String,
        relativePath: String
    ): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val target = resolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ) ?: return false
        val ok = runCatching {
            resolver.openOutputStream(target)?.use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
            } ?: error("no output stream")
            true
        }.getOrDefault(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, if (ok) 0 else 1)
            }
            runCatching { resolver.update(target, done, null, null) }
        }
        if (!ok) runCatching { resolver.delete(target, null, null) }
        return ok
    }

    /**
     * GPS coordinates from EXIF, or null when absent/redacted. Android
     * redacts location unless ACCESS_MEDIA_LOCATION is granted.
     */
    fun readLatLong(context: Context, item: MediaItem): GeoPoint? {
        if (item.isVideo) return null
        return runCatching {
            // Without setRequireOriginal, Android redacts GPS EXIF
            // even when ACCESS_MEDIA_LOCATION is granted.
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.setRequireOriginal(item.uri)
            } else {
                item.uri
            }
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).latLong?.let { (lat, lon) ->
                    GeoPoint(lat, lon)
                }
            }
        }.getOrNull()
    }

    /** EXIF summary lines for the info panel; empty when unavailable. */
    fun readExifLines(context: Context, item: MediaItem): List<String> {
        if (item.isVideo) return emptyList()
        return runCatching {
            context.contentResolver.openInputStream(item.uri)?.use { input ->
                val exif = ExifInterface(input)
                val lines = mutableListOf<String>()
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                val camera = listOfNotNull(make, model).joinToString(" ").trim()
                if (camera.isNotEmpty()) lines += "Camera: $camera"
                exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
                    ?.let { lines += "ISO: $it" }
                exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                    ?.let { lines += "Aperture: f/$it" }
                exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                    ?.let { lines += "Exposure: ${it}s" }
                exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
                    ?.let { lines += "Focal length: $it" }
                exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?.let { lines += "EXIF date: $it" }
                // GPS is redacted by Android unless ACCESS_MEDIA_LOCATION is
                // granted; latLong is null in that case.
                exif.latLong?.let { (lat, lon) ->
                    lines += "Location: %.5f, %.5f".format(lat, lon)
                }
                lines
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }
}

/** Relative path for a destination folder name under Pictures/. */
fun destinationRelativePath(folderName: String): String =
    "Pictures/" + folderName.trim().trim('/')

/** Existing folder relative paths derived from items, for move/copy targets. */
fun knownRelativePaths(items: List<MediaItem>): List<String> =
    items.mapNotNull { it.relativePath?.trim('/') }
        .filter { it.isNotEmpty() }
        .distinct()
        .sorted()

/** Scratch file helper kept for editor/vault temp work. */
fun galleryCacheFile(context: Context, name: String): File =
    File(context.cacheDir, name)
