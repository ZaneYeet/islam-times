package com.noor.prayer

import android.Manifest
import android.animation.ValueAnimator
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
import android.graphics.drawable.GradientDrawable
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
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.noor.prayer.core.PrayerCore
import com.noor.prayer.ui.AlarmsView
import com.noor.prayer.ui.LiquidGlassDrawable
import com.noor.prayer.ui.LocationFiqhSheet
import com.noor.prayer.ui.MosquesView
import com.noor.prayer.ui.NoorMotion
import com.noor.prayer.ui.NoorTokens
import com.noor.prayer.ui.QiblaView
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * Pure Kotlin & Java native host for Islam Times.
 * Zero WebView, zero external Gradle dependencies.
 * Features Amulet Black & Gold theme, Liquid Glass surfaces, M3 Expressive motion,
 * AGSL touch/scroll refraction (API 33+), offline Qibla compass, and strict HTTPS auto-updater.
 */
class MainActivity : Activity() {

    private lateinit var store: AppPrefs
    private lateinit var prefs: UserPrefs
    private lateinit var cache: AppPrefs.PrayerCache

    private val handler = Handler(Looper.getMainLooper())
    private var tickRunnable: Runnable? = null

    private lateinit var rootFrame: FrameLayout
    private lateinit var todayScroll: ScrollView
    private lateinit var todayCol: LinearLayout
    private lateinit var cityLabel: TextView
    private lateinit var statusBadge: TextView
    private lateinit var alarmActiveDot: View
    private lateinit var updateBanner: LinearLayout
    private lateinit var updateBannerText: TextView
    private lateinit var updateInstallBtn: TextView

    private lateinit var heroStack: LinearLayout
    private lateinit var heroCard: LinearLayout
    private lateinit var heroRole: TextView
    private lateinit var heroName: TextView
    private lateinit var heroTime: TextView
    private lateinit var heroProgressFill: View
    private lateinit var heroProgressTrack: FrameLayout

    private lateinit var secondHeroCard: LinearLayout
    private lateinit var secondHeroRole: TextView
    private lateinit var secondHeroName: TextView
    private lateinit var secondHeroTime: TextView

    private lateinit var drawerToggle: LinearLayout
    private lateinit var drawerChevron: TextView
    private lateinit var drawerList: LinearLayout
    private var drawerOpen = false

    // Floating Liquid Glass Countdown Pill
    private lateinit var pillDock: LinearLayout
    private lateinit var pillDrawable: LiquidGlassDrawable
    private lateinit var pillSummaryRow: LinearLayout
    private lateinit var pillPrimary: TextView
    private lateinit var pillCountdown: TextView
    private lateinit var pillDetails: LinearLayout
    private lateinit var pillEndLabel: TextView
    private lateinit var pillEndValue: TextView
    private lateinit var pillNextLabel: TextView
    private lateinit var pillNextValue: TextView
    private var pillExpanded = false

    // Material 3 Expressive FAB Menu
    private lateinit var fabScrim: View
    private lateinit var fabRoot: LinearLayout
    private lateinit var fabToggle: TextView
    private lateinit var fabDrawable: LiquidGlassDrawable
    private lateinit var fabMasjidItem: LinearLayout
    private lateinit var fabQiblaItem: LinearLayout
    private var fabOpen = false

    // Secondary Screens & Sheet
    private lateinit var alarmsView: AlarmsView
    private lateinit var mosquesView: MosquesView
    private lateinit var qiblaView: QiblaView
    private lateinit var sheet: LocationFiqhSheet

    private var currentPage = PAGE_TODAY
    private var mosqueLoc: Pair<Double, Double>? = null
    private var availableUpdate: NetworkClient.UpdateInfo? = null
    @Volatile private var updateDownloading = false

    private var topInsetPx = 0
    private var bottomInsetPx = 0

    // Location & Compass
    private var fineLocationCancel: CancellationSignal? = null
    private var fineLocationListener: LocationListener? = null
    private var sensorManager: SensorManager? = null
    private var compassActive = false
    private val accelValues = FloatArray(3)
    private val magnetValues = FloatArray(3)
    private var hasAccel = false
    private var hasMagnet = false
    private var lastCompassPushMs = 0L

    // Optional AGSL liquid refraction shader (API 33+)
    private var runtimeShader: RuntimeShader? = null
    private var isAnimatingShader = false
    private var scrollVelocity = 0f
    private var touchX = 0f
    private var touchY = 0f
    private var touchStrength = 0f
    private var targetTouchStrength = 0f
    private val choreographer by lazy { Choreographer.getInstance() }

    private val shaderFrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            scrollVelocity *= 0.86f
            touchStrength += (targetTouchStrength - touchStrength) * 0.22f
            if (abs(scrollVelocity) < 0.002f) scrollVelocity = 0f
            if (abs(touchStrength - targetTouchStrength) < 0.002f) touchStrength = targetTouchStrength

            applyAgslEffect()

