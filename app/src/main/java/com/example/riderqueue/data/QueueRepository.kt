package com.example.riderqueue.data

import android.content.Context
import com.example.riderqueue.Config
import com.example.riderqueue.domain.LocalTrackingState
import com.example.riderqueue.domain.QrPayloadParser
import com.example.riderqueue.domain.QueueEngine
import com.example.riderqueue.model.CheckInSource
import com.example.riderqueue.model.ConnectionState
import com.example.riderqueue.model.LeaderboardSnapshot
import com.example.riderqueue.model.RiderQueueEntry
import com.example.riderqueue.model.RiderStatus
import com.example.riderqueue.model.StoreConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class QueueUiState(
    val settings: AppSettings,
    val connectionState: ConnectionState,
    val isTrackingServiceRunning: Boolean = false,
    val isSyncing: Boolean = false,
    val syncError: String? = null,
    val statusBanner: String? = null,
    val localState: LocalTrackingState = LocalTrackingState(),
    val leaderboard: LeaderboardSnapshot
)

class QueueRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settingsStore = SettingsStore(appContext)
    private val supabaseClient = SupabaseQueueClient()

    private var serverClockOffsetMs: Long = 0L
    private val remoteEntriesById = linkedMapOf<String, RiderQueueEntry>()

    private var tickerJob: Job? = null
    private var syncJob: Job? = null
    private var realtimeJob: Job? = null
    private var socketHandle: WebSocketSessionHandle? = null
    private var lastSyncedAtMs = 0L

    private val initialSettings = settingsStore.load()
    private val initialSnapshot = QueueEngine.buildLeaderboard(
        entries = emptyList(),
        selfRiderId = initialSettings.riderId,
        store = initialSettings.store,
        nowMs = System.currentTimeMillis()
    )

    private val _uiState = MutableStateFlow(
        QueueUiState(
            settings = initialSettings,
            connectionState = if (initialSettings.hasSupabaseConfig) {
                ConnectionState.CONNECTING
            } else {
                ConnectionState.UNCONFIGURED
            },
            leaderboard = initialSnapshot
        )
    )
    val uiState: StateFlow<QueueUiState> = _uiState.asStateFlow()

    init {
        startUiTicker()
        restartSyncPipeline()
    }

    fun currentNowMs(): Long = System.currentTimeMillis() + serverClockOffsetMs

    fun setTrackingServiceRunning(running: Boolean) {
        _uiState.update { it.copy(isTrackingServiceRunning = running) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun updateSettings(
        riderName: String,
        bikeTag: String,
        store: StoreConfig,
        supabaseUrl: String,
        supabaseAnonKey: String,
        floatingOverlayEnabled: Boolean
    ) {
        val updated = settingsStore.saveProfileAndConnection(
            riderName = riderName,
            bikeTag = bikeTag,
            store = store,
            supabaseUrl = supabaseUrl,
            supabaseAnonKey = supabaseAnonKey,
            floatingOverlayEnabled = floatingOverlayEnabled
        )
        remoteEntriesById.clear()
        _uiState.update {
            it.copy(
                settings = updated,
                connectionState = if (updated.hasSupabaseConfig) {
                    ConnectionState.CONNECTING
                } else {
                    ConnectionState.UNCONFIGURED
                },
                syncError = null,
                statusBanner = if (updated.hasSupabaseConfig) {
                    "Live Supabase store sync configured"
                } else {
                    "Supabase URL & Anon Key required for live shared sync"
                }
            )
        }
        restartSyncPipeline()
        syncSelfNowIfActive()
    }

    fun onLocationReceived(lat: Double, lng: Double, speedMs: Float, hasSpeed: Boolean) {
        val state = _uiState.value
        val now = currentNowMs()
        val prevStatus = state.localState.status
        val nextLocal = QueueEngine.evaluateLocation(
            prev = state.localState,
            lat = lat,
            lng = lng,
            rawSpeedMs = speedMs,
            hasSpeed = hasSpeed,
            store = state.settings.store,
            nowMs = now
        )

        val banner = when {
            prevStatus != RiderStatus.WAITING && nextLocal.status == RiderStatus.WAITING ->
                "Entered store geofence (<200m) — Joined Waiting Queue"

            prevStatus == RiderStatus.WAITING && nextLocal.status == RiderStatus.RETURNING ->
                "Left store geofence — Tracking Return ETA"

            else -> state.statusBanner
        }

        _uiState.update { it.copy(localState = nextLocal, statusBanner = banner) }
        upsertSelfIntoBoard(nextLocal)
        recomputeLeaderboard()

        if (state.settings.hasSupabaseConfig) {
            val statusChanged = prevStatus != nextLocal.status
            if (statusChanged || now - lastSyncedAtMs >= Config.HEARTBEAT_INTERVAL_MS) {
                lastSyncedAtMs = now
                pushSelfToSupabase(nextLocal)
            }
        }
    }

    fun checkInAtStore(source: CheckInSource = CheckInSource.MANUAL_TAP, bannerMsg: String? = null) {
        val state = _uiState.value
        val now = currentNowMs()
        val lat = if (state.localState.lastUpdatedAtMs > 0L) {
            state.localState.lastLat
        } else {
            state.settings.store.lat
        }
        val lng = if (state.localState.lastUpdatedAtMs > 0L) {
            state.localState.lastLng
        } else {
            state.settings.store.lng
        }

        val nextLocal = QueueEngine.checkInWaiting(
            prev = state.localState,
            lat = lat,
            lng = lng,
            store = state.settings.store,
            source = source,
            nowMs = now
        )
        _uiState.update {
            it.copy(
                localState = nextLocal,
                statusBanner = bannerMsg ?: "Checked in to Waiting Queue (${source.label})"
            )
        }
        upsertSelfIntoBoard(nextLocal)
        recomputeLeaderboard()
        if (state.settings.hasSupabaseConfig) {
            pushSelfToSupabase(nextLocal)
        }
    }

    fun handleQrPayload(rawPayload: String) {
        val state = _uiState.value
        val parsed = QrPayloadParser.parse(rawPayload, state.settings.store)
        if (parsed == null) {
            _uiState.update { it.copy(statusBanner = "Empty or unrecognized QR code") }
            return
        }

        val updatedStore = state.settings.store.copy(
            storeId = parsed.storeId,
            storeName = parsed.storeName ?: state.settings.store.storeName,
            lat = parsed.lat ?: state.settings.store.lat,
            lng = parsed.lng ?: state.settings.store.lng
        )
        val storeChanged = updatedStore.storeId != state.settings.store.storeId
        val newSettings = if (storeChanged || parsed.lat != null || parsed.storeName != null) {
            settingsStore.updateStore(updatedStore)
        } else {
            state.settings
        }
        if (storeChanged) {
            remoteEntriesById.clear()
        }

        val now = currentNowMs()
        val nextLocal = QueueEngine.checkInWaiting(
            prev = state.localState,
            lat = updatedStore.lat,
            lng = updatedStore.lng,
            store = updatedStore,
            source = CheckInSource.QR_SCAN,
            nowMs = now
        )
        _uiState.update {
            it.copy(
                settings = newSettings,
                localState = nextLocal,
                statusBanner = "QR Check-in verified for ${updatedStore.storeName}"
            )
        }
        if (storeChanged) {
            restartSyncPipeline()
        }
        upsertSelfIntoBoard(nextLocal)
        recomputeLeaderboard()
        if (newSettings.hasSupabaseConfig) {
            pushSelfToSupabase(nextLocal)
        }
    }

    fun markHeadingBack() {
        val state = _uiState.value
        val now = currentNowMs()
        val hasFix = state.localState.lastUpdatedAtMs > 0L
        val nextLocal = QueueEngine.startReturning(
            prev = state.localState,
            lat = if (hasFix) state.localState.lastLat else state.settings.store.lat,
            lng = if (hasFix) state.localState.lastLng else state.settings.store.lng,
            store = state.settings.store,
            source = CheckInSource.MANUAL_TAP,
            nowMs = now
        )
        _uiState.update {
            it.copy(
                localState = nextLocal,
                statusBanner = if (hasFix) {
                    "Live return ETA active on leaderboard"
                } else {
                    "Enable Start GPS to broadcast live distance & ETA"
                }
            )
        }
        upsertSelfIntoBoard(nextLocal)
        recomputeLeaderboard()
        if (state.settings.hasSupabaseConfig) {
            pushSelfToSupabase(nextLocal)
        }
    }

    fun markOutOnDelivery() {
        val state = _uiState.value
        val now = currentNowMs()
        val nextLocal = QueueEngine.markOnDelivery(
            prev = state.localState,
            lat = state.localState.lastLat,
            lng = state.localState.lastLng,
            store = state.settings.store,
            nowMs = now
        )
        _uiState.update {
            it.copy(
                localState = nextLocal,
                statusBanner = "Marked Out on Delivery"
            )
        }
        upsertSelfIntoBoard(nextLocal)
        recomputeLeaderboard()
        if (state.settings.hasSupabaseConfig) {
            pushSelfToSupabase(nextLocal)
        }
    }

    fun leaveQueue() {
        val state = _uiState.value
        val now = currentNowMs()
        val nextLocal = QueueEngine.markOffline(state.localState, now)
        remoteEntriesById.remove(state.settings.riderId)
        _uiState.update {
            it.copy(
                localState = nextLocal,
                statusBanner = "Left store queue"
            )
        }
        recomputeLeaderboard()
        if (state.settings.hasSupabaseConfig) {
            pushSelfToSupabase(nextLocal)
        }
    }

    fun refreshNow() {
        if (_uiState.value.settings.hasSupabaseConfig) {
            scope.launch { fetchFromSupabase() }
        } else {
            recomputeLeaderboard()
        }
    }

    private fun startUiTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                recomputeLeaderboard()
                delay(1000L)
            }
        }
    }

    private fun restartSyncPipeline() {
        syncJob?.cancel()
        realtimeJob?.cancel()
        socketHandle?.close()
        socketHandle = null

        val settings = _uiState.value.settings
        if (!settings.hasSupabaseConfig) {
            _uiState.update { it.copy(connectionState = ConnectionState.UNCONFIGURED) }
            recomputeLeaderboard()
            return
        }

        _uiState.update { it.copy(connectionState = ConnectionState.CONNECTING) }
        realtimeJob = scope.launch { runSupabaseRealtimeLoop() }
        syncJob = scope.launch {
            while (isActive) {
                fetchFromSupabase()
                val now = currentNowMs()
                val local = _uiState.value.localState
                if (local.status == RiderStatus.WAITING || local.status == RiderStatus.RETURNING) {
                    if (now - lastSyncedAtMs >= Config.HEARTBEAT_INTERVAL_MS * 2) {
                        lastSyncedAtMs = now
                        pushSelfToSupabase(local)
                    }
                }
                delay(10_000L)
            }
        }
    }

    private suspend fun runSupabaseRealtimeLoop() {
        var backoffMs = 2_000L
        while (scope.isActive && _uiState.value.settings.hasSupabaseConfig) {
            val settings = _uiState.value.settings
            val closedSignal = CompletableDeferred<Unit>()
            val handle = runCatching {
                supabaseClient.openRealtimeSocket(
                    supabaseUrl = settings.supabaseUrl,
                    anonKey = settings.supabaseAnonKey,
                    storeId = settings.store.storeId
                ) { event ->
                    scope.launch {
                        when (event) {
                            is RealtimeEvent.Connected -> {
                                backoffMs = 2_000L
                                _uiState.update {
                                    it.copy(
                                        connectionState = ConnectionState.LIVE_REALTIME,
                                        syncError = null
                                    )
                                }
                                fetchFromSupabase()
                            }

                            is RealtimeEvent.Upsert -> {
                                remoteEntriesById[event.entry.riderId] = event.entry
                                recomputeLeaderboard()
                            }

                            is RealtimeEvent.Delete -> {
                                remoteEntriesById.remove(event.riderId)
                                recomputeLeaderboard()
                            }

                            is RealtimeEvent.Disconnected -> {
                                _uiState.update { curr ->
                                    if (curr.settings.hasSupabaseConfig) {
                                        curr.copy(connectionState = ConnectionState.POLLING_FALLBACK)
                                    } else {
                                        curr
                                    }
                                }
                                closedSignal.complete(Unit)
                            }
                        }
                    }
                }
            }.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.POLLING_FALLBACK,
                        syncError = err.message
                    )
                }
                null
            }

            socketHandle = handle
            if (handle == null) {
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                continue
            }

            while (scope.isActive && !closedSignal.isCompleted &&
                _uiState.value.settings.hasSupabaseConfig
            ) {
                withTimeoutOrNull(25_000L) { closedSignal.await() }
                if (!closedSignal.isCompleted && !handle.sendHeartbeat()) {
                    closedSignal.complete(Unit)
                }
            }
            handle.close()
            socketHandle = null
            if (_uiState.value.settings.hasSupabaseConfig) {
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private suspend fun fetchFromSupabase() {
        val state = _uiState.value
        if (!state.settings.hasSupabaseConfig) return
        _uiState.update { it.copy(isSyncing = true) }

        val result = supabaseClient.fetchStoreQueue(
            supabaseUrl = state.settings.supabaseUrl,
            anonKey = state.settings.supabaseAnonKey,
            storeId = state.settings.store.storeId
        )
        result.onSuccess { (rows, offsetMs) ->
            if (offsetMs != 0L) {
                serverClockOffsetMs = offsetMs
            }
            val localId = state.settings.riderId
            val localSaved = remoteEntriesById[localId]
            remoteEntriesById.clear()
            rows.forEach { remoteEntriesById[it.riderId] = it }
            if (localSaved != null && !remoteEntriesById.containsKey(localId) &&
                state.localState.status != RiderStatus.OFFLINE
            ) {
                remoteEntriesById[localId] = localSaved
            }
            _uiState.update { curr ->
                val nextConn = if (curr.connectionState == ConnectionState.LIVE_REALTIME) {
                    ConnectionState.LIVE_REALTIME
                } else {
                    ConnectionState.POLLING_FALLBACK
                }
                curr.copy(isSyncing = false, connectionState = nextConn, syncError = null)
            }
            recomputeLeaderboard()
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isSyncing = false,
                    syncError = err.message ?: "Unable to sync with Supabase"
                )
            }
        }
    }

    private fun pushSelfToSupabase(local: LocalTrackingState) {
        val state = _uiState.value
        if (!state.settings.hasSupabaseConfig) return
        val entry = buildSelfEntry(state.settings, local, currentNowMs())
        scope.launch {
            supabaseClient.upsertRider(
                supabaseUrl = state.settings.supabaseUrl,
                anonKey = state.settings.supabaseAnonKey,
                entry = entry
            ).onSuccess { serverEntry ->
                if (serverEntry.status == RiderStatus.OFFLINE) {
                    remoteEntriesById.remove(serverEntry.riderId)
                } else {
                    remoteEntriesById[serverEntry.riderId] = serverEntry
                    if (serverEntry.status == RiderStatus.WAITING && serverEntry.joinedQueueAtMs > 0L) {
                        _uiState.update { curr ->
                            if (curr.localState.status == RiderStatus.WAITING) {
                                curr.copy(
                                    localState = curr.localState.copy(
                                        joinedQueueAtMs = serverEntry.joinedQueueAtMs
                                    )
                                )
                            } else {
                                curr
                            }
                        }
                    }
                }
                _uiState.update { it.copy(syncError = null) }
                recomputeLeaderboard()
            }.onFailure { err ->
                _uiState.update { it.copy(syncError = err.message ?: "Failed to update rider status") }
            }
        }
    }

    private fun syncSelfNowIfActive() {
        val state = _uiState.value
        if (state.localState.status != RiderStatus.OFFLINE) {
            upsertSelfIntoBoard(state.localState)
            recomputeLeaderboard()
            if (state.settings.hasSupabaseConfig) {
                pushSelfToSupabase(state.localState)
            }
        }
    }

    private fun upsertSelfIntoBoard(local: LocalTrackingState) {
        val settings = _uiState.value.settings
        if (local.status == RiderStatus.OFFLINE) {
            remoteEntriesById.remove(settings.riderId)
            return
        }
        remoteEntriesById[settings.riderId] = buildSelfEntry(settings, local, currentNowMs())
    }

    private fun buildSelfEntry(
        settings: AppSettings,
        local: LocalTrackingState,
        nowMs: Long
    ): RiderQueueEntry {
        return RiderQueueEntry(
            riderId = settings.riderId,
            storeId = settings.store.storeId,
            riderName = settings.riderName,
            bikeTag = settings.bikeTag,
            status = local.status,
            lat = local.lastLat,
            lng = local.lastLng,
            distanceMeters = local.lastDistanceMeters,
            speedMs = local.smoothSpeedMs,
            etaSeconds = local.lastEtaSeconds,
            checkInSource = local.checkInSource,
            joinedQueueAtMs = local.joinedQueueAtMs,
            returningStartedAtMs = local.returningStartedAtMs,
            updatedAtMs = nowMs
        )
    }

    private fun recomputeLeaderboard() {
        val state = _uiState.value
        val snapshot = QueueEngine.buildLeaderboard(
            entries = remoteEntriesById.values.toList(),
            selfRiderId = state.settings.riderId,
            store = state.settings.store,
            nowMs = currentNowMs()
        )
        _uiState.update { it.copy(leaderboard = snapshot) }
    }

    companion object {
        @Volatile
        private var INSTANCE: QueueRepository? = null

        fun getInstance(context: Context): QueueRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: QueueRepository(context).also { INSTANCE = it }
            }
        }
    }
}
