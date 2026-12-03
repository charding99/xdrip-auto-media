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
import androidx.car.app.connection.CarConnection
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Observer
import androidx.media.MediaBrowserServiceCompat
import kotlinx.coroutines.*
import kotlin.math.max

class XdripMediaService : MediaBrowserServiceCompat() {

    private lateinit var mediaSession: MediaSessionCompat
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var pollingJob: Job? = null
    private var isCarConnected = false
    private var isReceiverRegistered = false

    private var currentTimeframe = Timeframe.TWO_HOUR_SIMPLE
    private var currentState = DashboardState()

    private val xdripReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (isCarConnected) {
                // Reset the 5m 10s timer immediately when xDrip+ pushes new data
                startPollingLoop()
            }
        }
    }

    private val carConnectionObserver = Observer<Int> { connectionState ->
        val connected = connectionState == CarConnection.CONNECTION_TYPE_PROJECTION
        if (connected && !isCarConnected) {
            enterActiveCarMode()
        } else if (!connected && isCarConnected) {
            enterSleepMode()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        mediaSession = MediaSessionCompat(this, "XdripAutoMediaSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    serviceScope.launch { refreshAndPublish(claimCard = true, forceFull = true) }
                }

                override fun onPause() {
                    serviceScope.launch { refreshAndPublish(claimCard = true, forceFull = false) }
                }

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
                    serviceScope.launch { refreshAndPublish(claimCard = true, forceFull = false) }
                }
            })
            isActive = true
        }

        sessionToken = mediaSession.sessionToken

        // Observe Android Auto connection state; stays asleep until connected
        CarConnection(this).type.observeForever(carConnectionObserver)
    }

    private fun enterActiveCarMode() {
        isCarConnected = true
        startForeground(101, buildNotification())

        if (!isReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction("com.eveningoutpost.dexdrip.BgEstimate")
                addAction("com.eveningoutpost.dexdrip.NEW_DATA")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(xdripReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(xdripReceiver, filter)
            }
            isReceiverRegistered = true
        }

        startPollingLoop()
    }

    private fun enterSleepMode() {
        isCarConnected = false
        pollingJob?.cancel()
        pollingJob = null

        if (isReceiverRegistered) {
            try {
                unregisterReceiver(xdripReceiver)
            } catch (_: Exception) {
            }
            isReceiverRegistered = false
        }

        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(
            NotificationChannel("xdrip_auto_media_channel", "xDrip Android Auto Sync", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, "xdrip_auto_media_channel")
            .setContentTitle("xDrip Auto Media Active")
            .setContentText("Syncing glucose graph to Android Auto")
            .setSmallIcon(R.drawable.ic_car_status)
            .setOngoing(true)
            .build()

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollingJob = serviceScope.launch {
            while (isActive && isCarConnected) {
                refreshAndPublish(claimCard = false, forceFull = false)

                val latestTs = currentState.latest?.timestampMs
                val waitMs = if (latestTs != null && latestTs > 0L) {
                    // Schedule next check for exact reading timestamp + 5m 10s (310,000 ms)
                    val targetMs = latestTs + 310_000L
                    val remaining = targetMs - System.currentTimeMillis()
                    if (remaining > 5_000L) remaining else 60_000L // 60s retry if reading is overdue
                } else {
                    60_000L
                }
                delay(waitMs)
            }
        }
    }

    private suspend fun refreshAndPublish(claimCard: Boolean, forceFull: Boolean) {
        currentState = XdripRepository.fetchDashboardState(forceFullRefresh = forceFull)
        publishMediaCard(pulsePlaying = claimCard)
        notifyChildrenChanged("root")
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

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        if (!isCarConnected) enterActiveCarMode()
        return BrowserRoot("root", null)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) =
        result.sendResult(MediaBrowseBuilder.buildMenuItems(currentState))

    override fun onDestroy() {
        CarConnection(this).type.removeObserver(carConnectionObserver)
        enterSleepMode()
        serviceScope.cancel()
        mediaSession.release()
        super.onDestroy()
    }
}
