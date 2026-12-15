package com.example.riderqueue.data

import com.example.riderqueue.domain.GeoUtils
import org.json.JSONArray
import org.json.JSONObject

object BridgeSerializer {

    fun toStateJson(
        state: QueueUiState,
        hasLocationPermission: Boolean,
        hasOverlayPermission: Boolean
    ): String {
        val settings = state.settings
        val store = settings.store
        val snap = state.leaderboard
        val nowMs = snap.generatedAtMs

        val root = JSONObject().apply {
            put("connectionState", state.connectionState.name)
            put("isTrackingServiceRunning", state.isTrackingServiceRunning)
            put("isSyncing", state.isSyncing)
            put("syncError", state.syncError ?: JSONObject.NULL)
            put("statusBanner", state.statusBanner ?: JSONObject.NULL)

            put(
                "permissions",
                JSONObject().apply {
                    put("hasLocationPermission", hasLocationPermission)
                    put("hasOverlayPermission", hasOverlayPermission)
                }
            )

            put(
                "settings",
                JSONObject().apply {
                    put("riderId", settings.riderId)
                    put("riderName", settings.riderName)
                    put("bikeTag", settings.bikeTag)
                    put("supabaseUrl", settings.supabaseUrl)
                    put("supabaseAnonKey", settings.supabaseAnonKey)
                    put("cartoApiKey", settings.cartoApiKey)
                    put("floatingOverlayEnabled", settings.floatingOverlayEnabled)
                    put("hasSupabaseConfig", settings.hasSupabaseConfig)
                    put(
                        "store",
                        JSONObject().apply {
                            put("storeId", store.storeId)
                            put("storeName", store.storeName)
                            put("lat", store.lat)
                            put("lng", store.lng)
                            put("enterRadiusMeters", store.enterRadiusMeters.toDouble())
                            put("exitRadiusMeters", store.exitRadiusMeters.toDouble())
                        }
                    )
                }
            )

            put(
                "localState",
                JSONObject().apply {
                    put("status", state.localState.status.name)
                    put("smoothSpeedMs", state.localState.smoothSpeedMs.toDouble())
                    put("speedFormatted", GeoUtils.formatSpeedKmh(state.localState.smoothSpeedMs))
                    put("lastLat", state.localState.lastLat)
                    put("lastLng", state.localState.lastLng)
                    put("lastDistanceMeters", state.localState.lastDistanceMeters.toDouble())
                    put("distanceFormatted", GeoUtils.formatDistance(state.localState.lastDistanceMeters))
                    put("lastEtaSeconds", state.localState.lastEtaSeconds)
                    put("etaFormatted", GeoUtils.formatEta(state.localState.lastEtaSeconds))
                    put("lastUpdatedAtMs", state.localState.lastUpdatedAtMs)
                }
            )

            put(
                "leaderboard",
                JSONObject().apply {
                    put("generatedAtMs", snap.generatedAtMs)
                    put("onDeliveryCount", snap.onDeliveryCount)
                    put(
                        "selfPosition",
                        JSONObject().apply {
                            put("status", snap.selfPosition.status.name)
                            put("waitingRank", snap.selfPosition.waitingRank ?: JSONObject.NULL)
                            put("returningRank", snap.selfPosition.returningRank ?: JSONObject.NULL)
                            put(
                                "projectedOverallPosition",
                                snap.selfPosition.projectedOverallPosition ?: JSONObject.NULL
                            )
                            put("headline", snap.selfPosition.headline)
                            put("subline", snap.selfPosition.subline)
                        }
                    )

                    val waitingArr = JSONArray()
                    snap.waiting.forEach { item ->
                        val e = item.entry
                        waitingArr.put(
                            JSONObject().apply {
                                put("riderId", e.riderId)
                                put("riderName", e.riderName)
                                put("bikeTag", e.bikeTag)
                                put("lat", e.lat)
                                put("lng", e.lng)
                                put("distanceMeters", e.distanceMeters.toDouble())
                                put("distanceFormatted", GeoUtils.formatDistance(e.distanceMeters))
                                put("speedMs", e.speedMs.toDouble())
                                put("checkInSource", e.checkInSource.label)
                                put("waitPosition", item.waitPosition)
                                put("waitingDurationMs", item.waitingDurationMs)
                                put("waitFormatted", GeoUtils.formatDuration(item.waitingDurationMs))
                                put("isSelf", item.isSelf)
                                put("isStale", item.isStale)
                                put("updatedAtMs", e.updatedAtMs)
                                put("freshnessLabel", GeoUtils.formatFreshness(e.updatedAtMs, nowMs))
                            }
                        )
                    }
                    put("waiting", waitingArr)

                    val returningArr = JSONArray()
                    snap.returning.forEach { item ->
                        val e = item.entry
                        returningArr.put(
                            JSONObject().apply {
                                put("riderId", e.riderId)
                                put("riderName", e.riderName)
                                put("bikeTag", e.bikeTag)
                                put("lat", e.lat)
                                put("lng", e.lng)
                                put("distanceMeters", e.distanceMeters.toDouble())
                                put("distanceFormatted", GeoUtils.formatDistance(e.distanceMeters))
                                put("speedMs", e.speedMs.toDouble())
                                put("speedFormatted", GeoUtils.formatSpeedKmh(e.speedMs))
                                put("etaSeconds", e.etaSeconds)
                                put("etaFormatted", GeoUtils.formatEta(e.etaSeconds))
                                put("etaCompact", GeoUtils.formatEtaCompact(e.etaSeconds))
                                put("returningRank", item.returningRank)
                                put("projectedOverallPosition", item.projectedOverallPosition)
                                put("etaGapFromAheadSec", item.etaGapFromAheadSec ?: JSONObject.NULL)
                                put(
                                    "gapFormatted",
                                    item.etaGapFromAheadSec?.let { GeoUtils.formatGapSeconds(it) }
                                        ?: "Leading return race"
                                )
                                put("progressToStore", item.progressToStore.toDouble())
                                put("isSelf", item.isSelf)
                                put("isStale", item.isStale)
                                put("updatedAtMs", e.updatedAtMs)
                                put("freshnessLabel", GeoUtils.formatFreshness(e.updatedAtMs, nowMs))
                            }
                        )
                    }
                    put("returning", returningArr)
                }
            )
        }
        return root.toString()
    }
}
