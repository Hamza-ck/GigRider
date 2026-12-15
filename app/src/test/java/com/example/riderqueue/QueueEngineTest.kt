package com.example.riderqueue

import com.example.riderqueue.domain.GeoUtils
import com.example.riderqueue.domain.LocalTrackingState
import com.example.riderqueue.domain.QueueEngine
import com.example.riderqueue.model.CheckInSource
import com.example.riderqueue.model.RiderQueueEntry
import com.example.riderqueue.model.RiderStatus
import com.example.riderqueue.model.StoreConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueEngineTest {

    private val store = StoreConfig()

    @Test
    fun `waiting riders sort FIFO and returning riders sort dynamically by ETA`() {
        val now = 1_000_000L
        val entries = listOf(
            entry("r2", RiderStatus.WAITING, joinedAt = now - 60_000L, dist = 30f, eta = 0, updated = now),
            entry("r1", RiderStatus.WAITING, joinedAt = now - 180_000L, dist = 80f, eta = 0, updated = now),
            entry("ret-far", RiderStatus.RETURNING, joinedAt = 0L, dist = 1800f, eta = 240, updated = now),
            entry("ret-fast", RiderStatus.RETURNING, joinedAt = 0L, dist = 600f, eta = 90, updated = now),
            entry("ret-mid", RiderStatus.RETURNING, joinedAt = 0L, dist = 1100f, eta = 150, updated = now),
            entry("stale", RiderStatus.RETURNING, joinedAt = 0L, dist = 400f, eta = 50, updated = now - 400_000L),
            entry("other-store", RiderStatus.WAITING, storeId = "other", joinedAt = now - 999_000L, dist = 10f, eta = 0, updated = now)
        )

        val snap = QueueEngine.buildLeaderboard(entries, selfRiderId = "ret-mid", store = store, nowMs = now)

        assertEquals(listOf("r1", "r2"), snap.waiting.map { it.entry.riderId })
        assertEquals(listOf(1, 2), snap.waiting.map { it.waitPosition })

        assertEquals(listOf("ret-fast", "ret-mid", "ret-far"), snap.returning.map { it.entry.riderId })
        assertEquals(listOf(3, 4, 5), snap.returning.map { it.projectedOverallPosition })
        assertNull(snap.returning[0].etaGapFromAheadSec)
        assertEquals(60, snap.returning[1].etaGapFromAheadSec)
        assertEquals(90, snap.returning[2].etaGapFromAheadSec)

        assertEquals(4, snap.selfPosition.projectedOverallPosition)
        assertTrue(snap.selfPosition.headline.contains("#4"))
    }

    @Test
    fun `geofence hysteresis keeps waiting rank during GPS jitter up to 280m`() {
        val t0 = 100_000L
        val (atStoreLat, atStoreLng) = GeoUtils.offsetCoordinate(store.lat, store.lng, 50.0, 0.0)
        val joined = QueueEngine.evaluateLocation(
            prev = LocalTrackingState(),
            lat = atStoreLat,
            lng = atStoreLng,
            rawSpeedMs = 0f,
            hasSpeed = false,
            store = store,
            nowMs = t0
        )
        assertEquals(RiderStatus.WAITING, joined.status)
        assertEquals(t0, joined.joinedQueueAtMs)

        // Jitter at 240m (between 200m enter and 280m exit) should preserve WAITING and original join timestamp
        val (jitterLat, jitterLng) = GeoUtils.offsetCoordinate(store.lat, store.lng, 240.0, 0.0)
        val afterJitter = QueueEngine.evaluateLocation(
            prev = joined,
            lat = jitterLat,
            lng = jitterLng,
            rawSpeedMs = 1f,
            hasSpeed = true,
            store = store,
            nowMs = t0 + 15_000L
        )
        assertEquals(RiderStatus.WAITING, afterJitter.status)
        assertEquals(t0, afterJitter.joinedQueueAtMs)

        // Crossing past 280m exits into RETURNING
        val (awayLat, awayLng) = GeoUtils.offsetCoordinate(store.lat, store.lng, 350.0, 0.0)
        val exited = QueueEngine.evaluateLocation(
            prev = afterJitter,
            lat = awayLat,
            lng = awayLng,
            rawSpeedMs = 8f,
            hasSpeed = true,
            store = store,
            nowMs = t0 + 30_000L
        )
        assertEquals(RiderStatus.RETURNING, exited.status)
        assertTrue(exited.lastEtaSeconds > 0)
    }

    @Test
    fun `on delivery inside store parking lot does not immediately snap back to waiting`() {
        val t0 = 500_000L
        val (lotLat, lotLng) = GeoUtils.offsetCoordinate(store.lat, store.lng, 30.0, 0.0)
        val waiting = QueueEngine.checkInWaiting(
            prev = LocalTrackingState(),
            lat = lotLat,
            lng = lotLng,
            store = store,
            source = CheckInSource.GPS_GEOFENCE,
            nowMs = t0
        )
        val onDelivery = QueueEngine.markOnDelivery(waiting, lotLat, lotLng, store, t0 + 5_000L)
        assertEquals(RiderStatus.ON_DELIVERY, onDelivery.status)

        // Still inside 200m before departing store
        val stillInLot = QueueEngine.evaluateLocation(
            prev = onDelivery,
            lat = lotLat,
            lng = lotLng,
            rawSpeedMs = 4f,
            hasSpeed = true,
            store = store,
            nowMs = t0 + 12_000L
        )
        assertEquals(RiderStatus.ON_DELIVERY, stillInLot.status)

        // Once outside exit radius (400m), returning later inside 200m auto-joins WAITING
        val (outLat, outLng) = GeoUtils.offsetCoordinate(store.lat, store.lng, 400.0, 0.0)
        val outFar = QueueEngine.evaluateLocation(
            prev = stillInLot,
            lat = outLat,
            lng = outLng,
            rawSpeedMs = 9f,
            hasSpeed = true,
            store = store,
            nowMs = t0 + 60_000L
        )
        assertEquals(RiderStatus.ON_DELIVERY, outFar.status)
        assertTrue(outFar.hasLeftStoreSinceDelivery)

        val returned = QueueEngine.evaluateLocation(
            prev = outFar,
            lat = lotLat,
            lng = lotLng,
            rawSpeedMs = 6f,
            hasSpeed = true,
            store = store,
            nowMs = t0 + 180_000L
        )
        assertEquals(RiderStatus.WAITING, returned.status)
    }

    private fun entry(
        id: String,
        status: RiderStatus,
        storeId: String = store.storeId,
        joinedAt: Long,
        dist: Float,
        eta: Int,
        updated: Long
    ) = RiderQueueEntry(
        riderId = id,
        storeId = storeId,
        riderName = "Rider $id",
        status = status,
        lat = store.lat,
        lng = store.lng,
        distanceMeters = dist,
        speedMs = 7f,
        etaSeconds = eta,
        checkInSource = CheckInSource.GPS_GEOFENCE,
        joinedQueueAtMs = joinedAt,
        returningStartedAtMs = 0L,
        updatedAtMs = updated
    )
}
