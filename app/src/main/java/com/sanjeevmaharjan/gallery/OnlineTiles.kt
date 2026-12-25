package com.sanjeevmaharjan.gallery

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Pure Web Mercator / slippy-map tile math (no Android imports, JVM
 * testable). Used by both the online OpenStreetMap tile layer and the
 * offline graticule fallback, so markers sit in the same place either
 * way. Fetching/caching lives in [TileCache]; consent in MapScreen.
 *
 * Tile coordinates follow the OSM slippy-map convention: at integer
 * zoom z the world is a 2^z x 2^z grid of 256px tiles, x eastward from
 * -180 longitude, y southward from the Mercator latitude limit.
 */

const val MAP_MIN_ZOOM = 2.0
const val MAP_MAX_ZOOM = 18.0
const val MAP_TILE_SIZE_PX = 256

/** Web Mercator latitude limit; beyond this the projection runs away. */
const val MERCATOR_MAX_LATITUDE = 85.05112878

data class MapTile(val zoom: Int, val x: Int, val y: Int)

/** Geographic bounds of a tile, degrees. north > south, east > west. */
data class TileBounds(
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double
)

/** World pixel coordinates at a (possibly fractional) zoom level. */
data class WorldPixel(val x: Double, val y: Double)

fun clampMapZoom(zoom: Double): Double = zoom.coerceIn(MAP_MIN_ZOOM, MAP_MAX_ZOOM)

/** Integer tile zoom for a fractional viewport zoom. */
fun tileZoomFor(zoom: Double): Int =
    clampMapZoom(zoom).roundToInt()
        .coerceIn(MAP_MIN_ZOOM.toInt(), MAP_MAX_ZOOM.toInt())

/**
 * World size in pixels at [zoom]: 256 * 2^zoom. Not clamped here —
 * viewport zoom is clamped by callers via [clampMapZoom], and the
 * fit-zoom math legitimately evaluates the projection at zoom 0.
 */
fun worldSizePx(zoom: Double): Double =
    MAP_TILE_SIZE_PX * 2.0.pow(zoom)

/** Project lat/lon to world pixels at [zoom] (Web Mercator). */
fun worldPixel(latitude: Double, longitude: Double, zoom: Double): WorldPixel {
    val world = worldSizePx(zoom)
    val lat = latitude.coerceIn(-MERCATOR_MAX_LATITUDE, MERCATOR_MAX_LATITUDE)
    val lon = longitude.coerceIn(-180.0, 180.0)
    val x = (lon + 180.0) / 360.0 * world
    val latRad = Math.toRadians(lat)
    val y = (1.0 - ln(tan(latRad) + 1.0 / kotlin.math.cos(latRad)) / PI) /
        2.0 * world
    return WorldPixel(x, y.coerceIn(0.0, world))
}

/** Inverse of [worldPixel]. Longitude/latitude clamp to the world. */
fun latLonFromWorldPixel(pixel: WorldPixel, zoom: Double): GeoPoint {
    val world = worldSizePx(zoom)
    val longitude = (pixel.x / world * 360.0 - 180.0).coerceIn(-180.0, 180.0)
    val latitude = Math.toDegrees(
        atan(sinh(PI * (1.0 - 2.0 * pixel.y / world)))
    ).coerceIn(-MERCATOR_MAX_LATITUDE, MERCATOR_MAX_LATITUDE)
    return GeoPoint(latitude, longitude)
}

/** The tile containing a point at integer [zoom]. */
fun latLonToTile(latitude: Double, longitude: Double, zoom: Int): MapTile {
    // Pure math honors any slippy zoom 0..18; the 2..18 viewport
    // clamp lives in clampMapZoom/tileZoomFor.
    val z = zoom.coerceIn(0, MAP_MAX_ZOOM.toInt())
    val n = 1 shl z
    val pixel = worldPixel(latitude, longitude, z.toDouble())
    val x = floor(pixel.x / MAP_TILE_SIZE_PX).toInt().coerceIn(0, n - 1)
    val y = floor(pixel.y / MAP_TILE_SIZE_PX).toInt().coerceIn(0, n - 1)
    return MapTile(z, x, y)
}

/** Geographic bounds covered by [tile]. */
fun tileBounds(tile: MapTile): TileBounds {
    val n = (1 shl tile.zoom).toDouble()
    fun longitude(tileX: Int): Double = tileX / n * 360.0 - 180.0
    fun latitude(tileY: Int): Double =
        Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * tileY / n))))
    return TileBounds(
        north = latitude(tile.y),
        south = latitude(tile.y + 1),
        east = longitude(tile.x + 1),
        west = longitude(tile.x)
    )
}

