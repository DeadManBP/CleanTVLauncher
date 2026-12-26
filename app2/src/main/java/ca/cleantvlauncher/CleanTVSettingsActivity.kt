package ca.cleantvlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.Locale

/** CleanTV settings with structured gunmetal glass rows, live status badges, and focus preservation. */
class CleanTVSettingsActivity : Activity() {

    private val prefs by lazy { getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE) }
    private var awaitingHomeSelection = false
    private var lastNavigationAt = 0L
    private lateinit var root: LinearLayout
    private lateinit var scroll: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.58f)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            clipChildren = false
            clipToPadding = false
            isClickable = true
            setPadding(dp(38), dp(26), dp(38), dp(32))
            isFocusable = false
        }

        scroll = TopFadeScrollView(this).apply {
            addView(root)
        }

        val scrim = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = true
            setOnClickListener { finish() }
        }
        val panelWidth = minOf(dp(820), (resources.displayMetrics.widthPixels * 0.58f).toInt())
        scrim.addView(
            scroll,
            FrameLayout.LayoutParams(panelWidth, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END)
        )
        setContentView(scrim)
        CleanTVTheme.applyPanelTransition(this)
        renderSettings(focusTag = "choose-wallpaper")
    }

    override fun onResume() {
        super.onResume()
        if (awaitingHomeSelection) {
            awaitingHomeSelection = false
            renderSettings(focusTag = "default-home")
        }
    }

    private fun launchSubActivity(intent: Intent) {
        val now = SystemClock.uptimeMillis()
        if (now - lastNavigationAt < 450L) return
        lastNavigationAt = now
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // Keep settings open if target screen is unavailable.
        }
    }

    private fun renderSettings(focusTag: String?) {
        scroll.background = CleanTVTheme.overlaySheetDrawable(this, leftCornerDp = 24, alphaPercent = 96)
        root.removeAllViews()

        root.addView(TextView(this).apply {
            text = "CLEANTV  /  CONTROL CENTER"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.18f
            setTextColor(CleanTVTheme.accentColor(this@CleanTVSettingsActivity))
            setPadding(0, 0, 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "Settings"
            textSize = 34f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(3))
        })
        root.addView(TextView(this).apply {
            text = "Make the screen yours. No clutter. No nonsense."
            textSize = 14f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, 0, 0, dp(16))
        })

        addSection("01  /  WALLPAPER", "Background image and display behaviour")
        val wallpaperMode = prefs.getString("wallpaper_scale_mode", "fill") ?: "fill"
        addRow("choose-wallpaper", "Choose wallpaper", "Browse images stored on your TV") { chooseWallpaper() }
        addRow("mode-fill", "Fill / crop", "Use the image to fill the screen", badge = if (wallpaperMode == "fill") "ACTIVE" else null, active = wallpaperMode == "fill") { setWallpaperMode("fill", "mode-fill") }
        addRow("mode-fit", "Fit entire image", "Show the complete image, with possible borders", badge = if (wallpaperMode == "fit") "ACTIVE" else null, active = wallpaperMode == "fit") { setWallpaperMode("fit", "mode-fit") }
        addRow("mode-stretch", "Stretch", "Stretch the image to the screen edges", badge = if (wallpaperMode == "stretch") "ACTIVE" else null, active = wallpaperMode == "stretch") { setWallpaperMode("stretch", "mode-stretch") }
        addRow("mode-center", "Center original size", "Keep the image at its original pixel size", badge = if (wallpaperMode == "center") "ACTIVE" else null, active = wallpaperMode == "center") { setWallpaperMode("center", "mode-center") }

        val brightnessLevels = listOf(0.8f, 0.9f, 1.0f, 1.1f, 1.2f)
        val brightness = prefs.getFloat("wallpaper_brightness", 1.0f)
        addRow(
            "wallpaper-brightness",
            "Wallpaper brightness",
            "Cycle darker, normal and brighter image levels",
            badge = "${(brightness * 100).toInt()}%"
        ) {
            val current = prefs.getFloat("wallpaper_brightness", 1.0f)
            val index = brightnessLevels.indexOf(current).coerceAtLeast(0)
            prefs.edit().putFloat("wallpaper_brightness", brightnessLevels[(index + 1) % brightnessLevels.size]).apply()
            refreshSettings("wallpaper-brightness")
        }

        val dimLevels = listOf(0.0f, 0.25f, 0.4f, 0.5f, 0.65f, 0.75f)
        val wallpaperOverlayAmount = prefs.getFloat("wallpaper_dim_amount", 0.50f)
        addRow(
            "wallpaper-dim",
            "Wallpaper dark overlay",
            "Adjust darkness behind icons and text for readability",
            badge = "${(wallpaperOverlayAmount * 100).toInt()}%"
        ) {
            val current = prefs.getFloat("wallpaper_dim_amount", 0.50f)
            val index = dimLevels.indexOf(current).coerceAtLeast(0)
            prefs.edit().putFloat("wallpaper_dim_amount", dimLevels[(index + 1) % dimLevels.size]).apply()
            refreshSettings("wallpaper-dim")
        }

        addRow("restore-wallpaper", "Restore default wallpaper", "Return to the built-in CleanTV background") {
            prefs.edit().remove("wallpaper_uri").remove("wallpaper_file_path").apply()
            File(filesDir, "selected-wallpaper").delete()
            refreshSettings("restore-wallpaper")
        }

        addSection("02  /  HOME SCREEN", "Control the hero panel, dock position and header sizing")
        val heroVisible = prefs.getBoolean("hero_visible", true)
        val heroSize = prefs.getString("hero_size", "standard") ?: "standard"
        val dockPosition = prefs.getString("dock_position", "standard") ?: "standard"
        val clockSize = prefs.getString("clock_size", "standard") ?: "standard"
        addRow("hero-visible", "Hero panel", "Show or hide the selected-app feature panel", badge = if (heroVisible) "VISIBLE" else "HIDDEN", active = heroVisible) {
            prefs.edit().putBoolean("hero_visible", !prefs.getBoolean("hero_visible", true)).apply()
            refreshSettings("hero-visible")
        }
        addRow("hero-size", "Hero size", "Cycle compact, standard and large panel sizes", badge = heroSize.uppercase(Locale.getDefault())) {
            val next = when (prefs.getString("hero_size", "standard")) { "compact" -> "standard"; "standard" -> "large"; else -> "compact" }
            prefs.edit().putString("hero_size", next).apply()
            refreshSettings("hero-size")
        }
        addRow("dock-position", "Dock position", "Move the dock higher or lower on the home screen", badge = dockPosition.uppercase(Locale.getDefault())) {
            val next = when (prefs.getString("dock_position", "standard")) { "high" -> "standard"; "standard" -> "low"; else -> "high" }
            prefs.edit().putString("dock_position", next).apply()
            refreshSettings("dock-position")
        }
        addRow("clock-size", "Clock and date size", "Cycle compact, standard and large header text", badge = clockSize.uppercase(Locale.getDefault())) {
            val next = when (prefs.getString("clock_size", "standard")) { "compact" -> "standard"; "standard" -> "large"; else -> "compact" }
            prefs.edit().putString("clock_size", next).apply()
            refreshSettings("clock-size")
        }
        val dynamicGlow = CleanTVTheme.isDynamicGlowEnabled(this)
        addRow(
            "dynamic-glow",
            "Dynamic app glow",
            "Tint hero artwork backdrop and focus halo from the selected app",
            badge = if (dynamicGlow) "ON" else "OFF",
            active = dynamicGlow
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_DYNAMIC_GLOW, !CleanTVTheme.isDynamicGlowEnabled(this)).apply()
            refreshSettings("dynamic-glow")
        }
        val idleMinutes = CleanTVTheme.idleClockMinutes(this)
        addRow(
            "idle-clock",
            "Idle clock screensaver",
            "Show an ambient dim clock when idle on the Home screen",
            badge = if (idleMinutes > 0) "$idleMinutes MIN" else "OFF",
            active = idleMinutes > 0
        ) {
            val cycle = listOf(0, 3, 5, 10)
            val idx = cycle.indexOf(CleanTVTheme.idleClockMinutes(this)).coerceAtLeast(0)
            prefs.edit().putInt(CleanTVTheme.KEY_IDLE_CLOCK_MINUTES, cycle[(idx + 1) % cycle.size]).apply()
            refreshSettings("idle-clock")
        }
        addRow(
            "preview-clock",
            "Preview ambient clock",
            "Test the built-in clock screensaver now (also selectable in TV Display > Screen saver)"
        ) {
            launchSubActivity(Intent(this, AmbientClockActivity::class.java))
        }
        val keepAwake = CleanTVTheme.isKeepScreenAwakeEnabled(this)
        addRow(
            "keep-awake",
            "Keep screen awake on Home",
            "Prevent Android TV idle sleep while CleanTV Home or the ambient clock is open",
            badge = if (keepAwake) "ON" else "OFF",
            active = keepAwake
        ) {
            KeepAwakePolicy.setEnabled(prefs, !CleanTVTheme.isKeepScreenAwakeEnabled(this))
            refreshSettings("keep-awake")
        }

        addSection("03  /  CLOCK & DATE", "Choose what appears in the home screen header")
        val clockOn = prefs.getBoolean("show_clock", true)
        val dateOn = prefs.getBoolean("show_date", true)
        val timeFormat = prefs.getString("clock_format", "12h") ?: "12h"
        val dateFormat = prefs.getString("date_format", "full") ?: "full"

        addRow("show-clock", "Clock", "Toggle the home screen clock", badge = if (clockOn) "ON" else "OFF", active = clockOn) {
            prefs.edit().putBoolean("show_clock", !prefs.getBoolean("show_clock", true)).apply()
            refreshSettings("show-clock")
        }
        addRow("show-date", "Date", "Toggle the date independently", badge = if (dateOn) "ON" else "OFF", active = dateOn) {
            prefs.edit().putBoolean("show_date", !prefs.getBoolean("show_date", true)).apply()
            refreshSettings("show-date")
        }
        addRow("time-format", "Time format", "Switch between 12-hour and 24-hour time", badge = if (timeFormat == "12h") "12-HOUR" else "24-HOUR") {
            val next = if ((prefs.getString("clock_format", "12h") ?: "12h") == "12h") "24h" else "12h"
            prefs.edit().putString("clock_format", next).apply()
            refreshSettings("time-format")
        }
        addRow(
            "date-format",
            "Date format",
            "Cycle through the available date styles",
            badge = when (dateFormat) {
                "short" -> "MONTH DAY, YEAR"
                "weekday" -> "SHORT WEEKDAY"
                else -> "FULL WEEKDAY"
            }
        ) {
            val next = when (prefs.getString("date_format", "full")) {
                "full" -> "weekday"
                "weekday" -> "short"
                else -> "full"
            }
            prefs.edit().putString("date_format", next).apply()
            refreshSettings("date-format")
        }

        addSection("04  /  APPEARANCE", "Tune CleanTV's colours and overlay behaviour")
        val accentName = when (prefs.getString("theme_accent", "crimson")) {
            "blue" -> "ICE BLUE"
            "green" -> "EMERALD"
            else -> "CRIMSON"
        }
        addRow("theme-accent", "Accent colour", "Cycle crimson, ice blue and emerald", badge = accentName, active = true) {
            val next = when (prefs.getString("theme_accent", "crimson")) {
                "crimson" -> "blue"
                "blue" -> "green"
                else -> "crimson"
            }
            prefs.edit().putString("theme_accent", next).apply()
            refreshSettings("theme-accent")
        }

        val reducedMotion = CleanTVTheme.isReducedMotionEnabled(this)
        addRow(
            "reduced-motion",
            "Motion speed",
            "Switch to fast low-overhead focus snaps for instant remote response",
            badge = if (reducedMotion) "REDUCED" else "SMOOTH",
            active = reducedMotion
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_REDUCED_MOTION, !CleanTVTheme.isReducedMotionEnabled(this)).apply()
            refreshSettings("reduced-motion")
        }

        val dimAmount = prefs.getFloat("drawer_dim_amount", 0.62f)
        val dimName = when {
            dimAmount < 0.5f -> "LIGHT"
            dimAmount > 0.7f -> "HEAVY"
            else -> "BALANCED"
        }
        addRow("drawer-dim", "Drawer background dim", "Cycle light, balanced and heavy background dimming", badge = dimName) {
            val current = prefs.getFloat("drawer_dim_amount", 0.62f)
            val next = when {
                current < 0.5f -> 0.62f
                current < 0.7f -> 0.78f
                else -> 0.42f
            }
            prefs.edit().putFloat("drawer_dim_amount", next).apply()
            refreshSettings("drawer-dim")
        }

        val panelAlpha = prefs.getInt("drawer_panel_alpha", 94)
        val panelName = when {
            panelAlpha <= 88 -> "TRANSLUCENT"
            panelAlpha >= 98 -> "SOLID"
            else -> "BALANCED"
        }
        addRow("drawer-panel-alpha", "Drawer panel", "Cycle panel transparency from glassy to solid", badge = panelName) {
            val current = prefs.getInt("drawer_panel_alpha", 94)
            val next = when {
                current <= 88 -> 94
                current < 98 -> 100
                else -> 86
            }
            prefs.edit().putInt("drawer_panel_alpha", next).apply()
            refreshSettings("drawer-panel-alpha")
        }

        addSection("05  /  APP MANAGEMENT", "Choose what appears and arrange your home dock")
        addRow("hide-apps", "Hide / show apps", "Keep unwanted apps out of the App Drawer without uninstalling") {
            launchSubActivity(Intent(this, HiddenAppsActivity::class.java))
        }
        addRow("edit-favourites", "Rearrange dock tiles", "Add favourites, remove them or move them up and down") {
            launchSubActivity(Intent(this, FavoritesActivity::class.java))
        }

        addSection("06  /  MEDIA", "Allow CleanTV to identify active playback sessions")
        val mediaAccessEnabled = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        )?.contains(packageName) == true
        addRow(
            "media-access",
            if (mediaAccessEnabled) "Media detection" else "Enable media detection",
            if (mediaAccessEnabled) "CleanTV can read active media titles and playback state"
            else "Allow notification access to show Now Playing on the home screen",
            badge = if (mediaAccessEnabled) "ENABLED" else "OFF",
            active = mediaAccessEnabled
        ) {
            val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            } else {
                "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"
            }
            try {
                startActivity(Intent(action))
            } catch (_: Exception) {
                android.widget.Toast.makeText(this, "Notification access settings are unavailable on this TV.", android.widget.Toast.LENGTH_LONG).show()
            }
        }

        addSection("07  /  SYSTEM & UPDATES", "Default launcher, TV settings and over-the-air CleanTV updates")
        addRow(
            "check-updates",
            "Check for CleanTV updates",
            "Download and install new CleanTV 2.0 releases directly on your TV",
            badge = "v${CleanTVTheme.installedVersionName(this)} · B${CleanTVTheme.installedVersionCode(this)}"
        ) {
            launchSubActivity(Intent(this, UpdateActivity::class.java))
        }
        val isDefaultHome = HomeIntegrationManager.isDefaultHome(this)
        addRow(
            "default-home",
            if (isDefaultHome) "CleanTV default Home" else "Set CleanTV as default Home",
            if (isDefaultHome) "CleanTV is currently registered as the device Home app"
            else "Choose CleanTV when Android asks which launcher to use",
            badge = if (isDefaultHome) "ACTIVE" else null,
            active = isDefaultHome
        ) {
            awaitingHomeSelection = true
            if (!HomeIntegrationManager.requestDefaultHome(this)) {
                awaitingHomeSelection = false
                android.widget.Toast.makeText(
                    this,
                    "This TV does not expose a Home-app selection screen.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
        addRow("tv-sleep-settings", "TV Screen saver & sleep", "Open Android TV screen saver and device sleep settings") {
            try {
                startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
            } catch (_: Exception) {
                launchSubActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            }
        }
        addRow("android-settings", "Android TV Settings", "Open the television's system settings") {
            launchSubActivity(Intent(Settings.ACTION_SETTINGS))
        }

        root.addView(TextView(this).apply {
            text = "CLEANTV ${CleanTVTheme.installedVersionName(this@CleanTVSettingsActivity)}   •   BUILT FOR THE BIG SCREEN"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.12f
            setTextColor(CleanTVTheme.textMuted)
            setPadding(0, dp(22), 0, dp(6))
        })

        val target = focusTag?.let { root.findViewWithTag<View>(it) } ?: root.findViewWithTag<View>("choose-wallpaper")
        target?.post { target.requestFocus() }
    }

    private fun addSection(title: String, subtitle: String) {
        root.addView(View(this).apply {
            setBackgroundColor(CleanTVTheme.dividerColor)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(2)).apply {
                topMargin = dp(12)
                bottomMargin = dp(10)
            }
        })
        root.addView(TextView(this).apply {
            text = title
            textSize = 11f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.16f
            setTextColor(CleanTVTheme.accentColor(this@CleanTVSettingsActivity))
            setPadding(0, 0, 0, dp(2))
        })
        root.addView(TextView(this).apply {
            text = subtitle
            textSize = 13f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setTextColor(CleanTVTheme.textMuted)
            setPadding(0, 0, 0, dp(10))
        })
    }

    private fun addRow(
        key: String,
        title: String,
        description: String,
        badge: String? = null,
        active: Boolean = false,
        action: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(11), dp(16), dp(11))
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            tag = key
            background = CleanTVTheme.cardDrawable(this@CleanTVSettingsActivity, focused = false, radiusDp = 11, selected = active)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 16f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        textCol.addView(TextView(this).apply {
            text = description
            textSize = 12f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, dp(2), 0, 0)
        })
        card.addView(textCol)

        if (!badge.isNullOrBlank()) {
            card.addView(TextView(this).apply {
                text = badge
                textSize = 11f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.08f
                setTextColor(if (active) Color.WHITE else CleanTVTheme.textSecondary)
                setPadding(dp(11), dp(5), dp(11), dp(5))
                background = CleanTVTheme.badgeDrawable(this@CleanTVSettingsActivity, active = active, radiusDp = 8)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(12) }
            })
        }

        card.setOnFocusChangeListener { view, focused ->
            view.background = CleanTVTheme.cardDrawable(
                this@CleanTVSettingsActivity,
                focused = focused,
                radiusDp = 11,
                selected = active
            )
            view.elevation = if (focused) dp(6).toFloat() else 0f
            CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.02f, durationMs = 110L)
        }
        CleanTVTheme.wireConfirmAction(card, action)
        root.addView(card)
    }

    private fun refreshSettings(focusTag: String?) {
        setResult(Activity.RESULT_OK)
        renderSettings(focusTag)
    }

    private fun setWallpaperMode(mode: String, focusTag: String) {
        prefs.edit().putString("wallpaper_scale_mode", mode).apply()
        refreshSettings(focusTag)
    }

    private fun chooseWallpaper() {
        val now = SystemClock.uptimeMillis()
        if (now - lastNavigationAt < 450L) return
        lastNavigationAt = now
        startActivityForResult(Intent(this, WallpaperBrowserActivity::class.java), REQUEST_WALLPAPER)
    }

    @Deprecated("Receives result from CleanTV's built-in wallpaper browser")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_WALLPAPER && resultCode == RESULT_OK) {
            setResult(Activity.RESULT_OK)
            renderSettings("choose-wallpaper")
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun finish() {
        super.finish()
        CleanTVTheme.applyPanelTransition(this)
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)

    companion object {
        private const val REQUEST_WALLPAPER = 4102
    }
}
