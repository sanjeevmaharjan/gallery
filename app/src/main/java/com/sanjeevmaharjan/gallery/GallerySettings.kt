package com.sanjeevmaharjan.gallery

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * User settings, persisted in SharedPreferences via [GalleryStore] and
 * applied live through [LocalGallerySettings]. Pure data + (de)serialization
 * to a string map so defaults/round-trips are JVM-testable.
 *
 * Defaults are distraction-free: icon labels OFF, medium icons.
 */
enum class IconSizeOption(val label: String, val dp: Int) {
    SMALL("Small", 16),
    MEDIUM("Medium", 20),
    LARGE("Large", 24)
}

/** What the configurable secondary tab shows. Persisted; default Folders. */
enum class SecondaryTabOption(val label: String) {
    FOLDERS("Folders"),
    FAVORITES("Favorites"),
    VAULT("Vault")
}

/**
 * Tab label dynamics: with icon labels OFF (default) only the focused tab
 * shows its label (animated expand); with labels ON every tab is labeled.
 */
fun tabLabelVisible(selected: Boolean, showIconLabels: Boolean): Boolean =
    selected || showIconLabels

enum class GridDensityOption(val label: String, val minCellDp: Int) {
    COMPACT("Compact", 90),
    COMFORTABLE("Comfortable", 120),
    LARGE("Large", 160)
}

