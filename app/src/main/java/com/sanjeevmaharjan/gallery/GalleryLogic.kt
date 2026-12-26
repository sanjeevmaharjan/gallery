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

/**
 * Viewer sequence for a grid tap: the items in the grid's visual
 * reading order (top-to-bottom, left-to-right) plus the tapped item's
 * index in that order, so swipe-left = next item in reading order and
 * the "X of Y" counter matches the grid position.
 *
 * The masonry uses reverseLayout, so its feed list is the reverse of
 * reading order; handing the feed list straight to the viewer made
 * swiping run backwards through the grid. Non-reversed grids (folder
 * grid, map cluster row) pass through unchanged.
 */
fun viewerSequence(
    gridItems: List<MediaItem>,
    tappedIndex: Int,
    reverseLayout: Boolean
): Pair<List<MediaItem>, Int> {
    if (gridItems.isEmpty()) return gridItems to 0
    val index = tappedIndex.coerceIn(0, gridItems.lastIndex)
    return if (reverseLayout) {
        gridItems.reversed() to (gridItems.lastIndex - index)
    } else {
        gridItems to index
    }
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

// ---------------------------------------------------------------------------
// Fast-scroll bar math + bubble labels
//
// Visual fraction convention: 0f = thumb at the TOP of the track (start of
// what you read top-to-bottom), 1f = thumb at the BOTTOM (end). This is
// independent of feed order; [reverseLayout] translates between the two.
//
// Masonry is reverseLayout with the feed reversed vs. reading order (e.g.
// newest-first feed reads oldest-at-top -> newest-at-bottom). In a reversed
// lazy grid, firstVisibleItemIndex is the smallest feed index on screen,
// which sits at the BOTTOM edge; the visually topmost item is
// firstVisible + visibleCount - 1. At rest on the newest photos,
// firstVisible = 0 and the thumb must be at the bottom (fraction 1). After
// scrolling up to the oldest photos, firstVisible is maximal and the thumb
// must be at the top (fraction 0). Dragging the thumb up therefore seeks
// towards larger feed indices = older photos. In a normal (non-reversed)
// grid the mapping is the straightforward one.
// ---------------------------------------------------------------------------

/** Largest meaningful firstVisibleItemIndex given how many items fit. */
private fun maxFirstVisibleIndex(totalCount: Int, visibleCount: Int): Int =
    (totalCount - visibleCount.coerceAtLeast(1)).coerceAtLeast(0)

/** Visual thumb fraction (0 top .. 1 bottom) for a scroll position. */
fun visualScrollFraction(
    firstVisibleIndex: Int,
    visibleCount: Int,
    totalCount: Int,
    reverseLayout: Boolean
): Float {
    val maxFirst = maxFirstVisibleIndex(totalCount, visibleCount)
    if (maxFirst <= 0) return if (reverseLayout) 1f else 0f
    val progress = (firstVisibleIndex.coerceIn(0, maxFirst)).toFloat() / maxFirst
    return if (reverseLayout) 1f - progress else progress
}

/** Feed index to scrollToItem() for a dragged thumb [fraction]. */
fun firstVisibleIndexForFraction(
    fraction: Float,
    visibleCount: Int,
    totalCount: Int,
    reverseLayout: Boolean
): Int {
    val maxFirst = maxFirstVisibleIndex(totalCount, visibleCount)
    val f = fraction.coerceIn(0f, 1f)
    val progress = if (reverseLayout) 1f - f else f
    return (progress * maxFirst).toInt().coerceIn(0, maxFirst)
}

/**
 * Feed index of the item at the visually TOP edge of the viewport — the one
 * the bubble label describes, so the label matches what the eye lands on.
 */
fun topVisibleIndex(
    firstVisibleIndex: Int,
    visibleCount: Int,
    totalCount: Int,
    reverseLayout: Boolean
): Int {
    if (totalCount <= 0) return 0
    val index = if (reverseLayout) {
        firstVisibleIndex + visibleCount.coerceAtLeast(1) - 1
    } else {
        firstVisibleIndex
    }
    return index.coerceIn(0, totalCount - 1)
}

/** Bubble label for the item at the top edge, meaningful for the sort. */
fun scrollBubbleLabel(item: MediaItem, sort: SortOption): String = when (sort) {
    SortOption.DATE_NEWEST_AT_BOTTOM, SortOption.DATE_OLDEST_AT_BOTTOM ->
        java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.US)
            .format(java.util.Date(item.dateTakenMillis))
    SortOption.NAME_A_TO_Z -> nameBubbleLabel(item.name)
    SortOption.SIZE_LARGEST_AT_BOTTOM -> sizeBucketLabel(item.sizeBytes)
}

/** First letter for alphabet scroll; "#" for names not starting A-Z. */
fun nameBubbleLabel(name: String): String {
    val first = name.trim().firstOrNull() ?: return "#"
    return if (first.isLetter()) first.uppercaseChar().toString() else "#"
}

