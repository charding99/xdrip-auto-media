package com.xdrip.automedia

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

class XdripSyncManager(
    private val service: Service,
    private val scope: CoroutineScope,
    private val onStateUpdated: (state: DashboardState, claimCard: Boolean) -> Unit,
    private val onAgeTick: () -> Unit
) {
    private var pollingJob: Job? = null
    private var ageTickerJob: Job? = null
    private var stopServiceJob: Job? = null
    private var isActiveMode = false
    private var isReceiverRegistered = false
    private var lastFetchAttemptMs = 0L
    private var consecutiveFailures = 0

    var currentState = DashboardState()
        private set

    private val xdripReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!isActiveMode) return
            if (System.currentTimeMillis() - lastFetchAttemptMs < 2_000L) return
            consecutiveFailures = 0
            startPollingLoop()
        }
    }

    fun createNotificationChannel() {
        val mgr = service.getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(
            NotificationChannel(
                "xdrip_auto_media_channel",
                "xDrip Android Auto Sync",
                NotificationManager.IMPORTANCE_LOW
            )
        )
    }

    fun enterActiveMode() {
        stopServiceJob?.cancel()
        stopServiceJob = null

        if (isActiveMode) return
        isActiveMode = true
        consecutiveFailures = 0
        MediaCardPublisher.resetCache()
        try {
            service.startForeground(101, buildNotification())
        } catch (_: Exception) {
        }

        if (!isReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction("com.eveningoutpost.dexdrip.BgEstimate")
                addAction("com.eveningoutpost.dexdrip.NEW_DATA")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                service.registerReceiver(xdripReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                service.registerReceiver(xdripReceiver, filter)
            }
            isReceiverRegistered = true
        }

        startPollingLoop()
        startAgeTicker()
    }

    fun enterSleepMode(stopServiceAfterDelay: Boolean = true) {
        isActiveMode = false
        pollingJob?.cancel()
        pollingJob = null
        ageTickerJob?.cancel()
        ageTickerJob = null

        if (isReceiverRegistered) {
            try { service.unregisterReceiver(xdripReceiver) } catch (_: Exception) {}
            isReceiverRegistered = false
        }
        try { service.stopForeground(Service.STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}

        if (stopServiceAfterDelay) {
            stopServiceJob?.cancel()
            stopServiceJob = scope.launch {
                delay(15_000L)
                if (!isActiveMode) {
                    service.stopSelf()
                }
            }
        }
    }

    fun resolveCachedState(): DashboardState {
        if (currentState.connected && currentState.latest != null) return currentState
        val cached = XdripRepository.lastGoodState
        if (cached != null && cached.connected && cached.latest != null) {
            currentState = cached
            return cached
        }
        return currentState
    }

    suspend fun refreshNow(claimCard: Boolean, forceFull: Boolean) {
        if (forceFull) consecutiveFailures = 0
        lastFetchAttemptMs = System.currentTimeMillis()
        currentState = XdripRepository.fetchDashboardState(forceFullRefresh = forceFull)
        onStateUpdated(currentState, claimCard)
    }

    suspend fun fetchWithRetry(): DashboardState {
        repeat(3) { attempt ->
            val fetched = XdripRepository.fetchDashboardState(forceFullRefresh = false)
            if (fetched.connected && fetched.latest != null) {
                currentState = fetched
                return currentState
            }
            if (attempt < 2) delay(600L)
        }
        return currentState
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(service, "xdrip_auto_media_channel")
            .setContentTitle("xDrip Auto Media Active")
            .setContentText("Syncing glucose graph to Android Auto")
            .setSmallIcon(R.drawable.ic_car_status)
            .setOngoing(true)
            .build()

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            while (isActive && isActiveMode) {
                refreshNow(claimCard = false, forceFull = false)
                delay(computeNextDelayMs())
            }
        }
    }

    private fun computeNextDelayMs(): Long {
        if (!currentState.connected || currentState.latest == null) {
            consecutiveFailures++
            return when {
                consecutiveFailures == 1 -> 60_000L
                consecutiveFailures == 2 -> 120_000L
                else -> 300_000L
            }
        }
        consecutiveFailures = 0
        val latestTs = currentState.latest!!.timestampMs
        val remaining = (latestTs + 310_000L) - System.currentTimeMillis()
        return if (remaining > 5_000L) remaining else 60_000L
    }

    private fun startAgeTicker() {
        ageTickerJob?.cancel()
        ageTickerJob = scope.launch {
            while (isActive && isActiveMode) {
                delay(60_000L)
                if (currentState.connected && currentState.latest != null) {
                    onAgeTick()
                }
            }
        }
    }
}
