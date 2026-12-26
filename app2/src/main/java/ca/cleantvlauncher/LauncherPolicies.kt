package ca.cleantvlauncher

import android.content.ComponentCallbacks2
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Memory trim helper modeled on CleanYourTV: release heavy background artwork
 * caches only while Home is off-screen so returning to Home remains instant
 * during brief transitions, while background streaming apps reclaim RAM.
 */
object MemoryTrimPolicy {
    fun shouldRelease(level: Int, homeVisible: Boolean): Boolean {
        if (homeVisible) return false
        return level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
    }
}

object KeepAwakePolicy {
    const val PREF_KEY = "keep_screen_awake"

    fun isEnabled(prefs: android.content.SharedPreferences): Boolean =
        prefs.getBoolean(PREF_KEY, false)

    fun setEnabled(prefs: android.content.SharedPreferences, enabled: Boolean) {
        prefs.edit().putBoolean(PREF_KEY, enabled).apply()
    }
}

enum class ConnectivityLevel {
    ONLINE,
    NO_INTERNET,
    OFFLINE
}

data class NetworkPillPresentation(
    val level: ConnectivityLevel,
    val label: String
)

/** Formats an at-a-glance Wi-Fi/Ethernet status + rate string for the Home network pill. */
object NetworkPillState {
    fun format(
        connected: Boolean,
        validated: Boolean,
        transportName: String,
        rxBytesPerSec: Long?,
        txBytesPerSec: Long?
    ): NetworkPillPresentation {
        val level = when {
            !connected -> ConnectivityLevel.OFFLINE
            !validated -> ConnectivityLevel.NO_INTERNET
            else -> ConnectivityLevel.ONLINE
        }
        if (level == ConnectivityLevel.OFFLINE) {
            return NetworkPillPresentation(level, "●  $transportName OFFLINE")
        }
        val speedText = if (rxBytesPerSec != null && txBytesPerSec != null) {
            "↓ ${formatRate(rxBytesPerSec)}   ↑ ${formatRate(txBytesPerSec)}"
        } else {
            "$transportName CONNECTED"
        }
        val text = if (level == ConnectivityLevel.NO_INTERNET) {
            "●  NO INTERNET  ·  $speedText"
        } else {
            "●  $speedText"
        }
        return NetworkPillPresentation(level, text)
    }

    fun formatRate(bytesPerSecond: Long): String = when {
        bytesPerSecond >= 1_000_000L ->
            String.format(Locale.US, "%.1f MB/s", bytesPerSecond / 1_000_000.0)
        bytesPerSecond >= 1_000L ->
            String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1_000.0)
        else -> "${bytesPerSecond.coerceAtLeast(0L)} B/s"
    }
}

/** Picks the preferred TV app package to handle passthrough HDMI URIs without a chooser dialog. */
object LiveTvInputRouter {
    private val preferredPackages = listOf(
        "org.droidtv.playtv",
        "com.google.android.tv",
        "com.android.tv",
        "com.mediatek.wwtv.tvcenter"
    )

    fun selectPreferredPackage(
        resolvingPackages: List<String>,
        inputServicePackage: String?
    ): String? {
        if (resolvingPackages.isEmpty()) return null
        if (!inputServicePackage.isNullOrBlank() && inputServicePackage in resolvingPackages) {
            return inputServicePackage
        }
        for (preferred in preferredPackages) {
            if (preferred in resolvingPackages) return preferred
        }
        return resolvingPackages.first()
    }
}

/**
 * Pure-JVM RGB/HSV artwork sampler so ambient tinting and card backdrop colours can be
 * tested without Android graphics stubs.
 */
object ArtworkColorSampler {

    fun sampleAccentColor(argbPixels: IntArray, fallbackArgb: Int): Int {
        if (argbPixels.isEmpty()) return fallbackArgb
        var best = fallbackArgb
        var bestScore = -1f
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var visibleCount = 0

        for (px in argbPixels) {
            val alpha = (px ushr 24) and 0xFF
            if (alpha < 48) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            sumR += r
            sumG += g
            sumB += b
            visibleCount++

            val (h, s, v) = rgbToHsv(r, g, b)
            val score = s * (0.4f + 0.6f * v)
            if (v > 0.14f && score > bestScore) {
                bestScore = score
                best = hsvToRgb(h, (s * 1.12f).coerceAtMost(1f), max(0.55f, v))
            }
        }

        if (visibleCount == 0) return fallbackArgb
        if (bestScore < 0.22f) {
            val avgR = (sumR / visibleCount).toInt().coerceIn(0, 255)
            val avgG = (sumG / visibleCount).toInt().coerceIn(0, 255)
            val avgB = (sumB / visibleCount).toInt().coerceIn(0, 255)
            val (h, s, v) = rgbToHsv(avgR, avgG, avgB)
            return hsvToRgb(h, s, max(0.52f, v))
        }
        return best
    }

    /** Produces top and bottom dark-tinted card colours derived from an app's dominant colour. */
    fun darkCardGradientFromAccent(accentArgb: Int): Pair<Int, Int> {
        val r = (accentArgb ushr 16) and 0xFF
        val g = (accentArgb ushr 8) and 0xFF
        val b = accentArgb and 0xFF
        val top = argb(
            235,
            (22 + r * 0.18f).roundToInt().coerceIn(18, 86),
            (26 + g * 0.18f).roundToInt().coerceIn(22, 86),
            (35 + b * 0.18f).roundToInt().coerceIn(28, 96)
        )
        val bottom = argb(
            240,
            (15 + r * 0.09f).roundToInt().coerceIn(12, 48),
            (18 + g * 0.09f).roundToInt().coerceIn(14, 48),
            (25 + b * 0.09f).roundToInt().coerceIn(18, 56)
        )
        return top to bottom
    }

    fun withAlpha(rgbColor: Int, alpha: Int): Int =
        ((alpha.coerceIn(0, 255)) shl 24) or (rgbColor and 0x00FFFFFF)

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun rgbToHsv(r: Int, g: Int, b: Int): FloatArray {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val cmax = max(rf, max(gf, bf))
        val cmin = min(rf, min(gf, bf))
        val delta = cmax - cmin

        val h = when {
            delta < 1e-5f -> 0f
            cmax == rf -> 60f * (((gf - bf) / delta) % 6f)
            cmax == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val s = if (cmax <= 1e-5f) 0f else delta / cmax
        return floatArrayOf(h, s, cmax)
    }

    private fun hsvToRgb(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (rp, gp, bp) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((rp + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((gp + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((bp + m) * 255f).roundToInt().coerceIn(0, 255)
        return argb(255, r, g, b)
    }
}
