package com.xdrip.automedia

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object XdripRepository {
    private const val BASE_URL = "http://127.0.0.1:17580"

    suspend fun fetchDashboardState(): DashboardState = withContext(Dispatchers.IO) {
        try {
            val statusJson = fetchUrl("$BASE_URL/status.json")
            val sgvJson = fetchUrl("$BASE_URL/sgv.json?count=2016")

            val settings = parseSettings(statusJson)
            val readings = parseReadings(sgvJson)

            if (readings.isEmpty()) {
                return@withContext DashboardState(connected = true, settings = settings)
            }

            val latest = readings.first()
            val now = System.currentTimeMillis()
            val ms24h = 24L * 60 * 60 * 1000
            val ms3d = 3L * ms24h
            val ms7d = 7L * ms24h

            val list24h = readings.filter { now - it.timestampMs <= ms24h }
            val list3d = readings.filter { now - it.timestampMs <= ms3d }
            val list7d = readings.filter { now - it.timestampMs <= ms7d }

            val stats24h = computeStats(list24h, settings)
            val tir3d = computeTir(list3d, settings)
            val tir7d = computeTir(list7d, settings)

            DashboardState(
                connected = true,
                settings = settings,
                latest = latest,
                readings7d = readings,
                stats24h = stats24h,
                tir3d = tir3d,
                tir7d = tir7d
            )
        } catch (e: Exception) {
            DashboardState(connected = false)
        }
    }

    private fun fetchUrl(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 2500
            readTimeout = 3500
            requestMethod = "GET"
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    private fun parseSettings(raw: String): XdripSettings {
        val obj = JSONObject(raw)
        val settingsObj = obj.optJSONObject("settings") ?: return XdripSettings()
        val units = settingsObj.optString("units", "mgdl").lowercase()
        val isMmol = units.contains("mmol")

        val thresholds = settingsObj.optJSONObject("thresholds")
        var low = thresholds?.optDouble("bgLow", 70.0) ?: 70.0
        var high = thresholds?.optDouble("bgHigh", 180.0) ?: 180.0

        // Normalize to mg/dL internally if xDrip reports thresholds in mmol/L
        if (isMmol && high < 35.0) {
            low *= 18.0182
            high *= 18.0182
        }

        return XdripSettings(
            isMmol = isMmol,
            lowThresholdMgdl = low,
            highThresholdMgdl = high
        )
    }

    private fun parseReadings(raw: String): List<GlucoseReading> {
        val arr = JSONArray(raw)
        val list = ArrayList<GlucoseReading>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val sgv = item.optDouble("sgv", Double.NaN)
            val date = item.optLong("date", 0L)
            if (!sgv.isNaN() && date > 0L) {
                val delta = if (item.has("delta") && !item.isNull("delta")) {
                    item.optDouble("delta")
                } else {
                    null
                }
                list.add(
                    GlucoseReading(
                        timestampMs = date,
                        sgvMgdl = sgv,
                        direction = item.optString("direction", "Flat"),
                        deltaMgdl = delta
                    )
                )
            }
        }
        // Sort newest first, compute missing deltas from adjacent points if needed
        val sorted = list.sortedByDescending { it.timestampMs }
        return sorted.mapIndexed { idx, r ->
            if (r.deltaMgdl != null) r
            else if (idx + 1 < sorted.size && (r.timestampMs - sorted[idx + 1].timestampMs) <= 10 * 60_000L) {
                r.copy(deltaMgdl = r.sgvMgdl - sorted[idx + 1].sgvMgdl)
            } else {
                r
            }
        }
    }

    private fun computeTir(list: List<GlucoseReading>, settings: XdripSettings): Int {
        if (list.isEmpty()) return 0
        val inRange = list.count {
            it.sgvMgdl >= settings.lowThresholdMgdl && it.sgvMgdl <= settings.highThresholdMgdl
        }
        return Math.round((inRange * 100.0) / list.size).toInt()
    }

    private fun computeStats(list: List<GlucoseReading>, settings: XdripSettings): PeriodStats {
        if (list.isEmpty()) return PeriodStats("--", 0, "--")
        val avgMgdl = list.map { it.sgvMgdl }.average()
        val tir = computeTir(list, settings)
        // Standard GMI formula: 3.31 + (0.02392 * mean_glucose_mgdl)
        val gmi = 3.31 + (0.02392 * avgMgdl)
        val avgDisplay = if (settings.isMmol) {
            String.format("%.1f", avgMgdl / 18.0182)
        } else {
            Math.round(avgMgdl).toString()
        }
        return PeriodStats(
            avgDisplay = avgDisplay,
            tirPercent = tir,
            gmiPercent = String.format("%.1f%%", gmi)
        )
    }
}
