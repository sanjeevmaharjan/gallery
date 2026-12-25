package com.sanjeevmaharjan.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineTilesTest {

    @Test
    fun `known slippy tile coordinates`() {
        // Origin at zoom 1 is the south-east tile of the 2x2 world.
        assertEquals(MapTile(1, 1, 1), latLonToTile(0.0, 0.0, 1))
        assertEquals(MapTile(2, 2, 2), latLonToTile(0.0, 0.0, 2))
        // Vancouver, BC.
        assertEquals(
            MapTile(10, 161, 350),
            latLonToTile(49.2827, -123.1207, 10)
        )
        assertEquals(
            MapTile(15, 5177, 11213),
            latLonToTile(49.2827, -123.1207, 15)
        )
        // Sydney, AU (southern/eastern hemispheres).
        assertEquals(
            MapTile(12, 3768, 2457),
            latLonToTile(-33.8688, 151.2093, 12)
        )
    }

    @Test
    fun `tile coordinates clamp at world edges`() {
        assertEquals(
            MapTile(2, 0, 0),
            latLonToTile(MERCATOR_MAX_LATITUDE, -180.0, 2)
        )
        // Longitude +180 and latitude past the Mercator limit clamp
        // into the last tile instead of overflowing the grid.
        assertEquals(
            MapTile(2, 3, 3),
            latLonToTile(-90.0, 180.0, 2)
        )
        // Pure tile math honors zoom 0; absurd zooms clamp to 18.
        // (The 2..18 viewport clamp is tileZoomFor's job.)
        assertEquals(MapTile(0, 0, 0), latLonToTile(0.0, 0.0, 0))
        assertEquals(18, latLonToTile(0.0, 0.0, 25).zoom)
    }

    @Test
    fun `tile bounds contain the point and are ordered`() {
        val lat = 49.2827
        val lon = -123.1207
        for (zoom in listOf(2, 10, 15, 18)) {
            val bounds = tileBounds(latLonToTile(lat, lon, zoom))
            assertTrue(bounds.west <= lon && lon < bounds.east)
            assertTrue(bounds.south < lat && lat <= bounds.north)
            assertTrue(bounds.north > bounds.south)
            assertTrue(bounds.east > bounds.west)
        }
        // Zoom 1 south-east tile: east hemisphere, equator to the
        // Mercator limit.
        val bounds = tileBounds(MapTile(1, 1, 1))
        assertEquals(0.0, bounds.west, 1e-9)
        assertEquals(180.0, bounds.east, 1e-9)
        assertEquals(0.0, bounds.north, 1e-9)
        assertEquals(-MERCATOR_MAX_LATITUDE, bounds.south, 1e-6)
    }

    @Test
    fun `world pixel projection round-trips`() {
        // Origin is the center of the world at any zoom.
        assertEquals(
            WorldPixel(256.0, 256.0),
            worldPixel(0.0, 0.0, 1.0)
        )
        val point = GeoPoint(49.2827, -123.1207)
        for (zoom in listOf(2.0, 10.5, 18.0)) {
            val back = latLonFromWorldPixel(
                worldPixel(point.latitude, point.longitude, zoom), zoom
            )
            assertEquals(point.latitude, back.latitude, 1e-9)
            assertEquals(point.longitude, back.longitude, 1e-9)
        }
    }

    @Test
    fun `visible tiles are exactly the viewport set`() {
        // 512x512 viewport at zoom 2 centered on the origin covers
        // the middle 2x2 tiles of the 4x4 world, nothing more.
        val tiles = visibleTiles(0.0, 0.0, 2.0, 512, 512)
        assertEquals(
            setOf(
                MapTile(2, 1, 1), MapTile(2, 2, 1),
                MapTile(2, 1, 2), MapTile(2, 2, 2)
            ),
            tiles.toSet()
        )
        // Fractional zoom picks the nearest integer tile zoom.
        assertEquals(2, tileZoomFor(2.4))
        assertEquals(3, tileZoomFor(2.6))
        assertEquals(2, tileZoomFor(0.0))
        assertEquals(18, tileZoomFor(30.0))
        // Degenerate viewport fetches nothing.
        assertTrue(visibleTiles(0.0, 0.0, 10.0, 0, 0).isEmpty())
        // Tiles never leave the world grid at the edges.
        val edge = visibleTiles(80.0, -179.0, 3.0, 2000, 2000)
        assertTrue(edge.all { it.x in 0..7 && it.y in 0..7 })
    }

    @Test
    fun `tile display size scales with fractional zoom`() {
        assertEquals(256.0, tileDisplaySizePx(10.0), 1e-9)
        // Nearest integer tile zoom: below .5 tiles scale up from the
        // lower zoom, above .5 they scale down from the higher zoom.
        assertTrue(tileDisplaySizePx(10.4) > 256.0)
        assertTrue(tileDisplaySizePx(10.4) < 512.0)
        assertTrue(tileDisplaySizePx(10.6) < 256.0)
        assertTrue(tileDisplaySizePx(10.6) > 128.0)
        // The center tile's top-left sits half a tile from center
        // when the viewport centers exactly on a tile corner (0,0).
        val (left, top) = tileTopLeftScreen(
            MapTile(2, 2, 2), 0.0, 0.0, 2.0, 512f, 512f
        )
        assertEquals(256f, left, 0.01f)
        assertEquals(256f, top, 0.01f)
        // Regression: at street zoom the tile containing the center
        // must land on screen (mixed pixel spaces put it far away).
        val centerTile = latLonToTile(49.28, -123.12, 15)
        val (left15, top15) = tileTopLeftScreen(
            centerTile, 49.28, -123.12, 15.0, 1080f, 2000f
        )
        assertTrue(left15 in -256f..1080f)
        assertTrue(top15 in -256f..2000f)
    }

    @Test
    fun `fit zoom stays in range and zooms in for small spans`() {
        val city = GeoBounds(
            center = GeoPoint(49.28, -123.12),
            spanLatitude = 0.1,
            spanLongitude = 0.1
        )
        val world = GeoBounds(
            center = GeoPoint(0.0, 0.0),
            spanLatitude = 120.0,
            spanLongitude = 300.0
        )
        val cityZoom = fitZoomForBounds(city, 1080, 2000)
        val worldZoom = fitZoomForBounds(world, 512, 512)
        assertTrue(cityZoom > worldZoom)
        assertTrue(cityZoom in MAP_MIN_ZOOM..MAP_MAX_ZOOM)
        assertEquals(MAP_MIN_ZOOM, worldZoom, 1e-9)
    }

    @Test
    fun `online map tiles default off and unasked`() {
        val defaults = GallerySettings()
        assertFalse(defaults.onlineMapTiles)
        assertFalse(defaults.onlineMapConsentAsked)
        // Fresh install / empty prefs: same defaults, zero network.
        val fromEmpty = GallerySettings.fromMap(emptyMap())
        assertFalse(fromEmpty.onlineMapTiles)
        assertFalse(fromEmpty.onlineMapConsentAsked)
        // Garbage values fall back to off, never on.
        val fromGarbage = GallerySettings.fromMap(
            mapOf(
                GallerySettings.KEY_ONLINE_MAP_TILES to "yes please",
                GallerySettings.KEY_ONLINE_MAP_CONSENT_ASKED to "maybe"
            )
        )
        assertFalse(fromGarbage.onlineMapTiles)
        assertFalse(fromGarbage.onlineMapConsentAsked)
    }

    @Test
    fun `consent choice round-trips through settings map`() {
        val enabled = GallerySettings(
            onlineMapTiles = true,
            onlineMapConsentAsked = true
        )
        assertEquals(enabled, GallerySettings.fromMap(enabled.toMap()))
        val declined = GallerySettings(
            onlineMapTiles = false,
            onlineMapConsentAsked = true
        )
        assertEquals(declined, GallerySettings.fromMap(declined.toMap()))
        assertTrue(
            GallerySettings.KEY_ONLINE_MAP_TILES in GallerySettings.ALL_KEYS
        )
        assertTrue(
            GallerySettings.KEY_ONLINE_MAP_CONSENT_ASKED in
                GallerySettings.ALL_KEYS
        )
    }
}
