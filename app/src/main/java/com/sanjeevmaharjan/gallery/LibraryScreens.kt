package com.sanjeevmaharjan.gallery

import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * More tab: everything that does not need focus — secondary-tab chooser,
 * the other views, Trash, Settings. Clean labeled rows, no header line.
 * Photos is primary; Folders/Favorites/Vault live in the configurable
 * secondary tab (and stay reachable from here too).
 */
@Composable
fun MoreScreen(
    folderCount: Int,
    favoriteCount: Int,
    secondaryTab: SecondaryTabOption,
    onChooseSecondary: (SecondaryTabOption) -> Unit,
    onOpenFolders: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenMap: () -> Unit = {},
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val settings = LocalGallerySettings.current
    // Trash count is one MediaStore query; null while loading/unsupported.
    val trashCount by produceState<Int?>(null) {
        value = withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                MediaRepository.loadTrashed(context).size
            } else null
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .topBarInsets()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BasicText("More", style = GalleryType.Title)
        BasicText(
            "Secondary tab shows ${secondaryTab.label} — " +
                "long-press it, or pick here:",
            style = GalleryType.Caption
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryTabOption.entries.forEach { option ->
                ActionButton(
                    label = option.label,
                    color = if (option == secondaryTab) {
                        GalleryColors.Accent
                    } else GalleryColors.TextPrimary,
                    iconRes = secondaryIconRes(option),
                    alwaysLabel = true
                ) { onChooseSecondary(option) }
            }
        }
        Spacer(Modifier.height(4.dp))
        LibraryRow(
            iconRes = R.drawable.ic_folder,
            title = "Folders",
            subtitle = "$folderCount folders" + if (secondaryTab == SecondaryTabOption.FOLDERS) " · secondary tab" else "",
            iconSizeDp = settings.iconSize.dp,
            onClick = onOpenFolders
        )
        LibraryRow(
            iconRes = R.drawable.ic_heart,
            title = "Favorites",
            subtitle = "$favoriteCount favorites" + if (secondaryTab == SecondaryTabOption.FAVORITES) " · secondary tab" else "",
            iconSizeDp = settings.iconSize.dp,
            onClick = onOpenFavorites
        )
        LibraryRow(
            iconRes = R.drawable.ic_lock,
            title = "Vault",
            subtitle = "PIN-protected, encrypted" + if (secondaryTab == SecondaryTabOption.VAULT) " · secondary tab" else "",
            iconSizeDp = settings.iconSize.dp,
            onClick = onOpenVault
        )
        LibraryRow(
            iconRes = R.drawable.ic_trash,
            title = "Trash",
            subtitle = when {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.R ->
                    "Needs Android 11 or newer"
                trashCount == null -> "Loading…"
                trashCount == 0 -> "Empty"
                else -> "$trashCount items · kept about 30 days"
            },
            iconSizeDp = settings.iconSize.dp,
            onClick = onOpenTrash
        )
        LibraryRow(
            iconRes = R.drawable.ic_map_pin,
            title = "Map",
            subtitle = "Photos with GPS on a map (offline by default)",
            iconSizeDp = settings.iconSize.dp,
            onClick = onOpenMap
        )
        LibraryRow(
            iconRes = R.drawable.ic_sliders,
            title = "Settings",
            subtitle = "Icons, grid, playback, cache, about",
            iconSizeDp = settings.iconSize.dp,
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun LibraryRow(
    iconRes: Int,
    title: String,
    subtitle: String,
    iconSizeDp: Int,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val rowScale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = tween(120), label = "moreRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer(scaleX = rowScale, scaleY = rowScale)
            .clip(RoundedCornerShape(16.dp))
            .background(GalleryColors.Surface)
            .clickable(
                interactionSource = interaction, indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GalleryIcon(
            iconRes, contentDescription = null,
            tint = GalleryColors.Accent, size = (iconSizeDp + 6).dp
        )
        Column(Modifier.weight(1f)) {
            BasicText(title, style = GalleryType.Body)
            BasicText(
                subtitle, style = GalleryType.Caption,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        GalleryIcon(
            R.drawable.ic_chevron_right, contentDescription = null,
            tint = GalleryColors.TextSecondary, size = iconSizeDp.dp
        )
    }
}

// ---------------------------------------------------------------------------
// Trash: MediaStore trashed items, restore / delete forever / empty.
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrashScreen(
    gridState: LazyGridState,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
    onReload: () -> Unit
) {
    val context = LocalContext.current
    val settings = LocalGallerySettings.current
    var reloadKey by remember { mutableStateOf(0) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Items awaiting permanent-delete confirmation (empty-trash always asks).
    var pendingPermanent by remember { mutableStateOf<List<MediaItem>?>(null) }

    val items by produceState<List<MediaItem>>(emptyList(), reloadKey) {
        value = withContext(Dispatchers.IO) {
            MediaRepository.loadTrashed(context)
        }
    }
    val selectedItems = items.filter { it.key() in selection }

    fun afterConsent(ok: Boolean, okText: String) {
        if (ok) {
            onNotice(okText)
            selection = emptySet()
            reloadKey++
            onReload()
        } else {
            onNotice("Request declined — nothing changed")
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        afterConsent(
            result.resultCode == Activity.RESULT_OK, "Restored from trash"
        )
    }
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        afterConsent(
            result.resultCode == Activity.RESULT_OK, "Deleted forever"
        )
    }

    fun restore(toRestore: List<MediaItem>) {
        val pending = MediaActions.trashRequest(context, toRestore, trash = false)
        if (pending != null) {
            restoreLauncher.launch(
                IntentSenderRequest.Builder(pending.intentSender).build()
            )
        } else onNotice("Restore needs Android 11 or newer")
    }

    fun deleteForever(toDelete: List<MediaItem>) {
        val pending = MediaActions.deleteRequest(context, toDelete)
        if (pending != null) {
            deleteLauncher.launch(
                IntentSenderRequest.Builder(pending.intentSender).build()
            )
        } else onNotice("Permanent delete needs Android 11 or newer")
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            title = "Trash",
            subtitle = if (items.isEmpty()) {
                "Empty"
            } else "${items.size} items · Android deletes after about 30 days",
            onBack = onBack
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            EmptyMessage(
                "Trash needs Android 11 or newer. On this version, " +
                    "deleting removes items immediately."
            )
        } else if (items.isEmpty()) {
            EmptyMessage("Trash is empty.")
        } else {
            Box(Modifier.fillMaxSize().bottomBarInsets()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout
                        .PaddingValues(
                            start = 2.dp, end = 2.dp, top = 2.dp, bottom = 96.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(items.size, key = { items[it].uri.toString() }) { index ->
                        val item = items[index]
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .combinedClickable(
                                    onClick = {
                                        selection = toggleSelection(
                                            selection, item.key()
                                        )
                                    },
                                    onLongClick = {
                                        selection = toggleSelection(
                                            selection, item.key()
                                        )
                                    }
                                )
                        ) {
                            MediaThumbnail(
                                item = item, modifier = Modifier.fillMaxSize()
                            )
                            if (item.key() in selection) SelectionBadge()
                            if (item.isVideo && settings.showVideoBadges) {
                                VideoBadge(
                                    item.durationMillis,
                                    modifier = Modifier.align(
                                        Alignment.BottomStart
                                    )
                                )
                            }
                        }
                    }
                }
                // Action bar: restore/delete selection, or empty everything.
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        // Above the floating tab pill.
                        .padding(bottom = 84.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.85f))
                        .horizontalScroll(rememberScrollState())
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selection.isEmpty()) {
                        BasicText(
                            "Tap items to select",
                            style = GalleryType.Button
                        )
                        ActionButton(
                            "Empty trash",
                            color = GalleryColors.Danger,
                            iconRes = R.drawable.ic_trash,
                            alwaysLabel = true
                        ) { pendingPermanent = items }
                    } else {
                        BasicText(
                            "${selection.size} selected",
                            style = GalleryType.Button
                        )
                        ActionButton(
                            "Restore", iconRes = R.drawable.ic_undo,
                            alwaysLabel = true
                        ) { restore(selectedItems) }
                        ActionButton(
                            "Delete forever",
                            color = GalleryColors.Danger,
                            iconRes = R.drawable.ic_trash,
                            alwaysLabel = true
                        ) {
                            if (settings.confirmBeforeDelete) {
                                pendingPermanent = selectedItems
                            } else deleteForever(selectedItems)
                        }
                        ActionButton(
                            "Clear", iconRes = R.drawable.ic_x,
                            alwaysLabel = true
                        ) { selection = emptySet() }
                    }
                }
            }
        }
    }

    pendingPermanent?.let { toDelete ->
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                .screenInsets(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .padding(24.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(GalleryColors.Surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BasicText(
                    "Delete ${toDelete.size} item(s) forever?",
                    style = GalleryType.Title
                )
                BasicText(
                    "This cannot be undone. Android will ask once more " +
                        "to confirm.",
                    style = GalleryType.Caption
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(
                        "Cancel", iconRes = R.drawable.ic_x,
                        alwaysLabel = true
                    ) { pendingPermanent = null }
                    ActionButton(
                        "Delete forever",
                        color = GalleryColors.Danger,
                        iconRes = R.drawable.ic_trash,
                        alwaysLabel = true
                    ) {
                        pendingPermanent = null
                        deleteForever(toDelete)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Settings: persisted, applied live. Rows always labeled (it is a list).
// ---------------------------------------------------------------------------

@Composable
fun SettingsScreen(
    settings: GallerySettings,
    onSettingsChange: (GallerySettings) -> Unit,
    onReset: () -> Unit,
    photoCount: Int,
    videoCount: Int,
    totalSizeBytes: Long,
    onBack: () -> Unit,
    onNotice: (String) -> Unit
) {
    val context = LocalContext.current
    var cacheRefresh by remember { mutableStateOf(0) }
    val cacheBytes by produceState<Long?>(null, cacheRefresh) {
        value = withContext(Dispatchers.IO) {
            ThumbnailCache.configure(context, settings.thumbnailCacheMb)
            ThumbnailCache.diskSizeBytes()
        }
    }
    val versionName = remember {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager
                .getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "unknown"
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(title = "Settings", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            SettingsSection("Appearance") {
                SegmentedRow(
                    title = "Icon size",
                    options = IconSizeOption.entries.map { it.label },
                    selectedIndex = settings.iconSize.ordinal
                ) { index ->
                    onSettingsChange(
                        settings.copy(
                            iconSize = IconSizeOption.entries[index]
                        )
                    )
                }
                ToggleRow(
                    title = "Icon labels",
                    subtitle = "Off: only the focused tab shows its label. " +
                        "On: all tab and action-bar labels show.",
                    checked = settings.showIconLabels
                ) {
                    onSettingsChange(settings.copy(showIconLabels = it))
                }
                SegmentedRow(
                    title = "Secondary tab shows",
                    options = SecondaryTabOption.entries.map { it.label },
                    selectedIndex = settings.secondaryTab.ordinal
                ) { index ->
                    onSettingsChange(
                        settings.copy(
                            secondaryTab = SecondaryTabOption.entries[index]
                        )
                    )
                }
                SegmentedRow(
                    title = "Grid density",
                    options = GridDensityOption.entries.map { it.label },
                    selectedIndex = settings.gridDensity.ordinal
                ) { index ->
                    onSettingsChange(
                        settings.copy(
                            gridDensity = GridDensityOption.entries[index]
                        )
                    )
                }
                ToggleRow(
                    title = "Video duration badges",
                    subtitle = "Duration pill on video thumbnails",
                    checked = settings.showVideoBadges
                ) {
                    onSettingsChange(settings.copy(showVideoBadges = it))
                }
            }

            SettingsSection("Browsing & playback") {
                SegmentedRow(
                    title = "Default sort",
                    options = SortOption.entries.map {
                        it.label.removePrefix("Date: ")
                            .removePrefix("Name: ")
                            .removePrefix("Size: ")
                            .replaceFirstChar { c -> c.uppercaseChar() }
                    },
                    selectedIndex = settings.defaultSort.ordinal
                ) { index ->
                    onSettingsChange(
                        settings.copy(
                            defaultSort = SortOption.entries[index]
                        )
                    )
                }
                SegmentedRow(
                    title = "Slideshow interval",
                    options = GallerySettings.SLIDESHOW_CHOICES.map { "${it}s" },
                    selectedIndex = GallerySettings.SLIDESHOW_CHOICES
                        .indexOf(settings.slideshowSeconds).coerceAtLeast(0)
                ) { index ->
                    onSettingsChange(
                        settings.copy(
                            slideshowSeconds =
                                GallerySettings.SLIDESHOW_CHOICES[index]
                        )
                    )
                }
                ToggleRow(
                    title = "Auto-hide viewer controls",
                    subtitle = "Immersive viewer: title/tools fade out " +
                        "after a few seconds; tap photo or the eye button",
                    checked = settings.autoHideViewerChrome
                ) {
                    onSettingsChange(settings.copy(autoHideViewerChrome = it))
                }
                ToggleRow(
                    title = "Autoplay videos",
                    subtitle = "Start playing when a video opens in the viewer",
                    checked = settings.videoAutoplay
                ) {
                    onSettingsChange(settings.copy(videoAutoplay = it))
                }
            }

            SettingsSection("Map") {
                ToggleRow(
                    title = "Online map tiles",
                    subtitle = "Off (default): fully offline map, no " +
                        "network use. On: download map tiles from " +
                        "OpenStreetMap for the area you view — your IP " +
                        "address and viewed area go to OpenStreetMap's " +
                        "tile server. Photo GPS is never uploaded; " +
                        "markers stay on this device. Turning this off " +
                        "stops all tile fetching.",
                    checked = settings.onlineMapTiles
                ) {
                    // Toggling here is an explicit consent answer too,
                    // so the first-open dialog never asks again.
                    onSettingsChange(
                        settings.copy(
                            onlineMapTiles = it,
                            onlineMapConsentAsked = true
                        )
                    )
                }
            }

            SettingsSection("Safety") {
                ToggleRow(
                    title = "Confirm before delete",
                    subtitle = "Ask before moving items to trash",
                    checked = settings.confirmBeforeDelete
                ) {
                    onSettingsChange(settings.copy(confirmBeforeDelete = it))
                }
            }

            SettingsSection("Thumbnail cache") {
                SegmentedRow(
                    title = "Cache size limit",
                    options = GallerySettings.CACHE_MB_CHOICES.map { "$it MB" },
                    selectedIndex = GallerySettings.CACHE_MB_CHOICES
                        .indexOf(settings.thumbnailCacheMb).coerceAtLeast(0)
                ) { index ->
                    onSettingsChange(
                        settings.copy(
                            thumbnailCacheMb =
                                GallerySettings.CACHE_MB_CHOICES[index]
                        )
                    )
                    cacheRefresh++
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BasicText(
                        "On disk: " + (cacheBytes?.let { formatSize(it) }
                            ?: "…"),
                        style = GalleryType.Body,
                        modifier = Modifier.weight(1f)
                    )
                    ActionButton(
                        "Clear cache", iconRes = R.drawable.ic_trash,
                        alwaysLabel = true
                    ) {
                        ThumbnailCache.clear()
                        cacheRefresh++
                        onNotice("Thumbnail cache cleared")
                    }
                }
            }

            SettingsSection("About") {
                BasicText("Gallery $versionName", style = GalleryType.Body)
                BasicText(
                    "$photoCount photos · $videoCount videos · " +
                        formatSize(totalSizeBytes),
                    style = GalleryType.Caption
                )
                BasicText(
                    "Icons: Lucide (ISC/MIT). No Material UI, no account, " +
                        "no ads, no cloud. The only network use is " +
                        "OpenStreetMap map tiles, off unless you enable " +
                        "them above. Favorites, settings, and the " +
                        "encrypted vault stay on this device.",
                    style = GalleryType.Caption
                )
                ActionButton(
                    "Reset settings to defaults",
                    iconRes = R.drawable.ic_undo,
                    alwaysLabel = true
                ) { onReset() }
            }
            Spacer(Modifier.size(8.dp))
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(
            title,
            style = GalleryType.Button.copy(color = GalleryColors.Accent)
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GalleryColors.Surface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SegmentedRow(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(title, style = GalleryType.Body)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { index, label ->
                ActionButton(
                    label = label,
                    color = if (index == selectedIndex) {
                        GalleryColors.Accent
                    } else GalleryColors.TextPrimary,
                    iconRes = if (index == selectedIndex) {
                        R.drawable.ic_check
                    } else R.drawable.ic_circle,
                    alwaysLabel = true
                ) { onSelect(index) }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(title, style = GalleryType.Body)
            BasicText(subtitle, style = GalleryType.Caption)
        }
        // Clearly visible state: accent check = on, hollow circle = off,
        // with the word next to it. Not a mystery switch.
        GalleryIcon(
            if (checked) R.drawable.ic_check else R.drawable.ic_circle,
            contentDescription = if (checked) "On" else "Off",
            tint = if (checked) {
                GalleryColors.Accent
            } else GalleryColors.TextSecondary,
            size = LocalGallerySettings.current.iconSize.dp.dp
        )
        BasicText(
            if (checked) "On" else "Off",
            style = GalleryType.Button.copy(
                color = if (checked) {
                    GalleryColors.Accent
                } else GalleryColors.TextSecondary
            )
        )
    }
}
