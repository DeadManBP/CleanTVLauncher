package ca.cleantvlauncher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.Html
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Right-side ECCC weather detail overlay. */
class WeatherDetailsActivity : Activity() {
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var refreshCard: LinearLayout
    private val loading = AtomicBoolean(false)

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
            clipChildren = false
            clipToPadding = false
            isClickable = true
            setPadding(dp(26), dp(26), dp(26), dp(22))
            background = CleanTVTheme.overlaySheetDrawable(this@WeatherDetailsActivity, leftCornerDp = 22, alphaPercent = 96)
            elevation = dp(18).toFloat()
        }
        side.addView(label("CLEANTV  /  WEATHER", CleanTVTheme.accentColor(this), 11f, true).apply {
            letterSpacing = 0.16f
        })
        side.addView(label("Brockville", CleanTVTheme.textPrimary, 30f, true).apply {
            setPadding(0, dp(3), 0, dp(2))
        })
        side.addView(label("ENVIRONMENT AND CLIMATE CHANGE CANADA", CleanTVTheme.textMuted, 10f, true).apply {
            letterSpacing = 0.10f
        })
        status = label("Loading latest conditions…", CleanTVTheme.textSecondary, 12f, false)
        status.setPadding(0, dp(10), 0, dp(10))
        side.addView(status)

        refreshCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = CleanTVTheme.cardDrawable(this@WeatherDetailsActivity, focused = false, radiusDp = 10)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            setOnFocusChangeListener { view, hasFocus ->
                view.background = CleanTVTheme.cardDrawable(this@WeatherDetailsActivity, focused = hasFocus, radiusDp = 10)
                view.animate().scaleX(if (hasFocus) 1.02f else 1f)
                    .scaleY(if (hasFocus) 1.02f else 1f)
                    .setDuration(110)
                    .start()
            }
            setOnClickListener { loadWeatherDetails() }
            setOnKeyListener { _, keyCode, event ->
                if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) &&
                    event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
                ) {
                    loadWeatherDetails()
                    true
                } else false
            }
        }
        refreshCard.addView(label("Refresh forecast", Color.WHITE, 14f, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        refreshCard.addView(label("ECCC LIVE", CleanTVTheme.accentColor(this), 11f, true).apply {
            letterSpacing = 0.08f
        })
        side.addView(refreshCard)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            isVerticalScrollBarEnabled = false
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        scroll.addView(content)
        side.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        side.addView(label("BACK  /  CLOSE", CleanTVTheme.textMuted, 11f, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.12f
            setPadding(0, dp(14), 0, 0)
        })
        val width = minOf(dp(560), (resources.displayMetrics.widthPixels * 0.44f).toInt())
        scrim.addView(side, FrameLayout.LayoutParams(width, -1, Gravity.END))
        setContentView(scrim)
        refreshCard.post { refreshCard.requestFocus() }
        loadWeatherDetails()
    }

    @Suppress("DEPRECATION")
    private fun htmlToText(html: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString()
        } else {
            Html.fromHtml(html).toString()
        }

    private fun loadWeatherDetails() {
        if (!loading.compareAndSet(false, true)) return
        status.text = "Refreshing latest conditions…"
        Thread {
            try {
                val page = fetchText("https://weather.gc.ca/en/location/index.html?coords=44.597,-75.686")
                val hourlyHtml = fetchRaw("https://weather.gc.ca/en/forecast/hourly/index.html?coords=44.597,-75.686")
                val current = Regex("Temperature\\s*:\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*°\\s*C", RegexOption.IGNORE_CASE)
                    .find(page)?.groupValues?.get(1) ?: "--"
                val humidity = Regex("Humidity\\s*:\\s*(\\d+)%", RegexOption.IGNORE_CASE).find(page)?.groupValues?.get(1) ?: "--"
                val dew = Regex("Dew point:\\s*([+-]?\\d+(?:\\.\\d+)?)°", RegexOption.IGNORE_CASE).find(page)?.groupValues?.get(1) ?: "--"
                val wind = Regex("Wind:\\s*([A-Z]{1,3}\\s*\\([^)]*\\)\\s*\\d+(?:\\s*gusts\\s*\\d+)?\\s*km/h)", RegexOption.IGNORE_CASE)
                    .find(page)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ") ?: "Unavailable"
                val forecast = page.substringAfter("Detailed Forecast", "")
                val dayPattern = Regex("(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun)\\s*\\([^)]*\\),?\\s*\\d{1,2}\\s+[A-Za-z]+\\s+([+-]?\\d+)°C\\s+([^\\n]+)", RegexOption.IGNORE_CASE)
                val days = dayPattern.findAll(forecast).take(5).map { it.groupValues[1] to it.groupValues[2].trim() }.toList()
                val hourlyRows = parseHourlyRows(hourlyHtml).take(8)
                runOnUiThread {
                    loading.set(false)
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    content.removeAllViews()
                    status.text = "Updated " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                    addSection("CURRENT CONDITIONS")
                    addMetric("Temperature", "$current°C")
                    addMetric("Humidity", "$humidity%")
                    addMetric("Dew point", "$dew°C")
                    addMetric("Wind", wind)
                    addSection("HOURLY FORECAST")
                    if (hourlyRows.isEmpty()) addMetric("Hourly data", "Not available right now")
                    hourlyRows.forEach { item -> addMetric(item[0], item[1] + "  " + item[2] + "  ·  " + item[3] + " rain  ·  " + item[4] + " km/h") }
                    addSection("5-DAY OUTLOOK")
                    if (days.isEmpty()) addMetric("Forecast", "Not available right now")
                    days.forEachIndexed { index, item -> addMetric("DAY " + (index + 1), item.first + "°  ·  " + item.second) }
                    if (currentFocus == null) {
                        content.post { (content.getChildAt(1) ?: refreshCard).requestFocus() }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("CleanTVWeather", "Expanded forecast failed", e)
                val cached = WeatherCache.load(this)
                runOnUiThread {
                    loading.set(false)
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    content.removeAllViews()
                    if (cached != null) {
                        status.text = "Offline · " + WeatherCache.staleLabel(cached.savedAt)
                        addSection("LAST SAVED CONDITIONS")
                        addMetric("Temperature", cached.temperature)
                        addMetric("Condition", cached.condition)
                        addMetric("Forecast", cached.highLow)
                        addSection("CONNECTION STATUS")
                        addMetric("Weather service", "Unavailable. Select Refresh forecast once Wi-Fi connects.")
                    } else {
                        status.text = "Weather details unavailable. Check Wi-Fi and select Refresh forecast."
                        addSection("NO SAVED WEATHER")
                        addMetric("Weather service", "Connect to Wi-Fi and select Refresh forecast above.")
                    }
                    refreshCard.post { refreshCard.requestFocus() }
                }
            }
        }.start()
    }

    private fun parseHourlyRows(html: String): List<List<String>> {
        val rows = Regex("(?is)<tr\\b[^>]*>(.*?)</tr>").findAll(html)
        return rows.mapNotNull { row ->
            val cells = Regex("(?is)<t[dh]\\b[^>]*>(.*?)</t[dh]>").findAll(row.groupValues[1])
                .map { cell ->
                    htmlToText(cell.groupValues[1])
                        .replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
                }.toList()
            if (cells.size < 6 || !Regex("\\d{2}:\\d{2}").matches(cells[0])) null
            else listOf(cells[0], cells[1] + "°", cells[2], cells[3] + "%", cells[5])
        }.toList()
    }

    private fun fetchRaw(address: String): String {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("User-Agent", "CleanTVLauncher/2.1 (Android TV)")
            setRequestProperty("Accept", "text/html")
        }
        return try { connection.inputStream.bufferedReader().use { it.readText() } }
        finally { connection.disconnect() }
    }

    private fun fetchText(address: String): String {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("User-Agent", "CleanTVLauncher/2.1 (Android TV)")
            setRequestProperty("Accept", "text/html")
        }
        return try {
            htmlToText(connection.inputStream.bufferedReader().use { it.readText() })
                .replace('\u00A0', ' ')
                .replace(Regex("[ \\t]+"), " ")
        } finally { connection.disconnect() }
    }

    private fun addSection(title: String) {
        content.addView(label(title, CleanTVTheme.accentColor(this), 11f, true).apply {
            letterSpacing = 0.14f
            setPadding(0, dp(13), 0, dp(7))
        })
    }

    private fun addMetric(name: String, value: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isClickable = true
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = CleanTVTheme.cardDrawable(this@WeatherDetailsActivity, focused = false, radiusDp = 10)
            setOnFocusChangeListener { view, hasFocus ->
                view.background = CleanTVTheme.cardDrawable(this@WeatherDetailsActivity, focused = hasFocus, radiusDp = 10)
                view.animate().scaleX(if (hasFocus) 1.025f else 1f)
                    .scaleY(if (hasFocus) 1.025f else 1f)
                    .setDuration(120)
                    .start()
                view.elevation = if (hasFocus) dp(8).toFloat() else 0f
            }
        }
        row.addView(label(name.uppercase(Locale.getDefault()), CleanTVTheme.textMuted, 10f, true))
        row.addView(label(value, CleanTVTheme.textPrimary, 15f, false).apply { setPadding(0, dp(3), 0, 0) })
        content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
    }

    private fun label(value: String, color: Int, size: Float, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = Typeface.create("sans-serif-condensed", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) { finish(); return true }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Back closes the overlay")
    override fun onBackPressed() { finish() }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
