package com.jarvis.assistant

import android.Manifest
import android.app.role.RoleManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import android.net.Uri
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var updateStatus: ((String) -> Unit)? = null
    private var voiceReady = false
    private var pendingCommand: String? = null
    private var pendingDescription: String? = null
    private var startBackgroundAfterPermission = false

    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> say(if (ok) "Доступ к контактам разрешён. Теперь я смогу называть сохранённые контакты." else "Без доступа к контактам я буду объявлять неизвестный номер.") }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            if (startBackgroundAfterPermission) startBackgroundListening() else listen()
        } else say("Сэр, разрешение на микрофон не предоставлено.")
        startBackgroundAfterPermission = false
    }

    private val notificationsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        say(if (ok) "Уведомления JARVIS разрешены." else "Уведомления отключены. Android может скрывать статус фоновой службы.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        setContent {
            var status by remember { mutableStateOf("Система готова. Нажмите кнопку и произнесите команду.") }
            updateStatus = { status = it }
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = Color(0xFF080D18)) {
                    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("J.A.R.V.I.S.", color = Color(0xFF61D9FF), fontSize = 34.sp)
                        Text("CINEMATIC  •  BALANCED", color = Color(0xFF8CA9BD), fontSize = 12.sp)
                        Spacer(Modifier.height(18.dp))
                        Button(onClick = { showAvatar() }, modifier = Modifier.fillMaxWidth()) { Text("ЗАПУСТИТЬ ПЛАВАЮЩЕГО JARVIS") }
                        OutlinedButton(onClick = { stopService(Intent(this@MainActivity, JarvisAvatarService::class.java)); say("Аватар JARVIS скрыт, сэр.") }, modifier = Modifier.fillMaxWidth()) { Text("СКРЫТЬ ПЛАВАЮЩЕГО JARVIS") }
                        Spacer(Modifier.height(14.dp))
                        Text(status, color = Color.White, fontSize = 17.sp)
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = {
                            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
                            else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("СЛУШАТЬ КОМАНДУ") }
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = {
                            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                startBackgroundListening()
                            } else {
                                startBackgroundAfterPermission = true
                                micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("ЗАПУСТИТЬ ФОНОВОЕ СЛУШАНИЕ") }
                        OutlinedButton(onClick = {
                            stopService(Intent(this@MainActivity, JarvisListeningService::class.java))
                            say("Фоновое слушание остановлено.")
                        }, modifier = Modifier.fillMaxWidth()) { Text("ОСТАНОВИТЬ ФОНОВОЕ СЛУШАНИЕ") }
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { say("Да, сэр?") }, modifier = Modifier.fillMaxWidth()) { Text("ПРОВЕРИТЬ ГОЛОС") }
                        Spacer(Modifier.height(24.dp))
                        OutlinedButton(onClick = { if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) say("Доступ к контактам уже разрешён.") else contactsPermission.launch(Manifest.permission.READ_CONTACTS) }, modifier = Modifier.fillMaxWidth()) { Text("РАЗРЕШИТЬ ДОСТУП К КОНТАКТАМ") }
                        Button(onClick = { requestDialerRole() }, modifier = Modifier.fillMaxWidth()) { Text("СДЕЛАТЬ JARVIS ПРИЛОЖЕНИЕМ ТЕЛЕФОНА") }
                        OutlinedButton(onClick = {
                            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                notificationsPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else say("Уведомления JARVIS уже разрешены.")
                        }, modifier = Modifier.fillMaxWidth()) { Text("РАЗРЕШИТЬ УВЕДОМЛЕНИЯ") }
                        OutlinedButton(onClick = {
                            try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                            catch (_: Exception) { say("Не удалось открыть настройки энергосбережения.") }
                        }, modifier = Modifier.fillMaxWidth()) { Text("НАСТРОИТЬ ФОНОВУЮ РАБОТУ HONOR") }
                        Text("GPT и Claude открываются только после обнаружения VPN.", color = Color(0xFF8CA9BD), fontSize = 12.sp)
                    }
                }
            }
        }
    }

    private fun showAvatar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            say("Сэр, разрешите JARVIS отображаться поверх других приложений.")
            startActivityForResult(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")), 701)
            return
        }
        try {
            startService(Intent(this, JarvisAvatarService::class.java))
            say("Плавающий помощник активирован, сэр.")
        } catch (_: Exception) {
            say("Не удалось запустить плавающего помощника.")
        }
    }

    private fun startBackgroundListening() {
        try {
            val intent = Intent(this, JarvisListeningService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            say("Фоновая служба запускается, сэр. Проверьте постоянное уведомление JARVIS.")
        } catch (_: SecurityException) {
            say("Сэр, Android не разрешил запуск микрофона в фоне. Проверьте разрешения и настройки батареи.")
        } catch (_: Exception) {
            say("Сэр, не удалось запустить фоновое слушание.")
        }
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val language = tts?.setLanguage(Locale("ru", "RU"))
            voiceReady = language != TextToSpeech.LANG_MISSING_DATA && language != TextToSpeech.LANG_NOT_SUPPORTED
            if (voiceReady) {
                tts?.setSpeechRate(0.84f)
                tts?.setPitch(0.74f)
                say("Добро пожаловать, сэр. Система готова. Чем могу быть полезен?")
            }
        }
    }

    private fun say(text: String) {
        updateStatus?.invoke(text)
        if (voiceReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            say("Сэр, распознавание речи недоступно.")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { updateStatus?.invoke("Слушаю вас, сэр…") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { updateStatus?.invoke("Обрабатываю команду…") }
                override fun onError(error: Int) { updateStatus?.invoke("Не распознано. Нажмите и попробуйте снова.") }
                override fun onResults(results: Bundle?) {
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    runCommand(phrase)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            }
            sr.startListening(intent)
        }
    }

    private fun runCommand(raw: String) {
        val command = raw.lowercase(Locale("ru", "RU")).trim()
        if (pendingCommand != null) {
            when {
                listOf("да", "верно", "правильно", "подтверждаю", "выполняй").any { command == it || command.startsWith("$it ") } -> {
                    val confirmed = pendingCommand!!
                    pendingCommand = null
                    pendingDescription = null
                    executeCommand(confirmed)
                }
                listOf("нет", "неверно", "неправильно", "отмена", "отмени").any { command == it || command.startsWith("$it ") } -> {
                    pendingCommand = null
                    pendingDescription = null
                    say("Понял, сэр. Команда отменена. Повторите правильную команду.")
                }
                listOf("повтори", "повтори команду", "что я сказал").any { it in command } -> {
                    say("Сэр, я понял: ${pendingDescription}. Подтвердите или отмените.")
                }
                else -> {
                    val nextDescription = describeCommand(command)
                    if (nextDescription != null) {
                        pendingCommand = command
                        pendingDescription = nextDescription
                        say("Предыдущую команду отменил. Сэр, я правильно понял: $nextDescription?")
                    } else say("Сэр, ответьте «да», «нет» или повторите команду.")
                }
            }
            return
        }
        val description = describeCommand(command)
        if (description == null) {
            say("Сэр, эту команду я пока не умею выполнять. Попробуйте другую.")
            return
        }
        pendingCommand = command
        pendingDescription = description
        say("Сэр, я правильно понял: $description? Скажите «да» или «нет».")
    }

    private fun describeCommand(command: String): String? = when {
        "который час" in command || "скажи время" in command || "сколько времени" in command || command == "время" -> "назвать текущее время"
        "открой gpt" in command || "открой чат гпт" in command || "открой chatgpt" in command -> "открыть ChatGPT после проверки VPN"
        "открой claude" in command || "открой клауд" in command -> "открыть Claude после проверки VPN"
        "будильник" in command -> "открыть будильники"
        "открой browsec" in command || "открой бровсек" in command -> "открыть Browsec"
        listOf("запусти chrome", "открой chrome", "запусти хром", "открой хром").any { it in command } -> "открыть Chrome"
        listOf("запусти браузер", "открой браузер", "открой интернет", "запусти интернет").any { it in command } -> "открыть браузер"
        command.startsWith("открой ") -> "открыть приложение ${command.removePrefix("открой ").trim()}"
        else -> null
    }

    private fun executeCommand(command: String) {
        when {
            "который час" in command || "скажи время" in command || "сколько времени" in command || command == "время" -> {
                val time = SimpleDateFormat("HH:mm", Locale("ru", "RU")).format(Date())
                say("Сейчас $time.")
            }
            "открой gpt" in command || "открой чат гпт" in command || "открой chatgpt" in command -> openAi("https://chatgpt.com")
            "открой claude" in command || "открой клауд" in command -> openAi("https://claude.ai")
            "будильник" in command -> {
                val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
                if (intent.resolveActivity(packageManager) != null) startActivity(intent) else say("Не нашёл приложение часов.")
            }
            "открой browsec" in command || "открой бровсек" in command -> openBrowsec()
            listOf("запусти chrome", "открой chrome", "запусти хром", "открой хром").any { it in command } -> openChrome()
            listOf("запусти браузер", "открой браузер", "открой интернет", "запусти интернет").any { it in command } -> openBrowser()
            command.startsWith("открой ") -> {
                val name = command.removePrefix("открой ").trim()
                val app = packageManager.getInstalledApplications(PackageManager.GET_META_DATA).firstOrNull {
                    packageManager.getApplicationLabel(it).toString().lowercase(Locale("ru", "RU")).contains(name)
                }
                val launch = app?.let { packageManager.getLaunchIntentForPackage(it.packageName) }
                if (launch != null) { startActivity(launch); say("Разумеется, сэр. Запускаю $name.") } else say("Приложение $name не найдено.")
            }
            else -> say("Сэр, эту команду я пока не умею выполнять.")
        }
    }

    private fun openChrome() {
        val launch = packageManager.getLaunchIntentForPackage("com.android.chrome")
        if (launch != null) { startActivity(launch); say("Разумеется, сэр. Открываю Chrome.") }
        else { openBrowser() }
    }

    private fun openBrowser() {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com"))
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
            say("Разумеется, сэр. Открываю браузер.")
        } else say("Сэр, браузер не найден.")
    }

    private fun requestDialerRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                if (roleManager.isRoleHeld(RoleManager.ROLE_DIALER)) {
                    say("JARVIS уже назначен приложением телефона по умолчанию.")
                } else {
                    startActivityForResult(roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER), 700)
                }
            } else say("На этом устройстве роль приложения телефона недоступна.")
        } else {
            say("Откройте настройки приложений и выберите JARVIS как приложение телефона по умолчанию.")
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 701) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)) {
                startService(Intent(this, JarvisAvatarService::class.java))
                say("Разумеется, сэр. Я буду рядом.")
            } else {
                say("Разрешение на отображение поверх приложений не предоставлено.")
            }
        }
        if (requestCode == 700) {
            say(if (resultCode == RESULT_OK) "JARVIS назначен приложением телефона по умолчанию." else "Назначение не выполнено. Вы можете повторить позже.")
        }
    }

    private fun vpnDetected(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
    }

    private fun openAi(url: String) {
        if (vpnDetected()) {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
            say("VPN обнаружен. Открываю сервис.")
        } else {
            say("Сэр, защищённое соединение не установлено. Подключите Browsec. AI-сервис не будет открыт.")
            openBrowsec()
        }
    }

    private fun openBrowsec() {
        val launch = packageManager.getLaunchIntentForPackage("com.browsec.vpn")
        if (launch != null) startActivity(launch)
        else {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://browsec.com/")))
            say("Browsec не найден. Открыл сайт.")
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
