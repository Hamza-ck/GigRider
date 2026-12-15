package com.example.riderqueue.domain

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object GeoUtils {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val sinLat = sin(dLat / 2.0)
        val sinLng = sin(dLng / 2.0)
        val a = sinLat * sinLat + cos(rLat1) * cos(rLat2) * sinLng * sinLng
        val c = 2.0 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return (EARTH_RADIUS_METERS * c).toFloat()
    }

    fun offsetCoordinate(
        baseLat: Double,
        baseLng: Double,
        northMeters: Double,
        eastMeters: Double
    ): Pair<Double, Double> {
        val dLat = Math.toDegrees(northMeters / EARTH_RADIUS_METERS)
        val cosLat = cos(Math.toRadians(baseLat)).coerceAtLeast(0.1)
        val dLng = Math.toDegrees(eastMeters / (EARTH_RADIUS_METERS * cosLat))
        return (baseLat + dLat) to (baseLng + dLng)
    }

    fun formatDistance(meters: Float): String {
        val clamped = max(0f, meters)
        return if (clamped < 1000f) {
            "${clamped.roundToInt()} m"
        } else {
            String.format(Locale.US, "%.1f km", clamped / 1000f)
        }
    }

    fun formatEta(etaSeconds: Int): String {
        if (etaSeconds <= 0) return "At store"
        if (etaSeconds < 60) return "< 1 min"
        val totalMin = (etaSeconds / 60f).roundToInt().coerceAtLeast(1)
        return if (totalMin < 60) {
            "$totalMin min"
        } else {
            val h = totalMin / 60
            val m = totalMin % 60
            String.format(Locale.US, "%dh %02dm", h, m)
        }
    }

    fun formatEtaCompact(etaSeconds: Int): String {
        if (etaSeconds <= 0) return "Now"
        if (etaSeconds < 60) return "${etaSeconds}s"
        val mins = (etaSeconds / 60f).roundToInt().coerceAtLeast(1)
        return "${mins}m"
    }

    fun formatDuration(durationMs: Long): String {
        val totalSec = max(0L, durationMs / 1000L)
        if (totalSec < 60L) return "${totalSec}s"
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return if (mins < 60L) {
            "${mins}m ${String.format(Locale.US, "%02d", secs)}s"
        } else {
            val hours = mins / 60L
            val remMins = mins % 60L
            "${hours}h ${String.format(Locale.US, "%02d", remMins)}m"
        }
    }

    fun formatSpeedKmh(speedMs: Float): String {
        val kmh = (max(0f, speedMs) * 3.6f).roundToInt()
        return "$kmh km/h"
    }

    fun formatGapSeconds(gapSeconds: Int): String {
        if (gapSeconds <= 5) return "neck & neck"
        if (gapSeconds < 60) return "+${gapSeconds}s behind"
        val mins = gapSeconds / 60
        val secs = gapSeconds % 60
        return if (secs == 0) "+${mins}m behind" else "+${mins}m ${secs}s behind"
    }

    fun formatFreshness(updatedAtMs: Long, nowMs: Long): String {
        val ageMs = max(0L, nowMs - updatedAtMs)
        return when {
            ageMs <= 12_000L -> "live"
            ageMs < 60_000L -> "${ageMs / 1000L}s ago"
            else -> "${ageMs / 60_000L}m ago"
        }
    }
}
