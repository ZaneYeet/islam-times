package com.noor.prayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsetsController
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private var runtimeShader: RuntimeShader? = null
    private var isAnimatingShader = false

    private var scrollVelocity = 0f
    private var touchX = 0f
    private var touchY = 0f
    private var touchStrength = 0f
    private var targetTouchStrength = 0f
    private var fineLocationCancel: CancellationSignal? = null
    private var fineLocationListener: LocationListener? = null
    private var sensorManager: SensorManager? = null
    private var compassActive = false
    private val accelValues = FloatArray(3)
    private val magnetValues = FloatArray(3)
    private var hasAccel = false
    private var hasMagnet = false
    private var lastCompassPushMs = 0L

    private val compassListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!compassActive) return
            val now = System.currentTimeMillis()
            if (now - lastCompassPushMs < 32L) return // ~30fps cap for smooth battery-friendly motion

            var azimuthDeg: Float? = null
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    val rot = FloatArray(9)
                    val orient = FloatArray(3)
                    SensorManager.getRotationMatrixFromVector(rot, event.values)
                    SensorManager.getOrientation(rot, orient)
                    azimuthDeg = ((Math.toDegrees(orient[0].toDouble()) + 360.0) % 360.0).toFloat()
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    System.arraycopy(event.values, 0, accelValues, 0, 3)
                    hasAccel = true
                }
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    System.arraycopy(event.values, 0, magnetValues, 0, 3)
                    hasMagnet = true
                }
            }

            if (azimuthDeg == null && hasAccel && hasMagnet) {
                val rot = FloatArray(9)
                val orient = FloatArray(3)
                if (SensorManager.getRotationMatrix(rot, null, accelValues, magnetValues)) {
                    SensorManager.getOrientation(rot, orient)
                    azimuthDeg = ((Math.toDegrees(orient[0].toDouble()) + 360.0) % 360.0).toFloat()
                }
            }

            if (azimuthDeg != null) {
                lastCompassPushMs = now
                val heading = azimuthDeg
                runOnUiThread {
                    webView.evaluateJavascript("window.__onCompassHeading && window.__onCompassHeading($heading);", null)
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val choreographer by lazy { Choreographer.getInstance() }
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            scrollVelocity *= 0.86f
            touchStrength += (targetTouchStrength - touchStrength) * 0.22f

            if (abs(scrollVelocity) < 0.002f) scrollVelocity = 0f
            if (abs(touchStrength - targetTouchStrength) < 0.002f) {
                touchStrength = targetTouchStrength
            }

            applyAgslEffect()

            if (scrollVelocity != 0f || touchStrength > 0.002f || targetTouchStrength > 0f) {
                choreographer.postFrameCallback(this)
            } else {
                isAnimatingShader = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    webView.setRenderEffect(null)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Remove any previously downloaded update APK to keep storage minimal
        runCatching {
            val stale = File(File(cacheDir, ApkFileProvider.UPDATE_DIR), ApkFileProvider.APK_FILE_NAME)
            if (stale.exists()) stale.delete()
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = false
            }

            addJavascriptInterface(Bridge(), "NoorBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url?.toString() ?: return true
                    return !uri.startsWith("file:///android_asset/")
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    applySafeAreaInsets()
                }
            }

            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        touchX = event.x
                        touchY = event.y
                        targetTouchStrength = 1f
                        startShaderLoop()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        targetTouchStrength = 0f
                        startShaderLoop()
                    }
                }
                false
            }
        }

        setContentView(webView)
        setupEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimeShader = try {
                RuntimeShader(AGSL_LIQUID_WARP)
            } catch (_: Throwable) {
                null
            }
        }

        webView.loadUrl("file:///android_asset/index.html")
    }

    private fun setupEdgeToEdge() {
        runCatching {
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                @Suppress("DEPRECATION")
                window.setDecorFitsSystemWindows(false)
                window.insetsController?.setSystemBarsAppearance(
                    0,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                )
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    )
            }
        }
    }

    private fun applySafeAreaInsets() {
        webView.setOnApplyWindowInsetsListener { _, insets ->
            val topPx: Int
            val bottomPx: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sys = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars() or
                        android.view.WindowInsets.Type.displayCutout()
                )
                topPx = sys.top
                bottomPx = sys.bottom
            } else {
                @Suppress("DEPRECATION")
                topPx = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottomPx = insets.systemWindowInsetBottom
            }
            val density = resources.displayMetrics.density
            val topDp = (topPx / density).toInt()
            val bottomDp = (bottomPx / density).toInt()
            webView.evaluateJavascript(
                "window.__setSafeInsets && window.__setSafeInsets($topDp, $bottomDp);",
                null
            )
            insets
        }
        webView.requestApplyInsets()
    }

    private fun startShaderLoop() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || runtimeShader == null) return
        if (!isAnimatingShader) {
            isAnimatingShader = true
            choreographer.postFrameCallback(frameCallback)
        }
    }

    private fun applyAgslEffect() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val shader = runtimeShader ?: return
        val w = webView.width.toFloat()
        val h = webView.height.toFloat()
        if (w <= 0f || h <= 0f) return

        try {
            shader.setFloatUniform("resolution", w, h)
            shader.setFloatUniform("scrollVelocity", scrollVelocity.coerceIn(-1.5f, 1.5f))
            shader.setFloatUniform("touchPos", touchX, touchY)
            shader.setFloatUniform("touchStrength", touchStrength)

            webView.setRenderEffect(
                RenderEffect.createRuntimeShaderEffect(shader, "composable")
            )
        } catch (_: Throwable) {
            runtimeShader = null
            webView.setRenderEffect(null)
        }
    }

    private fun fetchApproximateLocation() {
        try {
            if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOCATION)
                return
            }

            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val available = lm.allProviders
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .filter { available.contains(it) }

            var best: Location? = null
            for (p in providers) {
                if (runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)) {
                    val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
                    if (loc != null && (best == null || loc.time > best.time)) {
                        best = loc
                    }
                }
            }

            if (best != null) {
                deliverLocation(best)
                return
            }

            val activeProvider = providers.firstOrNull {
                runCatching { lm.isProviderEnabled(it) }.getOrDefault(false)
            }
            if (activeProvider == null) {
                sendLocationError("Location provider unavailable")
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lm.getCurrentLocation(
                    activeProvider,
                    CancellationSignal(),
                    mainExecutor
                ) { loc ->
                    if (loc != null) deliverLocation(loc)
                    else sendLocationError("Could not determine approximate location")
                }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(
                    activeProvider,
                    object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            deliverLocation(location)
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {
                            sendLocationError("Location disabled")
                        }
                    },
                    mainLooper
                )
            }
        } catch (_: Throwable) {
            sendLocationError("Location unavailable")
        }
    }

    private fun deliverLocation(loc: Location) {
        Thread {
            var city = ""
            try {
                @Suppress("DEPRECATION")
                val list = Geocoder(this, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)
                if (!list.isNullOrEmpty()) {
                    val addr = list[0]
                    city = addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: ""
                }
            } catch (_: Exception) {
                // Offline or geocoder unavailable; JS falls back to coordinates label.
            }
            val payload = JSONObject().apply {
                put("lat", loc.latitude)
                put("lon", loc.longitude)
                put("city", city)
            }.toString()
            runOnUiThread {
                webView.evaluateJavascript("window.__onNativeLocation && window.__onNativeLocation($payload);", null)
            }
        }.start()
    }

    private fun sendLocationError(msg: String) {
        val escaped = JSONObject.quote(msg)
        runOnUiThread {
            webView.evaluateJavascript("window.__onNativeLocationError && window.__onNativeLocationError($escaped);", null)
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = checkAlarmPermissions()
        webView.evaluateJavascript("window.__onAlarmPermissionsChanged && window.__onAlarmPermissionsChanged($granted);", null)
    }

    private fun checkAlarmPermissions(): Boolean {
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exactOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        return exactOk && notifOk
    }

    private fun promptAlarmPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:$packageName")
                }
                runCatching { startActivity(intent) }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                fetchApproximateLocation()
            } else {
                sendLocationError("Location permission denied")
            }
        } else if (requestCode == REQ_FINE_LOCATION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                fetchPreciseLocationForMap()
            } else {
                runOnUiThread {
                    webView.evaluateJavascript("window.__onMapPreciseError && window.__onMapPreciseError('Precise location denied');", null)
                }
            }
        } else if (requestCode == REQ_NOTIF) {
            // If notifications were just granted, check if exact alarm still needs Settings
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                if (!am.canScheduleExactAlarms()) {
                    promptAlarmPermissions()
                }
            }
            val granted = checkAlarmPermissions()
            webView.evaluateJavascript("window.__onAlarmPermissionsChanged && window.__onAlarmPermissionsChanged($granted);", null)
        }
    }

    private fun hasFineLocationPermission(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun stopFineLocationUpdates() {
        fineLocationCancel?.cancel()
        fineLocationCancel = null
        fineLocationListener?.let { listener ->
            runCatching {
                val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
                lm.removeUpdates(listener)
            }
        }
        fineLocationListener = null
    }

    private fun fetchPreciseLocationForMap() {
        try {
            if (!hasFineLocationPermission()) {
                requestPermissions(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    REQ_FINE_LOCATION
                )
                return
            }

            stopFineLocationUpdates()
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val available = lm.allProviders
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { available.contains(it) && runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }

            val activeProvider = providers.firstOrNull()
            if (activeProvider == null) {
                runOnUiThread {
                    webView.evaluateJavascript("window.__onMapPreciseError && window.__onMapPreciseError('GPS unavailable');", null)
                }
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                fineLocationCancel = signal
                lm.getCurrentLocation(activeProvider, signal, mainExecutor) { loc ->
                    fineLocationCancel = null
                    if (loc != null) deliverMapPreciseLocation(loc)
                    else {
                        val fallback = runCatching { lm.getLastKnownLocation(activeProvider) }.getOrNull()
                        if (fallback != null) deliverMapPreciseLocation(fallback)
                        else webView.evaluateJavascript("window.__onMapPreciseError && window.__onMapPreciseError('Could not lock GPS');", null)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        fineLocationListener = null
                        deliverMapPreciseLocation(location)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                fineLocationListener = listener
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(activeProvider, listener, mainLooper)
            }
        } catch (_: Throwable) {
            webView.evaluateJavascript("window.__onMapPreciseError && window.__onMapPreciseError('Precise location unavailable');", null)
        }
    }

    private fun deliverMapPreciseLocation(loc: Location) {
        val payload = JSONObject().apply {
            put("lat", loc.latitude)
            put("lon", loc.longitude)
            put("accuracy", loc.accuracy.toDouble())
        }.toString()
        runOnUiThread {
            webView.evaluateJavascript("window.__onMapPreciseLocation && window.__onMapPreciseLocation($payload);", null)
        }
    }

    private fun startCompassSensor(): Boolean {
        val sm = (sensorManager ?: (getSystemService(Context.SENSOR_SERVICE) as SensorManager)).also {
            sensorManager = it
        }
        stopCompassSensor()
        val rotSensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotSensor != null) {
            compassActive = true
            sm.registerListener(compassListener, rotSensor, SensorManager.SENSOR_DELAY_UI)
            return true
        }
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (accel != null && mag != null) {
            compassActive = true
            sm.registerListener(compassListener, accel, SensorManager.SENSOR_DELAY_UI)
            sm.registerListener(compassListener, mag, SensorManager.SENSOR_DELAY_UI)
            return true
        }
        return false
    }

    private fun stopCompassSensor() {
        compassActive = false
        sensorManager?.unregisterListener(compassListener)
    }

    private var updateDownloading = false

    private fun isTrustedUpdateHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase(Locale.US)
        return h == "github.com" || h.endsWith(".github.com") || h.endsWith(".githubusercontent.com")
    }

    private fun downloadAndInstallApk(apkUrl: String) {
        if (updateDownloading) return
        if (!apkUrl.startsWith(TRUSTED_RELEASE_PREFIX) || !apkUrl.lowercase(Locale.US).endsWith(".apk")) {
            notifyUpdateError("Untrusted update URL")
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            notifyUpdateError("PERMISSION_REQUIRED")
            return
        }

        updateDownloading = true
        Thread {
            var conn: HttpURLConnection? = null
            try {
                var currentUrl = URL(apkUrl)
                var redirects = 0
                while (true) {
                    if (currentUrl.protocol != "https" || !isTrustedUpdateHost(currentUrl.host)) {
                        throw SecurityException("Blocked redirect host")
                    }
                    conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "IslamTimesUpdater/1.2.5")
                    }
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: throw IllegalStateException("Empty redirect")
                        conn.disconnect()
                        redirects++
                        if (redirects > 5) throw IllegalStateException("Too many redirects")
                        currentUrl = URL(currentUrl, loc)
                        continue
                    }
                    if (code != HttpURLConnection.HTTP_OK) {
                        throw IllegalStateException("HTTP $code")
                    }
                    break
                }

                val dir = File(cacheDir, ApkFileProvider.UPDATE_DIR).apply { mkdirs() }
                val outFile = File(dir, ApkFileProvider.APK_FILE_NAME)
                val totalBytes = conn!!.contentLengthLong
                var downloaded = 0L
                var lastPct = -1

                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    runOnUiThread {
                                        webView.evaluateJavascript("window.__onUpdateProgress && window.__onUpdateProgress($pct);", null)
                                    }
                                }
                            }
                        }
                    }
                }

                // Basic integrity check: APK is a ZIP archive starting with PK\x03\x04
                if (outFile.length() < 10_000L) {
                    outFile.delete()
                    throw IllegalStateException("Incomplete APK download")
                }
                val magic = ByteArray(4)
                FileInputStream(outFile).use { it.read(magic) }
                if (magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte() ||
                    magic[2] != 0x03.toByte() || magic[3] != 0x04.toByte()
                ) {
                    outFile.delete()
                    throw IllegalStateException("Downloaded file is not a valid APK")
                }

                runOnUiThread {
                    webView.evaluateJavascript("window.__onUpdateReady && window.__onUpdateReady();", null)
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(ApkFileProvider.apkUri(), "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { startActivity(installIntent) }
                        .onFailure { notifyUpdateError("Could not launch installer") }
                }
            } catch (e: Exception) {
                notifyUpdateError(e.message ?: "Update failed")
            } finally {
                conn?.disconnect()
                updateDownloading = false
            }
        }.start()
    }

    private fun notifyUpdateError(msg: String) {
        val q = JSONObject.quote(msg)
        runOnUiThread {
            webView.evaluateJavascript("window.__onUpdateError && window.__onUpdateError($q);", null)
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun getAppVersion(): String {
            return runCatching {
                packageManager.getPackageInfo(packageName, 0).versionName ?: "1.2.5"
            }.getOrDefault("1.2.5")
        }

        @JavascriptInterface
        fun canInstallUpdates(): Boolean = packageManager.canRequestPackageInstalls()

        @JavascriptInterface
        fun requestInstallPermission() {
            runOnUiThread {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:$packageName")
                }
                runCatching { startActivity(intent) }
            }
        }

        @JavascriptInterface
        fun downloadAndInstallUpdate(apkUrl: String) {
            downloadAndInstallApk(apkUrl)
        }

        @JavascriptInterface
        fun startCompass(): Boolean {
            var ok = false
            val latch = java.util.concurrent.CountDownLatch(1)
            runOnUiThread {
                ok = startCompassSensor()
                latch.countDown()
            }
            runCatching { latch.await(400, java.util.concurrent.TimeUnit.MILLISECONDS) }
            return ok
        }

        @JavascriptInterface
        fun stopCompass() {
            runOnUiThread { stopCompassSensor() }
        }

        @JavascriptInterface
        fun requestLocation() {
            runOnUiThread { fetchApproximateLocation() }
        }

        @JavascriptInterface
        fun hasPreciseLocation(): Boolean = hasFineLocationPermission()

        @JavascriptInterface
        fun requestPreciseLocation() {
            runOnUiThread { fetchPreciseLocationForMap() }
        }

        @JavascriptInterface
        fun stopPreciseLocation() {
            runOnUiThread { stopFineLocationUpdates() }
        }

        @JavascriptInterface
        fun openGoogleMapsPlace(lat: Double, lon: Double, label: String) {
            runOnUiThread {
                val safeLabel = label.trim().ifEmpty { "Masjid" }
                // Bias place search by name around lat,lon so Google Maps snaps to the exact listing
                // (e.g. "Nuri Masjid" -> "Noori Masjid") instead of dropping a raw coordinate pin.
                val geoUri = Uri.parse("geo:$lat,$lon?q=${Uri.encode(safeLabel)}")
                val mapsIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                    setPackage("com.google.android.apps.maps")
                }
                if (mapsIntent.resolveActivity(packageManager) != null) {
                    startActivity(mapsIntent)
                    return@runOnUiThread
                }
                val webUri = Uri.parse(
                    "https://www.google.com/maps/search/?api=1&query=${Uri.encode(safeLabel)}&center=$lat,$lon"
                )
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, webUri)) }
            }
        }

        @JavascriptInterface
        fun onScrollDelta(deltaY: Float) {
            runOnUiThread {
                scrollVelocity = (scrollVelocity + deltaY * 0.015f).coerceIn(-1.2f, 1.2f)
                startShaderLoop()
            }
        }

        @JavascriptInterface
        fun haptic(kind: String) {
            runOnUiThread {
                val code = when (kind) {
                    "tick" -> HapticFeedbackConstants.CLOCK_TICK
                    "confirm" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.CONFIRM
                    } else {
                        HapticFeedbackConstants.CONTEXT_CLICK
                    }
                    else -> HapticFeedbackConstants.CONTEXT_CLICK
                }
                webView.performHapticFeedback(code)
            }
        }

        @JavascriptInterface
        fun hasAlarmPermissions(): Boolean = checkAlarmPermissions()

        @JavascriptInterface
        fun requestAlarmPermissions() {
            runOnUiThread { promptAlarmPermissions() }
        }

        @JavascriptInterface
        fun scheduleTestAzan(soundMode: String, prayerName: String): Long {
            val triggerAt = System.currentTimeMillis() + 60_000L
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val mode = if (soundMode == "off") "10sec" else soundMode
            val label = prayerName.ifBlank { "Asr" }
            val intent = Intent(this@MainActivity, AzanAlarmReceiver::class.java).apply {
                putExtra("prayerName", label)
                putExtra("timeLabel", "1 min test")
                putExtra("soundMode", mode)
            }
            val pi = PendingIntent.getBroadcast(
                this@MainActivity,
                199,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            scheduleExactOrFallback(am, triggerAt, pi)
            return triggerAt
        }

        @JavascriptInterface
        fun scheduleAlarms(alarmsJson: String) {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            // Cancel existing slots (0..4 for Fajr, Dhuhr, Asr, Maghrib, Isha)
            for (i in 0 until 5) {
                val intent = Intent(this@MainActivity, AzanAlarmReceiver::class.java)
                val pi = PendingIntent.getBroadcast(
                    this@MainActivity,
                    100 + i,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                am.cancel(pi)
            }

            try {
                val arr = JSONArray(alarmsJson)
                val now = System.currentTimeMillis()
                for (i in 0 until minOf(arr.length(), 5)) {
                    val obj = arr.getJSONObject(i)
                    val enabled = obj.optBoolean("enabled", false)
                    val triggerAt = obj.optLong("triggerAt", 0L)
                    val soundMode = obj.optString("sound", "off")
                    val name = obj.optString("name", "Prayer")
                    val timeLabel = obj.optString("timeLabel", "")
                    if (!enabled || soundMode == "off" || triggerAt <= now) continue

                    val intent = Intent(this@MainActivity, AzanAlarmReceiver::class.java).apply {
                        putExtra("prayerName", name)
                        putExtra("timeLabel", timeLabel)
                        putExtra("soundMode", soundMode)
                    }
                    val pi = PendingIntent.getBroadcast(
                        this@MainActivity,
                        100 + i,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    scheduleExactOrFallback(am, triggerAt, pi)
                }
            } catch (_: Exception) {
                // Ignore malformed alarm payload
            }
        }
    }

    private fun scheduleExactOrFallback(am: AlarmManager, triggerAt: Long, pi: PendingIntent) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
        if (canExact) {
            val showPi = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showPi), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    override fun onPause() {
        stopFineLocationUpdates()
        stopCompassSensor()
        super.onPause()
    }

    override fun onDestroy() {
        stopFineLocationUpdates()
        stopCompassSensor()
        choreographer.removeFrameCallback(frameCallback)
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val REQ_LOCATION = 1001
        private const val REQ_NOTIF = 1002
        private const val REQ_FINE_LOCATION = 1003
        private const val TRUSTED_RELEASE_PREFIX = "https://github.com/ZaneYeet/islam-times/releases/download/"

        // AGSL shader: custom blur, magnification, and edge refraction without SVG backdrop-filter artifacts
        private const val AGSL_LIQUID_WARP = """
            uniform shader composable;
            uniform float2 resolution;
            uniform float scrollVelocity;
            uniform float2 touchPos;
            uniform float touchStrength;

            half4 sampleClamped(float2 p) {
                float2 safe = clamp(p, float2(0.0), resolution - float2(1.0));
                return composable.eval(safe);
            }

            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(resolution, float2(1.0));
                float2 coord = fragCoord;

                // 1. Scroll-driven edge bending & magnification warp
                float edgeY = abs(uv.y - 0.5) * 2.0;
                float edgeCurve = edgeY * edgeY;
                float warpX = (uv.x - 0.5) * scrollVelocity * 28.0 * edgeCurve;
                float warpY = (uv.y - 0.5) * abs(scrollVelocity) * 18.0 * edgeCurve;
                coord += float2(warpX, warpY);

                // 2. Touch liquid-glass magnification + edge refraction + custom radial blur
                float blurRadius = abs(scrollVelocity) * 2.2 * edgeCurve;
                if (touchStrength > 0.001) {
                    float2 delta = coord - touchPos;
                    float dist = length(delta);
                    float radius = 175.0;
                    if (dist < radius && dist > 0.001) {
                        float norm = dist / radius;
                        float lens = (1.0 - norm * norm) * touchStrength;
                        float factor = (norm < 0.72) ? (-0.16 * lens) : (0.20 * lens * (norm - 0.72));
                        coord += delta * factor;
                        blurRadius += 2.6 * lens * norm;
                    }
                }

                // 3. Custom 5-tap AGSL blur when warping or magnifying
                if (blurRadius > 0.15) {
                    half4 c0 = sampleClamped(coord);
                    half4 c1 = sampleClamped(coord + float2(blurRadius, 0.0));
                    half4 c2 = sampleClamped(coord - float2(blurRadius, 0.0));
                    half4 c3 = sampleClamped(coord + float2(0.0, blurRadius));
                    half4 c4 = sampleClamped(coord - float2(0.0, blurRadius));
                    return (c0 * 2.0 + c1 + c2 + c3 + c4) / 6.0;
                }

                return sampleClamped(coord);
            }
        """
    }
}
