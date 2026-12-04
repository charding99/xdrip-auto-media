package com.xdrip.automedia

import android.graphics.*
import kotlin.math.max

object GlucoseGraphRenderer {

    internal const val SIZE = 600f
    internal const val BG_COLOR = 0xFF0D1117.toInt()
    internal const val CARD_COLOR = 0xFF161B22.toInt()
    internal const val GREEN = 0xFF3FB950.toInt()
    internal const val AMBER = 0xFFD29922.toInt()
    internal const val RED = 0xFFF85149.toInt()
    internal const val TEXT_PRIMARY = 0xFFD8DEE9.toInt()   // Very light cool grey
    internal const val TEXT_MUTED = 0xFFB8C2CC.toInt()     // Soft light grey for labels
    internal const val GRID_LINE = 0xFF3B434E.toInt()

    fun render(state: DashboardState, timeframe: Timeframe): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE.toInt(), SIZE.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BG_COLOR)

        if (timeframe == Timeframe.TWO_HOUR_COMPACT) {
            renderCompact2to1(canvas, state)
            return bitmap
        }

        // Standard full-height 600x600 layout for 2h Simple, 2h, 4h, and 24h
        val pad = 16f
        val topZoneBottom = SIZE * 0.35f
        val graphZoneTop = topZoneBottom + 10f

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD_COLOR }

        canvas.drawRoundRect(RectF(pad, pad, SIZE - pad, topZoneBottom), 20f, 20f, cardPaint)
        canvas.drawRoundRect(RectF(pad, graphZoneTop, SIZE - pad, SIZE - pad), 20f, 20f, cardPaint)

        if (!state.connected || state.latest == null) {
            drawWaitingState(canvas, state.connected, SIZE / 2f)
            return bitmap
        }

        if (timeframe == Timeframe.TWENTY_FOUR_HOURS) {
            draw24hHeader(canvas, state, pad, topZoneBottom)
        } else {
            drawCurrentReadoutHeader(canvas, state, timeframe, pad, topZoneBottom)
        }

        GlucoseCurvePainter.drawSmoothGraph(canvas, state, timeframe, pad, graphZoneTop, SIZE - pad)
        return bitmap
    }

    // 2:1 centered safe-zone layout (y = 145..445) for short stacked Coolwalk media cards
    private fun renderCompact2to1(canvas: Canvas, state: DashboardState) {
        val pad = 16f
        val safeTop = 145f
        val safeBottom = 445f
        val headerBottom = safeTop + 66f
        val graphTop = headerBottom + 8f

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD_COLOR }
        canvas.drawRoundRect(RectF(pad, safeTop, SIZE - pad, headerBottom), 16f, 16f, cardPaint)
        canvas.drawRoundRect(RectF(pad, graphTop, SIZE - pad, safeBottom), 16f, 16f, cardPaint)

        if (!state.connected || state.latest == null) {
            drawWaitingState(canvas, state.connected, (safeTop + safeBottom) / 2f)
            return
        }

        val latest = state.latest
        val statusColor = colorForGlucose(latest.sgvMgdl, state.settings)
        val baselineY = safeTop + 47f

        val valueText = state.formatValue(latest.sgvMgdl)
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusColor
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valX = pad + 18f
        canvas.drawText(valueText, valX, baselineY, valPaint)
        val valWidth = valPaint.measureText(valueText)

        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusColor
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val arrowStr = state.directionArrow(latest.direction)
        val arrowX = valX + valWidth + 10f
        canvas.drawText(arrowStr, arrowX, baselineY - 2f, infoPaint)

        val deltaText = state.formatSignedDelta(latest.deltaMgdl)
        val deltaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(deltaText, arrowX + infoPaint.measureText(arrowStr) + 10f, baselineY - 3f, deltaPaint)

        val ageMinutes = max(0L, (System.currentTimeMillis() - latest.timestampMs) / 60_000L)
        val isStale = ageMinutes > 10
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isStale) RED else TEXT_MUTED
            textSize = 21f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("${ageMinutes}m ago • 2h Compact", SIZE - pad - 18f, baselineY - 5f, rightPaint)

        GlucoseCurvePainter.drawSmoothGraph(canvas, state, Timeframe.TWO_HOUR_COMPACT, pad, graphTop, safeBottom)
    }

    private fun drawWaitingState(canvas: Canvas, connected: Boolean, centerY: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 28f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val msg = if (connected) "Waiting for CGM readings..." else "xDrip+ Web Service Offline"
        canvas.drawText(msg, SIZE / 2f, centerY, paint)
    }

    private fun drawCurrentReadoutHeader(
        canvas: Canvas,
        state: DashboardState,
        timeframe: Timeframe,
        pad: Float,
        topBottom: Float
    ) {
        val latest = state.latest ?: return
        val statusColor = colorForGlucose(latest.sgvMgdl, state.settings)
        val centerY = (pad + topBottom) / 2f

        val valueText = state.formatValue(latest.sgvMgdl)
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusColor
            textSize = 96f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valX = pad + 24f
        val valY = centerY + 34f
        canvas.drawText(valueText, valX, valY, valPaint)
        val valWidth = valPaint.measureText(valueText)

        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusColor
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val arrowX = valX + valWidth + 16f
        canvas.drawText(state.directionArrow(latest.direction), arrowX, centerY - 2f, arrowPaint)

        val deltaText = state.formatSignedDelta(latest.deltaMgdl)
        val deltaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(deltaText, arrowX, centerY + 34f, deltaPaint)

        val ageMinutes = max(0L, (System.currentTimeMillis() - latest.timestampMs) / 60_000L)
        val isStale = ageMinutes > 10
        val ageText = "${ageMinutes}m ago"

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isStale) RED else 0xFF21262D.toInt()
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 24f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val badgeW = 128f
        val badgeH = 42f
        val badgeRight = SIZE - pad - 20f
        val badgeLeft = badgeRight - badgeW
        val badgeTop = pad + 22f
        canvas.drawRoundRect(
            RectF(badgeLeft, badgeTop, badgeRight, badgeTop + badgeH),
            21f, 21f, badgePaint
        )
        canvas.drawText(ageText, (badgeLeft + badgeRight) / 2f, badgeTop + 29f, badgeTextPaint)

        val modePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 24f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("Window: ${timeframe.label}", badgeRight, topBottom - 22f, modePaint)
    }

    private fun draw24hHeader(
        canvas: Canvas,
        state: DashboardState,
        pad: Float,
        topBottom: Float
    ) {
        val stats = state.stats24h
        val colWidth = (SIZE - pad * 2) / 3f
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 22f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 54f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val labelY = pad + 48f
        val numY = topBottom - 34f

        val c1 = pad + colWidth * 0.5f
        canvas.drawText("24H AVG", c1, labelY, labelPaint)
        canvas.drawText(stats.avgDisplay, c1, numY, numPaint)

        val c2 = pad + colWidth * 1.5f
        canvas.drawText("IN RANGE", c2, labelY, labelPaint)
        numPaint.color = if (stats.tirPercent >= 70) GREEN else AMBER
        canvas.drawText("${stats.tirPercent}%", c2, numY, numPaint)

        val c3 = pad + colWidth * 2.5f
        numPaint.color = TEXT_PRIMARY
        canvas.drawText("EST. A1C", c3, labelY, labelPaint)
        canvas.drawText(stats.gmiPercent, c3, numY, numPaint)
    }

    internal fun colorForGlucose(mgdl: Double, settings: XdripSettings): Int {
        return when {
            mgdl < settings.lowThresholdMgdl -> RED
            mgdl > settings.highThresholdMgdl -> AMBER
            else -> GREEN
        }
    }
}
