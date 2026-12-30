package com.noor.prayer

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.noor.prayer.ui.LiquidGlassDrawable
import com.noor.prayer.ui.NoorMotion
import com.noor.prayer.ui.NoorTokens

class AzanActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Android 8.0 (API 26) ignores manifest showWhenLocked/turnScreenOn attributes
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        } else {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        val prayerName = intent.getStringExtra("prayerName") ?: "Prayer"
        val timeLabel = intent.getStringExtra("timeLabel") ?: ""

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF141008.toInt(), NoorTokens.AMULET_BLACK)
            )
            val pad = NoorTokens.dp(this@AzanActivity, 32f)
            setPadding(pad, pad, pad, pad)
        }

        val label = TextView(this).apply {
            text = prayerName.uppercase()
            setTextColor(NoorTokens.GOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            letterSpacing = 0.25f
            typeface = NoorTokens.FONT_MEDIUM
            gravity = Gravity.CENTER
        }

        val timeView = TextView(this).apply {
            text = timeLabel
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 52f)
            typeface = NoorTokens.FONT_LIGHT
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            setPadding(
                0,
                NoorTokens.dp(this@AzanActivity, 12f),
                0,
                NoorTokens.dp(this@AzanActivity, 44f)
            )
        }

        val dismissBtn = TextView(this).apply {
            text = "Dismiss"
            setTextColor(NoorTokens.GOLD_BRIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = NoorTokens.FONT_MEDIUM
            gravity = Gravity.CENTER
            background = LiquidGlassDrawable.fabSurface(
                NoorTokens.dpF(this@AzanActivity, 999f),
                NoorTokens.dpF(this@AzanActivity, 1.2f)
            )
            setPadding(
                NoorTokens.dp(this@AzanActivity, 44f),
                NoorTokens.dp(this@AzanActivity, 15f),
                NoorTokens.dp(this@AzanActivity, 44f),
                NoorTokens.dp(this@AzanActivity, 15f)
            )
            setOnClickListener {
                NoorMotion.haptic(this, "confirm")
                stopAndFinish()
            }
        }
        NoorMotion.attachPressScale(dismissBtn, 0.94f)

        root.addView(label)
        root.addView(timeView)
        root.addView(dismissBtn)
        setContentView(root)
    }

    private fun stopAndFinish() {
        AzanAudioPlayer.stop()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(AzanAlarmReceiver.NOTIF_ID)
        finish()
    }
}
