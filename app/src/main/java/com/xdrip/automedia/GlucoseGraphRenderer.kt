package com.xdrip.automedia

import android.graphics.*

object GlucoseGraphRenderer {

    // internal const val SIZE = 600f
    // internal const val BG_COLOR = 0xFF0E121A.toInt()       // Glare-free dark charcoal
    // internal const val CARD_COLOR = 0xFF171E2C.toInt()     // Subtle dark slate card
    // internal const val GREEN = 0xFF3FB950.toInt()          // Balanced natural green
    // internal const val AMBER = 0xFFE3A024.toInt()          // Warm muted amber
    // internal const val RED = 0xFFF05252.toInt()            // Softened coral red
    // internal const val TEXT_PRIMARY = 0xFFCBD5E1.toInt()   // Soft cool grey for primary text
    // internal const val TEXT_MUTED = 0xFF94A3B8.toInt()     // Muted slate grey for axis labels
    // internal const val GRID_LINE = 0xFF475569.toInt()      // Subtle slate grid


    internal const val BG_COLOR = 0xFF2C3545.toInt()       // Pre-scrim slate (dims to deep #161B23)
    internal const val CARD_COLOR = 0xFF3B475C.toInt()     // Pre-scrim card (dims to rich #1E242E)
    internal const val GREEN = 0xFF5CE675.toInt()          // Vivid emerald (dims to comfortable green)
    internal const val AMBER = 0xFFFFCA45.toInt()          // Warm gold (dims to rich amber)
    internal const val RED = 0xFFFF6B6B.toInt()            // Bright coral (dims to natural red)
    internal const val TEXT_PRIMARY = 0xFFE2E8F0.toInt()   // Soft off-white (dims to cool silver-gray)
    internal const val TEXT_MUTED = 0xFFCBD5E1.toInt()     // Light slate (dims to readable medium-gray)
    internal const val GRID_LINE = 0xFF64748B.toInt()      // Crisp reference dashes
    
    fun render(state: DashboardState, timeframe: Timeframe): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE.toInt(), SIZE.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BG_COLOR)

        val pad = 14f
        // Keep the entire active graph inside the top 62% so it sits above Coolwalk's bottom scrim
        val activeBottom = SIZE * 0.62f

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD_COLOR }
        canvas.drawRoundRect(RectF(pad, pad, SIZE - pad, activeBottom), 20f, 20f, cardPaint)

        if (!state.connected || state.latest == null) {
            drawWaitingState(canvas, state.connected, activeBottom)
            return bitmap
        }

        // Compact top strip inside the clear upper zone
        val headerBottom = drawCompactTopStrip(canvas, state, timeframe, pad)

        // Smooth graph fills the rest of the upper 62% clear zone
        GlucoseCurvePainter.drawSmoothGraph(canvas, state, timeframe, pad, headerBottom, activeBottom)
        return bitmap
    }

    private fun drawWaitingState(canvas: Canvas, connected: Boolean, activeBottom: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 28f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val msg = if (connected) "Waiting for CGM readings..." else "xDrip+ Web Service Offline"
        canvas.drawText(msg, SIZE / 2f, activeBottom / 2f, paint)
    }

    private fun drawCompactTopStrip(
        canvas: Canvas,
        state: DashboardState,
        timeframe: Timeframe,
        pad: Float
    ): Float {
        val stripBottom = pad + 44f
        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_PRIMARY
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GREEN
            textSize = 24f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val s = state.stats24h
        val leftLabel = if (timeframe == Timeframe.TWENTY_FOUR_HOURS) {
            "Avg ${s.avgDisplay}  •  GMI ${s.gmiPercent}"
        } else {
            "TIR ${s.tirPercent}%  •  Avg ${s.avgDisplay}"
        }

        canvas.drawText(leftLabel, pad + 18f, pad + 30f, leftPaint)
        canvas.drawText(timeframe.label.uppercase(), SIZE - pad - 18f, pad + 30f, rightPaint)
        return stripBottom
    }

    internal fun colorForGlucose(mgdl: Double, settings: XdripSettings): Int {
        return when {
            mgdl < settings.lowThresholdMgdl -> RED
            mgdl > settings.highThresholdMgdl -> AMBER
            else -> GREEN
        }
    }
}
