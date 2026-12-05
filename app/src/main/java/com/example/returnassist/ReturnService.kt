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
import android.os.SystemClock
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
import kotlin.math.max
import kotlin.math.roundToInt

class ReturnService : Service(), TextToSpeech.OnInitListener {

    private lateinit var fused: FusedLocationProviderClient
    private lateinit var wm: WindowManager
    private var overlay: TextView? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var startMs = 0L
    private var smoothSpeed = Config.MIN_SPEED_MS
    private var lastSpokenMin = -1
    private var lastSpokenAt = 0L
    private var launched = false

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { onLocation(it) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        startMs = SystemClock.elapsedRealtime()
        launched = false
        lastSpokenMin = -1
        fused = LocationServices.getFusedLocationProviderClient(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this, this)
        addOverlay()
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000L)
            .setMinUpdateIntervalMillis(3000L)
            .build()
        fused.requestLocationUpdates(req, callback, Looper.getMainLooper())
        return START_NOT_STICKY
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            ttsReady = true
        }
    }

    private fun onLocation(loc: Location) {
        val res = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, Config.STORE_LAT, Config.STORE_LNG, res)
        val dist = res[0]

        if (loc.hasSpeed()) {
            smoothSpeed = 0.8f * smoothSpeed + 0.2f * max(loc.speed, Config.MIN_SPEED_MS)
        }
        val etaSec = dist / smoothSpeed
        val elapsedSec = (SystemClock.elapsedRealtime() - startMs) / 1000f
        val remainingSec = Config.TARGET_MINUTES * 60f - elapsedSec
        val onTime = etaSec <= remainingSec
        val etaMin = max(1, (etaSec / 60f).roundToInt())

        // Green = on time, amber = slipping. No red / urgency colors on purpose.
        setOverlay(
            "$etaMin min  ·  ${"%.1f".format(dist / 1000f)} km",
            if (onTime) Color.parseColor("#2E7D32") else Color.parseColor("#EF6C00")
        )

        // Calm voice cue at most once every 2 minutes
        val now = SystemClock.elapsedRealtime()
        if (etaMin != lastSpokenMin && now - lastSpokenAt > 120_000L && dist > Config.TRIGGER_RADIUS_M) {
            speak("$etaMin minutes out")
            lastSpokenMin = etaMin
            lastSpokenAt = now
        }

        if (dist <= Config.TRIGGER_RADIUS_M && !launched) arrive()
    }

    private fun arrive() {
        launched = true
        setOverlay("Arrived", Color.parseColor("#2E7D32"))
        speak("Arrived")
        val launch = findRiderApp()
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
        } else {
            setOverlay("Rider app not found", Color.parseColor("#EF6C00"))
        }
        Handler(Looper.getMainLooper()).postDelayed({ stopSelf() }, 15_000L)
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

    private fun speak(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pace")
    }

    private fun addOverlay() {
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
            }
            true
        }
        wm.addView(tv, lp)
        overlay = tv
    }

    private fun setOverlay(text: String, color: Int) {
        overlay?.let {
            it.text = text
            (it.background as GradientDrawable).setColor(color)
        }
    }

    private fun startForegroundCompat() {
        val channelId = "return_assist"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Return assist", NotificationManager.IMPORTANCE_LOW)
        )
        val n: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Heading back to store")
            .setContentText("Tracking distance and pace")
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
        fused.removeLocationUpdates(callback)
        overlay?.let { runCatching { wm.removeView(it) } }
        overlay = null
        tts?.shutdown()
        super.onDestroy()
    }
}