data class GallerySettings(
    val iconSize: IconSizeOption = IconSizeOption.MEDIUM,
    val showIconLabels: Boolean = false,
    val gridDensity: GridDensityOption = GridDensityOption.COMFORTABLE,
    val defaultSort: SortOption = SortOption.DATE_NEWEST_AT_BOTTOM,
    val slideshowSeconds: Int = 3,
    val confirmBeforeDelete: Boolean = true,
    val videoAutoplay: Boolean = false,
    val showVideoBadges: Boolean = true,
    val thumbnailCacheMb: Int = 250,
    val secondaryTab: SecondaryTabOption = SecondaryTabOption.FOLDERS,
    val autoHideViewerChrome: Boolean = true,
    /**
     * Online OpenStreetMap tiles on the map. Default OFF: zero network
     * until the user explicitly enables it (consent dialog on first map
     * open, or the Settings toggle). See MapScreen/TileCache.
     */
    val onlineMapTiles: Boolean = false,
    /** True once the online-map consent question has been answered. */
    val onlineMapConsentAsked: Boolean = false
) {
    fun toMap(): Map<String, String> = mapOf(
        KEY_ICON_SIZE to iconSize.name,
        KEY_SHOW_LABELS to showIconLabels.toString(),
        KEY_GRID_DENSITY to gridDensity.name,
        KEY_DEFAULT_SORT to defaultSort.name,
        KEY_SLIDESHOW_SECONDS to slideshowSeconds.toString(),
        KEY_CONFIRM_DELETE to confirmBeforeDelete.toString(),
        KEY_VIDEO_AUTOPLAY to videoAutoplay.toString(),
        KEY_VIDEO_BADGES to showVideoBadges.toString(),
        KEY_CACHE_MB to thumbnailCacheMb.toString(),
        KEY_SECONDARY_TAB to secondaryTab.name,
        KEY_AUTO_HIDE_CHROME to autoHideViewerChrome.toString(),
        KEY_ONLINE_MAP_TILES to onlineMapTiles.toString(),
        KEY_ONLINE_MAP_CONSENT_ASKED to onlineMapConsentAsked.toString()
    )

    companion object {
        const val KEY_ICON_SIZE = "settings_icon_size"
        const val KEY_SHOW_LABELS = "settings_show_icon_labels"
        const val KEY_GRID_DENSITY = "settings_grid_density"
        const val KEY_DEFAULT_SORT = "settings_default_sort"
        const val KEY_SLIDESHOW_SECONDS = "settings_slideshow_seconds"
        const val KEY_CONFIRM_DELETE = "settings_confirm_before_delete"
        const val KEY_VIDEO_AUTOPLAY = "settings_video_autoplay"
        const val KEY_VIDEO_BADGES = "settings_show_video_badges"
        const val KEY_CACHE_MB = "settings_thumbnail_cache_mb"
        const val KEY_SECONDARY_TAB = "settings_secondary_tab"
        const val KEY_AUTO_HIDE_CHROME = "settings_auto_hide_viewer_chrome"
        const val KEY_ONLINE_MAP_TILES = "settings_online_map_tiles"
        const val KEY_ONLINE_MAP_CONSENT_ASKED =
            "settings_online_map_consent_asked"

        val ALL_KEYS = listOf(
            KEY_ICON_SIZE, KEY_SHOW_LABELS, KEY_GRID_DENSITY, KEY_DEFAULT_SORT,
            KEY_SLIDESHOW_SECONDS, KEY_CONFIRM_DELETE, KEY_VIDEO_AUTOPLAY,
            KEY_VIDEO_BADGES, KEY_CACHE_MB, KEY_SECONDARY_TAB,
            KEY_AUTO_HIDE_CHROME, KEY_ONLINE_MAP_TILES,
            KEY_ONLINE_MAP_CONSENT_ASKED
        )

        /** Allowed discrete choices, shared by UI and validation. */
        val SLIDESHOW_CHOICES = listOf(2, 3, 5, 10)
        val CACHE_MB_CHOICES = listOf(100, 250, 500)

        /** Unknown/missing values fall back to defaults, never crash. */
        fun fromMap(map: Map<String, String?>): GallerySettings {
            val defaults = GallerySettings()
            return GallerySettings(
                iconSize = enumOrDefault(map[KEY_ICON_SIZE], defaults.iconSize),
                showIconLabels = map[KEY_SHOW_LABELS]?.toBooleanStrictOrNull()
                    ?: defaults.showIconLabels,
                gridDensity = enumOrDefault(
                    map[KEY_GRID_DENSITY], defaults.gridDensity
                ),
                defaultSort = enumOrDefault(
                    map[KEY_DEFAULT_SORT], defaults.defaultSort
                ),
                slideshowSeconds = map[KEY_SLIDESHOW_SECONDS]?.toIntOrNull()
                    ?.takeIf { it in SLIDESHOW_CHOICES }
                    ?: defaults.slideshowSeconds,
                confirmBeforeDelete = map[KEY_CONFIRM_DELETE]
                    ?.toBooleanStrictOrNull() ?: defaults.confirmBeforeDelete,
                videoAutoplay = map[KEY_VIDEO_AUTOPLAY]?.toBooleanStrictOrNull()
                    ?: defaults.videoAutoplay,
                showVideoBadges = map[KEY_VIDEO_BADGES]?.toBooleanStrictOrNull()
                    ?: defaults.showVideoBadges,
                thumbnailCacheMb = map[KEY_CACHE_MB]?.toIntOrNull()
                    ?.takeIf { it in CACHE_MB_CHOICES }
                    ?: defaults.thumbnailCacheMb,
                secondaryTab = enumOrDefault(
                    map[KEY_SECONDARY_TAB], defaults.secondaryTab
                ),
                autoHideViewerChrome = map[KEY_AUTO_HIDE_CHROME]
                    ?.toBooleanStrictOrNull() ?: defaults.autoHideViewerChrome,
                onlineMapTiles = map[KEY_ONLINE_MAP_TILES]
                    ?.toBooleanStrictOrNull() ?: defaults.onlineMapTiles,
                onlineMapConsentAsked = map[KEY_ONLINE_MAP_CONSENT_ASKED]
                    ?.toBooleanStrictOrNull()
                    ?: defaults.onlineMapConsentAsked
            )
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(
            name: String?,
            default: T
        ): T = enumValues<T>().firstOrNull { it.name == name } ?: default
    }
}

/** Current settings for the composition; defaults until GalleryApp sets it. */
val LocalGallerySettings = staticCompositionLocalOf { GallerySettings() }
