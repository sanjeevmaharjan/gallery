package com.sanjeevmaharjan.gallery

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.mock

class GalleryLogicTest {

    private fun item(
        id: Long,
        name: String,
        bucketId: Long = 1,
        bucketName: String = "Camera",
        date: Long = id,
        size: Long = id * 10
    ) = MediaItem(
        id = id,
        uri = mock(Uri::class.java),
        name = name,
        bucketId = bucketId,
        bucketName = bucketName,
        dateTakenMillis = date,
        isVideo = false,
        sizeBytes = size
    )

    @Test
    fun `default sort feeds newest first for reverse masonry`() {
        val items = listOf(item(1, "a.jpg", date = 100), item(2, "b.jpg", date = 300),
            item(3, "c.jpg", date = 200))
        assertEquals(
            listOf(2L, 3L, 1L),
            sortForMasonry(items, SortOption.DATE_NEWEST_AT_BOTTOM).map { it.id }
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            sortForMasonry(items, SortOption.DATE_OLDEST_AT_BOTTOM).map { it.id }
        )
    }

    @Test
    fun `name sort feeds Z to A so it reads A to Z top to bottom`() {
        val items = listOf(item(1, "apple.jpg"), item(2, "Zebra.jpg"), item(3, "mango.jpg"))
        assertEquals(
            listOf("Zebra.jpg", "mango.jpg", "apple.jpg"),
            sortForMasonry(items, SortOption.NAME_A_TO_Z).map { it.name }
        )
    }

    @Test
    fun `size sort feeds largest first`() {
        val items = listOf(item(1, "a", size = 5), item(2, "b", size = 50),
            item(3, "c", size = 20))
        assertEquals(
            listOf(2L, 3L, 1L),
            sortForMasonry(items, SortOption.SIZE_LARGEST_AT_BOTTOM).map { it.id }
        )
    }

    @Test
    fun `viewer sequence follows masonry reading order for every sort`() {
        val items = listOf(
            item(1, "a.jpg", date = 100, size = 5),
            item(2, "b.jpg", date = 300, size = 50),
            item(3, "c.jpg", date = 200, size = 20)
        )
        // Default: reads oldest (top) -> newest (bottom).
        val feed = sortForMasonry(items, SortOption.DATE_NEWEST_AT_BOTTOM)
        // Tapping newest (feed index 0, bottom of grid) opens last;
        // swipe-left neighbor before it is the next-older photo.
        val (seq, start) = viewerSequence(feed, 0, reverseLayout = true)
        assertEquals(listOf(1L, 3L, 2L), seq.map { it.id })
        assertEquals(2, start)
        assertEquals(2L, seq[start].id)
        // Tapping oldest (feed last, top) opens first.
        val (seq2, start2) = viewerSequence(
            feed, feed.lastIndex, reverseLayout = true
        )
        assertEquals(0, start2)
        assertEquals(1L, seq2[start2].id)
        // Name sort reads A -> Z in the viewer too.
        val nameFeed = sortForMasonry(items, SortOption.NAME_A_TO_Z)
        val (nameSeq, _) = viewerSequence(nameFeed, 0, reverseLayout = true)
        assertEquals(
            listOf("a.jpg", "b.jpg", "c.jpg"), nameSeq.map { it.name }
        )
    }

    @Test
    fun `viewer sequence passes non-reversed grids through unchanged`() {
        val items = listOf(item(1, "a"), item(2, "b"), item(3, "c"))
        val (seq, start) = viewerSequence(items, 1, reverseLayout = false)
        assertEquals(listOf(1L, 2L, 3L), seq.map { it.id })
        assertEquals(1, start)
        // Out-of-range taps clamp instead of crashing.
        assertEquals(2, viewerSequence(items, 99, false).second)
        assertEquals(0, viewerSequence(emptyList(), 0, true).second)
    }

