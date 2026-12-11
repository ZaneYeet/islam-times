package com.noor.prayer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class AzanAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DISMISS) {
            AzanAudioPlayer.stop()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_ID)
            return
        }

        val soundMode = intent.getStringExtra("soundMode") ?: "off"
        if (soundMode == "off") return

        val prayerName = intent.getStringExtra("prayerName") ?: "Prayer"
        val timeLabel = intent.getStringExtra("timeLabel") ?: ""

        // Start audio immediately so it plays even if background activity launch is restricted
        AzanAudioPlayer.play(context, soundMode, prayerName) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_ID)
        }

        val activityIntent = Intent(context, AzanActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("prayerName", prayerName)
            putExtra("timeLabel", timeLabel)
            putExtra("soundMode", soundMode)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            200,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, AzanAlarmReceiver::class.java).apply {
            action = ACTION_DISMISS
        }
        val dismissPi = PendingIntent.getBroadcast(
            context,
            201,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Azan Alarms",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setSound(null, null)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ch)
        }

        val notif = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(prayerName)
            .setContentText(if (timeLabel.isNotEmpty()) "Time for $prayerName · $timeLabel" else "Time for $prayerName")
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(true)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(Notification.Action.Builder(null, "Dismiss", dismissPi).build())
            .build()

        runCatching { nm.notify(NOTIF_ID, notif) }
    }

    companion object {
        const val ACTION_DISMISS = "com.noor.prayer.DISMISS_AZAN"
        const val CHANNEL_ID = "azan_alarm"
        const val NOTIF_ID = 9001
    }
}
