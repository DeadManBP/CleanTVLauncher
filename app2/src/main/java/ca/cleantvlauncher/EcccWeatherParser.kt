package ca.cleantvlauncher

import java.util.Locale
import kotlin.math.roundToInt

data class EcccAlert(
    val title: String,
    val summary: String
)

data class EcccCurrentConditions(
    val temperatureC: Double? = null,
    val headlineTempC: Int? = null,
    val observedCondition: String? = null,
    val humidityPercent: String? = null,
    val dewPointC: String? = null,
    val wind: String? = null,
    val pressure: String? = null,
    val tendency: String? = null
)

data class EcccDailyForecastPeriod(
    val label: String,
    val highC: Int? = null,
    val lowC: Int? = null,
    val dayCondition: String? = null,
    val dayPrecipPercent: String? = null,
    val nightCondition: String? = null,
    val nightPrecipPercent: String? = null,
    val dayDetail: String? = null,
    val nightDetail: String? = null
)

data class EcccHourlyRow(
    val time: String,
    val tempC: String,
    val condition: String,
    val precipPercent: String,
    val wind: String
)

data class HomeWeatherSummary(
    val icon: String,
    val temperature: String,
    val condition: String,
    val highLow: String
)

data class EcccWeatherReport(
    val locationName: String,
    val current: EcccCurrentConditions,
    val alerts: List<EcccAlert>,
    val days: List<EcccDailyForecastPeriod>,
    val hourly: List<EcccHourlyRow>
)

/**
 * Pure-JVM parser for Environment and Climate Change Canada (weather.gc.ca) pages.
 * Handles ECCC's Vue SSR DOM structure as well as plain-text forecast fallbacks.
 */
object EcccWeatherParser {

    fun parseLocationPage(
        rawMainHtml: String,
        rawHourlyHtml: String? = null,
        defaultLocation: String = "Brockville, ON"
    ): EcccWeatherReport {
        val locationName = Regex("(?is)<h1[^>]*>(.*?)</h1>")
            .find(rawMainHtml)
            ?.groupValues
            ?.get(1)
            ?.let(::htmlToSingleLine)
            ?.takeIf { it.isNotBlank() }
            ?: defaultLocation

        val current = parseCurrentConditions(rawMainHtml)
        val alerts = parseAlerts(rawMainHtml)
        val gridDays = parseForecastGrid(rawMainHtml)
        val detailedRows = parseDetailedTable(rawMainHtml)
        val days = mergeGridAndDetailed(gridDays, detailedRows)
        val hourly = if (rawHourlyHtml != null) parseHourlyRows(rawHourlyHtml) else emptyList()

        return EcccWeatherReport(
            locationName = locationName,
            current = current,
            alerts = alerts,
            days = days,
            hourly = hourly
        )
    }

    fun toHomeSummary(report: EcccWeatherReport): HomeWeatherSummary {
        val tempDisplay = report.current.headlineTempC?.let { "${it}°C" } ?: "--°"

        val today = report.days.firstOrNull { it.label.equals("Today", ignoreCase = true) }
        val tonight = report.days.firstOrNull { it.label.equals("Tonight", ignoreCase = true) }
        val nextDay = report.days.firstOrNull {
            !it.label.equals("Today", ignoreCase = true) &&
                !it.label.equals("Tonight", ignoreCase = true)
        }

        val condition = (
            report.current.observedCondition
                ?: today?.dayCondition
                ?: tonight?.nightCondition
                ?: nextDay?.dayCondition
                ?: report.hourly.firstOrNull()?.condition
                ?: report.days.firstOrNull()?.dayDetail?.let(::firstSentence)
                ?: report.days.firstOrNull()?.nightDetail?.let(::firstSentence)
                ?: "Forecast available"
            ).replace(Regex("\\s+"), " ").trim()

        val highLow = when {
            today != null -> {
                val h = today.highC
                val l = today.lowC ?: tonight?.lowC
                when {
                    h != null && l != null -> "H ${h}°   L ${l}°"
                    h != null -> "High ${h}°"
                    l != null -> "Low ${l}°"
                    else -> fallbackHighLowLabel(report)
                }
            }
            tonight != null -> {
                val l = tonight.lowC
                val nextHigh = nextDay?.highC
                val nextShortDay = nextDay?.label?.let {
                    Regex("^([A-Za-z]{3})\\b").find(it)?.groupValues?.get(1) ?: it.substringBefore(',').trim()
                }
                when {
                    l != null && nextHigh != null && !nextShortDay.isNullOrBlank() ->
                        "Tonight ${l}°  ·  $nextShortDay ${nextHigh}°"
                    l != null -> "Tonight Low ${l}°"
                    nextHigh != null && !nextShortDay.isNullOrBlank() ->
                        "$nextShortDay High ${nextHigh}°"
                    else -> fallbackHighLowLabel(report)
                }
            }
            else -> {
                val first = report.days.firstOrNull()
                when {
                    first?.highC != null && first.lowC != null ->
                        "H ${first.highC}°   L ${first.lowC}°"
                    first?.highC != null -> "High ${first.highC}°"
                    first?.lowC != null -> "Low ${first.lowC}°"
                    else -> fallbackHighLowLabel(report)
                }
            }
        }

        return HomeWeatherSummary(
            icon = pickWeatherIcon(condition),
            temperature = tempDisplay,
            condition = condition,
            highLow = highLow
        )
    }

