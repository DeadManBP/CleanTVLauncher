package ca.cleantvlauncher

import android.content.ComponentCallbacks2
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Memory trim helper modeled on CleanYourTV: release heavy background artwork
 * caches only while Home is off-screen so returning to Home remains instant
 * during brief transitions, while background streaming apps reclaim RAM.
 */
object MemoryTrimPolicy {
    fun shouldRelease(level: Int, homeVisible: Boolean): Boolean {
        if (homeVisible) return false
        return level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
    }
}

object KeepAwakePolicy {
    const val PREF_KEY = "keep_screen_awake"

    fun isEnabled(prefs: android.content.SharedPreferences): Boolean =
        prefs.getBoolean(PREF_KEY, false)

    fun setEnabled(prefs: android.content.SharedPreferences, enabled: Boolean) {
        prefs.edit().putBoolean(PREF_KEY, enabled).apply()
    }
}

enum class HomeLayoutMode(val prefValue: String, val badgeLabel: String) {
    BOTTOM_BAR("bottom_bar", "BOTTOM BAR"),
    SIDE_RAIL("side_rail", "SIDE RAIL");

    companion object {
        fun fromPref(value: String?): HomeLayoutMode =
            values().firstOrNull { it.prefValue == value } ?: BOTTOM_BAR
    }
}

enum class QuickStripMode(val prefValue: String, val badgeLabel: String) {
    AUTO("auto", "AUTO"),
    ON("on", "ALWAYS ON"),
    OFF("off", "OFF");

    fun shouldShow(layout: HomeLayoutMode): Boolean = when (this) {
        AUTO -> layout == HomeLayoutMode.SIDE_RAIL
        ON -> true
        OFF -> false
    }

    companion object {
        fun fromPref(value: String?): QuickStripMode =
            values().firstOrNull { it.prefValue == value } ?: AUTO
    }
}

enum class HeroStyle(val prefValue: String, val badgeLabel: String) {
    EDITORIAL("editorial", "EDITORIAL"),
    COMPACT_CARD("card", "COMPACT"),
    HIDDEN("hidden", "HIDDEN");

    companion object {
        fun fromPref(value: String?, legacyHeroVisible: Boolean = true): HeroStyle {
            if (!legacyHeroVisible && value == null) return HIDDEN
            return values().firstOrNull { it.prefValue == value } ?: EDITORIAL
        }
    }
}

enum class HomeNavTab(val label: String) {
    HOME("Home"),
    LIVE_TV("Live TV"),
    MOVIES("Movies"),
    SERIES("Series"),
    FAVOURITES("Favourites"),
    APPS("Apps"),
    CONTROL_CENTER("Control Center"),
    SETTINGS("Settings")
}

data class HomeTabFilterCandidate(
    val packageName: String,
    val label: String,
    val category: AppCategory
)

/**
 * Pure-JVM matcher backing the Home navigation tabs (Live TV / Movies / Series / Favourites)
 * plus concise tvOS-style hero metadata without hardcoding unavailable private Watch Next feeds.
 */
object HomeNavigationPolicy {
    private val liveTvKeywords = listOf(
        "tivimate", "iptv", "livetv", "live tv", "channels", "pluto", "playtv",
        "hdhomerun", "xtream", "perfectplayer", "televizo", "sparkle", "ott", "kodi"
    )
    private val movieStreamKeywords = listOf(
        "netflix", "primevideo", "amazonvideo", "prime video", "disney", "plex",
        "stremio", "crave", "tubi", "paramount", "appletv", "apple tv", "fandango",
        "crunchyroll", "youtube", "kodi", "jellyfin", "emby", "syncler"
    )
    private val seriesStreamKeywords = listOf(
        "netflix", "plex", "stremio", "disney", "primevideo", "amazonvideo",
        "prime video", "crave", "paramount", "crunchyroll", "tivimate", "iptv",
        "kodi", "jellyfin", "emby", "youtube", "globaltv", "cbc", "ctv"
    )

    fun tabsFor(mode: HomeLayoutMode): List<HomeNavTab> = when (mode) {
        HomeLayoutMode.BOTTOM_BAR -> listOf(
            HomeNavTab.HOME,
            HomeNavTab.LIVE_TV,
            HomeNavTab.MOVIES,
            HomeNavTab.SERIES,
            HomeNavTab.FAVOURITES,
            HomeNavTab.CONTROL_CENTER
        )
        HomeLayoutMode.SIDE_RAIL -> listOf(
            HomeNavTab.HOME,
            HomeNavTab.LIVE_TV,
            HomeNavTab.MOVIES,
            HomeNavTab.SERIES,
            HomeNavTab.APPS,
            HomeNavTab.SETTINGS
        )
    }

