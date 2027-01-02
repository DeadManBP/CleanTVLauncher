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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.Locale

/** Minimalist tvOS-style CleanTV settings sheet with live status pills and clean focus preservation. */
class CleanTVSettingsActivity : Activity() {

    private val prefs by lazy { getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE) }
    private var awaitingHomeSelection = false
    private var lastNavigationAt = 0L
    private lateinit var root: LinearLayout
    private lateinit var scroll: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.46f)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            clipChildren = false
            clipToPadding = false
            isClickable = true
            setPadding(dp(30), dp(24), dp(30), dp(28))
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
        val panelWidth = minOf(dp(560), (resources.displayMetrics.widthPixels * 0.48f).toInt())
        scrim.addView(
            scroll,
            FrameLayout.LayoutParams(panelWidth, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END)
        )
        setContentView(scrim)
        CleanTVTheme.applyPanelTransition(this)
        renderSettings(focusTag = "home-layout")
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
        scroll.background = CleanTVTheme.overlaySheetDrawable(this, leftCornerDp = 24, alphaPercent = 94)
        root.removeAllViews()

        root.addView(TextView(this).apply {
            text = "Settings"
            textSize = 30f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(6))
        })

        addSection("LAYOUT")
        val layoutMode = CleanTVTheme.homeLayoutMode(this)
        val stripMode = CleanTVTheme.quickStripMode(this)
        val heroStyle = CleanTVTheme.heroStyle(this)
        val showBrand = CleanTVTheme.isBrandLogoVisible(this)
        val showNetwork = CleanTVTheme.isNetworkPillVisible(this)
        val dockPosition = prefs.getString("dock_position", "standard") ?: "standard"

        addRow(
            "home-layout",
            "Home layout",
            description = if (layoutMode == HomeLayoutMode.BOTTOM_BAR) {
                "Open wallpaper with bottom pill navigation"
            } else {
                "Left navigation rail with bottom cards"
            },
            badge = layoutMode.badgeLabel,
            active = true
        ) {
            val next = if (CleanTVTheme.homeLayoutMode(this) == HomeLayoutMode.BOTTOM_BAR) {
                HomeLayoutMode.SIDE_RAIL
            } else {
                HomeLayoutMode.BOTTOM_BAR
            }
            prefs.edit().putString(CleanTVTheme.KEY_HOME_LAYOUT, next.prefValue).apply()
            refreshSettings("home-layout")
        }

        addRow(
            "quick-strip",
            "Recent & Favourites strip",
            badge = stripMode.badgeLabel,
            active = stripMode.shouldShow(layoutMode)
        ) {
            val next = when (CleanTVTheme.quickStripMode(this)) {
                QuickStripMode.AUTO -> QuickStripMode.ON
                QuickStripMode.ON -> QuickStripMode.OFF
                QuickStripMode.OFF -> QuickStripMode.AUTO
            }
            prefs.edit().putString(CleanTVTheme.KEY_QUICK_STRIP, next.prefValue).apply()
            refreshSettings("quick-strip")
        }

        addRow(
            "hero-style",
            "Featured hero",
            badge = heroStyle.badgeLabel,
            active = heroStyle != HeroStyle.HIDDEN
        ) {
            val next = when (CleanTVTheme.heroStyle(this)) {
                HeroStyle.EDITORIAL -> HeroStyle.COMPACT_CARD
                HeroStyle.COMPACT_CARD -> HeroStyle.HIDDEN
                HeroStyle.HIDDEN -> HeroStyle.EDITORIAL
            }
            prefs.edit()
                .putString(CleanTVTheme.KEY_HERO_STYLE, next.prefValue)
                .putBoolean("hero_visible", next != HeroStyle.HIDDEN)
                .apply()
            refreshSettings("hero-style")
        }

        if (heroStyle == HeroStyle.COMPACT_CARD) {
            val heroSize = prefs.getString("hero_size", "standard") ?: "standard"
            addRow("hero-size", "Hero card size", badge = heroSize.uppercase(Locale.getDefault())) {
                val next = when (prefs.getString("hero_size", "standard")) {
                    "compact" -> "standard"
                    "standard" -> "large"
                    else -> "compact"
                }
                prefs.edit().putString("hero_size", next).apply()
                refreshSettings("hero-size")
            }
        }

        addRow(
            "brand-logo",
            "CleanTV header mark",
            badge = if (showBrand) "ON" else "OFF",
            active = showBrand
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_SHOW_BRAND_LOGO, !CleanTVTheme.isBrandLogoVisible(this)).apply()
            refreshSettings("brand-logo")
        }

        addRow(
            "network-pill",
            "Wi-Fi status pill",
            badge = if (showNetwork) "ON" else "OFF",
            active = showNetwork
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_SHOW_NETWORK_PILL, !CleanTVTheme.isNetworkPillVisible(this)).apply()
            refreshSettings("network-pill")
        }

        addRow("dock-position", "Dock height", badge = dockPosition.uppercase(Locale.getDefault())) {
            val next = when (prefs.getString("dock_position", "standard")) {
                "high" -> "standard"
                "standard" -> "low"
                else -> "high"
            }
            prefs.edit().putString("dock_position", next).apply()
            refreshSettings("dock-position")
        }

        addSection("WALLPAPER")
        val wallpaperMode = prefs.getString("wallpaper_scale_mode", "fill") ?: "fill"
        val brightness = prefs.getFloat("wallpaper_brightness", 1.0f)
        val dimOverlay = prefs.getFloat("wallpaper_dim_amount", 0.50f)

        addRow("choose-wallpaper", "Choose wallpaper") { chooseWallpaper() }
        addRow("wallpaper-scale", "Image fit", badge = wallpaperMode.uppercase(Locale.getDefault())) {
            val modes = listOf("fill", "fit", "stretch", "center")
            val idx = modes.indexOf(prefs.getString("wallpaper_scale_mode", "fill")).coerceAtLeast(0)
            prefs.edit().putString("wallpaper_scale_mode", modes[(idx + 1) % modes.size]).apply()
            refreshSettings("wallpaper-scale")
        }
        addRow("wallpaper-brightness", "Wallpaper brightness", badge = "${(brightness * 100).toInt()}%") {
            val levels = listOf(0.8f, 0.9f, 1.0f, 1.1f, 1.2f)
            val idx = levels.indexOf(prefs.getFloat("wallpaper_brightness", 1.0f)).coerceAtLeast(0)
            prefs.edit().putFloat("wallpaper_brightness", levels[(idx + 1) % levels.size]).apply()
            refreshSettings("wallpaper-brightness")
        }
        addRow("wallpaper-dim", "Darkness scrim", badge = "${(dimOverlay * 100).toInt()}%") {
            val levels = listOf(0.0f, 0.25f, 0.4f, 0.5f, 0.65f, 0.75f)
            val idx = levels.indexOf(prefs.getFloat("wallpaper_dim_amount", 0.50f)).coerceAtLeast(0)
            prefs.edit().putFloat("wallpaper_dim_amount", levels[(idx + 1) % levels.size]).apply()
            refreshSettings("wallpaper-dim")
        }
        addRow("restore-wallpaper", "Restore default background") {
            prefs.edit().remove("wallpaper_uri").remove("wallpaper_file_path").apply()
            File(filesDir, "selected-wallpaper").delete()
            refreshSettings("restore-wallpaper")
        }

        addSection("HEADER & SLEEP")
        val clockOn = prefs.getBoolean("show_clock", true)
        val dateOn = prefs.getBoolean("show_date", true)
        val clockSize = prefs.getString("clock_size", "standard") ?: "standard"
        val timeFormat = prefs.getString("clock_format", "12h") ?: "12h"
        val dateFormat = prefs.getString("date_format", "full") ?: "full"
        val idleMinutes = CleanTVTheme.idleClockMinutes(this)
        val keepAwake = CleanTVTheme.isKeepScreenAwakeEnabled(this)

        addRow("show-clock", "Clock", badge = if (clockOn) "ON" else "OFF", active = clockOn) {
            prefs.edit().putBoolean("show_clock", !prefs.getBoolean("show_clock", true)).apply()
            refreshSettings("show-clock")
        }
        addRow("show-date", "Date", badge = if (dateOn) "ON" else "OFF", active = dateOn) {
            prefs.edit().putBoolean("show_date", !prefs.getBoolean("show_date", true)).apply()
            refreshSettings("show-date")
        }
        addRow("time-format", "Time format", badge = if (timeFormat == "12h") "12H" else "24H") {
            val next = if ((prefs.getString("clock_format", "12h") ?: "12h") == "12h") "24h" else "12h"
            prefs.edit().putString("clock_format", next).apply()
            refreshSettings("time-format")
        }
        addRow(
            "date-format",
            "Date format",
            badge = when (dateFormat) {
                "short" -> "MMM D, YYYY"
                "weekday" -> "EEE, MMM D"
                else -> "EEE, MMM DD"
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
        addRow("clock-size", "Clock size", badge = clockSize.uppercase(Locale.getDefault())) {
            val next = when (prefs.getString("clock_size", "standard")) {
                "compact" -> "standard"
                "standard" -> "large"
                else -> "compact"
            }
            prefs.edit().putString("clock_size", next).apply()
            refreshSettings("clock-size")
        }
        addRow(
            "idle-clock",
            "Ambient clock screensaver",
            badge = if (idleMinutes > 0) "$idleMinutes MIN" else "OFF",
            active = idleMinutes > 0
        ) {
            val cycle = listOf(0, 3, 5, 10)
            val idx = cycle.indexOf(CleanTVTheme.idleClockMinutes(this)).coerceAtLeast(0)
            prefs.edit().putInt(CleanTVTheme.KEY_IDLE_CLOCK_MINUTES, cycle[(idx + 1) % cycle.size]).apply()
            refreshSettings("idle-clock")
        }
        addRow("preview-clock", "Preview ambient clock") {
            launchSubActivity(Intent(this, AmbientClockActivity::class.java))
        }
        addRow(
            "keep-awake",
            "Keep screen awake on Home",
            description = "Prevent Android TV idle sleep while CleanTV Home or Clock is open",
            badge = if (keepAwake) "ON" else "OFF",
            active = keepAwake
        ) {
            KeepAwakePolicy.setEnabled(prefs, !CleanTVTheme.isKeepScreenAwakeEnabled(this))
            refreshSettings("keep-awake")
        }

        addSection("APPEARANCE")
        val accentName = when (prefs.getString("theme_accent", "crimson")) {
            "blue" -> "ICE BLUE"
            "green" -> "EMERALD"
            else -> "CRIMSON"
        }
        val dynamicGlow = CleanTVTheme.isDynamicGlowEnabled(this)
        val reducedMotion = CleanTVTheme.isReducedMotionEnabled(this)
        val dimAmount = prefs.getFloat("drawer_dim_amount", 0.50f)
        val panelAlpha = prefs.getInt("drawer_panel_alpha", 92)

        addRow("theme-accent", "Accent colour", badge = accentName, active = true) {
            val next = when (prefs.getString("theme_accent", "crimson")) {
                "crimson" -> "blue"
                "blue" -> "green"
                else -> "crimson"
            }
            prefs.edit().putString("theme_accent", next).apply()
            refreshSettings("theme-accent")
        }
        addRow("dynamic-glow", "Dynamic app glow", badge = if (dynamicGlow) "ON" else "OFF", active = dynamicGlow) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_DYNAMIC_GLOW, !CleanTVTheme.isDynamicGlowEnabled(this)).apply()
            refreshSettings("dynamic-glow")
        }
        addRow(
            "reduced-motion",
            "Motion style",
            badge = if (reducedMotion) "SNAP" else "SMOOTH",
            active = reducedMotion
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_REDUCED_MOTION, !CleanTVTheme.isReducedMotionEnabled(this)).apply()
            refreshSettings("reduced-motion")
        }
        addRow(
            "drawer-dim",
            "Overlay background dim",
            badge = when {
                dimAmount < 0.45f -> "LIGHT"
                dimAmount > 0.65f -> "HEAVY"
                else -> "BALANCED"
            }
        ) {
            val current = prefs.getFloat("drawer_dim_amount", 0.50f)
            val next = when {
                current < 0.45f -> 0.50f
                current < 0.65f -> 0.72f
                else -> 0.36f
            }
            prefs.edit().putFloat("drawer_dim_amount", next).apply()
            refreshSettings("drawer-dim")
        }
        addRow(
            "drawer-panel-alpha",
            "Panel opacity",
            badge = when {
                panelAlpha <= 88 -> "GLASS"
                panelAlpha >= 98 -> "SOLID"
                else -> "FROSTED"
            }
        ) {
            val current = prefs.getInt("drawer_panel_alpha", 92)
            val next = when {
                current <= 88 -> 92
                current < 98 -> 99
                else -> 86
            }
            prefs.edit().putInt("drawer_panel_alpha", next).apply()
            refreshSettings("drawer-panel-alpha")
        }

        addSection("APPS & MEDIA")
        addRow("edit-favourites", "Dock favourites") {
            launchSubActivity(Intent(this, FavoritesActivity::class.java))
        }
        addRow("hide-apps", "Hidden apps") {
            launchSubActivity(Intent(this, HiddenAppsActivity::class.java))
        }
        val mediaAccessEnabled = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        )?.contains(packageName) == true
        addRow(
            "media-access",
            "Media detection",
            description = if (mediaAccessEnabled) null else "Allow notification access for Now Playing",
            badge = if (mediaAccessEnabled) "ON" else "OFF",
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
                android.widget.Toast.makeText(this, "Notification access unavailable.", android.widget.Toast.LENGTH_LONG).show()
            }
        }

        addSection("SYSTEM")
        addRow(
            "check-updates",
            "Software updates",
            badge = "v${CleanTVTheme.installedVersionName(this)} · B${CleanTVTheme.installedVersionCode(this)}"
        ) {
            launchSubActivity(Intent(this, UpdateActivity::class.java))
        }
        val isDefaultHome = HomeIntegrationManager.isDefaultHome(this)
        addRow(
            "default-home",
            "Default TV Home",
            badge = if (isDefaultHome) "ACTIVE" else "SET",
            active = isDefaultHome
        ) {
            awaitingHomeSelection = true
            if (!HomeIntegrationManager.requestDefaultHome(this)) {
                awaitingHomeSelection = false
                android.widget.Toast.makeText(
                    this,
                    "Home chooser unavailable on this TV.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
        addRow("tv-sleep-settings", "TV Screen saver & sleep") {
            try {
                startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
            } catch (_: Exception) {
                launchSubActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            }
        }
        addRow("android-settings", "Android TV Settings") {
            launchSubActivity(Intent(Settings.ACTION_SETTINGS))
        }

        root.addView(TextView(this).apply {
            text = "CLEANTV ${CleanTVTheme.installedVersionName(this@CleanTVSettingsActivity)}  ·  BACK TO CLOSE"
            textSize = 10f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.14f
            setTextColor(CleanTVTheme.textMuted)
            setPadding(0, dp(16), 0, dp(4))
        })

        val target = focusTag?.let { root.findViewWithTag<View>(it) } ?: root.findViewWithTag<View>("home-layout")
        target?.post { target.requestFocus() }
    }

    private fun addSection(title: String) {
        root.addView(TextView(this).apply {
            text = title
            textSize = 10f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.16f
            setTextColor(CleanTVTheme.accentColor(this@CleanTVSettingsActivity))
            setPadding(dp(4), dp(14), 0, dp(6))
        })
    }

    private fun addRow(
        key: String,
        title: String,
        description: String? = null,
        badge: String? = null,
        active: Boolean = false,
        action: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            tag = key
            background = CleanTVTheme.cardDrawable(this@CleanTVSettingsActivity, focused = false, radiusDp = 11, selected = active)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 15f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        if (!description.isNullOrBlank()) {
            textCol.addView(TextView(this).apply {
                text = description
                textSize = 11f
                setTextColor(CleanTVTheme.textSecondary)
                setPadding(0, dp(2), 0, 0)
            })
        }
        card.addView(textCol)

        if (!badge.isNullOrBlank()) {
            card.addView(TextView(this).apply {
                text = badge
                textSize = 10f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.08f
                setTextColor(if (active) Color.WHITE else CleanTVTheme.textSecondary)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                background = CleanTVTheme.badgeDrawable(this@CleanTVSettingsActivity, active = active, radiusDp = 8)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(10) }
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
