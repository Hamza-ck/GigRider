package com.example.riderqueue

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.example.riderqueue.data.QueueRepository
import com.example.riderqueue.model.CheckInSource
import com.example.riderqueue.service.QueueLocationService
import com.example.riderqueue.ui.LeaderboardScreen
import com.example.riderqueue.ui.RiderQueueTheme
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

class MainActivity : ComponentActivity() {

    private lateinit var repository: QueueRepository
    private var hasLocationPermission by mutableStateOf(false)
    private var hasOverlayPermission by mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionFlags()
        if (hasLocationPermission) {
            startLocationService()
        } else {
            Toast.makeText(this, "Location permission is needed for live geofence & ETA", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = QueueRepository.getInstance(this)
        refreshPermissionFlags()
        handleDeepLinkIntent(intent)

        addOnNewIntentListener { newIntent ->
            handleDeepLinkIntent(newIntent)
        }

        setContent {
            val uiState by repository.uiState.collectAsState()
            RiderQueueTheme {
                LeaderboardScreen(
                    uiState = uiState,
                    hasLocationPermission = hasLocationPermission,
                    hasOverlayPermission = hasOverlayPermission,
                    onRequestLocationAndStart = ::requestLocationAndStartService,
                    onStopTracking = ::stopLocationService,
                    onScanQr = ::launchQrScanner,
                    onTapCheckIn = { repository.checkInAtStore(CheckInSource.MANUAL_TAP) },
                    onTapHeadingBack = { repository.markHeadingBack() },
                    onTapOutOnDelivery = { repository.markOutOnDelivery() },
                    onTapLeaveQueue = { repository.leaveQueue() },
                    onManualQrCheckIn = { code -> repository.handleQrPayload(code) },
                    onRefresh = { repository.refreshNow() },
                    onSaveSettings = { name, bike, store, url, key, overlay ->
                        repository.updateSettings(name, bike, store, url, key, overlay)
                    },
                    onRequestOverlayPermission = ::openOverlaySettings,
                    onDismissBanner = { repository.clearBanner() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionFlags()
    }

    private fun refreshPermissionFlags() {
        hasLocationPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        hasOverlayPermission = Settings.canDrawOverlays(this)
    }

    private fun requestLocationAndStartService() {
        refreshPermissionFlags()
        if (hasLocationPermission) {
            startLocationService()
            return
        }
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun startLocationService() {
        val intent = Intent(this, QueueLocationService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopLocationService() {
        stopService(Intent(this, QueueLocationService::class.java))
        repository.setTrackingServiceRunning(false)
    }

    private fun openOverlaySettings() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    private fun launchQrScanner() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        val scanner = GmsBarcodeScanning.getClient(this, options)
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue
                if (!raw.isNullOrBlank()) {
                    repository.handleQrPayload(raw)
                } else {
                    Toast.makeText(this, "No QR content detected", Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener { err ->
                Toast.makeText(
                    this,
                    "QR scanner unavailable (${err.localizedMessage ?: "try Store QR dialog code"})",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme.equals("riderqueue", ignoreCase = true) &&
            data.host.equals("checkin", ignoreCase = true)
        ) {
            repository.handleQrPayload(data.toString())
        }
    }
}
