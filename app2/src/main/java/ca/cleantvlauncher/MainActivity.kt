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
import android.text.Html
import android.util.TypedValue
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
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
 * Full-screen wallpaper, big clock + date top-left, weather & network stack
 * top-right, a cohesive hero card showing the focused app's art, and a
 * frosted bottom dock of favourite apps + system quick tiles.
 */
class MainActivity : Activity() {

    private lateinit var dock: LinearLayout
    private lateinit var dockScroll: View
    private lateinit var clock: TextView
    private lateinit var dateView: TextView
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

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeMediaController: MediaController? = null
    private var lastFocusedDockPkg: String? = null
    private var lastDockStateKey: String? = null
    private var lastWallpaperSourceKey: String? = null
    private var lastHeroAccentColor: Int? = null
    private var lastWeatherSuccessAt = 0L
    private var homeStarted = false
    private val wallpaperLoadGeneration = AtomicInteger(0)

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
        clock.visibility = if (prefs.getBoolean("show_clock", true)) View.VISIBLE else View.GONE
        dateView.visibility = if (prefs.getBoolean("show_date", true)) View.VISIBLE else View.GONE
        val timePattern = if (prefs.getString("clock_format", "12h") == "24h") "HH:mm" else "h:mm a"
        val datePattern = when (prefs.getString("date_format", "full")) {
            "short" -> "MMM d, yyyy"
            "weekday" -> "EEE, MMM d"
            else -> "EEEE, MMM d"
        }
        clock.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)
        dateView.text = SimpleDateFormat(datePattern, Locale.getDefault()).format(now)
        val clockSize = when (prefs.getString("clock_size", "standard")) {
            "compact" -> 36f
            "large" -> 56f
            else -> 48f
        }
        val dateSize = when (prefs.getString("clock_size", "standard")) {
            "compact" -> 14f
            "large" -> 20f
            else -> 17f
        }
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, clockSize)
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, dateSize)
    }

    private fun applyThemeSurfaces() {
        val accent = CleanTVTheme.accentColor(this)
        val heroAccent = if (CleanTVTheme.isDynamicGlowEnabled(this)) lastHeroAccentColor else null
        heroCard.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 22, focused = false, accentOverride = heroAccent)
        heroKicker.setTextColor(heroAccent ?: accent)
        heroDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(heroAccent ?: accent)
        }
        weatherWidget.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 18, focused = weatherWidget.hasFocus())
        networkSpeed.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 14, focused = false)
        nowPlayingPanel.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 16, focused = false)
        dockScroll.background = CleanTVTheme.dockPillDrawable(this)
        listOf(mediaPrevious, mediaPlayPause, mediaNext).forEach { control ->
            control.background = CleanTVTheme.cardDrawable(this, control.hasFocus(), radiusDp = 10)
        }
    }

    private fun applyHomeLayoutOptions() {
        val prefs = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
        val heroVisible = prefs.getBoolean("hero_visible", true)
        heroCard.visibility = if (heroVisible) View.VISIBLE else View.GONE
        val heroSize = prefs.getString("hero_size", "standard") ?: "standard"
        val (widthDp, heightDp) = when (heroSize) {
            "compact" -> 310 to 144
            "large" -> 390 to 184
            else -> 350 to 164
        }
        heroCard.layoutParams = (heroCard.layoutParams as RelativeLayout.LayoutParams).apply {
            width = dp(widthDp)
            height = dp(heightDp)
        }
        heroBanner.layoutParams = (heroBanner.layoutParams as LinearLayout.LayoutParams).apply {
            width = dp(widthDp - 52)
            height = dp(heightDp - 78)
        }
        nowPlayingPanel.layoutParams = (nowPlayingPanel.layoutParams as RelativeLayout.LayoutParams).apply {
            if (heroVisible) {
                removeRule(RelativeLayout.ALIGN_PARENT_TOP)
                addRule(RelativeLayout.BELOW, R.id.hero_card)
                topMargin = dp(10)
            } else {
                removeRule(RelativeLayout.BELOW)
                addRule(RelativeLayout.ALIGN_PARENT_TOP)
                topMargin = dp(42)
            }
        }
        positionDockConsistently()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CleanTVTheme.applyKeepScreenAwake(this)
        setContentView(R.layout.activity_main)
        initializeAppDiscovery(this)
        Thread { AppUpdateManager.clearCachedApks(applicationContext) }.start()

        dock = findViewById(R.id.app_dock)
        dockScroll = findViewById(R.id.dock_scroll)
        clock = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        heroBanner = findViewById(R.id.hero_banner)
        heroLabel = findViewById(R.id.hero_label)
        heroKicker = findViewById(R.id.hero_kicker)
        heroDot = findViewById(R.id.hero_dot)
        heroCard = findViewById(R.id.hero_card)
        CleanTVTheme.attachOutlineClip(heroCard, radiusDp = 22)
        clock.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        clock.letterSpacing = 0.015f
        dateView.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        dateView.letterSpacing = 0.025f
        heroLabel.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        heroLabel.letterSpacing = 0.02f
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
            weatherIcon.text = cached.icon
            weatherTemp.text = cached.temperature
            weatherCondition.text = cached.condition
            weatherHighLow.text = WeatherCache.staleLabel(cached.savedAt)
        }
        weatherWidget.apply {
            isFocusable = true
            isClickable = true
            setOnFocusChangeListener { view, focused ->
                view.background = CleanTVTheme.glassPanelDrawable(this@MainActivity, radiusDp = 18, focused = focused)
                CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.04f, durationMs = 140L)
                view.elevation = if (focused) dp(6).toFloat() else 0f
            }
            isFocusableInTouchMode = true
            CleanTVTheme.wireConfirmAction(this) {
                val now = SystemClock.uptimeMillis()
                if (now - lastLaunchAt >= 450L) {
                    lastLaunchAt = now
                    startActivity(Intent(this@MainActivity, WeatherDetailsActivity::class.java))
                }
            }
        }

        applyThemeSurfaces()
        loadDock(force = true)
        loadWallpaperIfNeeded()
        applyHomeLayoutOptions()
        positionDockConsistently()
        registerWifiRecoveryCallback()
        clockHandler.post(weatherTick)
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
        if (app.packageName == lastLaunchPkg && now - lastLaunchAt < 500) return
        lastLaunchAt = now
        lastLaunchPkg = app.packageName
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
            onChanged = { loadDock(force = true) }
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
        loadWallpaperIfNeeded()
        refreshNowPlaying()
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
                networkSpeed.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 14, focused = false)
            }
            ConnectivityLevel.NO_INTERNET, ConnectivityLevel.OFFLINE -> {
                networkSpeed.setTextColor(CleanTVTheme.statusWarnText)
                networkSpeed.background = CleanTVTheme.glassPanelDrawable(
                    this,
                    radiusDp = 14,
                    focused = false,
                    accentOverride = CleanTVTheme.statusWarnStroke
                )
            }
        }
        lastRxBytes = rx
        lastTxBytes = tx
        lastNetworkSampleAt = now
    }

    private fun formatRate(bytesPerSecond: Long): String = when {
        bytesPerSecond >= 1_000_000L -> String.format(Locale.getDefault(), "%.1f MB/s", bytesPerSecond / 1_000_000.0)
        bytesPerSecond >= 1_000L -> String.format(Locale.getDefault(), "%.0f KB/s", bytesPerSecond / 1_000.0)
        else -> "$bytesPerSecond B/s"
    }

    @Suppress("DEPRECATION")
    private fun htmlToPlainText(html: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString()
        } else {
            Html.fromHtml(html).toString()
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
                    setRequestProperty("User-Agent", "CleanTVLauncher/2.1 (Android TV)")
                }
                val html = connection.inputStream.bufferedReader().use { it.readText() }
                val pageText = htmlToPlainText(html)
                    .replace('\u00A0', ' ')
                    .replace(Regex("\\s+"), " ")

                val temperature = Regex(
                    "Temperature\\s*:\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*°\\s*C",
                    RegexOption.IGNORE_CASE
                ).find(pageText)?.groupValues?.get(1)?.toDouble()?.toInt()
                    ?: Regex(
                        "Current Conditions Observed at:.*?([+-]?\\d+(?:\\.\\d+)?)\\s*°\\s*C",
                        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                    ).find(pageText)?.groupValues?.get(1)?.toDouble()?.toInt()
                    ?: throw IllegalStateException("ECCC current temperature not found in page text")

                val forecastSection = pageText.substringAfter("Detailed Forecast", "")
                val high = Regex("\\bHigh\\s+(\\d+)").find(forecastSection)
                    ?.groupValues?.get(1)?.toInt()
                val low = Regex("\\bLow\\s+(\\d+)").find(forecastSection)
                    ?.groupValues?.get(1)?.toInt()

                val todayCondition = Regex(
                    "Today\\s*\\d+°C(?:\\s*\\(Celsius\\))?\\s*(.*?)(?:Tonight|\\bMon\\b|\\bTue\\b|\\bWed\\b|\\bThu\\b|\\bFri\\b|\\bSat\\b|\\bSun\\b)",
                    RegexOption.IGNORE_CASE
                ).find(forecastSection)?.groupValues?.get(1)
                    ?.trim()?.takeIf { it.isNotBlank() }
                    ?: "Environment Canada"

                val condition = todayCondition
                    .replace(Regex("\\s+"), " ")
                    .take(34)
                val icon = when {
                    condition.contains("thunder", true) -> "⚡"
                    condition.contains("snow", true) || condition.contains("flurr", true) -> "❄"
                    condition.contains("rain", true) || condition.contains("shower", true) -> "☂"
                    condition.contains("fog", true) -> "≋"
                    condition.contains("sun", true) || condition.contains("clear", true) -> "☀"
                    else -> "☁"
                }

                val highLow = if (high != null && low != null) {
                    "H ${high}°   L ${low}°"
                } else {
                    "Brockville forecast"
                }
                val now = System.currentTimeMillis()
                lastWeatherSuccessAt = now
                WeatherCache.save(
                    this,
                    CachedWeather(icon, "${temperature}°C", condition, highLow, now)
                )
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    weatherIcon.text = icon
                    weatherTemp.text = "${temperature}°C"
                    weatherCondition.text = condition
                    weatherHighLow.text = highLow
                }
            } catch (e: Exception) {
                android.util.Log.e("CleanTVWeather", "ECCC weather refresh failed", e)
                val cached = WeatherCache.load(this)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (cached != null) {
                        weatherIcon.text = cached.icon
                        weatherTemp.text = cached.temperature
                        weatherCondition.text = cached.condition
                        weatherHighLow.text = WeatherCache.staleLabel(cached.savedAt)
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
            val params = dockScroll.layoutParams as? RelativeLayout.LayoutParams
                ?: return@post
            params.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            params.addRule(RelativeLayout.ALIGN_PARENT_TOP)
            val dockPosition = when (getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE).getString("dock_position", "standard")) {
                "high" -> 0.72f
                "low" -> 0.87f
                else -> 0.80f
            }
            params.topMargin = (availableHeight * dockPosition - dockScroll.height / 2f)
                .toInt().coerceAtLeast(dp(8))
            params.bottomMargin = 0
            dockScroll.layoutParams = params
        }
    }

    /**
     * (Re)builds the dock only when favourites, installed apps, or accent theme changed.
     */
    private fun loadDock(force: Boolean) {
        val favourites = loadFavouritePackages(this)
        val overrides = getSharedPreferences(CleanTVTheme.PREFS_NAME, MODE_PRIVATE)
            .getString("app_category_overrides", "").orEmpty()
        val stateKey = "${favourites.joinToString(",")}|${CleanTVTheme.accentKey(this)}|${AppDiscoveryManager.currentVersion()}|$overrides"
        if (!force && stateKey == lastDockStateKey && dock.childCount > 0) {
            (currentFocus?.tag as? AppEntry)?.let { updateHero(it) }
            return
        }
        lastDockStateKey = stateKey

        val allApps = loadLaunchableApps(packageManager, packageName)
        val apps = favourites.mapNotNull { pkg ->
            allApps.find { it.packageName == pkg }
        }
        val tileDp = 82
        dock.removeAllViews()
        for (app in apps) {
            dock.addView(makeDockTile(app, tileDp))
        }

        if (apps.isNotEmpty()) {
            dock.addView(View(this).apply {
                setBackgroundColor(CleanTVTheme.dividerColor)
                layoutParams = LinearLayout.LayoutParams(dp(1), dp(46)).apply {
                    marginStart = dp(7)
                    marginEnd = dp(7)
                }
            })
        }

        val utilityApps = mutableListOf<AppEntry>()
        getDrawable(R.drawable.ic_xbox_tile)?.let { xboxIcon ->
            utilityApps.add(
                AppEntry(
                    "Xbox",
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
        getDrawable(R.drawable.ic_control_center)?.let { controlIcon ->
            utilityApps.add(
                AppEntry(
                    "Control Center",
                    "ca.cleantvlauncher.control-center",
                    controlIcon,
                    null,
                    Intent(this, ControlCenterActivity::class.java)
                )
            )
        }
        getDrawable(R.drawable.ic_apps_grid)?.let { drawerIcon ->
            utilityApps.add(
                AppEntry(
                    "All Apps",
                    "ca.cleantvlauncher.drawer",
                    drawerIcon,
                    null,
                    Intent(this, AppDrawerActivity::class.java)
                )
            )
        }
        val settingsIcon: Drawable = getDrawable(R.drawable.ic_settings_tile)
            ?: getDrawable(android.R.drawable.ic_menu_preferences)!!
        utilityApps.add(
            AppEntry(
                "Settings",
                "com.android.tv.settings",
                settingsIcon,
                null,
                Intent(this, CleanTVSettingsActivity::class.java)
            )
        )
        utilityApps.forEach { dock.addView(makeDockTile(it, tileDp)) }

        val dockEntries = apps + utilityApps
        val restorePkg = lastFocusedDockPkg
        val targetTile = (0 until dock.childCount)
            .mapNotNull { dock.getChildAt(it) }
            .firstOrNull { view -> (view.tag as? AppEntry)?.packageName == restorePkg }
            ?: (0 until dock.childCount).map { dock.getChildAt(it) }.firstOrNull { it.isFocusable }

        val initialApp = (targetTile?.tag as? AppEntry) ?: dockEntries.firstOrNull()
        if (initialApp != null) {
            updateHero(initialApp)
        }
        targetTile?.post { targetTile.requestFocus() }
    }

    private fun makeIndicatorDrawable(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(2).toFloat()
        setColor(CleanTVTheme.accentColor(this@MainActivity))
    }

    /** One focusable dock tile with short-press launch and long-press / Menu quick actions. */
    private fun makeDockTile(app: AppEntry, tileWidthDp: Int): View {
        val tile = LayoutInflater.from(this).inflate(R.layout.item_app, dock, false)
        tile.background = CleanTVTheme.cardDrawable(this, focused = false, radiusDp = 14)
        val iconView = tile.findViewById<ImageView>(R.id.app_icon)
        iconView.setImageDrawable(app.icon)
        val iconSize = dp(38)
        iconView.layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
        val labelView = tile.findViewById<TextView>(R.id.app_label)
        labelView.text = app.label
        labelView.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        labelView.textSize = 10f
        labelView.maxLines = 1
        labelView.isSingleLine = true
        labelView.ellipsize = android.text.TextUtils.TruncateAt.END
        val indicator = tile.findViewById<View>(R.id.focus_indicator)
        indicator.background = makeIndicatorDrawable()
        indicator.visibility = View.INVISIBLE

        tile.contentDescription = app.label
        tile.tag = app
        tile.isFocusable = true
        tile.isFocusableInTouchMode = true
        CleanTVTheme.attachOutlineClip(tile, radiusDp = 14)
        val params = LinearLayout.LayoutParams(dp(tileWidthDp), dp(tileWidthDp))
        params.marginStart = dp(4)
        params.marginEnd = dp(4)
        tile.layoutParams = params

        val canQuickMenu = isRealUserApp(app)

        tile.setOnClickListener { launchApp(app) }
        if (canQuickMenu) {
            tile.setOnLongClickListener {
                AppActionsDialog.show(
                    this@MainActivity,
                    app,
                    onLaunch = { launchApp(app) },
                    onChanged = { loadDock(force = true) }
                )
                true
            }
        }
        tile.setOnKeyListener { view, keyCode, event ->
            if (canQuickMenu && CleanTVTheme.isQuickMenuKey(keyCode)) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    AppActionsDialog.show(
                        this@MainActivity,
                        app,
                        onLaunch = { launchApp(app) },
                        onChanged = { loadDock(force = true) }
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
            CleanTVTheme.animateFocusScale(v, hasFocus, focusScale = 1.12f, durationMs = 170L)
            v.elevation = if (hasFocus) dp(6).toFloat() else 0f
            val dynamicAccent = if (hasFocus && canQuickMenu && CleanTVTheme.isDynamicGlowEnabled(this)) {
                CleanTVArtwork.accentForApp(app.packageName, app.banner ?: app.icon, CleanTVTheme.accentColor(this))
            } else null
            v.background = CleanTVTheme.cardDrawable(this, hasFocus, radiusDp = 14, accentOverride = dynamicAccent)
            indicator.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
            if (hasFocus) {
                indicator.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(2).toFloat()
                    setColor(dynamicAccent ?: CleanTVTheme.accentColor(this@MainActivity))
                }
                lastFocusedDockPkg = app.packageName
                updateHero(app)
            }
        }
        return tile
    }

    private fun updateHero(app: AppEntry) {
        val artwork = app.banner ?: app.icon
        heroBanner.setImageDrawable(artwork)
        heroLabel.text = app.label
        val kind = when (app.packageName) {
            "ca.cleantvlauncher.xbox-input",
            "ca.cleantvlauncher.control-center",
            "ca.cleantvlauncher.drawer",
            "com.android.tv.settings" -> "QUICK ACTION"
            else -> AppCategoryClassifier.categoryFor(this, app).name
        }
        heroKicker.text = "NOW SELECTED  ·  $kind"
        if (CleanTVTheme.isDynamicGlowEnabled(this)) {
            val sampled = CleanTVArtwork.accentForApp(app.packageName, artwork, CleanTVTheme.accentColor(this))
            lastHeroAccentColor = sampled
            heroCard.background = CleanTVTheme.glassPanelDrawable(this, radiusDp = 22, focused = false, accentOverride = sampled)
            heroKicker.setTextColor(sampled)
            heroDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(sampled)
            }
            val ambientBitmap = if (isRealUserApp(app)) CleanTVArtwork.heroBackdropBitmap(app.packageName, artwork) else null
            if (ambientBitmap != null) {
                heroAmbientView.alpha = if (wallpaperView.visibility == View.VISIBLE) 0.42f else 0.30f
                heroAmbientView.setImageBitmap(ambientBitmap)
                heroAmbientView.visibility = View.VISIBLE
            } else {
                heroAmbientView.setImageDrawable(null)
                heroAmbientView.visibility = View.GONE
            }
        } else {
            lastHeroAccentColor = null
            val accent = CleanTVTheme.accentColor(this)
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
            // Android 11 Scoped Storage: prefer MediaStore lookup for cleantv-wallpaper.*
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

    @Deprecated("Home screen ignores Back")
    override fun onBackPressed() {
        // Home screen: Back does nothing.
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
