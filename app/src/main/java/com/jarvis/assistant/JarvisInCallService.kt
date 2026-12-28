package com.jarvis.assistant

import android.app.InCallService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile

class JarvisInCallService : InCallService() {
    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        currentCall = call
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                if (state == Call.STATE_DISCONNECTED) currentCall = null
                if (state == Call.STATE_RINGING) showIncomingCallNotification(call)
                else if (state == Call.STATE_ACTIVE) {
                    getSystemService(NotificationManager::class.java).cancel(CALL_NOTIFICATION_ID)
                }
            }
        })
        if (call.state == Call.STATE_RINGING) showIncomingCallNotification(call)
    }

    override fun onCallRemoved(call: Call) {
        if (currentCall == call) currentCall = null
        getSystemService(NotificationManager::class.java).cancel(CALL_NOTIFICATION_ID)
        super.onCallRemoved(call)
    }

    private fun showIncomingCallNotification(call: Call) {
        val manager = getSystemService(NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CALL_CHANNEL, "Входящие звонки JARVIS", NotificationManager.IMPORTANCE_HIGH))
        }
        val screen = Intent(this, CallScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val fullScreen = PendingIntent.getActivity(this, 1, screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = if (android.os.Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CALL_CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("Входящий звонок")
            .setContentText(call.details.handle?.schemeSpecificPart ?: "Неизвестный номер")
            .setCategory(Notification.CATEGORY_CALL)
            .setPriority(Notification.PRIORITY_MAX)
            .setFullScreenIntent(fullScreen, true)
            .setOngoing(true)
            .build()
        manager.notify(CALL_NOTIFICATION_ID, notification)
    }

    companion object {
        private const val CALL_CHANNEL = "jarvis_calls"
        private const val CALL_NOTIFICATION_ID = 72
        @Volatile private var currentCall: Call? = null
        fun currentCallForScreen(): Call? = currentCall

        fun answerCurrentCall(): Boolean {
            val call = currentCall ?: return false
            if (call.state != Call.STATE_RINGING) return false
            call.answer(VideoProfile.STATE_AUDIO_ONLY)
            return true
        }

        fun rejectCurrentCall(): Boolean {
            val call = currentCall ?: return false
            if (call.state != Call.STATE_RINGING) return false
            call.reject(false, null)
            currentCall = null
            return true
        }

        fun disconnectCurrentCall(): Boolean {
            val call = currentCall ?: return false
            if (call.state != Call.STATE_ACTIVE && call.state != Call.STATE_DIALING) return false
            call.disconnect()
            currentCall = null
            return true
        }
    }
}