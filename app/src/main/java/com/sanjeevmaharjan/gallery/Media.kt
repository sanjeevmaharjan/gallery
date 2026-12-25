package com.sanjeevmaharjan.gallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore

/** One photo or video from MediaStore. */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val bucketId: Long,
    val bucketName: String,
    val dateTakenMillis: Long,
    val isVideo: Boolean,
    val durationMillis: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val relativePath: String? = null
) {
    /** Width/height for masonry layout; square when unknown. */
    val aspectRatio: Float
        get() = if (width > 0 && height > 0)
            (width.toFloat() / height).coerceIn(0.5f, 2f) else 1f
}

/** A folder (MediaStore "bucket") with its items, newest first. */
data class MediaFolder(
    val bucketId: Long,
    val name: String,
    val items: List<MediaItem>
) {
    val cover: MediaItem get() = items.first()
    val count: Int get() = items.size
}

/**
 * Pure grouping logic, kept Android-free so it is unit-testable on the JVM.
 * Folders are sorted by their newest item, descending; items inside a folder
 * are sorted newest first. Blank bucket names become "Unknown".
 */
fun groupIntoFolders(items: List<MediaItem>): List<MediaFolder> =
    items
        .groupBy { it.bucketId }
        .map { (bucketId, bucketItems) ->
            val sorted = bucketItems.sortedByDescending { it.dateTakenMillis }
            MediaFolder(
                bucketId = bucketId,
                name = sorted.first().bucketName.ifBlank { "Unknown" },
                items = sorted
            )
        }
        .sortedByDescending { it.cover.dateTakenMillis }

/** Queries MediaStore for all images and videos visible to the app. */
object MediaRepository {

    /**
     * All images + videos, newest first.
     *
     * [onProgress], when given, is invoked on the calling (IO) thread
     * with partial newest-first lists while the cursors are still being
     * read — first after ~[FIRST_CHUNK] rows so a cache-less first open
     * can paint quickly, then every ~[NEXT_CHUNK] further rows. Partial
     * lists only ever grow and the returned list is the complete one;
     * callers that already painted from the disk index should pass null
     * so the UI never shrinks back to a partial list.
     */
    fun loadAll(
        context: Context,
        onProgress: ((List<MediaItem>) -> Unit)? = null
    ): List<MediaItem> {
        var lastPublished = 0
        fun maybePublish(partial: List<MediaItem>) {
            if (onProgress == null) return
            val due = if (lastPublished == 0) {
                partial.size >= FIRST_CHUNK
            } else {
                partial.size - lastPublished >= NEXT_CHUNK
            }
            if (due) {
                lastPublished = partial.size
                onProgress(partial.sortedByDescending { it.dateTakenMillis })
            }
        }
        val images = query(
            context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            isVideo = false,
            onChunk = if (onProgress == null) null
            else { partial: List<MediaItem> -> maybePublish(partial) }
        )
        val videos = query(
            context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            isVideo = true,
            onChunk = if (onProgress == null) null
            else { partial: List<MediaItem> -> maybePublish(images + partial) }
        )
        return (images + videos).sortedByDescending { it.dateTakenMillis }
    }

    private const val FIRST_CHUNK = 300
    private const val NEXT_CHUNK = 1500
    private const val CHUNK_ROWS = 300

    /**
     * Trashed items (Android 11+ MediaStore trash). Empty below API 30,
     * where the system has no trash. Android keeps trashed items ~30 days.
     */
    fun loadTrashed(context: Context): List<MediaItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val items = mutableListOf<MediaItem>()
        items += query(
            context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            isVideo = false, trashedOnly = true
        )
        items += query(
            context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            isVideo = true, trashedOnly = true
        )
        return items.sortedByDescending { it.dateTakenMillis }
    }

    private fun query(
        context: Context,
        collection: Uri,
        isVideo: Boolean,
        trashedOnly: Boolean = false,
        onChunk: ((List<MediaItem>) -> Unit)? = null
    ): List<MediaItem> {
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection += MediaStore.MediaColumns.RELATIVE_PATH
        }
        if (isVideo) projection += MediaStore.Video.Media.DURATION

        val sortOrder = "${MediaStore.MediaColumns.DATE_TAKEN} DESC"
        val result = mutableListOf<MediaItem>()

        val cursor = if (trashedOnly &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        ) {
            // QUERY_ARG_MATCH_TRASHED needs the Bundle query overload.
            val args = Bundle().apply {
                putInt(
                    MediaStore.QUERY_ARG_MATCH_TRASHED,
                    MediaStore.MATCH_ONLY
                )
                putStringArray(
                    android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS,
                    arrayOf(MediaStore.MediaColumns.DATE_TAKEN)
                )
                putInt(
                    android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION,
                    android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                )
            }
            runCatching {
                context.contentResolver.query(
                    collection, projection.toTypedArray(), args, null
                )
            }.getOrNull()
        } else {
            context.contentResolver.query(
                collection, projection.toTypedArray(), null, null, sortOrder
            )
        }
        cursor?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
                val bucketNameCol =
                    cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val takenCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val relativePathCol =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    } else -1
                val durationCol =
                    if (isVideo) cursor.getColumnIndex(MediaStore.Video.Media.DURATION) else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    // DATE_TAKEN is often 0 (screenshots, downloads); fall back to DATE_ADDED.
                    val taken = cursor.getLong(takenCol)
                    val dateMillis =
                        if (taken > 0) taken else cursor.getLong(addedCol) * 1000L
                    result += MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        name = cursor.getString(nameCol) ?: "Untitled",
                        bucketId = cursor.getLong(bucketIdCol),
                        bucketName = cursor.getString(bucketNameCol) ?: "",
                        dateTakenMillis = dateMillis,
                        isVideo = isVideo,
                        durationMillis = if (durationCol >= 0) cursor.getLong(durationCol) else 0L,
                        sizeBytes = cursor.getLong(sizeCol),
                        mimeType = cursor.getString(mimeCol) ?: "",
                        width = if (widthCol >= 0) cursor.getInt(widthCol) else 0,
                        height = if (heightCol >= 0) cursor.getInt(heightCol) else 0,
                        relativePath = if (relativePathCol >= 0) {
                            cursor.getString(relativePathCol)
                        } else null
                    )
                    // Hand out a snapshot copy at chunk boundaries; the
                    // caller decides which snapshots are worth painting.
                    if (onChunk != null && result.size % CHUNK_ROWS == 0) {
                        onChunk(result.toList())
                    }
                }
            }
        return result
    }

    /** Runtime permissions needed for the current Android version. */
    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+: also accept "limited access" (selected photos only),
            // otherwise choosing it leaves the app stuck on the permission screen.
            arrayOf(
                android.Manifest.permission.READ_MEDIA_IMAGES,
                android.Manifest.permission.READ_MEDIA_VIDEO,
                android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                android.Manifest.permission.READ_MEDIA_IMAGES,
                android.Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
}
