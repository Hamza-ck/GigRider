package com.example.returnassist

import java.util.Calendar
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class SessionStats(
    val slot: String,               // label of the whole shift, e.g. "9 AM-5 PM"
    val startMs: Long,
    val endMs: Long,
    val orders: Int,
    val tripMin: List<Double>,      // leave store -> back at store
    val idleMin: List<Double>,      // back at store -> leave for next order (breaks removed)
    val breakMin: Double,
    val leaveTs: List<Long>,
    val idleAt: List<Long>,         // when each idle wait ended (parallel to idleMin)
    val breaks: List<Pair<Long, Long>>
)

data class Forecast(
    val ordersDone: Int,
    val targetLow: Int,
    val targetHigh: Int,
    val avgTrip: Double,
    val avgIdle: Double,
    val haveData: Boolean,
    val projected: Double,
    val pLow: Double,
    val pHigh: Double,
    val idleCapLow: Double?,
    val gainCut5: Double
)

data class SlotRank(val key: String, val days: Int, val ordersPerHour: Double, val avgIdle: Double)

object Stats {
    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L

    fun sessions(events: List<Ev>): List<SessionStats> {
        val out = mutableListOf<SessionStats>()
        var open = false
        var slot = ""
        var start = 0L
        var last = 0L
        var orders = 0
        var trips = mutableListOf<Double>()
        var idles = mutableListOf<Double>()
        var leaves = mutableListOf<Long>()
        var idleEnds = mutableListOf<Long>()
        var brk = mutableListOf<Pair<Long, Long>>()
        var lastLeave: Long? = null
        var lastArrive: Long? = null
        var idleBreakMs = 0L
        var breakStart: Long? = null
        var breakTotalMs = 0L

        fun close() {
            if (open) {
                out.add(SessionStats(slot, start, last, orders, trips, idles, breakTotalMs / 60000.0, leaves, idleEnds, brk))
            }
            open = false
        }

        for (e in events) {
            if (e.type == "START") {
                close()
                open = true; slot = e.slot; start = e.ts; last = e.ts; orders = 0
                trips = mutableListOf(); idles = mutableListOf()
                leaves = mutableListOf(); idleEnds = mutableListOf(); brk = mutableListOf()
                lastLeave = null; lastArrive = null
                idleBreakMs = 0L; breakStart = null; breakTotalMs = 0L
                continue
            }
            if (!open) continue
            last = e.ts
            when (e.type) {
                "ARRIVE" -> {
                    lastLeave?.let { trips.add((e.ts - it) / 60000.0) }
                    lastLeave = null
                    lastArrive = e.ts
                    idleBreakMs = 0L
                }
                "LEAVE" -> {
                    breakStart?.let {
                        val d = e.ts - it
                        breakTotalMs += d
                        idleBreakMs += d
                        brk.add(it to e.ts)
                    }
                    breakStart = null
                    lastArrive?.let {
                        idles.add(max(0L, e.ts - it - idleBreakMs) / 60000.0)
                        idleEnds.add(e.ts)
                    }
                    lastArrive = null
                    lastLeave = e.ts
                    leaves.add(e.ts)
                    orders++
                }
                "BREAK_START" -> breakStart = e.ts
                "BREAK_END" -> {
                    breakStart?.let {
                        val d = e.ts - it
                        breakTotalMs += d
                        if (lastArrive != null) idleBreakMs += d
                        brk.add(it to e.ts)
                    }
                    breakStart = null
                }
                "END" -> close()
            }
        }
        close()
        return out
    }

    private fun poissonAtLeast(mu: Double, k: Int): Double {
        var term = exp(-mu)
        var cum = 0.0
        for (i in 0 until k) {
            cum += term
            term *= mu / (i + 1)
        }
        return (1.0 - cum).coerceIn(0.0, 1.0)
    }