            if (scrollVelocity != 0f || touchStrength > 0.002f || targetTouchStrength > 0f) {
                choreographer.postFrameCallback(this)
            } else {
                isAnimatingShader = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    rootFrame.setRenderEffect(null)
                }
            }
        }
    }

    private val compassListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!compassActive) return
            val now = System.currentTimeMillis()
            if (now - lastCompassPushMs < 32L) return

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
                runOnUiThread { qiblaView.onHeading(heading) }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Clean up any stale downloaded APK to minimize storage footprint
        runCatching {
            val stale = File(File(cacheDir, ApkFileProvider.UPDATE_DIR), ApkFileProvider.APK_FILE_NAME)
            if (stale.exists()) stale.delete()
        }

        store = AppPrefs(this)
        prefs = store.load()
        cache = store.loadCache()

        rootFrame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF0E0B06.toInt(), NoorTokens.AMULET_BLACK, NoorTokens.AMULET_BLACK)
            )
        }

        buildTodayView()
        buildSecondaryScreens()
        buildCountdownPill()
        buildExpressiveFabMenu()
        buildLocationSheet()

        setContentView(rootFrame)
        setupEdgeToEdge()
        applyWindowInsetsListener()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && NoorMotion.canUseShaders(this)) {
            runtimeShader = try {
                RuntimeShader(AGSL_LIQUID_WARP)
            } catch (_: Throwable) {
                null
            }
        }

        renderPrefsChrome()
        ensure60DayCache(false)
        startTicker()

        if (prefs.autoLocation) {
            fetchApproximateLocation()
        }
        checkForGitHubUpdate(false)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (runtimeShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    touchX = ev.x
                    touchY = ev.y
                    targetTouchStrength = 1f
                    startShaderLoop()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    targetTouchStrength = 0f
                    startShaderLoop()
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun buildTodayView() {
        val d = { v: Float -> NoorTokens.dp(this, v) }

        todayScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                val dy = (scrollY - oldScrollY).toFloat()
                if (abs(dy) > 1f) {
                    scrollVelocity = (scrollVelocity + dy * 0.012f).coerceIn(-1.1f, 1.1f)
                    startShaderLoop()
                }
            }
        }

        todayCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(20f), d(16f), d(20f), d(140f))
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val cityTrigger = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(14f), d(10f), d(16f), d(10f))
            minimumHeight = d(44f)
            background = LiquidGlassDrawable.chromePill(NoorTokens.dpF(this@MainActivity, 999f), NoorTokens.dpF(this@MainActivity, 1f))
            setOnClickListener {
                NoorMotion.haptic(this, "click")
                sheet.open(prefs)
            }
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(NoorTokens.GOLD)
            }
            layoutParams = LinearLayout.LayoutParams(d(6f), d(6f)).apply { rightMargin = d(8f) }
        }
        cityLabel = TextView(this).apply {
            text = "Locating..."
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = NoorTokens.FONT_MEDIUM
        }
        cityTrigger.addView(dot)
        cityTrigger.addView(cityLabel)
        NoorMotion.attachPressScale(cityTrigger, 0.96f)

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        statusBadge = TextView(this).apply {
            text = "Ready"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(d(10f), d(6f), d(10f), d(6f))
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x0BFFFFFF)
                setStroke(d(1f), 0x16FFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                rightMargin = d(8f)
            }
        }

        val alarmBtn = FrameLayout(this).apply {
            contentDescription = "Open prayer alarms"
            background = LiquidGlassDrawable.chromePill(NoorTokens.dpF(this@MainActivity, 999f), NoorTokens.dpF(this@MainActivity, 1f))
            setOnClickListener { switchPage(PAGE_ALARMS) }
        }
        val bellView = object : View(this) {
            private val strokePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
                color = NoorTokens.GOLD_BRIGHT
                strokeWidth = NoorTokens.dpF(this@MainActivity, 1.7f)
            }
            private val bellPath = android.graphics.Path()
            override fun onDraw(canvas: android.graphics.Canvas) {
                val cx = width * 0.5f
                val cy = height * 0.5f
                val s = NoorTokens.dpF(this@MainActivity, 1f)
                bellPath.reset()
                bellPath.moveTo(cx - 6f * s, cy + 3f * s)
                bellPath.lineTo(cx - 4.8f * s, cy - 2f * s)
                bellPath.cubicTo(cx - 4.8f * s, cy - 6.2f * s, cx + 4.8f * s, cy - 6.2f * s, cx + 4.8f * s, cy - 2f * s)
                bellPath.lineTo(cx + 6f * s, cy + 3f * s)
                bellPath.close()
                canvas.drawPath(bellPath, strokePaint)
                canvas.drawArc(cx - 2f * s, cy + 3.5f * s, cx + 2f * s, cy + 6.8f * s, 0f, 180f, false, strokePaint)
            }
        }
        alarmActiveDot = View(this).apply {
            visibility = View.GONE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(NoorTokens.GOLD_BRIGHT)
            }
        }
        alarmBtn.addView(bellView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        alarmBtn.addView(alarmActiveDot, FrameLayout.LayoutParams(d(7f), d(7f), Gravity.TOP or Gravity.END).apply {
            topMargin = d(8f)
            rightMargin = d(9f)
        })
        alarmBtn.layoutParams = LinearLayout.LayoutParams(d(44f), d(44f))
        NoorMotion.attachPressScale(alarmBtn, 0.93f)

        topBar.addView(cityTrigger)
        topBar.addView(spacer)
        topBar.addView(statusBadge)
        topBar.addView(alarmBtn)
        todayCol.addView(topBar)

        // Optional Update Banner
        updateBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(d(14f), d(11f), d(14f), d(11f))
            background = GradientDrawable().apply {
                cornerRadius = d(18f).toFloat()
                setColor(0x1AD4AF37)
                setStroke(d(1f), 0x59D4AF37)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(14f)
            }
        }
        updateBannerText = TextView(this).apply {
            text = "Update available"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = d(10f)
            }
        }
        updateInstallBtn = TextView(this).apply {
            text = "Update"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(14f), d(8f), d(14f), d(8f))
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x28D4AF37)
                setStroke(d(1f), NoorTokens.GOLD)
            }
            setOnClickListener {
                NoorMotion.haptic(this, "confirm")
                startUpdateDownload()
            }
        }
        updateBanner.addView(updateBannerText)
        updateBanner.addView(updateInstallBtn)
        todayCol.addView(updateBanner)

        // Hero Stack
        heroStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(22f)
            }
        }

        // Primary Hero Card (Liquid Glass)
        heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(24f), d(26f), d(24f), d(24f))
            background = LiquidGlassDrawable.heroCard(
                NoorTokens.dpF(this@MainActivity, NoorTokens.RADIUS_HERO),
                NoorTokens.dpF(this@MainActivity, 1.1f)
            )
            elevation = NoorTokens.dpF(this@MainActivity, 14f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = d(14f)
            }
        }

        heroRole = TextView(this).apply {
            text = "Current"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(11f), d(5f), d(11f), d(5f))
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x21D4AF37)
                setStroke(d(1f), 0x42D4AF37)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        heroName = TextView(this).apply {
            text = "--"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 31f)
            typeface = NoorTokens.FONT_MEDIUM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(12f)
            }
        }
        heroTime = TextView(this).apply {
            text = "--:--"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f)
            typeface = NoorTokens.FONT_LIGHT
            fontFeatureSettings = "tnum"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(6f)
            }
        }
        heroProgressTrack = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x24D4AF37)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                d(3f)
            ).apply {
                topMargin = d(18f)
            }
        }
        heroProgressFill = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0x88D4AF37.toInt(), NoorTokens.GOLD_BRIGHT)
            ).apply {
                cornerRadius = d(999f).toFloat()
            }
            pivotX = 0f
            scaleX = 0f
        }
        heroProgressTrack.addView(
            heroProgressFill,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        heroCard.addView(heroRole)
        heroCard.addView(heroName)
        heroCard.addView(heroTime)
        heroCard.addView(heroProgressTrack)

        // Second Hero Card
        secondHeroCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(22f), d(18f), d(22f), d(18f))
            background = GradientDrawable().apply {
                cornerRadius = d(NoorTokens.RADIUS_SECOND_HERO).toFloat()
                setColor(NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), NoorTokens.BORDER_QUIET)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = d(14f)
            }
        }
        val secMeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        secondHeroRole = TextView(this).apply {
            text = "Next"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        secondHeroName = TextView(this).apply {
            text = "--"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(0, d(2f), 0, 0)
        }
        secMeta.addView(secondHeroRole)
        secMeta.addView(secondHeroName)

        secondHeroTime = TextView(this).apply {
            text = "--:--"
            setTextColor(NoorTokens.GOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = NoorTokens.FONT_REGULAR
            fontFeatureSettings = "tnum"
        }
        secondHeroCard.addView(secMeta)
        secondHeroCard.addView(secondHeroTime)

        heroStack.addView(heroCard)
        heroStack.addView(secondHeroCard)
        todayCol.addView(heroStack)

        // Collapsible Drawer
        drawerToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = d(48f)
            setPadding(d(18f), d(13f), d(18f), d(13f))
            background = GradientDrawable().apply {
                cornerRadius = d(22f).toFloat()
                setColor(0x07FFFFFF)
                setStroke(d(1f), 0x16FFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(8f)
            }
            setOnClickListener {
                NoorMotion.haptic(this, "tick")
                toggleDrawer()
            }
        }
        val drawerLabel = TextView(this).apply {
            text = "All times · Sunrise & Tahajjud"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = NoorTokens.FONT_MEDIUM
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        drawerChevron = TextView(this).apply {
            text = "▾"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }
        drawerToggle.addView(drawerLabel)
        drawerToggle.addView(drawerChevron)
        NoorMotion.attachPressScale(drawerToggle, 0.98f)
        todayCol.addView(drawerToggle)

        drawerList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            alpha = 0f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(10f)
            }
        }
        todayCol.addView(drawerList)

        todayScroll.addView(todayCol, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ))
        rootFrame.addView(todayScroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun buildSecondaryScreens() {
        alarmsView = AlarmsView(
            context = this,
            onBack = { switchPage(PAGE_TODAY) },
            onPrefsChanged = {
                store.save(prefs)
                renderPrefsChrome()
                syncAlarms()
            },
            onRequestPermissions = { promptAlarmPermissions() },
            hasAlarmPermissions = { checkAlarmPermissions() },
            onTestAzan = { mode -> scheduleTestAzan(mode, "Asr") }
        ).apply { visibility = View.GONE }

        mosquesView = MosquesView(
            context = this,
            onBack = { switchPage(PAGE_TODAY) },
            onRefresh = {
                val (lat, lon) = mosqueLoc ?: (prefs.lat to prefs.lon)
                loadNearbyMosques(lat, lon)
            },
            onRequestPrecise = { fetchPreciseLocationForMosques() },
            onOpenMaps = { lat, lon, label -> openGoogleMapsPlace(lat, lon, label) }
        ).apply { visibility = View.GONE }

        qiblaView = QiblaView(
            context = this,
            onBack = { switchPage(PAGE_TODAY) }
        ).apply { visibility = View.GONE }

        val match = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        rootFrame.addView(alarmsView, match)
        rootFrame.addView(mosquesView, match)
        rootFrame.addView(qiblaView, match)
    }

    private fun buildCountdownPill() {
        val d = { v: Float -> NoorTokens.dp(this, v) }
        pillDrawable = LiquidGlassDrawable.floatingPill(
            NoorTokens.dpF(this, 34f),
            NoorTokens.dpF(this, 1.1f)
        )
        pillDock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(d(22f), d(17f), d(22f), d(17f))
            background = pillDrawable
            elevation = NoorTokens.dpF(this@MainActivity, 18f)
            setOnClickListener {
                NoorMotion.haptic(this, "click")
                togglePill()
            }
        }
        NoorMotion.attachPressScale(pillDock, 0.965f)

        pillSummaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        pillPrimary = TextView(this).apply {
            text = "Loading"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = NoorTokens.FONT_MEDIUM
            gravity = Gravity.CENTER
        }
        pillCountdown = TextView(this).apply {
            text = "--"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = NoorTokens.FONT_MEDIUM
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            setPadding(0, d(2f), 0, 0)
        }
        pillSummaryRow.addView(pillPrimary)
        pillSummaryRow.addView(pillCountdown)

        pillDetails = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            alpha = 0f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(12f)
            }
        }
        val sep = View(this).apply {
            setBackgroundColor(0x2AD4AF37)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, d(1f)).apply {
                bottomMargin = d(10f)
            }
        }
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pillEndLabel = TextView(this).apply {
            text = "Current ends"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        pillEndValue = TextView(this).apply {
            text = "--:--"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = NoorTokens.FONT_MEDIUM
            fontFeatureSettings = "tnum"
        }
        row1.addView(pillEndLabel)
        row1.addView(pillEndValue)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(7f)
            }
        }
        pillNextLabel = TextView(this).apply {
            text = "Next starts"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        pillNextValue = TextView(this).apply {
            text = "--:--"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = NoorTokens.FONT_MEDIUM
            fontFeatureSettings = "tnum"
        }
        row2.addView(pillNextLabel)
        row2.addView(pillNextValue)

        pillDetails.addView(sep)
        pillDetails.addView(row1)
        pillDetails.addView(row2)

        pillDock.addView(pillSummaryRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        pillDock.addView(pillDetails)

        rootFrame.addView(
            pillDock,
            FrameLayout.LayoutParams(d(220f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = d(20f)
            }
        )
    }

    private fun buildExpressiveFabMenu() {
        val d = { v: Float -> NoorTokens.dp(this, v) }

        fabScrim = View(this).apply {
            setBackgroundColor(0x8F000000.toInt())
            visibility = View.GONE
            alpha = 0f
            setOnClickListener { setFabMenuOpen(false) }
        }
        rootFrame.addView(fabScrim, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        fabRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        fabQiblaItem = buildFabActionPill("Qibla", "⌖") { switchPage(PAGE_QIBLA) }
        fabMasjidItem = buildFabActionPill("Masjid", "⌂") { switchPage(PAGE_MOSQUES) }

        fabDrawable = LiquidGlassDrawable.fabSurface(
            NoorTokens.dpF(this, NoorTokens.RADIUS_FAB_REST),
            NoorTokens.dpF(this, 1.2f)
        )
        fabToggle = TextView(this).apply {
            text = "+"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            gravity = Gravity.CENTER
            contentDescription = "Open tools menu"
            background = fabDrawable
            elevation = NoorTokens.dpF(this@MainActivity, 14f)
            setOnClickListener {
                NoorMotion.haptic(this, "tick")
                setFabMenuOpen(!fabOpen)
            }
        }
        NoorMotion.attachPressScale(fabToggle, 0.92f)

        fabRoot.addView(fabQiblaItem, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = d(10f) })
        fabRoot.addView(fabMasjidItem, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = d(12f) })
        fabRoot.addView(fabToggle, LinearLayout.LayoutParams(d(56f), d(56f)))

        rootFrame.addView(
            fabRoot,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                rightMargin = d(18f)
                bottomMargin = d(20f)
            }
        )
    }

    private fun buildFabActionPill(label: String, glyph: String, onClick: () -> Unit): LinearLayout {
        val d = { v: Float -> NoorTokens.dp(this, v) }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            alpha = 0f
            setPadding(d(18f), d(7f), d(8f), d(7f))
            minimumHeight = d(48f)
            background = LiquidGlassDrawable.floatingPill(NoorTokens.dpF(this@MainActivity, 999f), NoorTokens.dpF(this@MainActivity, 1f))
            elevation = NoorTokens.dpF(this@MainActivity, 10f)
            setOnClickListener {
                NoorMotion.haptic(this, "click")
                onClick()
            }

            val tv = TextView(this@MainActivity).apply {
                text = label
                setTextColor(NoorTokens.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                typeface = NoorTokens.FONT_MEDIUM
                setPadding(0, 0, d(10f), 0)
            }
            val iconCircle = TextView(this@MainActivity).apply {
                text = glyph
                setTextColor(NoorTokens.GOLD_BRIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0x28D4AF37)
                }
                layoutParams = LinearLayout.LayoutParams(d(34f), d(34f))
            }
            addView(tv)
            addView(iconCircle)
            NoorMotion.attachPressScale(this, 0.95f)
        }
    }

    private fun buildLocationSheet() {
        sheet = LocationFiqhSheet(
            context = this,
            onAutoGps = { fetchApproximateLocation() },
            onCitySelected = { c ->
                prefs.lat = c.lat
                prefs.lon = c.lon
                prefs.city = c.name
                prefs.autoLocation = false
                store.save(prefs)
                renderPrefsChrome()
                ensure60DayCache(true)
            },
            onPrefsChanged = {
                store.save(prefs)
                renderPrefsChrome()
                ensure60DayCache(true)
            },
            onCheckUpdate = { checkForGitHubUpdate(true) }
        )
        rootFrame.addView(sheet, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun setFabMenuOpen(open: Boolean) {
        if (fabOpen == open) return
        fabOpen = open
        val dur = NoorMotion.duration(this, 260L)

        // Morph FAB corner radius between rounded-square (18dp) and circle (28dp)
        val fromR = NoorTokens.dpF(this, if (open) NoorTokens.RADIUS_FAB_REST else NoorTokens.RADIUS_FAB_OPEN)
        val toR = NoorTokens.dpF(this, if (open) NoorTokens.RADIUS_FAB_OPEN else NoorTokens.RADIUS_FAB_REST)
        if (NoorMotion.isReducedMotion(this)) {
            fabDrawable.setCornerRadius(toR)
            fabToggle.animate().cancel()
            fabToggle.rotation = if (open) 45f else 0f
            fabScrim.animate().cancel()
            fabScrim.visibility = if (open) View.VISIBLE else View.GONE
            fabScrim.alpha = if (open) 1f else 0f
            if (open) {
                animateFabItemIn(fabMasjidItem, 0L)
                animateFabItemIn(fabQiblaItem, 0L)
            } else {
                animateFabItemOut(fabMasjidItem)
                animateFabItemOut(fabQiblaItem)
            }
            return
        }
        ValueAnimator.ofFloat(fromR, toR).apply {
            duration = dur
            interpolator = NoorMotion.EXPRESSIVE_SPRING
            addUpdateListener { fabDrawable.setCornerRadius(it.animatedValue as Float) }
            start()
        }

        fabToggle.animate().cancel()
        fabToggle.animate()
            .rotation(if (open) 45f else 0f)
            .setDuration(dur)
            .setInterpolator(NoorMotion.EXPRESSIVE_SPRING)
            .start()

        fabScrim.animate().cancel()
        if (open) {
            fabScrim.visibility = View.VISIBLE
            fabScrim.animate().alpha(1f).setDuration(NoorMotion.duration(this, 180L)).start()
            // Choreographed non-uniform stagger (Masjid closer to FAB leads, Qibla follows)
            animateFabItemIn(fabMasjidItem, 25L)
            animateFabItemIn(fabQiblaItem, 65L)
        } else {
            fabScrim.animate().alpha(0f).setDuration(NoorMotion.duration(this, 150L))
                .withEndAction { fabScrim.visibility = View.GONE }.start()
            // Simultaneous exit (no reverse stagger)
            animateFabItemOut(fabMasjidItem)
            animateFabItemOut(fabQiblaItem)
        }
    }

    private fun animateFabItemIn(item: View, delayMs: Long) {
        item.animate().cancel()
        item.visibility = View.VISIBLE
        if (NoorMotion.isReducedMotion(this)) {
            item.alpha = 1f
            item.translationY = 0f
            item.scaleX = 1f
            item.scaleY = 1f
            return
        }
        item.alpha = 0f
        item.translationY = NoorTokens.dpF(this, 14f)
        item.scaleX = 0.85f
        item.scaleY = 0.85f
        item.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(delayMs)
            .setDuration(260L)
            .setInterpolator(NoorMotion.EXPRESSIVE_SPRING)
            .start()
    }

    private fun animateFabItemOut(item: View) {
        item.animate().cancel()
        if (NoorMotion.isReducedMotion(this)) {
            item.visibility = View.GONE
            return
        }
        item.animate()
            .alpha(0f)
            .translationY(NoorTokens.dpF(this, 10f))
            .scaleX(0.9f)
            .scaleY(0.9f)
            .setStartDelay(0L)
            .setDuration(140L)
            .setInterpolator(NoorMotion.STANDARD_EASE)
            .withEndAction { item.visibility = View.GONE }
            .start()
    }

    private fun togglePill() {
        pillExpanded = !pillExpanded
        val d = { v: Float -> NoorTokens.dp(this, v) }
        val lp = pillDock.layoutParams as FrameLayout.LayoutParams
        val startW = pillDock.width.takeIf { it > 0 } ?: d(220f)
        val targetW = if (pillExpanded) minOf(d(332f), resources.displayMetrics.widthPixels - d(40f)) else d(220f)

        if (NoorMotion.isReducedMotion(this)) {
            lp.width = targetW
            pillDock.layoutParams = lp
        } else {
            ValueAnimator.ofInt(startW, targetW).apply {
                duration = NoorMotion.duration(this@MainActivity, 300L)
                interpolator = NoorMotion.EXPRESSIVE_SPRING
                addUpdateListener {
                    lp.width = it.animatedValue as Int
                    pillDock.layoutParams = lp
                }
                start()
            }
        }

        if (pillExpanded) {
            pillSummaryRow.orientation = LinearLayout.HORIZONTAL
            pillPrimary.gravity = Gravity.START
            pillPrimary.setTextColor(NoorTokens.TEXT_PRIMARY)
            pillPrimary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            pillPrimary.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            pillCountdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)

            pillDetails.visibility = View.VISIBLE
            pillDetails.animate().cancel()
            pillDetails.animate()
                .alpha(1f)
                .setDuration(NoorMotion.duration(this, 220L))
                .setInterpolator(NoorMotion.STANDARD_EASE)
                .start()
        } else {
            pillSummaryRow.orientation = LinearLayout.VERTICAL
            pillPrimary.gravity = Gravity.CENTER
            pillPrimary.setTextColor(NoorTokens.TEXT_SECONDARY)
            pillPrimary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            pillPrimary.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            pillCountdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)

            pillDetails.animate().cancel()
            pillDetails.animate()
                .alpha(0f)
                .setDuration(NoorMotion.duration(this, 140L))
                .withEndAction { pillDetails.visibility = View.GONE }
                .start()
        }
    }

    private fun toggleDrawer() {
        drawerOpen = !drawerOpen
        drawerChevron.animate().cancel()
        drawerChevron.animate()
            .rotation(if (drawerOpen) 180f else 0f)
            .setDuration(NoorMotion.duration(this, 240L))
            .setInterpolator(NoorMotion.EXPRESSIVE_SPRING)
            .start()

        drawerList.animate().cancel()
        if (drawerOpen) {
            drawerList.visibility = View.VISIBLE
            drawerList.alpha = 0f
            drawerList.animate()
                .alpha(1f)
                .setDuration(NoorMotion.duration(this, 200L))
                .setInterpolator(NoorMotion.STANDARD_EASE)
                .start()

            if (!NoorMotion.isReducedMotion(this)) {
                // Non-uniform wave stagger capped well under 300ms total
                for (i in 0 until drawerList.childCount) {
                    val row = drawerList.getChildAt(i)
                    row.animate().cancel()
                    row.alpha = 0f
                    row.translationY = NoorTokens.dpF(this, 8f)
                    val delay = (i * 28L).coerceAtMost(140L)
                    row.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setStartDelay(delay)
                        .setDuration(220L)
                        .setInterpolator(NoorMotion.EXPRESSIVE_SPRING)
                        .start()
                }
            }
        } else {
            drawerList.animate()
                .alpha(0f)
                .setDuration(NoorMotion.duration(this, 150L))
                .withEndAction { drawerList.visibility = View.GONE }
                .start()
        }
    }

    private fun switchPage(page: Int) {
        NoorMotion.haptic(rootFrame, "click")
        setFabMenuOpen(false)
        currentPage = page

        val isToday = page == PAGE_TODAY
        val isAlarms = page == PAGE_ALARMS
        val isMosques = page == PAGE_MOSQUES
        val isQibla = page == PAGE_QIBLA

        todayScroll.visibility = if (isToday) View.VISIBLE else View.GONE
        alarmsView.visibility = if (isAlarms) View.VISIBLE else View.GONE
        mosquesView.visibility = if (isMosques) View.VISIBLE else View.GONE
        qiblaView.visibility = if (isQibla) View.VISIBLE else View.GONE
        fabRoot.visibility = if (isToday) View.VISIBLE else View.GONE
        pillDock.visibility = if (isToday) View.VISIBLE else View.GONE

        val activeView: View = when (page) {
            PAGE_ALARMS -> alarmsView
            PAGE_MOSQUES -> mosquesView
            PAGE_QIBLA -> qiblaView
            else -> todayScroll
        }
        NoorMotion.animatePageEnter(activeView)

        if (isAlarms) {
            val todayKey = PrayerCore.dateKey(Calendar.getInstance())
            alarmsView.bind(prefs, cache.days[todayKey])
        }

        if (isMosques) {
            openMosquesPage()
        } else {
            stopFineLocationUpdates()
        }

        if (isQibla) {
            val sensorOk = startCompassSensor()
            qiblaView.bind(prefs.lat, prefs.lon, prefs.city, sensorOk)
        } else {
            stopCompassSensor()
        }
    }

    private fun renderPrefsChrome() {
        cityLabel.text = prefs.city.ifBlank { "Select city" }
        alarmActiveDot.visibility = if (prefs.hasAnyActiveAlarm()) View.VISIBLE else View.GONE
    }

    private fun countCachedAhead(days: Map<String, PrayerCore.DayTimings>, now: Calendar): Int {
        var count = 0
        for (i in 0 until 62) {
            val c = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, i) }
            if (days.containsKey(PrayerCore.dateKey(c))) count++
        }
        return count
    }

    private fun ensure60DayCache(forceRefresh: Boolean) {
        val key = prefs.cacheKey()
        val now = Calendar.getInstance()
        val sameKey = cache.key == key
        val ahead = if (sameKey) countCachedAhead(cache.days, now) else 0

        if (!forceRefresh && sameKey && ahead >= 55) {
            statusBadge.text = "60d cached"
            renderTick()
            syncAlarms()
            return
        }

        statusBadge.text = "Syncing..."
        val baseDays = if (sameKey) PrayerCore.pruneOldDays(cache.days, now).toMutableMap() else mutableMapOf()
        val lat = prefs.lat
        val lon = prefs.lon
        val method = prefs.method
        val school = prefs.school

        NetworkClient.executor.execute {
            val fetched = NetworkClient.fetchThreeMonthsCalendar(lat, lon, method, school)
            handler.post {
                if (fetched != null && fetched.isNotEmpty()) {
                    baseDays.putAll(fetched)
                    cache = AppPrefs.PrayerCache(
                        key = key,
                        fetchedAt = System.currentTimeMillis(),
                        days = PrayerCore.pruneOldDays(baseDays, Calendar.getInstance())
                    )
                    store.saveCache(cache)
                    statusBadge.text = "60d cached"
                } else {
                    val fallbackCount = countCachedAhead(cache.days, Calendar.getInstance())
                    statusBadge.text = if (fallbackCount > 0) "Offline · ${fallbackCount}d" else "Offline"
                }
                renderTick()
                syncAlarms()
                if (currentPage == PAGE_ALARMS) {
                    alarmsView.bind(prefs, cache.days[PrayerCore.dateKey(Calendar.getInstance())])
                }
            }
        }
    }

    private fun startTicker() {
        stopTicker()
        val r = object : Runnable {
            override fun run() {
                renderTick()
                handler.postDelayed(this, 1000L)
            }
        }
        tickRunnable = r
        handler.post(r)
    }

    private fun stopTicker() {
        tickRunnable?.let { handler.removeCallbacks(it) }
        tickRunnable = null
    }

    private fun renderTick() {
        val now = Calendar.getInstance()
        val nowMs = now.timeInMillis
        val todayKey = PrayerCore.dateKey(now)
        val tom = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        val tomKey = PrayerCore.dateKey(tom)

        val todayTimings = cache.days[todayKey]
        val tomorrowTimings = cache.days[tomKey]

        if (todayTimings == null) {
            heroName.text = "Waiting for data"
            heroTime.text = "--:--"
            secondHeroName.text = "--"
            secondHeroTime.text = "--:--"
            pillPrimary.text = "Connect to cache"
            pillCountdown.text = "--"
            return
        }

        val state = PrayerCore.resolvePrayerViewState(nowMs, todayTimings, tomorrowTimings, now)

        // Dhuhr -> Asr <= 1h promotion rule reorders Second Hero above Hero smoothly
        if (state.secondHeroAbove) {
            if (heroStack.getChildAt(0) !== secondHeroCard) {
                heroStack.removeView(secondHeroCard)
                heroStack.addView(secondHeroCard, 0)
            }
        } else {
            if (heroStack.getChildAt(0) !== heroCard) {
                heroStack.removeView(heroCard)
                heroStack.addView(heroCard, 0)
            }
        }

        heroRole.text = state.hero.role
        heroName.text = state.hero.name
        heroTime.text = PrayerCore.formatTime(state.hero.timeMs, prefs.use24h)

        val progress = if (state.currentPrayer != null && state.hero.timeMs != null && state.currentEndMs != null) {
            val span = (state.currentEndMs - state.hero.timeMs).coerceAtLeast(1L)
            ((nowMs - state.hero.timeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        } else 0f
        heroProgressFill.scaleX = progress

        secondHeroRole.text = state.secondHero.role
        secondHeroName.text = state.secondHero.name
        secondHeroTime.text = PrayerCore.formatTime(state.secondHero.timeMs, prefs.use24h)

        // Drawer rows (rebuilt only when content signature changes to avoid per-second allocations)
        val sig = state.collapsedItems.joinToString("|") { "${it.key}:${it.timeMs}:${prefs.use24h}" }
        if (drawerList.tag != sig) {
            drawerList.tag = sig
            rebuildDrawerRows(state.collapsedItems)
        }

        if (state.currentPrayer != null && state.currentEndMs != null) {
            val remEnd = state.currentEndMs - nowMs
            pillPrimary.text = "${state.currentPrayer} ends in"
            pillCountdown.text = PrayerCore.formatDuration(remEnd)
            pillEndLabel.text = "${state.currentPrayer} ends (${state.currentEndName})"
            pillEndValue.text = PrayerCore.formatTime(state.currentEndMs, prefs.use24h)
        } else {
            val remNext = (state.nextPrayerMs ?: nowMs) - nowMs
            pillPrimary.text = "${state.nextPrayerName} starts in"
            pillCountdown.text = PrayerCore.formatDuration(remNext)
            pillEndLabel.text = "Fajr ended (Sunrise)"
            pillEndValue.text = PrayerCore.formatTime(state.timestamps["Sunrise"], prefs.use24h)
        }

        val remNextStart = state.nextPrayerMs?.let { PrayerCore.formatDuration(it - nowMs) } ?: "--"
        pillNextLabel.text = "${state.nextPrayerName} starts"
        pillNextValue.text = "${PrayerCore.formatTime(state.nextPrayerMs, prefs.use24h)} · $remNextStart"
    }

    private fun rebuildDrawerRows(items: List<PrayerCore.DrawerItem>) {
        val d = { v: Float -> NoorTokens.dp(this, v) }
        drawerList.removeAllViews()
        for (item in items) {
            val isSpecial = item.key == "Sunrise" || item.key == "LastThird"
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(d(18f), d(13f), d(18f), d(13f))
                background = GradientDrawable().apply {
                    cornerRadius = d(18f).toFloat()
                    setColor(if (isSpecial) 0x0DD4AF37 else 0x07FFFFFF)
                    setStroke(d(1f), if (isSpecial) 0x38D4AF37 else 0x10FFFFFF)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = d(8f)
                }
            }
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val nameTv = TextView(this).apply {
                text = item.name
                setTextColor(NoorTokens.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = NoorTokens.FONT_MEDIUM
            }
            val noteTv = TextView(this).apply {
                text = item.note
                setTextColor(NoorTokens.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            left.addView(nameTv)
            left.addView(noteTv)

            val timeTv = TextView(this).apply {
                text = PrayerCore.formatTime(item.timeMs, prefs.use24h)
                setTextColor(if (isSpecial) NoorTokens.GOLD_BRIGHT else NoorTokens.TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                fontFeatureSettings = "tnum"
            }
            row.addView(left)
            row.addView(timeTv)
            drawerList.addView(row)
        }
    }

    private fun openMosquesPage() {
        val (lat, lon) = mosqueLoc ?: (prefs.lat to prefs.lon)
        mosquesView.setUse24h(prefs.use24h)
        val hasFine = hasFineLocationPermission()
        mosquesView.setPreciseBannerVisible(!hasFine)

        val cached = store.loadMosquesCache(lat, lon)
        if (!cached.isNullOrEmpty()) {
            mosquesView.renderMosques(cached)
        } else {
            mosquesView.showGhosts(5)
        }

        if (hasFine) {
            mosquesView.setStatus("Locking precise GPS...")
            fetchPreciseLocationForMosques()
        } else {
            loadNearbyMosques(lat, lon)
        }
    }

    private fun loadNearbyMosques(lat: Double, lon: Double) {
        mosquesView.setStatus("Searching 5 free sources...")
        NetworkClient.fetchNearbyMosquesProgressive(
            lat = lat,
            lon = lon,
            onPartial = { list, done, total ->
                handler.post {
                    mosquesView.renderMosques(list)
                    store.saveMosquesCache(lat, lon, list)
                    mosquesView.setStatus("Found ${list.size} mosques ($done/$total sources)")
                }
            },
            onComplete = { finalList ->
                handler.post {
                    mosquesView.renderMosques(finalList)
                    if (finalList.isNotEmpty()) {
                        store.saveMosquesCache(lat, lon, finalList)
                        mosquesView.setStatus("${finalList.size} mosques nearby")
                    } else {
                        mosquesView.setStatus("No mosques found")
                    }
                }
            }
        )
    }

    private fun openGoogleMapsPlace(lat: Double, lon: Double, label: String) {
        if (lat.isNaN() || lon.isNaN()) return
        val safeLabel = label.trim().ifEmpty { "Masjid" }
        val geoUri = Uri.parse("geo:$lat,$lon?q=${Uri.encode(safeLabel)}")
        val mapsIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            setPackage("com.google.android.apps.maps")
        }
        if (mapsIntent.resolveActivity(packageManager) != null) {
            runCatching { startActivity(mapsIntent) }
            return
        }
        val webUri = Uri.parse(
            "https://www.google.com/maps/search/?api=1&query=${Uri.encode(safeLabel)}&center=$lat,$lon"
        )
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, webUri)) }
    }

    // Location & Permissions
    private fun fetchApproximateLocation() {
        try {
            if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOCATION)
                return
            }
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .filter { lm.allProviders.contains(it) && runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }

            var best: Location? = null
            for (p in providers) {
                val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
                if (loc != null && (best == null || loc.time > best.time)) best = loc
            }
            if (best != null) {
                deliverApproxLocation(best)
                return
            }
            val active = providers.firstOrNull() ?: run {
                statusBadge.text = "Manual"
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lm.getCurrentLocation(active, CancellationSignal(), mainExecutor) { loc ->
                    if (loc != null) deliverApproxLocation(loc)
                    else statusBadge.text = "Manual"
                }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(active, object : LocationListener {
                    override fun onLocationChanged(location: Location) = deliverApproxLocation(location)
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) { statusBadge.text = "Manual" }
                }, mainLooper)
            }
        } catch (_: Throwable) {
            statusBadge.text = "Manual"
        }
    }

    private fun deliverApproxLocation(loc: Location) {
        NetworkClient.executor.execute {
            var city = ""
            try {
                @Suppress("DEPRECATION")
                val list = Geocoder(this, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)
                if (!list.isNullOrEmpty()) {
                    val addr = list[0]
                    city = addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: ""
                }
            } catch (_: Exception) {
            }
            handler.post {
                prefs.lat = loc.latitude
                prefs.lon = loc.longitude
                prefs.city = city.ifBlank {
                    String.format(Locale.US, "%.2f°, %.2f°", loc.latitude, loc.longitude)
                }
                prefs.autoLocation = true
                store.save(prefs)
                renderPrefsChrome()
                ensure60DayCache(true)
            }
        }
    }

    private fun hasFineLocationPermission(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun fetchPreciseLocationForMosques() {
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
            val active = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .firstOrNull { lm.allProviders.contains(it) && runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
                ?: run {
                    mosquesView.setPreciseBannerVisible(true, "GPS unavailable")
                    return
                }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                fineLocationCancel = signal
                lm.getCurrentLocation(active, signal, mainExecutor) { loc ->
                    fineLocationCancel = null
                    val target = loc ?: runCatching { lm.getLastKnownLocation(active) }.getOrNull()
                    if (target != null) {
                        mosqueLoc = target.latitude to target.longitude
                        mosquesView.setPreciseBannerVisible(false)
                        loadNearbyMosques(target.latitude, target.longitude)
                    } else {
                        mosquesView.setPreciseBannerVisible(true, "Could not lock GPS")
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        fineLocationListener = null
                        mosqueLoc = location.latitude to location.longitude
                        mosquesView.setPreciseBannerVisible(false)
                        loadNearbyMosques(location.latitude, location.longitude)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                fineLocationListener = listener
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(active, listener, mainLooper)
            }
        } catch (_: Throwable) {
            mosquesView.setPreciseBannerVisible(true, "Precise location unavailable")
        }
    }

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

    // Compass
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

    // Alarms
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

    private fun scheduleTestAzan(soundMode: String, prayerName: String): Long {
        val triggerAt = System.currentTimeMillis() + 60_000L
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val mode = if (soundMode == "off") "10sec" else soundMode
        val intent = Intent(this, AzanAlarmReceiver::class.java).apply {
            putExtra("prayerName", prayerName.ifBlank { "Asr" })
            putExtra("timeLabel", "1 min test")
            putExtra("soundMode", mode)
        }
        val pi = PendingIntent.getBroadcast(
            this, 199, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExactOrFallback(am, triggerAt, pi)
        return triggerAt
    }

    private fun syncAlarms() {
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (i in 0 until 5) {
            val pi = PendingIntent.getBroadcast(
                this, 100 + i,
                Intent(this, AzanAlarmReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pi)
        }

        if (prefs.sound == "off") return
        val now = Calendar.getInstance()
        val nowMs = now.timeInMillis
        val tom = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        val todayTimings = cache.days[PrayerCore.dateKey(now)]
        val tomTimings = cache.days[PrayerCore.dateKey(tom)]

        PrayerCore.PRAYER_ORDER.forEachIndexed { idx, name ->
            if (prefs.alarms[name] != true) return@forEachIndexed
            val custom = prefs.customTimes[name].orEmpty()
            val triggerAt: Long? = if (custom.isNotEmpty()) {
                var t = PrayerCore.parseAladhanTime(custom, now)
                if (t != null && t <= nowMs) t = PrayerCore.parseAladhanTime(custom, tom)
                t
            } else {
                var t = todayTimings?.let { PrayerCore.parseAladhanTime(it.get(name), now) }
                if (t != null && t <= nowMs && tomTimings != null) {
                    t = PrayerCore.parseAladhanTime(tomTimings.get(name), tom)
                }
                t
            }
            if (triggerAt == null || triggerAt <= nowMs) return@forEachIndexed

            val intent = Intent(this, AzanAlarmReceiver::class.java).apply {
                putExtra("prayerName", name)
                putExtra("timeLabel", PrayerCore.formatTime(triggerAt, prefs.use24h))
                putExtra("soundMode", prefs.sound)
            }
            val pi = PendingIntent.getBroadcast(
                this, 100 + idx, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            scheduleExactOrFallback(am, triggerAt, pi)
        }
    }

    private fun scheduleExactOrFallback(am: AlarmManager, triggerAt: Long, pi: PendingIntent) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
        if (canExact) {
            val showPi = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showPi), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    // Strict HTTPS GitHub Auto-Updater
    private fun installedVersion(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.2.5"
    }.getOrDefault("1.2.5")

    private fun checkForGitHubUpdate(manual: Boolean) {
        val current = installedVersion()
        sheet.setUpdateStatus(if (manual) "Checking GitHub..." else "Version $current")
        NetworkClient.executor.execute {
            val info = NetworkClient.checkLatestUpdate()
            handler.post {
                if (info != null && PrayerCore.compareVersions(info.version, current) > 0) {
                    availableUpdate = info
                    updateBanner.visibility = View.VISIBLE
                    updateBannerText.text = "Update available · v${info.version}"
                    updateInstallBtn.isEnabled = true
                    updateInstallBtn.text = "Update"
                    sheet.setUpdateStatus("v${info.version} available (current v$current)")
                } else {
                    availableUpdate = null
                    updateBanner.visibility = View.GONE
                    sheet.setUpdateStatus(
                        if (info == null && manual) "Could not reach GitHub (v$current)"
                        else "Up to date (v$current)"
                    )
                }
            }
        }
    }

    private fun isTrustedUpdateHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase(Locale.US)
        return h == "github.com" || h.endsWith(".github.com") || h.endsWith(".githubusercontent.com")
    }

    private fun startUpdateDownload() {
        val info = availableUpdate ?: return
        if (updateDownloading) return
        if (!info.apkUrl.startsWith(NetworkClient.TRUSTED_RELEASE_PREFIX) ||
            !info.apkUrl.lowercase(Locale.US).endsWith(".apk")
        ) {
            updateBannerText.text = "Untrusted update URL"
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            updateBannerText.text = "Allow 'Install unknown apps' to update"
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(intent) }
            return
        }

        updateDownloading = true
        updateInstallBtn.isEnabled = false
        updateBannerText.text = "Starting download..."

        NetworkClient.executor.execute {
            var conn: HttpURLConnection? = null
            try {
                var currentUrl = URL(info.apkUrl)
                var redirects = 0
                while (true) {
                    if (currentUrl.protocol != "https" || !isTrustedUpdateHost(currentUrl.host)) {
                        throw SecurityException("Blocked redirect host")
                    }
                    conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "IslamTimesUpdater/${installedVersion()}")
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
                    if (code != HttpURLConnection.HTTP_OK) throw IllegalStateException("HTTP $code")
                    break
                }

                val totalBytes = conn!!.contentLengthLong
                if (totalBytes > MAX_APK_BYTES) throw IllegalStateException("APK too large")

                val dir = File(cacheDir, ApkFileProvider.UPDATE_DIR).apply { mkdirs() }
                val outFile = File(dir, ApkFileProvider.APK_FILE_NAME)
                var downloaded = 0L
                var lastPct = -1

                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            downloaded += n
                            if (downloaded > MAX_APK_BYTES) {
                                outFile.delete()
                                throw IllegalStateException("APK size limit exceeded")
                            }
                            output.write(buf, 0, n)
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    handler.post {
                                        updateBannerText.text = "Downloading update... $pct%"
                                        updateInstallBtn.text = "$pct%"
                                    }
                                }
                            }
                        }
                    }
                }

                // Verify ZIP/APK magic bytes (PK\x03\x04) and minimum size
                if (outFile.length() < 10_000L) {
                    outFile.delete()
                    throw IllegalStateException("Incomplete APK")
                }
                val magic = ByteArray(4)
                FileInputStream(outFile).use { it.read(magic) }
                if (magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte() ||
                    magic[2] != 0x03.toByte() || magic[3] != 0x04.toByte()
                ) {
                    outFile.delete()
                    throw IllegalStateException("Invalid APK file")
                }

                handler.post {
                    updateBannerText.text = "v${info.version} ready to install"
                    updateInstallBtn.isEnabled = true
                    updateInstallBtn.text = "Install"
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(ApkFileProvider.apkUri(), "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { startActivity(installIntent) }
                        .onFailure { updateBannerText.text = "Could not launch installer" }
                }
            } catch (e: Exception) {
                handler.post {
                    updateBannerText.text = "Update failed: ${e.message ?: "Try again"}"
                    updateInstallBtn.isEnabled = true
                    updateInstallBtn.text = "Retry"
                }
            } finally {
                conn?.disconnect()
                updateDownloading = false
            }
        }
    }

    // Edge-to-edge & Insets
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

    private fun applyWindowInsetsListener() {
        rootFrame.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sys = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars() or
                        android.view.WindowInsets.Type.displayCutout()
                )
                topInsetPx = sys.top
                bottomInsetPx = sys.bottom
            } else {
                @Suppress("DEPRECATION")
                topInsetPx = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottomInsetPx = insets.systemWindowInsetBottom
            }

            val d = { v: Float -> NoorTokens.dp(this, v) }
            todayCol.setPadding(d(20f), topInsetPx + d(12f), d(20f), bottomInsetPx + d(132f))
            (pillDock.layoutParams as? FrameLayout.LayoutParams)?.let {
                it.bottomMargin = bottomInsetPx + d(18f)
                pillDock.layoutParams = it
            }
            (fabRoot.layoutParams as? FrameLayout.LayoutParams)?.let {
                it.bottomMargin = bottomInsetPx + d(18f)
                fabRoot.layoutParams = it
            }
            alarmsView.applySafeInsets(topInsetPx, bottomInsetPx)
            mosquesView.applySafeInsets(topInsetPx, bottomInsetPx)
            qiblaView.applySafeInsets(topInsetPx, bottomInsetPx)
            sheet.applySafeInsets(bottomInsetPx)
            insets
        }
        rootFrame.requestApplyInsets()
    }

    // AGSL Liquid Refraction
    private fun startShaderLoop() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || runtimeShader == null) return
        if (!isAnimatingShader) {
            isAnimatingShader = true
            choreographer.postFrameCallback(shaderFrameCallback)
        }
    }

    private fun applyAgslEffect() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val shader = runtimeShader ?: return
        val w = rootFrame.width.toFloat()
        val h = rootFrame.height.toFloat()
        if (w <= 0f || h <= 0f) return

        try {
            shader.setFloatUniform("resolution", w, h)
            shader.setFloatUniform("scrollVelocity", scrollVelocity.coerceIn(-1.2f, 1.2f))
            shader.setFloatUniform("touchPos", touchX, touchY)
            shader.setFloatUniform("touchStrength", touchStrength)
            rootFrame.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "composable"))
        } catch (_: Throwable) {
            runtimeShader = null
            rootFrame.setRenderEffect(null)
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
                statusBadge.text = "Manual"
            }
        } else if (requestCode == REQ_FINE_LOCATION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                fetchPreciseLocationForMosques()
            } else {
                mosquesView.setPreciseBannerVisible(true, "Precise location denied")
            }
        } else if (requestCode == REQ_NOTIF) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                if (!am.canScheduleExactAlarms()) promptAlarmPermissions()
            }
            alarmsView.refreshPermissions()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            sheet.isShowing() -> sheet.close()
            fabOpen -> setFabMenuOpen(false)
            currentPage != PAGE_TODAY -> switchPage(PAGE_TODAY)
            else -> super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        alarmsView.refreshPermissions()
        if (currentPage == PAGE_QIBLA) startCompassSensor()
        startTicker()
    }

    override fun onPause() {
        stopTicker()
        stopFineLocationUpdates()
        stopCompassSensor()
        super.onPause()
    }

    override fun onDestroy() {
        stopTicker()
        stopFineLocationUpdates()
        stopCompassSensor()
        choreographer.removeFrameCallback(shaderFrameCallback)
        super.onDestroy()
    }

    companion object {
        private const val PAGE_TODAY = 0
        private const val PAGE_ALARMS = 1
        private const val PAGE_MOSQUES = 2
        private const val PAGE_QIBLA = 3

        private const val REQ_LOCATION = 1001
        private const val REQ_NOTIF = 1002
        private const val REQ_FINE_LOCATION = 1003
        private const val MAX_APK_BYTES = 50L * 1024L * 1024L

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

                float edgeY = abs(uv.y - 0.5) * 2.0;
                float edgeCurve = edgeY * edgeY;
                coord.x += (uv.x - 0.5) * scrollVelocity * 24.0 * edgeCurve;
                coord.y += (uv.y - 0.5) * abs(scrollVelocity) * 14.0 * edgeCurve;

                float blurRadius = abs(scrollVelocity) * 1.8 * edgeCurve;
                if (touchStrength > 0.001) {
                    float2 delta = coord - touchPos;
                    float dist = length(delta);
                    float radius = 165.0;
                    if (dist < radius && dist > 0.001) {
                        float norm = dist / radius;
                        float lens = (1.0 - norm * norm) * touchStrength;
                        float factor = (norm < 0.72) ? (-0.14 * lens) : (0.18 * lens * (norm - 0.72));
                        coord += delta * factor;
                        blurRadius += 2.2 * lens * norm;
                    }
                }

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
