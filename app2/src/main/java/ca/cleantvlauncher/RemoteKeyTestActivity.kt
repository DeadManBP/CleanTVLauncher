package ca.cleantvlauncher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Live remote diagnostics inspired by CleanYourTV's TV Inspector:
 * captures physical remote presses before focus navigation consumes them,
 * displays exact Android keyCode, scanCode, source device, and DOWN -> UP
 * press duration so IR/Bluetooth misses or lag are immediately visible.
 */
class RemoteKeyTestActivity : Activity() {

    private lateinit var headlineKey: TextView
    private lateinit var detailMeta: TextView
    private lateinit var latencyLine: TextView
    private lateinit var historyContainer: LinearLayout
    private lateinit var statusHint: TextView

    private val history = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private var lastDownKeyCode = -1
    private var lastDownAt = 0L
    private var lastBackAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), dp(26), dp(40), dp(24))
            setBackgroundResource(R.drawable.wallpaper_gradient)
        }

        root.addView(TextView(this).apply {
            text = "CLEANTV  /  DIAGNOSTICS"
            textSize = 11f
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.accentColor(this@RemoteKeyTestActivity))
        })
        root.addView(TextView(this).apply {
            text = "Remote Key Tester"
            textSize = 32f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(2), 0, dp(4))
        })
        statusHint = TextView(this).apply {
            text = "Press any button on your remote to inspect it live. Press Back twice quickly to exit."
            textSize = 13f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, 0, 0, dp(16))
        }
        root.addView(statusHint)

        val currentCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            background = CleanTVTheme.cardDrawable(this@RemoteKeyTestActivity, focused = true, radiusDp = 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        headlineKey = TextView(this).apply {
            text = "Waiting for remote button press…"
            textSize = 24f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        detailMeta = TextView(this).apply {
            text = "Device, keyCode, scanCode, and input source will appear here."
            textSize = 13f
            setTextColor(CleanTVTheme.textSecondary)
            setPadding(0, dp(4), 0, dp(2))
        }
        latencyLine = TextView(this).apply {
            text = "Press timing: —"
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(CleanTVTheme.accentColor(this@RemoteKeyTestActivity))
            setPadding(0, dp(4), 0, 0)
        }
        currentCard.addView(headlineKey)
        currentCard.addView(detailMeta)
        currentCard.addView(latencyLine)
        root.addView(currentCard)

        root.addView(TextView(this).apply {
            text = "RECENT KEY EVENTS (NEWEST FIRST)"
            textSize = 11f
            letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(CleanTVTheme.textMuted)
            setPadding(0, dp(2), 0, dp(8))
        })

        historyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(CleanTVTheme.cardSurface)
                setStroke(dp(1), CleanTVTheme.cardBorder)
            }
        }
        root.addView(
            historyContainer,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(TextView(this).apply {
            text = "BACK × 2  OR  ESC  •  EXIT"
            textSize = 11f
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(CleanTVTheme.textMuted)
            setPadding(0, dp(14), 0, 0)
        })

        setContentView(root)
        renderHistoryPlaceholder()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val actionLabel = when (event.action) {
            KeyEvent.ACTION_DOWN -> "DOWN"
            KeyEvent.ACTION_UP -> "UP"
            else -> "MULTIPLE"
        }
        val keyName = KeyEvent.keyCodeToString(code)
        val device = event.device
        val deviceName = device?.name?.takeIf { it.isNotBlank() } ?: "System / Virtual"
        val deviceKind = when {
            device == null || device.isVirtual -> "Virtual"
            (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD -> "Gamepad"
            (event.source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD -> "TV Remote / D-pad"
            (event.source and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD -> "Keyboard / IR"
            else -> "Hardware"
        }

        val timingText = when {
            event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 -> {
                lastDownKeyCode = code
                lastDownAt = event.eventTime
                "Pressed (repeat 0) — waiting for UP"
            }
            event.action == KeyEvent.ACTION_DOWN -> {
                "Held repeat #${event.repeatCount}"
            }
            event.action == KeyEvent.ACTION_UP && code == lastDownKeyCode && lastDownAt > 0L -> {
                val ms = (event.eventTime - lastDownAt).coerceAtLeast(0L)
                lastDownAt = 0L
                "Released in ${ms} ms"
            }
            else -> "Released"
        }

        headlineKey.text = "$keyName  [$actionLabel]"
        detailMeta.text = "keyCode=$code   scanCode=${event.scanCode}   device=\"$deviceName\" ($deviceKind)"
        latencyLine.text = timingText

        val row = String.format(
            Locale.US,
            "%s  %-4s  %-22s  code=%-3d scan=%-3d rep=%d  %s",
            timeFormat.format(Date()),
            actionLabel,
            keyName.removePrefix("KEYCODE_"),
            code,
            event.scanCode,
            event.repeatCount,
            deviceName
        )
        history.addFirst(row)
        while (history.size > 10) {
            history.removeLast()
        }
        renderHistory()

        if (code == KeyEvent.KEYCODE_ESCAPE && event.action == KeyEvent.ACTION_DOWN) {
            finish()
            return true
        }
        if (code == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val now = SystemClock.uptimeMillis()
            if (now - lastBackAt <= 1500L) {
                finish()
                return true
            }
            lastBackAt = now
            statusHint.text = "Recorded KEYCODE_BACK — press Back once more within 1.5s to close."
            statusHint.setTextColor(CleanTVTheme.statusWarnText)
            return true
        }
        if (code == KeyEvent.KEYCODE_VOLUME_UP ||
            code == KeyEvent.KEYCODE_VOLUME_DOWN ||
            code == KeyEvent.KEYCODE_VOLUME_MUTE ||
            code == KeyEvent.KEYCODE_HOME
        ) {
            return super.dispatchKeyEvent(event)
        }
        return true
    }

    private fun renderHistoryPlaceholder() {
        historyContainer.removeAllViews()
        historyContainer.addView(TextView(this).apply {
            text = "No key events captured yet. Try OK, D-pad arrows, Menu, Info, or Back."
            textSize = 13f
            setTextColor(CleanTVTheme.textMuted)
        })
    }

    private fun renderHistory() {
        historyContainer.removeAllViews()
        history.forEachIndexed { idx, line ->
            historyContainer.addView(TextView(this).apply {
                text = line
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(if (idx == 0) Color.WHITE else CleanTVTheme.textSecondary)
                setPadding(0, dp(2), 0, dp(2))
            })
        }
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
