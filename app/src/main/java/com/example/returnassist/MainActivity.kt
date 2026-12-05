package com.example.returnassist

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ReturnAssistApp()
                }
            }
        }
    }
}

private fun fmtTime(ms: Long): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))

private fun hourLabel(h: Int): String {
    val hh = ((h % 24) + 24) % 24
    val ap = if (hh < 12) "AM" else "PM"
    val h12 = if (hh % 12 == 0) 12 else hh % 12
    return "$h12 $ap"
}

// Starts one session covering the picked slots (they must run back to back).
private fun startSession(ctx: Context, picked: List<Slot>, prefs: SharedPreferences): Boolean {
    val hasLoc = ContextCompat.checkSelfPermission(
        ctx, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    if (!hasLoc || !Settings.canDrawOverlays(ctx)) {
        Toast.makeText(ctx, "Grant permissions first (button 1)", Toast.LENGTH_LONG).show()
        return false
    }
    val sorted = picked.sortedBy { it.offset }
    for (i in 1 until sorted.size) {
        if (sorted[i].offset != sorted[i - 1].offset + sorted[i - 1].hours) {
            Toast.makeText(ctx, "Pick slots that run back to back", Toast.LENGTH_LONG).show()
            return false
        }
    }
    val now = System.currentTimeMillis()
    // The gig day runs 6 AM to 6 AM, so late-night slots belong to the day before
    val dayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 6)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    if (dayStart.timeInMillis > now) dayStart.add(Calendar.DAY_OF_YEAR, -1)
    val first = sorted.first()
    val last = sorted.last()
    val endMs = dayStart.timeInMillis + (last.offset + last.hours) * 3_600_000L
    if (endMs <= now) {
        Toast.makeText(ctx, "Those slots have already ended", Toast.LENGTH_LONG).show()
        return false
    }
    val label = "${hourLabel(first.startHour)}-${hourLabel(last.startHour + last.hours)}"
    prefs.edit()
        .putString("slot", label)
        .putLong("endMs", endMs)
        .putBoolean("onBreak", false)
        .apply()
    val i = Intent(ctx, ReturnService::class.java)
        .putExtra(ReturnService.EXTRA_SLOT, label)
        .putExtra(ReturnService.EXTRA_END_MS, endMs)
    ContextCompat.startForegroundService(ctx, i)
    (ctx as? Activity)?.moveTaskToBack(true)
    return true
}

private fun endSlotFromUi(ctx: Context, prefs: SharedPreferences) {
    val slot = prefs.getString("slot", null) ?: return
    if (prefs.getBoolean("onBreak", false)) EventLog.add(ctx, slot, "BREAK_END")
    EventLog.add(ctx, slot, "END")
    prefs.edit().remove("slot").remove("endMs").putBoolean("onBreak", false).apply()
    ctx.stopService(Intent(ctx, ReturnService::class.java))
}

@Composable
fun ReturnAssistApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ReturnService.PREFS, Context.MODE_PRIVATE) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var picks by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            now = System.currentTimeMillis()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (!Settings.canDrawOverlays(context)) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        }
    }

    val activeSlot = prefs.getString("slot", null)
    val endMs = prefs.getLong("endMs", 0L)
    val onBreak = prefs.getBoolean("onBreak", false)
    val breakStartMs = prefs.getLong("breakStartMs", 0L)

    val events = remember(now) { EventLog.all(context) }
    val sessions = remember(events) { Stats.sessions(events) }
    val ranking = remember(sessions) { Stats.rankSlots(sessions) }
    val rankMap = remember(ranking) { ranking.associateBy { it.key } }
    val live = if (activeSlot != null) sessions.lastOrNull { it.slot == activeSlot } else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ReturnAssist", style = MaterialTheme.typography.headlineMedium)

        if (activeSlot == null) {
            Text("Pick your slots (tap several back to back)", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                onClick = { picks = Config.USUAL.toSet() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("My usual: 9 AM - 5 PM") }

            Config.SLOTS.groupBy { it.group }.forEach { (group, slots) ->
                Text(group, style = MaterialTheme.typography.titleSmall)
                slots.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { s ->
                            val rk = rankMap[s.key]
                            val txt = s.label + if (rk != null) {
                                "\n${"%.1f".format(rk.ordersPerHour)}/hr · idle ${rk.avgIdle.toInt()}m"
                            } else ""
                            val toggle = { picks = if (s.key in picks) picks - s.key else picks + s.key }
                            if (s.key in picks) {
                                Button(onClick = toggle, modifier = Modifier.weight(1f)) { Text(txt) }
                            } else {
                                OutlinedButton(onClick = toggle, modifier = Modifier.weight(1f)) { Text(txt) }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            Button(
                onClick = {
                    startSession(context, Config.SLOTS.filter { it.key in picks }, prefs)
                    now = System.currentTimeMillis()
                },
                enabled = picks.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Start") }
        } else {
            Text("Shift: $activeSlot  ·  ends ${fmtTime(endMs)}", style = MaterialTheme.typography.titleMedium)
            Button(
                onClick = {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, ReturnService::class.java).setAction(ReturnService.ACTION_BREAK)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (onBreak) "End break" else "Start break") }
            OutlinedButton(
                onClick = {
                    endSlotFromUi(context, prefs)
                    now = System.currentTimeMillis()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("End shift") }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (live == null) {
                        Text("Starting up...")
                    } else {
                        val breakTaken = live.breakMin + if (onBreak) (now - breakStartMs) / 60000.0 else 0.0
                        val f = Stats.forecast(live, now, endMs, breakTaken)
                        Text("Orders so far: ${f.ordersDone}  (target ${f.targetLow}-${f.targetHigh})")
                        Text("Avg round trip ${f.avgTrip.toInt()} min  ·  avg idle ${f.avgIdle.toInt()} min")
                        Text("On this pace: about ${"%.1f".format(f.projected)} orders by shift end")
                        Text(
                            "Chance of ${f.targetLow}+: ${(f.pLow * 100).toInt()}%   " +
                                "${f.targetHigh}+: ${(f.pHigh * 100).toInt()}%"
                        )
                        Stats.advice(f).forEach { Text(it) }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Your best slots so far", style = MaterialTheme.typography.titleMedium)
                if (ranking.isEmpty()) {
                    Text("Work a few shifts and I'll rank each slot here by orders per hour and idle time.")
                } else {
                    ranking.forEach {
                        Text(
                            "${it.key}: ${"%.1f".format(it.ordersPerHour)} orders/hr  ·  " +
                                "idle ${it.avgIdle.toInt()} min  ·  ${it.days} day(s)"
                        )
                    }
                }
            }
        }

        Text("Setup", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(
            onClick = {
                val perms = mutableListOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
                if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                permissionLauncher.launch(perms.toTypedArray())
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("1. Grant permissions") }
        OutlinedButton(
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("2. Phone settings (autostart, battery, pop-ups)") }
        OutlinedButton(
            onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ReturnAssist log", EventLog.exportText(context)))
                Toast.makeText(context, "Log copied", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Copy data log") }
    }
}
