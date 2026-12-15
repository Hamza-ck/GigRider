package com.example.riderqueue.data

import com.example.riderqueue.model.CheckInSource
import com.example.riderqueue.model.RiderQueueEntry
import com.example.riderqueue.model.RiderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

sealed class RealtimeEvent {
    data object Connected : RealtimeEvent()
    data class Upsert(val entry: RiderQueueEntry) : RealtimeEvent()
    data class Delete(val riderId: String) : RealtimeEvent()
    data class Disconnected(val reason: String) : RealtimeEvent()
}

class SupabaseQueueClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val refCounter = AtomicInteger(1)

    suspend fun fetchStoreQueue(
        supabaseUrl: String,
        anonKey: String,
        storeId: String
    ): Result<Pair<List<RiderQueueEntry>, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(supabaseUrl)
            val encodedStore = URLEncoder.encode(storeId, Charsets.UTF_8.name())
            val url = "$base/rest/v1/rider_queue" +
                "?store_id=eq.$encodedStore" +
                "&status=in.(WAITING,RETURNING,ON_DELIVERY)" +
                "&select=*"

            val requestBuilder = Request.Builder()
                .url(url)
                .get()
                .addHeader("apikey", anonKey)
                .addHeader("Accept", "application/json")
            if (!anonKey.startsWith("sb_")) {
                requestBuilder.addHeader("Authorization", "Bearer $anonKey")
            }

            val localBefore = System.currentTimeMillis()
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val localAfter = System.currentTimeMillis()
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Supabase GET ${response.code}: $bodyStr")
                }
                val serverOffset = estimateServerOffsetMs(response.header("Date"), localBefore, localAfter)
                val array = JSONArray(bodyStr)
                val list = buildList {
                    for (i in 0 until array.length()) {
                        parseEntry(array.getJSONObject(i))?.let { add(it) }
                    }
                }
                list to serverOffset
            }
        }
    }

    suspend fun upsertRider(
        supabaseUrl: String,
        anonKey: String,
        entry: RiderQueueEntry
    ): Result<RiderQueueEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(supabaseUrl)
            val url = "$base/rest/v1/rider_queue?on_conflict=rider_id"
            val payload = JSONObject().apply {
                put("rider_id", entry.riderId)
                put("store_id", entry.storeId)
                put("rider_name", entry.riderName)
                put("bike_tag", entry.bikeTag)
                put("status", entry.status.name)
                put("lat", entry.lat)
                put("lng", entry.lng)
                put("distance_meters", entry.distanceMeters.toDouble())
                put("speed_ms", entry.speedMs.toDouble())
                put("eta_seconds", entry.etaSeconds)
                put("check_in_source", entry.checkInSource.name)
                put("joined_queue_at", entry.joinedQueueAtMs)
                put("returning_started_at", entry.returningStartedAtMs)
            }

            val requestBuilder = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .addHeader("apikey", anonKey)
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=merge-duplicates,return=representation")
            if (!anonKey.startsWith("sb_")) {
                requestBuilder.addHeader("Authorization", "Bearer $anonKey")
            }

            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Supabase UPSERT ${response.code}: $bodyStr")
                }
                val arr = JSONArray(bodyStr)
                if (arr.length() > 0) {
                    parseEntry(arr.getJSONObject(0)) ?: entry
                } else {
                    entry
                }
            }
        }
    }

    fun openRealtimeSocket(
        supabaseUrl: String,
        anonKey: String,
        storeId: String,
        onEvent: (RealtimeEvent) -> Unit
    ): WebSocketSessionHandle {
        val base = normalizeBaseUrl(supabaseUrl)
        val wsBase = when {
            base.startsWith("https://", ignoreCase = true) -> "wss://" + base.removePrefix("https://")
            base.startsWith("http://", ignoreCase = true) -> "ws://" + base.removePrefix("http://")
            else -> "wss://$base"
        }
        val encodedKey = URLEncoder.encode(anonKey, Charsets.UTF_8.name())
        val wsUrl = "$wsBase/realtime/v1/websocket?apikey=$encodedKey&vsn=1.0.0"
        val topic = "realtime:store-$storeId"
        val joinRef = nextRef()

        val request = Request.Builder().url(wsUrl).build()
        val socket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val payloadObj = JSONObject().apply {
                        if (!anonKey.startsWith("sb_")) {
                            put("access_token", anonKey)
                        }
                        put(
                            "config",
                            JSONObject().apply {
                                put("broadcast", JSONObject().apply {
                                    put("ack", false)
                                    put("self", false)
                                })
                                put("presence", JSONObject().apply {
                                    put("enabled", false)
                                })
                                put("private", false)
                                put(
                                    "postgres_changes",
                                    JSONArray().put(
                                        JSONObject().apply {
                                            put("event", "*")
                                            put("schema", "public")
                                            put("table", "rider_queue")
                                            put("filter", "store_id=eq.$storeId")
                                        }
                                    )
                                )
                            }
                        )
                    }
                    val joinMsg = JSONObject().apply {
                        put("topic", topic)
                        put("event", "phx_join")
                        put("ref", joinRef)
                        put("join_ref", joinRef)
                        put("payload", payloadObj)
                    }
                    webSocket.send(joinMsg.toString())
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val msg = JSONObject(text)
                        val event = msg.optString("event")
                        val payload = msg.optJSONObject("payload") ?: return@runCatching
                        when (event) {
                            "phx_reply" -> {
                                if (msg.optString("ref") == joinRef) {
                                    if (payload.optString("status") == "ok") {
                                        onEvent(RealtimeEvent.Connected)
                                    } else {
                                        val reason = payload.optJSONObject("response")
                                            ?.optString("reason")
                                            ?.ifBlank { "Realtime join rejected" }
                                            ?: "Realtime join rejected"
                                        onEvent(RealtimeEvent.Disconnected(reason))
                                    }
                                }
                            }

                            "phx_close", "phx_error" -> {
                                onEvent(RealtimeEvent.Disconnected("Realtime channel $event"))
                            }

                            "postgres_changes" -> {
                                val data = payload.optJSONObject("data") ?: return@runCatching
                                val changeType = data.optString("type").uppercase()
                                when (changeType) {
                                    "INSERT", "UPDATE" -> {
                                        val record = data.optJSONObject("record") ?: return@runCatching
                                        parseEntry(record)?.let { onEvent(RealtimeEvent.Upsert(it)) }
                                    }

                                    "DELETE" -> {
                                        val oldRecord = data.optJSONObject("old_record") ?: return@runCatching
                                        val riderId = oldRecord.optString("rider_id")
                                        if (riderId.isNotBlank()) {
                                            onEvent(RealtimeEvent.Delete(riderId))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    onEvent(RealtimeEvent.Disconnected(reason.ifBlank { "Closed ($code)" }))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onEvent(RealtimeEvent.Disconnected(t.message ?: "Socket error"))
                }
            }
        )

        return WebSocketSessionHandle(socket, ::nextRef)
    }

    private fun nextRef(): String = refCounter.getAndIncrement().toString()

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        require(trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            "Supabase URL must start with https:// or http://"
        }
        return trimmed
    }

    private fun parseEntry(obj: JSONObject): RiderQueueEntry? {
        val riderId = obj.optString("rider_id").trim()
        val storeId = obj.optString("store_id").trim()
        val riderName = obj.optString("rider_name").trim()
        if (riderId.isEmpty() || storeId.isEmpty() || riderName.isEmpty()) return null

        val updatedAtMs = obj.optLong("updated_at_ms", 0L).takeIf { it > 0L }
            ?: parseIsoTimestampMs(obj.optString("updated_at"))
            ?: System.currentTimeMillis()

        return RiderQueueEntry(
            riderId = riderId,
            storeId = storeId,
            riderName = riderName,
            bikeTag = obj.optString("bike_tag", ""),
            status = RiderStatus.fromWire(obj.optString("status")),
            lat = obj.optDouble("lat", 0.0),
            lng = obj.optDouble("lng", 0.0),
            distanceMeters = obj.optDouble("distance_meters", 0.0).toFloat(),
            speedMs = obj.optDouble("speed_ms", 3.0).toFloat(),
            etaSeconds = obj.optInt("eta_seconds", 0),
            checkInSource = CheckInSource.fromWire(obj.optString("check_in_source")),
            joinedQueueAtMs = obj.optLong("joined_queue_at", 0L),
            returningStartedAtMs = obj.optLong("returning_started_at", 0L),
            updatedAtMs = updatedAtMs
        )
    }

    private fun parseIsoTimestampMs(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
    }

    private fun estimateServerOffsetMs(dateHeader: String?, localBefore: Long, localAfter: Long): Long {
        if (dateHeader.isNullOrBlank()) return 0L
        return runCatching {
            val serverMs = java.time.ZonedDateTime.parse(
                dateHeader,
                java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            ).toInstant().toEpochMilli()
            val localMid = (localBefore + localAfter) / 2L
            serverMs - localMid
        }.getOrDefault(0L)
    }
}

class WebSocketSessionHandle(
    private val socket: WebSocket,
    private val refProvider: () -> String
) {
    fun sendHeartbeat(): Boolean {
        val msg = JSONObject().apply {
            put("topic", "phoenix")
            put("event", "heartbeat")
            put("payload", JSONObject())
            put("ref", refProvider())
        }
        return socket.send(msg.toString())
    }

    fun close() {
        socket.close(1000, "Client closed")
    }
}
