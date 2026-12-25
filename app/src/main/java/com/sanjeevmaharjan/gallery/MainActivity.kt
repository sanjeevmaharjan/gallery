package com.sanjeevmaharjan.gallery

import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {

    // Set by GalleryRoot at first real paint (index-cache paint, first
    // MediaStore chunk, finished load, or the permission screen).
    private val firstPaintReady = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Splash (core-splashscreen compat; system API on Android 12+):
        // must be installed before super.onCreate so the starting theme
        // (Theme.Gallery) swaps to postSplashScreenTheme correctly.
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        // Keep the splash only while the first paint is genuinely not
        // ready — no artificial delay. Hard cap so a slow/hung load can
        // never trap the user on the splash: the condition itself
        // expires, and the delayed runnable forces a frame so the
        // (per-draw) condition gets re-evaluated even if Compose is idle.
        val splashStartNanos = System.nanoTime()
        splashScreen.setKeepOnScreenCondition {
            !firstPaintReady.get() &&
                System.nanoTime() - splashStartNanos < SPLASH_MAX_NANOS
        }
        Handler(Looper.getMainLooper()).postDelayed(
            {
                firstPaintReady.set(true)
                window.decorView.invalidate()
            },
            SPLASH_MAX_MILLIS
        )
        // Fade the splash out, icon scaling up slightly. The compat
        // library delivers this on all API levels (iconView may be
        // null pre-31 / when no icon is shown); provider.remove() must
        // always run or the splash view would linger.
        splashScreen.setOnExitAnimationListener { provider ->
            provider.iconView?.animate()
                ?.scaleX(1.15f)?.scaleY(1.15f)?.alpha(0f)
                ?.setDuration(SPLASH_EXIT_MILLIS)
                ?.start()
            provider.view.animate()
                .alpha(0f)
                .setDuration(SPLASH_EXIT_MILLIS)
                .withEndAction { provider.remove() }
                .start()
        }

        // Edge-to-edge: photo fills behind the system bars in the
        // immersive viewer; screens pad content with insets helpers.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            GalleryTheme {
                GalleryRoot(onFirstPaintReady = { firstPaintReady.set(true) })
            }
        }
    }

    private companion object {
        const val SPLASH_MAX_MILLIS = 1_800L
        const val SPLASH_MAX_NANOS = SPLASH_MAX_MILLIS * 1_000_000L
        const val SPLASH_EXIT_MILLIS = 250L
    }
}

