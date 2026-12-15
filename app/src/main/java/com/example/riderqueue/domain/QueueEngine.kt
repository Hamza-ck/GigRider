package com.example.riderqueue.domain

import com.example.riderqueue.Config
import com.example.riderqueue.model.CheckInSource
import com.example.riderqueue.model.LeaderboardSnapshot
import com.example.riderqueue.model.ReturningRiderItem
import com.example.riderqueue.model.RiderQueueEntry
import com.example.riderqueue.model.RiderStatus
import com.example.riderqueue.model.SelfQueuePosition
import com.example.riderqueue.model.StoreConfig
import com.example.riderqueue.model.WaitingRiderItem
import kotlin.math.max
import kotlin.math.roundToInt

data class LocalTrackingState(
    val status: RiderStatus = RiderStatus.OFFLINE,
    val smoothSpeedMs: Float = Config.MIN_SPEED_MS,
    val joinedQueueAtMs: Long = 0L,
    val returningStartedAtMs: Long = 0L,
    val checkInSource: CheckInSource = CheckInSource.GPS_GEOFENCE,
    val hasLeftStoreSinceDelivery: Boolean = true,
    val lastLat: Double = Config.DEFAULT_STORE_LAT,
    val lastLng: Double = Config.DEFAULT_STORE_LNG,
    val lastDistanceMeters: Float = 0f,
    val lastEtaSeconds: Int = 0,
    val lastUpdatedAtMs: Long = 0L
)

object QueueEngine {

    fun evaluateLocation(
        prev: LocalTrackingState,
        lat: Double,
        lng: Double,
        rawSpeedMs: Float,
        hasSpeed: Boolean,
        store: StoreConfig,
        nowMs: Long
    ): LocalTrackingState {
        val distance = GeoUtils.distanceMeters(lat, lng, store.lat, store.lng)
        val smoothSpeed = updateSmoothSpeed(prev, lat, lng, rawSpeedMs, hasSpeed, nowMs)

        return when (prev.status) {
            RiderStatus.ON_DELIVERY -> {
                val leftStore = prev.hasLeftStoreSinceDelivery || distance > store.exitRadiusMeters
                if (leftStore && distance <= store.enterRadiusMeters) {
                    prev.copy(
                        status = RiderStatus.WAITING,
                        smoothSpeedMs = smoothSpeed,
                        joinedQueueAtMs = nowMs,
                        returningStartedAtMs = 0L,
                        checkInSource = CheckInSource.GPS_GEOFENCE,
                        hasLeftStoreSinceDelivery = false,
                        lastLat = lat,
                        lastLng = lng,
                        lastDistanceMeters = distance,
                        lastEtaSeconds = 0,
                        lastUpdatedAtMs = nowMs
                    )
                } else {
                    prev.copy(
                        smoothSpeedMs = smoothSpeed,
                        hasLeftStoreSinceDelivery = leftStore,
                        lastLat = lat,
                        lastLng = lng,
                        lastDistanceMeters = distance,
                        lastEtaSeconds = 0,
                        lastUpdatedAtMs = nowMs
                    )
                }
            }

            RiderStatus.WAITING -> {
                if (distance > store.exitRadiusMeters) {
                    prev.copy(
                        status = RiderStatus.RETURNING,
                        smoothSpeedMs = smoothSpeed,
                        joinedQueueAtMs = 0L,
                        returningStartedAtMs = nowMs,
                        checkInSource = CheckInSource.GPS_GEOFENCE,
                        hasLeftStoreSinceDelivery = true,
                        lastLat = lat,
                        lastLng = lng,
                        lastDistanceMeters = distance,
                        lastEtaSeconds = computeEtaSeconds(distance, smoothSpeed, store.enterRadiusMeters),
                        lastUpdatedAtMs = nowMs
                    )
                } else {
                    // Preserve original joinedQueueAtMs and checkInSource while staying inside geofence
                    val preservedJoin = if (prev.joinedQueueAtMs > 0L) prev.joinedQueueAtMs else nowMs
                    prev.copy(
                        status = RiderStatus.WAITING,
                        smoothSpeedMs = smoothSpeed,
                        joinedQueueAtMs = preservedJoin,
                        returningStartedAtMs = 0L,
                        lastLat = lat,
                        lastLng = lng,
                        lastDistanceMeters = distance,
                        lastEtaSeconds = 0,
                        lastUpdatedAtMs = nowMs
                    )
                }
            }

            RiderStatus.RETURNING, RiderStatus.OFFLINE -> {
                if (distance <= store.enterRadiusMeters) {
                    prev.copy(
                        status = RiderStatus.WAITING,
                        smoothSpeedMs = smoothSpeed,
                        joinedQueueAtMs = nowMs,
                        returningStartedAtMs = 0L,
                        checkInSource = CheckInSource.GPS_GEOFENCE,
                        hasLeftStoreSinceDelivery = false,
                        lastLat = lat,
                        lastLng = lng,
                        lastDistanceMeters = distance,
                        lastEtaSeconds = 0,
                        lastUpdatedAtMs = nowMs
                    )
                } else {
                    val returningStart = if (prev.status == RiderStatus.RETURNING && prev.returningStartedAtMs > 0L) {
                        prev.returningStartedAtMs
                    } else {
                        nowMs
                    }
                    prev.copy(
                        status = RiderStatus.RETURNING,
                        smoothSpeedMs = smoothSpeed,
                        joinedQueueAtMs = 0L,
                        returningStartedAtMs = returningStart,
                        checkInSource = CheckInSource.GPS_GEOFENCE,
                        hasLeftStoreSinceDelivery = true,
                        lastLat = lat,
                        lastLng = lng,
                        lastDistanceMeters = distance,
                        lastEtaSeconds = computeEtaSeconds(distance, smoothSpeed, store.enterRadiusMeters),
                        lastUpdatedAtMs = nowMs
                    )
                }
            }
        }
    }

