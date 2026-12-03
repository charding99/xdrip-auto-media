package com.xdrip.automedia

import android.net.Uri
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import kotlin.math.max

object MediaBrowseBuilder {

    private const val PKG = "com.xdrip.automedia"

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
            buildItem(
                id = "mode_2h_simple",
                title = liveTitle,
                subtitle = "2h Simple • Current Reading & Graph",
                resId = R.drawable.ic_launcher_foreground
            ),
            buildItem(
                id = "mode_2h",
                title = "2h: Avg ${s2.avgDisplay} • TIR ${s2.tirPercent}% • GMI ${s2.gmiPercent}",
                subtitle = "2-Hour Smooth Graph",
                resId = R.drawable.ic_badge_2h
            ),
            buildItem(
                id = "mode_4h",
                title = "4h: Avg ${s4.avgDisplay} • TIR ${s4.tirPercent}% • GMI ${s4.gmiPercent}",
                subtitle = "4-Hour Smooth Graph",
                resId = R.drawable.ic_badge_4h
            ),
            buildItem(
                id = "mode_24h",
                title = "24h: TIR ${s24.tirPercent}% • GMI ${s24.gmiPercent} • 7d ${state.tir7d}%",
                subtitle = "24h Avg: ${s24.avgDisplay} • 3d TIR: ${state.tir3d}%",
                resId = R.drawable.ic_badge_24h
            )
        )
    }

    private fun buildItem(id: String, title: String, subtitle: String, resId: Int): MediaBrowserCompat.MediaItem {
        val iconUri = Uri.parse("android.resource://$PKG/$resId")
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIconUri(iconUri)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE)
    }
}
