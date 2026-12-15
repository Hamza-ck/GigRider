package com.example.riderqueue

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewAssetLoader
import com.example.riderqueue.data.BridgeSerializer
import com.example.riderqueue.data.QueueRepository
import com.example.riderqueue.model.CheckInSource
import com.example.riderqueue.model.StoreConfig
import com.example.riderqueue.service.QueueLocationService
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    private lateinit var repository: QueueRepository
    private lateinit var webView: WebView
    private var pageLoaded = false
    @Volatile
    private var hasLocationPermission = false
    @Volatile
    private var hasOverlayPermission = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionFlags()
        if (hasLocationPermission) {
            startLocationService()
        } else {
            Toast.makeText(
                this,
                "Location permission is required for automatic store queue check-in & live ETA",
                Toast.LENGTH_LONG
            ).show()
        }
        pushStateToWebView()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = QueueRepository.getInstance(this)
        refreshPermissionFlags()

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B1120"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true

            addJavascriptInterface(AndroidBridge(), "AndroidBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val uri = request?.url ?: return null
                    return assetLoader.shouldInterceptRequest(uri)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pageLoaded = true
                    pushStateToWebView()
                }
            }
        }

        setContentView(webView)
        webView.loadUrl("https://appassets.androidplatform.net/assets/web/index.html")

        lifecycleScope.launch {
            repository.uiState.collectLatest {
                pushStateToWebView()
            }
        }

        if (hasLocationPermission && !repository.uiState.value.isTrackingServiceRunning) {
            startLocationService()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionFlags()
        if (hasLocationPermission && !repository.uiState.value.isTrackingServiceRunning) {
            startLocationService()
        }
        pushStateToWebView()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun refreshPermissionFlags() {
        hasLocationPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        hasOverlayPermission = Settings.canDrawOverlays(this)
    }

    private fun pushStateToWebView() {
        if (!pageLoaded || !::webView.isInitialized) return
        val json = BridgeSerializer.toStateJson(
            state = repository.uiState.value,
            hasLocationPermission = hasLocationPermission,
            hasOverlayPermission = hasOverlayPermission
        )
        val quoted = JSONObject.quote(json)
        webView.evaluateJavascript("window.__onRiderState && window.__onRiderState($quoted);", null)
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

    inner class AndroidBridge {
        @JavascriptInterface
        fun getStateJson(): String {
            refreshPermissionFlags()
            return BridgeSerializer.toStateJson(
                state = repository.uiState.value,
                hasLocationPermission = hasLocationPermission,
                hasOverlayPermission = hasOverlayPermission
            )
        }

        @JavascriptInterface
        fun startGps() {
            runOnUiThread { requestLocationAndStartService() }
        }

        @JavascriptInterface
        fun stopGps() {
            runOnUiThread { stopLocationService() }
        }

        @JavascriptInterface
        fun checkInAtStore() {
            runOnUiThread { repository.checkInAtStore(CheckInSource.MANUAL_TAP) }
        }

        @JavascriptInterface
        fun markHeadingBack() {
            runOnUiThread { repository.markHeadingBack() }
        }

        @JavascriptInterface
        fun markOutOnDelivery() {
            runOnUiThread { repository.markOutOnDelivery() }
        }

        @JavascriptInterface
        fun leaveQueue() {
            runOnUiThread { repository.leaveQueue() }
        }

        @JavascriptInterface
        fun refreshNow() {
            runOnUiThread { repository.refreshNow() }
        }

        @JavascriptInterface
        fun dismissBanner() {
            runOnUiThread { repository.clearBanner() }
        }

        @JavascriptInterface
        fun requestOverlayPermission() {
            runOnUiThread { openOverlaySettings() }
        }

        @JavascriptInterface
        fun setSystemBarDark(isDark: Boolean) {
            runOnUiThread {
                window.statusBarColor = Color.parseColor(if (isDark) "#0B1120" else "#F8FAFC")
                window.navigationBarColor = Color.parseColor(if (isDark) "#0B1120" else "#FFFFFF")
                val controller = WindowCompat.getInsetsController(window, webView)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }

        @JavascriptInterface
        fun saveSettings(rawJson: String) {
            runOnUiThread {
                runCatching {
                    val obj = JSONObject(rawJson)
                    val current = repository.uiState.value.settings
                    val storeObj = obj.optJSONObject("store")
                    val lat = storeObj?.optDouble("lat", current.store.lat)
                        ?.takeIf { !it.isNaN() && it in -90.0..90.0 }
                        ?: current.store.lat
                    val lng = storeObj?.optDouble("lng", current.store.lng)
                        ?.takeIf { !it.isNaN() && it in -180.0..180.0 }
                        ?: current.store.lng

                    val updatedStore = StoreConfig(
                        storeId = storeObj?.optString("storeId")
                            ?.trim()
                            ?.ifBlank { Config.DEFAULT_STORE_ID }
                            ?: current.store.storeId,
                        storeName = storeObj?.optString("storeName")
                            ?.trim()
                            ?.ifBlank { Config.DEFAULT_STORE_NAME }
                            ?: current.store.storeName,
                        lat = lat,
                        lng = lng,
                        enterRadiusMeters = Config.ENTER_RADIUS_METERS,
                        exitRadiusMeters = Config.EXIT_RADIUS_METERS
                    )

                    repository.updateSettings(
                        riderName = obj.optString("riderName", current.riderName)
                            .trim()
                            .ifBlank { current.riderName },
                        bikeTag = obj.optString("bikeTag", current.bikeTag).trim(),
                        store = updatedStore,
                        supabaseUrl = obj.optString("supabaseUrl", current.supabaseUrl).trim(),
                        supabaseAnonKey = obj.optString("supabaseAnonKey", current.supabaseAnonKey).trim(),
                        cartoApiKey = obj.optString("cartoApiKey", current.cartoApiKey).trim(),
                        floatingOverlayEnabled = obj.optBoolean(
                            "floatingOverlayEnabled",
                            current.floatingOverlayEnabled
                        )
                    )
                }
            }
        }
    }
}
