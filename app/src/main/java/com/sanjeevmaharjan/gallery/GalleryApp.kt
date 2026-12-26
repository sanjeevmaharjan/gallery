package com.sanjeevmaharjan.gallery

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.widget.VideoView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Simple in-app navigation: tabs -> folder grid -> viewer, plus tools. */
sealed interface Screen {
    data object Photos : Screen
    /** Third tab: Settings, Trash, secondary-tab chooser, other views. */
    data object More : Screen
    data object Folders : Screen
    data object Favorites : Screen
    data object Vault : Screen
    data object Trash : Screen
    data object Settings : Screen
    data class Map(val back: Screen, val focusKey: String? = null) : Screen
    data class FolderGrid(val folder: MediaFolder) : Screen
    data class Viewer(
        val items: List<MediaItem>,
        val startIndex: Int,
        val back: Screen
    ) : Screen
    data class Slideshow(val items: List<MediaItem>, val back: Screen) : Screen
    data class Editor(val item: MediaItem, val back: Screen) : Screen
}

enum class TransferMode { MOVE, COPY }

@Composable
fun GalleryApp(
    folders: List<MediaFolder>,
    loading: Boolean,
    onReload: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val store = remember { GalleryStore(context) }
    val vault = remember { Vault(context) }

    var settings by remember { mutableStateOf(store.settings) }
    fun updateSettings(new: GallerySettings) {
        settings = new
        store.settings = new
    }
    // Thumbnail cache follows the size setting (also first configure).
    LaunchedEffect(settings.thumbnailCacheMb) {
        ThumbnailCache.configure(context, settings.thumbnailCacheMb)
    }

    var screen by remember { mutableStateOf<Screen>(Screen.Photos) }
    var favorites by remember { mutableStateOf(store.favorites) }
    var hiddenBucketIds by remember { mutableStateOf(store.hiddenBucketIds) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(settings.defaultSort) }
    var showTools by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var undoTrashItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var pendingWriteAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingTrashWasRestore by remember { mutableStateOf(false) }
    var transfer by remember {
        mutableStateOf<Pair<TransferMode, List<MediaItem>>?>(null)
    }
    var renameTarget by remember { mutableStateOf<MediaItem?>(null) }
    var showSecondaryChooser by remember { mutableStateOf(false) }
    // Tab pill + search button hide while browsing through pics and come
    // back on a small reverse scroll (see nextHideOnScroll).
    var tabChrome by remember { mutableStateOf(HideOnScrollState()) }

    fun secondaryScreen(option: SecondaryTabOption): Screen = when (option) {
        SecondaryTabOption.FOLDERS -> Screen.Folders
        SecondaryTabOption.FAVORITES -> Screen.Favorites
        SecondaryTabOption.VAULT -> Screen.Vault
    }
    fun chooseSecondary(option: SecondaryTabOption) {
        updateSettings(settings.copy(secondaryTab = option))
        screen = secondaryScreen(option)
    }
    // Delete confirmation (Settings > Confirm before delete).
    var pendingDelete by remember {
        mutableStateOf<Pair<List<MediaItem>, () -> Unit>?>(null)
    }

    // Scroll positions live HERE, above the tab switch, so switching tabs
    // (or opening the viewer and coming back) does not dispose them and
    // reset scroll to the start. rememberSaveable also survives rotation /
    // process recreation via the states' Savers.
    val photosGridState = rememberSaveable(saver = LazyStaggeredGridState.Saver) {
        LazyStaggeredGridState()
    }
    val favoritesGridState = rememberSaveable(saver = LazyStaggeredGridState.Saver) {
        LazyStaggeredGridState()
    }
    val foldersGridState = rememberSaveable(saver = LazyGridState.Saver) {
        LazyGridState()
    }
    val vaultGridState = rememberSaveable(saver = LazyGridState.Saver) {
        LazyGridState()
    }
    val trashGridState = rememberSaveable(saver = LazyGridState.Saver) {
        LazyGridState()
    }
    // One scroll state per folder grid, kept for the session.
    val folderGridStates = remember { mutableMapOf<Long, LazyGridState>() }

    val allItemsRaw = remember(folders) { folders.flatMap { it.items } }
    val visibleItems = remember(allItemsRaw, hiddenBucketIds, query, sort) {
        sortForMasonry(
            filterBySearch(excludeHiddenFolders(allItemsRaw, hiddenBucketIds), query),
            sort
        )
    }
    val favoriteItems = remember(visibleItems, favorites) {
        visibleItems.filter { it.key() in favorites }
    }
    val shownFolders = remember(folders, hiddenBucketIds) {
        visibleFolders(folders, hiddenBucketIds)
    }
    val selectedItems = remember(allItemsRaw, selection) {
        allItemsRaw.filter { it.key() in selection }
    }

    fun showNotice(text: String) { notice = text }

    // Consent flows (Android 11+): trash/restore and write (rename/move).
    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            if (pendingTrashWasRestore) {
                showNotice("Restored from trash")
                undoTrashItems = emptyList()
            } else {
                showNotice("Moved to trash (kept ~30 days by Android)")
            }
            selection = emptySet()
            onReload()
        } else {
            showNotice("Trash request declined — nothing changed")
            if (!pendingTrashWasRestore) undoTrashItems = emptyList()
        }
    }
    val writeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val action = pendingWriteAction
        pendingWriteAction = null
        if (result.resultCode == Activity.RESULT_OK) {
            action?.invoke()
        } else {
            showNotice("Permission declined — nothing changed")
        }
    }

    fun requestTrash(items: List<MediaItem>, restore: Boolean = false) {
        if (items.isEmpty()) return
        val pending = MediaActions.trashRequest(context, items, trash = !restore)
        if (pending != null) {
            pendingTrashWasRestore = restore
            if (!restore) undoTrashItems = items
            trashLauncher.launch(
                IntentSenderRequest.Builder(pending.intentSender).build()
            )
        } else if (restore) {
            showNotice("Restore needs Android 11 or newer")
        } else {
            scope.launch {
                val deleted = withContext(Dispatchers.IO) {
                    MediaActions.deleteDirectly(context, items)
                }
                showNotice("Deleted $deleted item(s)")
                selection = emptySet()
                onReload()
            }
        }
    }

    /** Trash [items], honoring the confirm-before-delete setting. */
    fun confirmTrash(items: List<MediaItem>, after: () -> Unit = {}) {
        if (items.isEmpty()) return
        if (settings.confirmBeforeDelete) {
            pendingDelete = items to after
        } else {
            requestTrash(items)
            after()
        }
    }

    /** Run a rename/move, asking for write consent first on Android 11+. */
    fun withWriteConsent(items: List<MediaItem>, action: () -> Unit) {
        val pending = MediaActions.writeRequest(context, items)
        if (pending != null) {
            pendingWriteAction = action
            writeLauncher.launch(
                IntentSenderRequest.Builder(pending.intentSender).build()
            )
        } else {
            action()
        }
    }

    fun toggleFavorite(item: MediaItem) {
        favorites = toggleFavorite(favorites, item.key())
        store.favorites = favorites
        showNotice(
            if (item.key() in favorites) "Added to Favorites"
            else "Removed from Favorites"
        )
    }

    fun addToVault(items: List<MediaItem>) {
        if (items.isEmpty()) return
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                items.count { vault.add(it) }
            }
            if (added > 0) {
                showNotice("Encrypted $added item(s) into the vault. " +
                    "Originals still in your gallery — delete them if you " +
                    "want them only in the vault.")
                selection = emptySet()
            } else {
                showNotice("Could not add to vault")
            }
        }
    }

    // System back walks up one level instead of exiting the app.
    BackHandler(enabled = screen !is Screen.Photos || selection.isNotEmpty() || showTools) {
        when {
            showTools -> showTools = false
            selection.isNotEmpty() -> selection = emptySet()
            else -> screen = when (val current = screen) {
                is Screen.Viewer -> current.back
                is Screen.Slideshow -> current.back
                is Screen.Editor -> current.back
                is Screen.FolderGrid -> Screen.Folders
                // More sub-screens go back to More; tabs go back to Photos.
                is Screen.Map -> current.back
                is Screen.Trash, is Screen.Settings -> Screen.More
                else -> Screen.Photos
            }
        }
    }

    CompositionLocalProvider(LocalGallerySettings provides settings) {
    Box(Modifier.fillMaxSize()) {
        // Tab/screen transition: fade + slight rise on entry (200ms).
        // Grid scroll states are hoisted above this and rememberSaveable,
        // so animating a wrapper never resets scroll position.
        val screenKey = screen::class.simpleName ?: "screen"
        var entered by remember(screenKey) { mutableStateOf(false) }
        LaunchedEffect(screenKey) { entered = true }
        val entryAlpha by animateFloatAsState(
            targetValue = if (entered) 1f else 0f,
            animationSpec = tween(200), label = "screenEntryAlpha"
        )
        val entryOffset by animateFloatAsState(
            targetValue = if (entered) 0f else 24f,
            animationSpec = tween(220), label = "screenEntryOffset"
        )
        // Direction that means "browsing through pics" per screen:
        // reversed masonry (Photos/Favorites, newest at bottom) browses
        // older with finger DOWN (+1); normal grids browse with finger
        // UP (-1). More/Trash/Settings never hide the pill.
        val hideSign = when (screen) {
            is Screen.Photos, is Screen.Favorites -> 1f
            is Screen.Folders, is Screen.FolderGrid, is Screen.Vault -> -1f
            else -> 0f
        }
        LaunchedEffect(screenKey) { tabChrome = HideOnScrollState() }
        val tabHideThresholdPx = with(LocalDensity.current) { 48.dp.toPx() }
        val tabScrollConnection = remember(
            hideSign, selection.isEmpty(), showTools, tabHideThresholdPx
        ) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    if (hideSign != 0f && selection.isEmpty() && !showTools) {
                        tabChrome = nextHideOnScroll(
                            tabChrome, available.y, hideSign,
                            tabHideThresholdPx
                        )
                    }
                    return Offset.Zero // observe only, never consume
                }
            }
        }
        // Swipe left/right switches tabs (Photos <-> Secondary <-> More).
        // Horizontal-only detector with a threshold, so vertical grid
        // scrolling wins; drags starting on the fast-scroll track (right
        // edge) are ignored; viewer/editor/slideshow have no tabs and
        // keep their own horizontal gestures.
        val tabForSwipe = when (screen) {
            is Screen.Photos -> "Photos"
            is Screen.Folders, is Screen.Favorites, is Screen.Vault ->
                "Secondary"
            is Screen.More -> "More"
            else -> null
        }
        Box(
            Modifier.fillMaxSize()
                .nestedScroll(tabScrollConnection)
                .then(
                    if (tabForSwipe != null && selection.isEmpty()) {
                        Modifier.pointerInput(tabForSwipe) {
                            var totalDragX = 0f
                            var ignored = false
                            val thresholdPx = 72.dp.toPx()
                            val scrollbarZonePx = 56.dp.toPx()
                            detectHorizontalDragGestures(
                                onDragStart = { start ->
                                    totalDragX = 0f
                                    ignored =
                                        start.x > size.width - scrollbarZonePx
                                },
                                onDragEnd = {
                                    if (!ignored) {
                                        val target = nextTabOnSwipe(
                                            tabForSwipe, totalDragX,
                                            thresholdPx
                                        )
                                        if (target != tabForSwipe) {
                                            screen = when (target) {
                                                "Secondary" -> secondaryScreen(
                                                    settings.secondaryTab
                                                )
                                                "More" -> Screen.More
                                                else -> Screen.Photos
                                            }
                                        }
                                    }
                                },
                                onDragCancel = { totalDragX = 0f },
                                onHorizontalDrag = { change, dragAmount ->
                                    if (!ignored) {
                                        change.consume()
                                        totalDragX += dragAmount
                                    }
                                }
                            )
                        }
                    } else Modifier
                )
                .graphicsLayer(
                    alpha = entryAlpha, translationY = entryOffset
                )
        ) {
        when (val current = screen) {
            is Screen.Photos -> MasonryScreen(
                items = visibleItems,
                loading = loading,
                gridState = photosGridState,
                sort = sort,
                selected = selection,
                emptyText = if (query.isNotBlank()) {
                    "No matches for \"$query\"."
                } else "No photos or videos found on this device.",
                onToggleSelect = { selection = toggleSelection(selection, it.key()) },
                onOpen = { index ->
                    // Masonry feed order is reversed vs visual reading
                    // order; viewer must follow reading order.
                    val (items, start) = viewerSequence(
                        visibleItems, index, reverseLayout = true
                    )
                    screen = Screen.Viewer(items, start, back = Screen.Photos)
                },
                onDensityChange = {
                    updateSettings(settings.copy(gridDensity = it))
                }
            )

            is Screen.Favorites -> Column(Modifier.fillMaxSize().topBarInsets()) {
                SecondaryHeader(
                    current = SecondaryTabOption.FAVORITES,
                    subtitle = "${favoriteItems.size} favorites",
                    onChoose = ::chooseSecondary
                )
                Box(Modifier.weight(1f)) {
                    MasonryScreen(
                        items = favoriteItems,
                        loading = loading,
                        gridState = favoritesGridState,
                        sort = sort,
                        selected = selection,
                        topInset = false,
                        emptyText = "No favorites yet. Open a photo and tap Favorite.",
                        onToggleSelect = {
                            selection = toggleSelection(selection, it.key())
                        },
                        onOpen = { index ->
                            val (items, start) = viewerSequence(
                                favoriteItems, index, reverseLayout = true
                            )
                            screen = Screen.Viewer(
                                items, start, back = Screen.Favorites
                            )
                        },
                        onDensityChange = {
                            updateSettings(settings.copy(gridDensity = it))
                        }
                    )
                }
            }

            is Screen.Folders -> Column(Modifier.fillMaxSize().topBarInsets()) {
                SecondaryHeader(
                    current = SecondaryTabOption.FOLDERS,
                    subtitle = "${shownFolders.size} folders",
                    onChoose = ::chooseSecondary
                )
                Box(Modifier.weight(1f)) {
                    FolderListScreen(
                        folders = shownFolders,
                        loading = loading,
                        gridState = foldersGridState,
                        topInset = false,
                        onOpen = { screen = Screen.FolderGrid(it) }
                    )
                }
            }

            is Screen.Vault -> Column(Modifier.fillMaxSize().topBarInsets()) {
                SecondaryHeader(
                    current = SecondaryTabOption.VAULT,
                    subtitle = "PIN-protected, encrypted",
                    onChoose = ::chooseSecondary
                )
                Box(Modifier.weight(1f)) {
                    VaultScreen(
                        store = store,
                        vault = vault,
                        gridState = vaultGridState,
                        topInset = false,
                        onNotice = ::showNotice,
                        onReload = onReload
                    )
                }
            }

            is Screen.More -> MoreScreen(
                folderCount = shownFolders.size,
                favoriteCount = favoriteItems.size,
                secondaryTab = settings.secondaryTab,
                onChooseSecondary = ::chooseSecondary,
                onOpenFolders = { screen = Screen.Folders },
                onOpenFavorites = { screen = Screen.Favorites },
                onOpenVault = { screen = Screen.Vault },
                onOpenTrash = { screen = Screen.Trash },
                onOpenMap = { screen = Screen.Map(back = Screen.More) },
                onOpenSettings = { screen = Screen.Settings }
            )

            is Screen.Trash -> TrashScreen(
                gridState = trashGridState,
                onBack = { screen = Screen.More },
                onNotice = ::showNotice,
                onReload = onReload
            )

            is Screen.Settings -> SettingsScreen(
                settings = settings,
                onSettingsChange = { new ->
                    val sortChanged = new.defaultSort != settings.defaultSort
                    updateSettings(new)
                    if (sortChanged) sort = new.defaultSort
                },
                onReset = {
                    store.resetSettings()
                    val defaults = GallerySettings()
                    settings = defaults
                    sort = defaults.defaultSort
                    showNotice("Settings reset to defaults")
                },
                photoCount = allItemsRaw.count { !it.isVideo },
                videoCount = allItemsRaw.count { it.isVideo },
                totalSizeBytes = allItemsRaw.sumOf { it.sizeBytes },
                onBack = { screen = Screen.More },
                onNotice = ::showNotice
            )

            is Screen.Map -> MapScreen(
                items = allItemsRaw,
                focusKey = current.focusKey,
                onBack = { screen = current.back },
                onOpenPhoto = { mapItems, index ->
                    screen = Screen.Viewer(mapItems, index, back = current)
                },
                onNotice = ::showNotice
            )

            is Screen.FolderGrid -> PhotoGridScreen(
                folder = current.folder,
                gridState = folderGridStates.getOrPut(current.folder.bucketId) {
                    LazyGridState()
                },
                selected = selection,
                onBack = { screen = Screen.Folders },
                onToggleSelect = { selection = toggleSelection(selection, it.key()) },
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
                favorites = favorites,
                onBack = { screen = current.back },
                onToggleFavorite = ::toggleFavorite,
                onDelete = { item ->
                    confirmTrash(listOf(item)) { screen = current.back }
                },
                onRename = { renameTarget = it },
                onTransfer = { mode, item -> transfer = mode to listOf(item) },
                onEdit = { item ->
                    screen = Screen.Editor(item, back = current)
                },
                onSlideshow = {
                    screen = Screen.Slideshow(current.items, back = current)
                },
                onVault = { addToVault(listOf(it)) },
                onViewOnMap = { item ->
                    screen = Screen.Map(back = current, focusKey = item.key())
                }
            )

            is Screen.Slideshow -> SlideshowScreen(
                items = current.items,
                intervalSeconds = settings.slideshowSeconds,
                onClose = { screen = current.back }
            )

            is Screen.Editor -> EditorScreen(
                item = current.item,
                onClose = { screen = current.back },
                onSaved = {
                    showNotice("Saved edited copy to Pictures/GalleryEdited")
                    onReload()
                    screen = current.back
                },
                onNotice = ::showNotice
            )
        }
        }

        // Floating 3-tab pill: Photos | Secondary (configurable) | More.
        // Focused tab shows its label (animated); see tabLabelVisible.
        val tab = when (screen) {
            is Screen.Photos -> "Photos"
            is Screen.Folders, is Screen.Favorites, is Screen.Vault,
            is Screen.FolderGrid -> "Secondary"
            is Screen.More, is Screen.Trash, is Screen.Settings,
            is Screen.Map -> "More"
            else -> null
        }
        // Bottom chrome (tab pill + search button): slides away while
        // browsing through pics, returns on a small reverse scroll.
        // Always shown during selection, with the tools panel open, and
        // on More/Trash/Settings (hideSign = 0 there).
        val bottomChromeVisible = tab != null && selection.isEmpty() &&
            (tabChrome.visible || showTools || hideSign == 0f)
        AnimatedVisibility(
            visible = bottomChromeVisible,
            enter = slideInVertically(tween(220)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            Box(
                Modifier.fillMaxWidth().bottomBarInsets()
                    .padding(bottom = 14.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                if (tab != null) {
                    FloatingTabs(
                        selected = tab,
                        secondary = settings.secondaryTab,
                        onSelect = { chosen ->
                            screen = when (chosen) {
                                "Secondary" ->
                                    secondaryScreen(settings.secondaryTab)
                                "More" -> Screen.More
                                else -> Screen.Photos
                            }
                        },
                        onLongPressSecondary = { showSecondaryChooser = true }
                    )
                }
                if (screen is Screen.Photos || screen is Screen.Favorites) {
                    Box(
                        Modifier.align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 72.dp)
                    ) {
                        SearchFab(
                            queryActive = query.isNotBlank(),
                            onClick = { showTools = true },
                            onLongClick = {
                                query = ""
                                showNotice("Search cleared")
                            }
                        )
                    }
                }
            }
        }

        if (selection.isNotEmpty()) {
            SelectionBar(
                count = selection.size,
                onShare = { shareItems(context, selectedItems) },
                onFavorite = {
                    favorites = favorites + selection
                    store.favorites = favorites
                    showNotice("Added ${selection.size} to Favorites")
                    selection = emptySet()
                },
                onMove = { transfer = TransferMode.MOVE to selectedItems },
                onCopy = { transfer = TransferMode.COPY to selectedItems },
                onVault = { addToVault(selectedItems) },
                onDelete = { confirmTrash(selectedItems) },
                onDone = { selection = emptySet() }
            )
        }

        if (showTools) {
            ToolsPanel(
                query = query,
                onQueryChange = { query = it },
                sort = sort,
                onSortChange = { sort = it },
                folders = folders,
                hiddenBucketIds = hiddenBucketIds,
                onToggleHidden = { bucketId ->
                    hiddenBucketIds = if (bucketId in hiddenBucketIds) {
                        hiddenBucketIds - bucketId
                    } else hiddenBucketIds + bucketId
                    store.hiddenBucketIds = hiddenBucketIds
                },
                resultCount = visibleItems.size,
                onSlideshow = {
                    showTools = false
                    if (visibleItems.isNotEmpty()) {
                        screen = Screen.Slideshow(visibleItems, back = Screen.Photos)
                    }
                },
                onClose = { showTools = false }
            )
        }

        transfer?.let { (mode, items) ->
            DestinationPicker(
                title = if (mode == TransferMode.MOVE) {
                    "Move ${items.size} item(s) to…"
                } else "Copy ${items.size} item(s) to…",
                knownPaths = knownRelativePaths(allItemsRaw),
                onCancel = { transfer = null },
                onPick = { relativePath ->
                    transfer = null
                    if (mode == TransferMode.COPY) {
                        scope.launch {
                            val copied = withContext(Dispatchers.IO) {
                                MediaActions.copy(context, items, relativePath)
                            }
                            showNotice("Copied $copied of ${items.size} to $relativePath")
                            selection = emptySet()
                            onReload()
                        }
                    } else {
                        withWriteConsent(items) {
                            scope.launch {
                                val moved = withContext(Dispatchers.IO) {
                                    MediaActions.move(context, items, relativePath)
                                }
                                showNotice(
                                    if (moved > 0) {
                                        "Moved $moved of ${items.size} to $relativePath"
                                    } else {
                                        "Move failed (needs Android 10+ and write access)"
                                    }
                                )
                                selection = emptySet()
                                onReload()
                            }
                        }
                    }
                }
            )
        }

        renameTarget?.let { item ->
            RenameDialog(
                item = item,
                onCancel = { renameTarget = null },
                onConfirm = { typed ->
                    val newName = sanitizedRename(item.name, typed)
                    renameTarget = null
                    if (newName == null) {
                        showNotice("Invalid name")
                    } else {
                        withWriteConsent(listOf(item)) {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    MediaActions.rename(context, item, newName)
                                }
                                showNotice(
                                    if (ok) "Renamed to $newName" else "Rename failed"
                                )
                                onReload()
                            }
                        }
                    }
                }
            )
        }

        // Confirm-before-delete dialog (setting, on by default).
        pendingDelete?.let { (items, after) ->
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
                        if (items.size == 1) {
                            "Move \"${items.first().name}\" to trash?"
                        } else "Move ${items.size} items to trash?",
                        style = GalleryType.Title
                    )
                    BasicText(
                        "Android keeps trashed items about 30 days; " +
                            "restore them from More > Trash.",
                        style = GalleryType.Caption
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(
                            "Cancel", iconRes = R.drawable.ic_x,
                            alwaysLabel = true
                        ) { pendingDelete = null }
                        ActionButton(
                            "Move to trash",
                            color = GalleryColors.Danger,
                            iconRes = R.drawable.ic_trash,
                            alwaysLabel = true
                        ) {
                            pendingDelete = null
                            requestTrash(items)
                            after()
                        }
                    }
                }
            }
        }

        // Secondary-tab chooser (long-press the secondary tab).
        if (showSecondaryChooser) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                    .screenInsets(),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    Modifier
                        .padding(16.dp)
                        .entrySlide()
                        .clip(RoundedCornerShape(18.dp))
                        .background(GalleryColors.Surface)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SheetDragHandle(onDismiss = { showSecondaryChooser = false })
                    BasicText("Secondary tab shows", style = GalleryType.Title)
                    SecondaryTabOption.entries.forEach { option ->
                        ActionButton(
                            label = option.label,
                            color = if (option == settings.secondaryTab) {
                                GalleryColors.Accent
                            } else GalleryColors.TextPrimary,
                            iconRes = secondaryIconRes(option),
                            alwaysLabel = true
                        ) {
                            showSecondaryChooser = false
                            chooseSecondary(option)
                        }
                    }
                    ActionButton(
                        "Cancel", iconRes = R.drawable.ic_x, alwaysLabel = true
                    ) { showSecondaryChooser = false }
                }
            }
        }

        // Notice toast with optional Undo (trash restore), slides/fades in.
        AnimatedVisibility(
            visible = notice != null,
            enter = slideInVertically(tween(200)) { -it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(180)) { -it } + fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
        notice?.let { text ->
            Row(
                modifier = Modifier
                    .topBarInsets()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(GalleryColors.SurfacePressed)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BasicText(text, style = GalleryType.Body)
                if (undoTrashItems.isNotEmpty()) {
                    ActionButton("Undo", iconRes = R.drawable.ic_undo) {
                        val items = undoTrashItems
                        notice = null
                        requestTrash(items, restore = true)
                    }
                }
            }
            LaunchedEffect(text) {
                kotlinx.coroutines.delay(4000)
                if (notice == text) {
                    notice = null
                    undoTrashItems = emptyList()
                }
            }
        }
        }
    }
    }
}


