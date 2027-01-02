package ca.cleantvlauncher

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Clean TV v2 — tvOS-style apps-only Android TV launcher.
 * Supports both open-wallpaper bottom-bar navigation (default) and a left-rail +
 * bottom quick-cards layout switchable from Settings, with unified Clock | Weather
 * top-right chrome, banner-aware dock cards, and crisp D-pad navigation.
 */
class MainActivity : Activity() {

    private lateinit var homeRoot: RelativeLayout
    private lateinit var dock: LinearLayout
    private lateinit var dockScroll: HorizontalScrollView
    private lateinit var headerLeftStack: LinearLayout
    private lateinit var brandLogo: LinearLayout
    private lateinit var brandClean: TextView
    private lateinit var brandTv: TextView
    private lateinit var brandSub: TextView
    private lateinit var clockBlock: LinearLayout
    private lateinit var clock: TextView
    private lateinit var dateView: TextView
    private lateinit var editorialScrim: View
    private lateinit var heroEditorialPanel: LinearLayout
    private lateinit var heroEditorialBar: View
    private lateinit var heroEditorialKicker: TextView
    private lateinit var heroEditorialTitle: TextView
    private lateinit var heroEditorialSubtitle: TextView
    private lateinit var heroOpenBtn: TextView
    private lateinit var heroBanner: ImageView
    private lateinit var heroLabel: TextView
    private lateinit var heroKicker: TextView
    private lateinit var heroDot: View
    private lateinit var heroCard: View
    private lateinit var wallpaperView: ImageView
    private lateinit var heroAmbientView: ImageView
    private lateinit var wallpaperDim: View
    private lateinit var weatherWidget: View
    private lateinit var weatherIcon: TextView
    private lateinit var weatherTemp: TextView
    private lateinit var weatherCondition: TextView
    private lateinit var weatherHighLow: TextView
    private lateinit var networkSpeed: TextView
    private lateinit var nowPlayingPanel: View
    private lateinit var nowPlayingView: TextView
    private lateinit var mediaPrevious: TextView
    private lateinit var mediaPlayPause: TextView
    private lateinit var mediaNext: TextView
    private lateinit var sideNavRail: LinearLayout
    private lateinit var bottomNavCapsule: HorizontalScrollView
    private lateinit var bottomNavRow: LinearLayout
    private lateinit var bottomStripSection: LinearLayout
    private lateinit var bottomStripBar: View
    private lateinit var bottomStripScroll: HorizontalScrollView
    private lateinit var bottomStripRow: LinearLayout

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeMediaController: MediaController? = null
    private var activeNavTab: HomeNavTab = HomeNavTab.HOME
    private var currentHeroApp: AppEntry? = null
    private var lastFocusedDockPkg: String? = null
    private var lastDockStateKey: String? = null
    private var lastStripStateKey: String? = null
    private var lastNavStateKey: String? = null
    private var lastWallpaperSourceKey: String? = null
    private var lastHeroAccentColor: Int? = null
    private var lastWeatherSuccessAt = 0L
    private var latestWeatherTempDisplay: String? = null
    private var homeStarted = false
    private val wallpaperLoadGeneration = AtomicInteger(0)

    private var activeNavFocusId: Int = View.NO_ID
    private var firstDockFocusId: Int = View.NO_ID
    private var firstStripFocusId: Int = View.NO_ID

    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null

    private var lastRxBytes = TrafficStats.getTotalRxBytes()
    private var lastTxBytes = TrafficStats.getTotalTxBytes()
    private var lastNetworkSampleAt = SystemClock.elapsedRealtime()

    private var lastLaunchAt = 0L
    private var lastLaunchPkg = ""
    private val clockHandler = Handler(Looper.getMainLooper())
    private val weatherRefreshInProgress = AtomicBoolean(false)

    private val clockTick = object : Runnable {
        override fun run() {
            applyClockAndDateOptions()
            clockHandler.postDelayed(this, 30_000)
        }
    }
    private val networkTick = object : Runnable {
        override fun run() {
            refreshNetworkSpeed()
            clockHandler.postDelayed(this, 2000)
        }
    }
    private val mediaTick = object : Runnable {
        override fun run() {
            refreshNowPlaying()
            clockHandler.postDelayed(this, 3000)
        }
    }
    private val weatherTick = object : Runnable {
        override fun run() {
            loadWeather()
            clockHandler.postDelayed(this, 30 * 60 * 1000L)
        }
    }
    private val idleClockTick = Runnable {
        if (homeStarted && !isFinishing && !isDestroyed) {
            try {
                startActivity(Intent(this@MainActivity, AmbientClockActivity::class.java))
            } catch (_: Exception) {
                // Keep home alive if clock activity cannot start.
            }
        }
    }

