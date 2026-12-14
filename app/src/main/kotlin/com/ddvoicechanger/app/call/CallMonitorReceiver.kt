package com.ddvoicechanger.app.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import com.ddvoicechanger.app.audio.VoiceEngineController

class CallMonitorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        when (state) {
            TelephonyManager.EXTRA_STATE_OFFHOOK,
            TelephonyManager.EXTRA_STATE_RINGING -> {
                VoiceEngineController.onCallStarted(context.applicationContext)
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                VoiceEngineController.onCallEnded(context.applicationContext)
            }
        }
    }
}