/**
 * Edge-to-edge insets (targetSdk 35): use these helpers on every screen so
 * no title bar ever sits under the status bar and no bottom bar under the
 * gesture/navigation bar. Backgrounds may extend under the bars; content
 * must not. Apply AFTER background, BEFORE content padding.
 */
fun Modifier.topBarInsets(): Modifier = this.statusBarsPadding()
fun Modifier.bottomBarInsets(): Modifier = this.navigationBarsPadding()
fun Modifier.screenInsets(): Modifier = this.safeDrawingPadding()

/** Slide-up + fade entry for sheets/dialogs (220ms, runs once). */
@Composable
fun Modifier.entrySlide(): Modifier {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(200), label = "entrySlideAlpha"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (shown) 0f else 48f,
        animationSpec = tween(220), label = "entrySlideOffset"
    )
    return this.graphicsLayer(alpha = alpha, translationY = offsetY)
}

fun secondaryIconRes(option: SecondaryTabOption): Int = when (option) {
    SecondaryTabOption.FOLDERS -> R.drawable.ic_folder
    SecondaryTabOption.FAVORITES -> R.drawable.ic_heart
    SecondaryTabOption.VAULT -> R.drawable.ic_lock
}

/**
 * Lucide icon (vendored vector drawables in res/drawable, ISC/MIT — see
 * NOTICE). Single icon library for the whole app; no Material icons.
 * Tint follows the label color. Whether bars/pills also show the text
 * label is a user setting (Settings > Icon labels, off by default);
 * Library/Settings list rows are always labeled.
 */
