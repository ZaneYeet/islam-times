package com.noor.prayer.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.noor.prayer.core.PrayerCore
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure Kotlin Qibla Finder screen with KiswahCompassView,
 * alignment status pill, degree/cardinal & distance readout, and bottom-left return button.
 */
class QiblaView(
    context: Context,
    private val onBack: () -> Unit
) : FrameLayout(context) {

    private val cityBadge: TextView
    private val statusPill: TextView
    private val compassView: KiswahCompassView
    private val bearingText: TextView
    private val distanceText: TextView
    private val hintText: TextView
    private val contentCol: LinearLayout

    private var qiblaBearingDeg = 0.0
    private var currentHeadingDeg: Double? = null
    private var wasAligned = false

    init {
        val d = { v: Float -> NoorTokens.dp(context, v) }

        contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(d(20f), d(12f), d(20f), d(96f))
        }

        // Top bar
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val title = TextView(context).apply {
            text = "Qibla Finder"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = NoorTokens.FONT_MEDIUM
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        cityBadge = TextView(context).apply {
            text = "--"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(d(12f), d(6f), d(12f), d(6f))
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), NoorTokens.BORDER_QUIET)
            }
        }
        topBar.addView(title)
        topBar.addView(cityBadge)
        contentCol.addView(topBar)

        // Status Pill
        statusPill = TextView(context).apply {
            text = "Calibrating compass..."
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(16f), d(8f), d(16f), d(8f))
            background = statusPillBg(false)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(26f)
            }
        }
        contentCol.addView(statusPill)

        // Compass
        compassView = KiswahCompassView(context).apply {
            layoutParams = LinearLayout.LayoutParams(d(308f), d(308f)).apply {
                topMargin = d(24f)
            }
        }
        contentCol.addView(compassView)

        // Bearing Readout
        bearingText = TextView(context).apply {
            text = "--°"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 42f)
            typeface = NoorTokens.FONT_LIGHT
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(20f)
            }
        }
        contentCol.addView(bearingText)

        distanceText = TextView(context).apply {
            text = "-- km to Makkah"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(4f)
            }
        }
        contentCol.addView(distanceText)

        hintText = TextView(context).apply {
            text = "Hold your phone flat and rotate until the gold pointer meets the top notch."
            setTextColor(NoorTokens.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.35f)
            layoutParams = LinearLayout.LayoutParams(d(290f), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = d(18f)
            }
        }
        contentCol.addView(hintText)

        addView(contentCol, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // Bottom-left return button
        val backFab = TextView(context).apply {
            text = "‹"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            gravity = Gravity.CENTER
            contentDescription = "Return to home"
            background = LiquidGlassDrawable.floatingPill(NoorTokens.dpF(context, 999f), NoorTokens.dpF(context, 1f))
            elevation = NoorTokens.dpF(context, 10f)
            setOnClickListener {
                NoorMotion.haptic(this, "click")
                onBack()
            }
        }
        NoorMotion.attachPressScale(backFab, 0.92f)
        addView(backFab, LayoutParams(d(50f), d(50f), Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = d(18f)
            bottomMargin = d(22f)
        })
    }

    fun applySafeInsets(topPx: Int, bottomPx: Int) {
        val d = { v: Float -> NoorTokens.dp(context, v) }
        contentCol.setPadding(d(20f), topPx + d(12f), d(20f), bottomPx + d(96f))
        val back = getChildAt(1)
        (back.layoutParams as? LayoutParams)?.let { lp ->
            lp.bottomMargin = bottomPx + d(22f)
            back.layoutParams = lp
        }
    }

    fun bind(lat: Double, lon: Double, city: String, sensorAvailable: Boolean) {
        qiblaBearingDeg = PrayerCore.computeQiblaBearing(lat, lon)
        val distKm = PrayerCore.computeKaabaDistanceKm(lat, lon).roundToInt()
        cityBadge.text = city.ifBlank { "Current" }
        bearingText.text = "${qiblaBearingDeg.roundToInt()}° ${PrayerCore.compassDirLabel(qiblaBearingDeg)}"
        distanceText.text = String.format(Locale.US, "%,d km to Makkah", distKm)
        wasAligned = false
        currentHeadingDeg = null
        compassView.updateAngles(0f, qiblaBearingDeg.toFloat(), false)

        if (!sensorAvailable) {
            statusPill.text = "No compass sensor"
            statusPill.setTextColor(NoorTokens.TEXT_SECONDARY)
            statusPill.background = statusPillBg(false)
            hintText.text = "Face the bearing shown above relative to true north."
        } else {
            statusPill.text = "Rotate to align"
            statusPill.setTextColor(NoorTokens.TEXT_SECONDARY)
            statusPill.background = statusPillBg(false)
            hintText.text = "Hold your phone flat and rotate until the gold pointer meets the top notch."
        }
    }

    fun onHeading(rawDeg: Float) {
        val prev = currentHeadingDeg
        val smoothed = if (prev == null) {
            rawDeg.toDouble()
        } else {
            prev + PrayerCore.shortestAngleDelta(prev, rawDeg.toDouble()) * 0.25
        }
        currentHeadingDeg = smoothed

        val diff = PrayerCore.shortestAngleDelta(smoothed, qiblaBearingDeg)
        val absDiff = abs(diff)
        val aligned = absDiff <= 5.0

        if (aligned && !wasAligned) {
            NoorMotion.haptic(this, "confirm")
        }
        wasAligned = aligned

        statusPill.text = if (aligned) {
            "Aligned with Qibla"
        } else {
            "Turn ${absDiff.roundToInt()}° ${if (diff > 0) "right" else "left"}"
        }
        statusPill.setTextColor(if (aligned) NoorTokens.GOLD_BRIGHT else NoorTokens.TEXT_SECONDARY)
        statusPill.background = statusPillBg(aligned)

        compassView.updateAngles(smoothed.toFloat(), qiblaBearingDeg.toFloat(), aligned)
    }

    private fun statusPillBg(aligned: Boolean): GradientDrawable = GradientDrawable().apply {
        cornerRadius = NoorTokens.dpF(context, 999f)
        if (aligned) {
            setColor(0x33D4AF37)
            setStroke(NoorTokens.dp(context, 1f), NoorTokens.GOLD)
        } else {
            setColor(NoorTokens.SURFACE_TONAL)
            setStroke(NoorTokens.dp(context, 1f), NoorTokens.BORDER_QUIET)
        }
    }
}
