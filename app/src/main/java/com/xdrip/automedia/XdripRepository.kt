package com.xdrip.automedia

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object XdripRepository {
    private const val BASE_URL = "http://127.0.0.1:17580"
    private const val THIRTY_MIN_MS = 30L * 60_000L

    private val fetchMutex = Mutex()
    private var lastFetchCompletedMs: Long = 0L

    private var cachedSettings: XdripSettings? = null
    private var last7dFetchMs: Long = 0L
    private var cachedTir3d: Int = 0
    private var cachedTir7d: Int = 0
    var lastGoodState: DashboardState? = null

    suspend fun fetchDashboardState(forceFullRefresh: Boolean = false): DashboardState = fetchMutex.withLock {
        val now = System.currentTimeMillis()
        // If another caller just completed a fetch within the last 3 seconds, reuse it
        if (!forceFullRefresh && (now - lastFetchCompletedMs) < 3_000L && lastGoodState != null) {
            return@withLock lastGoodState!!
        }

        withContext(Dispatchers.IO) {
            try {
                val settings = if (forceFullRefresh || cachedSettings == null) {
                    parseSettings(fetchUrl("$BASE_URL/status.json")).also { cachedSettings = it }
                } else {
                    cachedSettings!!
                }

                val need7dRefresh = forceFullRefresh || (now - last7dFetchMs >= THIRTY_MIN_MS) || last7dFetchMs == 0L
                val count = if (need7dRefresh) 2016 else 288
                val readings = parseReadings(fetchUrl("$BASE_URL/sgv.json?count=$count"))

                if (readings.isEmpty()) {
                    return@withContext DashboardState(connected = true, settings = settings)
                }

                if (need7dRefresh) {
                    val ms3d = 3L * 24L * 3600_000L
                    val ms7d = 7L * 24L * 3600_000L
                    cachedTir3d = computeTir(readings.filter { now - it.timestampMs <= ms3d }, settings)
                    cachedTir7d = computeTir(readings.filter { now - it.timestampMs <= ms7d }, settings)
                    last7dFetchMs = now
                }

                val ms2h = 2L * 3600_000L
                val ms4h = 4L * 3600_000L
                val ms24h = 24L * 3600_000L
                val readings24h = readings.filter { now - it.timestampMs <= ms24h }

                val state = DashboardState(
                    connected = true,
                    settings = settings,
                    latest = readings.first(),
                    readings7d = readings24h,
                    stats2h = computeStats(readings24h.filter { now - it.timestampMs <= ms2h }, settings),
                    stats4h = computeStats(readings24h.filter { now - it.timestampMs <= ms4h }, settings),
                    stats24h = computeStats(readings24h, settings),
                    tir3d = cachedTir3d,
                    tir7d = cachedTir7d
                )
                lastGoodState = state
                lastFetchCompletedMs = System.currentTimeMillis()
                state
            } catch (e: Exception) {
                DashboardState(connected = false)
            }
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

        if (isMmol && high < 35.0) {
            low *= 18.0182
            high *= 18.0182
        }

        return XdripSettings(isMmol = isMmol, lowThresholdMgdl = low, highThresholdMgdl = high)
    }

    private fun parseReadings(raw: String): List<GlucoseReading> {
        val arr = JSONArray(raw)
        val list = ArrayList<GlucoseReading>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val sgv = item.optDouble("sgv", Double.NaN)
            val date = item.optLong("date", 0L)
            if (!sgv.isNaN() && date > 0L) {
                val delta = if (item.has("delta") && !item.isNull("delta")) item.optDouble("delta") else null
                list.add(GlucoseReading(date, sgv, item.optString("direction", "Flat"), delta))
            }
        }
        val sorted = list.sortedByDescending { it.timestampMs }
        return sorted.mapIndexed { idx, r ->
            if (r.deltaMgdl != null) r
            else if (idx + 1 < sorted.size && (r.timestampMs - sorted[idx + 1].timestampMs) <= 10 * 60_000L) {
                r.copy(deltaMgdl = r.sgvMgdl - sorted[idx + 1].sgvMgdl)
            } else r
        }
    }

    private fun computeTir(list: List<GlucoseReading>, settings: XdripSettings): Int {
        if (list.isEmpty()) return 0
        val inRange = list.count { it.sgvMgdl >= settings.lowThresholdMgdl && it.sgvMgdl <= settings.highThresholdMgdl }
        return Math.round((inRange * 100.0) / list.size).toInt()
    }

    private fun computeStats(list: List<GlucoseReading>, settings: XdripSettings): PeriodStats {
        if (list.isEmpty()) return PeriodStats("--", 0, "--")
        val avgMgdl = list.map { it.sgvMgdl }.average()
        val tir = computeTir(list, settings)
        val gmi = 3.31 + (0.02392 * avgMgdl)
        val avgDisplay = if (settings.isMmol) String.format("%.1f", avgMgdl / 18.0182) else Math.round(avgMgdl).toString()
        return PeriodStats(avgDisplay, tir, String.format("%.1f%%", gmi))
    }
}