@Composable
fun GalleryIcon(
    resId: Int,
    contentDescription: String?,
    tint: Color = GalleryColors.TextPrimary,
    size: androidx.compose.ui.unit.Dp = 18.dp
) {
    Image(
        painter = painterResource(resId),
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(tint),
        modifier = Modifier.size(size)
    )
}

/** Small video badge: play icon + duration, overlaid on thumbnails. */
@Composable
fun VideoBadge(durationMillis: Long, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        GalleryIcon(R.drawable.ic_play, "Video", tint = Color.White, size = 12.dp)
        BasicText(
            formatDuration(durationMillis),
            style = GalleryType.Caption.copy(color = Color.White)
        )
    }
}

// ---------------------------------------------------------------------------
// Shared chrome: visible top bar and labeled buttons (no hidden menus).
// ---------------------------------------------------------------------------

@Composable
fun TopBar(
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
            .topBarInsets()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            ActionButton(label = "Back", iconRes = R.drawable.ic_chevron_left, onClick = onBack)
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

/**
 * Action button: Lucide icon, plus its text label when the Icon labels
 * setting is on (off by default) or [alwaysLabel] (dialogs/panels/list
 * rows, where the label is the content). Icon-only buttons keep a >=48dp
 * touch target and carry the label as content description for TalkBack.
 * Buttons without an icon always show their label (nothing else to show).
 */
@Composable
fun ActionButton(
    label: String,
    color: Color = GalleryColors.TextPrimary,
    iconRes: Int? = null,
    alwaysLabel: Boolean = false,
    containerColor: Color = GalleryColors.SurfacePressed,
    onClick: () -> Unit
) {
    val settings = LocalGallerySettings.current
    val showLabel = alwaysLabel || settings.showIconLabels || iconRes == null
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(120), label = "buttonPressScale"
    )
    Row(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer(scaleX = pressScale, scaleY = pressScale)
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = interaction, indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
    ) {
        if (iconRes != null) {
            GalleryIcon(
                iconRes, contentDescription = null, tint = color,
                size = settings.iconSize.dp.dp
            )
        }
        if (showLabel) {
            BasicText(label, style = GalleryType.Button.copy(color = color))
        }
    }
}



/**
 * Floating 3-tab pill: Photos (primary) | Secondary (configurable:
 * Folders/Favorites/Vault, long-press to change) | More. Focused tab
 * shows its label with an animated expand; unfocused tabs are icon-only
 * unless the icon-labels setting is on (then all labels show).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingTabs(
    selected: String,
    secondary: SecondaryTabOption,
    onSelect: (String) -> Unit,
    onLongPressSecondary: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .animateContentSize(tween(220))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TabPill(
            label = "Photos", iconRes = R.drawable.ic_image,
            selected = selected == "Photos"
        ) { onSelect("Photos") }
        TabPill(
            label = secondary.label,
            iconRes = secondaryIconRes(secondary),
            selected = selected == "Secondary",
            onLongClick = onLongPressSecondary
        ) { onSelect("Secondary") }
        TabPill(
            label = "More", iconRes = R.drawable.ic_ellipsis,
            selected = selected == "More"
        ) { onSelect("More") }
    }
}

/**
 * One-handed search entry: floating round button in the bottom thumb
 * zone (bottom-right, above the tab pill, clear of the fast-scroll
 * track which ends higher). A dot marks an active query. Hides/shows
 * together with the tab pill on scroll.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchFab(
    queryActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val settings = LocalGallerySettings.current
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.78f))
            .semantics { contentDescription = "Search and sort" }
            .combinedClickable(
                onClick = onClick,
                onLongClick = if (queryActive) onLongClick else null
            ),
        contentAlignment = Alignment.Center
    ) {
        GalleryIcon(
            R.drawable.ic_search, contentDescription = null,
            tint = GalleryColors.Accent,
            size = (settings.iconSize.dp + 4).dp
        )
        if (queryActive) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(9.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(GalleryColors.Accent)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabPill(
    label: String,
    iconRes: Int,
    selected: Boolean,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val settings = LocalGallerySettings.current
    val contentColor =
        if (selected) GalleryColors.Background else GalleryColors.TextPrimary
    val bgColor by animateColorAsState(
        targetValue = if (selected) GalleryColors.Accent else Color.Transparent,
        animationSpec = tween(200), label = "tabPillBackground"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 1f,
        animationSpec = tween(200), label = "tabPillIconScale"
    )
    Row(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .semantics { contentDescription = label }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .animateContentSize(tween(220))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        Box(
            Modifier.graphicsLayer(scaleX = iconScale, scaleY = iconScale)
        ) {
            GalleryIcon(
                iconRes, contentDescription = null, tint = contentColor,
                size = settings.iconSize.dp.dp
            )
        }
        AnimatedVisibility(
            visible = tabLabelVisible(selected, settings.showIconLabels),
            enter = expandHorizontally(tween(220)) + fadeIn(tween(180)),
            exit = shrinkHorizontally(tween(200)) + fadeOut(tween(140))
        ) {
            BasicText(
                label, style = GalleryType.Button.copy(color = contentColor),
                maxLines = 1
            )
        }
    }
}

/**
 * Compact nested header for the secondary tab: current view name + count
 * and small switcher chips (Folders/Favorites/Vault). Tapping a chip
 * swaps the secondary view in place and persists the choice — this is
 * what makes Folders/Favorites/Vault feel nested, not top-level pages.
 */
