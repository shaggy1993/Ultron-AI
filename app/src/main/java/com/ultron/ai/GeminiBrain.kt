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
 * Gemini Brain (v4.1) — Supports Google's AQ. Auth Keys via x-goog-api-key header
 * + Live Google Search Grounding + Active Model Fallback
 */
object GeminiBrain {

    private val MODEL_PRIORITY = listOf(
        "gemini-helium",
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash"
    )

    @Volatile
    var lastError: String = ""
        private set

    private val ACTION_REGEX = Regex(
        """^\[ACTION:([^|\]]+)(?:\|([^|\]]*))?(?:\|([^\]]*))?\]\s*"""
    )
    private val MARKDOWN_REGEX = Regex("""[*_#`]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val recentTurns = ArrayDeque<Pair<String, String>>(8)

    fun clearHistory() {
        synchronized(recentTurns) {
            recentTurns.clear()
        }
    }

    suspend fun askWithLiveGoogleSearch(
        apiKey: String,
        userQuery: String,
        screenSummary: String
    ): UltronAiResult? = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext null
        lastError = ""

        val systemPrompt = """
You are ULTRON, an ultra-fast, sharp, masculine Android AI assistant with LIVE Google Search access.
Rules:
1. Answer ANY general knowledge or live real-time question (news, cricket score, weather, prices, history, science, tech) accurately using Google Search.
2. Reply in crisp, natural spoken Hinglish using simple Latin letters (1 to 3 short sentences, under 45 words, NO markdown, NO asterisks, NO bullet points) so Text-to-Speech speaks smoothly.
3. ONLY if the user wants to control their phone (open app, click button on screen, call, whatsapp, navigate, scroll, lock, torch), put a single tag at the very start on line 1:
   [ACTION:action_name|target|extra]
   Supported action_name: open_app, click, type, call, whatsapp, youtube, google, navigate, home, back, scroll_down, scroll_up, screenshot, lock, torch_on, torch_off.
   Otherwise do NOT output any [ACTION:...] tag — just give the direct live answer.
        """.trimIndent()

        val contentsArray = buildContentsArray(userQuery, screenSummary)

        for (model in MODEL_PRIORITY) {
            val withTools = callModel(cleanKey, model, systemPrompt, contentsArray, useSearch = true, useThinkingConfig = true)
            if (withTools != null) {
                recordTurn(userQuery, withTools.reply)
                return@withContext withTools
            }

            val withoutThinking = callModel(cleanKey, model, systemPrompt, contentsArray, useSearch = true, useThinkingConfig = false)
            if (withoutThinking != null) {
                recordTurn(userQuery, withoutThinking.reply)
                return@withContext withoutThinking
            }

            val plain = callModel(cleanKey, model, systemPrompt, contentsArray, useSearch = false, useThinkingConfig = false)
            if (plain != null) {
                recordTurn(userQuery, plain.reply)
                return@withContext plain
            }
        }
        null
    }

    private fun buildContentsArray(userQuery: String, screenSummary: String): JSONArray {
        val arr = JSONArray()
        synchronized(recentTurns) {
            for ((u, m) in recentTurns) {
                arr.put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", u)))
                })
                arr.put(JSONObject().apply {
                    put("role", "model")
                    put("parts", JSONArray().put(JSONObject().put("text", m)))
                })
            }
        }
        val currentTurnText = if (screenSummary.isNotBlank()) {
            "Current phone screen: $screenSummary\nUser: $userQuery"
        } else {
            userQuery
        }
        arr.put(JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", currentTurnText)))
        })
        return arr
    }

    private fun recordTurn(userText: String, modelReply: String) {
        synchronized(recentTurns) {
            while (recentTurns.size >= 4) recentTurns.removeFirst()
            recentTurns.addLast(userText to modelReply)
        }
    }

    private fun callModel(
        apiKey: String,
        model: String,
        systemPrompt: String,
        contents: JSONArray,
        useSearch: Boolean,
        useThinkingConfig: Boolean
    ): UltronAiResult? {
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

        return try {
            val payload = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                })
                put("contents", contents)
                if (useSearch) {
                    put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                }
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.3)
                    put("maxOutputTokens", 512)
                    if (useThinkingConfig) {
                        put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
                    }
                })
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } }.orEmpty()
            conn.disconnect()

            if (code !in 200..299 || raw.isBlank()) {
                lastError = "HTTP $code ($model): ${raw.take(180)}"
                return null
            }

            val candidate = JSONObject(raw)
                .optJSONArray("candidates")
                ?.optJSONObject(0) ?: return null
            val parts = candidate.optJSONObject("content")
                ?.optJSONArray("parts") ?: return null

            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val t = part.optString("text", "")
                if (t.isNotBlank()) sb.append(t).append(" ")
            }
            val fullText = sb.toString().trim()
            if (fullText.isEmpty() || fullText == "```") return null

            parseTaggedResponse(fullText)
        } catch (e: Exception) {
            lastError = "NET ($model): ${e.message}"
            null
        }
    }

    private fun parseTaggedResponse(raw: String): UltronAiResult {
        val match = ACTION_REGEX.find(raw)
        val action = match?.groupValues?.getOrNull(1)?.trim().orEmpty().ifEmpty { "chat" }
        val target = match?.groupValues?.getOrNull(2)?.trim().orEmpty()
        val extra = match?.groupValues?.getOrNull(3)?.trim().orEmpty()
        val spokenReply = raw.replace(ACTION_REGEX, "")
            .replace(MARKDOWN_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .ifEmpty { "Done." }

        return UltronAiResult(action, target, extra, spokenReply)
    }
}
