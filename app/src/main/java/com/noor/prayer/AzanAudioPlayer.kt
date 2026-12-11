package com.noor.prayer

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

object AzanAudioPlayer {
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var stopRunnable: Runnable? = null

    @Synchronized
    fun play(context: Context, soundMode: String, prayerName: String, onDone: (() -> Unit)? = null) {
        stop()
        val appCtx = context.applicationContext

        if (soundMode == "tts") {
            playTts(appCtx, prayerName, onDone)
            return
        }

        val durationLimitMs: Long = when (soundMode) {
            "10sec" -> 10_000L
            "takbir" -> 13_500L
            else -> 0L
        }

        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                val afd = appCtx.resources.openRawResourceFd(R.raw.azan_full)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setOnCompletionListener {
                    stop()
                    onDone?.invoke()
                }
                prepare()
                start()
            }
            if (durationLimitMs > 0L) {
                val r = Runnable {
                    stop()
                    onDone?.invoke()
                }
                stopRunnable = r
                mainHandler.postDelayed(r, durationLimitMs)
            }
        } catch (_: Exception) {
            stop()
        }
    }

    private fun playTts(appCtx: Context, prayerName: String, onDone: (() -> Unit)?) {
        val cleanName = prayerName.replace("Test Azan", "Asr").trim().ifEmpty { "Prayer" }
        val phrase = "$cleanName time. $cleanName time. $cleanName time."
        var engine: TextToSpeech? = null
        engine = TextToSpeech(appCtx) { status ->
            if (status != TextToSpeech.SUCCESS) {
                stop()
                onDone?.invoke()
                return@TextToSpeech
            }
            val active = engine ?: return@TextToSpeech
            active.language = Locale.getDefault()
            active.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            active.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        stop()
                        onDone?.invoke()
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        stop()
                        onDone?.invoke()
                    }
                }
            })
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_ALARM)
            }
            active.speak(phrase, TextToSpeech.QUEUE_FLUSH, params, "noor_azan_tts")
        }
        tts = engine
    }

    @Synchronized
    fun stop() {
        stopRunnable?.let { mainHandler.removeCallbacks(it) }
        stopRunnable = null

        player?.let {
            runCatching { if (it.isPlaying) it.stop() }
            runCatching { it.release() }
        }
        player = null

        tts?.let {
            runCatching { it.stop() }
            runCatching { it.shutdown() }
        }
        tts = null
    }
}
