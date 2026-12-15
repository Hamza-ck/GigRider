package com.example.riderqueue.data

import android.content.Context
import android.content.SharedPreferences
import com.example.riderqueue.Config
import com.example.riderqueue.model.StoreConfig
import java.util.UUID

data class AppSettings(
    val riderId: String,
    val riderName: String,
    val bikeTag: String,
    val store: StoreConfig,
    val supabaseUrl: String,
    val supabaseAnonKey: String,
    val cartoApiKey: String,
    val floatingOverlayEnabled: Boolean
) {
    val hasSupabaseConfig: Boolean
        get() = supabaseUrl.isNotBlank() && supabaseAnonKey.isNotBlank()
}

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppSettings {
        var riderId = prefs.getString(KEY_RIDER_ID, null).orEmpty()
        if (riderId.isBlank()) {
            riderId = "rider-${UUID.randomUUID().toString().take(8)}"
            prefs.edit().putString(KEY_RIDER_ID, riderId).apply()
        }

        val riderName = prefs.getString(KEY_RIDER_NAME, null).orEmpty().ifBlank {
            "Rider ${riderId.takeLast(4).uppercase()}"
        }
        val bikeTag = prefs.getString(KEY_BIKE_TAG, "") ?: ""

        val storeId = prefs.getString(KEY_STORE_ID, Config.DEFAULT_STORE_ID)
            ?.ifBlank { Config.DEFAULT_STORE_ID } ?: Config.DEFAULT_STORE_ID
        val storeName = prefs.getString(KEY_STORE_NAME, Config.DEFAULT_STORE_NAME)
            ?.ifBlank { Config.DEFAULT_STORE_NAME } ?: Config.DEFAULT_STORE_NAME
        val storeLat = prefs.getString(KEY_STORE_LAT, null)?.toDoubleOrNull()
            ?: Config.DEFAULT_STORE_LAT
        val storeLng = prefs.getString(KEY_STORE_LNG, null)?.toDoubleOrNull()
            ?: Config.DEFAULT_STORE_LNG

        val savedUrl = prefs.getString(KEY_SUPABASE_URL, null)?.trim().orEmpty()
        val savedKey = prefs.getString(KEY_SUPABASE_ANON_KEY, null)?.trim().orEmpty()
        val savedCarto = prefs.getString(KEY_CARTO_API_KEY, null)?.trim()
        val supabaseUrl = savedUrl.ifBlank { Config.DEFAULT_SUPABASE_URL }
        val supabaseKey = savedKey.ifBlank { Config.DEFAULT_SUPABASE_ANON_KEY }
        val cartoKey = savedCarto ?: Config.DEFAULT_CARTO_API_KEY
        val overlayEnabled = prefs.getBoolean(KEY_FLOATING_OVERLAY, false)

        return AppSettings(
            riderId = riderId,
            riderName = riderName,
            bikeTag = bikeTag,
            store = StoreConfig(
                storeId = storeId,
                storeName = storeName,
                lat = storeLat,
                lng = storeLng,
                enterRadiusMeters = Config.ENTER_RADIUS_METERS,
                exitRadiusMeters = Config.EXIT_RADIUS_METERS
            ),
            supabaseUrl = supabaseUrl,
            supabaseAnonKey = supabaseKey,
            cartoApiKey = cartoKey,
            floatingOverlayEnabled = overlayEnabled
        )
    }

    fun saveProfileAndConnection(
        riderName: String,
        bikeTag: String,
        store: StoreConfig,
        supabaseUrl: String,
        supabaseAnonKey: String,
        cartoApiKey: String,
        floatingOverlayEnabled: Boolean
    ): AppSettings {
        prefs.edit()
            .putString(KEY_RIDER_NAME, riderName.trim())
            .putString(KEY_BIKE_TAG, bikeTag.trim())
            .putString(KEY_STORE_ID, store.storeId.trim().ifBlank { Config.DEFAULT_STORE_ID })
            .putString(KEY_STORE_NAME, store.storeName.trim().ifBlank { Config.DEFAULT_STORE_NAME })
            .putString(KEY_STORE_LAT, store.lat.toString())
            .putString(KEY_STORE_LNG, store.lng.toString())
            .putString(KEY_SUPABASE_URL, supabaseUrl.trim())
            .putString(KEY_SUPABASE_ANON_KEY, supabaseAnonKey.trim())
            .putString(KEY_CARTO_API_KEY, cartoApiKey.trim())
            .putBoolean(KEY_FLOATING_OVERLAY, floatingOverlayEnabled)
            .apply()
        return load()
    }

    fun updateStore(store: StoreConfig): AppSettings {
        prefs.edit()
            .putString(KEY_STORE_ID, store.storeId.trim().ifBlank { Config.DEFAULT_STORE_ID })
            .putString(KEY_STORE_NAME, store.storeName.trim().ifBlank { Config.DEFAULT_STORE_NAME })
            .putString(KEY_STORE_LAT, store.lat.toString())
            .putString(KEY_STORE_LNG, store.lng.toString())
            .apply()
        return load()
    }

    companion object {
        private const val PREFS_NAME = "rider_queue_prefs"
        private const val KEY_RIDER_ID = "rider_id"
        private const val KEY_RIDER_NAME = "rider_name"
        private const val KEY_BIKE_TAG = "bike_tag"
        private const val KEY_STORE_ID = "store_id"
        private const val KEY_STORE_NAME = "store_name"
        private const val KEY_STORE_LAT = "store_lat"
        private const val KEY_STORE_LNG = "store_lng"
        private const val KEY_SUPABASE_URL = "supabase_url"
        private const val KEY_SUPABASE_ANON_KEY = "supabase_anon_key"
        private const val KEY_CARTO_API_KEY = "carto_api_key"
        private const val KEY_FLOATING_OVERLAY = "floating_overlay"
    }
}
