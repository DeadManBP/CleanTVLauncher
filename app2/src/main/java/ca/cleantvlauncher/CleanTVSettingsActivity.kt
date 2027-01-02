package ca.cleantvlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.util.Locale

/** Floating frosted CleanTV settings sheet styled to match Control Center. */
class CleanTVSettingsActivity : Activity() {

    private val prefs by lazy { getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE) }
    private var awaitingHomeSelection = false
    private var lastNavigationAt = 0L
    private var sectionCount = 0
    private lateinit var cardSheet: LinearLayout
    private lateinit var headerTitleView: TextView
    private lateinit var headerBadgeView: TextView
    private lateinit var root: LinearLayout
    private lateinit var scroll: TopFadeScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        cardSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            isClickable = true
        }

        // Compact Control-Center-style sticky header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_settings_tile)
            setColorFilter(Color.rgb(225, 232, 242))
            layoutParams = LinearLayout.LayoutParams(dp(19), dp(19)).apply {
                marginEnd = dp(11)
            }
        })
        headerTitleView = TextView(this).apply {
            text = "Settings"
            textSize = 16f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(headerTitleView)
        headerBadgeView = TextView(this).apply {
            textSize = 10f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }
        header.addView(headerBadgeView)
        cardSheet.addView(header)

        cardSheet.addView(View(this).apply {
            setBackgroundColor(Color.argb(34, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            clipChildren = false
            clipToPadding = false
            isClickable = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            isFocusable = false
        }

        scroll = TopFadeScrollView(this, Color.rgb(14, 16, 22)).apply {
            isSmoothScrollingEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            clipChildren = false
            clipToPadding = false
            addView(
                root,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        cardSheet.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        cardSheet.addView(View(this).apply {
            setBackgroundColor(Color.argb(30, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })
        cardSheet.addView(TextView(this).apply {
            text = "Press Back to Close"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.rgb(142, 152, 170))
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(10))
        })

        val scrim = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = true
            setOnClickListener { finish() }
        }
        val panelWidth = minOf(dp(392), (resources.displayMetrics.widthPixels * 0.38f).toInt())
        val panelHeight = (resources.displayMetrics.heightPixels * 0.86f).toInt()
        val sheetParams = FrameLayout.LayoutParams(
            panelWidth,
            panelHeight,
            Gravity.BOTTOM or Gravity.END
        ).apply {
            marginEnd = dp(28)
            bottomMargin = dp(22)
        }
        scrim.addView(cardSheet, sheetParams)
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
        val dimAmount = prefs.getFloat("drawer_dim_amount", 0.36f).coerceIn(0.24f, 0.85f)
        val panelAlpha = prefs.getInt("drawer_panel_alpha", 93)
        window.setDimAmount(dimAmount)
        cardSheet.background = CleanTVTheme.floatingPanelDrawable(this, radiusDp = 20, alphaPercent = panelAlpha)
        cardSheet.elevation = dp(18).toFloat()

        headerBadgeView.text = "v${CleanTVTheme.installedVersionName(this)}"
        headerBadgeView.setTextColor(CleanTVTheme.textSecondary)
        headerBadgeView.background = CleanTVTheme.badgeDrawable(this, active = false, radiusDp = 7)

        val savedScrollY = scroll.scrollY
        sectionCount = 0
        root.removeAllViews()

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
            iconRes = R.drawable.ic_nav_home,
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
            iconRes = R.drawable.ic_nav_movies,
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
            iconRes = R.drawable.ic_cc_picture,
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
            addRow(
                "hero-size",
                "Hero card size",
                iconRes = R.drawable.ic_cc_picture,
                badge = heroSize.uppercase(Locale.getDefault())
            ) {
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
            iconRes = R.drawable.ic_nav_livetv,
            badge = if (showBrand) "ON" else "OFF",
            active = showBrand
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_SHOW_BRAND_LOGO, !CleanTVTheme.isBrandLogoVisible(this)).apply()
            refreshSettings("brand-logo")
        }

        addRow(
            "network-pill",
            "Wi-Fi status pill",
            iconRes = R.drawable.ic_cc_network,
            badge = if (showNetwork) "ON" else "OFF",
            active = showNetwork
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_SHOW_NETWORK_PILL, !CleanTVTheme.isNetworkPillVisible(this)).apply()
            refreshSettings("network-pill")
        }

        addRow(
            "dock-position",
            "Dock height",
            iconRes = R.drawable.ic_nav_apps,
            badge = dockPosition.uppercase(Locale.getDefault())
        ) {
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

        addRow("choose-wallpaper", "Choose wallpaper", iconRes = R.drawable.ic_cc_wallpaper) { chooseWallpaper() }
        addRow(
            "wallpaper-scale",
            "Image fit",
            iconRes = R.drawable.ic_cc_wallpaper,
            badge = wallpaperMode.uppercase(Locale.getDefault())
        ) {
            val modes = listOf("fill", "fit", "stretch", "center")
            val idx = modes.indexOf(prefs.getString("wallpaper_scale_mode", "fill")).coerceAtLeast(0)
            prefs.edit().putString("wallpaper_scale_mode", modes[(idx + 1) % modes.size]).apply()
            refreshSettings("wallpaper-scale")
        }
        addRow(
            "wallpaper-brightness",
            "Wallpaper brightness",
            iconRes = R.drawable.ic_cc_picture,
            badge = "${(brightness * 100).toInt()}%"
        ) {
            val levels = listOf(0.8f, 0.9f, 1.0f, 1.1f, 1.2f)
            val idx = levels.indexOf(prefs.getFloat("wallpaper_brightness", 1.0f)).coerceAtLeast(0)
            prefs.edit().putFloat("wallpaper_brightness", levels[(idx + 1) % levels.size]).apply()
            refreshSettings("wallpaper-brightness")
        }
        addRow(
            "wallpaper-dim",
            "Darkness scrim",
            iconRes = R.drawable.ic_cc_picture,
            badge = "${(dimOverlay * 100).toInt()}%"
        ) {
            val levels = listOf(0.0f, 0.25f, 0.4f, 0.5f, 0.65f, 0.75f)
            val idx = levels.indexOf(prefs.getFloat("wallpaper_dim_amount", 0.50f)).coerceAtLeast(0)
            prefs.edit().putFloat("wallpaper_dim_amount", levels[(idx + 1) % levels.size]).apply()
            refreshSettings("wallpaper-dim")
        }
        addRow("restore-wallpaper", "Restore default background", iconRes = R.drawable.ic_cc_wallpaper) {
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

        addRow(
            "show-clock",
            "Clock",
            iconRes = R.drawable.ic_cc_clock,
            badge = if (clockOn) "ON" else "OFF",
            active = clockOn
        ) {
            prefs.edit().putBoolean("show_clock", !prefs.getBoolean("show_clock", true)).apply()
            refreshSettings("show-clock")
        }
        addRow(
            "show-date",
            "Date",
            iconRes = R.drawable.ic_cc_clock,
            badge = if (dateOn) "ON" else "OFF",
            active = dateOn
        ) {
            prefs.edit().putBoolean("show_date", !prefs.getBoolean("show_date", true)).apply()
            refreshSettings("show-date")
        }
        addRow(
            "time-format",
            "Time format",
            iconRes = R.drawable.ic_cc_clock,
            badge = if (timeFormat == "12h") "12H" else "24H"
        ) {
            val next = if ((prefs.getString("clock_format", "12h") ?: "12h") == "12h") "24h" else "12h"
            prefs.edit().putString("clock_format", next).apply()
            refreshSettings("time-format")
        }
        addRow(
            "date-format",
            "Date format",
            iconRes = R.drawable.ic_cc_clock,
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
        addRow(
            "clock-size",
            "Clock size",
            iconRes = R.drawable.ic_cc_clock,
            badge = clockSize.uppercase(Locale.getDefault())
        ) {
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
            iconRes = R.drawable.ic_cc_clock,
            badge = if (idleMinutes > 0) "$idleMinutes MIN" else "OFF",
            active = idleMinutes > 0
        ) {
            val cycle = listOf(0, 3, 5, 10)
            val idx = cycle.indexOf(CleanTVTheme.idleClockMinutes(this)).coerceAtLeast(0)
            prefs.edit().putInt(CleanTVTheme.KEY_IDLE_CLOCK_MINUTES, cycle[(idx + 1) % cycle.size]).apply()
            refreshSettings("idle-clock")
        }
        addRow("preview-clock", "Preview ambient clock", iconRes = R.drawable.ic_cc_clock) {
            launchSubActivity(Intent(this, AmbientClockActivity::class.java))
        }
        addRow(
            "keep-awake",
            "Keep screen awake on Home",
            iconRes = R.drawable.ic_cc_power,
            description = "Prevent Android TV idle sleep while CleanTV is open",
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
        val drawerDim = prefs.getFloat("drawer_dim_amount", 0.36f)
        val drawerAlpha = prefs.getInt("drawer_panel_alpha", 93)

        addRow(
            "theme-accent",
            "Accent colour",
            iconRes = R.drawable.ic_cc_palette,
            badge = accentName,
            active = true
        ) {
            val next = when (prefs.getString("theme_accent", "crimson")) {
                "crimson" -> "blue"
                "blue" -> "green"
                else -> "crimson"
            }
            prefs.edit().putString("theme_accent", next).apply()
            refreshSettings("theme-accent")
        }
        addRow(
            "dynamic-glow",
            "Dynamic app glow",
            iconRes = R.drawable.ic_cc_palette,
            badge = if (dynamicGlow) "ON" else "OFF",
            active = dynamicGlow
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_DYNAMIC_GLOW, !CleanTVTheme.isDynamicGlowEnabled(this)).apply()
            refreshSettings("dynamic-glow")
        }
        addRow(
            "reduced-motion",
            "Motion style",
            iconRes = R.drawable.ic_control_center,
            badge = if (reducedMotion) "SNAP" else "SMOOTH",
            active = reducedMotion
        ) {
            prefs.edit().putBoolean(CleanTVTheme.KEY_REDUCED_MOTION, !CleanTVTheme.isReducedMotionEnabled(this)).apply()
            refreshSettings("reduced-motion")
        }
        addRow(
            "drawer-dim",
            "Overlay background dim",
            iconRes = R.drawable.ic_cc_palette,
            badge = when {
                drawerDim < 0.42f -> "LIGHT"
                drawerDim > 0.62f -> "HEAVY"
                else -> "BALANCED"
            }
        ) {
            val current = prefs.getFloat("drawer_dim_amount", 0.36f)
            val next = when {
                current < 0.42f -> 0.50f
                current < 0.62f -> 0.72f
                else -> 0.36f
            }
            prefs.edit().putFloat("drawer_dim_amount", next).apply()
            refreshSettings("drawer-dim")
        }
        addRow(
            "drawer-panel-alpha",
            "Panel opacity",
            iconRes = R.drawable.ic_cc_palette,
            badge = when {
                drawerAlpha <= 88 -> "GLASS"
                drawerAlpha >= 98 -> "SOLID"
                else -> "FROSTED"
            }
        ) {
            val current = prefs.getInt("drawer_panel_alpha", 93)
            val next = when {
                current <= 88 -> 93
                current < 98 -> 99
                else -> 86
            }
            prefs.edit().putInt("drawer_panel_alpha", next).apply()
            refreshSettings("drawer-panel-alpha")
        }

        addSection("APPS & MEDIA")
        addRow("edit-favourites", "Dock favourites", iconRes = R.drawable.ic_nav_favourites) {
            launchSubActivity(Intent(this, FavoritesActivity::class.java))
        }
        addRow("hide-apps", "Hidden apps", iconRes = R.drawable.ic_nav_apps) {
            launchSubActivity(Intent(this, HiddenAppsActivity::class.java))
        }
        val mediaAccessEnabled = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        )?.contains(packageName) == true
        addRow(
            "media-access",
            "Media detection",
            iconRes = R.drawable.ic_cc_sound,
            description = if (mediaAccessEnabled) null else "Allow notification access for Now Playing",
            badge = if (mediaAccessEnabled) "ON" else "OFF",
            active = mediaAccessEnabled
        ) {
            try {
                startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
            } catch (_: Exception) {
                android.widget.Toast.makeText(this, "Notification access unavailable.", android.widget.Toast.LENGTH_LONG).show()
            }
        }

        addSection("SYSTEM")
        addRow(
            "check-updates",
            "Software updates",
            iconRes = R.drawable.ic_cc_update,
            badge = "B${CleanTVTheme.installedVersionCode(this)}"
        ) {
            launchSubActivity(Intent(this, UpdateActivity::class.java))
        }
        val isDefaultHome = HomeIntegrationManager.isDefaultHome(this)
        addRow(
            "default-home",
            "Default TV Home",
            iconRes = R.drawable.ic_nav_home,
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
        addRow("tv-sleep-settings", "TV Screen saver & sleep", iconRes = R.drawable.ic_cc_power) {
            try {
                startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
            } catch (_: Exception) {
                launchSubActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            }
        }
        addRow("android-settings", "Android TV Settings", iconRes = R.drawable.ic_settings_tile) {
            launchSubActivity(Intent(Settings.ACTION_SETTINGS))
        }

        val target = focusTag?.let { root.findViewWithTag<View>(it) } ?: root.findViewWithTag<View>("home-layout")
        scroll.post {
            scroll.scrollTo(0, savedScrollY)
            target?.requestFocus()
        }
    }

    private fun addSection(title: String) {
        if (sectionCount > 0) {
            root.addView(View(this).apply {
                setBackgroundColor(Color.argb(24, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(1)
                ).apply {
                    topMargin = dp(6)
                    bottomMargin = dp(4)
                    marginStart = dp(10)
                    marginEnd = dp(10)
                }
            })
        }
        sectionCount++
        root.addView(TextView(this).apply {
            text = title
            textSize = 10f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.14f
            setTextColor(CleanTVTheme.accentColor(this@CleanTVSettingsActivity))
            setPadding(dp(12), dp(6), dp(12), dp(4))
        })
    }

    private fun addRow(
        key: String,
        title: String,
        iconRes: Int,
        description: String? = null,
        badge: String? = null,
        active: Boolean = false,
        action: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            tag = key
            background = CleanTVTheme.sideNavItemDrawable(this@CleanTVSettingsActivity, focused = false, active = false)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(3) }
        }

        row.addView(ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(Color.rgb(225, 232, 242))
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                marginEnd = dp(12)
            }
        })

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(CleanTVTheme.textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (!description.isNullOrBlank()) {
            textCol.addView(TextView(this).apply {
                text = description
                textSize = 10.5f
                setTextColor(Color.rgb(148, 158, 176))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(textCol)

        if (!badge.isNullOrBlank()) {
            row.addView(TextView(this).apply {
                text = badge
                textSize = 10f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.06f
                setTextColor(if (active) Color.WHITE else CleanTVTheme.textSecondary)
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = CleanTVTheme.badgeDrawable(this@CleanTVSettingsActivity, active = active, radiusDp = 7)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(8) }
            })
        }

        row.setOnFocusChangeListener { view, focused ->
            view.background = CleanTVTheme.sideNavItemDrawable(
                this@CleanTVSettingsActivity,
                focused = focused,
                active = false
            )
            CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.025f, durationMs = 110L)
        }
        CleanTVTheme.wireConfirmAction(row, action)
        root.addView(row)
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
