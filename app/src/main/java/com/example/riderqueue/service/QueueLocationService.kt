package com.example.riderqueue.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.riderqueue.MainActivity
import com.example.riderqueue.data.QueueRepository
import com.example.riderqueue.domain.GeoUtils
import com.example.riderqueue.model.RiderStatus
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class QueueLocationService : Service() {

    private lateinit var fused: FusedLocationProviderClient
    private lateinit var repository: QueueRepository
    private lateinit var wm: WindowManager
    private var overlayView: TextView? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var uiObserverJob: Job? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc: Location = result.lastLocation ?: return
            repository.onLocationReceived(
                lat = loc.latitude,
                lng = loc.longitude,
                speedMs = if (loc.hasSpeed()) loc.speed else 0f,
                hasSpeed = loc.hasSpeed()
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hasFine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            stopSelf()
            return START_NOT_STICKY
        }

        repository = QueueRepository.getInstance(this)
        fused = LocationServices.getFusedLocationProviderClient(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        startForegroundCompat()
        repository.setTrackingServiceRunning(true)

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4000L)
            .setMinUpdateIntervalMillis(2500L)
            .build()
        runCatching {
            fused.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    val ageNs = SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos
                    if (ageNs in 0L..120_000_000_000L) {
                        repository.onLocationReceived(
                            lat = loc.latitude,
                            lng = loc.longitude,
                            speedMs = if (loc.hasSpeed()) loc.speed else 0f,
                            hasSpeed = loc.hasSpeed()
                        )
                    }
                }
            }
            fused.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        }

        uiObserverJob?.cancel()
        uiObserverJob = serviceScope.launch {
            repository.uiState.collectLatest { state ->
                val showOverlay = state.settings.floatingOverlayEnabled && Settings.canDrawOverlays(this@QueueLocationService)
                if (showOverlay && overlayView == null) {
                    addOverlay()
                } else if (!showOverlay && overlayView != null) {
                    removeOverlay()
                }

                val selfPos = state.leaderboard.selfPosition
                val waitingCount = state.leaderboard.waiting.size
                val returningCount = state.leaderboard.returning.size
                val notifText = "${selfPos.headline} · $waitingCount waiting, $returningCount returning"
                updateNotification(notifText)

                val pillTextAndColor = when (selfPos.status) {
                    RiderStatus.WAITING -> {
                        val rank = selfPos.waitingRank ?: 1
                        "Queue #$rank · Wait ($waitingCount)" to Color.parseColor("#1B8A4B")
                    }

                    RiderStatus.RETURNING -> {
                        val proj = selfPos.projectedOverallPosition ?: (waitingCount + 1)
                        val eta = GeoUtils.formatEtaCompact(state.localState.lastEtaSeconds)
                        val dist = GeoUtils.formatDistance(state.localState.lastDistanceMeters)
                        "Est #$proj · $eta · $dist" to Color.parseColor("#D97706")
                    }

                    RiderStatus.ON_DELIVERY ->
                        "Delivering · $waitingCount wait" to Color.parseColor("#334155")

                    RiderStatus.OFFLINE ->
                        "GPS Active · $waitingCount wait" to Color.parseColor("#334155")
                }
                updateOverlay(pillTextAndColor.first, pillTextAndColor.second)
            }
        }

        return START_STICKY
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Live Queue Tracking", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = buildNotification("Tracking live store queue position")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(content: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(content))
    }

    private fun buildNotification(content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("RiderQueue Live")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addOverlay() {
        val tv = TextView(this).apply {
            text = "Queue Live"
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(30, 16, 30, 16)
            background = GradientDrawable().apply {
                cornerRadius = 40f
                setColor(Color.parseColor("#334155"))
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
            y = 180
        }
        var sx = 0
        var sy = 0
        var dx = 0f
        var dy = 0f
        var moved = false
        tv.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = lp.x
                    sy = lp.y
                    dx = event.rawX
                    dy = event.rawY
                    moved = false
                }

                MotionEvent.ACTION_MOVE -> {
                    val deltaX = (event.rawX - dx).toInt()
                    val deltaY = (event.rawY - dy).toInt()
                    if (kotlin.math.abs(deltaX) > 6 || kotlin.math.abs(deltaY) > 6) moved = true
                    lp.x = sx + deltaX
                    lp.y = sy + deltaY
                    runCatching { wm.updateViewLayout(tv, lp) }
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val open = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(open)
                    }
                }
            }
            true
        }
        runCatching {
            wm.addView(tv, lp)
            overlayView = tv
        }
    }

    private fun updateOverlay(text: String, color: Int) {
        overlayView?.let {
            it.text = text
            (it.background as? GradientDrawable)?.setColor(color)
        }
    }

    private fun removeOverlay() {
        overlayView?.let {
            if (::wm.isInitialized) {
                runCatching { wm.removeView(it) }
            }
        }
        overlayView = null
    }

    override fun onDestroy() {
        runCatching { fused.removeLocationUpdates(locationCallback) }
        removeOverlay()
        if (::repository.isInitialized) {
            repository.setTrackingServiceRunning(false)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "rider_queue_live"
        private const val NOTIFICATION_ID = 101
    }
}
