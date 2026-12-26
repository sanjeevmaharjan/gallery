package com.sanjeevmaharjan.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerBitmapsTest {

    @Test
    fun `sample size fits dimension and pixel caps`() {
        val cap = ViewerDecodeCap(maxDimension = 4096, maxPixels = 16_000_000L)
        // 50 MP photo: sample 2 -> 4096x3072 fits both caps.
        assertEquals(2, viewerSampleSize(8192, 6144, cap))
        // Already small: no sampling, full resolution kept.
        assertEquals(1, viewerSampleSize(4000, 3000, cap))
        assertEquals(1, viewerSampleSize(1080, 2400, cap))
        // Panorama: dimension cap drives sampling.
        assertEquals(4, viewerSampleSize(16000, 2000, cap))
        // Pixel cap can drive sampling even under dimension cap.
        val pixelCap = ViewerDecodeCap(maxDimension = 8192, maxPixels = 4_000_000L)
        assertEquals(2, viewerSampleSize(4000, 3000, pixelCap))
        // Unknown bounds never sample blindly.
        assertEquals(1, viewerSampleSize(0, 0, cap))
        assertEquals(1, viewerSampleSize(-1, 3000, cap))
    }

    @Test
    fun `decode cap by role and zoom`() {
        val neighbor = viewerDecodeCap(2400, isCurrent = false, zoomScale = 1f)
        val current = viewerDecodeCap(2400, isCurrent = true, zoomScale = 1f)
        val zoomed = viewerDecodeCap(2400, isCurrent = true, zoomScale = 3f)
        assertTrue(neighbor.maxDimension <= 2560)
        assertTrue(current.maxDimension > neighbor.maxDimension)
        assertTrue(zoomed.maxDimension > current.maxDimension)
        assertTrue(zoomed.maxDimension <= 6144)
        assertTrue(current.maxPixels <= 16_000_000L)
        // Small screens still get a sharp current photo.
        assertTrue(
            viewerDecodeCap(1280, isCurrent = true, zoomScale = 1f)
                .maxDimension >= 2560
        )
        // Regression (blurry viewer): Pixel 9 screen 2424px, photo
        // 4080x3072 must decode at sample=1 for the current photo —
        // the old 2560 cap forced sample=2 (2040px, soft).
        val pixelCurrent = viewerDecodeCap(2424, isCurrent = true, zoomScale = 1f)
        assertEquals(4096, pixelCurrent.maxDimension)
        assertEquals(1, viewerSampleSize(4080, 3072, pixelCurrent))
        // Neighbors may sample down; they upgrade when current.
        val pixelNeighbor =
            viewerDecodeCap(2424, isCurrent = false, zoomScale = 1f)
        assertEquals(2, viewerSampleSize(4080, 3072, pixelNeighbor))
        // Neighbor zoom state never upgrades a neighbor decode.
        assertEquals(
            neighbor,
            viewerDecodeCap(2400, isCurrent = false, zoomScale = 5f)
        )
    }

    @Test
    fun `exact regression photo samples by one and tiny thumb rejected`() {
        // User screenshot: 2268x4032 photo, cap 4096/16MP.
        val cap = ViewerDecodeCap(4096, 16_000_000L)
        assertEquals(1, viewerSampleSize(2268, 4032, cap))
        // 283x504 (exactly 1/8) is a thumbnail, not a full decode.
        assertFalse(
            viewerBitmapIsFullDecode(283, 504, 2268, 4032, cap)
        )
        assertTrue(
            viewerBitmapIsFullDecode(2268, 4032, 2268, 4032, cap)
        )
        // Neighbor cap legitimately samples by 2.
        val neighbor = ViewerDecodeCap(2424, 8_000_000L)
        assertEquals(2, viewerSampleSize(2268, 4032, neighbor))
        assertTrue(
            viewerBitmapIsFullDecode(1134, 2016, 2268, 4032, neighbor)
        )
        // Genuinely small source at native size is a full decode.
        assertTrue(viewerBitmapIsFullDecode(283, 504, 283, 504, cap))
        // Unknown source: tiny bitmap not trusted.
        assertFalse(viewerBitmapIsFullDecode(283, 504, 0, 0, cap))
    }

    @Test
    fun `viewer cache evicts oldest beyond keep count`() {
        assertEquals(
            emptyList<String>(),
            viewerCacheEvictions(listOf("a", "b"), keep = 4)
        )
        assertEquals(
            listOf("a", "b"),
            viewerCacheEvictions(listOf("a", "b", "c", "d", "e", "f"), keep = 4)
        )
        assertEquals(
            listOf("a"),
            viewerCacheEvictions(listOf("a"), keep = 0)
        )
    }

    @Test
    fun `pager snap threshold is well below half a page`() {
        assertTrue(VIEWER_PAGER_SNAP_THRESHOLD < 0.5f)
        assertTrue(VIEWER_PAGER_SNAP_THRESHOLD > 0f)
    }

    @Test
    fun `vertical drag only claims clearly vertical movement`() {
        assertTrue(viewerDragIsVertical(totalDragX = 10f, totalDragY = 100f))
        assertTrue(viewerDragIsVertical(totalDragX = -10f, totalDragY = -100f))
        // Horizontal and diagonal quick swipes belong to the pager.
        assertFalse(viewerDragIsVertical(totalDragX = 100f, totalDragY = 10f))
        assertFalse(viewerDragIsVertical(totalDragX = 100f, totalDragY = 100f))
        assertFalse(viewerDragIsVertical(totalDragX = 0f, totalDragY = 0f))
    }

    @Test
    fun `near 1x scale snaps to exactly 1x`() {
        assertEquals(1f, viewerSnappedScale(1f), 0f)
        assertEquals(1f, viewerSnappedScale(1.03f), 0f)
        assertEquals(1f, viewerSnappedScale(1.07f), 0f)
        assertEquals(1.5f, viewerSnappedScale(1.5f), 0f)
        assertEquals(2.5f, viewerSnappedScale(2.5f), 0f)
    }
}