@Composable
private fun SecondaryHeader(
    current: SecondaryTabOption,
    subtitle: String,
    onChoose: (SecondaryTabOption) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(current.label, style = GalleryType.Title, maxLines = 1)
            BasicText(subtitle, style = GalleryType.Caption, maxLines = 1)
        }
        SecondaryTabOption.entries.forEach { option ->
            val isCurrent = option == current
            val chipBg by animateColorAsState(
                targetValue = if (isCurrent) {
                    GalleryColors.Accent
                } else GalleryColors.Surface,
                animationSpec = tween(200), label = "secondaryChipBg"
            )
            Row(
                modifier = Modifier
                    .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(chipBg)
                    .semantics { contentDescription = option.label }
                    .clickable { if (!isCurrent) onChoose(option) }
                    .animateContentSize(tween(200))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(
                    5.dp, Alignment.CenterHorizontally
                )
            ) {
                GalleryIcon(
                    secondaryIconRes(option), contentDescription = null,
                    tint = if (isCurrent) {
                        GalleryColors.Background
                    } else GalleryColors.TextPrimary,
                    size = LocalGallerySettings.current.iconSize.dp.dp
                )
                AnimatedVisibility(
                    visible = isCurrent,
                    enter = expandHorizontally(tween(200)) + fadeIn(tween(160)),
                    exit = shrinkHorizontally(tween(180)) + fadeOut(tween(120))
                ) {
                    BasicText(
                        option.label,
                        style = GalleryType.Button.copy(
                            color = GalleryColors.Background
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}


@Composable
fun SelectionBadge() {
    AnimatedVisibility(
        visible = true,
        enter = scaleIn(tween(160), initialScale = 0.6f) + fadeIn(tween(140)),
        exit = fadeOut(tween(120))
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .background(GalleryColors.Accent.copy(alpha = 0.35f))
            .padding(6.dp),
        contentAlignment = Alignment.TopEnd
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(GalleryColors.Accent)
                .padding(5.dp)
        ) {
            GalleryIcon(
                R.drawable.ic_check, "Selected",
                tint = GalleryColors.Background, size = 16.dp
            )
        }
    }
    }
}


/**
 * Scrollbar wiring for a lazy grid, isolated in its own composable so
 * reading firstVisibleItemIndex/layoutInfo on every scroll frame only
 * recomposes this small wrapper — not the whole grid screen (which
 * previously re-ran its body, recreating the grid content lambda, per
 * frame). Scroll values are read through [derivedStateOf] and the
 * provider lambdas are only invoked inside it / in callbacks.
 *
 * [labelFor] receives (firstVisibleIndex, visibleCount) and returns the
 * bubble label; each screen maps that to its own item/label rule.
 */
@Composable
private fun GridFastScrollBar(
    totalCount: Int,
    reverseLayout: Boolean,
    firstVisibleIndex: () -> Int,
    visibleCount: () -> Int,
    isScrolling: () -> Boolean,
    labelFor: (firstVisibleIndex: Int, visibleCount: Int) -> String,
    scrollToItem: suspend (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Providers capture the current item list/sort; keep the derived
    // calculations pointed at the latest ones without recreating them.
    val currentFirstVisible by rememberUpdatedState(firstVisibleIndex)
    val currentVisibleCount by rememberUpdatedState(visibleCount)
    val currentIsScrolling by rememberUpdatedState(isScrolling)
    val currentLabelFor by rememberUpdatedState(labelFor)
    val visible by remember(totalCount) {
        derivedStateOf { currentVisibleCount() }
    }
    if (totalCount <= visible || visible <= 0) return
    val fraction by remember(totalCount, reverseLayout) {
        derivedStateOf {
            visualScrollFraction(
                currentFirstVisible(), currentVisibleCount(),
                totalCount, reverseLayout
            )
        }
    }
    val label by remember(totalCount) {
        derivedStateOf {
            currentLabelFor(currentFirstVisible(), currentVisibleCount())
        }
    }
    val scrolling by remember {
        derivedStateOf { currentIsScrolling() }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var seekJob by remember { mutableStateOf<Job?>(null) }
    FastScrollBar(
        fraction = fraction,
        label = label,
        scrolling = scrolling,
        onSeek = { seekFraction ->
            val target = firstVisibleIndexForFraction(
                seekFraction, visibleCount(), totalCount, reverseLayout
            )
            seekJob?.cancel()
            seekJob = scope.launch { scrollToItem(target) }
        },
        modifier = modifier
    )
}

/**
 * Fast-scroll thumb on the right edge. Distraction-free: invisible when
 * idle, fades in while the grid scrolls (briefly on entry so it can be
 * discovered), thickens while dragged, and shows a bubble label whose
 * meaning follows the current sort (month/year, first letter, size range).
 * The invisible hit strip stays active so grabbing the edge always works.
 * [fraction] is visual: 0 = top of track, 1 = bottom (see GalleryLogic).
 */
@Composable
private fun FastScrollBar(
    fraction: Float,
    label: String,
    scrolling: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    var entryHint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1500)
        entryHint = false
    }
    val alpha by animateFloatAsState(
        targetValue = if (dragging || scrolling || entryHint) 1f else 0f,
        label = "fastScrollAlpha"
    )
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = modifier
            .width(32.dp)
            .fillMaxHeight()
            .padding(top = 84.dp, bottom = 96.dp)
    ) {
        val trackHeight = maxHeight
        val thumbHeight = 56.dp
        val travel = (trackHeight - thumbHeight).coerceAtLeast(0.dp)
        val thumbY = travel * fraction.coerceIn(0f, 1f)
        val trackPx = with(density) { trackHeight.toPx() }
        val thumbPx = with(density) { thumbHeight.toPx() }
        fun fractionForY(y: Float): Float =
            if (trackPx <= thumbPx) 0f
            else ((y - thumbPx / 2f) / (trackPx - thumbPx)).coerceIn(0f, 1f)

        // Track (visual only, slim).
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 3.dp)
                .width(4.dp)
                .fillMaxHeight()
                .graphicsLayer(alpha = alpha * 0.35f)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White)
        )
        // Thumb.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(y = thumbY)
                .padding(end = 2.dp)
                .width(if (dragging) 9.dp else 6.dp)
                .height(thumbHeight)
                .graphicsLayer(alpha = alpha)
                .clip(RoundedCornerShape(999.dp))
                .background(GalleryColors.Accent)
        )
        // Bubble label while dragging or scrolling.
        if ((dragging || scrolling) && label.isNotEmpty()) {
            val bubbleY = (thumbY + thumbHeight / 2 - 20.dp)
                .coerceIn(0.dp, (trackHeight - 40.dp).coerceAtLeast(0.dp))
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-40).dp, y = bubbleY)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                BasicText(
                    label,
                    style = GalleryType.Button.copy(color = GalleryColors.Accent)
                )
            }
        }
        // Hit strip: tap to jump, drag to scrub.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onSeek(fractionForY(it.y)) })
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            onSeek(fractionForY(offset.y))
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            onSeek(fractionForY(change.position.y))
                        }
                    )
                }
        )
    }
}

