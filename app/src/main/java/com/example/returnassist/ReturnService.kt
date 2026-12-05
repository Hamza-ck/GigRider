package com.example.returnassist

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ReturnService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val PREFS = "ra"
        const val ACTION_BREAK = "com.example.returnassist.BREAK"
        const val EXTRA_SLOT = "slot"
        const val EXTRA_END_MS = "endMs"
    }

    private enum class State { AT_STORE, DELIVERING, RETURNING }

    private lateinit var fused: FusedLocationProviderClient
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    private var overlay: TextView? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var started = false
    private var slot = ""
    private var slotEndMs = 0L
    private var state: State? = null

    private var onBreak = false
    private var breakStartMs = 0L
    private var idleBreakMs = 0L
    private var idleSinceMs = 0L

    private var maxDist = 0f
    private var minDist = Float.MAX_VALUE
    private var returnStartMs = 0L
    private var returnTargetSec = 0f
    private var smoothSpeed = Config.TYPICAL_SPEED_MS
    private var lastSpokenMin = -1
    private var lastSpokenAt = 0L

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { onLocation(it) }
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (slotEndMs > 0 && System.currentTimeMillis() >= slotEndMs) {
                endSlot()
                return
            }
            if (state == State.AT_STORE) showIdle()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        fused = LocationServices.getFusedLocationProviderClient(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this, this)
        addOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        when (intent?.action) {
            ACTION_BREAK -> toggleBreak()
            else -> if (!started) beginSlot(intent)
        }
        return START_NOT_STICKY
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            ttsReady = true
        }
    }

    // ---------- slot lifecycle ----------

    private fun beginSlot(intent: Intent?) {
        if (intent == null) { stopSelf(); return }
        val label = intent.getStringExtra(EXTRA_SLOT) ?: run { stopSelf(); return }
        slot = label
        slotEndMs = intent.getLongExtra(EXTRA_END_MS, 0L)
        started = true
        EventLog.add(this, slot, "START")
        prefs.edit().putString("slot", slot).putLong("endMs", slotEndMs).putBoolean("onBreak", false).apply()
        requestUpdates(Priority.PRIORITY_HIGH_ACCURACY, 8000L)
        handler.post(ticker)
    }

    private fun endSlot() {
        if (onBreak) endBreak()
        if (started) EventLog.add(this, slot, "END")
        prefs.edit().remove("slot").remove("endMs").putBoolean("onBreak", false).apply()
        stopSelf()
    }

    private fun toggleBreak() {
        if (!started) { stopSelf(); return }
        if (!onBreak) {
            val now = System.currentTimeMillis()
            onBreak = true
            breakStartMs = now
            EventLog.add(this, slot, "BREAK_START")
            prefs.edit().putBoolean("onBreak", true).putLong("breakStartMs", now).apply()
        } else {
            endBreak()
        }
    }

    private fun endBreak() {
        idleBreakMs += System.currentTimeMillis() - breakStartMs
        onBreak = false
        EventLog.add(this, slot, "BREAK_END")
        prefs.edit().putBoolean("onBreak", false).apply()
    }

    // ---------- location + state machine ----------

    @SuppressLint("MissingPermission")
    private fun requestUpdates(priority: Int, intervalMs: Long) {
        fused.removeLocationUpdates(callback)
        val req = LocationRequest.Builder(priority, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()
        fused.requestLocationUpdates(req, callback, Looper.getMainLooper())
    }

    private fun onLocation(loc: Location) {
        val res = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, Config.STORE_LAT, Config.STORE_LNG, res)
        val d = res[0]
        when (state) {
            null -> initState(d)
            State.AT_STORE -> if (d > Config.STORE_RADIUS_M + Config.LEAVE_MARGIN_M) onLeave(d)
            State.DELIVERING -> {
                if (d <= Config.STORE_RADIUS_M) {
                    onArrive()
                } else {
                    maxDist = max(maxDist, d)
                    if (d < maxDist - Config.RETURN_TURN_M) {
                        startReturning(d)
                    } else {
                        show("Delivering  ·  ${km(d)} km", Color.parseColor("#1565C0"))
                    }
                }
            }
            State.RETURNING -> {
                if (d <= Config.STORE_RADIUS_M) {
                    onArrive()
                } else {
                    minDist = min(minDist, d)
                    if (d > minDist + Config.RETURN_TURN_M + 100f) {
                        // moving away again: another drop on the way back
                        state = State.DELIVERING
                        maxDist = d
                    } else {
                        updateReturn(loc, d)
                    }
                }
            }
        }
    }

    private fun initState(d: Float) {
        if (d <= Config.STORE_RADIUS_M) {
            state = State.AT_STORE
            idleSinceMs = System.currentTimeMillis()
            idleBreakMs = 0L
            EventLog.add(this, slot, "ARRIVE")
            requestUpdates(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 15000L)
            showIdle()
        } else {
            startReturning(d)
        }
    }

    private fun onLeave(d: Float) {
        if (onBreak) endBreak()
        EventLog.add(this, slot, "LEAVE")
        state = State.DELIVERING
        maxDist = d
        requestUpdates(Priority.PRIORITY_HIGH_ACCURACY, 8000L)
        show("Delivering  ·  ${km(d)} km", Color.parseColor("#1565C0"))
    }

    private fun startReturning(d: Float) {
        state = State.RETURNING
        minDist = d
        returnStartMs = System.currentTimeMillis()
        returnTargetSec = d / Config.TYPICAL_SPEED_MS   // target scales with distance
        smoothSpeed = Config.TYPICAL_SPEED_MS
        lastSpokenMin = -1
        show("Heading back  ·  ${km(d)} km", Color.parseColor("#2E7D32"))
    }

    private fun updateReturn(loc: Location, d: Float) {
        if (loc.hasSpeed()) {
            smoothSpeed = 0.8f * smoothSpeed + 0.2f * max(loc.speed, Config.MIN_SPEED_MS)
        }
        val etaSec = d / smoothSpeed
        val elapsedSec = (System.currentTimeMillis() - returnStartMs) / 1000f
        val onTime = etaSec <= (returnTargetSec - elapsedSec) * 1.15f
        val etaMin = max(1, (etaSec / 60f).roundToInt())

        // Green = on your normal pace, amber = slipping. No red on purpose.
        show(
            "$etaMin min  ·  ${km(d)} km",
            if (onTime) Color.parseColor("#2E7D32") else Color.parseColor("#EF6C00")
        )

        val now = System.currentTimeMillis()
        if (etaMin != lastSpokenMin && now - lastSpokenAt > 120_000L) {
            speak("$etaMin minutes out")
            lastSpokenMin = etaMin
            lastSpokenAt = now
        }
    }

    private fun onArrive() {
        EventLog.add(this, slot, "ARRIVE")
        state = State.AT_STORE
        idleSinceMs = System.currentTimeMillis()
        idleBreakMs = 0L
        requestUpdates(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 15000L)
        speak("At store")
        showIdle()
        val launch = findRiderApp()
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
        }
    }

    private fun findRiderApp(): Intent? {
        if (Config.RIDER_APP_PACKAGE.isNotEmpty()) {
            packageManager.getLaunchIntentForPackage(Config.RIDER_APP_PACKAGE)?.let { return it }
        }
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = packageManager.queryIntentActivities(main, 0).firstOrNull {
            it.loadLabel(packageManager).toString().contains(Config.RIDER_APP_NAME, ignoreCase = true)
        } ?: return null
        return packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
    }

    // ---------- overlay ----------

    private fun km(d: Float) = "%.1f".format(d / 1000f)

    private fun mmss(ms: Long): String {
        val s = max(0L, ms / 1000)
        return "%02d:%02d".format(s / 60, s % 60)
    }

    private fun showIdle() {
        val now = System.currentTimeMillis()
        if (onBreak) {
            show("Break  ${mmss(now - breakStartMs)}", Color.parseColor("#6A1B9A"))
        } else {
            show("Idle  ${mmss(now - idleSinceMs - idleBreakMs)}", Color.parseColor("#455A64"))
        }
    }

    private fun speak(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pace")
    }

    private fun show(text: String, color: Int) {
        overlay?.let {
            it.text = text
            (it.background as GradientDrawable).setColor(color)
        }
    }

    private fun addOverlay() {
        if (!Settings.canDrawOverlays(this)) return
        val tv = TextView(this).apply {
            text = "Waiting for GPS…"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(36, 20, 36, 20)
            background = GradientDrawable().apply {
                cornerRadius = 48f
                setColor(Color.parseColor("#455A64"))
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 220
        }
        var sx = 0; var sy = 0; var dx = 0f; var dy = 0f
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; dx = e.rawX; dy = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = sx + (e.rawX - dx).toInt()
                    lp.y = sy + (e.rawY - dy).toInt()
                    wm.updateViewLayout(tv, lp)
                }
                MotionEvent.ACTION_UP -> {
                    // A tap (not a drag) at the store starts / ends your break
                    if (abs(e.rawX - dx) < 12f && abs(e.rawY - dy) < 12f && state == State.AT_STORE) {
                        toggleBreak()
                        showIdle()
                    }
                }
            }
            true
        }
        wm.addView(tv, lp)
        overlay = tv
    }

    private fun startForegroundCompat() {
        val channelId = "return_assist"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Return assist", NotificationManager.IMPORTANCE_LOW)
        )
        val n: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("ReturnAssist slot running")
            .setContentText("Tracking idle time and deliveries")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(1, n)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        if (::fused.isInitialized) fused.removeLocationUpdates(callback)
        overlay?.let { runCatching { wm.removeView(it) } }
        overlay = null
        tts?.shutdown()
        super.onDestroy()
    }
}
