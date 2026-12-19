package com.ultron.ai

import android.content.Context
import android.view.KeyEvent
import java.util.Locale

/**
 * Ultron v3 Unified Intelligence Router:
 * 1) Instant (<5ms) Offline Device & Accessibility Control
 * 2) Live Google Search Grounded Gemini 2.5 Flash (World GK + Real-Time Updates)
 * 3) Automatic Zero-API-Key Live Fallback (Weather + Google News RSS + DuckDuckGo + Wikipedia)
 */
class UltronCommandEngine(private val context: Context) {

    val device = DeviceController(context)

    companion object {
        val WAKE_REGEX = Regex(
            "(?:^|\s)(?:hey|ok|okay|hello|hi|oye)?\s*(?:ultron|altron|ultran|electron|old\s*tron|eltron)\b",
            RegexOption.IGNORE_CASE
        )

        fun containsWakeWord(text: String): Boolean = WAKE_REGEX.containsMatchIn(text)

        fun stripWakeWord(text: String): String =
            text.replace(WAKE_REGEX, " ").replace(Regex("\s+"), " ").trim()
    }

    suspend fun execute(rawCommand: String, apiKey: String = ""): String {
        val cmd = stripWakeWord(rawCommand)
        if (cmd.isEmpty()) return "Haan, bolo. Kya puchhna ya karna hai?"

        val lower = cmd.lowercase(Locale.ROOT)
        val acc = UltronAccessibilityService.instance

        // 1. Instant Screen Navigation & Gestures
        when {
            matchesExactOrPhrase(lower, "home", "home jao", "home screen", "ghar jao") ->
                return requireAcc(acc) { if (it.goHome()) "Home." else "Home fail." }
            matchesExactOrPhrase(lower, "back", "go back", "peeche jao", "piche jao", "wapas jao") ->
                return requireAcc(acc) { if (it.goBack()) "Back." else "Back fail." }
            matchesExactOrPhrase(lower, "recents", "recent apps", "background apps") ->
                return requireAcc(acc) { if (it.openRecents()) "Recent apps." else "Recents fail." }
            matchesExactOrPhrase(lower, "notifications", "notification kholo", "notification bar") ->
                return requireAcc(acc) { if (it.openNotifications()) "Notifications open." else "Fail." }
            matchesExactOrPhrase(lower, "quick settings", "control center") ->
                return requireAcc(acc) { if (it.openQuickSettings()) "Quick settings." else "Fail." }
            matchesExactOrPhrase(lower, "screenshot", "screenshot lo", "take screenshot", "screen shot") ->
                return requireAcc(acc) { if (it.takeScreenshot()) "Screenshot le liya." else "Android 9+ chahiye." }
            matchesExactOrPhrase(lower, "lock screen", "phone lock", "lock phone", "screen lock karo", "phone lock karo") ->
                return requireAcc(acc) { if (it.lockScreen()) "Phone locked." else "Android 9+ chahiye." }
            matchesExactOrPhrase(lower, "scroll down", "neeche scroll", "niche scroll", "neeche jao", "niche jao") ->
                return requireAcc(acc) { if (it.scrollDown()) "Scrolled down." else "Scroll fail." }
            matchesExactOrPhrase(lower, "scroll up", "upar scroll", "upar jao") ->
                return requireAcc(acc) { if (it.scrollUp()) "Scrolled up." else "Scroll fail." }
            matchesExactOrPhrase(lower, "swipe left", "left swipe") ->
                return requireAcc(acc) { if (it.swipeLeft()) "Left swipe." else "Swipe fail." }
            matchesExactOrPhrase(lower, "swipe right", "right swipe") ->
                return requireAcc(acc) { if (it.swipeRight()) "Right swipe." else "Swipe fail." }
            matchesExactOrPhrase(lower, "read screen", "screen padho", "kya likha hai") ->
                return requireAcc(acc) {
                    val summary = it.readScreenSummary(12)
                    if (summary.isNotBlank()) "Screen par hai: $summary" else "Screen par koi text nahi mila."
                }
        }

        // Click / Tap on visible UI button
        val clickMatch = Regex("^(?:click|tap|press|dabao)\s+(.+)$").find(lower)
            ?: Regex("^(.+?)\s+(?:pe click karo|par click karo|dabao|tap karo)$").find(lower)
        if (clickMatch != null) {
            val target = clickMatch.groupValues[1].trim()
            return requireAcc(acc) {
                if (it.clickByText(target)) "$target clicked." else "Screen par $target nahi mila."
            }
        }

        // Type text into focused input box
        val typeMatch = Regex("^(?:type|likho|write)\s+(.+)$", RegexOption.IGNORE_CASE).find(cmd)
        if (typeMatch != null) {
            val textToType = typeMatch.groupValues[1].trim()
            return requireAcc(acc) {
                if (it.typeInFocusedField(textToType)) "Type kar diya." else "Koi typing box active nahi hai."
            }
        }

        // 2. Flashlight / Torch
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light")) {
            if (lower.contains("on") || lower.contains("chalu") || lower.contains("jala") || lower.contains("start")) {
                return device.setFlashlight(true)
            }
            if (lower.contains("off") || lower.contains("band") || lower.contains("stop")) {
                return device.setFlashlight(false)
            }
        }

