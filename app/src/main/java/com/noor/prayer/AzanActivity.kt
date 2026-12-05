package com.noor.prayer

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class AzanActivity : Activity() {

    private var player: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prayerName = intent.getStringExtra("prayerName") ?: "Prayer"
        val timeLabel = intent.getStringExtra("timeLabel") ?: ""
        val soundMode = intent.getStringExtra("soundMode") ?: "10sec"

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

        startAzanAudio(soundMode)
    }

    private fun startAzanAudio(soundMode: String) {
        val resId = when (soundMode) {
            "full" -> R.raw.azan_full
            "takbir" -> R.raw.azan_takbir
            else -> R.raw.azan_10s
        }
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                val afd = resources.openRawResourceFd(resId)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setOnCompletionListener { stopAndFinish() }
                prepare()
                start()
            }
        } catch (_: Exception) {
            // Audio unavailable; keep screen visible until user dismisses
        }
    }

    private fun stopAndFinish() {
        player?.let {
            try {
                if (it.isPlaying) it.stop()
                it.release()
            } catch (_: Exception) {
            }
        }
        player = null
        finish()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }
}
