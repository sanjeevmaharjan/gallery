package com.sanjeevmaharjan.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsAndCacheTest {

    @Test
    fun `defaults are distraction-free with icon labels off`() {
        val defaults = GallerySettings()
        assertFalse(defaults.showIconLabels)
        assertEquals(IconSizeOption.MEDIUM, defaults.iconSize)
        assertEquals(GridDensityOption.COMFORTABLE, defaults.gridDensity)
        assertEquals(SortOption.DATE_NEWEST_AT_BOTTOM, defaults.defaultSort)
        assertEquals(3, defaults.slideshowSeconds)
        assertTrue(defaults.confirmBeforeDelete)
        assertFalse(defaults.videoAutoplay)
        assertTrue(defaults.showVideoBadges)
        assertEquals(250, defaults.thumbnailCacheMb)
        assertEquals(SecondaryTabOption.FOLDERS, defaults.secondaryTab)
        // Online map tiles: off and unasked until explicit consent.
        assertFalse(defaults.onlineMapTiles)
        assertFalse(defaults.onlineMapConsentAsked)
    }

    @Test
    fun `secondary tab choice persists and invalid falls back`() {
        val custom = GallerySettings(
            secondaryTab = SecondaryTabOption.FAVORITES
        )
        assertEquals(custom, GallerySettings.fromMap(custom.toMap()))
        val bad = mapOf(GallerySettings.KEY_SECONDARY_TAB to "TRASH")
        assertEquals(
            SecondaryTabOption.FOLDERS,
            GallerySettings.fromMap(bad).secondaryTab
        )
    }

    @Test
    fun `tab label shows when focused, or always when labels on`() {
        // Labels off (default): focused only.
        assertTrue(tabLabelVisible(selected = true, showIconLabels = false))
        assertFalse(tabLabelVisible(selected = false, showIconLabels = false))
        // Labels on: everything labeled.
        assertTrue(tabLabelVisible(selected = true, showIconLabels = true))
        assertTrue(tabLabelVisible(selected = false, showIconLabels = true))
    }

    @Test
    fun `settings round-trip through string map`() {
        val custom = GallerySettings(
            iconSize = IconSizeOption.LARGE,
            showIconLabels = true,
            gridDensity = GridDensityOption.COMPACT,
            defaultSort = SortOption.NAME_A_TO_Z,
            slideshowSeconds = 10,
            confirmBeforeDelete = false,
            videoAutoplay = true,
            showVideoBadges = false,
            thumbnailCacheMb = 500,
            secondaryTab = SecondaryTabOption.VAULT,
            onlineMapTiles = true,
            onlineMapConsentAsked = true
        )
        assertEquals(custom, GallerySettings.fromMap(custom.toMap()))
    }

    @Test
    fun `missing or invalid settings fall back to defaults`() {
        assertEquals(GallerySettings(), GallerySettings.fromMap(emptyMap()))
        val bad = mapOf(
            GallerySettings.KEY_ICON_SIZE to "HUGE",
            GallerySettings.KEY_SHOW_LABELS to "maybe",
            GallerySettings.KEY_SLIDESHOW_SECONDS to "7",
            GallerySettings.KEY_CACHE_MB to "42",
            GallerySettings.KEY_DEFAULT_SORT to null
        )
        assertEquals(GallerySettings(), GallerySettings.fromMap(bad))
    }

    @Test
    fun `cache key is stable and changes with file or size`() {
        val base = thumbnailCacheKey("content://media/1", 512, 1000, 123)
        assertEquals(base, thumbnailCacheKey("content://media/1", 512, 1000, 123))
        assertNotEquals(base, thumbnailCacheKey("content://media/2", 512, 1000, 123))
        assertNotEquals(base, thumbnailCacheKey("content://media/1", 2048, 1000, 123))
        assertNotEquals(base, thumbnailCacheKey("content://media/1", 512, 2000, 123))
        assertNotEquals(base, thumbnailCacheKey("content://media/1", 512, 1000, 456))
        assertEquals(64, base.length) // SHA-256 hex
    }

    @Test
    fun `eviction removes oldest first until under cap`() {
        val files = listOf(
            CacheFileInfo("new.jpg", 60, lastModifiedMillis = 300),
            CacheFileInfo("old.jpg", 60, lastModifiedMillis = 100),
            CacheFileInfo("mid.jpg", 60, lastModifiedMillis = 200)
        )
        assertEquals(emptyList<String>(), evictionCandidates(files, 180))
        assertEquals(listOf("old.jpg"), evictionCandidates(files, 120))
        assertEquals(
            listOf("old.jpg", "mid.jpg"), evictionCandidates(files, 60)
        )
        // Even a single oversized file is evicted.
        assertEquals(
            listOf("old.jpg", "mid.jpg", "new.jpg"),
            evictionCandidates(files, 10)
        )
        assertEquals(
            emptyList<String>(), evictionCandidates(emptyList(), 100)
        )
    }
}
