package net.kuafuai.andee

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object Care {
    private const val SITE = "https://ultron-by-ummid.onrender.com"
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var started = false
    private var batteryTold = false
    private var storageTold = false
    private var siteTold = false
    private var ticks = 0

    private fun speak(s: String) {
        tts?.speak(s, TextToSpeech.QUEUE_ADD, null, "care")
    }

    private fun say(c: Context, s: String) {
        main.post {
            Toast.makeText(c, s, Toast.LENGTH_LONG).show()
            if (tts != null) speak(s)
            else tts = TextToSpeech(c.applicationContext) {
                if (it == TextToSpeech.SUCCESS) {
                    tts?.language = java.util.Locale("hi", "IN")
                    speak(s)
                }
            }
        }
    }

    private fun battery(c: Context) = c.getSystemService(BatteryManager::class.java)
    private fun level(c: Context) = battery(c).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    private fun freeGb() = StatFs(Environment.getDataDirectory().path).availableBytes / 1_000_000_000.0

    private fun start(c: Context) {
        if (started) return
        started = true
        val app = c.applicationContext
        val task = object : Runnable {
            override fun run() {
                val low = level(app) <= 20 && !battery(app).isCharging
                if (low && !batteryTold) say(app, "उम्मीद, बैटरी ${level(app)} प्रतिशत है, चार्ज पर लगा दो")
                batteryTold = low
                val full = freeGb() < 2
                if (full && !storageTold) say(app, "उम्मीद, स्टोरेज बहुत कम बचा है")
                storageTold = full
                report(app)
                ticks++
                main.postDelayed(this, 60000)
            }
        }
        main.post(task)
    }

    private fun site(c: Context, asked: Boolean) {
        thread {
            var problem = ""
            for (attempt in 1..2) {
                problem = try {
                    val h = URL(SITE).openConnection() as HttpURLConnection
                    h.connectTimeout = 90000
                    h.readTimeout = 90000
                    val code = h.responseCode
                    h.disconnect()
                    if (code < 400) "" else "error $code"
                } catch (e: Exception) {
                    "जवाब नहीं आ रहा"
                }
                if (problem == "") break
                Thread.sleep(20000)
            }
            if (problem != "" && (asked || !siteTold))
                say(c, "उम्मीद, आपकी अल्ट्रॉन वेबसाइट में दिक्कत आ रही है: $problem")
            if (problem == "" && asked) say(c, "अल्ट्रॉन वेबसाइट खुल रही है")
            siteTold = problem != ""
        }
    }

    private fun report(c: Context) {
        val times = listOf(480, 600, 840, 960, 1290)
        val day = java.util.Calendar.getInstance()
        var now = day.get(java.util.Calendar.HOUR_OF_DAY) * 60 + day.get(java.util.Calendar.MINUTE)
        if (now < times[0]) {
            day.add(java.util.Calendar.DATE, -1)
            now = 1440
        }
        val slot = "${day.get(java.util.Calendar.YEAR)}-${day.get(java.util.Calendar.DAY_OF_YEAR)}-${times.last { it <= now }}"
        val prefs = c.getSharedPreferences("care", Context.MODE_PRIVATE)
        if (prefs.getString("slot", "") == slot) return
        val net = c.getSystemService(android.net.ConnectivityManager::class.java)
        val online = net.getNetworkCapabilities(net.activeNetwork)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        if (!online) return
        prefs.edit().putString("slot", slot).apply()
        site(c, true)
    }

    fun handle(c: Context, t: String): Boolean {
        start(c)
        if (Regex("(अल्ट्रोन|वेबसाइट) (वेबसाइट )?(को )?(चेक करो|चेक कर लो|कैसी है)").matches(t)) {
            site(c, true)
            return true
        }
        if (Regex("(फोन का हाल|बैटरी कितनी है|स्टोरेज कितना (बचा )?है)( बताओ)?").matches(t)) {
            say(c, "बैटरी ${level(c)} प्रतिशत, स्टोरेज ${"%.1f".format(freeGb())} जीबी खाली")
            return true
        }
        val empty = Regex("(कचरा|बिन|रीसायकल बिन) (खाली करो|खाली कर दो)").matches(t)
        val delete = t.contains("स्क्रीनशोट") && (t.contains("डिलीट") || t.contains("हटा"))
        if (!empty && !delete) return false

        val perm = if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_IMAGES"
            else "android.permission.READ_EXTERNAL_STORAGE"
        if (c.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
            say(c, "पहले Permissions में Photos को Allow all करें")
            c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }

        var like = "%screenshot%"
        var before = Long.MAX_VALUE
        if (delete) {
            val m = Regex("(?:(\\S+) (?:के|वाले) )?(पुराने )?(सारे |सभी |सब )?(पुराने )?स्क्रीनशोट(?: सब)? (?:डिलीट|हटा).*")
                .matchEntire(t)
            val apps = mapOf("टर्मक्स" to "termux", "इंस्टाग्राम" to "instagram", "इंस्टा" to "instagram",
                "व्हाट्सएप" to "whatsapp", "क्रोम" to "chrome", "यूट्यूब" to "youtube",
                "क्लोड" to "claude", "क्लाउड" to "claude", "टेलीग्राम" to "telegram")
            val word = m?.groupValues?.get(1).orEmpty()
            val old = m != null && (m.groupValues[2] + m.groupValues[4]).isNotEmpty()
            val all = m != null && m.groupValues[3].isNotEmpty()
            val app = apps[word]
            if (m == null || (word.isNotEmpty() && app == null) || (app == null && !old && !all)) {
                say(c, "ऐसे बोलें: टर्मक्स के सारे स्क्रीनशॉट डिलीट करो, या पुराने स्क्रीनशॉट डिलीट करो")
                return true
            }
            if (app != null) like = "%screenshot%$app%"
            if (old) before = System.currentTimeMillis() / 1000 - 7 * 86400
        }

        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val q = Bundle()
        q.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "_display_name LIKE ? AND date_added < ?")
        q.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(like, before.toString()))
        if (empty) q.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        val found = mutableListOf<Uri>()
        c.contentResolver.query(base, arrayOf("_id"), q, null)?.use {
            while (it.moveToNext() && found.size < 100) found.add(ContentUris.withAppendedId(base, it.getLong(0)))
        }
        if (found.isEmpty()) {
            say(c, "कोई स्क्रीनशॉट नहीं मिला")
            return true
        }
        val request: PendingIntent =
            if (empty) MediaStore.createDeleteRequest(c.contentResolver, found)
            else MediaStore.createTrashRequest(c.contentResolver, found, true)
        say(c, "${found.size} स्क्रीनशॉट मिले। देखकर Allow दबाएँ")
        if (Build.VERSION.SDK_INT >= 34) {
            val o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            request.send(c, 0, null, null, null, null, o.toBundle())
        } else request.send()
        return true
    }
}
