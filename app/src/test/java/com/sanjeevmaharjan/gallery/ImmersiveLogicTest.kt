package com.sanjeevmaharjan.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImmersiveLogicTest {

    private val threshold = 100f

    @Test
    fun `normal grid hides on finger up, returns on small reverse`() {
        var state = HideOnScrollState()
        // Finger up (-1 hide sign): browsing forward through the grid.
        state = nextHideOnScroll(state, -60f, hideSign = -1f, threshold)
        assertTrue(state.visible) // under threshold
        state = nextHideOnScroll(state, -60f, hideSign = -1f, threshold)
        assertFalse(state.visible) // accumulated past threshold
        // Small reverse (finger down) brings it back, not scroll-to-top.
        state = nextHideOnScroll(state, 60f, hideSign = -1f, threshold)
        assertFalse(state.visible)
        state = nextHideOnScroll(state, 60f, hideSign = -1f, threshold)
        assertTrue(state.visible)
    }

    @Test
    fun `reversed masonry hides on finger down toward older photos`() {
        var state = HideOnScrollState()
        state = nextHideOnScroll(state, 150f, hideSign = 1f, threshold)
        assertFalse(state.visible)
        state = nextHideOnScroll(state, -150f, hideSign = 1f, threshold)
        assertTrue(state.visible)
    }

    @Test
    fun `direction change resets accumulator so jitter never toggles`() {
        var state = HideOnScrollState()
        repeat(10) {
            state = nextHideOnScroll(state, -90f, hideSign = -1f, threshold)
            state = nextHideOnScroll(state, 90f, hideSign = -1f, threshold)
        }
        assertTrue(state.visible)
    }

    @Test
    fun `zero hide sign never hides (More and Settings)`() {
        val state = nextHideOnScroll(
            HideOnScrollState(), -10_000f, hideSign = 0f, threshold
        )
        assertTrue(state.visible)
    }

    @Test
    fun `viewer tap dismisses info first, then toggles chrome`() {
        assertEquals(
            ViewerTapAction.HIDE_INFO,
            viewerTapAction(chromeVisible = true, infoVisible = true)
        )
        assertEquals(
            ViewerTapAction.HIDE_INFO,
            viewerTapAction(chromeVisible = false, infoVisible = true)
        )
        assertEquals(
            ViewerTapAction.HIDE_CHROME,
            viewerTapAction(chromeVisible = true, infoVisible = false)
        )
        assertEquals(
            ViewerTapAction.SHOW_CHROME,
            viewerTapAction(chromeVisible = false, infoVisible = false)
        )
    }

    @Test
    fun `auto-hide viewer chrome defaults on and persists`() {
        assertTrue(GallerySettings().autoHideViewerChrome)
        val custom = GallerySettings(autoHideViewerChrome = false)
        assertEquals(custom, GallerySettings.fromMap(custom.toMap()))
        assertTrue(
            GallerySettings.fromMap(
                mapOf(GallerySettings.KEY_AUTO_HIDE_CHROME to "junk")
            ).autoHideViewerChrome
        )
    }
}