    @Test
    fun `search matches name and folder case-insensitively`() {
        val items = listOf(
            item(1, "IMG_cat.jpg"),
            item(2, "IMG_dog.jpg", bucketName = "WhatsApp"),
            item(3, "Screenshot.png", bucketName = "Screenshots")
        )
        assertEquals(listOf(1L), filterBySearch(items, "CAT").map { it.id })
        assertEquals(listOf(2L), filterBySearch(items, "whatsapp").map { it.id })
        assertEquals(3, filterBySearch(items, "  ").size)
        assertEquals(0, filterBySearch(items, "zzz").size)
    }

    @Test
    fun `toggle selection and favorites`() {
        assertEquals(setOf("a"), toggleSelection(emptySet(), "a"))
        assertEquals(emptySet<String>(), toggleSelection(setOf("a"), "a"))
        assertEquals(setOf("a", "b"), toggleFavorite(setOf("a"), "b"))
        assertEquals(setOf("b"), toggleFavorite(setOf("a", "b"), "a"))
    }

    @Test
    fun `hidden folders are excluded`() {
        val items = listOf(
            item(1, "a", bucketId = 10),
            item(2, "b", bucketId = 20, bucketName = "Screenshots")
        )
        assertEquals(listOf(1L), excludeHiddenFolders(items, setOf(20L)).map { it.id })
        val folders = groupIntoFolders(items)
        assertEquals(listOf(10L), visibleFolders(folders, setOf(20L)).map { it.bucketId })
    }

    @Test
    fun `rename keeps extension and rejects paths`() {
        assertEquals("beach.jpg", sanitizedRename("IMG_1.jpg", "beach"))
        assertEquals("beach.png", sanitizedRename("IMG_1.jpg", "beach.png"))
        assertEquals("beach", sanitizedRename("noext", "beach"))
        assertNull(sanitizedRename("IMG_1.jpg", "  "))
        assertNull(sanitizedRename("IMG_1.jpg", "a/b"))
    }

    @Test
    fun `slideshow wraps`() {
        assertEquals(1, nextSlideshowIndex(0, 3))
        assertEquals(0, nextSlideshowIndex(2, 3))
        assertEquals(0, nextSlideshowIndex(0, 0))
    }

    @Test
    fun `center crop rect`() {
        // 400x200 (2:1) to square -> 200x200 centered.
        assertEquals(
            listOf(100, 0, 200, 200),
            centerCropRect(400, 200, 1f).toList()
        )
        // 200x400 to 16:9 -> full width, height 112, centered vertically.
        val rect = centerCropRect(200, 400, 16f / 9f)
        assertEquals(0, rect[0])
        assertEquals(200, rect[2])
        assertEquals(112, rect[3])
    }
}

// --- Fast-scroll bar / bubble / viewer-swipe tests (separate class so the
// --- original file above stays untouched in structure) ---

class ScrollbarLogicTest {

    private fun item(
        id: Long = 1,
        name: String = "IMG_1.jpg",
        date: Long = 0,
        size: Long = 0
    ) = MediaItem(
        id = id,
        uri = mock(Uri::class.java),
        name = name,
        bucketId = 1,
        bucketName = "Camera",
        dateTakenMillis = date,
        isVideo = false,
        sizeBytes = size
    )

    @Test
    fun `reverse masonry thumb bottom at newest top at oldest`() {
        // 100 items, 10 visible. At rest (newest at bottom): first = 0.
        assertEquals(1f, visualScrollFraction(0, 10, 100, reverseLayout = true))
        // Scrolled fully up to oldest: first = 90.
        assertEquals(0f, visualScrollFraction(90, 10, 100, reverseLayout = true))
        assertEquals(0.5f, visualScrollFraction(45, 10, 100, reverseLayout = true))
    }

    @Test
    fun `normal grid thumb top at start bottom at end`() {
        assertEquals(0f, visualScrollFraction(0, 10, 100, reverseLayout = false))
        assertEquals(1f, visualScrollFraction(90, 10, 100, reverseLayout = false))
    }

