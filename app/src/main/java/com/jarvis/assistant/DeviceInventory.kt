package com.jarvis.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.PackageManager
import android.Manifest
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.app.role.RoleManager
import java.util.Locale

object DeviceInventory {
    private fun normalize(value: String): String =
        value.lowercase(Locale("ru", "RU"))
            .replace(Regex("[^а-яёa-z0-9]"), "")

    fun launchableApps(context: Context): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(intent, 0)
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(context.packageManager).toString().lowercase(Locale("ru", "RU")) }
    }

    fun findApp(context: Context, query: String): ResolveInfo? {
        val q = normalize(query)
        if (q.isBlank()) return null
        val apps = launchableApps(context)
        return apps.firstOrNull { normalize(it.loadLabel(context.packageManager).toString()) == q }
            ?: apps.firstOrNull {
                val label = normalize(it.loadLabel(context.packageManager).toString())
                label.contains(q) || q.contains(label)
            }
    }

    fun inventorySummary(context: Context): String {
        val apps = launchableApps(context)
        if (apps.isEmpty()) return "Сэр, я пока не смог получить список приложений."
        val names = apps.take(12).joinToString(", ") { it.loadLabel(context.packageManager).toString() }
        val tail = if (apps.size > 12) " и ещё ${apps.size - 12}" else ""
        return "Сэр, я обнаружил ${apps.size} приложений с иконкой запуска. Например: $names$tail."
    }

    fun appStatus(context: Context, name: String): String {
        val match = findApp(context, name)
        return if (match != null) {
            "Сэр, приложение ${match.loadLabel(context.packageManager)} установлено и доступно для запуска."
        } else {
            "Сэр, приложение $name среди доступных для запуска не обнаружено."
        }
    }

    fun capabilitiesSummary(context: Context): String {
        val pm = context.packageManager
        val items = mutableListOf<String>()
        if (pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) items.add("камера")
        if (pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)) items.add("Bluetooth")
        if (pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) items.add("телефонные вызовы")
        if (pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) items.add("микрофон")
        if (pm.hasSystemFeature(PackageManager.FEATURE_LOCATION)) items.add("геолокация")
        val permissions = mutableListOf<String>()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) permissions.add("микрофон разрешён")
        else permissions.add("микрофон требует разрешения")
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) permissions.add("контакты разрешены")
        else permissions.add("контакты требуют разрешения")
        if (Build.VERSION.SDK_INT >= 23 && Settings.canDrawOverlays(context)) permissions.add("плавающее окно разрешено")
        else permissions.add("плавающее окно требует разрешения")
        val alarm = Intent(AlarmClock.ACTION_SHOW_ALARMS).resolveActivity(pm) != null
        if (alarm) items.add("приложение будильника")
        return "Сэр, устройство поддерживает: ${items.distinct().joinToString(", ")}. По разрешениям: ${permissions.joinToString(", ")}."
    }
}