// ---------------------------------------------------------------------------
// Photos screen: masonry of everything, oldest at top, newest at bottom.
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MasonryScreen(
    items: List<MediaItem>,
    loading: Boolean,
    gridState: LazyStaggeredGridState,
    sort: SortOption,
    selected: Set<String>,
    emptyText: String,
    topInset: Boolean = true,
    onToggleSelect: (MediaItem) -> Unit,
    onOpen: (Int) -> Unit,
    onDensityChange: (GridDensityOption) -> Unit = {}
) {
    val densitySettings = LocalGallerySettings.current
    var pinchZoom by remember { mutableFloatStateOf(1f) }
    val pinchState = rememberTransformableState { zoomChange, _, _ ->
        pinchZoom *= zoomChange
        val next = nextGridDensity(densitySettings.gridDensity, pinchZoom)
        if (next != densitySettings.gridDensity) {
            onDensityChange(next)
            pinchZoom = 1f
        }
    }
    Box(
        (if (topInset) Modifier.fillMaxSize().topBarInsets()
        else Modifier.fillMaxSize())
            // Pinch spreads/shrinks thumbnails (persisted density).
            // canPan=false: single-finger drags still scroll the grid.
            .transformable(state = pinchState, canPan = { false })
    ) {
        if (!loading && items.isEmpty()) {
            EmptyMessage(emptyText)
        } else {
            // items arrive newest-first; reverseLayout anchors the first
            // (newest) item at the bottom and stacks older items above it.
            // Result: the list reads in ascending date order top -> bottom,
            // the first view shows the newest photos, and scrolling up
            // goes back in time. New photos extend the list downwards.
            val settings = LocalGallerySettings.current
            // Decode thumbnails at roughly the on-screen cell size
            // (bucketed for stable cache keys) instead of a fixed 512px:
            // Adaptive(minCellDp) fits floor(width/minCell) columns, so
            // the real cell is width/columns wide.
            val screenWidthDp = LocalConfiguration.current.screenWidthDp
            val columns = maxOf(1, screenWidthDp / settings.gridDensity.minCellDp)
            val thumbnailPx = rememberThumbnailPx(
                cellWidthDp = screenWidthDp.toFloat() / columns
            )
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(settings.gridDensity.minCellDp.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                reverseLayout = true,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalItemSpacing = 2.dp
            ) {
                items(count = items.size, key = { items[it].uri.toString() }) { index ->
                    val item = items[index]
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(item.aspectRatio)
                            .clip(RoundedCornerShape(4.dp))
                            .combinedClickable(
                                onClick = {
                                    if (selected.isNotEmpty()) {
                                        onToggleSelect(item)
                                    } else onOpen(index)
                                },
                                onLongClick = { onToggleSelect(item) }
                            )
                    ) {
                        MediaThumbnail(
                            item = item,
                            modifier = Modifier.fillMaxSize(),
                            maxDimension = thumbnailPx
                        )
                        if (item.key() in selected) {
                            SelectionBadge()
                        }
                        if (item.isVideo && settings.showVideoBadges) {
                            VideoBadge(
                                item.durationMillis,
                                modifier = Modifier.align(Alignment.BottomStart)
                            )
                        }
                    }
                }
            }
            // Fast scroll: thumb bottom = end of reading order (newest in
            // the default sort), top = start (oldest). Bubble label follows
            // the sort. See visualScrollFraction in GalleryLogic.
            GridFastScrollBar(
                totalCount = items.size,
                reverseLayout = true,
                firstVisibleIndex = { gridState.firstVisibleItemIndex },
                visibleCount = { gridState.layoutInfo.visibleItemsInfo.size },
                isScrolling = { gridState.isScrollInProgress },
                labelFor = { firstVisible, visible ->
                    val topIndex = topVisibleIndex(
                        firstVisible, visible, items.size, reverseLayout = true
                    )
                    items.getOrNull(topIndex)
                        ?.let { scrollBubbleLabel(it, sort) } ?: ""
                },
                scrollToItem = { gridState.scrollToItem(it) },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Folders screen
// ---------------------------------------------------------------------------

@Composable
private fun FolderListScreen(
    folders: List<MediaFolder>,
    loading: Boolean,
    gridState: LazyGridState,
    topInset: Boolean = true,
    onOpen: (MediaFolder) -> Unit
) {
    // Nested layout: full-width list rows (cover, name, count, latest
    // date) — reads as a collection index inside the secondary tab,
    // distinct from the Photos masonry. Scroll state + fast scrollbar
    // behave as before.
    Box(
        if (topInset) Modifier.fillMaxSize().topBarInsets()
        else Modifier.fillMaxSize()
    ) {
        if (!loading && folders.isEmpty()) {
            EmptyMessage("No photos or videos found on this device.")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(1),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(folders, key = { it.bucketId }) { folder ->
                    val latest = remember(folder.bucketId, folder.cover.dateTakenMillis) {
                        SimpleDateFormat("MMM d, yyyy", Locale.US)
                            .format(Date(folder.cover.dateTakenMillis))
                    }
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val rowScale by animateFloatAsState(
                        targetValue = if (pressed) 0.98f else 1f,
                        animationSpec = tween(120), label = "folderRowScale"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(scaleX = rowScale, scaleY = rowScale)
                            .clip(RoundedCornerShape(16.dp))
                            .background(GalleryColors.Surface)
                            .clickable(
                                interactionSource = interaction,
                                indication = null
                            ) { onOpen(folder) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MediaThumbnail(
                            item = folder.cover,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            // 72dp cover: ~192px on a typical phone density.
                            maxDimension = 192
                        )
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GalleryIcon(
                                    R.drawable.ic_folder,
                                    contentDescription = null,
                                    tint = GalleryColors.Accent, size = 16.dp
                                )
                                BasicText(
                                    folder.name,
                                    style = GalleryType.Body,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            BasicText(
                                "${folder.count} items · latest $latest",
                                style = GalleryType.Caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        GalleryIcon(
                            R.drawable.ic_chevron_right,
                            contentDescription = null,
                            tint = GalleryColors.TextSecondary, size = 18.dp
                        )
                    }
                }
            }
            GridFastScrollBar(
                totalCount = folders.size,
                reverseLayout = false,
                firstVisibleIndex = { gridState.firstVisibleItemIndex },
                visibleCount = { gridState.layoutInfo.visibleItemsInfo.size },
                isScrolling = { gridState.isScrollInProgress },
                labelFor = { firstVisible, _ ->
                    folders.getOrNull(firstVisible)
                        ?.let { nameBubbleLabel(it.name) } ?: ""
                },
                scrollToItem = { gridState.scrollToItem(it) },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Photo grid screen
// ---------------------------------------------------------------------------

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun PhotoGridScreen(
    folder: MediaFolder,
    gridState: LazyGridState,
    selected: Set<String>,
    onBack: () -> Unit,
    onToggleSelect: (MediaItem) -> Unit,
    onOpen: (Int) -> Unit
) {
    val settings = LocalGallerySettings.current
    // Fixed 3 columns: cell is a third of the screen width.
    val thumbnailPx = rememberThumbnailPx(
        cellWidthDp = LocalConfiguration.current.screenWidthDp / 3f
    )
    Column(Modifier.fillMaxSize()) {
        TopBar(title = folder.name, subtitle = "${folder.count} items", onBack = onBack)
        Box(Modifier.fillMaxSize().bottomBarInsets()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(
                count = folder.items.size,
                key = { folder.items[it].uri.toString() }
            ) { index ->
                val item = folder.items[index]
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .combinedClickable(
                            onClick = {
                                if (selected.isNotEmpty()) {
                                    onToggleSelect(item)
                                } else onOpen(index)
                            },
                            onLongClick = { onToggleSelect(item) }
                        )
                ) {
                    MediaThumbnail(
                        item = item,
                        modifier = Modifier.fillMaxSize(),
                        maxDimension = thumbnailPx
                    )
                    if (item.key() in selected) {
                        SelectionBadge()
                    }
                    if (item.isVideo && settings.showVideoBadges) {
                        VideoBadge(
                            item.durationMillis,
                            modifier = Modifier.align(Alignment.BottomStart)
                        )
                    }
                }
            }
        }
        GridFastScrollBar(
            totalCount = folder.items.size,
            reverseLayout = false,
            firstVisibleIndex = { gridState.firstVisibleItemIndex },
            visibleCount = { gridState.layoutInfo.visibleItemsInfo.size },
            isScrolling = { gridState.isScrollInProgress },
            labelFor = { firstVisible, _ ->
                folder.items.getOrNull(firstVisible)
                    ?.let {
                        scrollBubbleLabel(it, SortOption.DATE_NEWEST_AT_BOTTOM)
                    } ?: ""
            },
            scrollToItem = { gridState.scrollToItem(it) },
            modifier = Modifier.align(Alignment.CenterEnd)
        )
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
    favorites: Set<String>,
    onBack: () -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onDelete: (MediaItem) -> Unit,
    onRename: (MediaItem) -> Unit,
    onTransfer: (TransferMode, MediaItem) -> Unit,
    onEdit: (MediaItem) -> Unit,
    onSlideshow: () -> Unit,
    onVault: (MediaItem) -> Unit,
    onViewOnMap: (MediaItem) -> Unit = {}
) {
    val context = LocalContext.current
    val settings = LocalGallerySettings.current
    val pagerState = rememberPagerState(initialPage = startIndex) { items.size }
    val current = items[pagerState.currentPage]
    var showInfo by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    // Actual bitmap on screen for the current photo (info panel shows
    // it so sharpness is verifiable: preview vs full decode).
    var displayedBitmap by remember(current.id) {
        mutableStateOf<Triple<Int, Int, Boolean>?>(null)
    }
    var chromeVisible by remember { mutableStateOf(true) }
    var showGestureHint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3500)
        showGestureHint = false
    }
    // Immersive auto-hide: chrome fades out after a few idle seconds
    // (Settings > Auto-hide viewer controls, on by default). Page
    // changes and opening info reset the timer; info stays until
    // dismissed because it was explicitly asked for.
    LaunchedEffect(
        chromeVisible, showInfo, pagerState.currentPage,
        settings.autoHideViewerChrome
    ) {
        if (chromeVisible && !showInfo && settings.autoHideViewerChrome) {
            kotlinx.coroutines.delay(4000)
            chromeVisible = false
        }
    }
    // System bars follow chrome: hidden (swipe from edge reveals them
    // transiently) for a pure photo, restored on exit.
    val activity = context as? Activity
    DisposableEffect(chromeVisible, activity) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (chromeVisible) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Gesture map (README): swipe L/R prev/next (pager), swipe up info,
    // swipe down hide info / close, long-press info, tap toggle chrome
    // (tap dismisses info first), double-tap zoom, pinch/pan zoomed.
    // The eye button hides everything in one tap; tap photo to restore.
    fun onTapPreview() {
        when (viewerTapAction(chromeVisible, showInfo)) {
            ViewerTapAction.HIDE_INFO -> showInfo = false
            ViewerTapAction.HIDE_CHROME -> chromeVisible = false
            ViewerTapAction.SHOW_CHROME -> chromeVisible = true
        }
    }
    fun hideEverything() {
        showInfo = false
        showGestureHint = false
        chromeVisible = false
    }
    fun onVerticalSwipe(totalDragY: Float, thresholdPx: Float) {
        when (viewerVerticalSwipeAction(totalDragY, showInfo, zoomed, thresholdPx)) {
            ViewerSwipeAction.SHOW_INFO -> showInfo = true
            ViewerSwipeAction.HIDE_INFO -> showInfo = false
            ViewerSwipeAction.CLOSE -> onBack()
            ViewerSwipeAction.NONE -> Unit
        }
    }

    // Photo fills the whole screen; chrome is transparent gradient
    // overlays, never lines of their own.
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            // Responsive paging: default snap threshold is half a
            // page, so quick short swipes snapped back and looked
            // ignored. Lower threshold + faster settle; neighbors
            // precomposed so their screen-res decode preloads and
            // the next swipe lands sharp instead of decoding then.
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapPositionalThreshold = VIEWER_PAGER_SNAP_THRESHOLD,
                snapAnimationSpec = tween(180)
            ),
            beyondViewportPageCount = 1,
            key = { items[it].id },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            if (item.isVideo) {
                VideoPlayer(
                    item = item,
                    isCurrent = page == pagerState.currentPage,
                    chromeVisible = chromeVisible,
                    onTap = ::onTapPreview,
                    onLongPress = { showInfo = true },
                    onVerticalSwipe = ::onVerticalSwipe
                )
            } else {
                ZoomableImage(
                    item = item,
                    isCurrent = page == pagerState.currentPage,
                    onBitmapDisplayed = { w, h, sharp ->
                        if (page == pagerState.currentPage) {
                            displayedBitmap = Triple(w, h, sharp)
                        }
                    },
                    onZoomChanged = { zoomed = it },
                    onTap = ::onTapPreview,
                    onLongPress = { showInfo = true },
                    onVerticalSwipe = ::onVerticalSwipe
                )
            }
        }

        if (showInfo) {
            InfoPanel(
                item = current,
                displayedBitmap = displayedBitmap,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = if (chromeVisible) 84.dp else 0.dp)
            )
        }
        if (showGestureHint && chromeVisible && !showInfo) {
            BasicText(
                "Tap to hide controls · swipe up for info · swipe down to close",
                style = GalleryType.Caption.copy(color = Color.White),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }

        // Top overlay: back, name/counter, eye (hide everything).
        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(tween(220)) { -it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                        )
                    )
                    .topBarInsets()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionButton(
                    "Back", iconRes = R.drawable.ic_chevron_left,
                    containerColor = Color.Black.copy(alpha = 0.35f),
                    onClick = onBack
                )
                Column(Modifier.weight(1f)) {
                    BasicText(
                        current.name,
                        style = GalleryType.Title.copy(color = Color.White),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    BasicText(
                        "${pagerState.currentPage + 1} of ${items.size}",
                        style = GalleryType.Caption.copy(
                            color = Color.White.copy(alpha = 0.8f)
                        ),
                        maxLines = 1
                    )
                }
                // Distraction-free hovering view button: one tap hides
                // title, tools, hint, info, and the system bars.
                ActionButton(
                    "Hide controls", iconRes = R.drawable.ic_eye_off,
                    containerColor = Color.Black.copy(alpha = 0.35f)
                ) { hideEverything() }
            }
        }

        // Bottom overlay: actions on a transparent gradient, scrollable.
        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(tween(220)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))
                        )
                    )
                    .bottomBarInsets()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val overlay = Color.Black.copy(alpha = 0.35f)
                ActionButton("Share", iconRes = R.drawable.ic_share, containerColor = overlay) { shareItem(context, current) }
                ActionButton(
                    "Favorite",
                    color = if (current.key() in favorites) {
                        GalleryColors.Accent
                    } else Color.White,
                    iconRes = R.drawable.ic_heart,
                    containerColor = overlay
                ) { onToggleFavorite(current) }
                ActionButton(
                    if (showInfo) "Hide info" else "Info",
                    color = Color.White,
                    iconRes = R.drawable.ic_info,
                    containerColor = overlay
                ) { showInfo = !showInfo }
                if (!current.isVideo) {
                    ActionButton("Edit", color = Color.White, iconRes = R.drawable.ic_sliders, containerColor = overlay) { onEdit(current) }
                }
                ActionButton("Rename", color = Color.White, iconRes = R.drawable.ic_type, containerColor = overlay) { onRename(current) }
                ActionButton("Move", color = Color.White, iconRes = R.drawable.ic_move, containerColor = overlay) { onTransfer(TransferMode.MOVE, current) }
                ActionButton("Copy", color = Color.White, iconRes = R.drawable.ic_copy, containerColor = overlay) { onTransfer(TransferMode.COPY, current) }
                ActionButton("Vault", color = Color.White, iconRes = R.drawable.ic_lock, containerColor = overlay) { onVault(current) }
                ActionButton("Slideshow", color = Color.White, iconRes = R.drawable.ic_slideshow, containerColor = overlay) { onSlideshow() }
                ActionButton("Delete", color = GalleryColors.Danger, iconRes = R.drawable.ic_trash, containerColor = overlay) {
                    onDelete(current)
                }
            }
        }
    }
}

