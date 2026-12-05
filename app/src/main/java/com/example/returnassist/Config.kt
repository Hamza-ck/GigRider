package com.example.returnassist

// startHour is 24h (0 = 12 AM). hours = length of the slot.
data class Slot(val group: String, val label: String, val startHour: Int, val hours: Int) {
    val key: String get() = "$group $label"
    // hours after 6 AM: the gig day runs 6 AM -> 6 AM next day
    val offset: Int get() = (startHour - 6 + 24) % 24
}

object Config {
    // Your store
    const val STORE_LAT = 22.539589297032663
    const val STORE_LNG = 88.26112616209282

    const val STORE_RADIUS_M = 200f     // inside this = at the store
    const val LEAVE_MARGIN_M = 60f      // must go this far past the radius to count as "left for a delivery"
    const val RETURN_TURN_M = 300f      // this much closer than your farthest point = heading back
    const val TYPICAL_SPEED_MS = 5.5f   // ~20 km/h, your normal city pace. Tune after a few days.
    const val MIN_SPEED_MS = 2.0f       // floor so ETA doesn't explode at signals

    // Your usual 9 AM - 5 PM shift: about 10-12 orders and a 30 min break.
    // For other lengths these scale with the hours you pick.
    const val BREAK_MINUTES = 30
    const val ORDERS_LOW_PER_8H = 10
    const val ORDERS_HIGH_PER_8H = 12

    // Rider app: its name as shown on your home screen (any part, any case).
    const val RIDER_APP_NAME = "blinkit"
    const val RIDER_APP_PACKAGE = ""    // optional exact package id; leave empty to use the name

    val SLOTS = listOf(
        Slot("Morning", "6-7", 6, 1),
        Slot("Morning", "7-8", 7, 1),
        Slot("Morning", "8-9", 8, 1),
        Slot("Morning", "9-11", 9, 2),
        Slot("Lunch", "11-1", 11, 2),
        Slot("Lunch", "1-3", 13, 2),
        Slot("Evening", "3-5", 15, 2),
        Slot("Evening", "5-7", 17, 2),
        Slot("Night", "7-9", 19, 2),
        Slot("Night", "9-10", 21, 1),
        Slot("Night", "10-11", 22, 1),
        Slot("Night", "11-12", 23, 1),
        Slot("Late Night", "12-1", 0, 1),
        Slot("Late Night", "1-2", 1, 1),
        Slot("Late Night", "2-3", 2, 1),
        Slot("Late Night", "3-4", 3, 1),
        Slot("Late Night", "4-5", 4, 1),
        Slot("Late Night", "5-6", 5, 1)
    )

    // Your usual shift = these four back to back (9 AM - 5 PM)
    val USUAL = listOf("Morning 9-11", "Lunch 11-1", "Lunch 1-3", "Evening 3-5")
}
