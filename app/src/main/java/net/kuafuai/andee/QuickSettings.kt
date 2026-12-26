package net.kuafuai.andee

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast

object QuickSettings {
    private val pages = listOf(
        "WIFI_SETTINGS" to "wifi,वाईफाई",
        "BLUETOOTH_SETTINGS" to "bluetooth,ब्लूटूथ",
        "DISPLAY_SETTINGS" to "display,डिस्प्ले,ब्राइटनेस,स्क्रीन",
        "SOUND_SETTINGS" to "sound,साउंड,आवाज,वोल्यूम",
        "BATTERY_SAVER_SETTINGS" to "battery,बैटरी",
        "APPLICATION_SETTINGS" to "apps,app,एप,एप्स",
        "INTERNAL_STORAGE_SETTINGS" to "storage,स्टोरेज",
        "LOCATION_SOURCE_SETTINGS" to "location,लोकेशन",
        "SECURITY_SETTINGS" to "security,सिक्योरिटी",
        "PRIVACY_SETTINGS" to "privacy,प्राइवेसी",
        "ACCESSIBILITY_SETTINGS" to "accessibility,एक्सेसिबिलिटी",
        "DATE_SETTINGS" to "date,time,तारीख,समय,टाइम",
        "LOCALE_SETTINGS" to "language,भाषा,लैंग्वेज",
        "INPUT_METHOD_SETTINGS" to "keyboard,कीबोर्ड",
        "AIRPLANE_MODE_SETTINGS" to "airplanemode,एरोप्लेनमोड,फ्लाइटमोड",
        "WIRELESS_SETTINGS" to "network,नेटवर्क,कनेक्शन",
        "DATA_USAGE_SETTINGS" to "data,डेटा,डाटा",
        "NFC_SETTINGS" to "nfc",
        "VPN_SETTINGS" to "vpn,वीपीएन",
        "CAST_SETTINGS" to "cast,कास्ट",
        "SYNC_SETTINGS" to "account,अकाउंट,सिंक",
        "DEVICE_INFO_SETTINGS" to "aboutphone,फोनकीजानकारी,अबाउट",
        "APPLICATION_DEVELOPMENT_SETTINGS" to "developer,डेवलपर",
        "MANAGE_DEFAULT_APPS_SETTINGS" to "defaultapps,डिफोल्टएप",
        "ZEN_MODE_PRIORITY_SETTINGS" to "donotdisturb,डूनोटडिस्टर्ब",
        "PRINT_SETTINGS" to "print,प्रिंट",
        "USER_DICTIONARY_SETTINGS" to "dictionary,डिक्शनरी",
        "action.MANAGE_OVERLAY_PERMISSION" to "overlay,ओवरले",
        "ACTION_NOTIFICATION_LISTENER_SETTINGS" to "notification,नोटिफिकेशन"
    )

    private fun key(s: String) = s.replace(" ", "").replace("-", "").replace("़", "")

    fun open(context: Context, said: String): Boolean {
        val m = Regex("(.+?) (की )?(सेटिंग्स|सेटिंग|settings|setting)( को)?( ओपन करो| ओपन कर दो| खोलो| खोल दो| ओपन)")
            .matchEntire(said) ?: return false
        val name = key(m.groupValues[1])
        val page = pages.firstOrNull { p -> p.second.split(",").any { key(it) == name } } ?: return false
        Handler(Looper.getMainLooper()).post {
            try {
                context.startActivity(Intent("android.settings." + page.first)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Toast.makeText(context, "यह सेटिंग नहीं खुली", Toast.LENGTH_LONG).show()
            }
        }
        return true
    }
}