@Composable
private fun InfoPanel(
    item: MediaItem,
    modifier: Modifier = Modifier,
    displayedBitmap: Triple<Int, Int, Boolean>? = null,
    onViewOnMap: (MediaItem) -> Unit = {}
) {
    val context = LocalContext.current
    val date = remember(item.dateTakenMillis) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(item.dateTakenMillis))
    }
    val geoPoint by produceState<GeoPoint?>(null, item.uri) {
        value = withContext(Dispatchers.IO) {
            MediaActions.readLatLong(context, item)
        }
    }
    val exifLines by produceState<List<String>>(emptyList(), item.uri) {
        value = withContext(Dispatchers.IO) {
            MediaActions.readExifLines(context, item)
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(GalleryColors.Surface.copy(alpha = 0.96f))
            .bottomBarInsets()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Same drag-handle + title pattern as the other sheets/popups.
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(999.dp))
                .background(GalleryColors.Divider)
                .padding(horizontal = 22.dp, vertical = 2.dp)
        ) {}
        BasicText(
            item.name, style = GalleryType.Title,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        BasicText("Folder: ${item.bucketName}", style = GalleryType.Caption)
        BasicText("Taken: $date", style = GalleryType.Caption)
        BasicText("Type: ${item.mimeType.ifBlank { if (item.isVideo) "video" else "image" }}",
            style = GalleryType.Caption)
        BasicText("Size: ${formatSize(item.sizeBytes)}", style = GalleryType.Caption)
        if (item.isVideo) {
            BasicText("Duration: ${formatDuration(item.durationMillis)}", style = GalleryType.Caption)
        }
        if (item.width > 0 && item.height > 0) {
            val megapixels = item.width.toLong() * item.height / 1_000_000.0
            BasicText(
                "Dimensions: ${item.width} × ${item.height} " +
                    "(${"%.1f".format(megapixels)} MP, " +
                    "aspect ${"%.2f".format(item.aspectRatio)})",
                style = GalleryType.Caption
            )
        }
        if (!item.isVideo) {
            BasicText(
                displayedBitmap?.let { (w, h, sharp) ->
                    "Showing: $w × $h" +
                        if (sharp) " (full decode)" else " (preview, loading full…)"
                } ?: "Showing: loading…",
                style = GalleryType.Caption
            )
        }
        BasicText(
            "Path: ${(item.relativePath ?: "").trimEnd('/')}/${item.name}",
            style = GalleryType.Caption
        )
        BasicText(
            "Exact size: ${item.sizeBytes} bytes · MediaStore id ${item.id} " +
                "· bucket ${item.bucketId}",
            style = GalleryType.Caption
        )
        exifLines.forEach { line ->
            BasicText(line, style = GalleryType.Caption)
        }
        geoPoint?.let { point ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BasicText(
                    "GPS: %.5f, %.5f".format(point.latitude, point.longitude),
                    style = GalleryType.Caption
                )
                ActionButton(
                    "View on map",
                    color = Color.White,
                    iconRes = R.drawable.ic_map_pin,
                    containerColor = Color.White.copy(alpha = 0.16f),
                    alwaysLabel = true
                ) { onViewOnMap(item) }
            }
        }
        BasicText(
            "Gestures: swipe left/right prev/next · swipe up info · drag " +
                "down close · long-press info · tap chrome · eye button " +
                "hide all · double-tap zoom · pinch zoom/pan",
            style = GalleryType.Caption.copy(color = GalleryColors.Accent)
        )
    }
}

/**
 * Full-size image: pinch-zoom, pan while zoomed, double-tap zoom toggle.
 *
 * Swipe fix: the old detectTransformGestures consumed every single-finger
 * drag, starving the HorizontalPager — left/right swipes barely worked.
 * transformable(canPan = { scale > 1 }) only claims single-finger drags
 * while zoomed; at 1x, horizontal drags go to the pager (prev/next) and
 * vertical drags go to the info/close detector below.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ZoomableImage(
    item: MediaItem,
    isCurrent: Boolean,
    onBitmapDisplayed: (width: Int, height: Int, sharp: Boolean) -> Unit =
        { _, _, _ -> },
    onZoomChanged: (Boolean) -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onVerticalSwipe: (totalDragY: Float, thresholdPx: Float) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenMaxPx = remember(configuration, density) {
        (maxOf(configuration.screenWidthDp, configuration.screenHeightDp) *
            density.density).roundToInt()
    }

    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    // Drag-down-to-close follows the finger and fades the photo.
    var dragDownY by remember(item.id) { mutableFloatStateOf(0f) }

    // Progressive loading: cached thumbnail paints instantly, then a
    // direct decode of the original swaps in (screen-res for
    // neighbors, higher for current, higher still when zoomed).
    // Same Image composable + ContentScale, so the swap has no
    // flicker or layout shift.
    // 1024 preview: 512 was visibly blurry if the sharp swap lagged.
    val preview by rememberBitmap(item, maxDimension = 1024)
    var sharp by remember(item.id) {
        mutableStateOf<Bitmap?>(
            ViewerBitmapCache.get(
                item.thumbnailKey(
                    viewerDecodeCap(screenMaxPx, true, 1f).maxDimension
                )
            ) ?: ViewerBitmapCache.get(
                item.thumbnailKey(
                    viewerDecodeCap(screenMaxPx, false, 1f).maxDimension
                )
            )
        )
    }
    val zoomTier = scale > 2f
    LaunchedEffect(item.id, isCurrent, zoomTier) {
        val cap = viewerDecodeCap(screenMaxPx, isCurrent, if (zoomTier) 3f else 1f)
        // Retry: a transient failure must not leave the preview up
        // forever with no indication.
        var attempt = 0
        while (attempt < 3) {
            val loaded = loadViewerBitmap(context, item, cap, isCurrent)
            if (loaded != null) {
                val existing = sharp
                if (existing == null ||
                    loaded.width.toLong() * loaded.height >=
                    existing.width.toLong() * existing.height
                ) {
                    sharp = loaded
                }
                break
            }
            attempt++
            if (attempt < 3) kotlinx.coroutines.delay(300L * attempt)
        }
    }
    // Never let a tiny "sharp" bitmap replace a larger preview, and
    // only label it full decode when its dimensions prove it.
    val sharpIsFull = sharp?.let {
        viewerBitmapIsFullDecode(
            it.width, it.height, item.width, item.height,
            viewerDecodeCap(screenMaxPx, true, 1f)
        )
    } == true
    val bitmap = listOfNotNull(sharp, preview)
        .maxByOrNull { it.width.toLong() * it.height }
    LaunchedEffect(bitmap, isCurrent, sharpIsFull) {
        if (isCurrent && bitmap != null) {
            onBitmapDisplayed(bitmap.width, bitmap.height, sharpIsFull)
        }
    }

    // Only the visible page controls pager scrolling (adjacent pages
    // are composed too and would otherwise report their state).
    // Leaving a page resets its zoom so returning to it (or the
    // shared zoomed flag) never blocks paging.
    LaunchedEffect(isCurrent) {
        if (!isCurrent) {
            scale = 1f
            offset = Offset.Zero
            dragDownY = 0f
        }
    }
    LaunchedEffect(scale, isCurrent) {
        if (isCurrent) onZoomChanged(scale > 1f)
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val raw = (scale * zoomChange).coerceIn(1f, 6f)
        // Pinching back out snaps to exactly 1x (see
        // viewerSnappedScale); zooming in is never snapped, or a
        // pinch could never get started.
        scale = if (zoomChange < 1f) viewerSnappedScale(raw) else raw
        offset = if (scale > 1f) offset + panChange else Offset.Zero
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .transformable(state = transformState, canPan = { scale > 1f })
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f; offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .then(
                if (scale <= 1f) {
                    Modifier.viewerVerticalDrag(
                        onDragY = { dragDownY = it.coerceAtLeast(0f) },
                        onDragEnd = { totalDragY ->
                            dragDownY = 0f
                            onVerticalSwipe(totalDragY, with(density) { 72.dp.toPx() })
                        },
                        onDragCancel = { dragDownY = 0f }
                    )
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                // Default FilterQuality.Low downscales a 12MP bitmap
                // to screen size with poor filtering = blurry.
                // High is the sharp downscale; cost is one image.
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        // No layer at rest: an identity graphicsLayer
                        // forces an extra resampling pass at scale 1.
                        if (scale > 1f || dragDownY > 0f) {
                            Modifier.graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y + dragDownY,
                                alpha = 1f -
                                    (dragDownY / 900f).coerceIn(0f, 0.45f)
                            )
                        } else Modifier
                    )
            )
        } else {
            BasicText(
                "Loading…",
                style = GalleryType.Caption
            )
        }
    }
}

/**
 * Vertical info/close drag that only claims clearly-vertical
 * movement. The stock detectVerticalDragGestures raced the pager
 * for diagonal quick swipes and sometimes won, so next/prev swipes
 * did nothing. Here, once movement passes touch slop without being
 * clearly vertical, this detector stands down without consuming
 * anything and the pager owns the gesture.
 */
private fun Modifier.viewerVerticalDrag(
    onDragY: (Float) -> Unit,
    onDragEnd: (totalDragY: Float) -> Unit,
    onDragCancel: () -> Unit
): Modifier = pointerInput(Unit) {
    val touchSlop = viewConfiguration.touchSlop
    awaitPointerEventScope {
        while (true) {
            val down = awaitFirstDown(requireUnconsumed = false)
            var totalX = 0f
            var totalY = 0f
            var claimed = false
            var stoodDown = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: break
                if (!change.pressed) {
                    if (claimed) onDragEnd(totalY) else onDragCancel()
                    break
                }
                val delta = change.positionChange()
                totalX += delta.x
                totalY += delta.y
                if (!claimed && !stoodDown) {
                    val distance = maxOf(
                        kotlin.math.abs(totalX), kotlin.math.abs(totalY)
                    )
                    if (distance > touchSlop) {
                        if (viewerDragIsVertical(totalX, totalY)) {
                            claimed = true
                        } else {
                            // Horizontal/diagonal: pager's gesture.
                            stoodDown = true
                        }
                    }
                }
                if (claimed) {
                    change.consume()
                    onDragY(totalY)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Selection bar, tools panel, dialogs (all labeled, nothing hidden)
// ---------------------------------------------------------------------------

@Composable
private fun SelectionBar(
    count: Int,
    onShare: () -> Unit,
    onFavorite: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onVault: () -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().bottomBarInsets().padding(bottom = 14.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .entrySlide()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.85f))
                .horizontalScroll(rememberScrollState())
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText("$count selected", style = GalleryType.Button)
            ActionButton("Share", iconRes = R.drawable.ic_share, onClick = onShare)
            ActionButton("Favorite", iconRes = R.drawable.ic_heart, onClick = onFavorite)
            ActionButton("Move", iconRes = R.drawable.ic_move, onClick = onMove)
            ActionButton("Copy", iconRes = R.drawable.ic_copy, onClick = onCopy)
            ActionButton("Vault", iconRes = R.drawable.ic_lock, onClick = onVault)
            ActionButton("Delete", color = GalleryColors.Danger, iconRes = R.drawable.ic_trash, onClick = onDelete)
            ActionButton("Done", iconRes = R.drawable.ic_check, onClick = onDone)
        }
    }
}

@Composable
private fun LabeledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(GalleryColors.SurfacePressed)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            BasicText(placeholder, style = GalleryType.Caption)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = GalleryType.Body,
            cursorBrush = SolidColor(GalleryColors.Accent),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().then(
                if (focusRequester != null) {
                    Modifier.focusRequester(focusRequester)
                } else Modifier
            )
        )
    }
}


