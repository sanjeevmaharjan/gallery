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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.floor

/** A photo with GPS coordinates from EXIF. */
data class GeoPhoto(val item: MediaItem, val point: GeoPoint)

/**
 * Offline location map. Deliberately NO map tiles and NO INTERNET
 * permission (the app's privacy stance): a custom Canvas with an
 * equirectangular graticule, photo markers/clusters, pinch zoom + pan,
 * tap a cluster for thumbnails, tap a thumbnail to open the viewer.
 * "Open in Maps" hands off to an external maps app via a geo: intent.
 * An online tile layer would need the INTERNET permission and is a
 * future explicit opt-in, not silently added here.
 *
 * GPS needs ACCESS_MEDIA_LOCATION (Android redacts EXIF location
 * without it), requested contextually here with an explanation.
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

    Column(Modifier.fillMaxSize()) {
        TopBar(
            title = "Map",
            subtitle = when {
                !permissionGranted -> "Location permission needed"
                !scanDone -> "Scanning $scanned of ${photos.size} photos…"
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
                            "offline map — nothing is uploaded, and the " +
                            "app has no internet permission.",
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
                            "tagging on will appear here. The map itself " +
                            "is offline — no tiles are downloaded.",
                        style = GalleryType.Body
                    )
                }

                else -> OfflineMapCanvas(
                    geoPhotos = geoPhotos,
                    focusKey = focusKey,
                    onOpenPhoto = onOpenPhoto,
                    onNotice = onNotice
                )
            }
        }
    }
}

@Composable
private fun OfflineMapCanvas(
    geoPhotos: List<GeoPhoto>,
    focusKey: String?,
    onOpenPhoto: (List<MediaItem>, Int) -> Unit,
    onNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var centerLat by remember { mutableStateOf<Double?>(null) }
    var centerLon by remember { mutableStateOf<Double?>(null) }
    var pxPerDegree by remember { mutableFloatStateOf(0f) }
    var selected by remember { mutableStateOf<GeoCluster<GeoPhoto>?>(null) }

    // Initial viewport: focused photo, else fit all markers.
    LaunchedEffect(geoPhotos, focusKey) {
        if (geoPhotos.isEmpty() || centerLat != null) return@LaunchedEffect
        val focus = geoPhotos.firstOrNull { it.item.key() == focusKey }
        if (focus != null) {
            centerLat = focus.point.latitude
            centerLon = focus.point.longitude
            pxPerDegree = with(density) { 400.dp.toPx() }
            selected = GeoCluster(focus.point, listOf(focus))
        } else {
            fitGeoBounds(geoPhotos.map { it.point })?.let { bounds ->
                centerLat = bounds.center.latitude
                centerLon = bounds.center.longitude
                // Refined against canvas size on first draw below.
                pxPerDegree = 0f
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0D141B))) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(geoPhotos) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val scale = pxPerDegree
                        val cLat = centerLat
                        val cLon = centerLon
                        if (scale > 0f && cLat != null && cLon != null) {
                            // Pan: drag moves the world with the finger.
                            centerLon = (cLon - pan.x / scale)
                                .coerceIn(-180.0, 180.0)
                            centerLat = (cLat + pan.y / scale)
                                .coerceIn(-85.0, 85.0)
                            if (zoom != 1f) {
                                pxPerDegree = (scale * zoom)
                                    .coerceIn(0.5f, 200_000f)
                            }
                        }
                    }
                }
                .pointerInput(geoPhotos, pxPerDegree, centerLat, centerLon) {
                    detectTapGestures { tap ->
                        val scale = pxPerDegree
                        val cLat = centerLat ?: return@detectTapGestures
                        val cLon = centerLon ?: return@detectTapGestures
                        if (scale <= 0f) return@detectTapGestures
                        val cellDegrees = with(density) { 56.dp.toPx() } / scale
                        val clusters = clusterGeoPoints(
                            geoPhotos, { it.point }, cellDegrees.toDouble()
                        )
                        val nearest = clusters.minByOrNull { cluster ->
                            val pos = geoToScreen(
                                cluster.center, cLat, cLon, scale,
                                size.width.toFloat(), size.height.toFloat()
                            )
                            val dx = pos.x - tap.x
                            val dy = pos.y - tap.y
                            dx * dx + dy * dy
                        }
                        if (nearest != null) {
                            val pos = geoToScreen(
                                nearest.center, cLat, cLon, scale,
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
            val cLat = centerLat ?: return@Canvas
            val cLon = centerLon ?: return@Canvas
            var scale = pxPerDegree
            if (scale <= 0f) {
                // Fit-to-markers against the real canvas size, once.
                val bounds = fitGeoBounds(geoPhotos.map { it.point })
                scale = if (bounds != null) {
                    minOf(
                        size.width / bounds.spanLongitude.toFloat(),
                        size.height / bounds.spanLatitude.toFloat()
                    ).coerceIn(0.5f, 200_000f)
                } else 2f
                pxPerDegree = scale
            }

            // Graticule.
            val step = graticuleStepDegrees(scale)
            val lonStart = floor((cLon - size.width / 2.0 / scale) / step) * step
            val lonEnd = cLon + size.width / 2.0 / scale
            var lon = lonStart
            while (lon <= lonEnd) {
                val x = geoToScreen(
                    GeoPoint(cLat, lon), cLat, cLon, scale,
                    size.width, size.height
                ).x
                val isPrime = abs(lon % 360.0) < 0.0001
                drawLine(
                    color = if (isPrime) {
                        GalleryColors.Accent.copy(alpha = 0.35f)
                    } else Color.White.copy(alpha = 0.10f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f
                )
                drawContext.canvas.nativeCanvas.drawText(
                    formatDegrees(lon, isLatitude = false),
                    x + 6f, 28f,
                    android.graphics.Paint().apply {
                        color = android.graphics.Color.argb(150, 255, 255, 255)
                        textSize = 30f
                    }
                )
                lon += step
            }
            val latStart = floor((cLat - size.height / 2.0 / scale) / step) * step
            val latEnd = cLat + size.height / 2.0 / scale
            var lat = latStart
            while (lat <= latEnd) {
                if (lat in -90.0..90.0) {
                    val y = geoToScreen(
                        GeoPoint(lat, cLon), cLat, cLon, scale,
                        size.width, size.height
                    ).y
                    val isEquator = abs(lat) < 0.0001
                    drawLine(
                        color = if (isEquator) {
                            GalleryColors.Accent.copy(alpha = 0.35f)
                        } else Color.White.copy(alpha = 0.10f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        formatDegrees(lat, isLatitude = true),
                        10f, y - 8f,
                        android.graphics.Paint().apply {
                            color = android.graphics.Color.argb(150, 255, 255, 255)
                            textSize = 30f
                        }
                    )
                }
                lat += step
            }

            // Markers / clusters.
            val cellDegrees = with(density) { 56.dp.toPx() } / scale
            val clusters = clusterGeoPoints(
                geoPhotos, { it.point }, cellDegrees.toDouble()
            )
            clusters.forEach { cluster ->
                val pos = geoToScreen(
                    cluster.center, cLat, cLon, scale,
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
    }
}

private fun geoToScreen(
    point: GeoPoint,
    centerLat: Double,
    centerLon: Double,
    pxPerDegree: Float,
    widthPx: Float,
    heightPx: Float
): Offset = Offset(
    x = widthPx / 2f + ((point.longitude - centerLon) * pxPerDegree).toFloat(),
    y = heightPx / 2f - ((point.latitude - centerLat) * pxPerDegree).toFloat()
)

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
