package com.example.riderqueue

object Config {
    const val DEFAULT_STORE_ID = "blinkit-store-1"
    const val DEFAULT_STORE_NAME = "Blinkit Dark Store"
    const val DEFAULT_STORE_LAT = 22.539589297032663
    const val DEFAULT_STORE_LNG = 88.26112616209282

    // Geofence with hysteresis prevents GPS drift at store parking from resetting queue rank
    const val ENTER_RADIUS_METERS = 200f
    const val EXIT_RADIUS_METERS = 280f

    // Two-wheeler ETA speed smoothing bounds
    const val MIN_SPEED_MS = 3.0f
    const val MAX_REASONABLE_SPEED_MS = 22.0f
    const val DEFAULT_PROGRESS_RANGE_METERS = 3000f

    // Heartbeat freshness & stale cleanup windows
    const val HEARTBEAT_INTERVAL_MS = 5_000L
    const val STALE_AFTER_MS = 90_000L
    const val EXPIRE_AFTER_MS = 300_000L

    // Live GigRider Supabase project defaults (publishable key is safe for public clients with RLS)
    val DEFAULT_SUPABASE_URL: String = BuildConfig.SUPABASE_URL.ifBlank {
        "https://ladjtpgqjvqoxhwwushx.supabase.co"
    }
    val DEFAULT_SUPABASE_ANON_KEY: String = BuildConfig.SUPABASE_ANON_KEY.ifBlank {
        "sb_publishable_eXqvH92DOON1_13drMbfSw_Az1Bwnd6"
    }
    val DEFAULT_CARTO_API_KEY: String = BuildConfig.CARTO_API_KEY.ifBlank {
        "cb1_5qsa_1_3e0577e7f1e11a7f99626640"
    }
}
