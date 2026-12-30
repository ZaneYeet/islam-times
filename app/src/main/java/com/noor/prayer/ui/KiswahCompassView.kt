package com.noor.prayer.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom GPU-friendly Canvas view rendering the Kiswah Qibla compass:
 * jet-black silk jacquard weave, gold Hizam rings, silver-wire dashed rings,
 * 8-point Islamic star geometry, cardinal ticks, and miniature Kaaba pointer.
 */
class KiswahCompassView(context: Context) : View(context) {

    private var headingDeg = 0f
    private var qiblaBearingDeg = 0f
    private var aligned = false
    private var pulsePhase = 0f
    private var pulseAnimator: ValueAnimator? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val weavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1f
    }
    private val goldStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = NoorTokens.GOLD
    }
    private val goldBrightStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = NoorTokens.GOLD_BRIGHT
    }
    private val silverDashStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = NoorTokens.SILVER_WIRE
    }
    private val silverStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = NoorTokens.SILVER_WIRE
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = NoorTokens.GOLD_BRIGHT
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = NoorTokens.FONT_BOLD
    }
    private val notchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = NoorTokens.GOLD_BRIGHT
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val kaabaBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF060606.toInt()
    }
    private val kaabaBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = NoorTokens.GOLD
    }
    private val kaabaGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = NoorTokens.GOLD_BRIGHT
    }
    private val hubFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = NoorTokens.OBSIDIAN
    }

    private val starPath = Path()
    private val notchPath = Path()
    private val kaabaRect = RectF()
    private val hizamRect = RectF()
    private val doorRect = RectF()

    init {
        // Skip hardware layer allocation on low-end / Android 8 phones to conserve GPU RAM
        if (!NoorMotion.isLowEndDevice(context)) {
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }
        contentDescription = "Qibla compass dial"
    }

    fun updateAngles(heading: Float, qiblaBearing: Float, isAligned: Boolean) {
        headingDeg = heading
        qiblaBearingDeg = qiblaBearing
        if (isAligned != aligned) {
            aligned = isAligned
            if (aligned && !NoorMotion.isReducedMotion(context)) {
                startPulse()
            } else {
                stopPulse()
            }
        }
        invalidate()
    }

    private fun startPulse() {
        stopPulse()
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                pulsePhase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopPulse() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        pulsePhase = 0f
    }

    override fun onDetachedFromWindow() {
        stopPulse()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = min(w, h)
        if (size <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val outerR = size * 0.455f
        val d = resources.displayMetrics.density

        // 1. Subtle outer bezel halo
        goldStroke.strokeWidth = 1f * d
        goldStroke.alpha = if (aligned) 95 else 42
        canvas.drawCircle(cx, cy, outerR + 7f * d, goldStroke)

        // 2. Dial background (jet-black silk radial sheen)
        bgPaint.shader = RadialGradient(
            cx, cy - outerR * 0.14f, outerR,
            intArrayOf(0xFF15120A.toInt(), 0xFF070605.toInt(), 0xFF030303.toInt()),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, outerR, bgPaint)

        // 3. Alignment breathing glow ring
        if (aligned) {
            glowPaint.strokeWidth = (6f + pulsePhase * 8f) * d
            glowPaint.alpha = (48 + (pulsePhase * 42).toInt())
            canvas.drawCircle(cx, cy, outerR + 1f * d, glowPaint)
        }

        // 4. Crisp outer Hizam rim
        goldStroke.strokeWidth = 2f * d
        goldStroke.color = if (aligned) NoorTokens.GOLD_BRIGHT else NoorTokens.GOLD
        goldStroke.alpha = if (aligned) 245 else 92
        canvas.drawCircle(cx, cy, outerR, goldStroke)

        // 5. Rotating dial content
        canvas.save()
        canvas.rotate(-headingDeg, cx, cy)

        // Subtle Kiswah silk diagonal weave lines (clipped inside dial)
        canvas.save()
        val clip = Path().apply { addCircle(cx, cy, outerR - 1f * d, Path.Direction.CW) }
        canvas.clipPath(clip)
        val step = 13f * d
        weavePaint.color = 0x06FFFFFF
        var offset = -outerR * 2f
        while (offset < outerR * 2f) {
            canvas.drawLine(cx + offset - outerR, cy - outerR, cx + offset + outerR, cy + outerR, weavePaint)
            offset += step
        }
        weavePaint.color = 0x07D4AF37
        offset = -outerR * 2f
        while (offset < outerR * 2f) {
            canvas.drawLine(cx + offset + outerR, cy - outerR, cx + offset - outerR, cy + outerR, weavePaint)
            offset += step
        }
        canvas.restore()

        // Inner gold & silver embroidery rings
        goldStroke.strokeWidth = 1.2f * d
        goldStroke.color = NoorTokens.GOLD
        goldStroke.alpha = 135
        canvas.drawCircle(cx, cy, outerR * 0.94f, goldStroke)

        silverDashStroke.strokeWidth = 0.9f * d
        silverDashStroke.alpha = 96
        silverDashStroke.pathEffect = DashPathEffect(floatArrayOf(3f * d, 5f * d), 0f)
        canvas.drawCircle(cx, cy, outerR * 0.89f, silverDashStroke)

        goldStroke.strokeWidth = 1.1f * d
        goldStroke.alpha = 82
        canvas.drawCircle(cx, cy, outerR * 0.70f, goldStroke)

        silverStroke.strokeWidth = 0.7f * d
        silverStroke.alpha = 65
        canvas.drawCircle(cx, cy, outerR * 0.66f, silverStroke)

        // 8-point Islamic star geometry
        drawEightPointStar(canvas, cx, cy, outerR * 0.61f, outerR * 0.23f, 0f, NoorTokens.GOLD, 48, 0.9f * d)
        drawEightPointStar(canvas, cx, cy, outerR * 0.58f, outerR * 0.22f, 45f, NoorTokens.SILVER_WIRE, 40, 0.75f * d)

        // Ticks every 30 degrees
        for (i in 0 until 12) {
            val angleDeg = i * 30f
            val isCardinal = i % 3 == 0
            val innerFactor = if (isCardinal) 0.86f else 0.90f
            val outerFactor = 0.96f
            val rad = Math.toRadians((angleDeg - 90f).toDouble())
            val x1 = cx + cos(rad).toFloat() * outerR * innerFactor
            val y1 = cy + sin(rad).toFloat() * outerR * innerFactor
            val x2 = cx + cos(rad).toFloat() * outerR * outerFactor
            val y2 = cy + sin(rad).toFloat() * outerR * outerFactor
            if (i == 0) {
                goldBrightStroke.strokeWidth = 2.6f * d
                canvas.drawLine(x1, y1, x2, y2, goldBrightStroke)
            } else if (isCardinal) {
                silverStroke.strokeWidth = 1.6f * d
                silverStroke.alpha = 150
                canvas.drawLine(x1, y1, x2, y2, silverStroke)
            } else {
                goldStroke.strokeWidth = 1.2f * d
                goldStroke.alpha = 140
                canvas.drawLine(x1, y1, x2, y2, goldStroke)
            }
        }

        // Cardinal letters
        textPaint.textSize = 12f * d
        val labelR = outerR * 0.77f
        val fm = textPaint.fontMetrics
        val textCenterOffset = -(fm.ascent + fm.descent) * 0.5f

        textPaint.color = NoorTokens.GOLD_BRIGHT
        canvas.drawText("N", cx, cy - labelR + textCenterOffset, textPaint)
        textPaint.color = NoorTokens.SILVER_WIRE
        canvas.drawText("S", cx, cy + labelR + textCenterOffset, textPaint)
        canvas.drawText("E", cx + labelR, cy + textCenterOffset, textPaint)
        canvas.drawText("W", cx - labelR, cy + textCenterOffset, textPaint)

        // Qibla needle + miniature Kaaba icon rotated to qiblaBearingDeg
        canvas.save()
        canvas.rotate(qiblaBearingDeg, cx, cy)

        val kaabaSize = 24f * d
        val kaabaCenterY = cy - outerR * 0.56f
        val lineTop = kaabaCenterY + kaabaSize * 0.5f + 3f * d
        val lineBottom = cy - 6f * d
        needlePaint.shader = LinearGradient(
            cx, lineTop, cx, lineBottom,
            intArrayOf(NoorTokens.GOLD_BRIGHT, 0x99D4AF37.toInt(), 0x18D4AF37),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(
            RectF(cx - 1.5f * d, lineTop, cx + 1.5f * d, lineBottom),
            2f * d, 2f * d, needlePaint
        )

        // Miniature Kaaba body draped in black Kiswah
        kaabaRect.set(
            cx - kaabaSize * 0.5f,
            kaabaCenterY - kaabaSize * 0.5f,
            cx + kaabaSize * 0.5f,
            kaabaCenterY + kaabaSize * 0.5f
        )
        canvas.drawRoundRect(kaabaRect, 3f * d, 3f * d, kaabaBodyPaint)

        // Gold Hizam belt
        hizamRect.set(
            kaabaRect.left + 1f * d,
            kaabaRect.top + 5f * d,
            kaabaRect.right - 1f * d,
            kaabaRect.top + 9f * d
        )
        canvas.drawRect(hizamRect, kaabaGoldPaint)

        // Miniature gold door
        doorRect.set(
            kaabaRect.right - 9f * d,
            kaabaRect.bottom - 8f * d,
            kaabaRect.right - 4f * d,
            kaabaRect.bottom - 1f * d
        )
        canvas.drawRoundRect(doorRect, 1f * d, 1f * d, kaabaGoldPaint)

        // Crisp gold border around Kaaba
        kaabaBorderPaint.strokeWidth = 1.5f * d
        canvas.drawRoundRect(kaabaRect, 3f * d, 3f * d, kaabaBorderPaint)

        canvas.restore()

        // Center hub
        canvas.drawCircle(cx, cy, 5f * d, hubFillPaint)
        goldBrightStroke.strokeWidth = 1.6f * d
        canvas.drawCircle(cx, cy, 5f * d, goldBrightStroke)

        canvas.restore()

        // 6. Fixed top alignment notch (points down at 12 o'clock)
        val notchY = cy - outerR - 11f * d
        notchPath.reset()
        notchPath.moveTo(cx - 8f * d, notchY)
        notchPath.lineTo(cx + 8f * d, notchY)
        notchPath.lineTo(cx, notchY + 13f * d)
        notchPath.close()
        canvas.drawPath(notchPath, notchPaint)
    }

    private fun drawEightPointStar(
        canvas: Canvas, cx: Float, cy: Float,
        outerR: Float, innerR: Float, startDeg: Float,
        color: Int, alpha: Int, strokeW: Float
    ) {
        starPath.reset()
        for (i in 0 until 8) {
            val angle = Math.toRadians((startDeg + i * 45f - 90f).toDouble())
            val r = if (i % 2 == 0) outerR else innerR
            val x = cx + cos(angle).toFloat() * r
            val y = cy + sin(angle).toFloat() * r
            if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
        }
        starPath.close()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
            this.alpha = alpha
            strokeWidth = strokeW
        }
        canvas.drawPath(starPath, p)
    }
}
