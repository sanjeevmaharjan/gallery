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
