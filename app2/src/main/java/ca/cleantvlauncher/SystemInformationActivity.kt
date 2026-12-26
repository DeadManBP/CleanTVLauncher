package ca.cleantvlauncher

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.graphics.Color
import android.graphics.Point
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.view.Gravity
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.net.Inet4Address
import java.util.Locale

/** Read-only hardware, Android, display, storage and CleanTV diagnostics. */
class SystemInformationActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(38), dp(26), dp(38), dp(26))
            setBackgroundResource(R.drawable.wallpaper_gradient)
        }
        root.addView(TextView(this).apply {
            text = "CLEANTV  /  SYSTEM"
            textSize = 11f
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.accentColor(this@SystemInformationActivity))
        })
        root.addView(TextView(this).apply {
            text = "System Information"
            textSize = 32f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(2), 0, dp(3))
        })
        root.addView(TextView(this).apply {
            text = "DEVICE DIAGNOSTICS  •  HARDWARE & REMOTE"
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(CleanTVTheme.textMuted)
            setPadding(0, 0, 0, dp(15))
        })

        section(root, "REMOTE DIAGNOSTICS")
        root.addView(makeActionRow(
            title = "Test Physical Remote Buttons",
            subtitle = "Inspect live keyCodes, scanCodes, input devices & press timing"
        ) {
            startActivity(android.content.Intent(this, RemoteKeyTestActivity::class.java))
        })

        val metrics = resources.displayMetrics
        val (displayW, displayH) = readDisplaySize()
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memory)
        val storage = StatFs(filesDir.absolutePath)
        val totalStorage = storage.totalBytes
        val freeStorage = storage.availableBytes
        val ipAddress = readIpAddress()
        val wifiDiagnostics = readWifiDiagnostics()

        section(root, "DEVICE")
        info(root, "Manufacturer", Build.MANUFACTURER)
        info(root, "Brand", Build.BRAND)
        info(root, "Model", Build.MODEL)
        info(root, "Device", Build.DEVICE)
        info(root, "Processor ABI", Build.SUPPORTED_ABIS.firstOrNull() ?: "Unavailable")

        section(root, "ANDROID")
        info(root, "Android version", Build.VERSION.RELEASE ?: "Unknown")
        info(root, "API level", Build.VERSION.SDK_INT.toString())
        info(
            root,
            "Security patch",
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH
            else "Not provided by this Android version"
        )
        info(root, "Build number", Build.DISPLAY ?: "Unavailable")

        section(root, "DISPLAY")
        info(root, "Resolution", "$displayW × $displayH")
        info(root, "Density", "${metrics.densityDpi} dpi")
        info(root, "Density scale", String.format(Locale.US, "%.2fx", metrics.density))

        section(root, "MEMORY")
        info(root, "Total RAM", formatBytes(memory.totalMem))
        info(root, "Available RAM", formatBytes(memory.availMem))
        info(root, "Low memory state", if (memory.lowMemory) "Low" else "Normal")

        section(root, "INTERNAL STORAGE")
        info(root, "Total", formatBytes(totalStorage))
        info(root, "Available", formatBytes(freeStorage))
        info(root, "Used", formatBytes((totalStorage - freeStorage).coerceAtLeast(0)))

        section(root, "WI-FI & NETWORK")
        info(root, "IP address", ipAddress)
        info(root, "Wi-Fi link speed", wifiDiagnostics.first)
        info(root, "Wi-Fi signal", wifiDiagnostics.second)

        section(root, "CLEANTV")
        info(root, "App version", "${CleanTVTheme.installedVersionName(this)} (Build ${CleanTVTheme.installedVersionCode(this)})")
        info(root, "Package", packageName)
        info(root, "Build type", if (packageName.endsWith(".dev")) "Development" else "Release")

        root.addView(TextView(this).apply {
            text = "BACK  /  RETURN TO CONTROL CENTER"
            gravity = Gravity.CENTER
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.12f
            setTextColor(CleanTVTheme.textMuted)
            setPadding(0, dp(18), 0, dp(4))
        })

        val scroll = TopFadeScrollView(this, Color.rgb(11, 14, 20)).apply {
            addView(root)
        }
        setContentView(scroll)
        root.post {
            (0 until root.childCount).map { root.getChildAt(it) }.firstOrNull { it.isFocusable }?.requestFocus()
        }
    }

    private fun makeActionRow(title: String, subtitle: String, action: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = CleanTVTheme.cardDrawable(this@SystemInformationActivity, focused = false, radiusDp = 11, selected = true)
            setOnFocusChangeListener { view, hasFocus ->
                view.background = CleanTVTheme.cardDrawable(
                    this@SystemInformationActivity,
                    focused = hasFocus,
                    radiusDp = 11,
                    selected = true
                )
                CleanTVTheme.animateFocusScale(view, hasFocus, focusScale = 1.015f)
            }
            CleanTVTheme.wireConfirmAction(this, action)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 15f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        row.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, dp(2), 0, 0)
        })
        return row
    }

    private fun readDisplaySize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            return bounds.width() to bounds.height()
        }
        @Suppress("DEPRECATION")
        val display = windowManager.defaultDisplay
        val size = Point()
        @Suppress("DEPRECATION")
        display.getRealSize(size)
        return size.x to size.y
    }

    private fun readIpAddress(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val linkProps = cm?.getLinkProperties(cm.activeNetwork)
                val v4 = linkProps?.linkAddresses
                    ?.map { it.address }
                    ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                if (v4 != null) return v4.hostAddress ?: "Unavailable"
            } catch (_: Exception) {
                // Fall back to Wi-Fi info on restricted devices.
            }
        }
        return try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ip = wifi.connectionInfo.ipAddress
            if (ip == 0) "Unavailable" else String.format(
                Locale.US, "%d.%d.%d.%d",
                ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff
            )
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    private fun readWifiDiagnostics(): Pair<String, String> = try {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val info = wifi?.connectionInfo
        if (info == null || info.networkId == -1 && info.linkSpeed <= 0) {
            "Disconnected" to "Unavailable"
        } else {
            val speedText = if (info.linkSpeed > 0) "${info.linkSpeed} Mbps" else "Unavailable"
            val rssi = info.rssi
            val signalQuality = when {
                rssi >= -55 -> "Excellent ($rssi dBm)"
                rssi >= -67 -> "Good ($rssi dBm)"
                rssi >= -78 -> "Fair ($rssi dBm)"
                rssi > -120 -> "Weak ($rssi dBm)"
                else -> "Unavailable"
            }
            speedText to signalQuality
        }
    } catch (_: Exception) {
        "Unavailable" to "Unavailable"
    }

    private fun section(root: LinearLayout, title: String) {
        root.addView(TextView(this).apply {
            text = title
            textSize = 11f
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(CleanTVTheme.accentColor(this@SystemInformationActivity))
            setPadding(0, dp(14), 0, dp(7))
        })
    }

    private fun info(root: LinearLayout, label: String, value: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(16), dp(11), dp(16), dp(11))
            background = CleanTVTheme.cardDrawable(this@SystemInformationActivity, focused = false, radiusDp = 11)
            setOnFocusChangeListener { view, hasFocus ->
                view.background = CleanTVTheme.cardDrawable(this@SystemInformationActivity, focused = hasFocus, radiusDp = 11)
                view.animate().scaleX(if (hasFocus) 1.015f else 1f)
                    .scaleY(if (hasFocus) 1.015f else 1f)
                    .setDuration(110)
                    .start()
            }
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(CleanTVTheme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = value
            textSize = 14f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        root.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
    }

    private fun formatBytes(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f MB", mb)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Back closes diagnostics")
    override fun onBackPressed() { finish() }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
