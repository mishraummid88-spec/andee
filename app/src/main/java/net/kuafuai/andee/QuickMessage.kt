package net.kuafuai.andee

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.icu.text.Transliterator
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

object QuickMessage {
    private val main = Handler(Looper.getMainLooper())
    private var pending: String? = null
    private var askedAt = 0L
    private var queries: List<String> = emptyList()
    private var searched = false

    private fun makeQueries(name: String): List<String> {
        val tr = Transliterator.getInstance("Any-Latin; Latin-ASCII")
        val words = name.split(" ").filter { it.isNotBlank() }.map { w ->
            val r = tr.transliterate(w.replace("श", "स्ह").replace("ष", "स्ह")
                .replace('ं', 'न')).lowercase()
            if (w.last() in 'क'..'ह') r.removeSuffix("a") else r
        }
        val short = words.sortedByDescending { it.length }.map { it.take(4) }
        return (listOf(words.joinToString(" ")) + short).distinct()
    }
    private var choices: List<String> = emptyList()
    private var choiceText = ""
    private var choiceAt = 0L
    private var tts: android.speech.tts.TextToSpeech? = null

    private fun speak(s: String) {
        tts?.speak(s, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "q")
    }

    private fun say(c: Context, s: String) {
        main.post {
            Toast.makeText(c, s, Toast.LENGTH_LONG).show()
            if (tts != null) speak(s)
            else tts = android.speech.tts.TextToSpeech(c.applicationContext) {
                if (it == android.speech.tts.TextToSpeech.SUCCESS) {
                    tts?.language = java.util.Locale("hi", "IN")
                    speak(s)
                }
            }
        }
    }

    private fun sound(s: String): List<String> {
        val latin = Transliterator.getInstance("Any-Latin; Latin-ASCII")
            .transliterate(s.replace('ं', 'न').replace('ँ', 'न'))
        return latin.lowercase().split(Regex("[^a-z]+")).map {
            it.replace("ph", "f").replace('c', 's').replace('v', 'w').replace('z', 'j')
                .replace(Regex("[aeiouyh]"), "").replace(Regex("(.)\\1+"), "$1")
        }.filter { it.isNotEmpty() }
    }

    fun handle(s: AccessibilityService, c: Context, heard: String, t: String): Boolean {
        if (choices.isNotEmpty()) {
            val list = choices
            choices = emptyList()
            if (System.currentTimeMillis() - choiceAt < 60000) {
                if (t == "नहीं" || t == "मत भेजो") return true
                val i = when {
                    t.startsWith("पहल") -> 0
                    t.startsWith("दूसर") -> 1
                    t.startsWith("तीसर") -> 2
                    else -> -1
                }
                val w = sound(t)
                val pick = list.getOrNull(i) ?: list.singleOrNull {
                    w.isNotEmpty() && sound(it).containsAll(w)
                }
                if (pick != null) {
                    val node = screen(s).firstOrNull {
                        it.isVisibleToUser && !it.isEditable && label(it) == pick
                    }
                    if (click(node)) main.postDelayed({ write(s, c, pick, choiceText, 6) }, 2000)
                    else say(c, "Chat नहीं खुली")
                    return true
                }
            }
        }
        val msg = pending
        if (msg != null) {
            pending = null
            if (System.currentTimeMillis() - askedAt < 60000) {
                if (t == "हां" || t == "हां भेज दो" || t == "भेज दो") {
                    send(s, c, msg)
                    return true
                }
                if (t == "नहीं" || t == "मत भेजो") return true
            }
        }
        val said = heard.trim().trimEnd('।', '.', '?', '!')
            .replace(Regex("^.*?(इंस्टाग्राम|इंस्टा) (खोलो|खोल के|खोलकर|खोल कर)( और)? "), "")
        val verb = "(मैसेज करो|मैसेज कर दो|मैसेज भेजो|भेजो|भेज दो)"
        val first = Regex("^(.+?) (?:को|के पास) $verb[ :,]+(?:कि )?(.+)$").find(said)
        val last = Regex("^(.+?) (?:को|के पास) (.+?) $verb$").find(said)
        val who = first?.groupValues?.get(1) ?: last?.groupValues?.get(1) ?: return false
        var body = first?.groupValues?.get(3) ?: last!!.groupValues[2]
        if (body == "है") body = "हाय"
        val name = who.replace(Regex("^(हे )?(अल्ट्रॉन|अल्ट्रोन)[ ,]*"), "")
            .replace(Regex("^(मेरे )?(दोस्त|फ्रेंड) "), "")
        val want = sound(name)
        if (want.isEmpty()) return false
        try {
            c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/direct/inbox/"))
                .setPackage("com.instagram.android").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            say(c, "Instagram नहीं खुला")
            return true
        }
        queries = makeQueries(name)
        searched = false
        main.postDelayed({ look(s, c, want, body, 8) }, 3000)
        return true
    }

    private fun all(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (n == null) return
        out.add(n)
        for (i in 0 until n.childCount) all(n.getChild(i), out)
    }

