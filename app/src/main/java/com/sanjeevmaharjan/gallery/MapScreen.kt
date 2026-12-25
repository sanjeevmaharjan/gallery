package com.sanjeevmaharjan.gallery

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/** A photo with GPS coordinates from EXIF. */
data class GeoPhoto(val item: MediaItem, val point: GeoPoint)

/**
 * Location map. Offline by default: a custom Canvas with a Web
 * Mercator graticule, photo markers/clusters, pinch zoom + pan, tap a
 * cluster for thumbnails, tap a thumbnail to open the viewer.
 * "Open in Maps" hands off to an external maps app via a geo: intent.
 *
 * Online OpenStreetMap tiles are an explicit opt-in: zero network
 * until the user enables them in the consent dialog shown on first
 * map open (or the Settings toggle), and turning them off stops all
 * fetching. Photo GPS never leaves the device either way — markers
 * are drawn locally; only the viewed map area is requested as tiles.
 * See TileCache for OSM tile-policy compliance.
 *
 * GPS needs ACCESS_MEDIA_LOCATION (Android redacts EXIF location
 * without it), requested contextually here with an explanation.
 *
 * Settings note: MapScreen receives no settings callback from
 * GalleryApp, so consent is read/persisted through GalleryStore
 * directly (GalleryStore guards against a stale in-memory settings
 * copy undoing the choice).
 */
@Composable
fun MapScreen(
    items: List<MediaItem>,
    focusKey: String?,
    onBack: () -> Unit,
    onOpenPhoto: (List<MediaItem>, Int) -> Unit,
    onNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val store = remember { GalleryStore(context) }
    var onlineTiles by remember {
        mutableStateOf(store.settings.onlineMapTiles)
    }
    var consentAsked by remember {
        mutableStateOf(store.settings.onlineMapConsentAsked)
    }
    var consentDialogVisible by remember { mutableStateOf(false) }

    fun answerConsent(enable: Boolean) {
        onlineTiles = enable
        consentAsked = true
        consentDialogVisible = false
        store.settings = store.settings.copy(
            onlineMapTiles = enable,
            onlineMapConsentAsked = true
        )
    }

    var permissionGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_MEDIA_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionAsked by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        permissionAsked = true
    }

    var geoPhotos by remember { mutableStateOf<List<GeoPhoto>>(emptyList()) }
    var scanned by remember { mutableStateOf(0) }
    var scanDone by remember { mutableStateOf(false) }
    val photos = remember(items) { items.filter { !it.isVideo } }

    LaunchedEffect(permissionGranted, photos) {
        if (!permissionGranted) return@LaunchedEffect
        scanDone = false
        scanned = 0
        val found = mutableListOf<GeoPhoto>()
        // Chunked scan so progress shows and the UI stays responsive.
        photos.chunked(50).forEach { chunk ->
            val chunkFound = withContext(Dispatchers.IO) {
                chunk.mapNotNull { item ->
                    MediaActions.readLatLong(context, item)
                        ?.let { GeoPhoto(item, it) }
                }
            }
            found += chunkFound
            scanned += chunk.size
            geoPhotos = found.toList()
        }
        scanDone = true
    }

    // Ask about online tiles once, only when the map is actually about
    // to be usable (permission granted, scan done, GPS photos exist) —
    // never stacked on the permission explanation, never nagging after
    // an answer. The offline map shows behind the dialog; no network
    // happens unless the user taps Enable.
    LaunchedEffect(permissionGranted, scanDone, geoPhotos.isEmpty(), consentAsked) {
        if (permissionGranted && scanDone && geoPhotos.isNotEmpty() &&
            !consentAsked
        ) {
            consentDialogVisible = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            title = "Map",
            subtitle = when {
                !permissionGranted -> "Location permission needed"
                !scanDone -> "Scanning $scanned of ${photos.size} photos…"
                onlineTiles -> "${geoPhotos.size} photos with GPS · online tiles"
                else -> "${geoPhotos.size} photos with GPS · offline"
            },
            onBack = onBack
        )
        Box(Modifier.fillMaxSize()) {
            when {
                !permissionGranted -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GalleryIcon(
                        R.drawable.ic_map_pin, contentDescription = null,
                        tint = GalleryColors.Accent, size = 40.dp
                    )
                    BasicText(
                        "Show your photos on a map",
                        style = GalleryType.Title
                    )
                    BasicText(
                        "Android hides GPS coordinates in photos unless " +
                            "you allow media location access. It is only " +
                            "used on this device to place markers on the " +
                            "map — your photos and their locations are " +
                            "never uploaded. Online map tiles are off " +
                            "unless you explicitly enable them.",
                        style = GalleryType.Body
                    )
                    if (permissionAsked) {
                        BasicText(
                            "Permission was not granted, so locations " +
                                "stay hidden. You can allow it here or " +
                                "in Android Settings > Apps > Gallery > " +
                                "Permissions.",
                            style = GalleryType.Caption
                        )
                    }
                    ActionButton(
                        "Allow media location",
                        iconRes = R.drawable.ic_map_pin,
                        alwaysLabel = true
                    ) {
                        permissionLauncher.launch(
                            Manifest.permission.ACCESS_MEDIA_LOCATION
                        )
                    }
                }

                scanDone && geoPhotos.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GalleryIcon(
                        R.drawable.ic_map_pin, contentDescription = null,
                        tint = GalleryColors.Accent, size = 40.dp
                    )
                    BasicText("No GPS photos found", style = GalleryType.Title)
                    BasicText(
                        "None of the ${photos.size} photos on this device " +
                            "carry GPS coordinates (or Android is still " +
                            "redacting them). Photos taken with location " +
                            "tagging on will appear here.",
                        style = GalleryType.Body
                    )
                }

                else -> MapCanvas(
                    geoPhotos = geoPhotos,
                    focusKey = focusKey,
                    scanDone = scanDone,
                    onlineTiles = onlineTiles,
                    onOpenPhoto = onOpenPhoto,
                    onNotice = onNotice
                )
            }

            if (consentDialogVisible) {
                OnlineTilesConsentDialog(
                    onEnable = { answerConsent(enable = true) },
                    onStayOffline = { answerConsent(enable = false) }
                )
            }
        }
    }
}