/**
 * Display size (screen px) of one tile at fractional [zoom]: tiles are
 * fetched at the nearest integer zoom and scaled by the remainder.
 */
fun tileDisplaySizePx(zoom: Double): Double {
    val scale = 2.0.pow(clampMapZoom(zoom) - tileZoomFor(zoom))
    return MAP_TILE_SIZE_PX * scale
}

/**
 * Tiles intersecting the viewport — exactly the visible set, no margin
 * and no prefetch (OSM tile policy). Clamped to the world; areas past
 * the edge simply have no tile.
 */
fun visibleTiles(
    centerLatitude: Double,
    centerLongitude: Double,
    zoom: Double,
    widthPx: Int,
    heightPx: Int
): List<MapTile> {
    if (widthPx <= 0 || heightPx <= 0) return emptyList()
    val z = tileZoomFor(zoom)
    val n = 1 shl z
    // Viewport rect in integer-zoom world pixels.
    val center = worldPixel(centerLatitude, centerLongitude, z.toDouble())
    val scale = tileDisplaySizePx(zoom) / MAP_TILE_SIZE_PX
    val halfWidth = widthPx / 2.0 / scale
    val halfHeight = heightPx / 2.0 / scale
    val minX = floor((center.x - halfWidth) / MAP_TILE_SIZE_PX).toInt()
    val maxX = floor((center.x + halfWidth - 0.001) / MAP_TILE_SIZE_PX).toInt()
    val minY = floor((center.y - halfHeight) / MAP_TILE_SIZE_PX).toInt()
    val maxY = floor((center.y + halfHeight - 0.001) / MAP_TILE_SIZE_PX).toInt()
    val tiles = mutableListOf<MapTile>()
    for (y in minY.coerceAtLeast(0)..maxY.coerceAtMost(n - 1)) {
        for (x in minX.coerceAtLeast(0)..maxX.coerceAtMost(n - 1)) {
            tiles += MapTile(z, x, y)
        }
    }
    return tiles
}

/**
 * Screen position (px, top-left) of [tile] in a viewport centered on
 * the given lat/lon at fractional [zoom].
 */
fun tileTopLeftScreen(
    tile: MapTile,
    centerLatitude: Double,
    centerLongitude: Double,
    zoom: Double,
    widthPx: Float,
    heightPx: Float
): Pair<Float, Float> {
    // Tile origin and center must be in the same pixel space: use
    // integer tile-zoom world pixels, scaled to screen by size/256.
    val center = worldPixel(
        centerLatitude, centerLongitude, tile.zoom.toDouble()
    )
    val size = tileDisplaySizePx(zoom)
    val scale = size / MAP_TILE_SIZE_PX
    val left = widthPx / 2.0 +
        (tile.x * MAP_TILE_SIZE_PX - center.x) * scale
    val top = heightPx / 2.0 +
        (tile.y * MAP_TILE_SIZE_PX - center.y) * scale
    return left.toFloat() to top.toFloat()
}

/**
 * Fractional zoom fitting [bounds] into a widthPx x heightPx viewport
 * (bounds are already padded by fitGeoBounds).
 */
fun fitZoomForBounds(
    bounds: GeoBounds,
    widthPx: Int,
    heightPx: Int
): Double {
    if (widthPx <= 0 || heightPx <= 0) return MAP_MIN_ZOOM
    // Longitude span as a fraction of the zoom-0 world (256px).
    val spanXPxAtZoom0 = bounds.spanLongitude / 360.0 * MAP_TILE_SIZE_PX
    val northY = worldPixel(
        bounds.center.latitude + bounds.spanLatitude / 2.0,
        bounds.center.longitude,
        0.0
    ).y
    val southY = worldPixel(
        bounds.center.latitude - bounds.spanLatitude / 2.0,
        bounds.center.longitude,
        0.0
    ).y
    val spanYPxAtZoom0 = (southY - northY).coerceAtLeast(0.0001)
    val zoomX = log2(widthPx / spanXPxAtZoom0.coerceAtLeast(0.0001))
    val zoomY = log2(heightPx / spanYPxAtZoom0)
    return clampMapZoom(minOf(zoomX, zoomY))
}
