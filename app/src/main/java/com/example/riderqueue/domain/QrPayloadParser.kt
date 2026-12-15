package com.example.riderqueue.domain

import com.example.riderqueue.model.StoreConfig
import java.net.URLDecoder
import java.net.URLEncoder

data class ParsedQrCheckIn(
    val storeId: String,
    val storeName: String?,
    val lat: Double?,
    val lng: Double?,
    val rawPayload: String
)

object QrPayloadParser {

    fun buildStoreQrUri(store: StoreConfig): String {
        val id = URLEncoder.encode(store.storeId.trim(), Charsets.UTF_8.name())
        val name = URLEncoder.encode(store.storeName.trim(), Charsets.UTF_8.name())
        return "riderqueue://checkin?store=$id&name=$name&lat=${store.lat}&lng=${store.lng}"
    }

    fun parse(raw: String?, fallbackStore: StoreConfig): ParsedQrCheckIn? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        // 1. Canonical deep link: riderqueue://checkin?store=...&name=...&lat=...&lng=...
        if (text.startsWith("riderqueue://", ignoreCase = true)) {
            val queryIdx = text.indexOf('?')
            if (queryIdx >= 0 && queryIdx + 1 < text.length) {
                val params = parseQueryParams(text.substring(queryIdx + 1))
                val storeId = params["store"]?.takeIf { it.isNotBlank() } ?: fallbackStore.storeId
                val storeName = params["name"]?.takeIf { it.isNotBlank() }
                val lat = params["lat"]?.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                val lng = params["lng"]?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                return ParsedQrCheckIn(
                    storeId = sanitizeStoreId(storeId),
                    storeName = storeName,
                    lat = lat,
                    lng = lng,
                    rawPayload = text
                )
            }
            return ParsedQrCheckIn(
                storeId = fallbackStore.storeId,
                storeName = fallbackStore.storeName,
                lat = null,
                lng = null,
                rawPayload = text
            )
        }

        // 2. JSON payload: {"storeId":"...","storeName":"...","lat":...,"lng":...}
        if (text.startsWith("{") && text.endsWith("}")) {
            val storeId = extractJsonString(text, "storeId")
                ?: extractJsonString(text, "store_id")
                ?: extractJsonString(text, "store")
            val storeName = extractJsonString(text, "storeName")
                ?: extractJsonString(text, "store_name")
                ?: extractJsonString(text, "name")
            val lat = extractJsonNumber(text, "lat")?.takeIf { it in -90.0..90.0 }
            val lng = extractJsonNumber(text, "lng")?.takeIf { it in -180.0..180.0 }
            if (!storeId.isNullOrBlank()) {
                return ParsedQrCheckIn(
                    storeId = sanitizeStoreId(storeId),
                    storeName = storeName,
                    lat = lat,
                    lng = lng,
                    rawPayload = text
                )
            }
        }

        // 3. Plain store token (e.g. "blinkit-store-1") or any store wall QR code
        val looksLikeSimpleStoreCode = !text.contains("://") &&
            !text.contains('\n') &&
            text.length in 3..48 &&
            text.all { it.isLetterOrDigit() || it == '-' || it == '_' }

        return ParsedQrCheckIn(
            storeId = if (looksLikeSimpleStoreCode) sanitizeStoreId(text) else fallbackStore.storeId,
            storeName = fallbackStore.storeName,
            lat = null,
            lng = null,
            rawPayload = text
        )
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (pair in query.split('&')) {
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = decode(pair.substring(0, eq))
                val v = decode(pair.substring(eq + 1))
                result[k] = v
            }
        }
        return result
    }

    private fun decode(value: String): String {
        return runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)
    }

    private fun sanitizeStoreId(value: String): String {
        return value.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "-")
    }

    private fun extractJsonString(json: String, key: String): String? {
        val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"([^\"]*)\"")
        return regex.find(json)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun extractJsonNumber(json: String, key: String): Double? {
        val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
        return regex.find(json)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }
}