    fun filterAppsForTab(
        tab: HomeNavTab,
        allApps: List<HomeTabFilterCandidate>,
        favouritePackages: List<String>
    ): List<HomeTabFilterCandidate> {
        val byPkg = allApps.associateBy { it.packageName }
        return when (tab) {
            HomeNavTab.HOME -> favouritePackages.mapNotNull { byPkg[it] }
            HomeNavTab.FAVOURITES -> favouritePackages.mapNotNull { byPkg[it] }
            HomeNavTab.LIVE_TV -> {
                val matches = allApps.filter { app ->
                    val haystack = "${app.label} ${app.packageName}".lowercase(Locale.ROOT)
                    liveTvKeywords.any { haystack.contains(it) } ||
                        app.packageName == "ca.cleantvlauncher.xbox-input"
                }
                if (matches.isNotEmpty()) matches else allApps.filter { it.category == AppCategory.MEDIA }
            }
            HomeNavTab.MOVIES -> {
                val matches = allApps.filter { app ->
                    val haystack = "${app.label} ${app.packageName}".lowercase(Locale.ROOT)
                    movieStreamKeywords.any { haystack.contains(it) } || app.category == AppCategory.MEDIA
                }
                matches.sortedBy { app ->
                    val haystack = "${app.label} ${app.packageName}".lowercase(Locale.ROOT)
                    val idx = movieStreamKeywords.indexOfFirst { haystack.contains(it) }
                    if (idx >= 0) idx else 999
                }
            }
            HomeNavTab.SERIES -> {
                val matches = allApps.filter { app ->
                    val haystack = "${app.label} ${app.packageName}".lowercase(Locale.ROOT)
                    seriesStreamKeywords.any { haystack.contains(it) } || app.category == AppCategory.MEDIA
                }
                matches.sortedBy { app ->
                    val haystack = "${app.label} ${app.packageName}".lowercase(Locale.ROOT)
                    val idx = seriesStreamKeywords.indexOfFirst { haystack.contains(it) }
                    if (idx >= 0) idx else 999
                }
            }
            HomeNavTab.APPS, HomeNavTab.CONTROL_CENTER, HomeNavTab.SETTINGS -> allApps
        }
    }

    fun heroKickerAndSubtitle(
        packageName: String,
        label: String,
        category: AppCategory,
        isPinned: Boolean
    ): Pair<String, String> {
        val lower = "$label $packageName".lowercase(Locale.ROOT)
        return when {
            packageName == "ca.cleantvlauncher.xbox-input" ->
                "ACTIVE INPUT" to "HDMI 1  •  Console & Games"
            packageName == "ca.cleantvlauncher.weather" ->
                "WEATHER" to "Forecast & Conditions  •  Brockville"
            packageName == "ca.cleantvlauncher.drawer" ->
                "APP LIBRARY" to "All Installed TV Apps"
            packageName == "ca.cleantvlauncher.control-center" ->
                "QUICK MENU" to "Display  •  Audio  •  Inputs"
            packageName == "com.android.tv.settings" ->
                "LAUNCHER" to "Layout  •  Wallpaper  •  Updates"
            packageName == "ca.cleantvlauncher.favourites" ->
                "DOCK" to "Pin & Arrange Favourites"
            liveTvKeywords.any { lower.contains(it) } ->
                "FEATURED APP" to "Live TV  •  Channels  •  Streams"
            lower.contains("spotify") || lower.contains("music") ->
                "FEATURED APP" to "Music  •  Podcasts  •  Audio"
            lower.contains("youtube") ->
                "FEATURED APP" to "Videos  •  Live Streams"
            category == AppCategory.MEDIA ->
                (if (isPinned) "FEATURED APP" else "MEDIA APP") to "Movies  •  Series  •  Streaming"
            category == AppCategory.GAMES ->
                (if (isPinned) "FEATURED APP" else "GAMING") to "Games & Interactive"
            else ->
                (if (isPinned) "PINNED UTILITY" else "UTILITY") to "TV Tool & System"
        }
    }

    fun shouldAllowAction(
        lastKey: String,
        lastAtMs: Long,
        targetKey: String,
        nowMs: Long,
        minIntervalMs: Long = 450L,
        forceAllow: Boolean = false
    ): Boolean {
        if (forceAllow) return true
        return targetKey != lastKey || (nowMs - lastAtMs) >= minIntervalMs
    }
}

