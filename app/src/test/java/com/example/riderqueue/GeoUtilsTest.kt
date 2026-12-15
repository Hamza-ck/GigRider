package com.example.riderqueue

import com.example.riderqueue.domain.GeoUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoUtilsTest {

    @Test
    fun `offsetCoordinate produces expected distance from store`() {
        val storeLat = Config.DEFAULT_STORE_LAT
        val storeLng = Config.DEFAULT_STORE_LNG

        val (lat1, lng1) = GeoUtils.offsetCoordinate(storeLat, storeLng, 1000.0, 0.0)
        val distNorth = GeoUtils.distanceMeters(storeLat, storeLng, lat1, lng1)
        assertTrue("Expected ~1000m, got $distNorth", distNorth in 990f..1010f)

        val (lat2, lng2) = GeoUtils.offsetCoordinate(storeLat, storeLng, 0.0, 500.0)
        val distEast = GeoUtils.distanceMeters(storeLat, storeLng, lat2, lng2)
        assertTrue("Expected ~500m, got $distEast", distEast in 490f..510f)
    }

    @Test
    fun `formats distance and eta cleanly`() {
        assertEquals("320 m", GeoUtils.formatDistance(320f))
        assertEquals("1.4 km", GeoUtils.formatDistance(1420f))
        assertEquals("At store", GeoUtils.formatEta(0))
        assertEquals("< 1 min", GeoUtils.formatEta(35))
        assertEquals("4 min", GeoUtils.formatEta(240))
        assertEquals("25 km/h", GeoUtils.formatSpeedKmh(7.0f))
    }
}
