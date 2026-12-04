package com.xdrip.automedia

enum class Timeframe(val label: String, val hours: Int) {
    TWO_HOUR_SIMPLE("2h Simple", 2),
    TWO_HOUR_COMPACT("2h Compact", 2),
    TWO_HOURS("2h", 2),
    FOUR_HOURS("4h", 4),
    TWENTY_FOUR_HOURS("24h", 24);

    fun next(): Timeframe = when (this) {
        TWO_HOUR_SIMPLE -> TWO_HOUR_COMPACT
        TWO_HOUR_COMPACT -> TWO_HOURS
        TWO_HOURS -> FOUR_HOURS
        FOUR_HOURS -> TWENTY_FOUR_HOURS
        TWENTY_FOUR_HOURS -> TWO_HOUR_SIMPLE
    }
}

data class GlucoseReading(
    val timestampMs: Long,
    val sgvMgdl: Double,
    val direction: String,
    val deltaMgdl: Double?
)

data class XdripSettings(
    val isMmol: Boolean = false,
    val lowThresholdMgdl: Double = 70.0,
    val highThresholdMgdl: Double = 180.0
)

data class PeriodStats(
    val avgDisplay: String,
    val tirPercent: Int,
    val gmiPercent: String
)

data class DashboardState(
    val connected: Boolean = false,
    val settings: XdripSettings = XdripSettings(),
    val latest: GlucoseReading? = null,
    val readings7d: List<GlucoseReading> = emptyList(),
    val stats2h: PeriodStats = PeriodStats("--", 0, "--"),
    val stats4h: PeriodStats = PeriodStats("--", 0, "--"),
    val stats24h: PeriodStats = PeriodStats("--", 0, "--"),
    val tir3d: Int = 0,
    val tir7d: Int = 0
) {
    fun formatValue(mgdl: Double): String {
        return if (settings.isMmol) String.format("%.1f", mgdl / 18.0182)
        else Math.round(mgdl).toString()
    }

    fun formatSignedDelta(deltaMgdl: Double?): String {
        if (deltaMgdl == null) return ""
        return if (settings.isMmol) {
            val mmol = deltaMgdl / 18.0182
            val sign = if (mmol >= 0) "+" else ""
            String.format("%s%.1f", sign, mmol)
        } else {
            val rounded = Math.round(deltaMgdl)
            val sign = if (rounded >= 0) "+" else ""
            "$sign$rounded"
        }
    }

    fun directionArrow(dir: String?): String = when (dir) {
        "DoubleUp" -> "⇈"
        "SingleUp" -> "↑"
        "FortyFiveUp" -> "↗"
        "Flat" -> "→"
        "FortyFiveDown" -> "↘"
        "SingleDown" -> "↓"
        "DoubleDown" -> "⇊"
        else -> "→"
    }
}
