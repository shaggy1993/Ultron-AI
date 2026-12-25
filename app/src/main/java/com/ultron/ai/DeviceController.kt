```kotlin
package com.ultron.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
class DeviceController(private val context: Context) {

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val appCache = ConcurrentHashMap<String, Pair<String, String>>()
    private val contactCache = ConcurrentHashMap<String, String>()

    private val appAliases = mapOf(
        "yt" to "youtube",
        "यूट्यूब" to "youtube",
        "insta" to "instagram",
        "इंस्टाग्राम" to "instagram",
        "wa" to "whatsapp",
        "व्हाट्सएप" to "whatsapp",
        "व्हाट्सऐप" to "whatsapp",
        "fb" to "facebook",
        "फेसबुक" to "facebook",
        "maps" to "maps",
        "मैप्स" to "maps",
        "gpay" to "gpay",
        "paytm" to "paytm",
        "phonepe" to "phonepe",
        "playstore" to "play store",
        "प्ले स्टोर" to "play store",
        "chrome" to "chrome",
        "क्रोम" to "chrome",
        "settings" to "settings",
        "सेटिंग्स" to "settings",
        "gallery" to "gallery",
        "गैलरी" to "gallery",
        "bgmi" to "battlegrounds"
    )

    init {
        bgScope.launch {
            refreshAppCache()
            refreshContactCache()
        }
    }

    fun refreshAppCache() {
        try {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val apps = pm.queryIntentActivities(intent, 0)
            appCache.clear()
            for (info in apps) {
                val label = info.loadLabel(pm).toString().trim()
                val pkg = info.activityInfo.packageName
                if (label.isNotEmpty()) {
                    appCache[label.lowercase(Locale.ROOT)] = Pair(label, pkg)
                }
            }
        } catch (_: Exception) {}
    }

    fun refreshContactCacheAsync() {
        bgScope.launch { refreshContactCache() }
    }

    fun refreshContactCache() {
        if (ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_CONTACTS
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        try {
            val projection = arrayOf(
              ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection, null, null, null
            )?.use { cursor ->
                contactCache.clear()
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)?.trim()?.lowercase(Locale.ROOT) ?: continue
                    val num = cursor.getString(1)?.trim() ?: continue
                    if (name.isNotEmpty() && num.isNotEmpty()) contactCache.putIfAbsent(name, num)
                }
            }
        } catch (_: Exception) {}
    }
    fun openAppByName(spokenName: String): String {
        val rawQuery = spokenName.trim().lowercase(Locale.ROOT)
        if (rawQuery.isEmpty()) return "App ka naam boliye."
        if (appCache.isEmpty()) refreshAppCache()

        val query = appAliases[rawQuery] ?: rawQuery
        val match = appCache[query]
            ?: appCache.entries.firstOrNull { it.key.startsWith(query) }?.value
            ?: appCache.entries.firstOrNull { it.key.contains(query) }?.value
            ?: appCache.entries.firstOrNull { query.contains(it.key) }?.value

        if (match != null) {
            val (label, pkg) = match
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(launchIntent)
                    "$label khol diya."
                } catch (_: Exception) {
                    "$label open nahi ho paya."
                }
            }
        }
        return "$spokenName phone mein nahi mila."
    }

    fun setFlashlight(enable: Boolean): String {
        return try {
            val camManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList.firstOrNull { id ->
                camManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "Flashlight available nahi hai."
            camManager.setTorchMode(cameraId, enable)
            if (enable) "Torch on." else "Torch off."
        } catch (e: Exception) {
            "Torch error: ${e.message}"
        }
    }

    fun adjustVolume(action: String): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return when (action) {
            "up" -> {
              audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                "Volume up."
            }
            "down" -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                "Volume down."
            }
            "max" -> {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
                "Volume full."
            }
            "mute" -> {
              audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                "Muted."
            }
            "vibrate" -> {
                try {
                    audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    "Vibrate mode on."
                } catch (_: Exception) {
                    "Do Not Disturb permission ke karan vibrate mode change nahi hua."
                }
            }
            "ring" -> {
                try {
                    audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    "Ring mode on."
                } catch (_: Exception) {
                    "Do Not Disturb permission ke karan ring mode change nahi hua."
                }
            }
            else -> "Done."
        }
    }

    fun sendMediaKey(keyCode: Int, reply: String): String {
      val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return reply
    }

    fun setBrightness(level: String): String {
        if (!Settings.System.canWrite(context)) {
            safeStartActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            )
            return "Brightness ke liye Modify System Settings allow karein."
        }
        val value = when (level) {
            "max", "full", "high" -> 255
            "low", "min" -> 35
            else -> 135
        }
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        return "Brightness $level."
    }

    fun callContactOrNumber(target: String): String {
        val cleaned = target.trim()
        val digitsOnly = cleaned.replace(Regex("""[^0-9+]"""), "")
        val number = if (digitsOnly.length >= 7) digitsOnly else findPhoneNumberFast(cleaned)
        if (number.isNullOrBlank()) return "$cleaned contacts mein nahi mila."

        val hasCallPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:${Uri.encode(number)}")
        }
        return if (safeStartActivity(intent)) "$cleaned ko call laga raha hoon."
        else "Call app open nahi ho paya."
    }
    fun sendWhatsAppMessage(contactName: String, message: String): String {
        val number = findPhoneNumberFast(contactName) ?: return "$contactName ka number nahi mila."
        val digits = number.replace(Regex("""[^0-9]"""), "").trimStart('0')
        val normalized = if (digits.length == 10) "91$digits" else digits
        val url = "https://wa.me/$normalized?text=${URLEncoder.encode(message, "UTF-8")}"
        if (!safeStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
            return "WhatsApp open nahi ho paya."
        }
        UltronAccessibilityService.instance?.clickAnyDelayed(listOf("Send", "भेजें"), 1800L)
        return "$contactName ko WhatsApp bhej raha hoon."
    }

    fun navigateToPlace(destination: String): String {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(destination)}")).apply {
            setPackage("com.google.android.apps.maps")
        }
        return if (safeStartActivity(intent)) {
            "$destination ka navigation start."
        } else {
          } else {
            safeStartActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(destination)}"))
            )
            "$destination Maps par khol diya."
        }
    }

    fun openSystemPanel(panel: String): String {
        val action = when (panel) {
            "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            "internet", "data" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        safeStartActivity(Intent(action))
        return "$panel settings open."
    }

    fun searchYouTube(query: String): String {
        val intent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
        }
        return if (safeStartActivity(intent)) {
            "YouTube par $query."
        } else {
            safeStartActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}"))
            )
            "YouTube par $query khol diya."
        }
    }

    fun searchGoogle(query: String): String {
        safeStartActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}"))
        )
        return "Google par $query search."
    }

    fun openCamera(videoMode: Boolean = false): String {
        val action = if (videoMode) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        return if (safeStartActivity(Intent(action))) {
            if (videoMode) "Video camera ready." else "Camera open."
        } else {
          "Camera open nahi ho paya."
        }
    }

    fun setTimerMinutes(minutes: Int): String {
        val safeMins = minutes.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeMins * 60)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Ultron Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        return if (safeStartActivity(intent)) "$safeMins minute timer set."
        else "Clock app timer set nahi kar paya."
    }

    fun setAlarm(hour: Int, minute: Int): String {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Ultron Alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
          return if (safeStartActivity(intent)) String.format(Locale.ROOT, "%02d:%02d alarm set.", hour, minute)
        else "Clock app alarm set nahi kar paya."
    }

    fun getBatteryStatus(): String {
        val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val plugged = status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val chg = if (plugged != 0) ", charging on hai" else ""
        return if (pct >= 0) "Battery $pct percent hai$chg." else "Battery status nahi mila."
    }

    fun getCurrentTimeText(): String {
        val fmt = SimpleDateFormat("hh:mm a, EEEE dd MMMM yyyy", Locale.getDefault())
        return "Abhi samay hai ${fmt.format(Date())}."
    }
    private fun safeStartActivity(intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun findPhoneNumberFast(nameQuery: String): String? {
        if (contactCache.isEmpty()) refreshContactCache()
        val q = nameQuery.trim().lowercase(Locale.ROOT)
        return contactCache[q]
            ?: contactCache.entries.firstOrNull { it.key.startsWith(q) }?.value
            ?: contactCache.entries.firstOrNull { it.key.contains(q) }?.value
    }
}
```
              
