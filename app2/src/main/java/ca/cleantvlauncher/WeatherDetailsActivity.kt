package ca.cleantvlauncher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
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
        CleanTVTheme.applyPanelTransition(this)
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
            CleanTVTheme.wireConfirmAction(this) { loadWeatherDetails() }
        }
        refreshCard.addView(label("Refresh forecast", Color.WHITE, 14f, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        refreshCard.addView(label("ECCC LIVE", CleanTVTheme.accentColor(this), 11f, true).apply {
            letterSpacing = 0.08f
        })
        side.addView(refreshCard)

        val scroll = TopFadeScrollView(this)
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

    private fun loadWeatherDetails() {
        if (!loading.compareAndSet(false, true)) return
        status.text = "Refreshing latest conditions…"
        Thread {
            try {
                val mainHtml = fetchRaw("https://weather.gc.ca/en/location/index.html?coords=44.597,-75.686")
                val hourlyHtml = runCatching {
                    fetchRaw("https://weather.gc.ca/en/forecast/hourly/index.html?coords=44.597,-75.686")
                }.getOrNull()
                val report = EcccWeatherParser.parseLocationPage(mainHtml, hourlyHtml)
                if (report.current.headlineTempC != null || report.days.isNotEmpty()) {
                    val summary = EcccWeatherParser.toHomeSummary(report)
                    WeatherCache.save(
                        this,
                        CachedWeather(
                            icon = summary.icon,
                            temperature = summary.temperature,
                            condition = summary.condition,
                            highLow = summary.highLow,
                            savedAt = System.currentTimeMillis()
                        )
                    )
                }

                runOnUiThread {
                    loading.set(false)
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    content.removeAllViews()
                    status.text = "Updated " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())

                    if (report.alerts.isNotEmpty()) {
                        addSection("WEATHER ALERTS")
                        report.alerts.forEach { alert -> addMetric(alert.title, alert.summary) }
                    }

                    addSection("CURRENT CONDITIONS")
                    val fallbackCond = report.days.firstOrNull()?.let { it.dayCondition ?: it.nightCondition }
                        ?: report.hourly.firstOrNull()?.condition
                    val condDisplay = report.current.observedCondition
                        ?: fallbackCond?.let { "Not observed ($it expected)" }
                        ?: "Not observed"
                    addMetric("Condition", condDisplay)
                    addMetric("Temperature", report.current.temperatureC?.let { formatTempValue(it) + "°C" } ?: "--")
                    addMetric("Humidity", report.current.humidityPercent?.let { "$it%" } ?: "--")
                    addMetric("Dew point", report.current.dewPointC?.let { "$it°C" } ?: "--")
                    addMetric("Wind", report.current.wind ?: "Unavailable")
                    report.current.pressure?.let { p ->
                        val pressureLine = listOfNotNull(p, report.current.tendency).joinToString("  ·  ")
                        addMetric("Pressure", pressureLine)
                    }

                    addSection("7-DAY OUTLOOK")
                    if (report.days.isEmpty()) {
                        addMetric("Forecast", "Not available right now")
                    } else {
                        report.days.forEach { day -> addMetric(day.label.uppercase(Locale.getDefault()), formatDailySummary(day)) }
                    }

                    addSection("HOURLY FORECAST")
                    val hourlyRows = report.hourly.take(8)
                    if (hourlyRows.isEmpty()) {
                        addMetric("Hourly data", "Not available right now")
                    } else {
                        hourlyRows.forEach { row ->
                            val line = listOfNotNull(
                                "${row.tempC}  ${row.condition}",
                                row.precipPercent.takeIf { it != "--" }?.let { "$it precip" },
                                row.wind.takeIf { it != "Unavailable" }
                            ).joinToString("  ·  ")
                            addMetric(row.time, line)
                        }
                    }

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

    private fun formatTempValue(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()

    private fun formatDailySummary(day: EcccDailyForecastPeriod): String {
        if (day.label.equals("Tonight", ignoreCase = true)) {
            val lowPart = day.lowC?.let { "Low ${it}°C" }
            val bodyPart = day.nightDetail?.takeIf { it.isNotBlank() } ?: day.nightCondition
            val popPart = day.nightPrecipPercent?.let { "($it precip)" }
            return listOfNotNull(lowPart, listOfNotNull(bodyPart, popPart).joinToString(" ").takeIf { it.isNotBlank() })
                .joinToString("  ·  ")
                .ifBlank { "Forecast unavailable" }
        }
        val temps = listOfNotNull(
            day.highC?.let { "High ${it}°" },
            day.lowC?.let { "Low ${it}°" }
        ).joinToString(" / ")
        val dayPop = day.dayPrecipPercent?.let { " ($it precip)" }.orEmpty()
        val dayText = (day.dayCondition ?: day.dayDetail)?.let { it + dayPop }
        val firstLine = listOfNotNull(temps.takeIf { it.isNotBlank() }, dayText).joinToString("  ·  ")
        val nightPop = day.nightPrecipPercent?.let { " ($it precip)" }.orEmpty()
        val nightLine = day.nightCondition?.let { "Night: $it$nightPop" }
        return listOfNotNull(firstLine.takeIf { it.isNotBlank() }, nightLine)
            .joinToString("\n")
            .ifBlank { day.dayDetail ?: day.nightDetail ?: "Forecast unavailable" }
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
            isFocusableInTouchMode = true
            isClickable = true
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = CleanTVTheme.cardDrawable(this@WeatherDetailsActivity, focused = false, radiusDp = 10)
            CleanTVTheme.wireConfirmAction(this) {}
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

    override fun finish() {
        super.finish()
        CleanTVTheme.applyPanelTransition(this)
    }

    private fun dp(value: Int): Int = CleanTVTheme.dp(this, value)
}
