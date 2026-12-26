package net.kuafuai.andee

import android.content.Context
import android.icu.text.Transliterator

object VipAlerts {
    private fun sound(s: String): List<String> =
        Transliterator.getInstance("Any-Latin; Latin-ASCII")
            .transliterate(s.replace('ं', 'न').replace('ँ', 'न')).lowercase()
            .split(Regex("[^a-z]+")).map {
                it.replace("ph", "f").replace('c', 's').replace('v', 'w').replace('z', 'j')
                    .replace(Regex("[aeiouyh]"), "").replace(Regex("(.)\\1+"), "$1")
            }.filter { it.isNotEmpty() }

    private fun prefs(c: Context) = c.getSharedPreferences("vip", Context.MODE_PRIVATE)
    private fun names(c: Context) = prefs(c).getStringSet("names", emptySet())!!.toSet()
    private fun log(c: Context) = prefs(c).getString("log", "")!!.split("\n").filter { it.isNotEmpty() }

    fun handle(c: Context, t: String): Boolean {
        val add = Regex("(.+?) को याद रखना").matchEntire(t)
        if (add != null) {
            val n = add.groupValues[1]
            prefs(c).edit().putStringSet("names", names(c) + n).apply()
            Care.say(c, "ठीक है, $n को याद रखूँगा")
            return true
        }
        val drop = Regex("(.+?) को (भूल जाओ|भूल जा)").matchEntire(t)
        if (drop != null && drop.groupValues[1] in names(c)) {
            prefs(c).edit().putStringSet("names", names(c) - drop.groupValues[1]).apply()
            Care.say(c, "हटा दिया")
            return true
        }
        if (Regex("(किसका|किस किस का) (मैसेज|कोल|फोन)( या कोल)? आया( था)?").matches(t)) {
            val l = log(c).takeLast(5)
            Care.say(c, if (l.isEmpty()) "किसी ज़रूरी आदमी का कुछ नहीं आया" else l.joinToString("। "))
            return true
        }
        return false
    }

    fun onNotification(c: Context, pkg: String, title: String, text: String, isCall: Boolean) {
        if (pkg != "com.instagram.android") return
        val words = sound("$title ${text.substringBefore(":")}")
        val who = names(c).firstOrNull { n ->
            val w = sound(n)
            w.isNotEmpty() && w.all { x -> words.any { it.startsWith(x) } }
        } ?: return
        val entry = if (isCall) "$who का कॉल आया" else "$who का मैसेज: ${text.take(80).replace("\n", " ")}"
        val old = log(c)
        if (old.lastOrNull() == entry) return
        prefs(c).edit().putString("log", (old + entry).takeLast(20).joinToString("\n")).apply()
        Care.say(c, "उम्मीद, $entry")
    }
}
