package ca.cleantvlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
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

/**
 * Compact bottom-right frosted quick-menu card matching tvOS minimalism
 * and the mockup control menu (wallpaper, inputs, display, sound, network, updates, sleep).
 */
class ControlCenterActivity : Activity() {

    private var networkBadgeView: TextView? = null
    private var volumeBadgeView: TextView? = null
    private var audioManager: AudioManager? = null
    private var lastActionAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.36f)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        val scrim = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = true
            setOnClickListener { finish() }
        }

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            isClickable = true
            setPadding(dp(12), dp(12), dp(12), dp(10))
        }

        audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager

        val firstItem = menuRow(R.drawable.ic_cc_wallpaper, "Change Wallpaper") {
            launchActivityDebounced(Intent(this, WallpaperBrowserActivity::class.java))
        }
        list.addView(firstItem)

        list.addView(menuRow(R.drawable.ic_nav_livetv, "Xbox  ·  HDMI 1") {
            launchXbox()
        })
        addExtraTvInputs(list)

        list.addView(menuRow(R.drawable.ic_cc_picture, "Picture Settings") {
            openSettings(Settings.ACTION_DISPLAY_SETTINGS)
        })

        val (soundRow, soundPill) = menuRowWithBadge(R.drawable.ic_cc_sound, "Sound Settings", "--") {
            openSettings(Settings.ACTION_SOUND_SETTINGS)
        }
        volumeBadgeView = soundPill
        list.addView(soundRow)

        val volumeStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(34)
            ).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
                bottomMargin = dp(6)
            }
        }
        volumeStrip.addView(volumeBtn("VOL −") { adjustVolume(-1) }, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(5) })
        volumeStrip.addView(volumeBtn("MUTE") { toggleMute() }, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(5) })
        volumeStrip.addView(volumeBtn("VOL +") { adjustVolume(1) }, LinearLayout.LayoutParams(0, -1, 1f))
        list.addView(volumeStrip)

        val (netRow, netPill) = menuRowWithBadge(R.drawable.ic_cc_network, "Network Info", "CHECK") {
            openSettings(Settings.ACTION_WIFI_SETTINGS)
        }
        networkBadgeView = netPill
        list.addView(netRow)

        list.addView(menuRow(R.drawable.ic_settings_tile, "CleanTV Settings") {
            launchActivityDebounced(Intent(this, CleanTVSettingsActivity::class.java))
        })

        val (updateRow, _) = menuRowWithBadge(
            R.drawable.ic_nav_apps,
            "Updates",
            "B${CleanTVTheme.installedVersionCode(this)}"
        ) {
            launchActivityDebounced(Intent(this, UpdateActivity::class.java))
        }
        list.addView(updateRow)

        list.addView(menuRow(R.drawable.ic_cc_power, "Power & Sleep") {
            try {
                startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
            } catch (_: Exception) {
                openSettings(Settings.ACTION_SETTINGS)
            }
        })

        list.addView(TextView(this).apply {
            text = "Press Back to Close"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.rgb(142, 152, 170))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(2))
        })

        val scroll = TopFadeScrollView(this, Color.rgb(14, 16, 22)).apply {
            isSmoothScrollingEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            background = CleanTVTheme.floatingControlSheetDrawable(this@ControlCenterActivity)
            elevation = dp(18).toFloat()
            addView(
                list,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val width = minOf(dp(298), (resources.displayMetrics.widthPixels * 0.34f).toInt())
        val maxHeight = (resources.displayMetrics.heightPixels * 0.84f).toInt()
        val sheetParams = FrameLayout.LayoutParams(
            width,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END
        ).apply {
            marginEnd = dp(28)
            bottomMargin = dp(22)
        }
        scroll.post {
            if (scroll.height > maxHeight) {
                scroll.layoutParams = (scroll.layoutParams as FrameLayout.LayoutParams).apply {
                    height = maxHeight
                }
            }
        }
        scrim.addView(scroll, sheetParams)
        setContentView(scrim)
        CleanTVTheme.applyPanelTransition(this)
        firstItem.post { firstItem.requestFocus() }
    }

    override fun onResume() {
        super.onResume()
        refreshNetworkStatus()
        refreshVolumeStatus()
    }

    private fun menuRow(iconRes: Int, title: String, action: () -> Unit): LinearLayout =
        menuRowWithBadge(iconRes, title, null, action).first

    private fun menuRowWithBadge(
        iconRes: Int,
        title: String,
        initialBadge: String?,
        action: () -> Unit
    ): Pair<LinearLayout, TextView?> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = CleanTVTheme.sideNavItemDrawable(this@ControlCenterActivity, focused = false, active = false)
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
        row.addView(TextView(this).apply {
            text = title
            textSize = 13f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(CleanTVTheme.textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        var badgeView: TextView? = null
        if (initialBadge != null) {
            badgeView = TextView(this).apply {
                text = initialBadge
                textSize = 10f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(CleanTVTheme.textSecondary)
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = CleanTVTheme.badgeDrawable(this@ControlCenterActivity, active = false, radiusDp = 7)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(8) }
            }
            row.addView(badgeView)
        }

        row.setOnFocusChangeListener { view, focused ->
            view.background = CleanTVTheme.sideNavItemDrawable(
                this@ControlCenterActivity,
                focused = focused,
                active = false
            )
            CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.03f, durationMs = 110L)
        }
        CleanTVTheme.wireConfirmAction(row, action)
        return row to badgeView
    }

    private fun volumeBtn(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 10f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(218, 226, 238))
            isFocusable = true
            isFocusableInTouchMode = true
            background = CleanTVTheme.cardDrawable(this@ControlCenterActivity, focused = false, radiusDp = 8)
            setOnFocusChangeListener { view, focused ->
                view.background = CleanTVTheme.cardDrawable(this@ControlCenterActivity, focused = focused, radiusDp = 8)
                CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.04f, durationMs = 100L)
            }
            CleanTVTheme.wireConfirmAction(this, action)
        }

    private fun adjustVolume(direction: Int) {
        val manager = audioManager ?: return
        try {
            if (manager.isVolumeFixed) {
                volumeBadgeView?.text = "TV REMOTE"
                return
            }
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, (current + direction).coerceIn(0, maximum), AudioManager.FLAG_SHOW_UI)
            refreshVolumeStatus()
        } catch (_: Exception) {
            volumeBadgeView?.text = "TV REMOTE"
        }
    }

    private fun toggleMute() {
        val manager = audioManager ?: return
        try {
            if (manager.isVolumeFixed) {
                volumeBadgeView?.text = "TV REMOTE"
                return
            }
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = if (current > 0) 0 else (maximum / 2).coerceAtLeast(1)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            refreshVolumeStatus()
        } catch (_: Exception) {
            volumeBadgeView?.text = "TV REMOTE"
        }
    }

    private fun refreshVolumeStatus() {
        val manager = audioManager ?: return
        volumeBadgeView?.text = try {
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            if (manager.isVolumeFixed) "TV" else "${current * 100 / maximum}%"
        } catch (_: Exception) {
            "--"
        }
    }

    private fun refreshNetworkStatus() {
        val manager = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
        val (connected, hasInternet, transport) = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = manager?.activeNetwork
                val capabilities = network?.let { manager.getNetworkCapabilities(it) }
                val isConnected = capabilities != null
                val validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val kind = when {
                    capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "WI-FI"
                    capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "LAN"
                    else -> "NET"
                }
                Triple(isConnected, validated, kind)
            } else {
                @Suppress("DEPRECATION")
                val active = manager?.activeNetworkInfo?.isConnected == true
                Triple(active, active, "WI-FI")
            }
        } catch (_: Exception) {
            Triple(false, false, "WI-FI")
        }

        networkBadgeView?.apply {
            text = when {
                hasInternet -> "● $transport"
                connected -> "NO NET"
                else -> "OFFLINE"
            }
            setTextColor(if (hasInternet) CleanTVTheme.statusOkText else CleanTVTheme.statusWarnText)
            background = GradientDrawable().apply {
                cornerRadius = dp(7).toFloat()
                setColor(if (hasInternet) CleanTVTheme.statusOkBg else CleanTVTheme.statusWarnBg)
                setStroke(dp(1), if (hasInternet) CleanTVTheme.statusOkStroke else CleanTVTheme.statusWarnStroke)
            }
        }
    }

    private fun addExtraTvInputs(root: LinearLayout) {
        val inputs = try {
            val manager = getSystemService(TV_INPUT_SERVICE) as? TvInputManager
            manager?.tvInputList
                ?.filter { it.isPassthroughInput }
                ?.distinctBy { it.id }
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        inputs.forEachIndexed { index, input ->
            val label = try {
                input.loadLabel(this)?.toString()?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            } ?: "TV Input ${index + 1}"
            if (label.contains("HDMI 1", ignoreCase = true) ||
                label.contains("Xbox", ignoreCase = true)
            ) return@forEachIndexed
            root.addView(menuRow(R.drawable.ic_nav_livetv, label) {
                launchPassthroughUri(
                    TvContract.buildChannelUriForPassthroughInput(input.id),
                    input.serviceInfo?.packageName
                )
            })
        }
    }

    private fun launchXbox() {
        launchPassthroughUri(
            android.net.Uri.parse(
                "content://android.media.tv/passthrough/com.mediatek.tvinput%2F.hdmi.HDMIInputService%2FHW1"
            ),
            null
        )
    }

    private fun launchPassthroughUri(uri: android.net.Uri, inputServicePkg: String?) {
        try {
            val baseIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val candidates = packageManager.queryIntentActivities(baseIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .distinct()
            val preferred = LiveTvInputRouter.selectPreferredPackage(candidates, inputServicePkg)
            if (preferred != null) {
                baseIntent.setPackage(preferred)
            }
            launchActivityDebounced(baseIntent)
            finish()
        } catch (_: Exception) {
            openSettings(Settings.ACTION_SETTINGS)
        }
    }

    private fun launchActivityDebounced(intent: Intent) {
        val now = SystemClock.uptimeMillis()
        if (now - lastActionAt < 450L) return
        lastActionAt = now
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // Keep overlay alive if target activity cannot start.
        }
    }

    private fun openSettings(action: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastActionAt < 450L) return
        lastActionAt = now
        try {
            startActivity(Intent(action))
        } catch (_: Exception) {
            if (action != Settings.ACTION_SETTINGS) {
                try {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                } catch (_: Exception) {
                    // Ignore missing settings activity.
                }
            }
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

    @Deprecated("Back closes the overlay")
    override fun onBackPressed() {
        finish()
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
