package net.kuafuai.andee

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

object QuickCommands {
    private var loop: Runnable? = null

    private fun stopLoop() {
        loop?.let { main.removeCallbacks(it) }
        loop = null
    }

    private val main = Handler(Looper.getMainLooper())
    private val apps = mapOf(
        "इंस्टाग्राम" to "instagram", "इंस्टा" to "instagram", "यूट्यूब" to "youtube",
        "व्हाट्सएप" to "whatsapp", "स्नेपचेट" to "snapchat", "स्नैपचैट" to "snapchat",
        "क्रोम" to "chrome", "सेटिंग" to "settings", "सेटिंग्स" to "settings",
        "केमरा" to "camera", "कैमरा" to "camera", "टर्मक्स" to "termux",
        "टेलीग्राम" to "telegram", "जीमेल" to "gmail", "गैलरी" to "gallery",
        "घड़ी" to "clock", "फेसबुक" to "facebook", "प्ले स्टोर" to "play store"
    )
    private val risky = listOf("send", "pay", "delete", "call", "buy", "order", "भेज", "पेमेंट", "डिलीट", "कोल", "खरीद")

    private fun clean(s: String): String = s.lowercase()
        .replace('ॉ', 'ो').replace('ऑ', 'ओ').replace('ँ', 'ं').replace("ऐप", "एप")
        .replace(Regex("[।.,?!]"), " ").replace(Regex("\\s+"), " ").trim()
        .replace(Regex("^(हे |hey )?(अल्ट्रोन |ultron )?(एक काम करो )?"), "")

    fun run(context: Context, heard: String): Boolean {
        val service = ScreenBodyService.get() ?: return false
        val t = clean(heard)
        if (VipAlerts.handle(context, t)) return true
        if (Care.handle(context, t)) return true
        fun m(p: String) = Regex(p).matches(t)
        val end = "( करो| कर दो| करें)?"

        if (m("(रुको|रुक जाओ|बंद करो|स्क्रोल बंद करो|स्टोप)") && loop != null) {
            stopLoop()
            return true
        }
        if (m("(नीचे )?स्क्रोल करते रहो")) {
            stopLoop()
            var app: String? = null
            val task = object : Runnable {
                override fun run() {
                    val now = root(service)?.packageName?.toString().orEmpty()
                    val first = app ?: now
                    app = first
                    val allowed = now.contains("instagram") || now.contains("youtube")
                    if (ScreenBodyService.get() !== service || now != first || !allowed) {
                        loop = null
                        return
                    }
                    swipe(service, "नीचे")
                    main.postDelayed(this, 15000)
                }
            }
            loop = task
            main.postDelayed(task, 15000)
            return true
        }

        if (QuickMessage.handle(service, context, heard, t)) return true
        val global = when {
            m("(पीछे|वापस|बेक|back)( जाओ| आओ| चलो)?$end") -> AccessibilityService.GLOBAL_ACTION_BACK
            m("(होम|home|बाहर)( पर| स्क्रीन)?( जाओ| निकलो| चलो)?$end") -> AccessibilityService.GLOBAL_ACTION_HOME
            m("(रीसेंट|recent)( एप| एप्स)?( दिखाओ| खोलो)?") -> AccessibilityService.GLOBAL_ACTION_RECENTS
            m("नोटिफिकेशन( दिखाओ| खोलो)") -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            m("स्क्रीनशोट( लो| ले लो)?$end") -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
            else -> null
        }
        if (global != null) {
            main.postDelayed({ service.performGlobalAction(global) }, 400)
            return true
        }

        val move = Regex("(नीचे|ऊपर|दाएं|दायें|बाएं|बायें)( की तरफ)?( स्क्रोल| स्वाइप)$end").matchEntire(t)
        if (move != null) {
            swipe(service, move.groupValues[1])
            return true
        }

        if (QuickSettings.open(context, t)) return true
        val open = Regex("(.+?) (को )?(ओपन करो|ओपन कर दो|खोलो|खोल दो|ओपन)").matchEntire(t)
        if (open != null) return openApp(context, open.groupValues[1])

        val tap = Regex("(.+?) (पर टेप करो|पर टैप करो|पर क्लिक करो|दबाओ)").matchEntire(t)
        if (tap != null) return tap(context, service, tap.groupValues[1])

        val type = Regex("(टाइप करो (.+))|((.+) टाइप करो)").matchEntire(t)
        if (type != null && !t.contains("के पास") && !t.contains(" को ")) {
            val words = heard.trim().replace(Regex("^.*?टाइप करो\\s+|\\s+टाइप करो[।.]?$"), "")
            return type(service, words)
        }
        return false
    }

    private fun swipe(service: AccessibilityService, dir: String) {
        val d = service.resources.displayMetrics
        val w = d.widthPixels.toFloat()
        val h = d.heightPixels.toFloat()
        val p = Path()
        when {
            dir == "नीचे" -> { p.moveTo(w / 2, h * 0.75f); p.lineTo(w / 2, h * 0.25f) }
            dir == "ऊपर" -> { p.moveTo(w / 2, h * 0.3f); p.lineTo(w / 2, h * 0.8f) }
            dir.startsWith("बा") -> { p.moveTo(w * 0.85f, h / 2); p.lineTo(w * 0.15f, h / 2) }
            else -> { p.moveTo(w * 0.15f, h / 2); p.lineTo(w * 0.85f, h / 2) }
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 300)).build()
        main.postDelayed({ service.dispatchGesture(g, null, null) }, 400)
    }

    private fun openApp(context: Context, spoken: String): Boolean {
        val name = apps[spoken] ?: spoken
        val pm = context.packageManager
        val list = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val hit = list.firstOrNull { it.loadLabel(pm).toString().lowercase() == name }
            ?: list.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(name) }
            ?: return false
        val intent = pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: return false
        main.post { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return true
    }

    private fun root(service: AccessibilityService): AccessibilityNodeInfo? =
        service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }.firstOrNull { it.packageName != service.packageName }
            ?: service.rootInActiveWindow

    private fun find(n: AccessibilityNodeInfo?, ok: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (n == null) return null
        if (ok(n)) return n
        for (i in 0 until n.childCount) find(n.getChild(i), ok)?.let { return it }
        return null
    }

    private fun label(n: AccessibilityNodeInfo) = clean("${n.text ?: ""} ${n.contentDescription ?: ""}")

    private fun tap(context: Context, service: AccessibilityService, name: String): Boolean {
        var node = find(root(service)) { it.isVisibleToUser && label(it) == name } ?: return false
        val full = label(node)
        if (risky.any { full.contains(it) }) {
            main.post { Toast.makeText(context, "यह button आप खुद दबाएँ", Toast.LENGTH_LONG).show() }
            return true
        }
        while (!node.isClickable) node = node.parent ?: return false
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun type(service: AccessibilityService, words: String): Boolean {
        val box = root(service)?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!box.isEditable || box.isPassword) return false
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, words)
        return box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
