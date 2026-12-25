package com.sanjeevmaharjan.gallery

/**
 * Pure, JVM-testable logic for search, sorting, selection, favorites,
 * hidden folders, rename validation, and slideshow position.
 *
 * Sort note: the masonry grid uses reverseLayout, so the list fed to it is
 * the reverse of what you read top-to-bottom. [sortForMasonry] returns the
 * feed order; e.g. DATE_NEWEST_AT_BOTTOM feeds newest-first and reads
 * oldest (top) -> newest (bottom), the app's default.
 */
enum class SortOption(val label: String) {
    DATE_NEWEST_AT_BOTTOM("Date: newest at bottom"),
    DATE_OLDEST_AT_BOTTOM("Date: oldest at bottom"),
    NAME_A_TO_Z("Name: A to Z"),
    SIZE_LARGEST_AT_BOTTOM("Size: largest at bottom")
}

fun sortForMasonry(items: List<MediaItem>, option: SortOption): List<MediaItem> =
    when (option) {
        // Feed newest-first; reverseLayout shows it ascending top -> bottom.
        SortOption.DATE_NEWEST_AT_BOTTOM ->
            items.sortedByDescending { it.dateTakenMillis }
        SortOption.DATE_OLDEST_AT_BOTTOM ->
            items.sortedBy { it.dateTakenMillis }
        // Feed Z -> A so it reads A (top) -> Z (bottom).
        SortOption.NAME_A_TO_Z ->
            items.sortedByDescending { it.name.lowercase() }
        SortOption.SIZE_LARGEST_AT_BOTTOM ->
            items.sortedByDescending { it.sizeBytes }
    }

/** Case-insensitive match on file name or folder name. Blank query = all. */
fun filterBySearch(items: List<MediaItem>, query: String): List<MediaItem> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return items
    return items.filter {
        it.name.lowercase().contains(q) || it.bucketName.lowercase().contains(q)
    }
}

/** Stable identity for favorites/selection: the content URI string. */
fun MediaItem.key(): String = uri.toString()

fun toggleSelection(selected: Set<String>, key: String): Set<String> =
    if (key in selected) selected - key else selected + key

fun toggleFavorite(favorites: Set<String>, key: String): Set<String> =
    if (key in favorites) favorites - key else favorites + key

/** Items whose folder is not hidden. */
fun excludeHiddenFolders(
    items: List<MediaItem>,
    hiddenBucketIds: Set<Long>
): List<MediaItem> = items.filter { it.bucketId !in hiddenBucketIds }

fun visibleFolders(
    folders: List<MediaFolder>,
    hiddenBucketIds: Set<Long>
): List<MediaFolder> = folders.filter { it.bucketId !in hiddenBucketIds }

/**
 * Validates a new display name, keeping the original extension when the
 * user does not type one. Returns null when invalid (blank or path chars).
 */
fun sanitizedRename(originalName: String, typed: String): String? {
    val name = typed.trim()
    if (name.isEmpty() || name.contains('/') || name.contains('\\')) return null
    val originalExt = originalName.substringAfterLast('.', "")
    val hasExt = name.contains('.') && name.substringAfterLast('.').isNotEmpty()
    return if (!hasExt && originalExt.isNotEmpty()) "$name.$originalExt" else name
}

/** Next slideshow index, wrapping to the start. */
fun nextSlideshowIndex(current: Int, count: Int): Int =
    if (count <= 0) 0 else (current + 1) % count

/** Center-crop rectangle (x, y, width, height) for a target aspect ratio. */
fun centerCropRect(
    srcWidth: Int,
    srcHeight: Int,
    targetAspect: Float
): IntArray {
    if (srcWidth <= 0 || srcHeight <= 0 || targetAspect <= 0f) {
        return intArrayOf(0, 0, maxOf(srcWidth, 0), maxOf(srcHeight, 0))
    }
    val srcAspect = srcWidth.toFloat() / srcHeight
    return if (srcAspect > targetAspect) {
        val w = (srcHeight * targetAspect).toInt().coerceIn(1, srcWidth)
        intArrayOf((srcWidth - w) / 2, 0, w, srcHeight)
    } else {
        val h = (srcWidth / targetAspect).toInt().coerceIn(1, srcHeight)
        intArrayOf(0, (srcHeight - h) / 2, srcWidth, h)
    }
}
