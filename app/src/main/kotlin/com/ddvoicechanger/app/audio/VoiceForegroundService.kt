package com.ddvoicechanger.app.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.ddvoicechanger.app.MainActivity
import com.ddvoicechanger.app.R

class VoiceForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                VoiceEngineController.stopLiveEngine()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CALL_KEEP_NORMAL -> {
                VoiceEngineController.dismissCallPrompt(this)
                VoiceEngineController.stopLiveEngine()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CALL_ACTIVATE, ACTION_START -> {
                val notif = buildLiveNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIF_LIVE_ID,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                    )
                } else {
                    startForeground(NOTIF_LIVE_ID, notif)
                }
                dismissCallPromptNotification(this)
                VoiceEngineController.startLiveEngine(this)
            }
            ACTION_RECORD_NOTE -> {
                val notif = buildLiveNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIF_LIVE_ID,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                    )
                } else {
                    startForeground(NOTIF_LIVE_ID, notif)
                }
                VoiceEngineController.startVoiceNoteRecording(this)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!VoiceEngineController.state.value.keepAliveInBackground) {
            VoiceEngineController.stopLiveEngine()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        VoiceEngineController.stopLiveEngine()
        super.onDestroy()
    }

    private fun buildLiveNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, VoiceForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val st = VoiceEngineController.state.value
        return NotificationCompat.Builder(this, CHANNEL_LIVE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ddvoicechanger Active · ${st.mode.title}")
            .setContentText("Tap to open studio or stop & restore clean mic")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop & Restore Mic", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_LIVE = "ddvc_live"
        private const val CHANNEL_CALL = "ddvc_call_prompt"
        private const val NOTIF_LIVE_ID = 1001
        private const val NOTIF_CALL_ID = 1002

        const val ACTION_START = "com.ddvoicechanger.app.action.START"
        const val ACTION_STOP = "com.ddvoicechanger.app.action.STOP"
        const val ACTION_RECORD_NOTE = "com.ddvoicechanger.app.action.RECORD_NOTE"
        const val ACTION_CALL_ACTIVATE = "com.ddvoicechanger.app.action.CALL_ACTIVATE"
        const val ACTION_CALL_KEEP_NORMAL = "com.ddvoicechanger.app.action.CALL_KEEP_NORMAL"

        fun startLiveService(context: Context) {
            val intent = Intent(context, VoiceForegroundService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun startVoiceNoteService(context: Context) {
            val intent = Intent(context, VoiceForegroundService::class.java).setAction(ACTION_RECORD_NOTE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopServiceAndEngine(context: Context) {
            VoiceEngineController.stopLiveEngine()
            context.stopService(Intent(context, VoiceForegroundService::class.java))
        }

        fun showCallPromptNotification(context: Context) {
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val activatePi = PendingIntent.getService(
                context,
                21,
                Intent(context, VoiceForegroundService::class.java).setAction(ACTION_CALL_ACTIVATE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val keepPi = PendingIntent.getService(
                context,
                22,
                Intent(context, VoiceForegroundService::class.java).setAction(ACTION_CALL_KEEP_NORMAL),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val openPi = PendingIntent.getActivity(
                context,
                23,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_CALL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Phone Call Active · Clean Mic")
                .setContentText("Activate ${VoiceEngineController.state.value.mode.title} for USB-C/Speaker call?")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .addAction(0, "Activate Voice", activatePi)
                .addAction(0, "Keep Clean Mic", keepPi)
                .build()
            nm.notify(NOTIF_CALL_ID, notif)
        }

        fun dismissCallPromptNotification(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_CALL_ID)
        }

        private fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_LIVE) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_LIVE, "Live Voice Studio", NotificationManager.IMPORTANCE_LOW)
                )
            }
            if (nm.getNotificationChannel(CHANNEL_CALL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_CALL, "Call Mode Prompts", NotificationManager.IMPORTANCE_HIGH)
                )
            }
        }
    }
}