/** Coarse size range for size scroll, e.g. "10–25 MB". */
fun sizeBucketLabel(bytes: Long): String {
    val mb = bytes / 1_000_000.0
    return when {
        mb < 1 -> "<1 MB"
        mb < 5 -> "1–5 MB"
        mb < 10 -> "5–10 MB"
        mb < 25 -> "10–25 MB"
        mb < 50 -> "25–50 MB"
        mb < 100 -> "50–100 MB"
        mb < 500 -> "100–500 MB"
        mb < 1000 -> "500 MB–1 GB"
        else -> ">1 GB"
    }
}

// ---------------------------------------------------------------------------
// Viewer vertical-swipe gesture map (only when not zoomed):
//   swipe up                 -> show info / nerd stats
//   swipe down, info showing -> hide info
//   swipe down, info hidden  -> close viewer back to the grid
// Horizontal swipes belong to the pager; pinch/pan belong to zoom.
// ---------------------------------------------------------------------------

enum class ViewerSwipeAction { SHOW_INFO, HIDE_INFO, CLOSE, NONE }

/** [totalDragY] is accumulated drag in px: negative = finger moved up. */
fun viewerVerticalSwipeAction(
    totalDragY: Float,
    infoVisible: Boolean,
    zoomed: Boolean,
    thresholdPx: Float
): ViewerSwipeAction = when {
    zoomed -> ViewerSwipeAction.NONE
    totalDragY <= -thresholdPx -> ViewerSwipeAction.SHOW_INFO
    totalDragY >= thresholdPx ->
        if (infoVisible) ViewerSwipeAction.HIDE_INFO else ViewerSwipeAction.CLOSE
    else -> ViewerSwipeAction.NONE
}

/**
 * Pager snap threshold: fraction of a page a drag must cover (without
 * fling velocity) to change page. Compose's default is 0.5, so a
 * quick short swipe that stops before halfway snapped back and felt
 * like "next/prev sometimes does nothing". 0.18 makes short deliberate
 * swipes page while still ignoring accidental nudges.
 */
const val VIEWER_PAGER_SNAP_THRESHOLD = 0.18f

/**
 * Direction arbitration for the viewer's vertical (info/close) drag:
 * it may only claim the gesture when movement is clearly vertical.
 * Diagonal quick swipes used to be claimed by the vertical detector,
 * starving the pager. Returns true when the vertical drag owns it.
 */
fun viewerDragIsVertical(totalDragX: Float, totalDragY: Float): Boolean =
    kotlin.math.abs(totalDragY) > kotlin.math.abs(totalDragX) * 1.4f

/**
 * Pinching back to near 1x snaps fully to 1x. Without this, scale
 * could rest at e.g. 1.03, which counted as "zoomed", disabled pager
 * scrolling, and made horizontal swipes pan a barely-zoomed photo
 * instead of changing page.
 */
fun viewerSnappedScale(scale: Float): Float =
    if (scale < 1.08f) 1f else scale

// ---------------------------------------------------------------------------
// Hide-on-scroll tab bar + immersive viewer chrome (pure, testable)
//
// Scroll deltas are finger movement in px (nested-scroll convention):
// deltaY < 0 = finger moves up, deltaY > 0 = finger moves down.
// [hideSign] says which finger direction means "browsing through pics":
//   normal grids (folder grid, folders): finger up (-1) browses forward
//   reversed masonry (newest at bottom): finger down (+1) browses to older
// Browsing past [thresholdPx] accumulated hides the bar; reversing past the
// same small threshold brings it back — no need to scroll to an end.
// Direction changes reset the accumulator so jitter never toggles it.
// ---------------------------------------------------------------------------

data class HideOnScrollState(
    val visible: Boolean = true,
    val accumulatedPx: Float = 0f
)

fun nextHideOnScroll(
    state: HideOnScrollState,
    deltaYPx: Float,
    hideSign: Float,
    thresholdPx: Float
): HideOnScrollState {
    if (hideSign == 0f || deltaYPx == 0f || thresholdPx <= 0f) return state
    val browsing = deltaYPx * hideSign // >0 browsing, <0 reversing
    val accumulated = when {
        browsing > 0f && state.accumulatedPx >= 0f ->
            state.accumulatedPx + browsing
        browsing < 0f && state.accumulatedPx <= 0f ->
            state.accumulatedPx + browsing
        else -> browsing // direction changed: start over
    }
    return when {
        state.visible && accumulated >= thresholdPx ->
            HideOnScrollState(visible = false, accumulatedPx = 0f)
        !state.visible && accumulated <= -thresholdPx ->
            HideOnScrollState(visible = true, accumulatedPx = 0f)
        else -> state.copy(accumulatedPx = accumulated)
    }
}

/** What a tap on the viewer preview does, given current chrome/info. */
enum class ViewerTapAction { HIDE_INFO, SHOW_CHROME, HIDE_CHROME }

fun viewerTapAction(chromeVisible: Boolean, infoVisible: Boolean): ViewerTapAction =
    when {
        infoVisible -> ViewerTapAction.HIDE_INFO
        chromeVisible -> ViewerTapAction.HIDE_CHROME
        else -> ViewerTapAction.SHOW_CHROME
    }

