package com.example.returnassist

object Config {
    // Your store (from the coordinates you gave)
    const val STORE_LAT = 22.539589297032663
    const val STORE_LNG = 88.26112616209282

    const val TRIGGER_RADIUS_M = 200f   // launch rider app inside this distance
    const val TARGET_MINUTES = 10       // your target time to get back, from tapping "Heading back"
    const val MIN_SPEED_MS = 3.0f       // speed floor (~11 km/h) so ETA doesn't explode at signals

    // Easiest: the rider app's name as it appears on your home screen (any part, any case).
    // If you also have the customer Blinkit app installed, use something more specific, e.g. "partner" or "rider".
    const val RIDER_APP_NAME = "blinkit"

    // Optional exact package name. Leave empty to use the name above.
    const val RIDER_APP_PACKAGE = ""
}
