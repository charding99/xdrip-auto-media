package com.xdrip.automedia

import android.net.Uri
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import kotlin.math.max

object MediaBrowseBuilder {

    private const val AUTHORITY = "content://com.xdrip.automedia.icons"

    fun buildMenuItems(state: DashboardState): MutableList<MediaBrowserCompat.MediaItem> {
        val latest = state.latest
        val s2 = state.stats2h
        val s4 = state.stats4h
        val s24 = state.stats24h

        val liveSubtitle: String = if (!state.connected || latest == null) {
            if (state.connected) "Waiting for CGM readings..." else "xDrip+ Web Service Offline"
        } else {
            val valStr = state.formatValue(latest.sgvMgdl)
            val arrow = state.directionArrow(latest.direction)
            val delta = state.formatSignedDelta(latest.deltaMgdl)
            val ageMin = max(0L, (System.currentTimeMillis() - latest.timestampMs) / 60_000L)
            "$valStr $arrow ($delta) \u2022 ${ageMin}m ago"
        }

        return mutableListOf(
            buildItem("v3_2h_simple", "2h Simple", liveSubtitle, "LIVE"),
            buildItem("v3_2h_compact", "2h Compact", "Stacked split-screen graph (2:1)", "2:1"),
            buildItem("v3_2h", "2-Hour Graph and Stats", "Avg ${s2.avgDisplay} \u2022 TIR ${s2.tirPercent}% \u2022 GMI ${s2.gmiPercent}", "2H"),
            buildItem("v3_4h", "4-Hour Graph and Stats", "Avg ${s4.avgDisplay} \u2022 TIR ${s4.tirPercent}% \u2022 GMI ${s4.gmiPercent}", "4H"),
            buildItem("v3_24h", "24-Hour Graph and Stats", "Avg ${s24.avgDisplay} \u2022 TIR ${s24.tirPercent}% \u2022 GMI ${s24.gmiPercent} \u2022 7d ${state.tir7d}%", "24H")
        )
    }

    private fun buildItem(id: String, title: String, subtitle: String, badgeKey: String): MediaBrowserCompat.MediaItem {
        val iconUri = Uri.parse("$AUTHORITY/$badgeKey")
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconUri(iconUri)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE)
    }
}