        // 3. Volume, Ringer & Media
        when {
            matchesExactOrPhrase(lower, "volume up", "awaz badhao", "sound badhao", "volume badhao") ->
                return device.adjustVolume("up")
            matchesExactOrPhrase(lower, "volume down", "awaz kam karo", "sound kam karo", "volume kam karo") ->
                return device.adjustVolume("down")
            matchesExactOrPhrase(lower, "volume full", "volume max", "awaz full karo") ->
                return device.adjustVolume("max")
            matchesExactOrPhrase(lower, "mute", "silent", "awaz band karo", "volume mute", "phone silent karo") ->
                return device.adjustVolume("mute")
            matchesExactOrPhrase(lower, "vibrate", "vibrate mode") ->
                return device.adjustVolume("vibrate")
            matchesExactOrPhrase(lower, "ring mode", "general mode") ->
                return device.adjustVolume("ring")
            matchesExactOrPhrase(lower, "pause", "play pause", "gana roko", "gana chalao") ->
                return device.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Done.")
            matchesExactOrPhrase(lower, "next song", "next track", "agla gana") ->
                return device.sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next song.")
            matchesExactOrPhrase(lower, "previous song", "pichla gana") ->
                return device.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous song.")
        }

        // 4. Brightness
        if (lower.contains("brightness")) {
            return when {
                lower.contains("full") || lower.contains("max") || lower.contains("high") || lower.contains("badhao") ->
                    device.setBrightness("full")
                lower.contains("low") || lower.contains("min") || lower.contains("kam") ->
                    device.setBrightness("low")
                else -> device.setBrightness("medium")
            }
        }

        // 5. System Panels & Camera
        if (lower == "wifi" || lower.contains("wifi settings") || lower.contains("wifi on") || lower.contains("wifi off")) {
            return device.openSystemPanel("wifi")
        }
        if (lower == "bluetooth" || lower.contains("bluetooth settings") || lower.contains("bluetooth on") || lower.contains("bluetooth off")) {
            return device.openSystemPanel("bluetooth")
        }
        if (lower.contains("mobile data") || lower.contains("internet settings")) return device.openSystemPanel("internet")
        if (matchesExactOrPhrase(lower, "video record", "video camera", "record video")) return device.openCamera(true)
        if (matchesExactOrPhrase(lower, "camera", "camera kholo", "open camera", "selfie")) return device.openCamera(false)

        // 6. Battery & Exact Local Time
        if (lower.contains("battery")) return device.getBatteryStatus()
        if (matchesExactOrPhrase(lower, "time kya hua", "kitne baje", "what time is it", "current time", "samay batao", "date kya hai")) {
            return device.getCurrentTimeText()
        }