    fun parseHourlyRows(rawHourlyHtml: String): List<EcccHourlyRow> {
        val rows = Regex("(?is)<tr\\b[^>]*>(.*?)</tr>").findAll(rawHourlyHtml)
        return rows.mapNotNull { row ->
            val cells = Regex("(?is)<t[dh]\\b[^>]*>(.*?)</t[dh]>")
                .findAll(row.groupValues[1])
                .map { htmlToSingleLine(it.groupValues[1]) }
                .toList()
            if (cells.size < 6 || !Regex("\\d{1,2}:\\d{2}").matches(cells[0])) {
                null
            } else {
                val temp = cells[1].removeSuffix("°").trim()
                val precipRaw = cells[3].removeSuffix("%").trim()
                val precip = when {
                    precipRaw.isBlank() || precipRaw == "-" || precipRaw == "*" -> "--"
                    else -> "$precipRaw%"
                }
                val windRaw = cells[5].trim()
                val wind = when {
                    windRaw.isBlank() -> "Unavailable"
                    windRaw.equals("Calm", ignoreCase = true) ||
                        windRaw.contains("km/h", ignoreCase = true) -> windRaw
                    else -> "$windRaw km/h"
                }
                EcccHourlyRow(
                    time = cells[0],
                    tempC = "${temp}°",
                    condition = cells[2],
                    precipPercent = precip,
                    wind = wind
                )
            }
        }.toList()
    }

