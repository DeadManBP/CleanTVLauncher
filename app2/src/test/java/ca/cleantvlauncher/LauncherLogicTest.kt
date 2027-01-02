package ca.cleantvlauncher

import android.content.SharedPreferences
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class LauncherLogicTest {

    @Test
    fun `favourites, hidden apps, and recent history preserve order and caps`() {
        val prefs = fakePrefs()

        saveFavouritePackages(prefs, listOf("com.plexapp.android", "ar.tvplayer.tv", "com.netflix.ninja"))
        assertEquals(
            listOf("com.plexapp.android", "ar.tvplayer.tv", "com.netflix.ninja"),
            loadFavouritePackages(prefs)
        )

        saveHiddenPackages(prefs, setOf("com.b.app", "com.a.app"))
        assertEquals(setOf("com.a.app", "com.b.app"), loadHiddenPackages(prefs))

        // Self packages must be ignored in launch history
        recordAppLaunch(prefs, "ca.cleantvlauncher.drawer")
        assertTrue(loadRecentPackages(prefs).isEmpty())

        // 15 distinct launches cap at 12 most-recent-first
        for (i in 1..15) {
            recordAppLaunch(prefs, "com.example.app$i")
        }
        recordAppLaunch(prefs, "com.example.app3")
        val recent = loadRecentPackages(prefs)
        assertEquals(12, recent.size)
        assertEquals("com.example.app3", recent.first())
    }

    @Test
    fun `category classifier respects defaults and manual overrides`() {
        val prefs = fakePrefs()

        assertEquals(AppCategory.MEDIA, AppCategoryClassifier.categoryFor(prefs, "ar.tvplayer.tv", "TiviMate"))
        assertEquals(AppCategory.GAMES, AppCategoryClassifier.categoryFor(prefs, "com.valvesoftware.android.steam.community", "Steam"))
        assertEquals(AppCategory.TOOLS, AppCategoryClassifier.categoryFor(prefs, "com.yablio.sendfilestotv", "Send Files to TV"))

        assertFalse(AppCategoryClassifier.hasManualOverride(prefs, "com.custom.app"))
        AppCategoryClassifier.saveOverride(prefs, "com.custom.app", AppCategory.MEDIA)
        assertTrue(AppCategoryClassifier.hasManualOverride(prefs, "com.custom.app"))
        assertEquals(AppCategory.MEDIA, AppCategoryClassifier.categoryFor(prefs, "com.custom.app", "My Utility"))

        AppCategoryClassifier.saveOverride(prefs, "com.custom.app", null)
        assertFalse(AppCategoryClassifier.hasManualOverride(prefs, "com.custom.app"))
        assertEquals(AppCategory.TOOLS, AppCategoryClassifier.categoryFor(prefs, "com.custom.app", "My Utility"))
    }

    @Test
    fun `weather cache saves and restores cached entry`() {
        val prefs = fakePrefs()
        val sample = CachedWeather("☀", "21°C", "Sunny", "H 24°   L 12°", 1_700_000_000_000L)
        WeatherCache.save(prefs, sample)

        val loaded = WeatherCache.load(prefs)
        assertNotNull(loaded)
        assertEquals("21°C", loaded!!.temperature)
        assertEquals("Sunny", loaded.condition)
        assertTrue(WeatherCache.staleLabel(sample.savedAt).startsWith("Saved weather · "))
    }

    @Test
    fun `remote confirm and quick menu helpers cover TV remotes and controllers`() {
        assertTrue(RemoteInputKeys.isConfirmKey(KeyEvent.KEYCODE_DPAD_CENTER))
        assertTrue(RemoteInputKeys.isConfirmKey(KeyEvent.KEYCODE_ENTER))
        assertTrue(RemoteInputKeys.isConfirmKey(KeyEvent.KEYCODE_NUMPAD_ENTER))
        assertTrue(RemoteInputKeys.isConfirmKey(KeyEvent.KEYCODE_BUTTON_A))
        assertTrue(RemoteInputKeys.isConfirmKey(KeyEvent.KEYCODE_BUTTON_SELECT))
        assertFalse(RemoteInputKeys.isConfirmKey(KeyEvent.KEYCODE_DPAD_DOWN))
        assertFalse(RemoteInputKeys.isConfirmKey(KeyEvent.KEYCODE_BACK))

        assertTrue(RemoteInputKeys.isQuickMenuKey(KeyEvent.KEYCODE_MENU))
        assertTrue(RemoteInputKeys.isQuickMenuKey(KeyEvent.KEYCODE_INFO))
        assertTrue(RemoteInputKeys.isQuickMenuKey(KeyEvent.KEYCODE_BOOKMARK))
        assertTrue(RemoteInputKeys.isQuickMenuKey(KeyEvent.KEYCODE_BUTTON_X))
        assertTrue(RemoteInputKeys.isQuickMenuKey(KeyEvent.KEYCODE_BUTTON_Y))
        assertFalse(RemoteInputKeys.isQuickMenuKey(KeyEvent.KEYCODE_DPAD_CENTER))
    }

    @Test
    fun `memory trim policy protects visible home and releases background caches`() {
        assertFalse(MemoryTrimPolicy.shouldRelease(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND, homeVisible = true))
        assertFalse(MemoryTrimPolicy.shouldRelease(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN, homeVisible = false))
        assertTrue(MemoryTrimPolicy.shouldRelease(android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND, homeVisible = false))
        assertTrue(MemoryTrimPolicy.shouldRelease(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, homeVisible = false))
        assertTrue(MemoryTrimPolicy.shouldRelease(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL, homeVisible = false))
    }

    @Test
    fun `network pill formats online, unvalidated, and offline states cleanly`() {
        val online = NetworkPillState.format(
            connected = true,
            validated = true,
            transportName = "WI-FI",
            rxBytesPerSec = 1_500_000L,
            txBytesPerSec = 200_000L
        )
        assertEquals(ConnectivityLevel.ONLINE, online.level)
        assertEquals("●  ↓ 1.5 MB/s   ↑ 200 KB/s", online.label)

        val unvalidated = NetworkPillState.format(
            connected = true,
            validated = false,
            transportName = "WI-FI",
            rxBytesPerSec = 0L,
            txBytesPerSec = 0L
        )
        assertEquals(ConnectivityLevel.NO_INTERNET, unvalidated.level)
        assertTrue(unvalidated.label.startsWith("●  NO INTERNET"))

        val offline = NetworkPillState.format(
            connected = false,
            validated = false,
            transportName = "WI-FI",
            rxBytesPerSec = 0L,
            txBytesPerSec = 0L
        )
        assertEquals(ConnectivityLevel.OFFLINE, offline.level)
        assertEquals("●  WI-FI OFFLINE", offline.label)
    }

    @Test
    fun `hdmi input router prefers owning tv service or philips live tv without chooser`() {
        val candidates = listOf("com.example.filemanager", "org.droidtv.playtv", "com.android.tv")
        assertEquals("org.droidtv.playtv", LiveTvInputRouter.selectPreferredPackage(candidates, null))
        assertEquals("com.android.tv", LiveTvInputRouter.selectPreferredPackage(candidates, "com.android.tv"))
        assertEquals(null, LiveTvInputRouter.selectPreferredPackage(emptyList(), "org.droidtv.playtv"))
    }

    @Test
    fun `artwork color sampler picks vibrant accent and keeps card gradient dark`() {
        val redPixel = (0xFF shl 24) or (0xE5 shl 16) or (0x22 shl 8) or 0x33
        val grayPixel = (0xFF shl 24) or (0x80 shl 16) or (0x80 shl 8) or 0x80
        val sampled = ArtworkColorSampler.sampleAccentColor(intArrayOf(grayPixel, redPixel), 0xFF123456.toInt())
        val sampledRed = (sampled ushr 16) and 0xFF
        val sampledGreen = (sampled ushr 8) and 0xFF
        assertTrue(sampledRed > sampledGreen + 80)

        val fallback = 0xFFABCDEF.toInt()
        assertEquals(fallback, ArtworkColorSampler.sampleAccentColor(intArrayOf(0x00000000), fallback))

        val (top, bottom) = ArtworkColorSampler.darkCardGradientFromAccent(sampled)
        assertTrue(((top ushr 16) and 0xFF) < 100)
        assertTrue(((bottom ushr 16) and 0xFF) < ((top ushr 16) and 0xFF))
    }

    @Test
    fun `keep awake policy defaults off and toggles cleanly`() {
        val prefs = fakePrefs()
        assertFalse(KeepAwakePolicy.isEnabled(prefs))
        KeepAwakePolicy.setEnabled(prefs, true)
        assertTrue(KeepAwakePolicy.isEnabled(prefs))
        KeepAwakePolicy.setEnabled(prefs, false)
        assertFalse(KeepAwakePolicy.isEnabled(prefs))
    }

    @Test
    fun `home layout modes, quick strip, and hero styles map preferences cleanly`() {
        assertEquals(HomeLayoutMode.BOTTOM_BAR, HomeLayoutMode.fromPref(null))
        assertEquals(HomeLayoutMode.SIDE_RAIL, HomeLayoutMode.fromPref("side_rail"))

        assertFalse(QuickStripMode.AUTO.shouldShow(HomeLayoutMode.BOTTOM_BAR))
        assertTrue(QuickStripMode.AUTO.shouldShow(HomeLayoutMode.SIDE_RAIL))
        assertTrue(QuickStripMode.ON.shouldShow(HomeLayoutMode.BOTTOM_BAR))
        assertFalse(QuickStripMode.OFF.shouldShow(HomeLayoutMode.SIDE_RAIL))

        assertEquals(HeroStyle.EDITORIAL, HeroStyle.fromPref(null, legacyHeroVisible = true))
        assertEquals(HeroStyle.HIDDEN, HeroStyle.fromPref(null, legacyHeroVisible = false))
        assertEquals(HeroStyle.COMPACT_CARD, HeroStyle.fromPref("card", legacyHeroVisible = true))
    }

    @Test
    fun `navigation policy builds mockup tabs, filters categories, and formats hero subtitles`() {
        val bottomTabs = HomeNavigationPolicy.tabsFor(HomeLayoutMode.BOTTOM_BAR)
        assertEquals(
            listOf(
                HomeNavTab.HOME,
                HomeNavTab.LIVE_TV,
                HomeNavTab.MOVIES,
                HomeNavTab.SERIES,
                HomeNavTab.FAVOURITES,
                HomeNavTab.CONTROL_CENTER
            ),
            bottomTabs
        )
        val railTabs = HomeNavigationPolicy.tabsFor(HomeLayoutMode.SIDE_RAIL)
        assertTrue(HomeNavTab.APPS in railTabs && HomeNavTab.SETTINGS in railTabs)

        val candidates = listOf(
            HomeTabFilterCandidate("ar.tvplayer.tv", "TiviMate", AppCategory.MEDIA),
            HomeTabFilterCandidate("com.netflix.ninja", "Netflix", AppCategory.MEDIA),
            HomeTabFilterCandidate("com.spotify.tv.android", "Spotify", AppCategory.MEDIA),
            HomeTabFilterCandidate("ca.cleantvlauncher.xbox-input", "XBOX", AppCategory.GAMES),
            HomeTabFilterCandidate("com.example.files", "Files", AppCategory.TOOLS)
        )

        val liveApps = HomeNavigationPolicy.filterAppsForTab(
            HomeNavTab.LIVE_TV,
            candidates,
            listOf("com.spotify.tv.android")
        )
        assertEquals(listOf("ar.tvplayer.tv", "ca.cleantvlauncher.xbox-input"), liveApps.map { it.packageName })

        val movieApps = HomeNavigationPolicy.filterAppsForTab(
            HomeNavTab.MOVIES,
            candidates,
            emptyList()
        )
        assertEquals("com.netflix.ninja", movieApps.first().packageName)

        val (_, xboxSub) = HomeNavigationPolicy.heroKickerAndSubtitle(
            "ca.cleantvlauncher.xbox-input", "XBOX", AppCategory.GAMES, isPinned = false
        )
        assertTrue(xboxSub.contains("HDMI 1"))

        val (tvKicker, tvSub) = HomeNavigationPolicy.heroKickerAndSubtitle(
            "ar.tvplayer.tv", "Canadian IPTV", AppCategory.MEDIA, isPinned = true
        )
        assertEquals("FEATURED APP", tvKicker)
        assertTrue(tvSub.contains("Live TV"))
    }

    @Test
    fun `launch debounce allows forwarded dock weather clicks and blocks duplicate rapid confirms`() {
        val weatherPkg = "ca.cleantvlauncher.weather"
        assertTrue(
            HomeNavigationPolicy.shouldAllowAction(
                lastKey = "com.spotify.tv.android",
                lastAtMs = 1_000L,
                targetKey = weatherPkg,
                nowMs = 1_050L,
                minIntervalMs = 500L
            )
        )
        // Same timestamp handed off from launchApp to openWeatherDetails(debounce = false)
        assertTrue(
            HomeNavigationPolicy.shouldAllowAction(
                lastKey = weatherPkg,
                lastAtMs = 1_050L,
                targetKey = weatherPkg,
                nowMs = 1_050L,
                minIntervalMs = 450L,
                forceAllow = true
            )
        )
        // Rapid duplicate press on Weather tile is debounced cleanly
        assertFalse(
            HomeNavigationPolicy.shouldAllowAction(
                lastKey = weatherPkg,
                lastAtMs = 1_050L,
                targetKey = weatherPkg,
                nowMs = 1_200L,
                minIntervalMs = 500L
            )
        )
    }

    @Test
    fun `wallpaper discovery filters extensions, labels downloads, and deduplicates newest first`() {
        assertTrue(WallpaperDiscoveryPolicy.isSupportedImageName("living-room.JPG"))
        assertTrue(WallpaperDiscoveryPolicy.isSupportedImageName("backdrop.webp"))
        assertFalse(WallpaperDiscoveryPolicy.isSupportedImageName(".trashed-wallpaper.jpg"))
        assertFalse(WallpaperDiscoveryPolicy.isSupportedImageName("movie.mkv"))
        assertTrue(WallpaperDiscoveryPolicy.isSupportedImageMimeOrName("image/png", "wall"))
        assertTrue(WallpaperDiscoveryPolicy.isSupportedImageMimeOrName("application/octet-stream", "wall.jpeg"))

        assertEquals("DOWNLOADS", WallpaperDiscoveryPolicy.sourceLabelForPath("/storage/emulated/0/Download/wall.jpg"))
        assertEquals("DOWNLOADS", WallpaperDiscoveryPolicy.sourceLabelForPath("/storage/emulated/0/SendFilesToTV/img.png"))
        assertEquals("USB", WallpaperDiscoveryPolicy.sourceLabelForPath("/storage/1234-ABCD/bg.jpg"))

        val merged = WallpaperDiscoveryPolicy.mergeAndSort(
            listOf(
                DiscoveredWallpaper("file:///storage/emulated/0/Download/a.jpg", "a.jpg", "DOWNLOADS", 100L, "/storage/emulated/0/download/a.jpg"),
                DiscoveredWallpaper("content://media/external/images/media/12", "a.jpg", "DOWNLOADS", 200L, "/storage/emulated/0/download/a.jpg"),
                DiscoveredWallpaper("file:///storage/emulated/0/Pictures/b.png", "b.png", "PICTURES", 300L, "/storage/emulated/0/pictures/b.png")
            )
        )
        assertEquals(2, merged.size)
        assertEquals("b.png", merged[0].displayName)
        assertEquals("content://media/external/images/media/12", merged[1].uriString)
    }

    private fun fakePrefs(): SharedPreferences {
        val data = HashMap<String, Any?>()
        val editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "putString" -> { data[args[0] as String] = args[1]; proxy }
                "putLong" -> { data[args[0] as String] = args[1]; proxy }
                "putBoolean" -> { data[args[0] as String] = args[1]; proxy }
                "putFloat" -> { data[args[0] as String] = args[1]; proxy }
                "putInt" -> { data[args[0] as String] = args[1]; proxy }
                "remove" -> { data.remove(args[0] as String); proxy }
                "clear" -> { data.clear(); proxy }
                "commit" -> true
                "apply" -> Unit
                else -> proxy
            }
        } as SharedPreferences.Editor

        return Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getString" -> (data[args[0] as String] as? String) ?: args[1]
                "getLong" -> (data[args[0] as String] as? Long) ?: args[1]
                "getBoolean" -> (data[args[0] as String] as? Boolean) ?: args[1]
                "getFloat" -> (data[args[0] as String] as? Float) ?: args[1]
                "getInt" -> (data[args[0] as String] as? Int) ?: args[1]
                "edit" -> editor
                "contains" -> data.containsKey(args[0] as String)
                else -> null
            }
        } as SharedPreferences
    }
}
