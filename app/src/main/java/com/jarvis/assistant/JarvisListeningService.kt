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
import android.speech.tts.UtteranceProgressListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JarvisListeningService : Service(), TextToSpeech.OnInitListener {
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var restarting = false
    private var isSpeaking = false
    private var stopping = false
    private var pendingCommand: String? = null
    private var pendingDescription: String? = null
    private var awaitingCommand = false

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
            if (ready) {
                tts?.setPitch(0.74f)
                tts?.setSpeechRate(0.84f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { isSpeaking = true }
                    override fun onDone(utteranceId: String?) {
                        android.os.Handler(mainLooper).post {
                            isSpeaking = false
                            restarting = false
                            if (recognizer != null && !isSpeaking && !stopping) beginListening()
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        android.os.Handler(mainLooper).post { isSpeaking = false; scheduleRestart() }
                    }
                })
            }
        }
    }

    private fun speak(text: String) {
        if (ready) {
            isSpeaking = true
            val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_bg")
            if (result == TextToSpeech.ERROR) { isSpeaking = false; scheduleRestart() }
        } else scheduleRestart()
    }

    private fun beginListening() {
        if (stopping || isSpeaking || !SpeechRecognizer.isRecognitionAvailable(this)) return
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
        if (restarting || isSpeaking || stopping) return
        restarting = true
        android.os.Handler(mainLooper).postDelayed({
            restarting = false
            if (recognizer != null) beginListening()
        }, 900)
    }

    private fun handle(raw: String) {
        val c = raw.lowercase(Locale("ru", "RU")).trim()
        if (pendingCommand == null && awaitingCommand) {
            awaitingCommand = false
            handleActivatedCommand(c)
            return
        }
        if (pendingCommand == null) {
            val hasWakeWord = c == "джарвис" || c.startsWith("джарвис ") || c.startsWith("джарвис,") ||
                c == "jarvis" || c.startsWith("jarvis ") || c.startsWith("jarvis,")
            if (!hasWakeWord) return
            val spokenCommand = c.removePrefix("джарвис").removePrefix("jarvis").trimStart(' ', ',', '.', '!', '?')
            if (spokenCommand.isBlank()) {
                awaitingCommand = true
                speak("Слушаю вас, сэр.")
                return
            }
            handleActivatedCommand(spokenCommand)
            return
        }
        if (pendingCommand != null) {
            when {
                listOf("да", "верно", "правильно", "подтверждаю", "выполняй").any { c == it || c.startsWith("$it ") } -> {
                    val confirmed = pendingCommand!!
                    pendingCommand = null
                    pendingDescription = null
                    executeCommand(confirmed)
                }
                listOf("нет", "неверно", "неправильно", "отмена", "отмени").any { c == it || c.startsWith("$it ") } -> {
                    pendingCommand = null
                    pendingDescription = null
                    speak("Понял, сэр. Команда отменена. Повторите правильную команду.")
                }
                listOf("повтори", "повтори команду", "что я сказал").any { it in c } -> {
                    speak("Сэр, я понял: ${pendingDescription}. Подтвердите или отмените.")
                }
                else -> {
                    val nextDescription = describeCommand(c)
                    if (nextDescription != null) {
                        pendingCommand = c
                        pendingDescription = nextDescription
                        speak("Предыдущую команду отменил. Сэр, я правильно понял: $nextDescription?")
                    } else {
                        speak("Сэр, ответьте «да», «нет» или повторите команду.")
                    }
                }
            }
            return
        }
        val description = describeCommand(c)
        if (description == null) {
            speak("Сэр, я не распознал поддерживаемую команду. Повторите, пожалуйста.")
            return
        }
        pendingCommand = c
        pendingDescription = description
        speak("Сэр, я правильно понял: $description? Скажите «да» или «нет».")
    }

    private fun handleActivatedCommand(c: String) {
        if (isAppInventoryQuery(c)) {
            speak(DeviceInventory.inventorySummary(this))
            return
        }
        if (isCapabilitiesQuery(c)) {
            speak(DeviceInventory.capabilitiesSummary(this))
            return
        }
        val appQuery = extractAppQuery(c)
        if (appQuery != null) {
            speak(DeviceInventory.appStatus(this, appQuery))
            return
        }
        if (isTimeQuery(c)) {
            executeCommand("сколько времени")
            return
        }
        val description = describeCommand(c)
        if (description == null) {
            speak("Сэр, я не распознал поддерживаемую команду. Повторите, пожалуйста.")
            return
        }
        pendingCommand = c
        pendingDescription = description
        speak("Сэр, я правильно понял: $description? Скажите «да» или «нет».")
    }

    private fun isAppInventoryQuery(c: String): Boolean {
        val q = c.lowercase(Locale("ru", "RU"))
        return listOf("какие приложения установлены", "что установлено", "что у меня установлено",
            "какие у меня приложения", "покажи приложения", "список приложений").any { q.contains(it) }
    }

    private fun isCapabilitiesQuery(c: String): Boolean {
        val q = c.lowercase(Locale("ru", "RU"))
        return listOf("что ты умеешь", "что умеешь", "что доступно на телефоне",
            "какие функции доступны", "что есть в телефоне", "возможности телефона").any { q.contains(it) }
    }

    private fun extractAppQuery(c: String): String? {
        val q = c.lowercase(Locale("ru", "RU")).trim().removeSuffix("?").trim()
        val prefixes = listOf("есть ли у меня ", "есть ли на телефоне ", "есть ли приложение ",
            "у меня установлен ", "установлено ли ", "проверь приложение ")
        val prefix = prefixes.firstOrNull { q.startsWith(it) } ?: return null
        return q.removePrefix(prefix).trim().removePrefix("приложение ").trim().takeIf { it.isNotBlank() }
    }

    private fun isTimeQuery(c: String): Boolean {
        val q = c.lowercase(Locale("ru", "RU")).replace(Regex("[^а-яёa-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        return listOf("который час", "который сейчас час", "скажи время", "назови время",
            "сколько времени", "сколько время", "сколько сейчас времени", "подскажи время",
            "время", "время сейчас").any { q == it || q.contains(it) }
    }

    private fun describeCommand(c: String): String? = when {
        isTimeQuery(c) -> "назвать текущее время"
        listOf("запусти chrome", "открой chrome", "запусти хром", "открой хром").any { it in c } -> "открыть Chrome"
        listOf("запусти браузер", "открой браузер", "открой интернет", "запусти интернет").any { it in c } -> "открыть браузер"
        listOf("открой gpt", "открой чат гпт", "открой chatgpt").any { it in c } -> "открыть ChatGPT после проверки VPN"
        listOf("открой claude", "открой клауд").any { it in c } -> "открыть Claude после проверки VPN"
        listOf("ответь на звонок", "прими звонок", "ответь", "принять вызов").any { it in c } -> "ответить на входящий звонок"
        listOf("отклони звонок", "сбрось звонок", "отклонить вызов", "не отвечай").any { it in c } -> "отклонить входящий звонок"
        listOf("заверши разговор", "закончи звонок", "сбрось вызов").any { it in c } -> "завершить текущий звонок"
        c.contains("останови джарвис") || c.contains("выключи слушание") -> "остановить фоновое слушание JARVIS"
        c.startsWith("открой ") || c.startsWith("запусти ") -> "открыть приложение ${c.substringAfter(' ').trim()}"
        else -> null
    }

    private fun executeCommand(c: String) {
        when {
            isTimeQuery(c) -> {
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
                stopping = true
                speak("Фоновое слушание остановлено.")
                android.os.Handler(mainLooper).postDelayed({ stopSelf() }, 2500)
            }
            c.startsWith("открой ") || c.startsWith("запусти ") -> launchInstalledApp(c.substringAfter(' ').trim())
            else -> speak("Сэр, я не совсем расслышал. Повторите, пожалуйста.")
        }
    }

    private fun launchInstalledApp(query: String) {
        if (query.isBlank()) {
            speak("Какое приложение открыть, сэр?")
            return
        }
        val match = DeviceInventory.findApp(this, query)
        val launchIntent = match?.let {
            packageManager.getLaunchIntentForPackage(it.activityInfo.packageName)
        }
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(launchIntent)
                speak("Разумеется, сэр. Открываю ${match.loadLabel(packageManager)}.")
            } catch (_: Exception) {
                speak("Приложение найдено, но запустить его не удалось, сэр.")
            }
        } else {
            speak("Сэр, приложение $query не обнаружено среди доступных для запуска.")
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
        stopping = true
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}