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