/** Sheet drag handle: swipe down past a threshold to dismiss the sheet. */
@Composable
private fun SheetDragHandle(onDismiss: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(28.dp)
            .pointerInput(Unit) {
                var totalDragY = 0f
                val thresholdPx = 56.dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = { totalDragY = 0f },
                    onDragEnd = {
                        if (totalDragY >= thresholdPx) onDismiss()
                    },
                    onDragCancel = { totalDragY = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        totalDragY += dragAmount
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.width(44.dp).height(5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(GalleryColors.TextSecondary.copy(alpha = 0.6f))
        )
    }
}

@Composable
private fun ToolsPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    sort: SortOption,
    onSortChange: (SortOption) -> Unit,
    folders: List<MediaFolder>,
    hiddenBucketIds: Set<Long>,
    onToggleHidden: (Long) -> Unit,
    resultCount: Int = 0,
    onSlideshow: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .topBarInsets()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClose() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .entrySlide()
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(GalleryColors.Surface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { /* consume: taps on sheet don't close it */ }
                .bottomBarInsets()
                .imePadding()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetDragHandle(onDismiss = onClose)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GalleryIcon(
                        R.drawable.ic_sliders, contentDescription = null,
                        tint = GalleryColors.Accent
                    )
                    BasicText("Search / Sort / Hide", style = GalleryType.Title)
                }
                ActionButton("Close", iconRes = R.drawable.ic_x, onClick = onClose, alwaysLabel = true)
            }
            // Bottom-anchored for one-handed use: field sits just above
            // the keyboard (imePadding on the sheet), autofocused.
            val searchFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                runCatching { searchFocus.requestFocus() }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LabeledTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = "Search by name or folder…",
                    modifier = Modifier.weight(1f),
                    focusRequester = searchFocus
                )
                if (query.isNotEmpty()) {
                    ActionButton(
                        "Clear", iconRes = R.drawable.ic_x,
                        alwaysLabel = true
                    ) { onQueryChange("") }
                }
            }
            BasicText(
                if (query.isBlank()) {
                    "$resultCount items"
                } else "$resultCount match(es) for \"$query\"",
                style = GalleryType.Caption
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GalleryIcon(
                    R.drawable.ic_sort, contentDescription = null,
                    tint = GalleryColors.TextPrimary, size = 16.dp
                )
                BasicText("Sort", style = GalleryType.Button)
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SortOption.entries.forEach { option ->
                    ActionButton(
                        label = option.label,
                        color = if (option == sort) {
                            GalleryColors.Accent
                        } else GalleryColors.TextPrimary,
                        iconRes = if (option == sort) {
                            R.drawable.ic_check
                        } else R.drawable.ic_circle,
                        alwaysLabel = true,
                        onClick = { onSortChange(option) }
                    )
                }
            }
            ActionButton("Start slideshow", iconRes = R.drawable.ic_slideshow, onClick = onSlideshow, alwaysLabel = true)
            BasicText(
                "Hide folders (excluded from Photos and Folders)",
                style = GalleryType.Button
            )
            folders.forEach { folder ->
                val hidden = folder.bucketId in hiddenBucketIds
                ActionButton(
                    label = (if (hidden) "Hidden: " else "Shown: ") +
                        "${folder.name} (${folder.count})",
                    iconRes = if (hidden) {
                        R.drawable.ic_eye_off
                    } else R.drawable.ic_eye,
                    alwaysLabel = true,
                    onClick = { onToggleHidden(folder.bucketId) }
                )
            }
        }
    }
}

@Composable
private fun DestinationPicker(
    title: String,
    knownPaths: List<String>,
    onCancel: () -> Unit,
    onPick: (String) -> Unit
) {
    var newFolder by remember { mutableStateOf("") }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .topBarInsets(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .entrySlide()
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(GalleryColors.Surface)
                .bottomBarInsets()
                .imePadding()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetDragHandle(onDismiss = onCancel)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(title, style = GalleryType.Title)
                ActionButton("Cancel", iconRes = R.drawable.ic_x, onClick = onCancel, alwaysLabel = true)
            }
            knownPaths.forEach { path ->
                ActionButton(path, iconRes = R.drawable.ic_folder, alwaysLabel = true) { onPick(path) }
            }
            LabeledTextField(
                value = newFolder,
                onValueChange = { newFolder = it },
                placeholder = "New folder name under Pictures/…",
                modifier = Modifier.fillMaxWidth()
            )
            ActionButton("Use new folder", iconRes = R.drawable.ic_folder_plus, alwaysLabel = true) {
                if (newFolder.isNotBlank()) {
                    onPick(destinationRelativePath(newFolder))
                }
            }
        }
    }
}

@Composable
private fun RenameDialog(
    item: MediaItem,
    onCancel: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(item.uri) {
        mutableStateOf(item.name.substringBeforeLast('.'))
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .screenInsets().imePadding(),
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
            BasicText("Rename", style = GalleryType.Title)
            BasicText("Current: ${item.name}", style = GalleryType.Caption)
            LabeledTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "New name",
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Cancel", iconRes = R.drawable.ic_x, onClick = onCancel, alwaysLabel = true)
                ActionButton("Rename", iconRes = R.drawable.ic_check, alwaysLabel = true) { onConfirm(name) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Video playback (platform VideoView, custom labeled controls)
// ---------------------------------------------------------------------------

@Composable
private fun VideoPlayer(
    item: MediaItem,
    isCurrent: Boolean,
    chromeVisible: Boolean = true,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onVerticalSwipe: (totalDragY: Float, thresholdPx: Float) -> Unit
) {
    val autoplay = LocalGallerySettings.current.videoAutoplay
    var playing by remember(item.uri) { mutableStateOf(false) }
    var videoView by remember { mutableStateOf<VideoView?>(null) }

    DisposableEffect(item.uri) {
        onDispose { videoView?.stopPlayback() }
    }
    LaunchedEffect(isCurrent, autoplay) {
        if (!isCurrent) {
            videoView?.pause()
            playing = false
        } else if (autoplay) {
            videoView?.start()
            playing = true
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(item.uri)
                    setOnPreparedListener {
                        if (autoplay && isCurrent) {
                            start(); playing = true
                        } else seekTo(1)
                    }
                    setOnCompletionListener { playing = false }
                    videoView = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        // Transparent gesture layer over the VideoView surface: without it
        // the AndroidView swallows touches and pager swipe prev/next (and
        // vertical info/close swipes) do not work on video pages. The
        // labeled controls row below sits on top of this layer.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(item.uri) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onLongPress = { onLongPress() }
                    )
                }
                .pointerInput(item.uri) {
                    var totalDragY = 0f
                    val thresholdPx = 72.dp.toPx()
                    detectVerticalDragGestures(
                        onDragStart = { totalDragY = 0f },
                        onDragEnd = { onVerticalSwipe(totalDragY, thresholdPx) },
                        onDragCancel = { totalDragY = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            totalDragY += dragAmount
                        }
                    )
                }
        )
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
        Row(
            modifier = Modifier
                .padding(bottom = 92.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionButton("-10s", iconRes = R.drawable.ic_rewind, alwaysLabel = true) {
                videoView?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) }
            }
            ActionButton(
                if (playing) "Pause" else "Play",
                iconRes = if (playing) R.drawable.ic_pause else R.drawable.ic_play
            ) {
                val view = videoView ?: return@ActionButton
                if (view.isPlaying) {
                    view.pause(); playing = false
                } else {
                    view.start(); playing = true
                }
            }
            ActionButton("+10s", iconRes = R.drawable.ic_fast_forward, alwaysLabel = true) {
                videoView?.let { it.seekTo(it.currentPosition + 10_000) }
            }
        }
        }
    }
}

// ---------------------------------------------------------------------------
// Slideshow
// ---------------------------------------------------------------------------

@Composable
private fun SlideshowScreen(
    items: List<MediaItem>,
    intervalSeconds: Int = 3,
    onClose: () -> Unit
) {
    var index by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var chromeVisible by remember { mutableStateOf(true) }
    val autoHide = LocalGallerySettings.current.autoHideViewerChrome
    if (items.isEmpty()) {
        EmptyMessage("Nothing to show.")
        return
    }
    val item = items[index.coerceIn(0, items.lastIndex)]
    LaunchedEffect(index, playing, intervalSeconds) {
        if (playing) {
            kotlinx.coroutines.delay(intervalSeconds * 1000L)
            index = nextSlideshowIndex(index, items.size)
        }
    }
    LaunchedEffect(chromeVisible, autoHide) {
        if (chromeVisible && autoHide) {
            kotlinx.coroutines.delay(4000)
            chromeVisible = false
        }
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { chromeVisible = !chromeVisible })
            },
        contentAlignment = Alignment.Center
    ) {
        if (item.isVideo) {
            // Full-screen poster: larger than a grid thumbnail, but no
            // need for viewer-size decode of a video frame.
            MediaThumbnail(
                item = item,
                modifier = Modifier.fillMaxSize(),
                maxDimension = 1024
            )
        } else {
            val bitmap by rememberBitmap(item, maxDimension = 2048)
            bitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(tween(220)) { -it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                        )
                    )
                    .topBarInsets()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionButton(
                    "Close", iconRes = R.drawable.ic_chevron_left,
                    containerColor = Color.Black.copy(alpha = 0.35f),
                    onClick = onClose
                )
                Column(Modifier.weight(1f)) {
                    BasicText(
                        "Slideshow",
                        style = GalleryType.Title.copy(color = Color.White),
                        maxLines = 1
                    )
                    BasicText(
                        "${index + 1} of ${items.size} — ${item.name}",
                        style = GalleryType.Caption.copy(
                            color = Color.White.copy(alpha = 0.8f)
                        ),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                ActionButton(
                    "Hide controls", iconRes = R.drawable.ic_eye_off,
                    containerColor = Color.Black.copy(alpha = 0.35f)
                ) { chromeVisible = false }
            }
        }
        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(tween(220)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))
                        )
                    )
                    .bottomBarInsets()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val overlay = Color.Black.copy(alpha = 0.35f)
                ActionButton("Prev", color = Color.White, iconRes = R.drawable.ic_skip_back, containerColor = overlay) {
                    index = if (index == 0) items.lastIndex else index - 1
                }
                ActionButton(
                    if (playing) "Pause" else "Play",
                    color = Color.White,
                    iconRes = if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                    containerColor = overlay
                ) { playing = !playing }
                ActionButton("Next", color = Color.White, iconRes = R.drawable.ic_skip_forward, containerColor = overlay) {
                    index = nextSlideshowIndex(index, items.size)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Basic editor: rotate, straighten, center-crop presets; saves a copy.
// (No free-form crop handles or filters — see README.)
// ---------------------------------------------------------------------------

@Composable
private fun EditorScreen(
    item: MediaItem,
    onClose: () -> Unit,
    onSaved: () -> Unit,
    onNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val bitmap by rememberBitmap(item, maxDimension = 2048)
    var quarterTurns by remember(item.uri) { mutableStateOf(0) }
    var straightenDegrees by remember(item.uri) { mutableFloatStateOf(0f) }
    var cropAspect by remember(item.uri) { mutableStateOf<Float?>(null) }
    var saving by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar(title = "Edit", subtitle = item.name, onBack = onClose)
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = bitmap
            if (bmp == null) {
                BasicText("Loading…", style = GalleryType.Caption)
            } else {
                val aspect = cropAspect
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(
                            aspect ?: (bmp.width.toFloat() / bmp.height)
                        )
                        .graphicsLayer(
                            rotationZ = quarterTurns * 90f + straightenDegrees
                        )
                )
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .background(GalleryColors.Surface)
                .bottomBarInsets()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionButton("Rotate 90°", iconRes = R.drawable.ic_rotate_cw, alwaysLabel = true) { quarterTurns = (quarterTurns + 1) % 4 }
                ActionButton("Straighten -1°", iconRes = R.drawable.ic_rotate_ccw, alwaysLabel = true) {
                    straightenDegrees = (straightenDegrees - 1f).coerceAtLeast(-15f)
                }
                ActionButton("Straighten +1°", iconRes = R.drawable.ic_rotate_cw, alwaysLabel = true) {
                    straightenDegrees = (straightenDegrees + 1f).coerceAtMost(15f)
                }
                ActionButton("Reset", iconRes = R.drawable.ic_undo, alwaysLabel = true) {
                    quarterTurns = 0; straightenDegrees = 0f; cropAspect = null
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionButton("Crop: Full", iconRes = R.drawable.ic_crop, alwaysLabel = true) { cropAspect = null }
                ActionButton("Crop: Square", iconRes = R.drawable.ic_crop, alwaysLabel = true) { cropAspect = 1f }
                ActionButton("Crop: 4:3", iconRes = R.drawable.ic_crop, alwaysLabel = true) { cropAspect = 4f / 3f }
                ActionButton("Crop: 3:4", iconRes = R.drawable.ic_crop, alwaysLabel = true) { cropAspect = 3f / 4f }
                ActionButton("Crop: 16:9", iconRes = R.drawable.ic_crop, alwaysLabel = true) { cropAspect = 16f / 9f }
            }
            BasicText(
                "Straighten: ${straightenDegrees.toInt()}° — saves a copy, " +
                    "original untouched.",
                style = GalleryType.Caption
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Cancel", iconRes = R.drawable.ic_x, onClick = onClose)
                ActionButton(
                    if (saving) "Saving…" else "Save copy",
                    iconRes = R.drawable.ic_save
                ) {
                    val bmp = bitmap ?: return@ActionButton
                    if (saving) return@ActionButton
                    saving = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val edited = transformBitmap(
                                bmp, quarterTurns * 90f + straightenDegrees,
                                cropAspect
                            )
                            MediaActions.saveEditedBitmap(context, edited, item.name)
                        }
                        saving = false
                        if (ok) onSaved() else onNotice("Save failed")
                    }
                }
            }
        }
    }
}