data class DiscoveredWallpaper(
    val uriString: String,
    val displayName: String,
    val sourceLabel: String,
    val modifiedEpochSec: Long,
    val dedupKey: String
)

/** Normalizes, filters, deduplicates, and sorts discovered images across Downloads, Pictures, USB, and MediaStore. */
object WallpaperDiscoveryPolicy {
    private val supportedExtensions = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif", "gif")

    fun isSupportedImageName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val trimmed = name.trim()
        if (trimmed.startsWith(".")) return false
        val ext = trimmed.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in supportedExtensions
    }

    fun isSupportedImageMimeOrName(mimeType: String?, name: String?): Boolean {
        if (!name.isNullOrBlank() && name.trim().startsWith(".")) return false
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        if (mime.startsWith("image/")) return true
        return isSupportedImageName(name)
    }

    fun isIgnoredDirectoryName(dirName: String?): Boolean {
        if (dirName.isNullOrBlank()) return true
        val lower = dirName.trim().lowercase(Locale.ROOT)
        return lower.startsWith(".") || lower == "android" || lower == "thumbnails"
    }

    fun sourceLabelForPath(pathOrRelative: String?): String {
        val normalized = pathOrRelative?.replace('\\', '/')?.lowercase(Locale.ROOT).orEmpty()
        return when {
            normalized.contains("/download") || normalized.startsWith("download") -> "DOWNLOADS"
            normalized.contains("sendfilestotv") -> "DOWNLOADS"
            normalized.contains("/pictures") || normalized.startsWith("pictures") -> "PICTURES"
            normalized.contains("/dcim") || normalized.startsWith("dcim") -> "CAMERA"
            normalized.startsWith("/storage/") && !normalized.startsWith("/storage/emulated/") -> "USB"
            else -> "GALLERY"
        }
    }

    fun canonicalDedupKey(filePath: String?, relativePath: String?, displayName: String, fallbackUri: String): String {
        val cleanedFile = filePath?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanedFile != null) {
            return cleanedFile.lowercase(Locale.ROOT)
        }
        val rel = relativePath?.trim()?.trim('/')?.lowercase(Locale.ROOT).orEmpty()
        val nameLower = displayName.trim().lowercase(Locale.ROOT)
        return if (rel.isNotEmpty() && nameLower.isNotEmpty()) {
            "$rel/$nameLower"
        } else if (nameLower.isNotEmpty()) {
            "name:$nameLower"
        } else {
            fallbackUri
        }
    }

    fun mergeAndSort(items: List<DiscoveredWallpaper>): List<DiscoveredWallpaper> {
        val byKey = LinkedHashMap<String, DiscoveredWallpaper>()
        for (item in items) {
            val existing = byKey[item.dedupKey]
            if (existing == null || item.modifiedEpochSec > existing.modifiedEpochSec) {
                byKey[item.dedupKey] = item
            }
        }
        return byKey.values.sortedWith(
            compareByDescending<DiscoveredWallpaper> { it.modifiedEpochSec }
                .thenBy { it.displayName.lowercase(Locale.ROOT) }
        )
    }
}


enum class ConnectivityLevel {
    ONLINE,
    NO_INTERNET,
    OFFLINE
}

data class NetworkPillPresentation(
    val level: ConnectivityLevel,
    val label: String
)

/** Formats an at-a-glance Wi-Fi/Ethernet status + rate string for the Home network pill. */
object NetworkPillState {
    fun format(
        connected: Boolean,
        validated: Boolean,
        transportName: String,
        rxBytesPerSec: Long?,
        txBytesPerSec: Long?
    ): NetworkPillPresentation {
        val level = when {
            !connected -> ConnectivityLevel.OFFLINE
            !validated -> ConnectivityLevel.NO_INTERNET
            else -> ConnectivityLevel.ONLINE
        }
        if (level == ConnectivityLevel.OFFLINE) {
            return NetworkPillPresentation(level, "●  $transportName OFFLINE")
        }
        val speedText = if (rxBytesPerSec != null && txBytesPerSec != null) {
            "↓ ${formatRate(rxBytesPerSec)}   ↑ ${formatRate(txBytesPerSec)}"
        } else {
            "$transportName CONNECTED"
        }
        val text = if (level == ConnectivityLevel.NO_INTERNET) {
            "●  NO INTERNET  ·  $speedText"
        } else {
            "●  $speedText"
        }
        return NetworkPillPresentation(level, text)
    }