    fun forecast(s: SessionStats, nowMs: Long, slotEndMs: Long, breakTakenMin: Double): Forecast {
        val hours = max(1.0, (slotEndMs - s.startMs) / HOUR.toDouble())
        val targetLow = max(1, (Config.ORDERS_LOW_PER_8H * hours / 8.0).roundToInt())
        val targetHigh = max(targetLow, (Config.ORDERS_HIGH_PER_8H * hours / 8.0).roundToInt())

        val haveData = s.tripMin.isNotEmpty() && s.idleMin.isNotEmpty()
        val avgTrip = if (s.tripMin.isEmpty()) 20.0 else s.tripMin.average()
        val avgIdle = if (s.idleMin.isEmpty()) 15.0 else s.idleMin.average()
        val breakAllowed = Config.BREAK_MINUTES * hours / 8.0
        val breakLeft = max(0.0, breakAllowed - breakTakenMin)
        val remaining = max(0.0, (slotEndMs - nowMs) / 60000.0 - breakLeft)
        val cycle = avgTrip + avgIdle
        val more = remaining / cycle

        fun p(target: Int): Double {
            val need = target - s.orders
            return if (need <= 0) 1.0 else poissonAtLeast(more, need)
        }
        fun cap(target: Int): Double? {
            val need = target - s.orders
            return if (need <= 0) null else remaining / need - avgTrip
        }

        val cutCycle = max(5.0, cycle - 5.0)
        return Forecast(
            ordersDone = s.orders,
            targetLow = targetLow,
            targetHigh = targetHigh,
            avgTrip = avgTrip,
            avgIdle = avgIdle,
            haveData = haveData,
            projected = s.orders + more,
            pLow = p(targetLow),
            pHigh = p(targetHigh),
            idleCapLow = cap(targetLow),
            gainCut5 = remaining / cutCycle - more
        )
    }

    fun advice(f: Forecast): List<String> {
        val lines = mutableListOf<String>()
        val cap = f.idleCapLow
        when {
            cap == null -> lines.add("You've already reached ${f.targetLow} orders.")
            cap <= 0.0 -> lines.add("${f.targetLow} orders now needs almost no idle time. Every quick order counts.")
            else -> lines.add("To reach ${f.targetLow}, keep idle under ${cap.toInt()} min per order (now ${f.avgIdle.toInt()} min).")
        }
        if (f.gainCut5 > 0.05) {
            lines.add("Cutting idle by 5 min per order adds about ${"%.1f".format(f.gainCut5)} orders.")
        }
        if (!f.haveData) lines.add("Few trips logged yet, so these numbers use defaults and will sharpen.")
        return lines
    }

    private fun midnight(ts: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ts
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun slotAt(ts: Long): Slot? {
        val h = Calendar.getInstance().apply { timeInMillis = ts }.get(Calendar.HOUR_OF_DAY)
        return Config.SLOTS.firstOrNull { h >= it.startHour && h < it.startHour + it.hours }
    }

    // Ranks each individual slot by your own results, whichever shift you were working when it happened.
    fun rankSlots(all: List<SessionStats>): List<SlotRank> {
        val work = HashMap<String, Double>()
        val orders = HashMap<String, Int>()
        val idleSum = HashMap<String, Double>()
        val idleCnt = HashMap<String, Int>()
        val days = HashMap<String, MutableSet<Int>>()

        for ((si, s) in all.withIndex()) {
            var day = midnight(s.startMs)
            val lastDay = midnight(s.endMs)
            while (day <= lastDay) {
                for (slot in Config.SLOTS) {
                    val ws = day + slot.startHour * HOUR
                    val we = ws + slot.hours * HOUR
                    val a = max(ws, s.startMs)
                    val b = min(we, s.endMs)
                    if (b > a) {
                        var ms = b - a
                        for ((bs, be) in s.breaks) ms -= max(0L, min(be, b) - max(bs, a))
                        if (ms > 0) {
                            work[slot.key] = (work[slot.key] ?: 0.0) + ms / 60000.0
                            days.getOrPut(slot.key) { mutableSetOf() }.add(si)
                        }
                    }
                }
                day += DAY
            }
            for (t in s.leaveTs) {
                slotAt(t)?.let { orders[it.key] = (orders[it.key] ?: 0) + 1 }
            }
            for (i in s.idleMin.indices) {
                slotAt(s.idleAt[i])?.let {
                    idleSum[it.key] = (idleSum[it.key] ?: 0.0) + s.idleMin[i]
                    idleCnt[it.key] = (idleCnt[it.key] ?: 0) + 1
                }
            }
        }

        return Config.SLOTS.mapNotNull { slot ->
            val w = work[slot.key] ?: return@mapNotNull null
            if (w < 30.0) return@mapNotNull null
            val n = idleCnt[slot.key] ?: 0
            SlotRank(
                slot.key,
                days[slot.key]?.size ?: 0,
                (orders[slot.key] ?: 0) / (w / 60.0),
                if (n == 0) 0.0 else (idleSum[slot.key] ?: 0.0) / n
            )
        }.sortedByDescending { it.ordersPerHour }
    }
}
