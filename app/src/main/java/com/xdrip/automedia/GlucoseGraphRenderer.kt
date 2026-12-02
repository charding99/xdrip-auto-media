package com.xdrip.automedia

import android.graphics.*
import kotlin.math.max

object GlucoseGraphRenderer {

    internal const val SIZE = 600f
    internal const val BG_COLOR = 0xFF101622.toInt()
    internal const val CARD_COLOR = 0xFF1E2738.toInt()
    internal const val GREEN = 0xFF4CE865.toInt()
    internal const val AMBER = 0xFFFFBE2E.toInt()
    internal const val RED = 0xFFFF5C57.toInt()
    internal const val TEXT_PRIMARY = 0xFFFFFFFF.toInt()
    internal const val TEXT_MUTED = 0xFFD0D7DE.toInt()
    internal const val GRID_LINE = 0xFF58657A.toInt()

    fun render(state: DashboardState, timeframe: Timeframe): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE.toInt(), SIZE.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BG_COLOR)

        val pad = 14f
        val topZoneBottom = SIZE * 0.35f
        val graphZoneTop = topZoneBottom + 10f

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD_COLOR }

        canvas.drawRoundRect(RectF(pad, pad, SIZE - pad, topZoneBottom), 20f, 20f, cardPaint)
        canvas.drawRoundRect(RectF(pad, graphZoneTop, SIZE - pad, SIZE - pad), 20f, 20f, cardPaint)

        if (!state.connected || state.latest == null) {
            drawWaitingState(canvas, state.connected)
            return bitmap
        }

        if (timeframe == Timeframe.TWENTY_FOUR_HOURS) {
            draw24hHeader(canvas, state, pad, topZoneBottom)
        } else {
            drawLiveHeader(canvas, state, timeframe, pad, topZoneBottom)
        }

        GlucoseCurvePainter.drawSmoothGraph(canvas, state, timeframe, pad, graphZoneTop, SIZE - pad)
        return bitmap
    }

    private fun drawWaitingState(canvas: Canvas, connected: Boolean) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 30f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val msg = if (connected) "Waiting for CGM readings..." else "xDrip+ Web Service Offline"
        canvas.drawText(msg, SIZE / 2f, SIZE / 2f, paint)
    }

    private fun drawLiveHeader(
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
            textSize = 100f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valX = pad + 22f
        val valY = centerY + 35f
        canvas.drawText(valueText, valX, valY, valPaint)
        val valWidth = valPaint.measureText(valueText)

        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusColor
            textSize = 56f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val arrowX = valX + valWidth + 16f
        canvas.drawText(state.directionArrow(latest.direction), arrowX, centerY - 2f, arrowPaint)

        val deltaText = state.formatSignedDelta(latest.deltaMgdl)
        val deltaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(deltaText, arrowX, centerY + 35f, deltaPaint)

        val ageMinutes = max(0L, (System.currentTimeMillis() - latest.timestampMs) / 60_000L)
        val isStale = ageMinutes > 10
        val ageText = "${ageMinutes}m ago"

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isStale) RED else 0xFF2D3A4F.toInt()
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 25f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val badgeW = 132f
        val badgeH = 44f
        val badgeRight = SIZE - pad - 18f
        val badgeLeft = badgeRight - badgeW
        val badgeTop = pad + 20f
        canvas.drawRoundRect(
            RectF(badgeLeft, badgeTop, badgeRight, badgeTop + badgeH),
            22f, 22f, badgePaint
        )
        canvas.drawText(ageText, (badgeLeft + badgeRight) / 2f, badgeTop + 30f, badgeTextPaint)

        val modePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 25f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("Window: ${timeframe.label}", badgeRight, topBottom - 20f, modePaint)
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
            textSize = 23f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 56f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val labelY = pad + 48f
        val numY = topBottom - 32f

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
