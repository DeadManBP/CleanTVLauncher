package ca.cleantvlauncher

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Built-in OLED/VA-safe clock screensaver modeled on CleanYourTV's ClockDream:
 * zero network calls, subtle ambient glow, and gentle minute-by-minute drift.
 */
class CleanTVDreamService : DreamService() {

    private var controller: AmbientClockScene? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false
        val scene = AmbientClockScene(this)
        controller = scene
        setContentView(scene.rootView)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        controller?.start()
    }

    override fun onDreamingStopped() {
        controller?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        controller?.stop()
        controller = null
        super.onDetachedFromWindow()
    }
}

/** Shared pure-View ambient clock renderer used by both DreamService and AmbientClockActivity. */
internal class AmbientClockScene(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private val timeView: TextView
    private val dateView: TextView
    private val contentCol: LinearLayout
    private val container: FrameLayout
    private var step = 0

    val rootView: View get() = container

    private val offsets = listOf(
        0 to 0,
        -48 to -24,
        42 to -18,
        -36 to 28,
        52 to 20,
        0 to -32
    )

    private val refreshTick = object : Runnable {
        override fun run() {
            updateClockText()
            applyDrift()
            handler.postDelayed(this, 30_000L)
        }
    }

    init {
        val accent = CleanTVTheme.accentColor(context)
        val glow = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                ArtworkColorSampler.withAlpha(accent, 28),
                Color.BLACK,
                Color.BLACK
            )
        )
        container = FrameLayout(context).apply {
            background = glow
        }

        contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(36), dp(24), dp(36), dp(24))
        }

        contentCol.addView(TextView(context).apply {
            text = "CLEAN TV  ·  STANDBY CLOCK"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            letterSpacing = 0.18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(ArtworkColorSampler.withAlpha(accent, 210))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10))
        })

        timeView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 76f)
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            setTextColor(Color.WHITE)
            letterSpacing = 0.02f
            gravity = Gravity.CENTER
        }
        dateView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.argb(190, 206, 214, 226))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }

        contentCol.addView(timeView)
        contentCol.addView(dateView)

        container.addView(
            contentCol,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        updateClockText()
    }

    fun start() {
        stop()
        handler.post(refreshTick)
    }

    fun stop() {
        handler.removeCallbacks(refreshTick)
    }

    private fun updateClockText() {
        val prefs = context.getSharedPreferences(CleanTVTheme.PREFS_NAME, Context.MODE_PRIVATE)
        val timePattern = if (prefs.getString("clock_format", "12h") == "24h") "HH:mm" else "h:mm a"
        val datePattern = when (prefs.getString("date_format", "full")) {
            "short" -> "MMM d, yyyy"
            "weekday" -> "EEE, MMM d"
            else -> "EEEE, MMM d"
        }
        val now = Date()
        timeView.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)
        dateView.text = SimpleDateFormat(datePattern, Locale.getDefault()).format(now)
    }

    private fun applyDrift() {
        val (dx, dy) = offsets[step % offsets.size]
        step++
        contentCol.animate()
            .translationX(dp(dx).toFloat())
            .translationY(dp(dy).toFloat())
            .setDuration(600)
            .start()
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(context, value)
}
