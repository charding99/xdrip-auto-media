package com.xdrip.automedia

import android.net.Uri
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import kotlin.math.max

object MediaBrowseBuilder {

    private const val AUTHORITY = "content://com.xdrip.automedia.icons"

    fun buildStaticMenuItems(): MutableList<MediaBrowserCompat.MediaItem> {
        return mutableListOf(
            buildItem("v3_2h_simple", "2h Simple • Current Reading & Graph", "Streamlined graph & readout", "LIVE"),
            buildItem("v3_2h_compact", "2h Compact • Stacked Split-Screen View", "2:1 aspect layout for stacked cards", "2:1"),
            buildItem("v3_2h", "2-Hour Smooth Graph", "Live reading + 2h trend & stats", "2H"),
            buildItem("v3_4h", "4-Hour Smooth Graph", "Live reading + 4h trend & stats", "4H"),
            buildItem("v3_24h", "24-Hour Summary & Graph", "24h Avg, TIR %, GMI % + daily curve", "24H")
        )
    }

    fun buildMenuItems(state: DashboardState): MutableList<MediaBrowserCompat.MediaItem> {
        val latest = state.latest
        val s2 = state.stats2h
        val s4 = state.stats4h
        val s24 = state.stats24h

        val liveTitle: String = if (!state.connected || latest == null) {
            if (state.connected) "Waiting for CGM... [2h Simple]" else "xDrip+ Offline [2h Simple]"
        } else {
            val valStr = state.formatValue(latest.sgvMgdl)
            val arrow = state.directionArrow(latest.direction)
            val delta = state.formatSignedDelta(latest.deltaMgdl)
            val ageMin = max(0L, (System.currentTimeMillis() - latest.timestampMs) / 60_000L)
            "$valStr $arrow ($delta) • ${ageMin}m ago [Simple]"
        }

        return mutableListOf(
            buildItem("v3_2h_simple", liveTitle, "2h Simple • Current Reading & Graph", "LIVE"),
            buildItem("v3_2h_compact", "2h Compact • Stacked Split-Screen (2:1)", "Fits stacked right-hand media cards", "2:1"),
            buildItem("v3_2h", "2h: Avg ${s2.avgDisplay} • TIR ${s2.tirPercent}% • GMI ${s2.gmiPercent}", "2-Hour Smooth Graph", "2H"),
            buildItem("v3_4h", "4h: Avg ${s4.avgDisplay} • TIR ${s4.tirPercent}% • GMI ${s4.gmiPercent}", "4-Hour Smooth Graph", "4H"),
            buildItem("v3_24h", "24h: TIR ${s24.tirPercent}% • GMI ${s24.gmiPercent} • 7d ${state.tir7d}%", "24h Avg: ${s24.avgDisplay} • 3d TIR: ${state.tir3d}%", "24H")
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