        // 7. Timer & Alarm
        val timerMatch = Regex("timer.*?(\d+)\s*(?:min|minute|minutes)").find(lower)
            ?: Regex("(\d+)\s*(?:min|minute|minutes).*?timer").find(lower)
        if (timerMatch != null) return device.setTimerMinutes(timerMatch.groupValues[1].toIntOrNull() ?: 1)

        val alarmMatch = Regex("alarm.*?(\d{1,2}):(\d{2})").find(lower)
        if (alarmMatch != null) {
            val h = (alarmMatch.groupValues[1].toIntOrNull() ?: 7).coerceIn(0, 23)
            val m = (alarmMatch.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59)
            return device.setAlarm(h, m)
        }

        // 8. Navigation (Google Maps)
        val navMatch = Regex("^(?:navigate to|route to|rasta dikhao)\s+(.+)$").find(lower)
            ?: Regex("^(.+?)\s+(?:ka rasta dikhao|navigate karo|le chalo)$").find(lower)
        if (navMatch != null) return device.navigateToPlace(navMatch.groupValues[1].trim())

        // 9. WhatsApp Message
        val waMatch = Regex("^whatsapp\s+(\S+)\s+(.+)$", RegexOption.IGNORE_CASE).find(cmd)
            ?: Regex("^(.+?)\s+ko\s+whatsapp\s+(?:karo|bhejo)\s+(.+)$", RegexOption.IGNORE_CASE).find(cmd)
        if (waMatch != null) return device.sendWhatsAppMessage(waMatch.groupValues[1].trim(), waMatch.groupValues[2].trim())

        // 10. Phone Call
        val callMatch = Regex("^(?:call|dial)\s+(.+)$").find(lower)
            ?: Regex("^(.+?)\s+ko\s+(?:call karo|phone lagao|call lagao)$").find(lower)
        if (callMatch != null) return device.callContactOrNumber(callMatch.groupValues[1].trim())

        // 11. Explicit YouTube / Browser Search
        val ytMatch = Regex("^(?:youtube\s+(?:pe|par|search|play)|play\s+on\s+youtube)\s+(.+)$").find(lower)
            ?: Regex("^youtube\s+pe\s+(.+?)\s+(?:play karo|chalao|search karo)$").find(lower)
        if (ytMatch != null) return device.searchYouTube(ytMatch.groupValues[1].trim())

        val googleBrowserMatch = Regex("^(?:open google for|google browser pe)\s+(.+)$").find(lower)
        if (googleBrowserMatch != null) return device.searchGoogle(googleBrowserMatch.groupValues[1].trim())

        // 12. Open Any Installed App
        val openMatch = Regex("^(?:open|launch|start)\s+(.+)$").find(lower)
            ?: Regex("^(.+?)\s+(?:kholo|open karo|chalu karo|start karo|chalao)$").find(lower)
        if (openMatch != null) return device.openAppByName(openMatch.groupValues[1].trim())

        // 13. LIVE GOOGLE SEARCH + GEMINI 2.5 FLASH (Primary World Knowledge & Real-Time Updates)
        if (apiKey.isNotBlank()) {
            val screenText = acc?.readScreenSummary(12).orEmpty()
            val aiResult = GeminiBrain.askWithLiveGoogleSearch(apiKey, cmd, screenText)
            if (aiResult != null) {
                executeAiAction(aiResult, acc)
                return aiResult.reply
            }
        }

        // 14. AUTOMATIC FREE LIVE WORLD KNOWLEDGE FALLBACK (News + Weather + DuckDuckGo + Wikipedia)
        WorldKnowledgeEngine.answerLive(cmd)?.let { return it }

        // 15. Final fallback: open live Google Search results directly
        return device.searchGoogle(cmd)
    }

    private fun executeAiAction(r: UltronAiResult, acc: UltronAccessibilityService?) {
        when (r.action) {
            "open_app" -> device.openAppByName(r.target)
            "click" -> acc?.clickByText(r.target)
            "type" -> acc?.typeInFocusedField(r.target)
            "call" -> device.callContactOrNumber(r.target)
            "whatsapp" -> device.sendWhatsAppMessage(r.target, r.extra)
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