    fun checkInWaiting(
        prev: LocalTrackingState,
        lat: Double,
        lng: Double,
        store: StoreConfig,
        source: CheckInSource,
        nowMs: Long
    ): LocalTrackingState {
        val distance = GeoUtils.distanceMeters(lat, lng, store.lat, store.lng)
        val keepExistingJoin = prev.status == RiderStatus.WAITING && prev.joinedQueueAtMs > 0L
        return prev.copy(
            status = RiderStatus.WAITING,
            joinedQueueAtMs = if (keepExistingJoin) prev.joinedQueueAtMs else nowMs,
            returningStartedAtMs = 0L,
            checkInSource = if (keepExistingJoin) prev.checkInSource else source,
            hasLeftStoreSinceDelivery = false,
            lastLat = lat,
            lastLng = lng,
            lastDistanceMeters = distance,
            lastEtaSeconds = 0,
            lastUpdatedAtMs = nowMs
        )
    }

    fun startReturning(
        prev: LocalTrackingState,
        lat: Double,
        lng: Double,
        store: StoreConfig,
        source: CheckInSource = CheckInSource.MANUAL_TAP,
        nowMs: Long
    ): LocalTrackingState {
        val distance = GeoUtils.distanceMeters(lat, lng, store.lat, store.lng)
        val speed = prev.smoothSpeedMs.coerceIn(Config.MIN_SPEED_MS, Config.MAX_REASONABLE_SPEED_MS)
        val eta = computeEtaSeconds(distance, speed, store.enterRadiusMeters)
        return prev.copy(
            status = RiderStatus.RETURNING,
            smoothSpeedMs = speed,
            joinedQueueAtMs = 0L,
            returningStartedAtMs = nowMs,
            checkInSource = source,
            hasLeftStoreSinceDelivery = true,
            lastLat = lat,
            lastLng = lng,
            lastDistanceMeters = distance,
            lastEtaSeconds = eta,
            lastUpdatedAtMs = nowMs
        )
    }

    fun markOnDelivery(
        prev: LocalTrackingState,
        lat: Double,
        lng: Double,
        store: StoreConfig,
        nowMs: Long
    ): LocalTrackingState {
        val distance = GeoUtils.distanceMeters(lat, lng, store.lat, store.lng)
        return prev.copy(
            status = RiderStatus.ON_DELIVERY,
            joinedQueueAtMs = 0L,
            returningStartedAtMs = 0L,
            hasLeftStoreSinceDelivery = distance > store.exitRadiusMeters,
            lastLat = lat,
            lastLng = lng,
            lastDistanceMeters = distance,
            lastEtaSeconds = 0,
            lastUpdatedAtMs = nowMs
        )
    }

