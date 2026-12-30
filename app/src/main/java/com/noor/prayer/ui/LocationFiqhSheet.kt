package com.noor.prayer.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.noor.prayer.NetworkClient
import com.noor.prayer.UserPrefs
import com.noor.prayer.core.PrayerCore

/**
 * Liquid Glass modal bottom sheet for Location, Fiqh school (Shafi'i / Hanafi),
 * Calculation Method, and GitHub Auto-Update checks.
 */
@SuppressLint("ClickableViewAccessibility")
class LocationFiqhSheet(
    context: Context,
    private val onAutoGps: () -> Unit,
    private val onCitySelected: (NetworkClient.CityCandidate) -> Unit,
    private val onPrefsChanged: () -> Unit,
    private val onCheckUpdate: () -> Unit
) : FrameLayout(context) {

    private val panel: LinearLayout
    private val searchInput: EditText
    private val cityResults: LinearLayout
    private val schoolBtns = mutableMapOf<Int, TextView>()
    private val methodBtns = mutableMapOf<Int, TextView>()
    private val updateStatusText: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var searchRunnable: Runnable? = null
    private var prefsRef: UserPrefs? = null
    private var isOpen = false
    private var bottomInsetPx = 0
    private var dragStartY = 0f

    init {
        visibility = View.GONE
        alpha = 0f
        setBackgroundColor(0xB8000000.toInt())
        elevation = NoorTokens.dpF(context, 40f)
        translationZ = NoorTokens.dpF(context, 40f)
        setOnClickListener { close() }

        val d = { v: Float -> NoorTokens.dp(context, v) }

        panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(d(20f), d(12f), d(20f), d(28f))
            background = LiquidGlassDrawable.sheetPanel(NoorTokens.dpF(context, 32f), NoorTokens.dpF(context, 1f))
            elevation = NoorTokens.dpF(context, 24f)
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dragStartY = ev.rawY
                        false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = (ev.rawY - dragStartY).coerceAtLeast(0f)
                        translationY = dy
                        dy > d(12f)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (translationY > d(96f)) {
                            close()
                        } else {
                            animate().translationY(0f)
                                .setDuration(NoorMotion.duration(context, 240L))
                                .setInterpolator(NoorMotion.EXPRESSIVE_SPRING)
                                .start()
                        }
                        false
                    }
                    else -> false
                }
            }
        }

        // Handle bar
        val handle = View(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x59D4AF37)
            }
            layoutParams = LinearLayout.LayoutParams(d(40f), d(4f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = d(14f)
            }
        }
        panel.addView(handle)

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = d(18f)
            }
        }
        val title = TextView(context).apply {
            text = "Location & Fiqh"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = NoorTokens.FONT_MEDIUM
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val doneBtn = TextView(context).apply {
            text = "Done"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(16f), d(10f), d(16f), d(10f))
            minHeight = d(42f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), NoorTokens.BORDER_QUIET)
            }
            setOnClickListener {
                NoorMotion.haptic(this, "tick")
                close()
            }
        }
        header.addView(title)
        header.addView(doneBtn)
        panel.addView(header)

        val scrollBody = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
        }
        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // City Search
        inner.addView(fieldLabel("City"))
        val searchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        searchInput = EditText(context).apply {
            hint = "Search city..."
            setHintTextColor(NoorTokens.TEXT_MUTED)
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            isSingleLine = true
            setPadding(d(16f), d(12f), d(16f), d(12f))
            minHeight = d(46f)
            background = GradientDrawable().apply {
                cornerRadius = d(16f).toFloat()
                setColor(NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), NoorTokens.BORDER_SUBTLE)
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = d(8f)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    searchRunnable?.let { handler.removeCallbacks(it) }
                    val q = s?.toString().orEmpty().trim()
                    if (q.length < 2) {
                        cityResults.removeAllViews()
                        return
                    }
                    val r = Runnable {
                        NetworkClient.executor.execute {
                            val found = NetworkClient.searchCities(q)
                            handler.post { renderCityResults(found) }
                        }
                    }
                    searchRunnable = r
                    handler.postDelayed(r, 260L)
                }
            })
        }
        val autoBtn = TextView(context).apply {
            text = "Auto"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(16f), d(12f), d(16f), d(12f))
            minHeight = d(46f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = d(16f).toFloat()
                setColor(0x1CD4AF37)
                setStroke(d(1f), NoorTokens.BORDER_SUBTLE)
            }
            setOnClickListener {
                NoorMotion.haptic(this, "confirm")
                close()
                onAutoGps()
            }
        }
        NoorMotion.attachPressScale(autoBtn, 0.96f)
        searchRow.addView(searchInput)
        searchRow.addView(autoBtn)
        inner.addView(searchRow)

        cityResults = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(8f)
            }
        }
        inner.addView(cityResults)

        // Fiqh School segmented toggle
        inner.addView(fieldLabel("Asr Juristic School", d(18f)))
        val schoolRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(d(4f), d(4f), d(4f), d(4f))
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), NoorTokens.BORDER_QUIET)
            }
        }
        for (school in PrayerCore.SCHOOLS) {
            val btn = TextView(context).apply {
                text = school.name
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = NoorTokens.FONT_MEDIUM
                minHeight = d(42f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    val p = prefsRef ?: return@setOnClickListener
                    NoorMotion.haptic(this, "tick")
                    p.school = school.id
                    renderSelections()
                    onPrefsChanged()
                }
            }
            NoorMotion.attachPressScale(btn, 0.96f)
            schoolBtns[school.id] = btn
            schoolRow.addView(btn)
        }
        inner.addView(schoolRow)

        // Calculation Method 2x2 grid
        inner.addView(fieldLabel("Calculation Method", d(18f)))
        val row1 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = d(8f) }
        }
        PrayerCore.METHODS.forEachIndexed { idx, method ->
            val btn = TextView(context).apply {
                text = method.name
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = NoorTokens.FONT_MEDIUM
                minHeight = d(44f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx % 2 == 0) rightMargin = d(8f)
                }
                setOnClickListener {
                    val p = prefsRef ?: return@setOnClickListener
                    NoorMotion.haptic(this, "tick")
                    p.method = method.id
                    renderSelections()
                    onPrefsChanged()
                }
            }
            NoorMotion.attachPressScale(btn, 0.96f)
            methodBtns[method.id] = btn
            if (idx < 2) row1.addView(btn) else row2.addView(btn)
        }
        inner.addView(row1)
        inner.addView(row2)

        // GitHub App Updates row
        val divider = View(context).apply {
            setBackgroundColor(0x16FFFFFF)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                d(1f)
            ).apply {
                topMargin = d(20f)
                bottomMargin = d(14f)
            }
        }
        inner.addView(divider)

        val updateRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val updateMeta = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val updateLabel = TextView(context).apply {
            text = "App Updates (GitHub)"
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        }
        updateStatusText = TextView(context).apply {
            text = "Version 2.0.1"
            setTextColor(NoorTokens.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        updateMeta.addView(updateLabel)
        updateMeta.addView(updateStatusText)

        val checkBtn = TextView(context).apply {
            text = "Check"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(16f), d(9f), d(16f), d(9f))
            minHeight = d(38f)
            gravity = Gravity.CENTER
            background = LiquidGlassDrawable.chromePill(NoorTokens.dpF(context, 999f), NoorTokens.dpF(context, 1f))
            setOnClickListener {
                NoorMotion.haptic(this, "tick")
                onCheckUpdate()
            }
        }
        NoorMotion.attachPressScale(checkBtn, 0.95f)
        updateRow.addView(updateMeta)
        updateRow.addView(checkBtn)
        inner.addView(updateRow)

        scrollBody.addView(inner)
        panel.addView(scrollBody, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
    }

    fun applySafeInsets(bottomPx: Int) {
        bottomInsetPx = bottomPx
        val d = { v: Float -> NoorTokens.dp(context, v) }
        panel.setPadding(d(20f), d(12f), d(20f), bottomPx + d(28f))
    }

    fun setUpdateStatus(text: String) {
        updateStatusText.text = text
    }

    fun open(prefs: UserPrefs) {
        prefsRef = prefs
        renderSelections()
        isOpen = true
        bringToFront()
        visibility = View.VISIBLE
        if (NoorMotion.isReducedMotion(context)) {
            alpha = 1f
            panel.translationY = 0f
            return
        }
        alpha = 0f
        panel.translationY = NoorTokens.dpF(context, 360f)
        animate().alpha(1f)
            .setDuration(220L)
            .setInterpolator(NoorMotion.STANDARD_EASE)
            .start()
        panel.animate().translationY(0f)
            .setDuration(NoorMotion.SHEET_ENTER)
            .setInterpolator(NoorMotion.EXPRESSIVE_SPRING)
            .start()
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        if (NoorMotion.isReducedMotion(context)) {
            alpha = 0f
            panel.translationY = 0f
            visibility = View.GONE
            return
        }
        animate().alpha(0f)
            .setDuration(180L)
            .setInterpolator(NoorMotion.STANDARD_EASE)
            .withEndAction { visibility = View.GONE }
            .start()
        panel.animate().translationY(panel.height.toFloat().coerceAtLeast(NoorTokens.dpF(context, 320f)))
            .setDuration(NoorMotion.SHEET_EXIT)
            .setInterpolator(NoorMotion.EMPHASIZED_ACCEL)
            .start()
    }

    fun isShowing(): Boolean = isOpen

    private fun renderSelections() {
        val prefs = prefsRef ?: return
        val d = { v: Float -> NoorTokens.dp(context, v) }
        for ((id, btn) in schoolBtns) {
            val active = prefs.school == id
            btn.setTextColor(if (active) NoorTokens.GOLD_BRIGHT else NoorTokens.TEXT_SECONDARY)
            btn.background = if (active) GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x38D4AF37)
                setStroke(d(1f), 0x60D4AF37)
            } else null
        }
        for ((id, btn) in methodBtns) {
            val active = prefs.method == id
            btn.setTextColor(if (active) NoorTokens.GOLD_BRIGHT else NoorTokens.TEXT_SECONDARY)
            btn.background = GradientDrawable().apply {
                cornerRadius = d(16f).toFloat()
                setColor(if (active) 0x24D4AF37 else NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), if (active) NoorTokens.GOLD else NoorTokens.BORDER_QUIET)
            }
        }
    }

    private fun renderCityResults(list: List<NetworkClient.CityCandidate>) {
        val d = { v: Float -> NoorTokens.dp(context, v) }
        cityResults.removeAllViews()
        for (c in list) {
            val btn = TextView(context).apply {
                text = c.label
                setTextColor(NoorTokens.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setPadding(d(14f), d(11f), d(14f), d(11f))
                minHeight = d(44f)
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = d(14f).toFloat()
                    setColor(NoorTokens.SURFACE_TONAL)
                    setStroke(d(1f), NoorTokens.BORDER_QUIET)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = d(6f)
                }
                setOnClickListener {
                    NoorMotion.haptic(this, "confirm")
                    searchInput.setText("")
                    cityResults.removeAllViews()
                    close()
                    onCitySelected(c)
                }
            }
            cityResults.addView(btn)
        }
    }

    private fun fieldLabel(text: String, topMarginPx: Int = 0): TextView = TextView(context).apply {
        this.text = text
        setTextColor(NoorTokens.TEXT_SECONDARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        setPadding(0, topMarginPx, 0, NoorTokens.dp(context, 8f))
    }
}