@Composable
private fun GalleryRoot(onFirstPaintReady: () -> Unit = {}) {
    val context = LocalContext.current
    val permissions = remember { MediaRepository.requiredPermissions() }

    fun hasPermission(): Boolean = permissions.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    // Full library access (not Android 14 "limited"/selected-photos-only).
    // The disk index mirrors the full library, so it is only read/written
    // in this mode; under limited access it would paint unselected items
    // and then be overwritten with just the selection.
    fun hasFullPermission(): Boolean = permissions
        .filter { it != android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED }
        .any {
            ContextCompat.checkSelfPermission(context, it) ==
                PackageManager.PERMISSION_GRANTED
        }

    var granted by remember { mutableStateOf(hasPermission()) }
    var folders by remember { mutableStateOf<List<MediaFolder>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        granted = results.values.any { it }
    }

    LaunchedEffect(granted, reloadTick) {
        if (!granted) {
            // Permission screen is the first paint; don't hold splash.
            onFirstPaintReady()
            return@LaunchedEffect
        }
        val startNanos = System.nanoTime()
        GalleryPerf.init(context)
        val useIndexCache = hasFullPermission()
        // Don't flash a loading state over content already on screen
        // (reloads after trash/move/etc. keep showing the current grid).
        loading = folders.isEmpty()

        // 1. Instant first paint from the previous scan's disk index.
        var cachedRecords: List<MediaIndexRecord> = emptyList()
        if (useIndexCache && folders.isEmpty()) {
            val cached = withContext(Dispatchers.IO) {
                val items = MediaIndexCache.load(context)
                Triple(
                    items.map { it.toIndexRecord() },
                    groupIntoFolders(items),
                    items.size
                )
            }
            if (cached.third > 0) {
                cachedRecords = cached.first
                folders = cached.second
                loading = false
                onFirstPaintReady()
                GalleryPerf.log(
                    "index cache paint (${cached.third} items)", startNanos
                )
            }
        }
        val paintedFromCache = cachedRecords.isNotEmpty()

        // 2. Background MediaStore refresh. With no cache painted,
        //    publish chunked partial lists so the first ~300 items
        //    appear before the whole library is read; with a cache
        //    painted, partials would shrink the grid, so skip them.
        val refreshDone = AtomicBoolean(false)
        // Partial-publish jobs hang off the effect scope, not the IO
        // withContext below (which would wait for them before returning).
        val effectScope = this
        val fresh = withContext(Dispatchers.IO) {
            MediaRepository.loadAll(
                context,
                onProgress = if (paintedFromCache) null else { partial ->
                    // Invoked on the IO thread; group off-main, then hop
                    // to Main. Guarded so a late partial cannot overwrite
                    // the final result or shrink what is already shown.
                    effectScope.launch(Dispatchers.Default) {
                        val grouped = groupIntoFolders(partial)
                        withContext(Dispatchers.Main) {
                            if (!refreshDone.get() &&
                                partial.size > folders.sumOf { it.count }
                            ) {
                                folders = grouped
                                loading = false
                                onFirstPaintReady()
                                GalleryPerf.log(
                                    "first chunk paint (${partial.size} items)",
                                    startNanos
                                )
                            }
                        }
                    }
                }
            )
        }
        refreshDone.set(true)
        GalleryPerf.log("mediastore refresh (${fresh.size} items)", startNanos)

        // 3. Diff: unchanged library -> keep the cached paint (and its
        //    scroll position) untouched. Changed (including a now-empty
        //    library — permission is granted, so trust the refresh and
        //    don't keep showing deleted items) -> swap in the fresh scan.
        val freshRecords = withContext(Dispatchers.Default) {
            fresh.map { it.toIndexRecord() }
        }
        // Baseline for the diff: the cached paint, or (on reloads) what
        // is already on screen, re-sorted newest-first to match the
        // refresh order the fingerprint expects.
        val baselineRecords = when {
            paintedFromCache -> cachedRecords
            folders.isNotEmpty() -> withContext(Dispatchers.Default) {
                folders.flatMap { it.items }
                    .map { it.toIndexRecord() }
                    .sortedByDescending { it.dateTakenMillis }
            }
            else -> emptyList()
        }
        val changed = baselineRecords.isEmpty() && freshRecords.isNotEmpty() ||
            indexChanged(baselineRecords, freshRecords)
        if (changed) {
            folders = withContext(Dispatchers.Default) {
                groupIntoFolders(fresh)
            }
        }
        loading = false
        // Covers paths with no earlier paint (empty/small library,
        // limited access): splash can go now regardless.
        onFirstPaintReady()

        // 4. Persist the fresh index off-main for the next cold start.
        if (useIndexCache && changed) {
            withContext(Dispatchers.IO) { MediaIndexCache.save(context, fresh) }
            GalleryPerf.log("index cache save", startNanos)
        }
    }

    if (granted) {
        GalleryApp(folders = folders, loading = loading, onReload = { reloadTick++ })
    } else {
        PermissionScreen(onRequest = { launcher.launch(permissions) })
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GalleryIcon(
            R.drawable.ic_image, contentDescription = null,
            tint = GalleryColors.Accent, size = 48.dp
        )
        BasicText(
            "Gallery", style = GalleryType.Title,
            modifier = Modifier.padding(top = 12.dp)
        )
        BasicText(
            "This gallery shows the photos and videos already on your phone, " +
                "organized by folder. Nothing leaves the device — there is no " +
                "account and no cloud. The only network use is optional " +
                "online map tiles, off unless you explicitly enable them.",
            style = GalleryType.Body.copy(textAlign = TextAlign.Center),
            modifier = Modifier.padding(vertical = 16.dp)
        )
        BasicText(
            "Allow photo access",
            style = GalleryType.Button.copy(color = GalleryColors.Background),
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(GalleryColors.Accent)
                .clickable(onClick = onRequest)
                .padding(horizontal = 22.dp, vertical = 14.dp)
        )
    }
}