    fun markOffline(prev: LocalTrackingState, nowMs: Long): LocalTrackingState {
        return prev.copy(
            status = RiderStatus.OFFLINE,
            joinedQueueAtMs = 0L,
            returningStartedAtMs = 0L,
            lastEtaSeconds = 0,
            lastUpdatedAtMs = nowMs
        )
    }

    fun computeEtaSeconds(distanceMeters: Float, speedMs: Float, enterRadiusMeters: Float): Int {
        if (distanceMeters <= enterRadiusMeters) return 0
        val effectiveSpeed = speedMs.coerceIn(Config.MIN_SPEED_MS, Config.MAX_REASONABLE_SPEED_MS)
        // ETA estimates arrival at the store queue zone (enterRadiusMeters edge or store core)
        val effectiveDist = max(0f, distanceMeters - enterRadiusMeters * 0.5f)
        return max(15, (effectiveDist / effectiveSpeed).roundToInt())
    }

    fun buildLeaderboard(
        entries: List<RiderQueueEntry>,
        selfRiderId: String,
        store: StoreConfig,
        nowMs: Long,
        staleAfterMs: Long = Config.STALE_AFTER_MS,
        expireAfterMs: Long = Config.EXPIRE_AFTER_MS
    ): LeaderboardSnapshot {
        val active = entries.filter { entry ->
            entry.storeId == store.storeId &&
                entry.status != RiderStatus.OFFLINE &&
                (entry.riderId == selfRiderId || (nowMs - entry.updatedAtMs) <= expireAfterMs)
        }

        val waitingSorted = active
            .filter { it.status == RiderStatus.WAITING }
            .sortedWith(
                compareBy<RiderQueueEntry>(
                    { if (it.joinedQueueAtMs > 0L) it.joinedQueueAtMs else Long.MAX_VALUE },
                    { it.distanceMeters },
                    { it.riderId }
                )
            )

        val waitingItems = waitingSorted.mapIndexed { index, entry ->
            val joinedAt = if (entry.joinedQueueAtMs > 0L) entry.joinedQueueAtMs else entry.updatedAtMs
            WaitingRiderItem(
                entry = entry,
                waitPosition = index + 1,
                waitingDurationMs = max(0L, nowMs - joinedAt),
                isSelf = entry.riderId == selfRiderId,
                isStale = (nowMs - entry.updatedAtMs) > staleAfterMs
            )
        }

        val returningSorted = active
            .filter { it.status == RiderStatus.RETURNING }
            .sortedWith(
                compareBy<RiderQueueEntry>(
                    { if (it.etaSeconds > 0) it.etaSeconds else Int.MAX_VALUE },
                    { it.distanceMeters },
                    { -it.updatedAtMs },
                    { it.riderId }
                )
            )

        val returningItems = returningSorted.mapIndexed { index, entry ->
            val gap = if (index == 0) {
                null
            } else {
                max(0, entry.etaSeconds - returningSorted[index - 1].etaSeconds)
            }
            ReturningRiderItem(
                entry = entry,
                returningRank = index + 1,
                projectedOverallPosition = waitingItems.size + index + 1,
                etaGapFromAheadSec = gap,
                progressToStore = computeProgress(entry.distanceMeters, store.enterRadiusMeters),
                isSelf = entry.riderId == selfRiderId,
                isStale = (nowMs - entry.updatedAtMs) > staleAfterMs
            )
        }

        val onDeliveryCount = active.count { it.status == RiderStatus.ON_DELIVERY }
        val selfWaiting = waitingItems.firstOrNull { it.isSelf }
        val selfReturning = returningItems.firstOrNull { it.isSelf }
        val selfEntry = active.firstOrNull { it.riderId == selfRiderId }

        val selfPosition = when {
            selfWaiting != null -> SelfQueuePosition(
                status = RiderStatus.WAITING,
                waitingRank = selfWaiting.waitPosition,
                returningRank = null,
                projectedOverallPosition = selfWaiting.waitPosition,
                headline = if (selfWaiting.waitPosition == 1) {
                    "You are #1 · Next up!"
                } else {
                    "Waiting #${selfWaiting.waitPosition} in line"
                },
                subline = "At store · ${waitingItems.size} waiting, ${returningItems.size} returning"
            )

            selfReturning != null -> {
                val aheadReturning = selfReturning.returningRank - 1
                val sub = buildString {
                    append("ETA ${GeoUtils.formatEta(selfReturning.entry.etaSeconds)}")
                    append(" · ${GeoUtils.formatDistance(selfReturning.entry.distanceMeters)}")
                    if (aheadReturning > 0) {
                        append(" · $aheadReturning returning ahead")
                    } else if (waitingItems.isNotEmpty()) {
                        append(" · 1st returning after ${waitingItems.size} waiting")
                    }
                }
                SelfQueuePosition(
                    status = RiderStatus.RETURNING,
                    waitingRank = null,
                    returningRank = selfReturning.returningRank,
                    projectedOverallPosition = selfReturning.projectedOverallPosition,
                    headline = "Est. Queue #${selfReturning.projectedOverallPosition} Returning",
                    subline = sub
                )
            }

            selfEntry?.status == RiderStatus.ON_DELIVERY -> SelfQueuePosition(
                status = RiderStatus.ON_DELIVERY,
                waitingRank = null,
                returningRank = null,
                projectedOverallPosition = null,
                headline = "Out on Delivery",
                subline = "Tap Heading Back when finished · ${waitingItems.size} waiting, ${returningItems.size} returning"
            )

            else -> SelfQueuePosition(
                status = RiderStatus.OFFLINE,
                waitingRank = null,
                returningRank = null,
                projectedOverallPosition = null,
                headline = "GPS Auto-Queue Paused",
                subline = "Enable GPS — riders within 200m of store join the queue automatically"
            )
        }

        return LeaderboardSnapshot(
            waiting = waitingItems,
            returning = returningItems,
            onDeliveryCount = onDeliveryCount,
            selfPosition = selfPosition,
            generatedAtMs = nowMs
        )
    }

