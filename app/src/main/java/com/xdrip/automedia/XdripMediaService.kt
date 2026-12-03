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
import android.support.v4.media.session.MediaSessionCompat
import androidx.car.app.connection.CarConnection
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Observer
import androidx.media.MediaBrowserServiceCompat
import kotlinx.coroutines.*

class XdripMediaService : MediaBrowserServiceCompat() {

    private lateinit var mediaSession: MediaSessionCompat
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var pollingJob: Job? = null
    private var ageTickerJob: Job? = null
    private var isCarConnected = false
    private var isReceiverRegistered = false
    private var lastFetchAttemptMs = 0L
    private var consecutiveFailures = 0

    private var currentTimeframe = Timeframe.TWO_HOUR_SIMPLE
    private var currentState = DashboardState()

    private val xdripReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!isCarConnected) return
            // Debounce back-to-back BgEstimate + NEW_DATA intents within 2 seconds
            if (System.currentTimeMillis() - lastFetchAttemptMs < 2_000L) return
            consecutiveFailures = 0
            startPollingLoop()
        }
    }

    private val carConnectionObserver = Observer<Int> { connectionState ->
        val connected = connectionState == CarConnection.CONNECTION_TYPE_PROJECTION
        if (connected && !isCarConnected) enterActiveCarMode()
        else if (!connected && isCarConnected) enterSleepMode()
    }

    override fun onCreate() {
        super.onCreate()
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(
            NotificationChannel("xdrip_auto_media_channel", "xDrip Android Auto Sync", NotificationManager.IMPORTANCE_LOW)
        )

        mediaSession = MediaSessionCompat(this, "XdripAutoMediaSession").apply {
            val session = this
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    consecutiveFailures = 0
                    serviceScope.launch { refreshAndPublish(claimCard = true, forceFull = true) }
                }

                override fun onPause() {
                    serviceScope.launch { refreshAndPublish(claimCard = true, forceFull = false) }
                }

                override fun onSkipToNext() {
                    currentTimeframe = currentTimeframe.next()
                    MediaCardPublisher.publish(session, serviceScope, currentState, currentTimeframe, pulsePlaying = true, forceRender = true)
                }

                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    when (mediaId) {
                        "v3_2h_simple", "v2_2h_simple", "mode_2h_simple" -> currentTimeframe = Timeframe.TWO_HOUR_SIMPLE
                        "v3_2h", "v2_2h", "mode_2h" -> currentTimeframe = Timeframe.TWO_HOURS
                        "v3_4h", "v2_4h", "mode_4h" -> currentTimeframe = Timeframe.FOUR_HOURS
                        "v3_24h", "v2_24h", "mode_24h" -> currentTimeframe = Timeframe.TWENTY_FOUR_HOURS
                    }
                    serviceScope.launch { refreshAndPublish(claimCard = true, forceFull = false) }
                }
            })
            isActive = true
        }

        sessionToken = mediaSession.sessionToken
        CarConnection(this).type.observeForever(carConnectionObserver)
    }

    private fun enterActiveCarMode() {
        isCarConnected = true
        consecutiveFailures = 0
        MediaCardPublisher.resetCache()
        try {
            startForeground(101, buildNotification())
        } catch (_: Exception) {
        }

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
        startAgeTicker()
    }

    private fun enterSleepMode() {
        isCarConnected = false
        pollingJob?.cancel()
        pollingJob = null
        ageTickerJob?.cancel()
        ageTickerJob = null

        if (isReceiverRegistered) {
            try { unregisterReceiver(xdripReceiver) } catch (_: Exception) {}
            isReceiverRegistered = false
        }
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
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
                delay(computeNextDelayMs())
            }
        }
    }

    private fun computeNextDelayMs(): Long {
        if (!currentState.connected || currentState.latest == null) {
            consecutiveFailures++
            return when {
                consecutiveFailures == 1 -> 60_000L   // 1 min on first miss
                consecutiveFailures == 2 -> 120_000L  // 2 min on second miss
                else -> 300_000L                      // 5 min cap while offline
            }
        }
        consecutiveFailures = 0
        val latestTs = currentState.latest!!.timestampMs
        val remaining = (latestTs + 310_000L) - System.currentTimeMillis()
        return if (remaining > 5_000L) remaining else 60_000L
    }

    private fun startAgeTicker() {
        ageTickerJob?.cancel()
        ageTickerJob = serviceScope.launch {
            while (isActive && isCarConnected) {
                delay(60_000L)
                if (currentState.connected && currentState.latest != null) {
                    MediaCardPublisher.publish(mediaSession, serviceScope, currentState, currentTimeframe, pulsePlaying = false, forceRender = false)
                    notifyChildrenChanged("root")
                }
            }
        }
    }

    private suspend fun refreshAndPublish(claimCard: Boolean, forceFull: Boolean) {
        lastFetchAttemptMs = System.currentTimeMillis()
        currentState = XdripRepository.fetchDashboardState(forceFullRefresh = forceFull)
        MediaCardPublisher.publish(mediaSession, serviceScope, currentState, currentTimeframe, pulsePlaying = claimCard, forceRender = claimCard)
        notifyChildrenChanged("root")
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        val isSuggestedOrRecent = rootHints?.getBoolean(BrowserRoot.EXTRA_SUGGESTED, false) == true ||
                rootHints?.getBoolean(BrowserRoot.EXTRA_RECENT, false) == true

        // Never start background polling from onGetRoot(); CarConnection manages active car state
        return if (isSuggestedOrRecent) BrowserRoot("suggested_root", null) else BrowserRoot("root", null)
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>
    ) {
        if (parentId == "suggested_root") {
            result.sendResult(MediaBrowseBuilder.buildStaticMenuItems())
            return
        }

        val now = System.currentTimeMillis()
        val maxAgeMs = 300_000L

        if (currentState.connected && currentState.latest != null &&
            (now - currentState.latest!!.timestampMs) <= maxAgeMs
        ) {
            result.sendResult(MediaBrowseBuilder.buildMenuItems(currentState))
            return
        }

        val cached = XdripRepository.lastGoodState
        if (cached != null && cached.connected && cached.latest != null &&
            (now - cached.latest.timestampMs) <= maxAgeMs
        ) {
            currentState = cached
            result.sendResult(MediaBrowseBuilder.buildMenuItems(currentState))
            return
        }

        result.detach()
        serviceScope.launch {
            repeat(3) { attempt ->
                val fetched = XdripRepository.fetchDashboardState(forceFullRefresh = false)
                if (fetched.connected && fetched.latest != null) {
                    currentState = fetched
                    return@repeat
                }
                if (attempt < 2) delay(600L)
            }
            MediaCardPublisher.publish(
                mediaSession,
                serviceScope,
                currentState,
                currentTimeframe,
                pulsePlaying = false,
                forceRender = false
            )
            result.sendResult(MediaBrowseBuilder.buildMenuItems(currentState))
        }
    }

    override fun onDestroy() {
        CarConnection(this).type.removeObserver(carConnectionObserver)
        enterSleepMode()
        serviceScope.cancel()
        mediaSession.release()
        super.onDestroy()
    }
}
