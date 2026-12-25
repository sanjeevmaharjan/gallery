package com.sanjeevmaharjan.gallery

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Simple in-app navigation: photos/folders -> folder grid -> viewer. */
sealed interface Screen {
    data object Photos : Screen
    data object Folders : Screen
    data class FolderGrid(val folder: MediaFolder) : Screen
    data class Viewer(
        val items: List<MediaItem>,
        val startIndex: Int,
        val back: Screen
    ) : Screen
}

@Composable
fun GalleryApp(
    folders: List<MediaFolder>,
    loading: Boolean
) {
    var screen by remember { mutableStateOf<Screen>(Screen.Photos) }

    // Every photo/video across all folders, newest first. The masonry grid
    // lays this out in reverse (see MasonryScreen), so on screen the list
    // reads oldest at top -> newest at bottom.
    val allItems = remember(folders) {
        folders.flatMap { it.items }.sortedByDescending { it.dateTakenMillis }
    }

    // System back walks up one level instead of exiting the app.
    BackHandler(enabled = screen !is Screen.Photos) {
        screen = when (val current = screen) {
            is Screen.Viewer -> current.back
            is Screen.FolderGrid -> Screen.Folders
            else -> Screen.Photos
        }
    }

    when (val current = screen) {
        is Screen.Photos -> MasonryScreen(
            items = allItems,
            loading = loading,
            onShowFolders = { screen = Screen.Folders },
            onOpen = { index ->
                screen = Screen.Viewer(allItems, index, back = Screen.Photos)
            }
        )

        is Screen.Folders -> FolderListScreen(
            folders = folders,
            loading = loading,
            onShowPhotos = { screen = Screen.Photos },
            onOpen = { screen = Screen.FolderGrid(it) }
        )

        is Screen.FolderGrid -> PhotoGridScreen(
            folder = current.folder,
            onBack = { screen = Screen.Folders },
            onOpen = { index ->
                screen = Screen.Viewer(
                    current.folder.items, index,
                    back = Screen.FolderGrid(current.folder)
                )
            }
        )

        is Screen.Viewer -> ViewerScreen(
            items = current.items,
            startIndex = current.startIndex,
            onBack = { screen = current.back }
        )
    }
}

// ---------------------------------------------------------------------------
// Shared chrome: visible top bar and labeled buttons (no hidden menus).
// ---------------------------------------------------------------------------

@Composable
private fun TopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(GalleryColors.Surface)
            // targetSdk 35 is edge-to-edge: keep content below the status bar
            // (background still extends under it).
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            ActionButton(label = "‹ Back", onClick = onBack)
            Spacer(Modifier.size(8.dp))
        }
        Column(Modifier.weight(1f)) {
            BasicText(title, style = GalleryType.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) BasicText(subtitle, style = GalleryType.Caption)
        }
        if (actionLabel != null && onAction != null) {
            ActionButton(label = actionLabel, onClick = onAction)
        }
    }
}

/** A clearly visible, labeled button. Labels, not mystery icons. */
@Composable
private fun ActionButton(
    label: String,
    color: Color = GalleryColors.TextPrimary,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(GalleryColors.SurfacePressed)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        BasicText(label, style = GalleryType.Button.copy(color = color))
    }
}



/**
 * Floating Photos/Folders tab pill, overlaid on the content instead of
 * taking a whole header line — photos get the full screen.
 */
@Composable
private fun FloatingTabs(photosSelected: Boolean, onSelect: (Boolean) -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = 14.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TabPill("Photos", selected = photosSelected) { onSelect(true) }
            TabPill("Folders", selected = !photosSelected) { onSelect(false) }
        }
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) GalleryColors.Accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 9.dp)
    ) {
        BasicText(
            label,
            style = GalleryType.Button.copy(
                color = if (selected) GalleryColors.Background else GalleryColors.TextPrimary
            )
        )
    }
}

// ---------------------------------------------------------------------------
// Photos screen: masonry of everything, oldest at top, newest at bottom.
// ---------------------------------------------------------------------------

