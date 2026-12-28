package com.jarvis.assistant

import android.telecom.InCallService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import java.util.Locale
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile

class JarvisInCallService : InCallService(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var announcedCall: Call? = null

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("ru", "RU"))
            ttsReady = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
            if (ttsReady) { tts?.setPitch(0.78f); tts?.setSpeechRate(0.86f) }
        }
    }

    private fun announceCaller(call: Call) {
        if (announcedCall === call) return
        announcedCall = call
        val handle = call.details.handle
        val number = handle?.schemeSpecificPart
        val phrase = when {
            handle == null || number.isNullOrBlank() -> "Сэр, вам звонит абонент со скрытым номером."
            checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED -> "Сэр, вам звонит неизвестный номер."
            else -> {
                val contactName = try {
                    val lookup = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
                    contentResolver.query(lookup, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
                } catch (_: Exception) { null }
                if (contactName.isNullOrBlank()) "Сэр, вам звонит неизвестный номер."
                else "Сэр, вам звонит $contactName."
            }
        }
        if (ttsReady) tts?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "incoming_caller")
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        currentCall = call
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                if (state == Call.STATE_DISCONNECTED) currentCall = null
                if (state == Call.STATE_RINGING) { showIncomingCallNotification(call); announceCaller(call) }
                else if (state == Call.STATE_ACTIVE) {
                    getSystemService(NotificationManager::class.java).cancel(CALL_NOTIFICATION_ID)
                }
            }
        })
        if (call.state == Call.STATE_RINGING) { showIncomingCallNotification(call); announceCaller(call) }
    }

    override fun onCallRemoved(call: Call) {
        if (currentCall == call) currentCall = null
        getSystemService(NotificationManager::class.java).cancel(CALL_NOTIFICATION_ID)
        if (announcedCall === call) announcedCall = null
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

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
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