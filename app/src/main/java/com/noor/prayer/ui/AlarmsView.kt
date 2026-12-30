package com.noor.prayer.ui

import android.app.TimePickerDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.noor.prayer.UserPrefs
import com.noor.prayer.core.PrayerCore
import java.util.Calendar
import java.util.Locale

/**
 * Pure Kotlin Prayer Alarms screen with M3 Expressive switches,
 * segmented Azan sound picker, per-prayer Auto/Custom time chips, and Test 1m button.
 */
class AlarmsView(
    context: Context,
    private val onBack: () -> Unit,
    private val onPrefsChanged: () -> Unit,
    private val onRequestPermissions: () -> Unit,
    private val hasAlarmPermissions: () -> Boolean,
    private val onTestAzan: (String) -> Long?
) : ScrollView(context) {

    private val contentCol: LinearLayout
    private val permBanner: LinearLayout
    private val soundSegRow: LinearLayout
    private val soundHint: TextView
    private val testStatusBar: TextView
    private val alarmList: LinearLayout

    private val soundButtons = mutableMapOf<String, TextView>()
    private var prefsRef: UserPrefs? = null
    private var todayTimingsRef: PrayerCore.DayTimings? = null

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        val d = { v: Float -> NoorTokens.dp(context, v) }

        contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(20f), d(12f), d(20f), d(40f))
        }

        // Top bar
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backBtn = TextView(context).apply {
            text = "‹ Today"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(14f), d(10f), d(16f), d(10f))
            minHeight = d(44f)
            gravity = Gravity.CENTER
            background = LiquidGlassDrawable.chromePill(NoorTokens.dpF(context, 999f), NoorTokens.dpF(context, 1f))
            setOnClickListener {
                NoorMotion.haptic(this, "click")
                onBack()
            }
        }
        NoorMotion.attachPressScale(backBtn, 0.96f)

        val title = TextView(context).apply {
            text = "Prayer Alarms"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = NoorTokens.FONT_MEDIUM
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val testBtn = TextView(context).apply {
            text = "Test 1m"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(14f), d(10f), d(14f), d(10f))
            minHeight = d(40f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x28D4AF37)
                setStroke(d(1f), NoorTokens.GOLD)
            }
            setOnClickListener {
                NoorMotion.haptic(this, "confirm")
                val p = prefsRef ?: return@setOnClickListener
                if (!hasAlarmPermissions()) {
                    onRequestPermissions()
                    testStatusBar.visibility = View.VISIBLE
                    testStatusBar.text = "Grant permission, then tap Test 1m again."
                    return@setOnClickListener
                }
                val triggerAt = onTestAzan(p.sound)
                if (triggerAt != null) {
                    testStatusBar.visibility = View.VISIBLE
                    testStatusBar.text = "Test alarm set for ${PrayerCore.formatTime(triggerAt, p.use24h)} (in 1 min)"
                }
            }
        }
        NoorMotion.attachPressScale(testBtn, 0.95f)

        topBar.addView(backBtn)
        topBar.addView(title)
        topBar.addView(testBtn)
        contentCol.addView(topBar)

        // Permission banner
        permBanner = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(14f), d(12f), d(14f), d(12f))
            background = GradientDrawable().apply {
                cornerRadius = d(18f).toFloat()
                setColor(0x1AD4AF37)
                setStroke(d(1f), 0x59D4AF37)
            }
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(18f)
            }
        }
        val permText = TextView(context).apply {
            text = "Allow exact alarms & notifications so Azan rings on time"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = d(10f)
            }
        }
        val allowBtn = TextView(context).apply {
            text = "Allow"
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
                NoorMotion.haptic(this, "click")
                onRequestPermissions()
            }
        }
        permBanner.addView(permText)
        permBanner.addView(allowBtn)
        contentCol.addView(permBanner)

        // Sound Card
        val soundCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(16f), d(16f), d(16f), d(14f))
            background = GradientDrawable().apply {
                cornerRadius = d(26f).toFloat()
                setColor(NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), NoorTokens.BORDER_QUIET)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(18f)
            }
        }
        val soundLabel = TextView(context).apply {
            text = "Azan Sound"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(d(2f), 0, 0, d(8f))
        }
        soundSegRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(d(4f), d(4f), d(4f), d(4f))
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x0AFFFFFF)
                setStroke(d(1f), 0x16FFFFFF)
            }
        }
        val modes = listOf(
            "off" to "Off",
            "full" to "Full",
            "10sec" to "10s",
            "takbir" to "2× Takbir",
            "tts" to "Voice"
        )
        for ((key, label) in modes) {
            val btn = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = NoorTokens.FONT_MEDIUM
                minHeight = d(38f)
                setPadding(d(4f), 0, d(4f), 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    val p = prefsRef ?: return@setOnClickListener
                    NoorMotion.haptic(this, "tick")
                    p.sound = key
                    if (key != "off" && !hasAlarmPermissions()) {
                        onRequestPermissions()
                    }
                    onPrefsChanged()
                    render()
                }
            }
            NoorMotion.attachPressScale(btn, 0.96f)
            soundButtons[key] = btn
            soundSegRow.addView(btn)
        }
        soundHint = TextView(context).apply {
            text = "Off by default. Choose real Adhan or Voice TTS."
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(d(4f), d(10f), d(4f), 0)
        }
        soundCard.addView(soundLabel)
        soundCard.addView(soundSegRow)
        soundCard.addView(soundHint)
        contentCol.addView(soundCard)

        // Test status bar
        testStatusBar = TextView(context).apply {
            visibility = View.GONE
            gravity = Gravity.CENTER
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(d(14f), d(10f), d(14f), d(10f))
            background = GradientDrawable().apply {
                cornerRadius = d(16f).toFloat()
                setColor(0x1FD4AF37)
                setStroke(d(1f), 0x4DD4AF37)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(14f)
            }
        }
        contentCol.addView(testStatusBar)

        // Alarms list
        alarmList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(16f)
            }
        }
        contentCol.addView(alarmList)

        addView(contentCol, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun applySafeInsets(topPx: Int, bottomPx: Int) {
        val d = { v: Float -> NoorTokens.dp(context, v) }
        contentCol.setPadding(d(20f), topPx + d(12f), d(20f), bottomPx + d(40f))
    }

    fun bind(prefs: UserPrefs, todayTimings: PrayerCore.DayTimings?) {
        prefsRef = prefs
        todayTimingsRef = todayTimings
        render()
    }

    fun refreshPermissions() {
        permBanner.visibility = if (hasAlarmPermissions()) View.GONE else View.VISIBLE
    }

    private fun render() {
        val prefs = prefsRef ?: return
        val d = { v: Float -> NoorTokens.dp(context, v) }
        refreshPermissions()

        for ((key, btn) in soundButtons) {
            val active = prefs.sound == key
            btn.setTextColor(if (active) NoorTokens.GOLD_BRIGHT else NoorTokens.TEXT_SECONDARY)
            btn.background = if (active) GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x38D4AF37)
                setStroke(d(1f), 0x60D4AF37)
            } else null
        }

        soundHint.text = when (prefs.sound) {
            "full" -> "Plays the full recited Adhan."
            "10sec" -> "Plays the opening 10 seconds of the Adhan."
            "takbir" -> "Plays the opening Allahu Akbar twice."
            "tts" -> "Speaks e.g. 'Asr time. Asr time.' using your phone's voice."
            else -> "Alarms are off. Select a sound mode to enable prayer alarms."
        }

        val now = Calendar.getInstance()
        alarmList.removeAllViews()
        for (name in PrayerCore.PRAYER_ORDER) {
            val enabled = prefs.alarms[name] == true
            val customVal = prefs.customTimes[name].orEmpty()
            val isCustom = customVal.isNotEmpty()
            val autoMs = todayTimingsRef?.let { PrayerCore.parseAladhanTime(it.get(name), now) }
            val autoLabel = PrayerCore.formatTime(autoMs, prefs.use24h)
            val cardActive = enabled && prefs.sound != "off"

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(d(18f), d(16f), d(18f), d(16f))
                background = GradientDrawable().apply {
                    cornerRadius = d(24f).toFloat()
                    setColor(if (cardActive) 0x0FD4AF37 else NoorTokens.SURFACE_TONAL)
                    setStroke(d(1f), if (cardActive) 0x59D4AF37 else NoorTokens.BORDER_QUIET)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = d(10f)
                }
            }

            // Top row: Name + subtitle + switch
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val info = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(context).apply {
                text = name
                setTextColor(NoorTokens.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                typeface = NoorTokens.FONT_MEDIUM
            }
            val sub = TextView(context).apply {
                text = if (isCustom) "Custom · $customVal (Prayer $autoLabel)" else "Prayer time · $autoLabel"
                setTextColor(NoorTokens.TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                fontFeatureSettings = "tnum"
            }
            info.addView(title)
            info.addView(sub)

            val switchView = buildExpressiveSwitch(enabled) {
                NoorMotion.haptic(card, "confirm")
                val next = !(prefs.alarms[name] ?: false)
                prefs.alarms[name] = next
                if (next && prefs.sound == "off") {
                    prefs.sound = "10sec"
                }
                if (next && !hasAlarmPermissions()) {
                    onRequestPermissions()
                }
                onPrefsChanged()
                render()
            }
            top.addView(info)
            top.addView(switchView)

            // Controls row: Auto / Custom chips + time picker button
            val controls = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = d(12f)
                }
            }

            val autoChip = buildMiniChip("Auto", !isCustom) {
                NoorMotion.haptic(card, "tick")
                prefs.customTimes[name] = ""
                onPrefsChanged()
                render()
            }
            val customChip = buildMiniChip("Custom", isCustom) {
                NoorMotion.haptic(card, "tick")
                val existing = prefs.customTimes[name].orEmpty()
                val fallback = existing.ifBlank { todayTimingsRef?.get(name)?.take(5) ?: "05:30" }
                openTimePicker(name, fallback, prefs)
            }
            controls.addView(autoChip)
            controls.addView(customChip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = d(6f)
            })

            if (isCustom) {
                val spacer = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                }
                val timeBtn = TextView(context).apply {
                    text = customVal
                    setTextColor(NoorTokens.GOLD_BRIGHT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    fontFeatureSettings = "tnum"
                    setPadding(d(12f), d(7f), d(12f), d(7f))
                    background = GradientDrawable().apply {
                        cornerRadius = d(12f).toFloat()
                        setColor(0xA6000000.toInt())
                        setStroke(d(1f), NoorTokens.BORDER_SUBTLE)
                    }
                    setOnClickListener {
                        openTimePicker(name, customVal, prefs)
                    }
                }
                controls.addView(spacer)
                controls.addView(timeBtn)
            }

            card.addView(top)
            card.addView(controls)
            alarmList.addView(card)
        }
    }

    private fun openTimePicker(prayerName: String, hhmm: String, prefs: UserPrefs) {
        val parts = hhmm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 5
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 30
        TimePickerDialog(
            context,
            android.R.style.Theme_DeviceDefault_Dialog_Alert,
            { _, hourOfDay, minute ->
                prefs.customTimes[prayerName] = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                onPrefsChanged()
                render()
            },
            h, m, prefs.use24h
        ).show()
    }

    private fun buildMiniChip(label: String, active: Boolean, onClick: () -> Unit): TextView {
        val d = { v: Float -> NoorTokens.dp(context, v) }
        return TextView(context).apply {
            text = label
            setTextColor(if (active) NoorTokens.GOLD_BRIGHT else NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(12f), d(7f), d(12f), d(7f))
            minHeight = d(34f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(if (active) 0x28D4AF37 else NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), if (active) NoorTokens.GOLD else NoorTokens.BORDER_QUIET)
            }
            setOnClickListener { onClick() }
        }.also { NoorMotion.attachPressScale(it, 0.95f) }
    }

    private fun buildExpressiveSwitch(on: Boolean, onToggle: () -> Unit): FrameLayout {
        val d = { v: Float -> NoorTokens.dp(context, v) }
        val track = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(d(52f), d(30f))
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(if (on) 0x47D4AF37 else 0x16FFFFFF)
                setStroke(d(1f), if (on) NoorTokens.GOLD else 0x2BFFFFFF)
            }
            setOnClickListener { onToggle() }
        }
        val thumb = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (on) NoorTokens.GOLD_BRIGHT else NoorTokens.TEXT_SECONDARY)
            }
            translationX = if (on) NoorTokens.dpF(context, 22f) else 0f
        }
        track.addView(thumb, FrameLayout.LayoutParams(d(22f), d(22f), Gravity.CENTER_VERTICAL or Gravity.START).apply {
            leftMargin = d(3f)
        })
        return track
    }
}
