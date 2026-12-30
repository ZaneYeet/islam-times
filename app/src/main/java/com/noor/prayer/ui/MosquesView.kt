package com.noor.prayer.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.noor.prayer.MosqueItem
import com.noor.prayer.core.PrayerCore
import java.util.Calendar

/**
 * Pure Kotlin Nearby Mosques screen with shimmer ghost skeletons,
 * inline distance loading placeholders, Street View warning note,
 * Jamaat timing grid (when provided on OSM), and Google Maps launch.
 */
class MosquesView(
    context: Context,
    private val onBack: () -> Unit,
    private val onRefresh: () -> Unit,
    private val onRequestPrecise: () -> Unit,
    private val onOpenMaps: (Double, Double, String) -> Unit
) : FrameLayout(context) {

    private val scrollView: ScrollView
    private val contentCol: LinearLayout
    private val preciseBanner: LinearLayout
    private val precisePromptText: TextView
    private val statusBar: TextView
    private val listContainer: LinearLayout
    private val backFab: TextView

    private var allItems: List<MosqueItem> = emptyList()
    private var renderedCount = 0
    private var use24h = false
    private var shimmerAnimator: ValueAnimator? = null
    private val shimmerViews = mutableListOf<View>()

    init {
        val d = { v: Float -> NoorTokens.dp(context, v) }

        scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
        }

        contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(20f), d(12f), d(20f), d(100f))
        }

        // Top bar
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = "Nearby Mosques"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = NoorTokens.FONT_MEDIUM
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val refreshBtn = TextView(context).apply {
            text = "Refresh"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(14f), d(9f), d(14f), d(9f))
            minHeight = d(38f)
            gravity = Gravity.CENTER
            background = LiquidGlassDrawable.chromePill(NoorTokens.dpF(context, 999f), NoorTokens.dpF(context, 1f))
            setOnClickListener {
                NoorMotion.haptic(this, "tick")
                onRefresh()
            }
        }
        NoorMotion.attachPressScale(refreshBtn, 0.95f)
        topBar.addView(title)
        topBar.addView(refreshBtn)
        contentCol.addView(topBar)

        // Precise location prompt banner
        preciseBanner = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(14f), d(12f), d(14f), d(12f))
            background = GradientDrawable().apply {
                cornerRadius = d(18f).toFloat()
                setColor(0x1AD4AF37)
                setStroke(d(1f), 0x59D4AF37)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(16f)
            }
        }
        precisePromptText = TextView(context).apply {
            text = "Use precise GPS location for closer mosques"
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = d(10f)
            }
        }
        val updateBtn = TextView(context).apply {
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
                onRequestPrecise()
            }
        }
        preciseBanner.addView(precisePromptText)
        preciseBanner.addView(updateBtn)
        contentCol.addView(preciseBanner)

        // Street View warning
        val warning = TextView(context).apply {
            text = "Listings come from public sources — a mosque may or may not exist, or may be closed or renamed. Open Google Maps and specifically check Street View before visiting."
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(0f, 1.32f)
            setPadding(d(14f), d(11f), d(14f), d(11f))
            background = GradientDrawable().apply {
                cornerRadius = d(16f).toFloat()
                setColor(0x14D4AF37)
                setStroke(d(1f), 0x47D4AF37)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(12f)
            }
        }
        contentCol.addView(warning)

        // Status bar
        statusBar = TextView(context).apply {
            visibility = View.GONE
            setTextColor(NoorTokens.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(d(14f), d(10f), d(14f), d(10f))
            background = GradientDrawable().apply {
                cornerRadius = d(16f).toFloat()
                setColor(NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), NoorTokens.BORDER_QUIET)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(12f)
            }
        }
        contentCol.addView(statusBar)

        // Results container
        listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = d(14f)
            }
        }
        contentCol.addView(listContainer)

        scrollView.addView(contentCol, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(scrollView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // Bottom-left return FAB
        backFab = TextView(context).apply {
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
        contentCol.setPadding(d(20f), topPx + d(12f), d(20f), bottomPx + d(100f))
        (backFab.layoutParams as? LayoutParams)?.let { lp ->
            lp.bottomMargin = bottomPx + d(22f)
            backFab.layoutParams = lp
        }
    }

    fun setPreciseBannerVisible(visible: Boolean, message: String? = null) {
        preciseBanner.visibility = if (visible) View.VISIBLE else View.GONE
        if (!message.isNullOrBlank()) precisePromptText.text = message
    }

    fun setStatus(text: String?) {
        statusBar.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
        statusBar.text = text.orEmpty()
    }

    fun setUse24h(flag: Boolean) {
        use24h = flag
    }

    fun showGhosts(count: Int = 5) {
        stopShimmer()
        listContainer.removeAllViews()
        val d = { v: Float -> NoorTokens.dp(context, v) }
        for (i in 0 until count) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding(d(16f), d(16f), d(16f), d(16f))
                background = GradientDrawable().apply {
                    cornerRadius = d(24f).toFloat()
                    setColor(0x07FFFFFF)
                    setStroke(d(1f), 0x10FFFFFF)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = d(12f)
                }
            }
            val info = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = d(12f)
                }
            }
            info.addView(ghostBlock(d(150f), d(16f), 0))
            info.addView(ghostBlock(d(100f), d(12f), d(8f)))
            info.addView(ghostBlock(d(125f), d(10f), d(7f)))
            card.addView(info)
            card.addView(ghostPill(d(92f), d(36f)))
            listContainer.addView(card)
        }
        startShimmer()
    }

    private fun ghostBlock(w: Int, h: Int, topM: Int): View = View(context).apply {
        background = GradientDrawable().apply {
            cornerRadius = NoorTokens.dpF(context, 7f)
            setColor(0x16D4AF37)
        }
        layoutParams = LinearLayout.LayoutParams(w, h).apply { topMargin = topM }
        shimmerViews.add(this)
    }

    private fun ghostPill(w: Int, h: Int): View = View(context).apply {
        background = GradientDrawable().apply {
            cornerRadius = NoorTokens.dpF(context, 999f)
            setColor(0x12FFFFFF)
        }
        layoutParams = LinearLayout.LayoutParams(w, h)
        shimmerViews.add(this)
    }

    private fun startShimmer() {
        if (NoorMotion.isReducedMotion(context) || shimmerViews.isEmpty()) return
        shimmerAnimator = ValueAnimator.ofFloat(0.35f, 0.92f).apply {
            duration = 900L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val a = it.animatedValue as Float
                shimmerViews.forEach { v -> v.alpha = a }
            }
            start()
        }
    }

    private fun stopShimmer() {
        shimmerAnimator?.cancel()
        shimmerAnimator = null
        shimmerViews.clear()
    }

    override fun onDetachedFromWindow() {
        stopShimmer()
        super.onDetachedFromWindow()
    }

    fun renderMosques(items: List<MosqueItem>) {
        stopShimmer()
        allItems = items
        renderedCount = 0
        listContainer.removeAllViews()

        if (items.isEmpty()) {
            val d = { v: Float -> NoorTokens.dp(context, v) }
            val empty = TextView(context).apply {
                text = "No mosques found nearby. Try Refresh or update to precise GPS."
                setTextColor(NoorTokens.TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(d(20f), d(36f), d(20f), d(36f))
                background = GradientDrawable().apply {
                    cornerRadius = d(24f).toFloat()
                    setColor(NoorTokens.SURFACE_TONAL)
                    setStroke(d(1f), NoorTokens.BORDER_QUIET)
                }
            }
            listContainer.addView(empty)
            return
        }

        appendBatch()
    }

    private fun appendBatch() {
        // Remove previous Load more button if present
        val lastIdx = listContainer.childCount - 1
        if (lastIdx >= 0 && listContainer.getChildAt(lastIdx).tag == "load_more") {
            listContainer.removeViewAt(lastIdx)
        }

        val now = Calendar.getInstance()
        val end = minOf(allItems.size, renderedCount + PAGE_SIZE)
        for (i in renderedCount until end) {
            listContainer.addView(buildMosqueCard(allItems[i], now))
        }
        renderedCount = end

        if (renderedCount < allItems.size) {
            val d = { v: Float -> NoorTokens.dp(context, v) }
            val moreBtn = TextView(context).apply {
                tag = "load_more"
                text = "Load more (${allItems.size - renderedCount} left)"
                setTextColor(NoorTokens.GOLD_BRIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = NoorTokens.FONT_MEDIUM
                gravity = Gravity.CENTER
                setPadding(d(16f), d(12f), d(16f), d(12f))
                background = LiquidGlassDrawable.chromePill(NoorTokens.dpF(context, 999f), NoorTokens.dpF(context, 1f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = d(4f)
                    bottomMargin = d(12f)
                }
                setOnClickListener {
                    NoorMotion.haptic(this, "tick")
                    appendBatch()
                }
            }
            listContainer.addView(moreBtn)
        }
    }

    private fun buildMosqueCard(m: MosqueItem, now: Calendar): LinearLayout {
        val d = { v: Float -> NoorTokens.dp(context, v) }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(16f), d(16f), d(16f), d(16f))
            background = GradientDrawable().apply {
                cornerRadius = d(24f).toFloat()
                setColor(NoorTokens.SURFACE_TONAL)
                setStroke(d(1f), NoorTokens.BORDER_QUIET)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = d(12f)
            }
        }

        val head = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }

        val info = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = d(12f)
            }
        }
        val nameTv = TextView(context).apply {
            text = m.name
            setTextColor(NoorTokens.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = NoorTokens.FONT_MEDIUM
        }
        val distLabel = PrayerCore.formatDistanceRange(m.minMeters, m.maxMeters)
        val metaTv = TextView(context).apply {
            text = when {
                distLabel != null -> "$distLabel · ${m.source}"
                !m.roadChecked -> "Calculating road distance · ${m.source}"
                else -> m.source
            }
            setTextColor(if (!m.roadChecked && distLabel == null) NoorTokens.TEXT_MUTED else NoorTokens.GOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
            setPadding(0, d(3f), 0, 0)
        }
        info.addView(nameTv)
        info.addView(metaTv)

        if (m.addr.isNotBlank()) {
            val subTv = TextView(context).apply {
                text = m.addr
                setTextColor(NoorTokens.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f)
                setPadding(0, d(2f), 0, 0)
            }
            info.addView(subTv)
        }

        val mapsBtn = TextView(context).apply {
            text = "Google Maps"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = NoorTokens.FONT_MEDIUM
            setPadding(d(13f), d(9f), d(13f), d(9f))
            minHeight = d(38f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = d(999f).toFloat()
                setColor(0x28D4AF37)
                setStroke(d(1f), NoorTokens.GOLD)
            }
            setOnClickListener {
                NoorMotion.haptic(this, "confirm")
                onOpenMaps(m.lat, m.lon, m.name)
            }
        }
        NoorMotion.attachPressScale(mapsBtn, 0.95f)

        head.addView(info)
        head.addView(mapsBtn)
        card.addView(head)

        // Show Jamaat timings ONLY when explicitly listed on OpenStreetMap
        val jamaat = m.jamaat
        if (!jamaat.isNullOrEmpty()) {
            val available = PrayerCore.PRAYER_ORDER.filter { !jamaat[it].isNullOrBlank() }
            if (available.isNotEmpty()) {
                val grid = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = d(12f)
                    }
                }
                for (pName in available) {
                    val slot = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(d(4f), d(8f), d(4f), d(8f))
                        background = GradientDrawable().apply {
                            cornerRadius = d(14f).toFloat()
                            setColor(0x0BFFFFFF)
                            setStroke(d(1f), 0x12FFFFFF)
                        }
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            rightMargin = d(4f)
                        }
                    }
                    val sn = TextView(context).apply {
                        text = pName
                        setTextColor(NoorTokens.TEXT_SECONDARY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    }
                    val raw = jamaat[pName].orEmpty()
                    val ms = PrayerCore.parseAladhanTime(raw, now)
                    val st = TextView(context).apply {
                        text = if (ms != null) PrayerCore.formatTime(ms, use24h) else raw
                        setTextColor(NoorTokens.GOLD_BRIGHT)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        typeface = NoorTokens.FONT_MEDIUM
                        fontFeatureSettings = "tnum"
                        setPadding(0, d(2f), 0, 0)
                    }
                    slot.addView(sn)
                    slot.addView(st)
                    grid.addView(slot)
                }
                val note = TextView(context).apply {
                    text = "Jamaat timings (listed on OpenStreetMap)"
                    setTextColor(NoorTokens.TEXT_MUTED)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setPadding(0, d(6f), 0, 0)
                }
                card.addView(grid)
                card.addView(note)
            }
        }

        return card
    }

    companion object {
        private const val PAGE_SIZE = 10
    }
}
