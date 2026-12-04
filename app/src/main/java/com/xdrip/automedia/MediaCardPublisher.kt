package com.xdrip.automedia

import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

object MediaCardPublisher {

    private var lastRenderedSignature: String = ""

    fun resetCache() {
        lastRenderedSignature = ""
    }

    fun publish(
        mediaSession: MediaSessionCompat,
        scope: CoroutineScope,
        state: DashboardState,
        timeframe: Timeframe,
        pulsePlaying: Boolean,
        forceRender: Boolean
    ) {
        val latest = state.latest
        val ageMin = if (latest != null) max(0L, (System.currentTimeMillis() - latest.timestampMs) / 60_000L) else -1L
        val signature = "${state.connected}_${latest?.timestampMs}_${ageMin}_${timeframe.name}"

        if (!forceRender && signature == lastRenderedSignature) return
        lastRenderedSignature = signature

        val titleLine: String
        val subtitleLine: String

        if (!state.connected || latest == null) {
            titleLine = if (state.connected) "Waiting for CGM data..." else "xDrip+ Web Service Offline"
            subtitleLine = "Enable Local Web Services in xDrip+ [${timeframe.label}]"
        } else if (timeframe == Timeframe.TWO_HOUR_SIMPLE || timeframe == Timeframe.TWO_HOUR_COMPACT) {
            titleLine = ""
            subtitleLine = ""
        } else {
            val valStr = state.formatValue(latest.sgvMgdl)
            val arrow = state.directionArrow(latest.direction)
            val delta = state.formatSignedDelta(latest.deltaMgdl)

            titleLine = "$valStr $arrow ($delta) • ${ageMin}m ago [${timeframe.label}]"
            subtitleLine = when (timeframe) {
                Timeframe.TWO_HOURS -> "2h Avg: ${state.stats2h.avgDisplay} • TIR: ${state.stats2h.tirPercent}% • GMI: ${state.stats2h.gmiPercent}"
                Timeframe.FOUR_HOURS -> "4h Avg: ${state.stats4h.avgDisplay} • TIR: ${state.stats4h.tirPercent}% • GMI: ${state.stats4h.gmiPercent}"
                Timeframe.TWENTY_FOUR_HOURS -> "3d TIR: ${state.tir3d}%  •  7d TIR: ${state.tir7d}%"
                else -> ""
            }
        }

        val bitmap = GlucoseGraphRenderer.render(state, timeframe)
        val metadata = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, "xdrip_card_${System.currentTimeMillis()}")
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, titleLine)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitleLine)
            .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bitmap)
            .build()
        mediaSession.setMetadata(metadata)

        val actions = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID

        if (pulsePlaying) {
            mediaSession.setPlaybackState(
                PlaybackStateCompat.Builder().setActions(actions).setState(PlaybackStateCompat.STATE_PLAYING, 0L, 1.0f).build()
            )
            scope.launch {
                delay(350L)
                mediaSession.setPlaybackState(
                    PlaybackStateCompat.Builder().setActions(actions).setState(PlaybackStateCompat.STATE_PAUSED, 0L, 0f).build()
                )
            }
        } else {
            mediaSession.setPlaybackState(
                PlaybackStateCompat.Builder().setActions(actions).setState(PlaybackStateCompat.STATE_PAUSED, 0L, 0f).build()
            )
        }
    }
}