    internal fun parseCurrentConditions(rawMainHtml: String): EcccCurrentConditions {
        val condMap = linkedMapOf<String, String>()
        val pairRegex = Regex("(?is)<dt\\b[^>]*>(.*?)</dt>\\s*<dd\\b[^>]*>(.*?)</dd>")
        for (match in pairRegex.findAll(rawMainHtml)) {
            val key = htmlToSingleLine(match.groupValues[1])
                .removeSuffix(":")
                .trim()
                .lowercase(Locale.US)
            val value = htmlToSingleLine(match.groupValues[2])
            if (key.isNotBlank() && value.isNotBlank() && !condMap.containsKey(key)) {
                condMap[key] = value
            }
        }

        val collapsed = htmlToSingleLine(rawMainHtml)
        val tempC = condMap["temperature"]?.let(::extractFirstDouble)
            ?: Regex("Temperature\\s*:\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*°\\s*C", RegexOption.IGNORE_CASE)
                .find(collapsed)?.groupValues?.get(1)?.toDoubleOrNull()
            ?: Regex(
                "Current Conditions\\s+Observed at:.*?([+-]?\\d+(?:\\.\\d+)?)\\s*°\\s*C",
                RegexOption.IGNORE_CASE
            ).find(collapsed)?.groupValues?.get(1)?.toDoubleOrNull()

        val observedCondition = (condMap["condition"]
            ?: Regex("Condition\\s*:\\s*([^\\n]+?)(?=\\s+(?:Pressure|Temperature|Dew point|Humidity|Wind)\\s*:|$)", RegexOption.IGNORE_CASE)
                .find(collapsed)?.groupValues?.get(1)?.trim())
            ?.takeUnless { isUnobserved(it) }

        val humidity = condMap["humidity"]?.let { Regex("(\\d+)").find(it)?.groupValues?.get(1) }
            ?: Regex("Humidity\\s*:\\s*(\\d+)\\s*%", RegexOption.IGNORE_CASE)
                .find(collapsed)?.groupValues?.get(1)

        val dewPoint = condMap["dew point"]?.let {
            Regex("([+-]?\\d+(?:\\.\\d+)?)").find(it)?.groupValues?.get(1)
        } ?: Regex("Dew point\\s*:\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*°", RegexOption.IGNORE_CASE)
            .find(collapsed)?.groupValues?.get(1)

        val wind = condMap["wind"]?.takeIf { it.isNotBlank() && !isUnobserved(it) }
            ?: Regex(
                "Wind\\s*:\\s*(Calm|[A-Z]{1,3}(?:\\s*\\([^)]*\\))?\\s*\\d+(?:\\s*gusts?\\s*\\d+)?\\s*km/h)",
                RegexOption.IGNORE_CASE
            ).find(collapsed)?.groupValues?.get(1)?.trim()

        val pressure = condMap["pressure"]?.takeIf { it.isNotBlank() && !isUnobserved(it) }
        val tendency = condMap["tendency"]?.takeIf { it.isNotBlank() && !isUnobserved(it) }

        return EcccCurrentConditions(
            temperatureC = tempC,
            headlineTempC = tempC?.roundToInt(),
            observedCondition = observedCondition,
            humidityPercent = humidity,
            dewPointC = dewPoint,
            wind = wind,
            pressure = pressure,
            tendency = tendency
        )
    }

    internal fun parseAlerts(rawMainHtml: String): List<EcccAlert> {
        val banner = Regex("(?is)<div[^>]*id=\"main-alert-banner-cnt\"[^>]*>(.*?)(?=<div[^>]*id=\"mainContent\"|$)")
            .find(rawMainHtml)?.groupValues?.get(1) ?: return emptyList()

        val details = Regex("(?is)<details\\b[^>]*>(.*?)</details>").findAll(banner).toList()
        return details.mapNotNull { block ->
            val inner = block.groupValues[1]
            val title = Regex("(?is)<span[^>]*class=\"[^\"]*alert-item-text[^\"]*\"[^>]*>(.*?)</span>")
                .find(inner)?.groupValues?.get(1)?.let(::htmlToSingleLine)
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null

            val body = Regex("(?is)<p[^>]*class=\"[^\"]*pre-wrap[^\"]*\"[^>]*>(.*?)</p>")
                .find(inner)?.groupValues?.get(1)?.let(::htmlToLines)
                ?: Regex("(?is)<div[^>]*class=\"[^\"]*alert-banner-content[^\"]*\"[^>]*>(.*?)</div>")
                    .find(inner)?.groupValues?.get(1)?.let(::htmlToLines)
                ?: ""
            val summary = body.lineSequence()
                .map { it.trim() }
                .firstOrNull {
                    it.isNotBlank() &&
                        !Regex("^\\d{1,2}:\\d{2}\\s*(?:AM|PM).*", RegexOption.IGNORE_CASE).matches(it)
                } ?: title
            EcccAlert(title = title, summary = summary)
        }.distinctBy { "${it.title}|${it.summary}" }
    }