/**
 * First-open consent for online tiles. Deliberately not dismissible
 * by tapping outside: one of the two explicit choices is recorded,
 * so the question is asked exactly once (Settings can change it).
 */
@Composable
private fun OnlineTilesConsentDialog(
    onEnable: () -> Unit,
    onStayOffline: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(GalleryColors.Surface)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GalleryIcon(
                R.drawable.ic_map_pin, contentDescription = null,
                tint = GalleryColors.Accent, size = 32.dp
            )
            BasicText("Online map tiles?", style = GalleryType.Title)
            BasicText(
                "The map can download map tiles from OpenStreetMap so " +
                    "streets and places show under your photo markers. " +
                    "This is off by default.",
                style = GalleryType.Body
            )
            BasicText(
                "When online tiles are on, your IP address and the map " +
                    "area you view are sent to OpenStreetMap's tile " +
                    "server. Your photos and their GPS coordinates are " +
                    "never uploaded — markers are drawn on this device.",
                style = GalleryType.Body
            )
            BasicText(
                "You can turn this off anytime in Settings > Online " +
                    "map tiles. The offline map keeps working either way.",
                style = GalleryType.Caption
            )
            ActionButton(
                "Enable online map",
                iconRes = R.drawable.ic_check,
                alwaysLabel = true,
                onClick = onEnable
            )
            ActionButton(
                "Stay offline",
                iconRes = R.drawable.ic_x,
                alwaysLabel = true,
                onClick = onStayOffline
            )
        }
    }
}

