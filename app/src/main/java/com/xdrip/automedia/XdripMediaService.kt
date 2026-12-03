package com.xdrip.automedia

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.MediaBrowserServiceCompat
import kotlinx.coroutines.*
import kotlin.math.max

class XdripMediaService : MediaBrowserServiceCompat() {

    private lateinit var mediaSession: MediaSessionCompat
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var pollingJob: Job? = null

    private var currentTimeframe = Timeframe.TWO_HOUR_SIMPLE
    private var currentState = DashboardState()

    private val xdripReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshData(claimCard = false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()

        mediaSession = MediaSessionCompat(this, "XdripAutoMediaSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = refreshData(claimCard = true)
                override fun onPause() = refreshData(claimCard = true)

                override fun onSkipToNext() {
                    currentTimeframe = currentTimeframe.next()
                    publishMediaCard(pulsePlaying = true)
                }

                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    when (mediaId) {
                        "v2_2h_simple", "mode_2h_simple" -> currentTimeframe = Timeframe.TWO_HOUR_SIMPLE
                        "v2_2h", "mode_2h" -> currentTimeframe = Timeframe.TWO_HOURS
                        "v2_4h", "mode_4h" -> currentTimeframe = Timeframe.FOUR_HOURS
                        "v2_24h", "mode_24h" -> currentTimeframe = Timeframe.TWENTY_FOUR_HOURS
                    }
                    refreshData(claimCard = true)
                }
            })
            isActive = true
        }

        sessionToken = mediaSession.sessionToken

        val filter = IntentFilter().apply {
            addAction("com.eveningoutpost.dexdrip.BgEstimate")
            addAction("com.eveningoutpost.dexdrip.NEW_DATA")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(xdripReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(xdripReceiver, filter)
        }

        startPollingLoop()
    }

    private fun startForegroundNotification() {
        val channelId = "xdrip_auto_media_channel"
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(
            NotificationChannel(channelId, "xDrip Android Auto Sync", NotificationManager.IMPORTANCE_LOW)
        )
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("xDrip Auto Media Active")
            .setContentText("Syncing glucose graph to Android Auto")
            .setSmallIcon(R.drawable.ic_car_status)
            .setOngoing(true)
            .build()
        startForeground(101, notification)
    }

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollingJob = serviceScope.launch {
            while (isActive) {
                refreshData(claimCard = false)
                delay(60_000L)
            }
        }
    }

    private fun refreshData(claimCard: Boolean) {
        serviceScope.launch {
            currentState = XdripRepository.fetchDashboardState()
            publishMediaCard(pulsePlaying = claimCard)
            notifyChildrenChanged("root")
        }
    }

    private fun publishMediaCard(pulsePlaying: Boolean) {
        val latest = currentState.latest
        val titleLine: String
        val subtitleLine: String

        if (!currentState.connected || latest == null) {
            titleLine = if (currentState.connected) "Waiting for CGM data..." else "xDrip+ Web Service Offline"
            subtitleLine = "Enable Local Web Services in xDrip+ [${currentTimeframe.label}]"
        } else if (currentTimeframe == Timeframe.TWO_HOUR_SIMPLE) {
            titleLine = ""
            subtitleLine = ""
        } else {
            val valStr = currentState.formatValue(latest.sgvMgdl)
            val arrow = currentState.directionArrow(latest.direction)
            val delta = currentState.formatSignedDelta(latest.deltaMgdl)
            val ageMin = max(0L, (System.currentTimeMillis() - latest.timestampMs) / 60_000L)

            titleLine = "$valStr $arrow ($delta) • ${ageMin}m ago [${currentTimeframe.label}]"
            subtitleLine = when (currentTimeframe) {
                Timeframe.TWO_HOURS -> "2h Avg: ${currentState.stats2h.avgDisplay} • TIR: ${currentState.stats2h.tirPercent}% • GMI: ${currentState.stats2h.gmiPercent}"
                Timeframe.FOUR_HOURS -> "4h Avg: ${currentState.stats4h.avgDisplay} • TIR: ${currentState.stats4h.tirPercent}% • GMI: ${currentState.stats4h.gmiPercent}"
                Timeframe.TWENTY_FOUR_HOURS -> "3d TIR: ${currentState.tir3d}%  •  7d TIR: ${currentState.tir7d}%"
                else -> ""
            }
        }

        val bitmap = GlucoseGraphRenderer.render(currentState, currentTimeframe)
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
            serviceScope.launch {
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

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot =
        BrowserRoot("root", null)

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) =
        result.sendResult(MediaBrowseBuilder.buildMenuItems(currentState))

    override fun onDestroy() {
        pollingJob?.cancel()
        serviceScope.cancel()
        try { unregisterReceiver(xdripReceiver) } catch (_: Exception) {}
        mediaSession.release()
        super.onDestroy()
    }
}
