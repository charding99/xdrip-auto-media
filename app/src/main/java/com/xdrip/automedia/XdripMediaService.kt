package com.xdrip.automedia

import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaSessionCompat
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.Observer
import androidx.media.MediaBrowserServiceCompat
import androidx.media.utils.MediaConstants
import kotlinx.coroutines.*

class XdripMediaService : MediaBrowserServiceCompat() {

    private lateinit var mediaSession: MediaSessionCompat
    private lateinit var syncManager: XdripSyncManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var currentTimeframe = Timeframe.TWO_HOUR_SIMPLE

    private val carConnectionObserver = Observer<Int> { connectionState ->
        if (connectionState == CarConnection.CONNECTION_TYPE_PROJECTION) {
            syncManager.enterActiveMode()
        } else {
            syncManager.enterSleepMode()
        }
    }

    override fun onCreate() {
        super.onCreate()

        syncManager = XdripSyncManager(
            service = this,
            scope = serviceScope,
            onStateUpdated = { state, claimCard ->
                MediaCardPublisher.publish(mediaSession, serviceScope, state, currentTimeframe, pulsePlaying = claimCard, forceRender = claimCard)
                notifyChildrenChanged("root")
            },
            onAgeTick = {
                MediaCardPublisher.publish(mediaSession, serviceScope, syncManager.currentState, currentTimeframe, pulsePlaying = false, forceRender = false)
                notifyChildrenChanged("root")
            }
        )
        syncManager.createNotificationChannel()

        mediaSession = MediaSessionCompat(this, "XdripAutoMediaSession").apply {
            val session = this
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    serviceScope.launch { syncManager.refreshNow(claimCard = true, forceFull = true) }
                }

                override fun onPause() {
                    val state = syncManager.resolveCachedState()
                    MediaCardPublisher.publish(session, serviceScope, state, currentTimeframe, pulsePlaying = true, forceRender = true)
                }

                override fun onSkipToNext() {
                    currentTimeframe = currentTimeframe.next()
                    val state = syncManager.resolveCachedState()
                    MediaCardPublisher.publish(session, serviceScope, state, currentTimeframe, pulsePlaying = true, forceRender = true)
                }

                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    when (mediaId) {
                        "v3_2h_simple", "v2_2h_simple", "mode_2h_simple" -> currentTimeframe = Timeframe.TWO_HOUR_SIMPLE
                        "v3_2h_compact" -> currentTimeframe = Timeframe.TWO_HOUR_COMPACT
                        "v3_2h", "v2_2h", "mode_2h" -> currentTimeframe = Timeframe.TWO_HOURS
                        "v3_4h", "v2_4h", "mode_4h" -> currentTimeframe = Timeframe.FOUR_HOURS
                        "v3_24h", "v2_24h", "mode_24h" -> currentTimeframe = Timeframe.TWENTY_FOUR_HOURS
                    }
                    val state = syncManager.resolveCachedState()
                    if (state.connected && state.latest != null) {
                        MediaCardPublisher.publish(session, serviceScope, state, currentTimeframe, pulsePlaying = true, forceRender = true)
                    } else {
                        serviceScope.launch { syncManager.refreshNow(claimCard = true, forceFull = false) }
                    }
                }
            })
            isActive = true
        }

        sessionToken = mediaSession.sessionToken
        CarConnection(this).type.observeForever(carConnectionObserver)
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        val extras = Bundle().apply {
            putInt(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        return BrowserRoot("root", extras)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) {
        val now = System.currentTimeMillis()
        val cached = syncManager.resolveCachedState()

        if (cached.connected && cached.latest != null && (now - cached.latest.timestampMs) <= 300_000L) {
            result.sendResult(MediaBrowseBuilder.buildMenuItems(cached))
            return
        }

        result.detach()
        serviceScope.launch {
            val state = syncManager.fetchWithRetry()
            MediaCardPublisher.publish(mediaSession, serviceScope, state, currentTimeframe, pulsePlaying = false, forceRender = false)
            result.sendResult(MediaBrowseBuilder.buildMenuItems(state))
        }
    }

    override fun onDestroy() {
        CarConnection(this).type.removeObserver(carConnectionObserver)
        syncManager.enterSleepMode()
        serviceScope.cancel()
        mediaSession.release()
        super.onDestroy()
    }
}