    private fun screen(s: AccessibilityService): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        all(s.windows.mapNotNull { it.root }
            .firstOrNull { it.packageName == "com.instagram.android" }, out)
        return out
    }

    private fun label(n: AccessibilityNodeInfo) =
        (n.text ?: n.contentDescription ?: "").toString().substringBefore(",").substringBefore("\n")

    private fun click(n: AccessibilityNodeInfo?): Boolean {
        var b = n
        while (b != null && !b.isClickable) b = b.parent
        return b?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun look(s: AccessibilityService, c: Context, want: List<String>, text: String, left: Int) {
        val nodes = screen(s)
        val hits = if (!searched) emptyList() else nodes.filter {
            val l = label(it)
            it.isVisibleToUser && !it.isEditable && l.length < 40 && sound(l).let { w -> want.all { x -> w.any { it.startsWith(x) } } }
        }
        val names = hits.map { label(it) }.distinct()
        if (names.size > 1) {
            choices = names
            choiceText = text
            choiceAt = System.currentTimeMillis()
            val list = names.mapIndexed { i, n -> "${i + 1}, $n" }.joinToString("। ")
            say(c, "${names.size} नाम मिले। $list। किसके पास भेजूँ?")
            return
        }
        if (names.size == 1 && click(hits[0])) {
            main.postDelayed({ write(s, c, names[0], text, 6) }, 2000)
            return
        }
        if (left == 0) {
            say(c, "यह नाम DM में नहीं मिला")
            return
        }
        val box = nodes.firstOrNull { it.isEditable && it.isVisibleToUser }
        if (box == null) {
            click(nodes.firstOrNull {
                val l = label(it).lowercase()
                it.isVisibleToUser && (l.startsWith("search") || l.startsWith("खोज"))
            })
        } else if (queries.isNotEmpty()) {
            val args = Bundle()
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, queries[0])
            searched = box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            queries = queries.drop(1)
        }
        main.postDelayed({ look(s, c, want, text, left - 1) }, 2000)
    }

    private class Syl(var c: String, var v: String, var inherent: Boolean = false, var tail: String = "")

    private fun hinglish(s: String) = s.split(" ").joinToString(" ") { roman(it) }

    private fun roman(w: String): String {
        val fixed = mapOf("में" to "mein", "हाय" to "hi", "हूँ" to "hoon", "हूं" to "hoon",
            "नहीं" to "nahi", "क्या" to "kya", "स्कूल" to "school", "यह" to "yeh", "वह" to "woh")
        fixed[w]?.let { return it }
        val cons = "क:k ख:kh ग:g घ:gh ङ:n च:ch छ:chh ज:j झ:jh ञ:n ट:t ठ:th ड:d ढ:dh ण:n त:t थ:th द:d ध:dh न:n प:p फ:ph ब:b भ:bh म:m य:y र:r ल:l व:v श:sh ष:sh स:s ह:h"
            .split(" ").associate { it[0] to it.substringAfter(":") }
        val matra = "ा:a ि:i ी:i ु:u ू:oo े:e ै:ai ो:o ौ:au ृ:ri ॉ:o ॅ:e".split(" ")
            .associate { it[0] to it.substringAfter(":") }
        val vowel = "अ:a आ:aa इ:i ई:i उ:u ऊ:oo ए:e ऐ:ai ओ:o औ:au ऑ:o".split(" ")
            .associate { it[0] to it.substringAfter(":") }
        val l = mutableListOf<Syl>()
        for (ch in w) {
            val last = l.lastOrNull()
            when {
                ch in cons -> l.add(Syl(cons.getValue(ch), "a", true))
                ch in vowel -> l.add(Syl("", vowel.getValue(ch)))
                ch in matra && last != null -> { last.v = matra.getValue(ch); last.inherent = false }
                ch == '्' && last != null -> { last.v = ""; last.inherent = false }
                (ch == 'ं' || ch == 'ँ') && last != null -> last.tail = "n"
                ch == '़' && last != null -> { if (last.c == "j") last.c = "z"; if (last.c == "ph") last.c = "f" }
                else -> l.add(Syl(ch.toString(), ""))
            }
        }
        for (i in l.indices.reversed()) {
            val x = l[i]
            if (i == 0 || !x.inherent || x.tail != "") continue
            val next = l.getOrNull(i + 1)
            if (next == null || (l[i - 1].v != "" && next.c != "" && next.v != "")) x.v = ""
        }
        return l.indices.joinToString("") {
            val x = l[it]
            val v = if (x.v == "a" && !x.inherent && it < l.size - 1 && x.c != "") "aa" else x.v
            x.c + v + x.tail
        }
    }

    private fun write(s: AccessibilityService, c: Context, who: String, text: String, left: Int) {
        val box = screen(s).firstOrNull {
            val h = "${it.hintText ?: ""} ${it.text ?: ""}".lowercase()
            it.isEditable && (h.contains("message") || h.contains("मैसेज"))
        }
        if (box == null) {
            if (left > 0) main.postDelayed({ write(s, c, who, text, left - 1) }, 700)
            else say(c, "Chat नहीं खुली")
            return
        }
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, hinglish(text))
        if (box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            pending = hinglish(text)
            askedAt = System.currentTimeMillis()
            say(c, "$who को भेजूँ? हाँ बोलें")
        }
    }

    private fun send(s: AccessibilityService, c: Context, text: String) {
        val nodes = screen(s)
        if (nodes.none { it.isEditable && it.text?.toString() == text }) {
            say(c, "Message वाली chat नहीं दिखी")
            return
        }
        val b = nodes.firstOrNull {
            val d = label(it).lowercase()
            it.isVisibleToUser && (d == "send" || d == "भेजें")
        }
        if (!click(b)) say(c, "Send button नहीं मिला")
    }
}
