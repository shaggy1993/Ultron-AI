```kotlin
package com.ultron.ai

import android.content.Context
import android.view.KeyEvent
import java.util.Locale

/**
 * Ultron v4 Unified Intelligence Router:
 * 1) Instant (<5ms) Offline Device, Math & Accessibility Control (Hindi Devanagari + Hinglish + English)
 * 2) Live Google Search Grounded Gemini Helium / 3.5 Flash-Lite
 * 3) Zero-API-Key Live Fallback (Weather + Google News RSS + DuckDuckGo + EN/HI Wikipedia)
 */
class UltronCommandEngine(private val context: Context) {

    val device = DeviceController(context)

    companion object {
        val WAKE_REGEX = Regex(
            """(?iu)(?:^|\s)(?:hey|ok|okay|hello|hi|oye|हे|ओके|हैलो|हेलो|ओए)?\s*(?:ultron|altron|ultran|electron|old\s*tron|eltron|अल्ट्रॉन|अल्ट्रोन|अल्ट्रान|इलेक्ट्रॉन)(?=$|\s|[,.!?।])"""
        )
                private val WHITESPACE_REGEX = Regex("""\s+""")
        private val CLICK_PREFIX_REGEX = Regex("""^(?:click|tap|press|dabao|दबाओ|टैप करो|क्लिक करो)\s+(.+)$""")
        private val CLICK_SUFFIX_REGEX = Regex("""^(.+?)\s+(?:pe click karo|par click karo|dabao|tap karo|पर क्लिक करो|पे क्लिक करो|दबाओ|टैप करो)$""")
        private val TYPE_REGEX = Regex("""(?i)^(?:type|likho|write|लिखो|टाइप करो)\s+(.+)$""")
        private val TIMER_REGEX_1 = Regex("""(?:timer|टाइमर).*?(\d+)\s*(?:min|minute|minutes|मिनट)""")
        private val TIMER_REGEX_2 = Regex("""(\d+)\s*(?:min|minute|minutes|मिनट).*?(?:timer|टाइमर)""")
        private val ALARM_REGEX = Regex("""(?:alarm|अलार्म).*?(\d{1,2}):(\d{2})""")
        private val NAV_PREFIX_REGEX = Regex("""^(?:navigate to|route to|rasta dikhao|रास्ता दिखाओ)\s+(.+)$""")
        private val NAV_SUFFIX_REGEX = Regex("""^(.+?)\s+(?:ka rasta dikhao|navigate karo|le chalo|का रास्ता दिखाओ|ले चलो)$""")
        private val WA_PREFIX_REGEX = Regex("""(?i)^(?:whatsapp|व्हाट्सएप|व्हाट्सऐप)\s+(\S+)\s+(.+)$""")
        private val WA_SUFFIX_REGEX = Regex("""(?i)^(.+?)\s+(?:ko|को)\s+(?:whatsapp|व्हाट्सएप|व्हाट्सऐप)\s+(?:karo|bhejo|करो|भेजो)\s+(.+)$""")
        private val CALL_PREFIX_REGEX = Regex("""^(?:call|dial|कॉल करो|फोन लगाओ)\s+(.+)$""")
        private val CALL_SUFFIX_REGEX = Regex("""^(.+?)\s+(?:ko|को)\s+(?:call karo|phone lagao|call lagao|कॉल करो|फोन लगाओ|कॉल लगाओ)$""")
        private val YT_PREFIX_REGEX = Regex("""^(?:youtube\s+(?:pe|par|search|play)|play\s+on\s+youtube|यूट्यूब\s+(?:पर|पे))\s+(.+)$""")
        private val YT_SUFFIX_REGEX = Regex("""^(?:youtube pe|यूट्यूब पर|यूट्यूब पे)\s+(.+?)\s+(?:play karo|chalao|search karo|चलाओ|सर्च करो)$""")
        private val GOOGLE_BROWSER_REGEX = Regex("""^(?:open google for|google browser pe|गूगल पर सर्च करो)\s+(.+)$""")
        private val OPEN_PREFIX_REGEX = Regex("""^(?:open|launch|start|खोलो|चलाओ)\s+(.+)$""")
        private val OPEN_SUFFIX_REGEX = Regex("""^(.+?)\s+(?:kholo|open karo|chalu karo|start karo|chalao|खोलो|ओपन करो|चालू करो|चलाओ)$""")
        private val MATH_REGEX = Regex("""^(\d+(?:\.\d+)?)\s*([+\-*/x×÷]|plus|minus|into|times|divided by|by)\s*(\d+(?:\.\d+)?)$""")
        fun containsWakeWord(text: String): Boolean = WAKE_REGEX.containsMatchIn(text)

        fun stripWakeWord(text: String): String =
            text.replace(WAKE_REGEX, " ").replace(WHITESPACE_REGEX, " ").trim()
    }

    suspend fun execute(rawCommand: String, apiKey: String = ""): String {
        val cmd = stripWakeWord(rawCommand)
        if (cmd.isEmpty()) return "Haan, bolo. Kya puchhna ya karna hai?"

        val lower = cmd.lowercase(Locale.ROOT)
        val acc = UltronAccessibilityService.instance

        // 1. Instant Screen Navigation & Gestures
        when {
            matchesExactOrPhrase(lower, "home", "home jao", "home screen", "ghar jao", "होम", "होम स्क्रीन") ->
                return requireAcc(acc) { if (it.goHome()) "Home." else "Home fail." }
            matchesExactOrPhrase(lower, "back", "go back", "peeche jao", "piche jao", "wapas jao", "बैक", "वापस जाओ", "पीछे जाओ") ->
          return requireAcc(acc) { if (it.goBack()) "Back." else "Back fail." }
            matchesExactOrPhrase(lower, "recents", "recent apps", "background apps", "रीसेंट एप्स") ->
                return requireAcc(acc) { if (it.openRecents()) "Recent apps." else "Recents fail." }
            matchesExactOrPhrase(lower, "notifications", "notification kholo", "notification bar", "नोटिफिकेशन खोलो") ->
                return requireAcc(acc) { if (it.openNotifications()) "Notifications open." else "Fail." }
            matchesExactOrPhrase(lower, "quick settings", "control center", "क्विक सेटिंग्स") ->
                return requireAcc(acc) { if (it.openQuickSettings()) "Quick settings." else "Fail." }
            matchesExactOrPhrase(lower, "screenshot", "screenshot lo", "take screenshot", "screen shot", "स्क्रीनशॉट", "स्क्रीनशॉट लो") ->
                return requireAcc(acc) { if (it.takeScreenshot()) "Screenshot le liya." else "Android 9+ chahiye." }
            matchesExactOrPhrase(lower, "lock screen", "phone lock", "lock phone", "screen lock karo", "phone lock karo", "फोन लॉक करो", "स्क्रीन लॉक करो") ->
                return requireAcc(acc) { if (it.lockScreen()) "Phone locked." else "Android 9+ chahiye." }
            matchesExactOrPhrase(lower, "scroll down", "neeche scroll", "niche scroll", "neeche jao", "niche jao", "नीचे स्क्रॉल", "नीचे जाओ") ->
          return requireAcc(acc) { if (it.scrollDown()) "Scrolled down." else "Scroll fail." }
            matchesExactOrPhrase(lower, "scroll up", "upar scroll", "upar jao", "ऊपर स्क्रॉल", "ऊपर जाओ") ->
                return requireAcc(acc) { if (it.scrollUp()) "Scrolled up." else "Scroll fail." }
            matchesExactOrPhrase(lower, "swipe left", "left swipe", "लेफ्ट स्वाइप") ->
                return requireAcc(acc) { if (it.swipeLeft()) "Left swipe." else "Swipe fail." }
            matchesExactOrPhrase(lower, "swipe right", "right swipe", "राइट स्वाइप") ->
                return requireAcc(acc) { if (it.swipeRight()) "Right swipe." else "Swipe fail." }
            matchesExactOrPhrase(lower, "read screen", "screen padho", "kya likha hai", "स्क्रीन पढ़ो", "क्या लिखा है") ->
                return requireAcc(acc) {
                    val summary = it.readScreenSummary(12)
                    if (summary.isNotBlank()) "Screen par hai: $summary" else "Screen par koi text nahi mila."
                }
        }
        // Click / Tap on visible UI button
        val clickMatch = CLICK_PREFIX_REGEX.find(lower) ?: CLICK_SUFFIX_REGEX.find(lower)
        if (clickMatch != null) {
            val target = clickMatch.groupValues[1].trim()
            return requireAcc(acc) {
                if (it.clickByText(target)) "$target clicked." else "Screen par $target nahi mila."
            }
        }

        // Type text into focused input box
        val typeMatch = TYPE_REGEX.find(cmd)
        if (typeMatch != null) {
            val textToType = typeMatch.groupValues[1].trim()
            return requireAcc(acc) {
                if (it.typeInFocusedField(textToType)) "Type kar diya." else "Koi typing box active nahi hai."
            }
        }

        // 2. Flashlight / Torch
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light") || lower.contains("टॉर्च") || lower.contains("फ्लैशलाइट")) {
            if (lower.contains("on") || lower.contains("chalu") || lower.contains("jala") || lower.contains("start") || lower.contains("ऑन") || lower.contains("जला") || lower.contains("चालू")) {
                return device.setFlashlight(true)
            }
            if (lower.contains("off") || lower.contains("band") || lower.contains("stop") || lower.contains("ऑफ") || lower.contains("बंद")) {
                return device.setFlashlight(false)
            }
        }

        // 3. Volume, Ringer & Media
        when {
            matchesExactOrPhrase(lower, "volume up", "awaz badhao", "sound badhao", "volume badhao", "आवाज बढ़ाओ", "वॉल्यूम बढ़ाओ") ->
                return device.adjustVolume("up")
            matchesExactOrPhrase(lower, "volume down", "awaz kam karo", "sound kam karo", "volume kam karo", "आवाज कम करो", "वॉल्यूम कम करो") ->
                return device.adjustVolume("down")
            matchesExactOrPhrase(lower, "volume full", "volume max", "awaz full karo", "वॉल्यूम फुल") ->
                return device.adjustVolume("max")
            matchesExactOrPhrase(lower, "mute", "silent", "awaz band karo", "volume mute", "phone silent karo", "म्यूट", "साइलेंट") ->
                return device.adjustVolume("mute")
            matchesExactOrPhrase(lower, "vibrate", "vibrate mode", "वाइब्रेट") ->
                return device.adjustVolume("vibrate")
            matchesExactOrPhrase(lower, "ring mode", "general mode", "रिंग मोड") ->
          return device.adjustVolume("ring")
            matchesExactOrPhrase(lower, "pause", "play pause", "gana roko", "gana chalao", "गाना रोको", "गाना चलाओ") ->
                return device.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Done.")
            matchesExactOrPhrase(lower, "next song", "next track", "agla gana", "अगला गाना") ->
                return device.sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next song.")
            matchesExactOrPhrase(lower, "previous song", "pichla gana", "पिछला गाना") ->
                return device.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous song.")
        }

        // 4. Brightness
        if (lower.contains("brightness") || lower.contains("ब्राइटनेस")) {
            return when {
                lower.contains("full") || lower.contains("max") || lower.contains("high") || lower.contains("badhao") || lower.contains("फुल") || lower.contains("बढ़ाओ") ->
                    device.setBrightness("full")
                lower.contains("low") || lower.contains("min") || lower.contains("kam") || lower.contains("कम") ->
                    device.setBrightness("low")
                else -> device.setBrightness("medium")
            }
        }
        // 5. System Panels & Camera
        if (lower == "wifi" || lower.contains("wifi settings") || lower.contains("wifi on") || lower.contains("wifi off") || lower.contains("वाईफाई")) {
            return device.openSystemPanel("wifi")
        }
        if (lower == "bluetooth" || lower.contains("bluetooth settings") || lower.contains("bluetooth on") || lower.contains("bluetooth off") || lower.contains("ब्लूटूथ")) {
            return device.openSystemPanel("bluetooth")
        }
        if (lower.contains("mobile data") || lower.contains("internet settings") || lower.contains("मोबाइल डेटा")) return device.openSystemPanel("internet")
        if (matchesExactOrPhrase(lower, "video record", "video camera", "record video", "वीडियो कैमरा")) return device.openCamera(true)
        if (matchesExactOrPhrase(lower, "camera", "camera kholo", "open camera", "selfie", "कैमरा", "कैमरा खोलो")) return device.openCamera(false)

        // 6. Battery & Exact Local Time
        if (lower.contains("battery") || lower.contains("बैटरी")) return device.getBatteryStatus()
        if (matchesExactOrPhrase(lower, "time kya hua", "kitne baje", "what time is it", "current time", "samay batao", "date kya hai", "टाइम क्या हुआ", "कितने बजे", "समय बताओ", "तारीख क्या है")) {
          return device.getCurrentTimeText()
        }

        // 7. Quick Offline Calculator
        trySolveMath(lower)?.let { return it }

        // 8. Timer & Alarm
        val timerMatch = TIMER_REGEX_1.find(lower) ?: TIMER_REGEX_2.find(lower)
        if (timerMatch != null) return device.setTimerMinutes(timerMatch.groupValues[1].toIntOrNull() ?: 1)

        val alarmMatch = ALARM_REGEX.find(lower)
        if (alarmMatch != null) {
            val h = (alarmMatch.groupValues[1].toIntOrNull() ?: 7).coerceIn(0, 23)
            val m = (alarmMatch.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59)
            return device.setAlarm(h, m)
        }

        // 9. Navigation (Google Maps)
        val navMatch = NAV_PREFIX_REGEX.find(lower) ?: NAV_SUFFIX_REGEX.find(lower)
        if (navMatch != null) return device.navigateToPlace(navMatch.groupValues[1].trim())

      // 10. WhatsApp Message
        val waMatch = WA_PREFIX_REGEX.find(cmd) ?: WA_SUFFIX_REGEX.find(cmd)
        if (waMatch != null) return device.sendWhatsAppMessage(waMatch.groupValues[1].trim(), waMatch.groupValues[2].trim())

        // 11. Phone Call
        val callMatch = CALL_PREFIX_REGEX.find(lower) ?: CALL_SUFFIX_REGEX.find(lower)
        if (callMatch != null) return device.callContactOrNumber(callMatch.groupValues[1].trim())

        // 12. Explicit YouTube / Browser Search
        val ytMatch = YT_PREFIX_REGEX.find(lower) ?: YT_SUFFIX_REGEX.find(lower)
        if (ytMatch != null) return device.searchYouTube(ytMatch.groupValues[1].trim())

        val googleBrowserMatch = GOOGLE_BROWSER_REGEX.find(lower)
        if (googleBrowserMatch != null) return device.searchGoogle(googleBrowserMatch.groupValues[1].trim())
        // 13. Open Any Installed App
        val openMatch = OPEN_PREFIX_REGEX.find(lower) ?: OPEN_SUFFIX_REGEX.find(lower)
        if (openMatch != null) return device.openAppByName(openMatch.groupValues[1].trim())

        // 14. LIVE GOOGLE SEARCH + GEMINI HELIUM / 3.5 FLASH-LITE
        if (apiKey.isNotBlank()) {
            val screenText = acc?.readScreenSummary(12).orEmpty()
            val aiResult = GeminiBrain.askWithLiveGoogleSearch(apiKey, cmd, screenText)
            if (aiResult != null) {
                executeAiAction(aiResult, acc)
                return aiResult.reply
            }
        }

        // 15. AUTOMATIC FREE LIVE WORLD KNOWLEDGE FALLBACK (Weather + News + DuckDuckGo + EN/HI Wikipedia)
        WorldKnowledgeEngine.answerLive(cmd)?.let { return it }

        // 16. Final fallback: open live Google Search results directly
        return device.searchGoogle(cmd)
    }
    private fun trySolveMath(lower: String): String? {
        val m = MATH_REGEX.find(lower.trim()) ?: return null
        val a = m.groupValues[1].toDoubleOrNull() ?: return null
        val op = m.groupValues[2]
        val b = m.groupValues[3].toDoubleOrNull() ?: return null
        val res = when (op) {
            "+", "plus" -> a + b
            "-", "minus" -> a - b
            "*", "x", "×", "into", "times" -> a * b
            "/", "÷", "divided by", "by" -> {
                if (b == 0.0) return "Zero se divide nahi kar sakte."
                a / b
            }
            else -> return null
        }
        val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale.ROOT, "%.2f", res)
        return "Jawab hai $formatted."
    }

    private fun executeAiAction(r: UltronAiResult, acc: UltronAccessibilityService?) {
        when (r.action) {
            "open_app" -> device.openAppByName(r.target)
            "click" -> acc?.clickByText(r.target)
            "type" -> acc?.typeInFocusedField(r.target)
            "call" -> device.callContactOrNumber(r.target)
            "whatsapp" -> 
          device.sendWhatsAppMessage(r.target, r.extra)
            "youtube" -> device.searchYouTube(r.target)
            "google" -> device.searchGoogle(r.target)
            "navigate" -> device.navigateToPlace(r.target)
            "home" -> acc?.goHome()
            "back" -> acc?.goBack()
            "recents" -> acc?.openRecents()
            "scroll_down" -> acc?.scrollDown()
            "scroll_up" -> acc?.scrollUp()
            "screenshot" -> acc?.takeScreenshot()
            "lock" -> acc?.lockScreen()
            "torch_on" -> device.setFlashlight(true)
            "torch_off" -> device.setFlashlight(false)
        }
    }

    private fun requireAcc(
        acc: UltronAccessibilityService?,
        block: (UltronAccessibilityService) -> String
    ): String = acc?.let(block) ?: "Pehle Ultron Accessibility Service ON karein."

    private fun matchesExactOrPhrase(input: String, vararg phrases: String): Boolean =
        phrases.any { input == it || input.contains(it) }
}
```
