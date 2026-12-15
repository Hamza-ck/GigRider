package com.example.riderqueue

import com.example.riderqueue.domain.QrPayloadParser
import com.example.riderqueue.model.StoreConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QrPayloadParserTest {

    private val defaultStore = StoreConfig()

    @Test
    fun `parses generated canonical store QR URI`() {
        val uri = QrPayloadParser.buildStoreQrUri(defaultStore)
        val parsed = QrPayloadParser.parse(uri, defaultStore)

        assertNotNull(parsed)
        assertEquals(defaultStore.storeId, parsed?.storeId)
        assertEquals(defaultStore.storeName, parsed?.storeName)
        assertEquals(defaultStore.lat, parsed?.lat ?: 0.0, 0.000001)
        assertEquals(defaultStore.lng, parsed?.lng ?: 0.0, 0.000001)
    }

    @Test
    fun `parses JSON store QR payload and plain store token`() {
        val json = """{"storeId":"blinkit-howrah-2","storeName":"Howrah Store","lat":22.58,"lng":88.33}"""
        val parsedJson = QrPayloadParser.parse(json, defaultStore)
        assertEquals("blinkit-howrah-2", parsedJson?.storeId)
        assertEquals("Howrah Store", parsedJson?.storeName)

        val parsedPlain = QrPayloadParser.parse("BLINKIT_SOUTH_1", defaultStore)
        assertEquals("blinkit_south_1", parsedPlain?.storeId)

        assertNull(QrPayloadParser.parse("   ", defaultStore))
    }
}