@Composable
private fun MapCanvas(
    geoPhotos: List<GeoPhoto>,
    focusKey: String?,
    scanDone: Boolean,
    onlineTiles: Boolean,
    onOpenPhoto: (List<MediaItem>, Int) -> Unit,
    onNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // Unified Web Mercator viewport: center + fractional zoom, shared
    // by the online tile layer and the offline graticule.
    var centerLat by remember { mutableDoubleStateOf(0.0) }
    var centerLon by remember { mutableDoubleStateOf(0.0) }
    var zoom by remember { mutableDoubleStateOf(MAP_MIN_ZOOM) }
    var viewportReady by remember { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var selected by remember { mutableStateOf<GeoCluster<GeoPhoto>?>(null) }
    var tileImages by remember {
        mutableStateOf<Map<MapTile, ImageBitmap>>(emptyMap())
    }
    var failedTiles by remember { mutableStateOf<Set<MapTile>>(emptySet()) }

    // Initial viewport: focused photo, else fit all markers once the
    // scan completes (fitting a partial scan would jump around). A
    // user gesture before that takes over and cancels the fit.
    LaunchedEffect(geoPhotos, focusKey, scanDone, canvasSize) {
        if (viewportReady || canvasSize == IntSize.Zero) {
            return@LaunchedEffect
        }
        val focus = geoPhotos.firstOrNull { it.item.key() == focusKey }
        when {
            focus != null -> {
                centerLat = focus.point.latitude
                centerLon = focus.point.longitude
                zoom = 15.0
                selected = GeoCluster(focus.point, listOf(focus))
                viewportReady = true
            }
            scanDone && geoPhotos.isNotEmpty() -> {
                fitGeoBounds(geoPhotos.map { it.point })?.let { bounds ->
                    centerLat = bounds.center.latitude
                    centerLon = bounds.center.longitude
                    zoom = fitZoomForBounds(
                        bounds, canvasSize.width, canvasSize.height
                    )
                    viewportReady = true
                }
            }
        }
    }

    // Exactly the visible tiles — no margin, no prefetch.
    val visible = if (onlineTiles && viewportReady) {
        visibleTiles(
            centerLat, centerLon, zoom, canvasSize.width, canvasSize.height
        )
    } else {
        emptyList()
    }
    val anyTileAvailable = visible.any {
        tileImages[it] != null || TileCache.peekMemory(it) != null
    }
    val tilesUnavailable = onlineTiles && visible.isNotEmpty() &&
        !anyTileAvailable && visible.any { it in failedTiles }

    // Fetch missing visible tiles. Keyed on the visible set, so
    // panning/zooming away (or toggling tiles off / leaving the map)
    // cancels in-flight work; the short settle delay means tiles
    // merely swept past during a pan are never requested.
    LaunchedEffect(visible, onlineTiles) {
        if (!onlineTiles || visible.isEmpty()) return@LaunchedEffect
        if (tileImages.size > 96) {
            val keep = visible.toSet()
            tileImages = tileImages.filterKeys { it in keep }
        }
        val missing = visible.filter {
            tileImages[it] == null && TileCache.peekMemory(it) == null
        }
        if (missing.isEmpty()) {
            failedTiles = failedTiles - visible.toSet()
            return@LaunchedEffect
        }
        delay(120)
        val results = coroutineScope {
            missing.map { tile ->
                async { tile to TileCache.get(context, tile) }
            }.awaitAll()
        }
        val loaded = results.mapNotNull { (tile, image) ->
            image?.let { tile to it }
        }
        if (loaded.isNotEmpty()) tileImages = tileImages + loaded
        failedTiles = (failedTiles - loaded.map { it.first }.toSet()) +
            results.filter { it.second == null }.map { it.first }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0D141B))) {
        Canvas(
            Modifier.fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(geoPhotos) {
                    detectTransformGestures { centroid, pan, zoomFactor, _ ->
                        viewportReady = true
                        val oldZoom = zoom
                        val newZoom = if (zoomFactor > 0f) {
                            clampMapZoom(oldZoom + log2(zoomFactor.toDouble()))
                        } else {
                            oldZoom
                        }
                        // Pan: drag moves the world with the finger.
                        val centerWorld =
                            worldPixel(centerLat, centerLon, oldZoom)
                        val pannedCenter = WorldPixel(
                            centerWorld.x - pan.x,
                            centerWorld.y - pan.y
                        )
                        val newCenter = if (newZoom == oldZoom) {
                            latLonFromWorldPixel(pannedCenter, oldZoom)
                        } else {
                            // Zoom around the pinch centroid: the geo
                            // point under it stays under it.
                            val offsetX = centroid.x - size.width / 2f
                            val offsetY = centroid.y - size.height / 2f
                            val ratio = 2.0.pow(newZoom - oldZoom)
                            latLonFromWorldPixel(
                                WorldPixel(
                                    (pannedCenter.x + offsetX) * ratio - offsetX,
                                    (pannedCenter.y + offsetY) * ratio - offsetY
                                ),
                                newZoom
                            )
                        }
                        centerLat = newCenter.latitude
                        centerLon = newCenter.longitude
                        zoom = newZoom
                    }
                }
                .pointerInput(geoPhotos, zoom, centerLat, centerLon) {
                    detectTapGestures { tap ->
                        val cellDegrees = with(density) { 56.dp.toPx() } /
                            (worldSizePx(zoom) / 360.0)
                        val clusters = clusterGeoPoints(
                            geoPhotos, { it.point }, cellDegrees
                        )
                        val nearest = clusters.minByOrNull { cluster ->
                            val pos = geoToScreen(
                                cluster.center, centerLat, centerLon, zoom,
                                size.width.toFloat(), size.height.toFloat()
                            )
                            val dx = pos.x - tap.x
                            val dy = pos.y - tap.y
                            dx * dx + dy * dy
                        }
                        if (nearest != null) {
                            val pos = geoToScreen(
                                nearest.center, centerLat, centerLon, zoom,
                                size.width.toFloat(), size.height.toFloat()
                            )
                            val hitPx = with(density) { 56.dp.toPx() }
                            selected = if (
                                abs(pos.x - tap.x) <= hitPx &&
                                abs(pos.y - tap.y) <= hitPx
                            ) nearest else null
                        }
                    }
                }
        ) {
            // Offline graticule first (the whole map when offline,
            // loading, or tiles unavailable), online tiles over it
            // where they have loaded.
            drawGraticule(centerLat, centerLon, zoom)
            if (onlineTiles && anyTileAvailable) {
                val tilePx = ceil(tileDisplaySizePx(zoom)).toInt() + 1
                visible.forEach { tile ->
                    val image = tileImages[tile]
                        ?: TileCache.peekMemory(tile)
                        ?: return@forEach
                    val (left, top) = tileTopLeftScreen(
                        tile, centerLat, centerLon, zoom,
                        size.width, size.height
                    )
                    drawImage(
                        image = image,
                        dstOffset = IntOffset(
                            left.roundToInt(), top.roundToInt()
                        ),
                        dstSize = IntSize(tilePx, tilePx),
                        filterQuality = FilterQuality.Medium
                    )
                }
            }

            // Markers / clusters.
            val cellDegrees = with(density) { 56.dp.toPx() } /
                (worldSizePx(zoom) / 360.0)
            val clusters = clusterGeoPoints(
                geoPhotos, { it.point }, cellDegrees
            )
            clusters.forEach { cluster ->
                val pos = geoToScreen(
                    cluster.center, centerLat, centerLon, zoom,
                    size.width, size.height
                )
                if (pos.x < -80f || pos.x > size.width + 80f ||
                    pos.y < -80f || pos.y > size.height + 80f
                ) return@forEach
                val isSelected = selected?.center == cluster.center &&
                    selected?.items?.size == cluster.items.size
                val radius = if (cluster.items.size > 1) 34f else 22f
                drawCircle(
                    color = GalleryColors.Accent,
                    radius = radius,
                    center = pos
                )
                drawCircle(
                    color = if (isSelected) Color.White else Color.Black,
                    radius = radius,
                    center = pos,
                    style = Stroke(width = if (isSelected) 5f else 3f)
                )
                if (cluster.items.size > 1) {
                    val paint = android.graphics.Paint().apply {
                        color = android.graphics.Color.BLACK
                        textSize = 34f
                        textAlign = android.graphics.Paint.Align.CENTER
                        isFakeBoldText = true
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        cluster.items.size.toString(),
                        pos.x, pos.y + 12f, paint
                    )
                }
            }
        }

        if (tilesUnavailable) {
            BasicText(
                "Online tiles unavailable — showing offline map",
                style = GalleryType.Caption.copy(color = Color.White),
                modifier = Modifier.align(Alignment.TopCenter)
                    .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }

        // Selected cluster: thumbnails + open in external maps.
        selected?.let { cluster ->
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .entrySlide()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.82f))
                    .bottomBarInsets()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GalleryIcon(
                        R.drawable.ic_map_pin, contentDescription = null,
                        tint = GalleryColors.Accent
                    )
                    BasicText(
                        "${cluster.items.size} photo(s) · " +
                            "%.5f, %.5f".format(
                                cluster.center.latitude,
                                cluster.center.longitude
                            ),
                        style = GalleryType.Body.copy(color = Color.White),
                        modifier = Modifier.weight(1f)
                    )
                    ActionButton(
                        "Open in Maps",
                        color = Color.White,
                        iconRes = R.drawable.ic_map_pin,
                        containerColor = Color.White.copy(alpha = 0.16f),
                        alwaysLabel = true
                    ) {
                        val uri = Uri.parse(
                            "geo:${cluster.center.latitude}," +
                                "${cluster.center.longitude}" +
                                "?q=${cluster.center.latitude}," +
                                "${cluster.center.longitude}"
                        )
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                        }.onFailure {
                            onNotice("No maps app found on this device")
                        }
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cluster.items.forEachIndexed { index, geoPhoto ->
                        MediaThumbnail(
                            item = geoPhoto.item,
                            modifier = Modifier.size(76.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onOpenPhoto(
                                        cluster.items.map { it.item }, index
                                    )
                                }
                        )
                    }
                }
            }
        }

        if (selected == null && geoPhotos.isNotEmpty()) {
            BasicText(
                "Pinch to zoom · drag to pan · tap a marker",
                style = GalleryType.Caption.copy(color = Color.White),
                modifier = Modifier.align(Alignment.BottomCenter)
                    .bottomBarInsets()
                    .padding(bottom = 84.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }

        // OSM attribution, visible whenever tiles are on screen.
        if (onlineTiles && anyTileAvailable) {
            BasicText(
                "© OpenStreetMap contributors",
                style = GalleryType.Caption.copy(color = Color.White),
                modifier = Modifier.align(Alignment.BottomEnd)
                    .bottomBarInsets()
                    .padding(
                        end = 12.dp,
                        bottom = if (selected != null) 184.dp else 12.dp
                    )
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

/** Offline fallback: Web Mercator graticule with degree labels. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGraticule(
    centerLat: Double,
    centerLon: Double,
    zoom: Double
) {
    val pxPerDegree = worldSizePx(zoom) / 360.0
    val step = graticuleStepDegrees(pxPerDegree.toFloat())
    val centerWorld = worldPixel(centerLat, centerLon, zoom)
    val labelPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.argb(150, 255, 255, 255)
        textSize = 30f
    }

    val halfLonSpan = size.width / 2.0 / pxPerDegree
    var lon = floor((centerLon - halfLonSpan) / step) * step
    var guard = 0
    while (lon <= centerLon + halfLonSpan && guard++ < 400) {
        val x = (size.width / 2.0 + (lon - centerLon) * pxPerDegree).toFloat()
        val normalized = ((lon + 540.0) % 360.0) - 180.0
        drawLine(
            color = if (abs(normalized) < 0.0001) {
                GalleryColors.Accent.copy(alpha = 0.35f)
            } else Color.White.copy(alpha = 0.10f),
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 1f
        )
        drawContext.canvas.nativeCanvas.drawText(
            formatDegrees(normalized, isLatitude = false),
            x + 6f, 28f, labelPaint
        )
        lon += step
    }

    val topLat = latLonFromWorldPixel(
        WorldPixel(centerWorld.x, centerWorld.y - size.height / 2.0), zoom
    ).latitude
    val bottomLat = latLonFromWorldPixel(
        WorldPixel(centerWorld.x, centerWorld.y + size.height / 2.0), zoom
    ).latitude
    var lat = floor(bottomLat / step) * step
    guard = 0
    while (lat <= topLat && guard++ < 400) {
        if (lat in -MERCATOR_MAX_LATITUDE..MERCATOR_MAX_LATITUDE) {
            val y = (size.height / 2.0 +
                (worldPixel(lat, centerLon, zoom).y - centerWorld.y)).toFloat()
            drawLine(
                color = if (abs(lat) < 0.0001) {
                    GalleryColors.Accent.copy(alpha = 0.35f)
                } else Color.White.copy(alpha = 0.10f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            drawContext.canvas.nativeCanvas.drawText(
                formatDegrees(lat, isLatitude = true),
                10f, y - 8f, labelPaint
            )
        }
        lat += step
    }
}

private fun geoToScreen(
    point: GeoPoint,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    widthPx: Float,
    heightPx: Float
): Offset {
    val pixel = worldPixel(point.latitude, point.longitude, zoom)
    val center = worldPixel(centerLat, centerLon, zoom)
    var dx = pixel.x - center.x
    val world = worldSizePx(zoom)
    if (dx > world / 2.0) dx -= world
    if (dx < -world / 2.0) dx += world
    return Offset(
        x = widthPx / 2f + dx.toFloat(),
        y = heightPx / 2f + (pixel.y - center.y).toFloat()
    )
}

private fun formatDegrees(value: Double, isLatitude: Boolean): String {
    val absValue = abs(value)
    val label = if (absValue >= 1.0 || absValue == 0.0) {
        "%.0f°".format(absValue)
    } else {
        "%.3f°".format(absValue)
    }
    val hemisphere = if (isLatitude) {
        if (value >= 0) "N" else "S"
    } else {
        if (value >= 0) "E" else "W"
    }
    return label + hemisphere
}
