package com.xdrip.automedia

import android.graphics.*
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import kotlin.math.max

object MediaBrowseBuilder {

    fun buildMenuItems(state: DashboardState): MutableList<MediaBrowserCompat.MediaItem> {
        val latest = state.latest
        val s2 = state.stats2h
        val s4 = state.stats4h
        val s24 = state.stats24h

        val liveSummaryTitle: String
        val liveStatusColor: Int
        if (!state.connected || latest == null) {
            liveSummaryTitle = if (state.connected) "Waiting for CGM..." else "xDrip+ Offline"
            liveStatusColor = 0xFFD8DEE9.toInt()
        } else {
            val valStr = state.formatValue(latest.sgvMgdl)
            val arrow = state.directionArrow(latest.direction)
            val delta = state.formatSignedDelta(latest.deltaMgdl)
            val ageMin = max(0L, (System.currentTimeMillis() - latest.timestampMs) / 60_000L)
            liveSummaryTitle = "$valStr $arrow ($delta) • ${ageMin}m ago"
            liveStatusColor = GlucoseGraphRenderer.colorForGlucose(latest.sgvMgdl, state.settings)
        }

        val liveBadgeText = if (latest != null && state.connected) state.formatValue(latest.sgvMgdl) else "--"

        return mutableListOf(
            buildItem(
                id = "mode_2h_simple",
                title = liveSummaryTitle,
                subtitle = "2h Simple • Current Reading & Graph",
                icon = renderBadge(liveBadgeText, liveStatusColor)
            ),
            buildItem(
                id = "mode_2h",
                title = "2h Graph • 2h Avg: ${s2.avgDisplay}",
                subtitle = "In Range: ${s2.tirPercent}% • Est. A1C: ${s2.gmiPercent}",
                icon = renderBadge("2H", 0xFF3FB950.toInt())
            ),
            buildItem(
                id = "mode_4h",
                title = "4h Graph • 4h Avg: ${s4.avgDisplay}",
                subtitle = "In Range: ${s4.tirPercent}% • Est. A1C: ${s4.gmiPercent}",
                icon = renderBadge("4H", 0xFF3FB950.toInt())
            ),
            buildItem(
                id = "mode_24h",
                title = "24h Summary • TIR: ${s24.tirPercent}% • GMI: ${s24.gmiPercent}",
                subtitle = "3-Day TIR: ${state.tir3d}% • 7-Day TIR: ${state.tir7d}%",
                icon = renderBadge("24H", 0xFF3FB950.toInt())
            )
        )
    }

    private fun buildItem(id: String, title: String, subtitle: String, icon: Bitmap): MediaBrowserCompat.MediaItem {
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconBitmap(icon)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE)
    }

    private fun renderBadge(label: String, accentColor: Int): Bitmap {
        val size = 160
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF161B22.toInt() }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        val rect = RectF(6f, 6f, size - 6f, size - 6f)
        canvas.drawRoundRect(rect, 28f, 28f, bgPaint)
        canvas.drawRoundRect(rect, 28f, 28f, borderPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = if (label.length >= 4) 44f else 54f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val textY = (size / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
        canvas.drawText(label, size / 2f, textY, textPaint)
        return bmp
    }
}