    private fun computeProgress(distanceMeters: Float, enterRadiusMeters: Float): Float {
        if (distanceMeters <= enterRadiusMeters) return 1f
        val remaining = distanceMeters - enterRadiusMeters
        val ratio = 1f - (remaining / Config.DEFAULT_PROGRESS_RANGE_METERS)
        return ratio.coerceIn(0.06f, 0.98f)
    }

    private fun updateSmoothSpeed(
        prev: LocalTrackingState,
        lat: Double,
        lng: Double,
        rawSpeedMs: Float,
        hasSpeed: Boolean,
        nowMs: Long
    ): Float {
        val displacementSpeed: Float? = if (prev.lastUpdatedAtMs > 0L && nowMs - prev.lastUpdatedAtMs >= 1000L) {
            val movedMeters = GeoUtils.distanceMeters(prev.lastLat, prev.lastLng, lat, lng)
            val dtSec = (nowMs - prev.lastUpdatedAtMs) / 1000f
            val speed = movedMeters / dtSec
            if (speed in 1.0f..Config.MAX_REASONABLE_SPEED_MS) speed else null
        } else {
            null
        }

        val measured = when {
            hasSpeed && rawSpeedMs >= 0.5f -> rawSpeedMs.coerceAtMost(Config.MAX_REASONABLE_SPEED_MS)
            displacementSpeed != null -> displacementSpeed
            else -> null
        }

        val basePrev = prev.smoothSpeedMs.coerceIn(Config.MIN_SPEED_MS, Config.MAX_REASONABLE_SPEED_MS)
        val blended = if (measured != null) {
            0.75f * basePrev + 0.25f * max(measured, Config.MIN_SPEED_MS)
        } else {
            0.90f * basePrev + 0.10f * Config.MIN_SPEED_MS
        }
        return blended.coerceIn(Config.MIN_SPEED_MS, Config.MAX_REASONABLE_SPEED_MS)
    }
}