    private fun applyClockAndDateOptions() {
        val prefs = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
        val now = Date()
        val showClock = prefs.getBoolean("show_clock", true)
        val showDate = prefs.getBoolean("show_date", true)
        val showBrand = CleanTVTheme.isBrandLogoVisible(this)
        clock.visibility = if (showClock) View.VISIBLE else View.GONE
        dateView.visibility = if (showDate) View.VISIBLE else View.GONE
        clockBlock.visibility = if (showClock || showDate) View.VISIBLE else View.GONE
        (clockBlock.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            val targetTopMargin = if (showBrand) dp(8) else 0
            if (lp.topMargin != targetTopMargin) {
                lp.topMargin = targetTopMargin
                clockBlock.layoutParams = lp
            }
        }
        headerLeftStack.visibility = if (showBrand || showClock || showDate) View.VISIBLE else View.GONE

        val timePattern = if (prefs.getString("clock_format", "12h") == "24h") "HH:mm" else "h:mm a"
        val datePattern = when (prefs.getString("date_format", "full")) {
            "short" -> "MMM d, yyyy"
            "weekday" -> "EEE, MMM d"
            else -> "EEE, MMM dd"
        }
        clock.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)
        dateView.text = SimpleDateFormat(datePattern, Locale.getDefault()).format(now)
        val clockSize = when (prefs.getString("clock_size", "standard")) {
            "compact" -> 21f
            "large" -> 29f
            else -> 25f
        }
        val dateSize = when (prefs.getString("clock_size", "standard")) {
            "compact" -> 11f
            "large" -> 14f
            else -> 12f
        }
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, clockSize)
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, dateSize)
    }

    private fun applyThemeSurfaces() {
        val accent = CleanTVTheme.accentColor(this)
        val heroAccent = if (CleanTVTheme.isDynamicGlowEnabled(this)) lastHeroAccentColor else null
        val showBrand = CleanTVTheme.isBrandLogoVisible(this)

        brandLogo.visibility = if (showBrand) View.VISIBLE else View.GONE
        headerLeftStack.visibility = if (showBrand || clockBlock.visibility == View.VISIBLE) View.VISIBLE else View.GONE
        brandTv.setTextColor(accent)
        brandTv.setShadowLayer(dp(8).toFloat(), 0f, 0f, ArtworkColorSampler.withAlpha(accent, 155))

        editorialScrim.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.argb(180, 8, 10, 15), Color.argb(72, 8, 10, 15), Color.TRANSPARENT)
        )

        heroEditorialBar.setBackgroundColor(heroAccent ?: accent)
        heroEditorialKicker.setTextColor(heroAccent ?: accent)
        heroOpenBtn.background = CleanTVTheme.heroOpenPillDrawable(
            this,
            focused = heroOpenBtn.hasFocus(),
            accentOverride = heroAccent
        )

        heroCard.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 22, focused = false, accentOverride = heroAccent)
        heroKicker.setTextColor(heroAccent ?: accent)
        heroDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(heroAccent ?: accent)
        }

        weatherWidget.background = if (weatherWidget.hasFocus()) {
            CleanTVTheme.glassPanelDrawable(this, radiusDp = 14, focused = true)
        } else {
            null
        }
        networkSpeed.visibility = if (CleanTVTheme.isNetworkPillVisible(this)) View.VISIBLE else View.GONE
        networkSpeed.background = CleanTVTheme.navCapsuleDrawable(this, radiusDp = 12)
        nowPlayingPanel.background = CleanTVTheme.navCapsuleDrawable(this, radiusDp = 16)
        dockScroll.background = CleanTVTheme.dockPillDrawable(this, radiusDp = 22)
        sideNavRail.background = CleanTVTheme.navCapsuleDrawable(this, radiusDp = 20)
        bottomNavCapsule.background = CleanTVTheme.navCapsuleDrawable(this, radiusDp = 23)
        bottomStripBar.setBackgroundColor(accent)

        listOf(mediaPrevious, mediaPlayPause, mediaNext).forEach { control ->
            control.background = CleanTVTheme.cardDrawable(this, control.hasFocus(), radiusDp = 10)
        }
    }

    private fun applyHomeLayoutOptions() {
        val prefs = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
        val layoutMode = CleanTVTheme.homeLayoutMode(this)
        val showStrip = CleanTVTheme.quickStripMode(this).shouldShow(layoutMode)
        val heroStyle = CleanTVTheme.heroStyle(this)

        sideNavRail.visibility = if (layoutMode == HomeLayoutMode.SIDE_RAIL) View.VISIBLE else View.GONE
        bottomNavCapsule.visibility = if (layoutMode == HomeLayoutMode.BOTTOM_BAR) View.VISIBLE else View.GONE
        bottomStripSection.visibility = if (showStrip) View.VISIBLE else View.GONE

        heroEditorialPanel.visibility = if (heroStyle == HeroStyle.EDITORIAL) View.VISIBLE else View.GONE
        heroCard.visibility = if (heroStyle == HeroStyle.COMPACT_CARD) View.VISIBLE else View.GONE

        val heroSize = prefs.getString("hero_size", "standard") ?: "standard"
        val (widthDp, heightDp) = when (heroSize) {
            "compact" -> 310 to 138
            "large" -> 390 to 174
            else -> 350 to 156
        }
        heroCard.layoutParams = (heroCard.layoutParams as RelativeLayout.LayoutParams).apply {
            width = dp(widthDp)
            height = dp(heightDp)
            topMargin = dp(if (layoutMode == HomeLayoutMode.SIDE_RAIL) 84 else 72)
        }
        heroBanner.layoutParams = (heroBanner.layoutParams as LinearLayout.LayoutParams).apply {
            width = dp(widthDp - 56)
            height = dp(heightDp - 78)
        }

        val contentStartDp = if (layoutMode == HomeLayoutMode.SIDE_RAIL) 198 else 46
        heroEditorialPanel.layoutParams = (heroEditorialPanel.layoutParams as RelativeLayout.LayoutParams).apply {
            marginStart = dp(contentStartDp)
            marginEnd = dp(32)
        }
        dockScroll.layoutParams = (dockScroll.layoutParams as RelativeLayout.LayoutParams).apply {
            if (layoutMode == HomeLayoutMode.SIDE_RAIL) {
                removeRule(RelativeLayout.CENTER_HORIZONTAL)
                addRule(RelativeLayout.ALIGN_PARENT_START)
                marginStart = dp(196)
                marginEnd = dp(28)
            } else {
                removeRule(RelativeLayout.ALIGN_PARENT_START)
                addRule(RelativeLayout.CENTER_HORIZONTAL)
                marginStart = dp(24)
                marginEnd = dp(24)
            }
        }
        bottomStripSection.layoutParams = (bottomStripSection.layoutParams as RelativeLayout.LayoutParams).apply {
            marginStart = dp(if (layoutMode == HomeLayoutMode.SIDE_RAIL) 196 else 36)
            marginEnd = dp(28)
        }

        renderNavigationMenus(force = false)
        positionDockConsistently()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CleanTVTheme.applyKeepScreenAwake(this)
        setContentView(R.layout.activity_main)
        initializeAppDiscovery(this)
        Thread { AppUpdateManager.clearCachedApks(applicationContext) }.start()

        homeRoot = findViewById(R.id.home_root)
        dock = findViewById(R.id.app_dock)
        dockScroll = findViewById(R.id.dock_scroll)
        headerLeftStack = findViewById(R.id.header_left_stack)
        brandLogo = findViewById(R.id.brand_logo)
        brandClean = findViewById(R.id.brand_clean)
        brandTv = findViewById(R.id.brand_tv)
        brandSub = findViewById(R.id.brand_sub)
        clockBlock = findViewById(R.id.clock_block)
        clock = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        editorialScrim = findViewById(R.id.editorial_scrim)
        heroEditorialPanel = findViewById(R.id.hero_editorial_panel)
        heroEditorialBar = findViewById(R.id.hero_editorial_bar)
        heroEditorialKicker = findViewById(R.id.hero_editorial_kicker)
        heroEditorialTitle = findViewById(R.id.hero_editorial_title)
        heroEditorialSubtitle = findViewById(R.id.hero_editorial_subtitle)
        heroOpenBtn = findViewById(R.id.hero_open_btn)
        heroBanner = findViewById(R.id.hero_banner)
        heroLabel = findViewById(R.id.hero_label)
        heroKicker = findViewById(R.id.hero_kicker)
        heroDot = findViewById(R.id.hero_dot)
        heroCard = findViewById(R.id.hero_card)
        wallpaperView = findViewById(R.id.wallpaper)
        heroAmbientView = findViewById(R.id.hero_ambient)
        wallpaperDim = findViewById(R.id.wallpaper_dim)
        weatherWidget = findViewById(R.id.weather_widget)
        weatherIcon = findViewById(R.id.weather_icon)
        weatherTemp = findViewById(R.id.weather_temp)
        weatherCondition = findViewById(R.id.weather_condition)
        weatherHighLow = findViewById(R.id.weather_highlow)
        networkSpeed = findViewById(R.id.network_speed)
        nowPlayingPanel = findViewById(R.id.now_playing_panel)
        nowPlayingView = findViewById(R.id.now_playing_text)
        mediaPrevious = findViewById(R.id.media_previous)
        mediaPlayPause = findViewById(R.id.media_play_pause)
        mediaNext = findViewById(R.id.media_next)
        sideNavRail = findViewById(R.id.side_nav_rail)
        bottomNavCapsule = findViewById(R.id.bottom_nav_capsule)
        bottomNavRow = findViewById(R.id.bottom_nav_row)
        bottomStripSection = findViewById(R.id.bottom_strip_section)
        bottomStripBar = findViewById(R.id.bottom_strip_bar)
        bottomStripScroll = findViewById(R.id.bottom_strip_scroll)
        bottomStripRow = findViewById(R.id.bottom_strip_row)

        CleanTVTheme.attachOutlineClip(heroCard, radiusDp = 22)
        brandClean.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
        brandClean.paint.textSkewX = -0.22f
        brandTv.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
        brandTv.paint.textSkewX = -0.22f
        brandSub.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)

        clock.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        dateView.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        heroEditorialKicker.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        heroEditorialTitle.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        heroEditorialSubtitle.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        heroOpenBtn.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        heroLabel.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

        heroOpenBtn.setOnFocusChangeListener { view, focused ->
            val accent = if (CleanTVTheme.isDynamicGlowEnabled(this)) lastHeroAccentColor else null
            view.background = CleanTVTheme.heroOpenPillDrawable(this, focused = focused, accentOverride = accent)
            CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.07f, durationMs = 130L)
            view.elevation = if (focused) dp(8).toFloat() else 0f
        }
        CleanTVTheme.wireConfirmAction(heroOpenBtn) {
            currentHeroApp?.let { launchApp(it) }
        }

        listOf(mediaPrevious, mediaPlayPause, mediaNext).forEach { control ->
            control.isFocusable = true
            control.isFocusableInTouchMode = true
            control.isClickable = true
            control.setOnFocusChangeListener { view, focused ->
                view.background = CleanTVTheme.cardDrawable(this, focused, radiusDp = 10)
                CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.08f, durationMs = 130L)
                view.elevation = if (focused) dp(4).toFloat() else 0f
            }
        }
        CleanTVTheme.wireConfirmAction(mediaPrevious) { sendMediaCommand { it.skipToPrevious() } }
        CleanTVTheme.wireConfirmAction(mediaPlayPause) {
            val state = activeMediaController?.playbackState?.state
            sendMediaCommand { controls ->
                if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                    controls.pause()
                } else {
                    controls.play()
                }
            }
        }
        CleanTVTheme.wireConfirmAction(mediaNext) { sendMediaCommand { it.skipToNext() } }
        mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager

        WeatherCache.load(this)?.let { cached ->
            val stale = System.currentTimeMillis() - cached.savedAt > 35 * 60 * 1000L
            applyWeatherToViews(cached, stale = stale)
        }
        weatherWidget.apply {
            isFocusable = true
            isClickable = true
            isFocusableInTouchMode = true
            setOnFocusChangeListener { view, focused ->
                view.background = if (focused) {
                    CleanTVTheme.glassPanelDrawable(this@MainActivity, radiusDp = 14, focused = true)
                } else {
                    null
                }
                CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.04f, durationMs = 140L)
                view.elevation = if (focused) dp(6).toFloat() else 0f
            }
            CleanTVTheme.wireConfirmAction(this) { openWeatherDetails() }
        }

        applyThemeSurfaces()
        renderNavigationMenus(force = true)
        loadDock(force = true)
        loadBottomStrip(force = true)
        loadWallpaperIfNeeded()
        applyHomeLayoutOptions()
        registerWifiRecoveryCallback()
        clockHandler.post(weatherTick)
    }

    private fun openWeatherDetails(debounce: Boolean = true) {
        val now = SystemClock.uptimeMillis()
        val weatherKey = "ca.cleantvlauncher.weather"
        if (!HomeNavigationPolicy.shouldAllowAction(
                lastLaunchPkg,
                lastLaunchAt,
                weatherKey,
                now,
                minIntervalMs = 450L,
                forceAllow = !debounce
            )
        ) {
            return
        }
        lastLaunchAt = now
        lastLaunchPkg = weatherKey
        try {
            startActivity(Intent(this@MainActivity, WeatherDetailsActivity::class.java))
        } catch (_: Exception) {
            // Keep home alive if weather activity cannot open.
        }
    }

    /** Auto-refresh weather when Wi-Fi connects and internet validates (e.g. cold TV boot). */
    private fun registerWifiRecoveryCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        val ageMs = System.currentTimeMillis() - lastWeatherSuccessAt
                        if (lastWeatherSuccessAt == 0L || ageMs > 15 * 60 * 1000L) {
                            clockHandler.post { loadWeather() }
                        }
                    }
                }
            }
            cm.registerNetworkCallback(request, callback)
            connectivityCallback = callback
        } catch (_: Exception) {
            // Weather polling continues on its periodic fallback.
        }
    }

    /** Single launch path, with a 500 ms guard against double-firing. */
    private fun launchApp(app: AppEntry) {
        val now = SystemClock.uptimeMillis()
        if (!HomeNavigationPolicy.shouldAllowAction(lastLaunchPkg, lastLaunchAt, app.packageName, now, minIntervalMs = 500L)) {
            return
        }
        lastLaunchAt = now
        lastLaunchPkg = app.packageName
        if (app.packageName == "ca.cleantvlauncher.weather") {
            openWeatherDetails(debounce = false)
            return
        }
        try {
            val intent = if (app.packageName == "ca.cleantvlauncher.xbox-input") {
                Intent(app.launch).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val candidates = packageManager.queryIntentActivities(this, 0)
                        .mapNotNull { it.activityInfo?.packageName }
                        .distinct()
                    LiveTvInputRouter.selectPreferredPackage(candidates, null)?.let { setPackage(it) }
                }
            } else {
                app.launch
            }
            startActivity(intent)
            recordAppLaunch(this, app.packageName)
        } catch (_: Exception) {
            // Never let a bad launch intent kill the launcher.
        }
    }

    private fun isRealUserApp(app: AppEntry): Boolean =
        !app.packageName.startsWith("ca.cleantvlauncher.") &&
            app.packageName != "com.android.tv.settings"

    private fun openQuickActionsForFocusedTile(): Boolean {
        val app = currentFocus?.tag as? AppEntry ?: return false
        if (!isRealUserApp(app)) return false
        AppActionsDialog.show(
            this,
            app,
            onLaunch = { launchApp(app) },
            onChanged = {
                loadDock(force = true)
                loadBottomStrip(force = true)
            }
        )
        return true
    }

    private fun restoreDockFocus(): Boolean {
        if (!::dock.isInitialized) return false
        val restorePkg = lastFocusedDockPkg
        val target = (0 until dock.childCount)
            .mapNotNull { dock.getChildAt(it) }
            .firstOrNull { view -> view.isFocusable && (view.tag as? AppEntry)?.packageName == restorePkg }
            ?: (0 until dock.childCount).mapNotNull { dock.getChildAt(it) }.firstOrNull { it.isFocusable }
            ?: heroOpenBtn.takeIf { it.visibility == View.VISIBLE && it.isFocusable }
            ?: weatherWidget.takeIf { it.isFocusable }
            ?: return false
        return target.requestFocus()
    }

    private fun restartIdleClock() {
        clockHandler.removeCallbacks(idleClockTick)
        val mins = CleanTVTheme.idleClockMinutes(this)
        if (homeStarted && mins > 0) {
            clockHandler.postDelayed(idleClockTick, mins * 60_000L)
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        restartIdleClock()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && currentFocus == null) {
            restoreDockFocus()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            restartIdleClock()
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && currentFocus == null) {
            val code = event.keyCode
            if (code == KeyEvent.KEYCODE_DPAD_UP ||
                code == KeyEvent.KEYCODE_DPAD_DOWN ||
                code == KeyEvent.KEYCODE_DPAD_LEFT ||
                code == KeyEvent.KEYCODE_DPAD_RIGHT ||
                code == KeyEvent.KEYCODE_TAB ||
                CleanTVTheme.isConfirmKey(code) ||
                CleanTVTheme.isQuickMenuKey(code)
            ) {
                if (restoreDockFocus()) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (CleanTVTheme.isQuickMenuKey(keyCode) && event?.repeatCount == 0) {
            if (openQuickActionsForFocusedTile()) return true
            if (keyCode == KeyEvent.KEYCODE_MENU) {
                try {
                    startActivity(Intent(this, ControlCenterActivity::class.java))
                    return true
                } catch (_: Exception) {
                    // Keep home active if Control Center cannot start.
                }
            }
        }
        if (CleanTVTheme.isConfirmKey(keyCode)) {
            val focused = currentFocus
            if (focused != null && focused.tag is AppEntry && event?.repeatCount == 0) {
                launchApp(focused.tag as AppEntry)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStart() {
        super.onStart()
        homeStarted = true
    }

    override fun onStop() {
        homeStarted = false
        val state = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(state)
        if (MemoryTrimPolicy.shouldRelease(state.lastTrimLevel, homeStarted)) {
            onTrimMemory(state.lastTrimLevel)
        }
        super.onStop()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!MemoryTrimPolicy.shouldRelease(level, homeStarted)) return
        lastWallpaperSourceKey = null
        wallpaperView.setImageDrawable(null)
        wallpaperView.visibility = View.GONE
        heroAmbientView.setImageDrawable(null)
        heroAmbientView.visibility = View.GONE
        wallpaperDim.visibility = View.GONE
        CleanTVArtwork.clearCaches()
        AppDiscoveryManager.releaseMemoryCache()
    }

    override fun onResume() {
        super.onResume()
        CleanTVTheme.applyKeepScreenAwake(this)
        applyThemeSurfaces()
        applyClockAndDateOptions()
        applyHomeLayoutOptions()
        loadDock(force = false)
        loadBottomStrip(force = false)
        loadWallpaperIfNeeded()
        refreshNowPlaying()
        WeatherCache.load(this)?.let { cached ->
            val stale = System.currentTimeMillis() - cached.savedAt > 35 * 60 * 1000L
            applyWeatherToViews(cached, stale = stale)
        }
        restartIdleClock()

        lastRxBytes = TrafficStats.getTotalRxBytes()
        lastTxBytes = TrafficStats.getTotalTxBytes()
        lastNetworkSampleAt = SystemClock.elapsedRealtime()

        clockHandler.removeCallbacks(clockTick)
        clockHandler.removeCallbacks(networkTick)
        clockHandler.removeCallbacks(mediaTick)
        clockHandler.post(clockTick)
        clockHandler.postDelayed(networkTick, 1500L)
        clockHandler.post(mediaTick)
    }

    override fun onPause() {
        clockHandler.removeCallbacks(idleClockTick)
        clockHandler.removeCallbacks(clockTick)
        clockHandler.removeCallbacks(networkTick)
        clockHandler.removeCallbacks(mediaTick)
        super.onPause()
    }

    /** Read active or paused TV media sessions when notification access has been granted. */
    private fun refreshNowPlaying() {
        try {
            val sessions = mediaSessionManager?.getActiveSessions(
                ComponentName(this, MediaSessionBridgeService::class.java)
            ).orEmpty()
            val active = sessions.firstOrNull { session ->
                val state = session.playbackState?.state
                state == PlaybackState.STATE_PLAYING ||
                    state == PlaybackState.STATE_BUFFERING ||
                    state == PlaybackState.STATE_CONNECTING ||
                    (state == PlaybackState.STATE_PAUSED && session.metadata != null)
            }
            if (active == null) {
                activeMediaController = null
                nowPlayingPanel.visibility = View.GONE
                return
            }
            activeMediaController = active
            val metadata = active.metadata
            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() } ?: "Media playing"
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }
            val appName = try {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(active.packageName, 0)
                ).toString()
            } catch (_: Exception) {
                active.packageName.substringAfterLast('.')
            }
            val isPaused = active.playbackState?.state == PlaybackState.STATE_PAUSED
            val statusWord = if (isPaused) "❚❚  PAUSED" else "▶  NOW PLAYING"
            nowPlayingView.text = if (artist.isNullOrBlank()) {
                "$statusWord  ·  $appName\n$title"
            } else {
                "$statusWord  ·  $appName\n$title  •  $artist"
            }
            nowPlayingView.visibility = View.VISIBLE
            nowPlayingPanel.visibility = View.VISIBLE
            updateMediaControlAvailability(active.playbackState)
        } catch (_: SecurityException) {
            activeMediaController = null
            nowPlayingPanel.visibility = View.GONE
        } catch (_: Exception) {
            activeMediaController = null
            nowPlayingPanel.visibility = View.GONE
        }
    }

    private fun sendMediaCommand(command: (MediaController.TransportControls) -> Unit) {
        try {
            activeMediaController?.transportControls?.let(command)
        } catch (_: SecurityException) {
            // The media app may revoke its session between refreshes.
        } catch (_: IllegalStateException) {
            // Ignore sessions that stop while a remote command is being sent.
        }
        clockHandler.postDelayed({ refreshNowPlaying() }, 900)
    }

    private fun updateMediaControlAvailability(state: PlaybackState?) {
        val playing = state?.state == PlaybackState.STATE_PLAYING ||
            state?.state == PlaybackState.STATE_BUFFERING
        mediaPlayPause.text = if (playing) "❚❚" else "▶"
        mediaPlayPause.contentDescription = if (playing) "Pause" else "Play"
        listOf(mediaPrevious, mediaPlayPause, mediaNext).forEach {
            it.isEnabled = true
            it.isFocusable = true
            it.isClickable = true
        }
    }

    /** Show whole-device network throughput plus live Wi-Fi / offline state on the Home pill. */
    @Suppress("DEPRECATION")
    private fun refreshNetworkSpeed() {
        val (connected, validated, transportName) = try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm?.activeNetwork
                val caps = active?.let { cm.getNetworkCapabilities(it) }
                val isConn = caps != null
                val isVal = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val kind = when {
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "ETHERNET"
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "WI-FI"
                    else -> "WI-FI"
                }
                Triple(isConn, isVal, kind)
            } else {
                val activeInfo = cm?.activeNetworkInfo
                val isConn = activeInfo?.isConnected == true
                val kind = if (activeInfo?.type == ConnectivityManager.TYPE_ETHERNET) "ETHERNET" else "WI-FI"
                Triple(isConn, isConn, kind)
            }
        } catch (_: Exception) {
            Triple(false, false, "WI-FI")
        }

        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val now = SystemClock.elapsedRealtime()
        val elapsedSeconds = ((now - lastNetworkSampleAt).coerceAtLeast(1L)) / 1000.0
        val hasRates = rx >= 0L && tx >= 0L && lastRxBytes >= 0L && lastTxBytes >= 0L
        val downRate = if (hasRates) ((rx - lastRxBytes).coerceAtLeast(0L) / elapsedSeconds).toLong() else null
        val upRate = if (hasRates) ((tx - lastTxBytes).coerceAtLeast(0L) / elapsedSeconds).toLong() else null

        val presentation = NetworkPillState.format(connected, validated, transportName, downRate, upRate)
        networkSpeed.text = presentation.label
        when (presentation.level) {
            ConnectivityLevel.ONLINE -> {
                networkSpeed.setTextColor(Color.rgb(220, 232, 245))
                networkSpeed.background = CleanTVTheme.navCapsuleDrawable(this, radiusDp = 12)
            }
            ConnectivityLevel.NO_INTERNET, ConnectivityLevel.OFFLINE -> {
                networkSpeed.setTextColor(CleanTVTheme.statusWarnText)
                networkSpeed.background = CleanTVTheme.glassPanelDrawable(
                    this,
                    radiusDp = 12,
                    focused = false,
                    accentOverride = CleanTVTheme.statusWarnStroke
                )
            }
        }
        lastRxBytes = rx
        lastTxBytes = tx
        lastNetworkSampleAt = now
    }

    private fun applyWeatherToViews(weather: CachedWeather, stale: Boolean) {
        weatherIcon.text = weather.icon
        weatherTemp.text = weather.temperature
        weatherCondition.text = weather.condition
        weatherHighLow.text = if (stale) WeatherCache.staleLabel(weather.savedAt) else weather.highLow
        latestWeatherTempDisplay = weather.temperature
        dock.findViewWithTag<TextView>("weather_tile_sublabel")?.apply {
            text = weather.temperature
            visibility = View.VISIBLE
        }
    }

    /** Fetch Brockville's current conditions and forecast from Environment and Climate Change Canada. */
    private fun loadWeather() {
        if (!weatherRefreshInProgress.compareAndSet(false, true)) return
        Thread {
            var connection: HttpURLConnection? = null
            try {
                val endpoint = URL(
                    "https://weather.gc.ca/en/location/index.html?coords=44.597,-75.686"
                )
                connection = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Accept", "text/html")
                    setRequestProperty("User-Agent", "CleanTVLauncher/3.0 (Android TV)")
                }
                val html = connection.inputStream.bufferedReader().use { it.readText() }
                val report = EcccWeatherParser.parseLocationPage(html)
                if (report.current.headlineTempC == null && report.days.isEmpty()) {
                    throw IllegalStateException("ECCC weather data missing in response")
                }
                val summary = EcccWeatherParser.toHomeSummary(report)
                val now = System.currentTimeMillis()
                lastWeatherSuccessAt = now
                val fresh = CachedWeather(
                    icon = summary.icon,
                    temperature = summary.temperature,
                    condition = summary.condition,
                    highLow = summary.highLow,
                    savedAt = now
                )
                WeatherCache.save(this, fresh)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    applyWeatherToViews(fresh, stale = false)
                }
            } catch (e: Exception) {
                android.util.Log.e("CleanTVWeather", "ECCC weather refresh failed", e)
                val cached = WeatherCache.load(this)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (cached != null) {
                        applyWeatherToViews(cached, stale = true)
                    } else {
                        weatherIcon.text = "☁"
                        weatherTemp.text = "--°"
                        weatherCondition.text = "Weather unavailable"
                        weatherHighLow.text = "Waiting for Wi-Fi"
                    }
                }
            } finally {
                connection?.disconnect()
                weatherRefreshInProgress.set(false)
            }
        }.start()
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)

    private fun positionDockConsistently() {
        val content = findViewById<View>(android.R.id.content)
        content.post {
            val availableHeight = content.height
            if (availableHeight <= 0 || dockScroll.height <= 0) return@post

            val layoutMode = CleanTVTheme.homeLayoutMode(this)
            val showStrip = CleanTVTheme.quickStripMode(this).shouldShow(layoutMode)
            val heroStyle = CleanTVTheme.heroStyle(this)

            val dockPosPref = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
                .getString("dock_position", "standard") ?: "standard"
            val dockRatio = when {
                layoutMode == HomeLayoutMode.BOTTOM_BAR && !showStrip -> when (dockPosPref) {
                    "high" -> 0.66f
                    "low" -> 0.76f
                    else -> 0.72f
                }
                layoutMode == HomeLayoutMode.SIDE_RAIL -> when (dockPosPref) {
                    "high" -> 0.50f
                    "low" -> 0.58f
                    else -> 0.54f
                }
                else -> 0.49f
            }

            val maxDockBottom = if (layoutMode == HomeLayoutMode.BOTTOM_BAR) {
                availableHeight - dp(76) - if (showStrip) dp(126) else 0
            } else {
                availableHeight - dp(24) - if (showStrip) dp(126) else 0
            }
            val minDockTop = if (heroStyle == HeroStyle.EDITORIAL) dp(224) else dp(92)
            val desiredTop = (availableHeight * dockRatio - dockScroll.height / 2f).toInt()
            val clampedTop = desiredTop.coerceIn(minDockTop, (maxDockBottom - dockScroll.height).coerceAtLeast(minDockTop))

            val dockParams = dockScroll.layoutParams as? RelativeLayout.LayoutParams
            if (dockParams != null && dockParams.topMargin != clampedTop) {
                dockParams.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
                dockParams.addRule(RelativeLayout.ALIGN_PARENT_TOP)
                dockParams.topMargin = clampedTop
                dockParams.bottomMargin = 0
                dockScroll.layoutParams = dockParams
            }

            if (heroStyle == HeroStyle.EDITORIAL) {
                val editorialHeight = heroEditorialPanel.height.takeIf { it > 0 } ?: dp(124)
                val headerBottomClearance = if (
                    layoutMode == HomeLayoutMode.BOTTOM_BAR &&
                    headerLeftStack.visibility == View.VISIBLE &&
                    headerLeftStack.bottom > 0
                ) {
                    headerLeftStack.bottom + dp(12)
                } else {
                    dp(122)
                }
                val topCeiling = if (layoutMode == HomeLayoutMode.SIDE_RAIL) {
                    dp(108)
                } else {
                    headerBottomClearance.coerceAtLeast(dp(116))
                }
                val heroTop = (clampedTop - editorialHeight - dp(22)).coerceAtLeast(topCeiling)
                val heroParams = heroEditorialPanel.layoutParams as? RelativeLayout.LayoutParams
                if (heroParams != null && heroParams.topMargin != heroTop) {
                    heroParams.topMargin = heroTop
                    heroEditorialPanel.layoutParams = heroParams
                }
            }
        }
    }

    private fun navIconRes(tab: HomeNavTab): Int = when (tab) {
        HomeNavTab.HOME -> R.drawable.ic_nav_home
        HomeNavTab.LIVE_TV -> R.drawable.ic_nav_livetv
        HomeNavTab.MOVIES -> R.drawable.ic_nav_movies
        HomeNavTab.SERIES -> R.drawable.ic_nav_series
        HomeNavTab.FAVOURITES -> R.drawable.ic_nav_favourites
        HomeNavTab.APPS -> R.drawable.ic_nav_apps
        HomeNavTab.CONTROL_CENTER, HomeNavTab.SETTINGS -> R.drawable.ic_settings_tile
    }

    private fun renderNavigationMenus(force: Boolean) {
        val layoutMode = CleanTVTheme.homeLayoutMode(this)
        val accent = CleanTVTheme.accentColor(this)
        val key = "${layoutMode.prefValue}|${activeNavTab.name}|$accent"
        if (!force && key == lastNavStateKey) return
        lastNavStateKey = key

        val tabs = HomeNavigationPolicy.tabsFor(layoutMode)
        if (activeNavTab !in tabs) {
            activeNavTab = HomeNavTab.HOME
        }

        activeNavFocusId = View.NO_ID
        sideNavRail.removeAllViews()
        bottomNavRow.removeAllViews()

        if (layoutMode == HomeLayoutMode.SIDE_RAIL) {
            tabs.forEach { tab ->
                val isSelected = tab == activeNavTab
                val itemId = View.generateViewId()
                if (isSelected || activeNavFocusId == View.NO_ID) {
                    activeNavFocusId = itemId
                }
                val item = LinearLayout(this).apply {
                    id = itemId
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isFocusable = true
                    isFocusableInTouchMode = true
                    isClickable = true
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                    background = CleanTVTheme.sideNavItemDrawable(this@MainActivity, focused = false, active = isSelected)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(4) }
                }
                item.addView(ImageView(this).apply {
                    setImageResource(navIconRes(tab))
                    setColorFilter(if (isSelected) Color.WHITE else Color.rgb(206, 214, 226))
                    layoutParams = LinearLayout.LayoutParams(dp(17), dp(17)).apply {
                        marginEnd = dp(10)
                    }
                })
                item.addView(TextView(this).apply {
                    text = tab.label
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                    setTextColor(if (isSelected) Color.WHITE else Color.rgb(206, 214, 226))
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                item.setOnFocusChangeListener { view, focused ->
                    view.background = CleanTVTheme.sideNavItemDrawable(this@MainActivity, focused = focused, active = tab == activeNavTab)
                    CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.04f, durationMs = 110L)
                }
                CleanTVTheme.wireConfirmAction(item) { handleNavTabSelection(tab) }
                sideNavRail.addView(item)
            }
        } else {
            tabs.forEachIndexed { index, tab ->
                val isSelected = tab == activeNavTab
                val itemId = View.generateViewId()
                if (isSelected || activeNavFocusId == View.NO_ID) {
                    activeNavFocusId = itemId
                }
                val item = LinearLayout(this).apply {
                    id = itemId
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    isFocusable = true
                    isFocusableInTouchMode = true
                    isClickable = true
                    setPadding(dp(14), dp(7), dp(14), dp(4))
                    background = CleanTVTheme.sideNavItemDrawable(this@MainActivity, focused = false, active = false)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.MATCH_PARENT
                    ).apply {
                        if (index > 0) marginStart = dp(4)
                    }
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(ImageView(this).apply {
                    setImageResource(navIconRes(tab))
                    setColorFilter(if (isSelected) Color.WHITE else Color.rgb(202, 212, 225))
                    layoutParams = LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                        marginEnd = dp(7)
                    }
                })
                row.addView(
                    TextView(this).apply {
                        text = tab.label
                        textSize = 12f
                        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                        setTextColor(if (isSelected) Color.WHITE else Color.rgb(202, 212, 225))
                        maxLines = 1
                        isSingleLine = true
                    },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                )
                item.addView(
                    row,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                )

                val underline = View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(2).toFloat()
                        setColor(accent)
                    }
                    visibility = if (isSelected) View.VISIBLE else View.INVISIBLE
                    layoutParams = LinearLayout.LayoutParams(dp(34), dp(3)).apply {
                        topMargin = dp(4)
                    }
                }
                item.addView(underline)

                item.setOnFocusChangeListener { view, focused ->
                    view.background = CleanTVTheme.sideNavItemDrawable(this@MainActivity, focused = focused, active = false)
                    CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.06f, durationMs = 110L)
                }
                CleanTVTheme.wireConfirmAction(item) { handleNavTabSelection(tab) }
                bottomNavRow.addView(item)
            }
        }
        wireCrossSectionFocusLinks()
    }

    private fun handleNavTabSelection(tab: HomeNavTab) {
        when (tab) {
            HomeNavTab.APPS -> {
                val now = SystemClock.uptimeMillis()
                if (now - lastLaunchAt >= 450L) {
                    lastLaunchAt = now
                    startActivity(Intent(this, AppDrawerActivity::class.java))
                }
            }
            HomeNavTab.CONTROL_CENTER -> {
                val now = SystemClock.uptimeMillis()
                if (now - lastLaunchAt >= 450L) {
                    lastLaunchAt = now
                    startActivity(Intent(this, ControlCenterActivity::class.java))
                }
            }
            HomeNavTab.SETTINGS -> {
                val now = SystemClock.uptimeMillis()
                if (now - lastLaunchAt >= 450L) {
                    lastLaunchAt = now
                    startActivity(Intent(this, CleanTVSettingsActivity::class.java))
                }
            }
            else -> {
                if (activeNavTab != tab) {
                    activeNavTab = tab
                    lastFocusedDockPkg = null
                    renderNavigationMenus(force = true)
                    loadDock(force = true, focusDock = false)
                    findViewById<View>(activeNavFocusId)?.let { tabView ->
                        tabView.post { tabView.requestFocus() }
                    }
                } else {
                    restoreDockFocus()
                }
            }
        }
    }

    private fun buildUtilityTiles(layoutMode: HomeLayoutMode): List<AppEntry> {
        val list = mutableListOf<AppEntry>()
        val xboxIcon = getDrawable(R.drawable.ic_xbox_clean) ?: getDrawable(R.drawable.ic_xbox_tile)
        if (xboxIcon != null) {
            list.add(
                AppEntry(
                    "XBOX",
                    "ca.cleantvlauncher.xbox-input",
                    xboxIcon,
                    null,
                    Intent(Intent.ACTION_VIEW).apply {
                        data = android.net.Uri.parse(
                            "content://android.media.tv/passthrough/com.mediatek.tvinput%2F.hdmi.HDMIInputService%2FHW1"
                        )
                    }
                )
            )
        }
        getDrawable(R.drawable.ic_weather_tile)?.let { weatherIconDrawable ->
            list.add(
                AppEntry(
                    "Weather",
                    "ca.cleantvlauncher.weather",
                    weatherIconDrawable,
                    null,
                    Intent(this, WeatherDetailsActivity::class.java)
                )
            )
        }
        getDrawable(R.drawable.ic_nav_apps)?.let { drawerIcon ->
            list.add(
                AppEntry(
                    "Apps",
                    "ca.cleantvlauncher.drawer",
                    drawerIcon,
                    null,
                    Intent(this, AppDrawerActivity::class.java)
                )
            )
        }
        if (layoutMode == HomeLayoutMode.SIDE_RAIL) {
            getDrawable(R.drawable.ic_control_center)?.let { controlIcon ->
                list.add(
                    AppEntry(
                        "Controls",
                        "ca.cleantvlauncher.control-center",
                        controlIcon,
                        null,
                        Intent(this, ControlCenterActivity::class.java)
                    )
                )
            }
        } else {
            val settingsIcon = getDrawable(R.drawable.ic_settings_tile)
                ?: getDrawable(android.R.drawable.ic_menu_preferences)!!
            list.add(
                AppEntry(
                    "Settings",
                    "com.android.tv.settings",
                    settingsIcon,
                    null,
                    Intent(this, CleanTVSettingsActivity::class.java)
                )
            )
        }
        return list
    }

    /**
     * (Re)builds the dock only when favourites, tab filter, installed apps, or accent theme changed.
     */
    private fun loadDock(force: Boolean, focusDock: Boolean = true) {
        val favourites = loadFavouritePackages(this)
        val hidden = loadHiddenPackages(this)
        val overrides = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
            .getString("app_category_overrides", "").orEmpty()
        val layoutMode = CleanTVTheme.homeLayoutMode(this)
        val stateKey = "${favourites.joinToString(",")}|${hidden.joinToString(",")}|${activeNavTab.name}|${layoutMode.prefValue}|${CleanTVTheme.accentKey(this)}|${AppDiscoveryManager.currentVersion()}|$overrides"
        if (!force && stateKey == lastDockStateKey && dock.childCount > 0) {
            (currentFocus?.tag as? AppEntry)?.let { updateHero(it) }
            return
        }
        lastDockStateKey = stateKey

        val allApps = loadLaunchableApps(packageManager, packageName).filter { it.packageName !in hidden }
        val byPkg = allApps.associateBy { it.packageName }
        val candidates = allApps.map { app ->
            HomeTabFilterCandidate(app.packageName, app.label, AppCategoryClassifier.categoryFor(this, app))
        }
        val filtered = HomeNavigationPolicy.filterAppsForTab(activeNavTab, candidates, favourites)
        val apps = filtered.mapNotNull { byPkg[it.packageName] }.toMutableList()
        if (apps.isEmpty() && activeNavTab == HomeNavTab.HOME) {
            apps.addAll(allApps.take(5))
        }

        val utilityApps = mutableListOf<AppEntry>()
        when (activeNavTab) {
            HomeNavTab.HOME -> utilityApps.addAll(buildUtilityTiles(layoutMode))
            HomeNavTab.LIVE_TV -> {
                buildUtilityTiles(layoutMode).firstOrNull { it.packageName == "ca.cleantvlauncher.xbox-input" }
                    ?.let { utilityApps.add(it) }
                getDrawable(R.drawable.ic_nav_apps)?.let { drawerIcon ->
                    utilityApps.add(
                        AppEntry("Apps", "ca.cleantvlauncher.drawer", drawerIcon, null, Intent(this, AppDrawerActivity::class.java))
                    )
                }
            }
            HomeNavTab.FAVOURITES -> {
                val favEditIcon = getDrawable(R.drawable.ic_edit_favourites)
                    ?: getDrawable(android.R.drawable.ic_menu_edit)!!
                utilityApps.add(
                    AppEntry("Edit", "ca.cleantvlauncher.favourites", favEditIcon, null, Intent(this, FavoritesActivity::class.java))
                )
            }
            HomeNavTab.MOVIES, HomeNavTab.SERIES -> {
                getDrawable(R.drawable.ic_nav_apps)?.let { drawerIcon ->
                    utilityApps.add(
                        AppEntry("All Apps", "ca.cleantvlauncher.drawer", drawerIcon, null, Intent(this, AppDrawerActivity::class.java))
                    )
                }
            }
            else -> utilityApps.addAll(buildUtilityTiles(layoutMode))
        }

        dock.removeAllViews()
        firstDockFocusId = View.NO_ID
        for ((idx, app) in apps.withIndex()) {
            val tile = makeDockTile(app)
            if (idx == 0) {
                tile.id = View.generateViewId()
                firstDockFocusId = tile.id
            }
            dock.addView(tile)
        }

        if (apps.isNotEmpty() && utilityApps.isNotEmpty()) {
            dock.addView(View(this).apply {
                setBackgroundColor(CleanTVTheme.dividerColor)
                layoutParams = LinearLayout.LayoutParams(dp(1), dp(42)).apply {
                    marginStart = dp(6)
                    marginEnd = dp(6)
                }
            })
        }

        for ((idx, utilApp) in utilityApps.withIndex()) {
            val tile = makeDockTile(utilApp)
            if (apps.isEmpty() && idx == 0) {
                tile.id = View.generateViewId()
                firstDockFocusId = tile.id
            }
            dock.addView(tile)
        }

        val dockEntries = apps + utilityApps
        val restorePkg = lastFocusedDockPkg
        val targetTile = (0 until dock.childCount)
            .mapNotNull { dock.getChildAt(it) }
            .firstOrNull { view -> (view.tag as? AppEntry)?.packageName == restorePkg }
            ?: (0 until dock.childCount).mapNotNull { dock.getChildAt(it) }.firstOrNull { it.isFocusable }

        val initialApp = (targetTile?.tag as? AppEntry) ?: dockEntries.firstOrNull()
        if (initialApp != null) {
            updateHero(initialApp)
        }
        wireCrossSectionFocusLinks()
        if (focusDock && (currentFocus == null || activeNavTab == HomeNavTab.HOME)) {
            targetTile?.post { targetTile.requestFocus() }
        }
    }

    /** One wide focusable dock card supporting full-bleed TV banners, tinted icon cards, and green HDMI badges. */
    private fun makeDockTile(app: AppEntry): View {
        val tile = LayoutInflater.from(this).inflate(R.layout.item_app, dock, false)
        val bannerArt = tile.findViewById<ImageView>(R.id.app_banner_art)
        val iconBlock = tile.findViewById<LinearLayout>(R.id.app_icon_block)
        val iconView = tile.findViewById<ImageView>(R.id.app_icon)
        val labelView = tile.findViewById<TextView>(R.id.app_label)
        val sublabelView = tile.findViewById<TextView>(R.id.app_sublabel)
        val focusFrame = tile.findViewById<View>(R.id.focus_indicator)

        val userApp = isRealUserApp(app)
        val accent = CleanTVTheme.accentColor(this)
        val hasRealBanner = userApp && app.banner != null

        if (hasRealBanner) {
            bannerArt.setImageDrawable(app.banner)
            bannerArt.visibility = View.VISIBLE
            iconBlock.visibility = View.GONE
            tile.background = CleanTVTheme.cardDrawable(this, focused = false, radiusDp = 14)
        } else {
            bannerArt.visibility = View.GONE
            iconBlock.visibility = View.VISIBLE
            iconView.setImageDrawable(app.icon)
            labelView.text = app.label
            labelView.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            when (app.packageName) {
                "ca.cleantvlauncher.xbox-input" -> {
                    sublabelView.text = "HDMI 1"
                    sublabelView.setTextColor(Color.rgb(56, 217, 108))
                    sublabelView.visibility = View.VISIBLE
                }
                "ca.cleantvlauncher.weather" -> {
                    sublabelView.tag = "weather_tile_sublabel"
                    sublabelView.setTextColor(CleanTVTheme.textSecondary)
                    val temp = latestWeatherTempDisplay
                    if (!temp.isNullOrBlank()) {
                        sublabelView.text = temp
                        sublabelView.visibility = View.VISIBLE
                    }
                }
            }
            tile.background = if (userApp && CleanTVTheme.isDynamicGlowEnabled(this)) {
                CleanTVArtwork.tintedIconCardDrawable(this, app.packageName, app.icon, radiusDp = 14, accentFallback = accent)
            } else {
                CleanTVTheme.cardDrawable(this, focused = false, radiusDp = 14)
            }
        }

        focusFrame.background = CleanTVTheme.bannerFocusFrameDrawable(this, focused = false, radiusDp = 14)
        CleanTVTheme.attachOutlineClip(tile, radiusDp = 14)

        tile.contentDescription = app.label
        tile.tag = app
        tile.isFocusable = true
        tile.isFocusableInTouchMode = true
        val params = LinearLayout.LayoutParams(dp(98), dp(66)).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        }
        tile.layoutParams = params

        tile.setOnClickListener { launchApp(app) }
        if (userApp) {
            tile.setOnLongClickListener {
                AppActionsDialog.show(
                    this@MainActivity,
                    app,
                    onLaunch = { launchApp(app) },
                    onChanged = {
                        loadDock(force = true)
                        loadBottomStrip(force = true)
                    }
                )
                true
            }
        }
        tile.setOnKeyListener { view, keyCode, event ->
            if (userApp && CleanTVTheme.isQuickMenuKey(keyCode)) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    AppActionsDialog.show(
                        this@MainActivity,
                        app,
                        onLaunch = { launchApp(app) },
                        onChanged = {
                            loadDock(force = true)
                            loadBottomStrip(force = true)
                        }
                    )
                }
                return@setOnKeyListener true
            }
            if (CleanTVTheme.isConfirmKey(keyCode)) {
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (event.repeatCount == 0) {
                            view.isPressed = true
                            launchApp(app)
                        }
                        return@setOnKeyListener true
                    }
                    KeyEvent.ACTION_UP -> {
                        view.isPressed = false
                        return@setOnKeyListener true
                    }
                }
            }
            false
        }
        tile.onFocusChangeListener = View.OnFocusChangeListener { v, hasFocus ->
            if (!hasFocus) {
                v.isPressed = false
            }
            CleanTVTheme.animateFocusScale(v, hasFocus, focusScale = 1.09f, durationMs = 150L)
            v.elevation = if (hasFocus) dp(10).toFloat() else 0f
            val dynamicAccent = if (hasFocus && userApp && CleanTVTheme.isDynamicGlowEnabled(this)) {
                CleanTVArtwork.accentForApp(app.packageName, app.banner ?: app.icon, accent)
            } else null
            focusFrame.background = CleanTVTheme.bannerFocusFrameDrawable(
                this,
                focused = hasFocus,
                radiusDp = 14,
                accentOverride = dynamicAccent
            )
            if (hasFocus) {
                lastFocusedDockPkg = app.packageName
                updateHero(app)
            }
        }
        return tile
    }

    /** Optional Image-1 bottom quick-cards strip (Recent & Favourites + "+ Add to Favourites"). */
    private fun loadBottomStrip(force: Boolean) {
        val layoutMode = CleanTVTheme.homeLayoutMode(this)
        val showStrip = CleanTVTheme.quickStripMode(this).shouldShow(layoutMode)
        if (!showStrip) {
            bottomStripRow.removeAllViews()
            firstStripFocusId = View.NO_ID
            lastStripStateKey = null
            return
        }

        val recent = loadRecentPackages(this)
        val favs = loadFavouritePackages(this)
        val hidden = loadHiddenPackages(this)
        val key = "${recent.joinToString(",")}|${favs.joinToString(",")}|${hidden.joinToString(",")}|${CleanTVTheme.accentKey(this)}|${AppDiscoveryManager.currentVersion()}"
        if (!force && key == lastStripStateKey && bottomStripRow.childCount > 0) return
        lastStripStateKey = key

        val allApps = loadLaunchableApps(packageManager, packageName).filter { it.packageName !in hidden }
        val byPkg = allApps.associateBy { it.packageName }
        val orderedPkgs = (recent + favs).distinct()
        val cards = orderedPkgs.mapNotNull { byPkg[it] }.take(8)

        bottomStripRow.removeAllViews()
        firstStripFocusId = View.NO_ID

        cards.forEachIndexed { idx, app ->
            val card = makeQuickStripCard(app)
            if (idx == 0) {
                card.id = View.generateViewId()
                firstStripFocusId = card.id
            }
            bottomStripRow.addView(card)
        }

        val addFavCard = makeAddFavouritesCard()
        if (cards.isEmpty()) {
            addFavCard.id = View.generateViewId()
            firstStripFocusId = addFavCard.id
        }
        bottomStripRow.addView(addFavCard)
        wireCrossSectionFocusLinks()
    }

    private fun makeQuickStripCard(app: AppEntry): View {
        val accent = CleanTVTheme.accentColor(this)
        val card = FrameLayout(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            tag = app
            contentDescription = app.label
            clipChildren = false
            clipToPadding = false
            background = if (CleanTVTheme.isDynamicGlowEnabled(this@MainActivity)) {
                CleanTVArtwork.tintedIconCardDrawable(
                    this@MainActivity,
                    app.packageName,
                    app.banner ?: app.icon,
                    radiusDp = 12,
                    accentFallback = accent
                )
            } else {
                CleanTVTheme.cardDrawable(this@MainActivity, focused = false, radiusDp = 12)
            }
            layoutParams = LinearLayout.LayoutParams(dp(154), dp(80)).apply {
                marginEnd = dp(10)
            }
        }
        CleanTVTheme.attachOutlineClip(card, radiusDp = 12)

        if (app.banner != null) {
            card.addView(ImageView(this).apply {
                setImageDrawable(app.banner)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            })
        } else {
            card.addView(ImageView(this).apply {
                setImageDrawable(app.icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER).apply {
                    bottomMargin = dp(8)
                }
            })
        }

        card.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.TRANSPARENT, Color.argb(208, 9, 11, 16))
            )
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(42),
                Gravity.BOTTOM
            )
        })

        val labelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), dp(7))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        labelRow.addView(TextView(this).apply {
            text = app.label
            textSize = 11f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        labelRow.addView(TextView(this).apply {
            text = "▶"
            textSize = 9f
            setTextColor(Color.argb(220, 255, 255, 255))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(120, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                marginStart = dp(6)
            }
        })
        card.addView(labelRow)

        val focusBorder = View(this).apply {
            background = CleanTVTheme.bannerFocusFrameDrawable(this@MainActivity, focused = false, radiusDp = 12)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        card.addView(focusBorder)

        card.setOnFocusChangeListener { v, hasFocus ->
            CleanTVTheme.animateFocusScale(v, hasFocus, focusScale = 1.07f, durationMs = 140L)
            v.elevation = if (hasFocus) dp(8).toFloat() else 0f
            val dynamicAccent = if (hasFocus && CleanTVTheme.isDynamicGlowEnabled(this)) {
                CleanTVArtwork.accentForApp(app.packageName, app.banner ?: app.icon, accent)
            } else null
            focusBorder.background = CleanTVTheme.bannerFocusFrameDrawable(
                this@MainActivity,
                focused = hasFocus,
                radiusDp = 12,
                accentOverride = dynamicAccent
            )
            if (hasFocus) {
                updateHero(app)
            }
        }
        card.setOnLongClickListener {
            AppActionsDialog.show(
                this@MainActivity,
                app,
                onLaunch = { launchApp(app) },
                onChanged = {
                    loadDock(force = true)
                    loadBottomStrip(force = true)
                }
            )
            true
        }
        card.setOnKeyListener { view, keyCode, event ->
            if (CleanTVTheme.isQuickMenuKey(keyCode)) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    AppActionsDialog.show(
                        this@MainActivity,
                        app,
                        onLaunch = { launchApp(app) },
                        onChanged = {
                            loadDock(force = true)
                            loadBottomStrip(force = true)
                        }
                    )
                }
                return@setOnKeyListener true
            }
            if (CleanTVTheme.isConfirmKey(keyCode)) {
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (event.repeatCount == 0) {
                            view.isPressed = true
                            launchApp(app)
                        }
                        return@setOnKeyListener true
                    }
                    KeyEvent.ACTION_UP -> {
                        view.isPressed = false
                        return@setOnKeyListener true
                    }
                }
            }
            false
        }
        card.setOnClickListener { launchApp(app) }
        return card
    }

    private fun makeAddFavouritesCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            background = CleanTVTheme.cardDrawable(this@MainActivity, focused = false, radiusDp = 12)
            layoutParams = LinearLayout.LayoutParams(dp(154), dp(80))
        }
        card.addView(TextView(this).apply {
            text = "+"
            textSize = 22f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(CleanTVTheme.textSecondary)
            includeFontPadding = false
        })
        card.addView(TextView(this).apply {
            text = "Add to Favourites"
            textSize = 11f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(CleanTVTheme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        })
        card.setOnFocusChangeListener { v, hasFocus ->
            v.background = CleanTVTheme.cardDrawable(this@MainActivity, focused = hasFocus, radiusDp = 12)
            CleanTVTheme.animateFocusScale(v, hasFocus, focusScale = 1.07f, durationMs = 140L)
            v.elevation = if (hasFocus) dp(8).toFloat() else 0f
        }
        CleanTVTheme.wireConfirmAction(card) {
            val now = SystemClock.uptimeMillis()
            if (now - lastLaunchAt >= 450L) {
                lastLaunchAt = now
                startActivity(Intent(this, FavoritesActivity::class.java))
            }
        }
        return card
    }

    /** Explicitly connect D-pad neighbors across Editorial Hero, Dock, Strip, Bottom Nav, and Side Rail. */
    private fun wireCrossSectionFocusLinks() {
        val layoutMode = CleanTVTheme.homeLayoutMode(this)
        val heroStyle = CleanTVTheme.heroStyle(this)
        val stripVisible = bottomStripSection.visibility == View.VISIBLE

        val upFromDockId = when (heroStyle) {
            HeroStyle.EDITORIAL -> R.id.hero_open_btn
            else -> R.id.weather_widget
        }
        val downFromDockId = when {
            stripVisible && firstStripFocusId != View.NO_ID -> firstStripFocusId
            layoutMode == HomeLayoutMode.BOTTOM_BAR && activeNavFocusId != View.NO_ID -> activeNavFocusId
            else -> View.NO_ID
        }

        heroOpenBtn.nextFocusDownId = firstDockFocusId.takeIf { it != View.NO_ID } ?: R.id.dock_scroll
        heroOpenBtn.nextFocusUpId = R.id.weather_widget
        heroOpenBtn.nextFocusLeftId = if (layoutMode == HomeLayoutMode.SIDE_RAIL && activeNavFocusId != View.NO_ID) {
            activeNavFocusId
        } else {
            R.id.hero_open_btn
        }

        val dockFocusViews = (0 until dock.childCount).mapNotNull { dock.getChildAt(it) }.filter { it.isFocusable }
        dockFocusViews.forEachIndexed { index, view ->
            view.nextFocusUpId = upFromDockId
            if (downFromDockId != View.NO_ID) {
                view.nextFocusDownId = downFromDockId
            }
            if (index == 0 && layoutMode == HomeLayoutMode.SIDE_RAIL && activeNavFocusId != View.NO_ID) {
                view.nextFocusLeftId = activeNavFocusId
            }
        }

        val stripFocusViews = (0 until bottomStripRow.childCount).mapNotNull { bottomStripRow.getChildAt(it) }.filter { it.isFocusable }
        stripFocusViews.forEachIndexed { index, view ->
            view.nextFocusUpId = firstDockFocusId.takeIf { it != View.NO_ID } ?: R.id.dock_scroll
            if (layoutMode == HomeLayoutMode.BOTTOM_BAR && activeNavFocusId != View.NO_ID) {
                view.nextFocusDownId = activeNavFocusId
            }
            if (index == 0 && layoutMode == HomeLayoutMode.SIDE_RAIL && activeNavFocusId != View.NO_ID) {
                view.nextFocusLeftId = activeNavFocusId
            }
        }

        for (i in 0 until bottomNavRow.childCount) {
            bottomNavRow.getChildAt(i).nextFocusUpId = when {
                stripVisible && firstStripFocusId != View.NO_ID -> firstStripFocusId
                firstDockFocusId != View.NO_ID -> firstDockFocusId
                else -> R.id.dock_scroll
            }
        }

        for (i in 0 until sideNavRail.childCount) {
            sideNavRail.getChildAt(i).nextFocusRightId =
                firstDockFocusId.takeIf { it != View.NO_ID } ?: R.id.hero_open_btn
        }
    }

    private fun updateHero(app: AppEntry) {
        currentHeroApp = app
        val artwork = app.banner ?: app.icon
        val favourites = loadFavouritePackages(this).toSet()
        val category = AppCategoryClassifier.categoryFor(this, app)
        val (kickerText, subtitleText) = HomeNavigationPolicy.heroKickerAndSubtitle(
            packageName = app.packageName,
            label = app.label,
            category = category,
            isPinned = app.packageName in favourites
        )

        val liveSubtitle = if (app.packageName == "ca.cleantvlauncher.weather") {
            val temp = latestWeatherTempDisplay
            val cond = weatherCondition.text?.toString()?.trim().orEmpty()
            val detail = weatherHighLow.text?.toString()?.trim().orEmpty()
            if (!temp.isNullOrBlank() && cond.isNotEmpty()) {
                listOf(temp, cond, detail).filter { it.isNotEmpty() }.joinToString("  •  ")
            } else {
                subtitleText
            }
        } else {
            subtitleText
        }
        heroEditorialKicker.text = kickerText
        heroEditorialTitle.text = app.label
        heroEditorialSubtitle.text = liveSubtitle

        heroBanner.setImageDrawable(artwork)
        heroLabel.text = app.label
        heroKicker.text = "$kickerText  ·  $subtitleText"

        if (CleanTVTheme.isDynamicGlowEnabled(this)) {
            val sampled = CleanTVArtwork.accentForApp(app.packageName, artwork, CleanTVTheme.accentColor(this))
            lastHeroAccentColor = sampled

            heroEditorialBar.setBackgroundColor(sampled)
            heroEditorialKicker.setTextColor(sampled)
            heroOpenBtn.background = CleanTVTheme.heroOpenPillDrawable(
                this,
                focused = heroOpenBtn.hasFocus(),
                accentOverride = sampled
            )

            heroCard.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 22, focused = false, accentOverride = sampled)
            heroKicker.setTextColor(sampled)
            heroDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(sampled)
            }

            val ambientBitmap = if (isRealUserApp(app)) CleanTVArtwork.heroBackdropBitmap(app.packageName, artwork) else null
            if (ambientBitmap != null) {
                heroAmbientView.alpha = if (wallpaperView.visibility == View.VISIBLE) 0.36f else 0.28f
                heroAmbientView.setImageBitmap(ambientBitmap)
                heroAmbientView.visibility = View.VISIBLE
            } else {
                heroAmbientView.setImageDrawable(null)
                heroAmbientView.visibility = View.GONE
            }
        } else {
            lastHeroAccentColor = null
            val accent = CleanTVTheme.accentColor(this)
            heroEditorialBar.setBackgroundColor(accent)
            heroEditorialKicker.setTextColor(accent)
            heroOpenBtn.background = CleanTVTheme.heroOpenPillDrawable(
                this,
                focused = heroOpenBtn.hasFocus(),
                accentOverride = null
            )

            heroCard.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 22, focused = false)
            heroKicker.setTextColor(accent)
            heroDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accent)
            }
            heroAmbientView.setImageDrawable(null)
            heroAmbientView.visibility = View.GONE
        }
    }

    private fun hasStoragePermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_IMAGES"
        else Manifest.permission.READ_EXTERNAL_STORAGE
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Load custom wallpaper asynchronously only when the saved wallpaper source changes,
     * applying brightness, dark overlay, and scale mode immediately without flash reads.
     */
    private fun loadWallpaperIfNeeded() {
        val prefs = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
        val savedFile = prefs.getString("wallpaper_file_path", null)
        val savedUri = prefs.getString("wallpaper_uri", null)
        val fileMtime = savedFile?.let { path ->
            val f = File(path)
            if (f.exists()) f.lastModified() else -1L
        } ?: -1L
        val storagePerm = hasStoragePermission()
        val sourceKey = "${savedFile.orEmpty()}|$fileMtime|${savedUri.orEmpty()}|$storagePerm"

        applyWallpaperAppearance()
        applyWallpaperScaleMode()

        if (sourceKey == lastWallpaperSourceKey) {
            return
        }
        lastWallpaperSourceKey = sourceKey
        val gen = wallpaperLoadGeneration.incrementAndGet()

        Thread {
            val bitmap = decodeConfiguredWallpaper(savedFile, savedUri, storagePerm)
            runOnUiThread {
                if (isFinishing || isDestroyed || wallpaperLoadGeneration.get() != gen) return@runOnUiThread
                if (bitmap != null) {
                    applyWallpaperScaleMode()
                    wallpaperView.setImageBitmap(bitmap)
                    applyWallpaperAppearance()
                    wallpaperView.visibility = View.VISIBLE
                    wallpaperDim.visibility = View.VISIBLE
                } else {
                    wallpaperView.setImageDrawable(null)
                    wallpaperView.visibility = View.GONE
                    wallpaperDim.visibility = View.GONE
                }
            }
        }.start()
    }

    private fun decodeConfiguredWallpaper(
        savedFile: String?,
        savedUri: String?,
        storagePerm: Boolean
    ): Bitmap? {
        if (!savedFile.isNullOrBlank()) {
            try {
                val file = File(savedFile)
                if (file.exists()) {
                    decodeWallpaperFile(file)?.let { return it }
                }
            } catch (_: Exception) {
                // Fall through to legacy locations.
            }
        }

        if (!savedUri.isNullOrBlank()) {
            try {
                decodeWallpaper(android.net.Uri.parse(savedUri))?.let { return it }
            } catch (_: Exception) {
                // Fall through to Downloads/Pictures lookup.
            }
        }

        if (storagePerm) {
            findMediaStoreWallpaper()?.let { uri ->
                try {
                    decodeWallpaper(uri)?.let { return it }
                } catch (_: Exception) {
                    // Fall back to direct file paths below.
                }
            }

            val dirs = listOf(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            )
            for (dir in dirs) {
                for (name in listOf("cleantv-wallpaper.jpg", "cleantv-wallpaper.png")) {
                    val f = File(dir, name)
                    if (f.exists()) {
                        decodeWallpaperFile(f)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    private fun findMediaStoreWallpaper(): android.net.Uri? {
        return try {
            val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(MediaStore.Images.Media._ID)
            val selection = "${MediaStore.Images.Media.DISPLAY_NAME} IN (?, ?)"
            val args = arrayOf("cleantv-wallpaper.jpg", "cleantv-wallpaper.png")
            contentResolver.query(
                collection,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                    ContentUris.withAppendedId(collection, id)
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun applyWallpaperScaleMode() {
        val mode = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
            .getString("wallpaper_scale_mode", "fill")
        wallpaperView.scaleType = when (mode) {
            "fit" -> ImageView.ScaleType.FIT_CENTER
            "stretch" -> ImageView.ScaleType.FIT_XY
            "center" -> ImageView.ScaleType.CENTER
            else -> ImageView.ScaleType.CENTER_CROP
        }
    }

    private fun applyWallpaperAppearance() {
        val prefs = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
        val brightness = prefs.getFloat("wallpaper_brightness", 1.0f).coerceIn(0.65f, 1.30f)
        val dimAmount = prefs.getFloat("wallpaper_dim_amount", 0.50f).coerceIn(0.0f, 0.80f)
        val matrix = ColorMatrix().apply {
            setScale(brightness, brightness, brightness, 1.0f)
        }
        wallpaperView.colorFilter = ColorMatrixColorFilter(matrix)
        wallpaperDim.setBackgroundColor(Color.argb((dimAmount * 255).toInt(), 0, 0, 0))
    }

    private fun wallpaperDecodeOptions(sourceWidth: Int, sourceHeight: Int): BitmapFactory.Options {
        val targetWidth = resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val targetHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        var sample = 1
        while (sourceWidth / (sample * 2) >= targetWidth &&
            sourceHeight / (sample * 2) >= targetHeight
        ) {
            sample *= 2
        }
        return BitmapFactory.Options().apply { inSampleSize = sample }
    }

    private fun decodeWallpaper(uri: android.net.Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri).use { stream ->
            if (stream == null) return null
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = wallpaperDecodeOptions(bounds.outWidth, bounds.outHeight)
        return contentResolver.openInputStream(uri).use { stream ->
            if (stream == null) null else BitmapFactory.decodeStream(stream, null, options)
        }
    }

    private fun decodeWallpaperFile(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return BitmapFactory.decodeFile(
            file.absolutePath,
            wallpaperDecodeOptions(bounds.outWidth, bounds.outHeight)
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        clockHandler.removeCallbacks(clockTick)
        clockHandler.removeCallbacks(weatherTick)
        clockHandler.removeCallbacks(networkTick)
        clockHandler.removeCallbacks(mediaTick)
        connectivityCallback?.let { cb ->
            try {
                (getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                    ?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
                // Ignore if already unregistered.
            }
        }
    }

    @Deprecated("Home screen ignores Back unless returning from a filtered tab")
    override fun onBackPressed() {
        if (activeNavTab != HomeNavTab.HOME) {
            activeNavTab = HomeNavTab.HOME
            lastFocusedDockPkg = null
            renderNavigationMenus(force = true)
            loadDock(force = true)
        }
    }
}

/** One launchable app (or special tile) in the dock / drawer. */
data class AppEntry(
    val label: String,
    val packageName: String,
    val icon: Drawable,
    val banner: Drawable?,
    val launch: Intent,
    val hasCustomIcon: Boolean = true
)

/**
 * Compatibility entry point used by existing launcher screens. Discovery,
 * package-change invalidation, icon metadata and sorting live in one manager.
 */
fun loadLaunchableApps(pm: PackageManager, selfPackage: String): List<AppEntry> =
    AppDiscoveryManager.getLaunchableApps(pm, selfPackage)

fun initializeAppDiscovery(context: Context) {
    AppDiscoveryManager.ensurePackageChangeListener(context)
}

private const val PREFS_NAME = "clean_tv_prefs"
private const val PREF_FAVOURITES = "favourites"
private val DEFAULT_FAVOURITES = listOf(
    "ar.tvplayer.tv",                    // TiviMate
    "com.amazon.amazonvideo.livingroom"   // Prime Video
)

fun loadFavouritePackages(context: Context): List<String> =
    loadFavouritePackages(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

fun loadFavouritePackages(prefs: android.content.SharedPreferences): List<String> {
    val raw = prefs.getString(PREF_FAVOURITES, null)
        ?: return DEFAULT_FAVOURITES
    val list = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    return list.ifEmpty { DEFAULT_FAVOURITES }
}

fun saveFavouritePackages(context: Context, packages: List<String>) {
    saveFavouritePackages(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), packages)
}

fun saveFavouritePackages(prefs: android.content.SharedPreferences, packages: List<String>) {
    prefs.edit()
        .putString(PREF_FAVOURITES, packages.joinToString(","))
        .apply()
}

/** Hidden drawer apps are stored separately; hiding never uninstalls an app. */
private const val PREF_HIDDEN_APPS = "hidden_apps"

fun loadHiddenPackages(context: Context): Set<String> =
    loadHiddenPackages(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

fun loadHiddenPackages(prefs: android.content.SharedPreferences): Set<String> =
    prefs.getString(PREF_HIDDEN_APPS, "")
        .orEmpty()
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toSet()

fun saveHiddenPackages(context: Context, packages: Set<String>) {
    saveHiddenPackages(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), packages)
}

fun saveHiddenPackages(prefs: android.content.SharedPreferences, packages: Set<String>) {
    prefs.edit()
        .putString(PREF_HIDDEN_APPS, packages.sorted().joinToString(","))
        .apply()
}

/** Persist a small, most-recent-first launch history for the App Drawer. */
private const val PREF_RECENT_APPS = "recent_apps"

fun loadRecentPackages(context: Context): List<String> =
    loadRecentPackages(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

fun loadRecentPackages(prefs: android.content.SharedPreferences): List<String> =
    prefs.getString(PREF_RECENT_APPS, "")
        .orEmpty()
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }

fun recordAppLaunch(context: Context, packageName: String) {
    recordAppLaunch(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), packageName)
}

fun recordAppLaunch(prefs: android.content.SharedPreferences, packageName: String) {
    if (packageName.startsWith("ca.cleantvlauncher")) return
    val updated = (listOf(packageName) + loadRecentPackages(prefs)
        .filterNot { it == packageName }).take(12)
    prefs.edit()
        .putString(PREF_RECENT_APPS, updated.joinToString(","))
        .apply()
}