@Composable
private fun MasonryScreen(
    items: List<MediaItem>,
    loading: Boolean,
    onShowFolders: () -> Unit,
    onOpen: (Int) -> Unit
) {
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        if (!loading && items.isEmpty()) {
            EmptyMessage("No photos or videos found on this device.")
        } else {
            // items arrive newest-first; reverseLayout anchors the first
            // (newest) item at the bottom and stacks older items above it.
            // Result: the list reads in ascending date order top -> bottom,
            // the first view shows the newest photos, and scrolling up
            // goes back in time. New photos extend the list downwards.
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(120.dp),
                modifier = Modifier.fillMaxSize(),
                reverseLayout = true,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalItemSpacing = 2.dp
            ) {
                staggeredItems(items.size, key = { items[it].uri.toString() }) { index ->
                    val item = items[index]
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(item.aspectRatio)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onOpen(index) }
                    ) {
                        MediaThumbnail(item = item, modifier = Modifier.fillMaxSize())
                        if (item.isVideo) {
                            BasicText(
                                "▶ ${formatDuration(item.durationMillis)}",
                                style = GalleryType.Caption.copy(color = Color.White),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
        FloatingTabs(photosSelected = true) { if (!it) onShowFolders() }
    }
}

// ---------------------------------------------------------------------------
// Folders screen
// ---------------------------------------------------------------------------

@Composable
private fun FolderListScreen(
    folders: List<MediaFolder>,
    loading: Boolean,
    onShowPhotos: () -> Unit,
    onOpen: (MediaFolder) -> Unit
) {
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        if (!loading && folders.isEmpty()) {
            EmptyMessage("No photos or videos found on this device.")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(folders, key = { it.bucketId }) { folder ->
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(GalleryColors.Surface)
                            .clickable { onOpen(folder) }
                            .padding(8.dp)
                    ) {
                        MediaThumbnail(
                            item = folder.cover,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(Modifier.height(8.dp))
                        BasicText(
                            folder.name,
                            style = GalleryType.Body,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        BasicText("${folder.count} items", style = GalleryType.Caption)
                    }
                }
            }
        }
        FloatingTabs(photosSelected = false) { if (it) onShowPhotos() }
    }
}

// ---------------------------------------------------------------------------
// Photo grid screen
// ---------------------------------------------------------------------------

@Composable
private fun PhotoGridScreen(
    folder: MediaFolder,
    onBack: () -> Unit,
    onOpen: (Int) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title = folder.name, subtitle = "${folder.count} items", onBack = onBack)
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(folder.items.size) { index ->
                val item = folder.items[index]
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clickable { onOpen(index) }
                ) {
                    MediaThumbnail(item = item, modifier = Modifier.fillMaxSize())
                    if (item.isVideo) {
                        BasicText(
                            "▶ ${formatDuration(item.durationMillis)}",
                            style = GalleryType.Caption.copy(color = Color.White),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Full-screen viewer: swipe between items, pinch to zoom, visible action bar.
// ---------------------------------------------------------------------------

@Composable
private fun ViewerScreen(
    items: List<MediaItem>,
    startIndex: Int,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(initialPage = startIndex) { items.size }
    val current = items[pagerState.currentPage]
    var showInfo by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            title = current.name,
            subtitle = "${pagerState.currentPage + 1} of ${items.size}",
            onBack = onBack
        )

        Box(Modifier.weight(1f)) {
            // While zoomed, drags pan the photo; the pager must not steal them.
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                ZoomableImage(
                    item = items[page],
                    isCurrent = page == pagerState.currentPage,
                    onZoomChanged = { zoomed = it }
                )
            }
            if (showInfo) {
                InfoPanel(
                    item = current,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
            notice?.let { text ->
                BasicText(
                    text,
                    style = GalleryType.Body.copy(textAlign = TextAlign.Center),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(GalleryColors.SurfacePressed)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
                LaunchedEffect(text) {
                    kotlinx.coroutines.delay(2200)
                    notice = null
                }
            }
        }

        // Visible bottom action bar — every action is a labeled button.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(GalleryColors.Surface)
                .navigationBarsPadding()
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ActionButton("Share") { shareItem(context, current) }
            ActionButton("Favorite") { notice = "Favorites coming soon" } // TODO
            ActionButton(if (showInfo) "Hide info" else "Info") { showInfo = !showInfo }
            ActionButton("Delete", color = GalleryColors.Danger) {
                notice = "Delete coming soon (trash first)" // TODO: MediaStore trash flow
            }
        }
    }
}

@Composable
private fun InfoPanel(item: MediaItem, modifier: Modifier = Modifier) {
    val date = remember(item.dateTakenMillis) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(item.dateTakenMillis))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.75f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        BasicText(item.name, style = GalleryType.Body)
        BasicText("Folder: ${item.bucketName}", style = GalleryType.Caption)
        BasicText("Taken: $date", style = GalleryType.Caption)
        BasicText("Type: ${item.mimeType.ifBlank { if (item.isVideo) "video" else "image" }}",
            style = GalleryType.Caption)
        BasicText("Size: ${formatSize(item.sizeBytes)}", style = GalleryType.Caption)
        if (item.isVideo) {
            BasicText("Duration: ${formatDuration(item.durationMillis)}", style = GalleryType.Caption)
        }
        // TODO: EXIF (camera, ISO, location) — see README roadmap.
    }
}

/** Full-size image with basic pinch-zoom and pan; double-tap resets. */
@Composable
private fun ZoomableImage(
    item: MediaItem,
    isCurrent: Boolean,
    onZoomChanged: (Boolean) -> Unit
) {
    val bitmap by rememberBitmap(item.uri, maxDimension = 2048)
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }

    // Only the visible page controls pager scrolling (adjacent pages are
    // composed too and would otherwise report their unzoomed state).
    LaunchedEffect(scale, isCurrent) {
        if (isCurrent) onZoomChanged(scale > 1f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offset = if (scale > 1f) offset + pan else Offset.Zero
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        } else {
            BasicText(
                if (item.isVideo) "▶ Video playback coming soon" else "Loading…",
                style = GalleryType.Caption
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Image loading (no Coil/Glide yet — keep dependencies minimal for now)
// ---------------------------------------------------------------------------

@Composable
private fun MediaThumbnail(item: MediaItem, modifier: Modifier = Modifier) {
    val bitmap by rememberBitmap(item.uri, maxDimension = 512)
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = modifier.background(GalleryColors.SurfacePressed)
        )
    } else {
        Box(modifier.background(GalleryColors.SurfacePressed))
    }
}

/** Loads a downscaled bitmap off the main thread. */
@Composable
private fun rememberBitmap(uri: Uri, maxDimension: Int): androidx.compose.runtime.State<Bitmap?> {
    val appContext = LocalContext.current.applicationContext
    return produceState<Bitmap?>(initialValue = null, uri, maxDimension) {
        value = withContext(Dispatchers.IO) { loadBitmap(appContext, uri, maxDimension) }
    }
}

private fun loadBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.contentResolver.loadThumbnail(uri, Size(maxDimension, maxDimension), null)
    } else {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
        var sample = 1
        while (options.outWidth / (sample * 2) >= maxDimension ||
            options.outHeight / (sample * 2) >= maxDimension
        ) sample *= 2
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOptions)
        }
    }
} catch (e: Exception) {
    null
}

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

@Composable
private fun EmptyMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        BasicText(text, style = GalleryType.Body.copy(textAlign = TextAlign.Center))
    }
}

private fun shareItem(context: Context, item: MediaItem) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = item.mimeType.ifBlank { if (item.isVideo) "video/*" else "image/*" }
        putExtra(Intent.EXTRA_STREAM, item.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share"))
}

fun formatDuration(millis: Long): String {
    val totalSeconds = millis / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1e6)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1e3)
    else -> "$bytes B"
}
