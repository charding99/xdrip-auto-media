package com.xdrip.automedia

import android.graphics.*
import kotlin.math.max
import kotlin.math.min

object GlucoseCurvePainter {

    fun drawSmoothGraph(
        canvas: Canvas,
        state: DashboardState,
        timeframe: Timeframe,
        pad: Float,
        top: Float,
        bottom: Float
    ) {
        val now = System.currentTimeMillis()
        val windowMs = timeframe.hours * 3600_000L
        val startMs = now - windowMs

        val points = state.readings7d
            .filter { it.timestampMs in startMs..now }
            .sortedBy { it.timestampMs }

        val isCompact = timeframe == Timeframe.TWO_HOUR_COMPACT
        val plotLeft = pad + 64f
        val plotRight = GlucoseGraphRenderer.SIZE - pad - 24f
        val plotTop = top + (if (isCompact) 14f else 28f)
        val plotBottom = bottom - (if (isCompact) 30f else 44f)
        val plotW = plotRight - plotLeft
        val plotH = plotBottom - plotTop

        val lowThresh = state.settings.lowThresholdMgdl
        val highThresh = state.settings.highThresholdMgdl

        val dataMin = points.minOfOrNull { it.sgvMgdl } ?: lowThresh
        val dataMax = points.maxOfOrNull { it.sgvMgdl } ?: highThresh

        val yMin = min(lowThresh - 20.0, dataMin - 15.0).coerceAtLeast(35.0)
        val yMax = max(highThresh + 30.0, dataMax + 20.0)

        fun mapX(ts: Long): Float {
            val ratio = (ts - startMs).toFloat() / windowMs.toFloat()
            return plotLeft + ratio.coerceIn(0f, 1f) * plotW
        }

        fun mapY(mgdl: Double): Float {
            val ratio = ((mgdl - yMin) / (yMax - yMin)).toFloat()
            return plotBottom - ratio.coerceIn(0f, 1f) * plotH
        }

        // Lighter, brighter shaded target range band
        val yHigh = mapY(highThresh)
        val yLow = mapY(lowThresh)
        val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x3856D364 }
        canvas.drawRect(plotLeft, yHigh, plotRight, yLow, bandPaint)

        // Dashed Threshold Lines & Mid Grid Line
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GlucoseGraphRenderer.GRID_LINE
            strokeWidth = 2f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        canvas.drawLine(plotLeft, yHigh, plotRight, yHigh, dashPaint)
        canvas.drawLine(plotLeft, yLow, plotRight, yLow, dashPaint)

        val midGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF262C36.toInt()
            strokeWidth = 1.5f
        }
        canvas.drawLine(plotLeft, (yHigh + yLow) / 2f, plotRight, (yHigh + yLow) / 2f, midGridPaint)

        // Very Light Grey Y-Axis Labels
        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GlucoseGraphRenderer.TEXT_MUTED
            textSize = if (isCompact) 18f else 20f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(state.formatValue(highThresh), plotLeft - 10f, yHigh + 6f, axisPaint)
        canvas.drawText(state.formatValue(lowThresh), plotLeft - 10f, yLow + 6f, axisPaint)

        // Very Light Grey X-Axis Time Ticks
        val xTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GlucoseGraphRenderer.TEXT_MUTED
            textSize = if (isCompact) 17f else 20f
        }
        val labels = when (timeframe) {
            Timeframe.TWO_HOUR_SIMPLE, Timeframe.TWO_HOUR_COMPACT, Timeframe.TWO_HOURS ->
                listOf("-2h", "-1h 20m", "-40m", "Now")
            Timeframe.FOUR_HOURS -> listOf("-4h", "-2h 40m", "-1h 20m", "Now")
            Timeframe.TWENTY_FOUR_HOURS -> listOf("-24h", "-16h", "-8h", "Now")
        }
        val tickY = bottom - (if (isCompact) 8f else 14f)
        for (i in 0..3) {
            val tickX = plotLeft + (plotW / 3f) * i
            xTickPaint.textAlign = when (i) {
                0 -> Paint.Align.LEFT
                3 -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            canvas.drawText(labels[i], tickX, tickY, xTickPaint)
        }

        if (points.isEmpty()) return

        // Break curve cleanly if gap > 15 minutes
        val segments = mutableListOf<List<GlucoseReading>>()
        var currentSeg = mutableListOf<GlucoseReading>()
        for (pt in points) {
            if (currentSeg.isNotEmpty() && (pt.timestampMs - currentSeg.last().timestampMs) > 15 * 60_000L) {
                segments.add(currentSeg)
                currentSeg = mutableListOf()
            }
            currentSeg.add(pt)
        }
        if (currentSeg.isNotEmpty()) segments.add(currentSeg)

        // Slightly larger smooth curve + soft outer halo (Zero intermediate dots)
        val strokeW = when {
            isCompact -> 5.8f
            timeframe == Timeframe.TWENTY_FOUR_HOURS -> 5.0f
            else -> 6.8f
        }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 1.9f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        for (seg in segments) {
            if (seg.size < 2) continue
            val coords = seg.map { PointF(mapX(it.timestampMs), mapY(it.sgvMgdl)) }
            for (i in 0 until coords.size - 1) {
                val p0 = if (i > 0) coords[i - 1] else coords[i]
                val p1 = coords[i]
                val p2 = coords[i + 1]
                val p3 = if (i + 2 < coords.size) coords[i + 2] else coords[i + 1]

                val cp1x = p1.x + (p2.x - p0.x) / 6f
                val cp1y = p1.y + (p2.y - p0.y) / 6f
                val cp2x = p2.x - (p3.x - p1.x) / 6f
                val cp2y = p2.y - (p3.y - p1.y) / 6f

                val c1 = GlucoseGraphRenderer.colorForGlucose(seg[i].sgvMgdl, state.settings)
                val c2 = GlucoseGraphRenderer.colorForGlucose(seg[i + 1].sgvMgdl, state.settings)

                val haloC1 = (c1 and 0x00FFFFFF) or 0x26000000
                val haloC2 = (c2 and 0x00FFFFFF) or 0x26000000

                haloPaint.shader = LinearGradient(
                    p1.x, p1.y, p2.x, p2.y,
                    haloC1, haloC2,
                    Shader.TileMode.CLAMP
                )
                linePaint.shader = LinearGradient(
                    p1.x, p1.y, p2.x, p2.y,
                    c1, c2,
                    Shader.TileMode.CLAMP
                )

                val segmentPath = Path().apply {
                    moveTo(p1.x, p1.y)
                    cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
                }
                canvas.drawPath(segmentPath, haloPaint)
                canvas.drawPath(segmentPath, linePaint)
            }
        }

        // Single Glowing Light-Grey Endpoint Marker at "Now"
        val lastPt = points.last()
        val nowX = mapX(lastPt.timestampMs)
        val nowY = mapY(lastPt.sgvMgdl)

        canvas.drawCircle(nowX, nowY, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44D8DEE9 })
        canvas.drawCircle(nowX, nowY, 6.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD8DEE9.toInt() })
    }
}
