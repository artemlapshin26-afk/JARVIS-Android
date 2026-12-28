package com.jarvis.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JarvisListeningService : Service(), TextToSpeech.OnInitListener {
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var restarting = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, "jarvis_listening")
                .setContentTitle("JARVIS активен")
                .setContentText("Фоновое голосовое управление включено")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setContentTitle("JARVIS активен")
                .setContentText("Фоновое голосовое управление включено")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        }
        startForeground(41, notification)
        tts = TextToSpeech(this, this)
        beginListening()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("jarvis_listening", "JARVIS — фоновое слушание", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("ru", "RU"))
            ready = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
            if (ready) { tts?.setPitch(0.74f); tts?.setSpeechRate(0.84f) }
        }
    }

    private fun speak(text: String) {
        if (ready) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_bg")
    }

    private fun beginListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) { scheduleRestart() }
                override fun onResults(results: android.os.Bundle?) {
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    handle(phrase)
                    scheduleRestart()
                }
                override fun onPartialResults(partialResults: android.os.Bundle?) {}
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            try { sr.startListening(intent) } catch (_: Exception) { scheduleRestart() }
        }
    }

    private fun scheduleRestart() {
        if (restarting) return
        restarting = true
        android.os.Handler(mainLooper).postDelayed({
            restarting = false
            if (recognizer != null) beginListening()
        }, 900)
    }

    private fun handle(raw: String) {
        val c = raw.lowercase(Locale("ru", "RU")).trim()
        when {
            listOf("который час", "скажи время", "сколько времени", "время").any { it in c } -> {
                val now = SimpleDateFormat("HH:mm", Locale("ru", "RU")).format(Date())
                speak("Сейчас $now.")
            }
            listOf("запусти chrome", "открой chrome", "запусти хром", "открой хром").any { it in c } -> launchChrome()
            listOf("запусти браузер", "открой браузер", "открой интернет", "запусти интернет").any { it in c } -> launchBrowser()
            listOf("открой gpt", "открой чат гпт", "открой chatgpt").any { it in c } -> openAi("https://chatgpt.com")
            listOf("открой claude", "открой клауд").any { it in c } -> openAi("https://claude.ai")
            listOf("ответь на звонок", "прими звонок", "ответь", "принять вызов").any { it in c } -> {
                if (JarvisInCallService.answerCurrentCall()) speak("Отвечаю на звонок, сэр.") else speak("Сейчас нет входящего звонка.")
            }
            listOf("отклони звонок", "сбрось звонок", "отклонить вызов", "не отвечай").any { it in c } -> {
                if (JarvisInCallService.rejectCurrentCall()) speak("Отклоняю вызов, сэр.") else speak("Сейчас нет входящего звонка.")
            }
            listOf("заверши разговор", "закончи звонок", "сбрось вызов").any { it in c } -> {
                if (JarvisInCallService.disconnectCurrentCall()) speak("Завершаю разговор, сэр.") else speak("Нет активного разговора.")
            }
            c.contains("останови джарвис") || c.contains("выключи слушание") -> {
                speak("Фоновое слушание остановлено.")
                stopSelf()
            }
            else -> speak("Сэр, я не совсем расслышал. Повторите, пожалуйста.")
        }
    }

    private fun launchChrome() {
        val intent = packageManager.getLaunchIntentForPackage("com.android.chrome")
        if (intent != null) { intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(intent); speak("Разумеется, сэр. Открываю Chrome.") }
        else launchBrowser()
    }

    private fun launchBrowser() {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(intent); speak("Разумеется, сэр. Открываю браузер.") } catch (_: Exception) { speak("Браузер не найден.") }
    }

    private fun openAi(url: String) {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val vpn = cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
        if (!vpn) { speak("Сэр, защищённое соединение не установлено. Сначала подключите Browsec."); return }
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        speak("VPN обнаружен. Открываю сервис.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}