private fun transformBitmap(
    source: Bitmap,
    rotationDegrees: Float,
    cropAspect: Float?
): Bitmap {
    var result = source
    if (cropAspect != null) {
        val (x, y, w, h) = centerCropRect(source.width, source.height, cropAspect)
        if (w > 0 && h > 0) {
            result = Bitmap.createBitmap(source, x, y, w, h)
        }
    }
    if (rotationDegrees % 360f != 0f) {
        val matrix = Matrix().apply { postRotate(rotationDegrees) }
        result = Bitmap.createBitmap(
            result, 0, 0, result.width, result.height, matrix, true
        )
    }
    return result
}

// ---------------------------------------------------------------------------
// Private vault screen (PIN gate + encrypted entries)
// ---------------------------------------------------------------------------

@Composable
private fun VaultScreen(
    store: GalleryStore,
    vault: Vault,
    gridState: LazyGridState,
    topInset: Boolean = true,
    onNotice: (String) -> Unit,
    onReload: () -> Unit
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var unlocked by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var viewing by remember { mutableStateOf<VaultEntry?>(null) }

    fun refresh() {
        scope.launch {
            entries = withContext(Dispatchers.IO) { vault.entries() }
        }
    }
    LaunchedEffect(unlocked) { if (unlocked) refresh() }

    if (!unlocked) {
        Column(
            Modifier.fillMaxSize().screenInsets().imePadding().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GalleryIcon(
                R.drawable.ic_lock, contentDescription = null,
                tint = GalleryColors.Accent, size = 40.dp
            )
            Spacer(Modifier.height(12.dp))
            BasicText("Private vault", style = GalleryType.Title)
            Spacer(Modifier.height(12.dp))
            BasicText(
                if (store.hasVaultPin) {
                    "Enter your PIN. Vault files are AES-GCM encrypted " +
                        "with an AndroidKeyStore key."
                } else {
                    "Set a PIN (4+ digits). Vault files are AES-GCM " +
                        "encrypted with an AndroidKeyStore key. " +
                        "Forgot PIN = vault stays locked; there is no reset."
                },
                style = GalleryType.Body.copy(textAlign = TextAlign.Center)
            )
            Spacer(Modifier.height(16.dp))
            LabeledTextField(
                value = pin,
                onValueChange = { pin = it.filter { c -> c.isDigit() }.take(12) },
                placeholder = "PIN",
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            ActionButton(
                if (store.hasVaultPin) "Unlock" else "Set PIN and open",
                iconRes = R.drawable.ic_lock_open
            ) {
                if (pin.length < 4) {
                    onNotice("PIN must be at least 4 digits")
                } else if (store.hasVaultPin) {
                    if (store.verifyVaultPin(pin)) {
                        unlocked = true; pin = ""
                    } else onNotice("Wrong PIN")
                } else {
                    store.setVaultPin(pin)
                    unlocked = true; pin = ""
                    onNotice("Vault PIN set")
                }
            }
        }
        return
    }

    Box(
        if (topInset) Modifier.fillMaxSize().topBarInsets()
        else Modifier.fillMaxSize()
    ) {
        if (entries.isEmpty()) {
            EmptyMessage(
                "Vault is empty. Open a photo and tap Vault, or long-press " +
                    "to select several, then Vault."
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 2.dp, end = 2.dp, top = 2.dp, bottom = 84.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clickable { viewing = entry }
                    ) {
                        VaultThumbnail(vault = vault, entry = entry)
                        BasicText(
                            entry.name,
                            style = GalleryType.Caption.copy(color = Color.White),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
        GridFastScrollBar(
            totalCount = entries.size,
            reverseLayout = false,
            firstVisibleIndex = { gridState.firstVisibleItemIndex },
            visibleCount = { gridState.layoutInfo.visibleItemsInfo.size },
            isScrolling = { gridState.isScrollInProgress },
            labelFor = { firstVisible, _ ->
                entries.getOrNull(firstVisible)
                    ?.let { nameBubbleLabel(it.name) } ?: ""
            },
            scrollToItem = { gridState.scrollToItem(it) },
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        Box(
            Modifier.fillMaxSize().padding(12.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            ActionButton("Lock", iconRes = R.drawable.ic_lock) { unlocked = false; viewing = null }
        }
    }

    viewing?.let { entry ->
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f))
        ) {
            Column(Modifier.fillMaxSize()) {
                TopBar(title = entry.name, onBack = { viewing = null })
                Box(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    VaultThumbnail(
                        vault = vault, entry = entry,
                        modifier = Modifier.fillMaxSize(), fit = true
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(GalleryColors.Surface)
                        .bottomBarInsets()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ActionButton("Restore", iconRes = R.drawable.ic_archive) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                val bytes = vault.readBytes(entry)
                                bytes != null && MediaActions.saveRestoredBytes(
                                    context, bytes, entry.name,
                                    entry.mimeType, entry.isVideo
                                )
                            }
                            if (ok) {
                                withContext(Dispatchers.IO) { vault.remove(entry) }
                                viewing = null
                                refresh()
                                onReload()
                                onNotice("Restored to Pictures/GalleryVault")
                            } else onNotice("Restore failed")
                        }
                    }
                    ActionButton("Delete", color = GalleryColors.Danger, iconRes = R.drawable.ic_trash) {
                        scope.launch {
                            withContext(Dispatchers.IO) { vault.remove(entry) }
                            viewing = null
                            refresh()
                            onNotice("Deleted from vault")
                        }
                    }
                    ActionButton("Close", iconRes = R.drawable.ic_x) { viewing = null }
                }
            }
        }
    }
}

@Composable
private fun VaultThumbnail(
    vault: Vault,
    entry: VaultEntry,
    modifier: Modifier = Modifier.fillMaxSize(),
    fit: Boolean = false
) {
    val bitmap by produceState<Bitmap?>(null, entry.id) {
        value = withContext(Dispatchers.IO) {
            if (entry.isVideo) null else {
                vault.readBytes(entry)?.let { bytes ->
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = entry.name,
            contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
            modifier = modifier.background(GalleryColors.SurfacePressed)
        )
    } else {
        Box(
            modifier.background(GalleryColors.SurfacePressed),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GalleryIcon(
                    if (entry.isVideo) R.drawable.ic_video else R.drawable.ic_lock,
                    contentDescription = if (entry.isVideo) "Video" else "Locked",
                    tint = GalleryColors.TextSecondary,
                    size = 28.dp
                )
                if (entry.isVideo) {
                    BasicText("Video", style = GalleryType.Caption)
                }
            }
        }
    }
}


// ---------------------------------------------------------------------------
// Image loading: own memory+disk thumbnail cache, no image library
// ---------------------------------------------------------------------------

/**
 * Bucketed thumbnail dimension for a grid cell [cellWidthDp] wide on
 * this device. Callers that know their cell size pass the result as
 * [MediaThumbnail]'s maxDimension; the default (384) suits the ~3-column
 * grids in screens that don't compute it.
 */
@Composable
private fun rememberThumbnailPx(cellWidthDp: Float): Int {
    val density = LocalDensity.current.density
    return remember(cellWidthDp, density) {
        thumbnailBucketPx((cellWidthDp * density).roundToInt())
    }
}

@Composable
fun MediaThumbnail(
    item: MediaItem,
    modifier: Modifier = Modifier,
    maxDimension: Int = 384
) {
    val bitmap by rememberBitmap(item, maxDimension = maxDimension)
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

// Bounded decode concurrency: a fast fling composes dozens of cells at
// once, and unbounded parallel loadThumbnail/disk decodes thrash IO and
// CPU, starving the cells actually on screen. Waiting on the semaphore
// is cancellable, so cells scrolled away before their turn never decode
// at all. Viewer-size bitmaps get a smaller gate (they are ~25x the
// bytes of a thumbnail and the pager preloads neighbours).
private val thumbnailDecodeSemaphore = Semaphore(4)
private val viewerDecodeSemaphore = Semaphore(2)

/**
 * Loads a downscaled bitmap off the main thread, through [ThumbnailCache]
 * (memory LRU + capped disk cache for thumbnails; viewer-size is
 * memory-only). Cache misses fall back to the MediaStore load below.
 *
 * A memory-cache hit is the initial value, so recycled cells paint in
 * the first frame with no placeholder flash or coroutine hop.
 */
@Composable
private fun rememberBitmap(
    item: MediaItem,
    maxDimension: Int
): androidx.compose.runtime.State<Bitmap?> {
    val appContext = LocalContext.current.applicationContext
    val cacheMb = LocalGallerySettings.current.thumbnailCacheMb
    val key = remember(item.uri, item.sizeBytes, item.dateTakenMillis, maxDimension) {
        item.thumbnailKey(maxDimension)
    }
    val memoryHit = remember(key) { ThumbnailCache.getMemory(key) }
    return produceState<Bitmap?>(initialValue = memoryHit, key) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            ThumbnailCache.configure(appContext, cacheMb)
            // Another cell may have decoded the same item meanwhile.
            ThumbnailCache.getMemory(key) ?: run {
                val semaphore = if (maxDimension > ThumbnailCache.DISK_MAX_DIMENSION) {
                    viewerDecodeSemaphore
                } else {
                    thumbnailDecodeSemaphore
                }
                semaphore.withPermit {
                    // loadThumbnail blocks and ignores cancellation, so
                    // check before spending the decode and before
                    // caching a result nobody is waiting for.
                    if (!currentCoroutineContext().isActive) return@withPermit null
                    ThumbnailCache.get(key, maxDimension) ?: loadBitmap(
                        appContext, item.uri, maxDimension
                    )?.also {
                        if (currentCoroutineContext().isActive) {
                            ThumbnailCache.put(key, maxDimension, it)
                        }
                    }
                }
            }
        }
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
fun EmptyMessage(text: String) {
    Box(
        Modifier.fillMaxSize().screenInsets().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GalleryIcon(
                R.drawable.ic_image, contentDescription = null,
                tint = GalleryColors.TextSecondary, size = 40.dp
            )
            Spacer(Modifier.height(12.dp))
            BasicText(text, style = GalleryType.Body.copy(textAlign = TextAlign.Center))
        }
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

fun shareItems(context: Context, items: List<MediaItem>) {
    if (items.isEmpty()) return
    if (items.size == 1) {
        shareItem(context, items.first())
        return
    }
    val uris = ArrayList(items.map { it.uri })
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = when {
            items.all { !it.isVideo } -> "image/*"
            items.all { it.isVideo } -> "video/*"
            else -> "*/*"
        }
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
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
