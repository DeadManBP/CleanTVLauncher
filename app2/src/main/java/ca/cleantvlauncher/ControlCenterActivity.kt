package ca.cleantvlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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

/** Right-side translucent quick panel. The launcher remains visible behind it. */
class ControlCenterActivity : Activity() {

    private var networkStatusView: TextView? = null
    private var volumeStatusView: TextView? = null
    private var brightnessStatusView: TextView? = null
    private var audioManager: AudioManager? = null
    private var lastActionAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.58f)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        val scrim = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = true
            setOnClickListener { finish() }
        }
        val side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            clipChildren = false
            clipToPadding = false
            isClickable = true
            setPadding(dp(26), dp(26), dp(26), dp(22))
        }

        side.addView(TextView(this).apply {
            text = "CLEANTV  /  QUICK CONTROLS"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.16f
            setTextColor(CleanTVTheme.accentColor(this@ControlCenterActivity))
        })
        side.addView(TextView(this).apply {
            text = "Control Center"
            textSize = 30f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(CleanTVTheme.textPrimary)
            setPadding(0, dp(3), 0, dp(2))
        })
        side.addView(TextView(this).apply {
            text = "Fast access. No menu diving."
            textSize = 13f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, 0, 0, dp(12))
        })

        networkStatusView = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.statusOkText)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(CleanTVTheme.statusOkBg)
                setStroke(dp(1), CleanTVTheme.statusOkStroke)
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)).apply {
                bottomMargin = dp(8)
            }
        }
        side.addView(networkStatusView)

        audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager
        addSection(side, "AUDIO")
        volumeStatusView = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.textPrimary)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            background = CleanTVTheme.cardDrawable(this@ControlCenterActivity, focused = false, radiusDp = 10)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(8) }
        }
        side.addView(volumeStatusView)

        val volumeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { bottomMargin = dp(8) }
        }
        volumeRow.addView(volumeButton("VOL −") { adjustVolume(-1) }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) })
        volumeRow.addView(volumeButton("MUTE") { toggleMute() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) })
        volumeRow.addView(volumeButton("VOL +") { adjustVolume(1) }, LinearLayout.LayoutParams(0, dp(44), 1f))
        side.addView(volumeRow)

        addSection(side, "DISPLAY")
        brightnessStatusView = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.textSecondary)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            background = CleanTVTheme.cardDrawable(this@ControlCenterActivity, focused = false, radiusDp = 10)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(8) }
        }
        brightnessStatusView?.text = "PANEL BRIGHTNESS  ·  TV PICTURE SETTINGS"
        side.addView(brightnessStatusView)
        side.addView(actionButton("Display Settings", "Open the TV picture and display menu") { openSettings(Settings.ACTION_DISPLAY_SETTINGS) })

        addSection(side, "INPUT")
        val xboxButton = actionButton("Xbox  /  HDMI 1", "Switch directly to the Xbox input") {
            launchXbox()
        }
        side.addView(xboxButton)
        addAvailableTvInputs(side)

        addSection(side, "TV CONTROLS")
        side.addView(actionButton("Wi-Fi & Network", "Manage Wi-Fi network connection") {
            openSettings(Settings.ACTION_WIFI_SETTINGS)
        })
        side.addView(actionButton("Bluetooth", "Pair or manage remotes, soundbars, and headphones") {
            openSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
        })
        side.addView(actionButton("Picture", "Display and picture settings") {
            openSettings(Settings.ACTION_DISPLAY_SETTINGS)
        })
        side.addView(actionButton("Sound", "Audio output and sound settings") {
            openSettings(Settings.ACTION_SOUND_SETTINGS)
        })

        addSection(side, "SYSTEM")
        side.addView(actionButton("Check for CleanTV Updates", "Download and install signed 2.0 updates on TV") {
            launchActivityDebounced(Intent(this, UpdateActivity::class.java))
        })
        side.addView(actionButton("Android TV Settings", "Open the television's system settings") {
            openSettings(Settings.ACTION_SETTINGS)
        })
        side.addView(actionButton("Device Information", "Hardware, Wi-Fi, and CleanTV version details") {
            launchActivityDebounced(Intent(this, SystemInformationActivity::class.java))
        })

        side.addView(TextView(this).apply {
            text = "BACK  /  CLOSE"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.12f
            setTextColor(CleanTVTheme.textMuted)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })

        val scroll = TopFadeScrollView(this).apply {
            isSmoothScrollingEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            background = CleanTVTheme.overlaySheetDrawable(this@ControlCenterActivity, leftCornerDp = 22, alphaPercent = 96)
            elevation = dp(18).toFloat()
            addView(side, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val width = minOf(dp(440), (resources.displayMetrics.widthPixels * 0.44f).toInt())
        scrim.addView(scroll, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END))
        setContentView(scrim)
        CleanTVTheme.applyPanelTransition(this)
        xboxButton.post { xboxButton.requestFocus() }
    }

    override fun onResume() {
        super.onResume()
        refreshNetworkStatus()
        refreshVolumeStatus()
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

    private fun volumeButton(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 13f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(CleanTVTheme.textPrimary)
            isFocusable = true
            isFocusableInTouchMode = true
            background = CleanTVTheme.cardDrawable(this@ControlCenterActivity, focused = false, radiusDp = 10)
            setOnFocusChangeListener { view, focused ->
                view.background = CleanTVTheme.cardDrawable(this@ControlCenterActivity, focused = focused, radiusDp = 10)
                CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.04f, durationMs = 120L)
            }
            CleanTVTheme.wireConfirmAction(this) { action() }
        }

    private fun adjustVolume(direction: Int) {
        val manager = audioManager ?: return
        try {
            if (manager.isVolumeFixed) {
                volumeStatusView?.text = "VOLUME IS CONTROLLED BY THE TV"
                return
            }
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, (current + direction).coerceIn(0, maximum), AudioManager.FLAG_SHOW_UI)
            refreshVolumeStatus()
        } catch (_: SecurityException) {
            volumeStatusView?.text = "USE THE TV REMOTE TO CHANGE VOLUME"
        } catch (_: Exception) {
            volumeStatusView?.text = "VOLUME CONTROL NOT AVAILABLE"
        }
    }

    private fun toggleMute() {
        val manager = audioManager ?: return
        try {
            if (manager.isVolumeFixed) {
                volumeStatusView?.text = "MUTE IS CONTROLLED BY THE TV"
                return
            }
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = if (current > 0) 0 else (maximum / 2).coerceAtLeast(1)
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            refreshVolumeStatus()
        } catch (_: SecurityException) {
            volumeStatusView?.text = "MUTE IS CONTROLLED BY THE TV"
        } catch (_: Exception) {
            volumeStatusView?.text = "MUTE CONTROL NOT AVAILABLE"
        }
    }

    private fun refreshVolumeStatus() {
        val manager = audioManager ?: return
        volumeStatusView?.text = try {
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maximum = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            if (manager.isVolumeFixed) "TV VOLUME  ·  CONTROLLED BY TV REMOTE"
            else "SYSTEM VOLUME  ·  $current / $maximum  (${current * 100 / maximum}%)"
        } catch (_: Exception) {
            "SYSTEM VOLUME  ·  STATUS UNAVAILABLE"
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
                    capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "ETHERNET"
                    capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "MOBILE DATA"
                    else -> "NETWORK"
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

        networkStatusView?.apply {
            text = when {
                hasInternet -> "●  ONLINE  ·  $transport"
                connected -> "●  $transport CONNECTED  ·  NO INTERNET"
                else -> "●  OFFLINE  ·  WI-FI DISCONNECTED"
            }
            setTextColor(if (hasInternet) CleanTVTheme.statusOkText else CleanTVTheme.statusWarnText)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(if (hasInternet) CleanTVTheme.statusOkBg else CleanTVTheme.statusWarnBg)
                setStroke(dp(1), if (hasInternet) CleanTVTheme.statusOkStroke else CleanTVTheme.statusWarnStroke)
            }
        }
    }

    private fun addSection(root: LinearLayout, title: String) {
        root.addView(TextView(this).apply {
            text = title
            textSize = 11f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.16f
            setTextColor(CleanTVTheme.accentColor(this@ControlCenterActivity))
            setPadding(0, dp(10), 0, dp(6))
        })
    }

    private fun actionButton(title: String, description: String, action: () -> Unit): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            background = CleanTVTheme.cardDrawable(this@ControlCenterActivity, focused = false, radiusDp = 11)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = 15f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(CleanTVTheme.textPrimary)
        })
        card.addView(TextView(this).apply {
            text = description
            textSize = 12f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, dp(2), 0, 0)
        })
        card.setOnFocusChangeListener { view, focused ->
            view.background = CleanTVTheme.cardDrawable(this@ControlCenterActivity, focused = focused, radiusDp = 11)
            CleanTVTheme.animateFocusScale(view, focused, focusScale = 1.025f, durationMs = 120L)
            view.elevation = if (focused) dp(6).toFloat() else 0f
        }
        CleanTVTheme.wireConfirmAction(card, action)
        return card
    }

    private fun addAvailableTvInputs(root: LinearLayout) {
        val inputs = try {
            val manager = getSystemService(TV_INPUT_SERVICE) as? TvInputManager
            manager?.tvInputList
                ?.filter { it.isPassthroughInput }
                ?.distinctBy { it.id }
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        if (inputs.isEmpty()) return

        addSection(root, "AVAILABLE TV INPUTS")
        inputs.forEachIndexed { index, input ->
            val label = try {
                input.loadLabel(this)?.toString()?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            } ?: "TV Input ${index + 1}"

            if (label.contains("HDMI 1", ignoreCase = true) ||
                label.contains("Xbox", ignoreCase = true)
            ) return@forEachIndexed

            root.addView(actionButton(label, "Switch to this TV input") {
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