    internal fun parseForecastGrid(rawMainHtml: String): List<EcccDailyForecastPeriod> {
        val tableMatch = Regex(
            "(?is)<div[^>]*class=\"[^\"]*\\bdiv-table\\b[^\"]*\"[^>]*>(.*?)(?=<div[^>]*class=\"[^\"]*\\bvisible-xs\\b|Detailed Forecast|$)"
        ).find(rawMainHtml) ?: return emptyList()

        val columns = tableMatch.groupValues[1].split(Regex("(?is)<div[^>]*class=\"[^\"]*\\bdiv-column\\b[^\"]*\"[^>]*>"))
        if (columns.size <= 1) return emptyList()

        val rowRegex = Regex("(?is)<(?:div|a)\\b[^>]*class=\"[^\"]*\\bdiv-row\\s+(div-row\\d)\\b[^\"]*\"[^>]*>(.*?)</(?:div|a)>")
        val result = mutableListOf<EcccDailyForecastPeriod>()

        for (col in columns.drop(1)) {
            val rowMap = hashMapOf<String, String>()
            for (rowMatch in rowRegex.findAll(col)) {
                rowMap[rowMatch.groupValues[1]] = rowMatch.groupValues[2]
            }

            val dayHeaderRaw = rowMap["div-row1"]?.let(::htmlToSingleLine).orEmpty()
            val dayBodyHtml = rowMap["div-row2"].orEmpty()
            val nightHeaderRaw = rowMap["div-row3"]?.let(::htmlToSingleLine).orEmpty()
            val nightBodyHtml = rowMap["div-row4"].orEmpty()

            val dayHigh = parseGridTemperature(dayBodyHtml)
            val dayCond = parseGridCondition(dayBodyHtml)
            val dayPop = parseGridPrecip(dayBodyHtml)

            val nightLow = parseGridTemperature(nightBodyHtml)
            val nightCond = parseGridCondition(nightBodyHtml)
            val nightPop = parseGridPrecip(nightBodyHtml)

            val hasDay = dayHeaderRaw.isNotBlank() || dayHigh != null || !dayCond.isNullOrBlank()
            val hasNight = nightHeaderRaw.isNotBlank() || nightLow != null || !nightCond.isNullOrBlank()

            if (!hasDay && hasNight) {
                val label = normalizePeriodLabel(nightHeaderRaw.ifBlank { "Tonight" })
                result.add(
                    EcccDailyForecastPeriod(
                        label = label,
                        lowC = nightLow,
                        nightCondition = nightCond,
                        nightPrecipPercent = nightPop
                    )
                )
            } else if (hasDay) {
                val label = normalizePeriodLabel(dayHeaderRaw.ifBlank { "Today" })
                result.add(
                    EcccDailyForecastPeriod(
                        label = label,
                        highC = dayHigh,
                        lowC = nightLow,
                        dayCondition = dayCond,
                        dayPrecipPercent = dayPop,
                        nightCondition = nightCond,
                        nightPrecipPercent = nightPop
                    )
                )
            }
        }
        return result
    }

    internal fun parseDetailedTable(rawMainHtml: String): List<Pair<String, String>> {
        val afterHeader = rawMainHtml.substringAfter("Detailed Forecast", "")
        if (afterHeader.isBlank()) return emptyList()
        val endIdx = listOf("Normals", "</table>").map { marker ->
            afterHeader.indexOf(marker, ignoreCase = true)
        }.filter { it > 0 }.minOrNull() ?: afterHeader.length
        val block = afterHeader.substring(0, endIdx)

        val trRegex = Regex("(?is)<tr\\b[^>]*>\\s*<td\\b[^>]*>(.*?)</td>\\s*<td\\b[^>]*>(.*?)</td>\\s*</tr>")
        return trRegex.findAll(block).mapNotNull { match ->
            val label = normalizePeriodLabel(htmlToSingleLine(match.groupValues[1]))
            val detail = htmlToSingleLine(match.groupValues[2])
            if (label.isBlank() || detail.isBlank()) null else label to detail
        }.toList()
    }

    private fun mergeGridAndDetailed(
        grid: List<EcccDailyForecastPeriod>,
        detailed: List<Pair<String, String>>
    ): List<EcccDailyForecastPeriod> {
        if (grid.isEmpty()) {
            return buildFromDetailedRows(detailed)
        }

        val dayDetails = hashMapOf<String, String>()
        val nightDetails = hashMapOf<String, String>()
        var lastDayKey: String? = null
        for ((rawLabel, detail) in detailed) {
            when {
                rawLabel.equals("Tonight", ignoreCase = true) -> {
                    nightDetails["tonight"] = detail
                }
                rawLabel.equals("Night", ignoreCase = true) -> {
                    if (lastDayKey != null) {
                        nightDetails[lastDayKey] = detail
                    }
                }
                else -> {
                    val key = canonicalDayKey(rawLabel)
                    dayDetails[key] = detail
                    lastDayKey = key
                }
            }
        }

        return grid.map { period ->
            if (period.label.equals("Tonight", ignoreCase = true)) {
                val detail = nightDetails["tonight"]
                period.copy(
                    lowC = period.lowC ?: detail?.let { parseTempWord(it, "Low") },
                    nightDetail = detail
                )
            } else {
                val key = canonicalDayKey(period.label)
                val dayDet = dayDetails[key]
                val nightDet = if (period.label.equals("Today", ignoreCase = true)) {
                    nightDetails["tonight"] ?: nightDetails[key]
                } else {
                    nightDetails[key]
                }
                period.copy(
                    highC = period.highC ?: dayDet?.let { parseTempWord(it, "High") },
                    lowC = period.lowC ?: nightDet?.let { parseTempWord(it, "Low") },
                    dayDetail = dayDet,
                    nightDetail = nightDet
                )
            }
        }
    }