// ---------------------------------------------------------------------------
// App-wide gestures (pure mapping logic)
//
// Tab swipe: on Photos/Secondary/More, swipe left = next tab, swipe right
// = previous tab (order Photos -> Secondary -> More), past a threshold.
// Pinch in masonry: spread (zoom > 1) = larger thumbnails, pinch in =
// smaller, stepping through the persisted grid-density setting.
// ---------------------------------------------------------------------------

fun nextTabOnSwipe(
    currentTab: String,
    totalDragXPx: Float,
    thresholdPx: Float
): String {
    val order = listOf("Photos", "Secondary", "More")
    val index = order.indexOf(currentTab)
    if (index < 0 || thresholdPx <= 0f) return currentTab
    return when {
        totalDragXPx <= -thresholdPx ->
            order[(index + 1).coerceAtMost(order.lastIndex)]
        totalDragXPx >= thresholdPx ->
            order[(index - 1).coerceAtLeast(0)]
        else -> currentTab
    }
}

/** Density step for a pinch: spread grows thumbs, pinch shrinks them. */
fun nextGridDensity(
    current: GridDensityOption,
    accumulatedZoom: Float
): GridDensityOption = when {
    accumulatedZoom >= 1.25f -> when (current) {
        GridDensityOption.COMPACT -> GridDensityOption.COMFORTABLE
        GridDensityOption.COMFORTABLE -> GridDensityOption.LARGE
        GridDensityOption.LARGE -> GridDensityOption.LARGE
    }
    accumulatedZoom <= 0.8f -> when (current) {
        GridDensityOption.LARGE -> GridDensityOption.COMFORTABLE
        GridDensityOption.COMFORTABLE -> GridDensityOption.COMPACT
        GridDensityOption.COMPACT -> GridDensityOption.COMPACT
    }
    else -> current
}

// ---------------------------------------------------------------------------
// Offline map math: equirectangular projection, clustering, fit bounds.
// No tiles, no network — the map is a Canvas graticule + photo markers.
// ---------------------------------------------------------------------------

data class GeoPoint(val latitude: Double, val longitude: Double)

/** Normalized world coords: x 0..1 west->east, y 0..1 north->south. */
fun projectEquirectangular(point: GeoPoint): Pair<Double, Double> =
    ((point.longitude + 180.0) / 360.0).coerceIn(0.0, 1.0) to
        ((90.0 - point.latitude) / 180.0).coerceIn(0.0, 1.0)

data class GeoCluster<T>(
    val center: GeoPoint,
    val items: List<T>
)

/**
 * Groups items into grid cells of [cellDegrees] (derived from zoom so a
 * cell is roughly a fingertip on screen). Center is the mean position.
 */
fun <T> clusterGeoPoints(
    items: List<T>,
    pointOf: (T) -> GeoPoint,
    cellDegrees: Double
): List<GeoCluster<T>> {
    if (items.isEmpty() || cellDegrees <= 0.0) return emptyList()
    return items.groupBy { item ->
        val p = pointOf(item)
        val cellX = kotlin.math.floor((p.longitude + 180.0) / cellDegrees)
        val cellY = kotlin.math.floor((90.0 - p.latitude) / cellDegrees)
        cellX to cellY
    }.values.map { group ->
        val points = group.map(pointOf)
        GeoCluster(
            center = GeoPoint(
                latitude = points.map { it.latitude }.average(),
                longitude = points.map { it.longitude }.average()
            ),
            items = group
        )
    }
}

data class GeoBounds(
    val center: GeoPoint,
    val spanLatitude: Double,
    val spanLongitude: Double
)

/** Bounds covering all points, padded; minimum span keeps zoom sane. */
fun fitGeoBounds(points: List<GeoPoint>, paddingFraction: Double = 0.25): GeoBounds? {
    if (points.isEmpty()) return null
    val minLat = points.minOf { it.latitude }
    val maxLat = points.maxOf { it.latitude }
    val minLon = points.minOf { it.longitude }
    val maxLon = points.maxOf { it.longitude }
    val spanLat = ((maxLat - minLat) * (1.0 + paddingFraction))
        .coerceAtLeast(0.02)
    val spanLon = ((maxLon - minLon) * (1.0 + paddingFraction))
        .coerceAtLeast(0.02)
    return GeoBounds(
        center = GeoPoint(
            latitude = (minLat + maxLat) / 2.0,
            longitude = (minLon + maxLon) / 2.0
        ),
        spanLatitude = spanLat,
        spanLongitude = spanLon
    )
}

/** Graticule step (degrees) keeping lines at least ~64px apart. */
fun graticuleStepDegrees(pxPerDegree: Float): Double {
    val steps = listOf(
        0.001, 0.002, 0.005, 0.01, 0.02, 0.05, 0.1, 0.2, 0.5,
        1.0, 2.0, 5.0, 10.0, 15.0, 30.0, 45.0
    )
    return steps.firstOrNull { it * pxPerDegree >= 64.0 } ?: 45.0
}
