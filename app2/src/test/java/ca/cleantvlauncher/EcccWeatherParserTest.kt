package ca.cleantvlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EcccWeatherParserTest {

    @Test
    fun `parses evening ECCC HTML with unobserved sky, alerts, wind, and multi-day cards`() {
        val sampleMainHtml = """
            <html><body>
            <h1>Brockville, ON</h1>
            <div id="main-alert-banner-cnt" class="alert-banner-cnt">
              <details>
                <summary class="alert-item bg-bulletin">
                  <span class="alert-item-text">SPECIAL WEATHER STATEMENT</span>
                </summary>
                <div class="alert-banner-content">
                  <p><time>3:41 PM EST Sunday 27 December 2026</time></p>
                  <p class="pre-wrap">Possible heavy snowfall Monday night into Tuesday.

What:
Snowfall of 10 to 20 cm possible.</p>
                </div>
              </details>
            </div>
            <div id="mainContent">
              <dl class="dl-horizontal wxo-conds-col1">
                <dt>Condition:</dt><dd><b>Not observed</b></dd>
                <dt>Pressure:</dt><dd> 102.6 <abbr title="kilopascals">kPa</abbr></dd>
                <dt>Tendency:</dt><dd>Rising</dd>
              </dl>
              <dl class="dl-horizontal wxo-conds-col2">
                <dt>Temperature:</dt><dd><span>3.3°</span><abbr title="Celsius">C</abbr></dd>
                <dt>Dew point:</dt><dd><span>-0.2°</span><abbr title="Celsius">C</abbr></dd>
                <dt>Humidity:</dt><dd>77<abbr title="percent">%</abbr></dd>
              </dl>
              <dl class="dl-horizontal wxo-conds-col3">
                <dt>Wind:</dt><dd><abbr title="East-Northeast">ENE</abbr> 4 <abbr>km/h</abbr></dd>
              </dl>
              <div class="div-table">
                <div class="div-column">
                  <div class="div-row div-row1 div-row-head greybkgrd">&nbsp;</div>
                  <div class="div-row div-row2 div-row-data greybkgrd">&nbsp;</div>
                  <div class="div-row div-row3 div-row-head"><a> Tonight </a></div>
                  <a class="div-row div-row4 div-row-data linkdate">
                    <img alt="Partly cloudy" />
                    <p class="mrgn-bttm-0 low"><strong><span title="Low">0</span><span>°</span><abbr>C</abbr></strong></p>
                    <p class="mrgn-bttm-0 pop text-center"><small>&nbsp;</small></p>
                    <p class="mrgn-bttm-0">Partly cloudy</p>
                  </a>
                </div>
                <div class="div-column">
                  <div class="div-row div-row1 div-row-head"><strong data-v-aee4ad62>Mon</strong><br data-v-aee4ad62>28 <abbr>Dec</abbr></div>
                  <div class="div-row div-row2 div-row-data">
                    <p class="mrgn-bttm-0 high"><strong><span title="High">3</span><span>°</span><abbr>C</abbr></strong></p>
                    <p class="mrgn-bttm-0 pop text-center"><small title="Chance of Precipitation">40%</small></p>
                    <p class="mrgn-bttm-0">Periods of snow mixed with rain</p>
                  </div>
                  <div class="div-row div-row3 div-row-head"><abbr>Night</abbr></div>
                  <div class="div-row div-row4 div-row-data">
                    <p class="mrgn-bttm-0 low"><strong><span title="Low">0</span><span>°</span><abbr>C</abbr></strong></p>
                    <p class="mrgn-bttm-0 pop text-center"><small>&nbsp;</small></p>
                    <p class="mrgn-bttm-0">Snow mixed with rain</p>
                  </div>
                </div>
                <div class="div-column">
                  <div class="div-row div-row1 div-row-head"><strong data-v-aee4ad62>Tue</strong><br data-v-aee4ad62>29 <abbr>Dec</abbr></div>
                  <div class="div-row div-row2 div-row-data">
                    <p class="mrgn-bttm-0 high"><strong><span title="High">2</span><span>°</span><abbr>C</abbr></strong></p>
                    <p class="mrgn-bttm-0">Snow</p>
                  </div>
                  <div class="div-row div-row3 div-row-head"><abbr>Night</abbr></div>
                  <div class="div-row div-row4 div-row-data">
                    <p class="mrgn-bttm-0 low"><strong><span title="Low">-3</span><span>°</span><abbr>C</abbr></strong></p>
                    <p class="mrgn-bttm-0">Snow</p>
                  </div>
                </div>
              </div>
              <div class="visible-xs"></div>
              <section>
                <h3>Detailed Forecast</h3>
                <table>
                  <tbody>
                    <tr><td><a href="#"><strong>Tonight</strong></a></td><td>Partly cloudy. Wind becoming northeast 20 km/h before morning. Low zero.</td></tr>
                  </tbody>
                  <tbody>
                    <tr><td class="uniform_width"><strong>Mon, 28 Dec</strong></td><td>Cloudy. 40 percent chance of snow or rain late in the afternoon. High plus 3.</td></tr>
                    <tr><td class="uniform_width">Night</td><td>Snow. Snowfall amount 10 cm. Low zero.</td></tr>
                  </tbody>
                </table>
                <p>Normals</p>
              </section>
            </div>
            </body></html>
        """.trimIndent()

        val report = EcccWeatherParser.parseLocationPage(sampleMainHtml)

        assertEquals("Brockville, ON", report.locationName)
        assertNull(report.current.observedCondition)
        assertEquals(3.3, report.current.temperatureC!!, 0.01)
        assertEquals(3, report.current.headlineTempC)
        assertEquals("77", report.current.humidityPercent)
        assertEquals("-0.2", report.current.dewPointC)
        assertEquals("ENE 4 km/h", report.current.wind)
        assertEquals("102.6 kPa", report.current.pressure)
        assertEquals("Rising", report.current.tendency)

        assertEquals(1, report.alerts.size)
        assertEquals("SPECIAL WEATHER STATEMENT", report.alerts[0].title)
        assertEquals("Possible heavy snowfall Monday night into Tuesday.", report.alerts[0].summary)

        assertEquals(3, report.days.size)
        assertEquals("Tonight", report.days[0].label)
        assertEquals(0, report.days[0].lowC)
        assertEquals("Partly cloudy", report.days[0].nightCondition)
        assertTrue(report.days[0].nightDetail!!.contains("northeast 20 km/h"))

        assertEquals("Mon, 28 Dec", report.days[1].label)
        assertEquals(3, report.days[1].highC)
        assertEquals(0, report.days[1].lowC)
        assertEquals("40%", report.days[1].dayPrecipPercent)
        assertEquals("Periods of snow mixed with rain", report.days[1].dayCondition)
        assertEquals("Snow mixed with rain", report.days[1].nightCondition)
        assertTrue(report.days[1].dayDetail!!.contains("High plus 3"))
        assertTrue(report.days[1].nightDetail!!.contains("Snowfall amount 10 cm"))

        assertEquals("Tue, 29 Dec", report.days[2].label)
        assertEquals(2, report.days[2].highC)
        assertEquals(-3, report.days[2].lowC)

        val home = EcccWeatherParser.toHomeSummary(report)
        assertEquals("3°C", home.temperature)
        assertEquals("Partly cloudy", home.condition)
        assertEquals("Tonight 0°  ·  Mon 3°", home.highLow)
        assertEquals("☁", home.icon)
    }

    @Test
    fun `preserves full daytime condition text without arbitrary mid-word truncation`() {
        val daytimeHtml = """
            <html><body>
            <h1>Brockville, ON</h1>
            <dl>
              <dt>Temperature:</dt><dd>-4.6°C</dd>
              <dt>Condition:</dt><dd>Periods of snow mixed with freezing rain</dd>
            </dl>
            <div class="div-table">
              <div class="div-column">
                <div class="div-row div-row1"><strong>Today</strong></div>
                <div class="div-row div-row2">
                  <p class="high"><span title="High">-2</span>°C</p>
                  <p class="mrgn-bttm-0">Periods of snow mixed with rain</p>
                </div>
                <div class="div-row div-row3">Tonight</div>
                <div class="div-row div-row4">
                  <p class="low"><span title="Low">-11</span>°C</p>
                  <p class="mrgn-bttm-0">Cloudy periods</p>
                </div>
              </div>
            </div>
            <div class="visible-xs"></div>
            </body></html>
        """.trimIndent()

        val report = EcccWeatherParser.parseLocationPage(daytimeHtml)
        val home = EcccWeatherParser.toHomeSummary(report)

        assertEquals(-5, report.current.headlineTempC)
        assertEquals("-5°C", home.temperature)
        assertEquals("Periods of snow mixed with freezing rain", home.condition)
        assertEquals("H -2°   L -11°", home.highLow)
        assertEquals("❄", home.icon)
    }

    @Test
    fun `detailed prose fallback handles plus, minus, and zero temperatures`() {
        assertEquals(3, EcccWeatherParser.parseTempWord("Cloudy. High plus 3.", "High"))
        assertEquals(0, EcccWeatherParser.parseTempWord("Clear. Low zero.", "Low"))
        assertEquals(-9, EcccWeatherParser.parseTempWord("Clear. Low minus 9.", "Low"))
        assertEquals(-2, EcccWeatherParser.parseTempWord("Windy. High -2.", "High"))
    }

    @Test
    fun `hourly parser handles calm wind, gusts, and percentage formatting cleanly`() {
        val hourlyHtml = """
            <table>
              <tr><th>Date/Time</th><th>Temp</th><th>Weather</th><th>POP</th><th>UV</th><th>Wind</th></tr>
              <tr><td>17:00</td><td>3</td><td>Partly cloudy</td><td>20</td><td>*</td><td>VR 5</td></tr>
              <tr><td>18:00</td><td>-1</td><td>Snow</td><td>40%</td><td>*</td><td>Calm</td></tr>
              <tr><td>19:00</td><td>-2</td><td>Clear</td><td>-</td><td>*</td><td>NE 20 gusts 40</td></tr>
            </table>
        """.trimIndent()

        val rows = EcccWeatherParser.parseHourlyRows(hourlyHtml)
        assertEquals(3, rows.size)
        assertEquals("3°", rows[0].tempC)
        assertEquals("20%", rows[0].precipPercent)
        assertEquals("VR 5 km/h", rows[0].wind)

        assertEquals("40%", rows[1].precipPercent)
        assertEquals("Calm", rows[1].wind)

        assertEquals("--", rows[2].precipPercent)
        assertEquals("NE 20 gusts 40 km/h", rows[2].wind)
    }
}