    private fun buildFromDetailedRows(detailed: List<Pair<String, String>>): List<EcccDailyForecastPeriod> {
        val out = mutableListOf<EcccDailyForecastPeriod>()
        for ((label, detail) in detailed) {
            when {
                label.equals("Tonight", ignoreCase = true) -> {
                    val existingToday = out.lastOrNull()?.takeIf { it.label.equals("Today", ignoreCase = true) }
                    if (existingToday != null) {
                        out[out.lastIndex] = existingToday.copy(
                            lowC = parseTempWord(detail, "Low"),
                            nightCondition = firstSentence(detail),
                            nightDetail = detail
                        )
                    } else {
                        out.add(
                            EcccDailyForecastPeriod(
                                label = "Tonight",
                                lowC = parseTempWord(detail, "Low"),
                                nightCondition = firstSentence(detail),
                                nightDetail = detail
                            )
                        )
                    }
                }
                label.equals("Night", ignoreCase = true) -> {
                    val last = out.lastOrNull()
                    if (last != null) {
                        out[out.lastIndex] = last.copy(
                            lowC = last.lowC ?: parseTempWord(detail, "Low"),
                            nightCondition = last.nightCondition ?: firstSentence(detail),
                            nightDetail = detail
                        )
                    }
                }
                else -> {
                    out.add(
                        EcccDailyForecastPeriod(
                            label = label,
                            highC = parseTempWord(detail, "High"),
                            dayCondition = firstSentence(detail),
                            dayDetail = detail
                        )
                    )
                }
            }
        }
        return out
    }

    internal fun parseTempWord(text: String, keyword: String): Int? {
        val match = Regex(
            "\\b$keyword\\s+(?:(plus|minus)\\s+)?(zero|-?\\d+)\\b",
            RegexOption.IGNORE_CASE
        ).find(text) ?: return null
        val signWord = match.groupValues[1].lowercase(Locale.US)
        val numWord = match.groupValues[2].lowercase(Locale.US)
        val value = if (numWord == "zero") 0 else numWord.toIntOrNull() ?: return null
        return if (signWord == "minus" && value > 0) -value else value
    }

