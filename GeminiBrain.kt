package com.ultron.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class UltronAiResult(
    val action: String,
    val target: String,
    val extra: String,
    val reply: String
)

/**
 * Gemini 2.5 Flash + Live Google Search Grounding!
 * Gives Ultron real-time world knowledge (live cricket scores, news, weather,
 * prices, science, history, tech) AND smart phone-control reasoning.
 */
object GeminiBrain {

    private const val MODEL = "gemini-2.5-flash"

    suspend fun askWithLiveGoogleSearch(
        apiKey: String,
        userQuery: String,
        screenSummary: String
    ): UltronAiResult? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext null

        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$apiKey"

        val prompt = """
You are ULTRON, an ultra-fast, sharp, masculine Android AI assistant with LIVE Google Search access.
Rules:
1. Answer ANY general knowledge or live real-time question (news, cricket score, weather, prices, history, science, tech) accurately using Google Search.
2. Reply in crisp, natural spoken Hinglish (1 to 3 short sentences, under 45 words, NO markdown, NO asterisks, NO bullet points) so Text-to-Speech speaks smoothly.
3. ONLY if the user wants to control their phone (open app, click button on screen, call, whatsapp, navigate, scroll, lock, torch), put a single tag at the very start on line 1:
   [ACTION:action_name|target|extra]
   Supported action_name: open_app, click, type, call, whatsapp, youtube, google, navigate, home, back, scroll_down, scroll_up, screenshot, lock, torch_on, torch_off.
   Otherwise do NOT output any [ACTION:...] tag — just give the direct live answer.

Current visible phone screen: $screenSummary
User asked: $userQuery
        """.trimIndent()

        try {
            val payload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                        })
                    })
                })
                // Enables LIVE real-time Google Search grounding!
                put("tools", JSONArray().apply {
                    put(JSONObject().put("google_search", JSONObject()))
                })
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.3)
                    put("maxOutputTokens", 220)
                })
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }

            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val raw = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            if (conn.responseCode !in 200..299) return@withContext null

            val parts = JSONObject(raw)
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")

            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val t = parts.getJSONObject(i).optString("text", "")
                if (t.isNotBlank()) sb.append(t).append(" ")
            }
            val fullText = sb.toString().trim()
            if (fullText.isEmpty()) return@withContext null

            parseTaggedResponse(fullText)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTaggedResponse(raw: String): UltronAiResult {
        val actionRegex = Regex("^\[ACTION:([^|\]]+)(?:\|([^|\]]*))?(?:\|([^\]]*))?\]\s*")
        val match = actionRegex.find(raw)
        val action = match?.groupValues?.getOrNull(1)?.trim().orEmpty().ifEmpty { "chat" }
        val target = match?.groupValues?.getOrNull(2)?.trim().orEmpty()
        val extra = match?.groupValues?.getOrNull(3)?.trim().orEmpty()
        val spokenReply = raw.replace(actionRegex, "")
            .replace(Regex("[*_#`]+"), "")
            .replace(Regex("\s+"), " ")
            .trim()
            .ifEmpty { "Done." }

        return UltronAiResult(action, target, extra, spokenReply)
    }
}