    @Test
    fun `fraction to index round trips in both layouts`() {
        for (reverse in listOf(true, false)) {
            for (first in listOf(0, 9, 45, 90)) {
                val fraction = visualScrollFraction(first, 10, 100, reverse)
                assertEquals(
                    first,
                    firstVisibleIndexForFraction(fraction, 10, 100, reverse)
                )
            }
        }
        // Dragging thumb to top in reverse masonry seeks oldest (max index);
        // to bottom seeks newest (index 0).
        assertEquals(90, firstVisibleIndexForFraction(0f, 10, 100, reverseLayout = true))
        assertEquals(0, firstVisibleIndexForFraction(1f, 10, 100, reverseLayout = true))
        // Out-of-range fractions clamp.
        assertEquals(0, firstVisibleIndexForFraction(2f, 10, 100, reverseLayout = true))
        assertEquals(90, firstVisibleIndexForFraction(-1f, 10, 100, reverseLayout = true))
    }

    @Test
    fun `everything fits means no scroll range`() {
        assertEquals(1f, visualScrollFraction(0, 10, 5, reverseLayout = true))
        assertEquals(0f, visualScrollFraction(0, 10, 5, reverseLayout = false))
        assertEquals(0, firstVisibleIndexForFraction(0.5f, 10, 5, reverseLayout = true))
    }

    @Test
    fun `top visible index is the visually topmost item`() {
        // Reverse: first=0 (bottom edge) with 10 visible -> top edge is 9.
        assertEquals(9, topVisibleIndex(0, 10, 100, reverseLayout = true))
        assertEquals(99, topVisibleIndex(90, 10, 100, reverseLayout = true))
        assertEquals(0, topVisibleIndex(0, 10, 100, reverseLayout = false))
        assertEquals(90, topVisibleIndex(90, 10, 100, reverseLayout = false))
    }

    @Test
    fun `bubble label follows sort`() {
        // 2026-12-15 12:00 UTC; mid-month so any test timezone stays in Dec.
        val dec2026 = 1797336000000L
        val photo = item(name = "zebra.jpg", date = dec2026, size = 12_000_000)
        assertEquals(
            "Dec 2026",
            scrollBubbleLabel(photo, SortOption.DATE_NEWEST_AT_BOTTOM)
        )
        assertEquals(
            "Dec 2026",
            scrollBubbleLabel(photo, SortOption.DATE_OLDEST_AT_BOTTOM)
        )
        assertEquals("Z", scrollBubbleLabel(photo, SortOption.NAME_A_TO_Z))
        assertEquals(
            "10–25 MB",
            scrollBubbleLabel(photo, SortOption.SIZE_LARGEST_AT_BOTTOM)
        )
    }

    @Test
    fun `name and size bucket labels`() {
        assertEquals("A", nameBubbleLabel("apple.jpg"))
        assertEquals("#", nameBubbleLabel("2026-01-01.jpg"))
        assertEquals("#", nameBubbleLabel("  "))
        assertEquals("<1 MB", sizeBucketLabel(500_000))
        assertEquals("1–5 MB", sizeBucketLabel(1_000_000))
        assertEquals("5–10 MB", sizeBucketLabel(9_999_999))
        assertEquals("100–500 MB", sizeBucketLabel(250_000_000))
        assertEquals("500 MB–1 GB", sizeBucketLabel(750_000_000))
        assertEquals(">1 GB", sizeBucketLabel(2_000_000_000))
    }

    @Test
    fun `viewer vertical swipe map`() {
        val t = 100f
        assertEquals(
            ViewerSwipeAction.SHOW_INFO,
            viewerVerticalSwipeAction(-150f, infoVisible = false, zoomed = false, t)
        )
        assertEquals(
            ViewerSwipeAction.HIDE_INFO,
            viewerVerticalSwipeAction(150f, infoVisible = true, zoomed = false, t)
        )
        assertEquals(
            ViewerSwipeAction.CLOSE,
            viewerVerticalSwipeAction(150f, infoVisible = false, zoomed = false, t)
        )
        assertEquals(
            ViewerSwipeAction.NONE,
            viewerVerticalSwipeAction(40f, infoVisible = false, zoomed = false, t)
        )
        // Zoomed: vertical drags pan the photo, never trigger actions.
        assertEquals(
            ViewerSwipeAction.NONE,
            viewerVerticalSwipeAction(-500f, infoVisible = false, zoomed = true, t)
        )
    }
}