    private fun parseGridTemperature(cellHtml: String): Int? {
        if (cellHtml.isBlank()) return null
        val spanMatch = Regex("(?is)<span[^>]*title=\"(?:High|Low)\"[^>]*>\\s*([+-]?\\d+)\\s*</span>")
            .find(cellHtml)?.groupValues?.get(1)?.toIntOrNull()
        if (spanMatch != null) return spanMatch
        val plain = htmlToSingleLine(cellHtml)
        return Regex("([+-]?\\d+)\\s*°").find(plain)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun parseGridPrecip(cellHtml: String): String? {
        if (cellHtml.isBlank()) return null
        val raw = Regex("(?is)title=\"Chance of Precipitation\"[^>]*>([^<]+)<")
            .find(cellHtml)?.groupValues?.get(1)?.let(::htmlToSingleLine)
            ?: Regex("(?is)<p[^>]*class=\"[^\"]*\\bpop\\b[^\"]*\"[^>]*>(.*?)</p>")
                .find(cellHtml)?.groupValues?.get(1)?.let(::htmlToSingleLine)
            ?: return null
        val cleaned = raw.trim()
        return if (cleaned.isNotBlank() && Regex("\\d+\\s*%").matches(cleaned)) cleaned else null
    }

    private fun parseGridCondition(cellHtml: String): String? {
        if (cellHtml.isBlank()) return null
        for (p in Regex("(?is)<p\\b([^>]*)>(.*?)</p>").findAll(cellHtml)) {
            val attrs = p.groupValues[1].lowercase(Locale.US)
            if (attrs.contains("high") || attrs.contains("low") || attrs.contains("pop")) continue
            val text = htmlToSingleLine(p.groupValues[2])
            if (text.isNotBlank()) return text
        }
        return Regex("(?is)<img\\b[^>]*alt=\"([^\"]+)\"")
            .find(cellHtml)?.groupValues?.get(1)?.let(::unescapeHtml)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun normalizePeriodLabel(raw: String): String {
        val clean = raw.replace(Regex("\\s*,\\s*"), ", ").replace(Regex("\\s+"), " ").trim()
        val m = Regex("^(Mon|Tue|Wed|Thu|Fri|Sat|Sun),?\\s*(\\d{1,2}\\s+[A-Za-z]+)$", RegexOption.IGNORE_CASE)
            .matchEntire(clean)
        return if (m != null) "${m.groupValues[1]}, ${m.groupValues[2]}" else clean
    }

    private fun canonicalDayKey(label: String): String =
        label.lowercase(Locale.US).replace(",", "").replace(Regex("\\s+"), " ").trim()

    private fun fallbackHighLowLabel(report: EcccWeatherReport): String =
        report.locationName.substringBefore(',').trim().ifBlank { "Environment Canada" }

    private fun firstSentence(text: String): String {
        val trimmed = text.replace(Regex("\\s+"), " ").trim()
        val dot = trimmed.indexOf('.')
        return if (dot > 0) trimmed.substring(0, dot).trim() else trimmed
    }

    private fun pickWeatherIcon(condition: String): String = when {
        condition.contains("thunder", true) -> "⚡"
        condition.contains("snow", true) ||
            condition.contains("flurr", true) ||
            condition.contains("freezing", true) ||
            condition.contains("ice", true) ||
            condition.contains("pellet", true) -> "❄"
        condition.contains("rain", true) ||
            condition.contains("drizzle", true) ||
            condition.contains("shower", true) -> "☂"
        condition.contains("fog", true) ||
            condition.contains("mist", true) ||
            condition.contains("haze", true) -> "≋"
        condition.contains("sun", true) ||
            condition.contains("clear", true) -> "☀"
        else -> "☁"
    }

    private fun isUnobserved(value: String): Boolean {
        val lower = value.trim().lowercase(Locale.US)
        return lower.isBlank() ||
            lower == "not observed" ||
            lower == "unavailable" ||
            lower == "n/a" ||
            lower == "--"
    }

    private fun extractFirstDouble(value: String): Double? =
        Regex("([+-]?\\d+(?:\\.\\d+)?)").find(value)?.groupValues?.get(1)?.toDoubleOrNull()

    internal fun htmlToSingleLine(fragment: String): String =
        htmlToLines(fragment).replace('\n', ' ').replace(Regex("\\s+"), " ").trim()

    internal fun htmlToLines(fragment: String): String {
        var s = fragment
            .replace(Regex("(?is)<script\\b[^>]*>.*?</script>|<style\\b[^>]*>.*?</style>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), "")
            .replace(Regex("(?is)<br\\b[^>]*>"), "\n")
            .replace(Regex("(?is)</?(?:p|div|tr|li|h[1-6]|dt|dd|section|article|header|footer|summary)[^>]*>"), "\n")
            .replace(Regex("(?is)</?t[dh][^>]*>"), " ")
            .replace(Regex("(?is)<[^>]+>"), "")
        s = unescapeHtml(s).replace('\u00A0', ' ')
        return s.lineSequence()
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun unescapeHtml(input: String): String {
        val named = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&deg;", "°")
        return Regex("&#(x?[0-9a-fA-F]+);").replace(named) { m ->
            val token = m.groupValues[1]
            val code = if (token.startsWith("x", ignoreCase = true)) {
                token.substring(1).toIntOrNull(16)
            } else {
                token.toIntOrNull(10)
            }
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
        }
    }
}