    fun formatRate(bytesPerSecond: Long): String = when {
        bytesPerSecond >= 1_000_000L ->
            String.format(Locale.US, "%.1f MB/s", bytesPerSecond / 1_000_000.0)
        bytesPerSecond >= 1_000L ->
            String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1_000.0)
        else -> "${bytesPerSecond.coerceAtLeast(0L)} B/s"
    }
}

/** Picks the preferred TV app package to handle passthrough HDMI URIs without a chooser dialog. */
object LiveTvInputRouter {
    private val preferredPackages = listOf(
        "org.droidtv.playtv",
        "com.google.android.tv",
        "com.android.tv",
        "com.mediatek.wwtv.tvcenter"
    )

    fun selectPreferredPackage(
        resolvingPackages: List<String>,
        inputServicePackage: String?
    ): String? {
        if (resolvingPackages.isEmpty()) return null
        if (!inputServicePackage.isNullOrBlank() && inputServicePackage in resolvingPackages) {
            return inputServicePackage
        }
        for (preferred in preferredPackages) {
            if (preferred in resolvingPackages) return preferred
        }
        return resolvingPackages.first()
    }
}

/**
 * Pure-JVM RGB/HSV artwork sampler so ambient tinting and card backdrop colours can be
 * tested without Android graphics stubs.
 */
object ArtworkColorSampler {

    fun sampleAccentColor(argbPixels: IntArray, fallbackArgb: Int): Int {
        if (argbPixels.isEmpty()) return fallbackArgb
        var best = fallbackArgb
        var bestScore = -1f
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var visibleCount = 0

        for (px in argbPixels) {
            val alpha = (px ushr 24) and 0xFF
            if (alpha < 48) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            sumR += r
            sumG += g
            sumB += b
            visibleCount++

            val (h, s, v) = rgbToHsv(r, g, b)
            val score = s * (0.4f + 0.6f * v)
            if (v > 0.14f && score > bestScore) {
                bestScore = score
                best = hsvToRgb(h, (s * 1.12f).coerceAtMost(1f), max(0.55f, v))
            }
        }

        if (visibleCount == 0) return fallbackArgb
        if (bestScore < 0.22f) {
            val avgR = (sumR / visibleCount).toInt().coerceIn(0, 255)
            val avgG = (sumG / visibleCount).toInt().coerceIn(0, 255)
            val avgB = (sumB / visibleCount).toInt().coerceIn(0, 255)
            val (h, s, v) = rgbToHsv(avgR, avgG, avgB)
            return hsvToRgb(h, s, max(0.52f, v))
        }
        return best
    }

    /** Produces top and bottom dark-tinted card colours derived from an app's dominant colour. */
    fun darkCardGradientFromAccent(accentArgb: Int): Pair<Int, Int> {
        val r = (accentArgb ushr 16) and 0xFF
        val g = (accentArgb ushr 8) and 0xFF
        val b = accentArgb and 0xFF
        val top = argb(
            235,
            (22 + r * 0.18f).roundToInt().coerceIn(18, 86),
            (26 + g * 0.18f).roundToInt().coerceIn(22, 86),
            (35 + b * 0.18f).roundToInt().coerceIn(28, 96)
        )
        val bottom = argb(
            240,
            (15 + r * 0.09f).roundToInt().coerceIn(12, 48),
            (18 + g * 0.09f).roundToInt().coerceIn(14, 48),
            (25 + b * 0.09f).roundToInt().coerceIn(18, 56)
        )
        return top to bottom
    }

    fun withAlpha(rgbColor: Int, alpha: Int): Int =
        ((alpha.coerceIn(0, 255)) shl 24) or (rgbColor and 0x00FFFFFF)

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun rgbToHsv(r: Int, g: Int, b: Int): FloatArray {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val cmax = max(rf, max(gf, bf))
        val cmin = min(rf, min(gf, bf))
        val delta = cmax - cmin

        val h = when {
            delta < 1e-5f -> 0f
            cmax == rf -> 60f * (((gf - bf) / delta) % 6f)
            cmax == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val s = if (cmax <= 1e-5f) 0f else delta / cmax
        return floatArrayOf(h, s, cmax)
    }

    private fun hsvToRgb(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (rp, gp, bp) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((rp + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((gp + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((bp + m) * 255f).roundToInt().coerceIn(0, 255)
        return argb(255, r, g, b)
    }
}
