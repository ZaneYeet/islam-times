package com.noor.prayer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AzanAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val soundMode = intent.getStringExtra("soundMode") ?: "off"
        if (soundMode == "off") return

        val launch = Intent(context, AzanActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("prayerName", intent.getStringExtra("prayerName") ?: "Prayer")
            putExtra("timeLabel", intent.getStringExtra("timeLabel") ?: "")
            putExtra("soundMode", soundMode)
        }
        context.startActivity(launch)
    }
}
