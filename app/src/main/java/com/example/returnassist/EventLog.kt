package com.example.returnassist

import android.content.Context
import java.io.File

data class Ev(val ts: Long, val slot: String, val type: String)

// Types: START, ARRIVE, LEAVE, BREAK_START, BREAK_END, END. Stored only on this phone.
object EventLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "events.csv")

    @Synchronized
    fun add(ctx: Context, slot: String, type: String, ts: Long = System.currentTimeMillis()) {
        file(ctx).appendText("$ts,${slot.replace(",", " ")},$type\n")
    }

    @Synchronized
    fun all(ctx: Context): List<Ev> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { line ->
            val p = line.split(",")
            if (p.size < 3) null else p[0].toLongOrNull()?.let { Ev(it, p[1], p[2]) }
        }
    }

    @Synchronized
    fun exportText(ctx: Context): String = file(ctx).takeIf { it.exists() }?.readText() ?: ""
}
