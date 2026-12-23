package com.noor.prayer

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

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
        }

        val prayerName = intent.getStringExtra("prayerName") ?: "Prayer"
        val timeLabel = intent.getStringExtra("timeLabel") ?: ""

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            val pad = dp(32)
            setPadding(pad, pad, pad, pad)
        }

        val label = TextView(this).apply {
            text = prayerName.uppercase()
            setTextColor(Color.parseColor("#D4AF37"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            letterSpacing = 0.25f
            gravity = Gravity.CENTER
        }

        val timeView = TextView(this).apply {
            text = timeLabel
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 52f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(40))
        }

        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(Color.parseColor("#1AD4AF37"))
            setStroke(dp(1), Color.parseColor("#66D4AF37"))
        }

        val dismissBtn = Button(this).apply {
            text = "Dismiss"
            isAllCaps = false
            setTextColor(Color.parseColor("#E6C775"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = pillBg
            setPadding(dp(36), dp(14), dp(36), dp(14))
            setOnClickListener {
                stopAndFinish()
            }
        }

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

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}
