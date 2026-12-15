package com.example.riderqueue.model

import com.example.riderqueue.Config

enum class RiderStatus {
    WAITING,
    RETURNING,
    ON_DELIVERY,
    OFFLINE;

    companion object {
        fun fromWire(value: String?): RiderStatus {
            return entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: OFFLINE
        }
    }
}

enum class CheckInSource(val label: String) {
    GPS_GEOFENCE("GPS"),
    QR_SCAN("QR"),
    MANUAL_TAP("TAP");

    companion object {
        fun fromWire(value: String?): CheckInSource {
            return entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: GPS_GEOFENCE
        }
    }
}

enum class ConnectionState {
    UNCONFIGURED,
    CONNECTING,
    LIVE_REALTIME,
    POLLING_FALLBACK
}

data class StoreConfig(
    val storeId: String = Config.DEFAULT_STORE_ID,
    val storeName: String = Config.DEFAULT_STORE_NAME,
    val lat: Double = Config.DEFAULT_STORE_LAT,
    val lng: Double = Config.DEFAULT_STORE_LNG,
    val enterRadiusMeters: Float = Config.ENTER_RADIUS_METERS,
    val exitRadiusMeters: Float = Config.EXIT_RADIUS_METERS
)

data class RiderQueueEntry(
    val riderId: String,
    val storeId: String,
    val riderName: String,
    val bikeTag: String = "",
    val status: RiderStatus,
    val lat: Double,
    val lng: Double,
    val distanceMeters: Float,
    val speedMs: Float,
    val etaSeconds: Int,
    val checkInSource: CheckInSource,
    val joinedQueueAtMs: Long,
    val returningStartedAtMs: Long,
    val updatedAtMs: Long
)

data class WaitingRiderItem(
    val entry: RiderQueueEntry,
    val waitPosition: Int,
    val waitingDurationMs: Long,
    val isSelf: Boolean,
    val isStale: Boolean
)

data class ReturningRiderItem(
    val entry: RiderQueueEntry,
    val returningRank: Int,
    val projectedOverallPosition: Int,
    val etaGapFromAheadSec: Int?,
    val progressToStore: Float,
    val isSelf: Boolean,
    val isStale: Boolean
)

data class SelfQueuePosition(
    val status: RiderStatus,
    val waitingRank: Int?,
    val returningRank: Int?,
    val projectedOverallPosition: Int?,
    val headline: String,
    val subline: String
)

data class LeaderboardSnapshot(
    val waiting: List<WaitingRiderItem>,
    val returning: List<ReturningRiderItem>,
    val onDeliveryCount: Int,
    val selfPosition: SelfQueuePosition,
    val generatedAtMs: Long
)
