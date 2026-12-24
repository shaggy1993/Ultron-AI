package com.ultron.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Zero-API-Key Live World Knowledge Engine:
 * 1) Live Weather (wttr.in)
 * 2) Live Breaking News Headlines (Google News RSS)
 * 3) Instant World GK & Encyclopedia (DuckDuckGo Instant Answer + Wikipedia Live API)
 */
object WorldKnowledgeEngine {

    suspend fun answerLive(query: String): String? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        val lower = clean.lowercase(Locale.ROOT)

        // 1. Live Weather Check
        if (lower.contains("weather") || lower.contains("mausam") || lower.contains("temperature") || lower.contains("taapman")) {
            val city = extractCity(clean)
            fetchLiveWeather(city)?.let { return@withContext it }
        }

        // 2. Live Breaking News Headlines
        if (lower.contains("news") || lower.contains("khabar") || lower.contains("samachar") || lower.contains("headlines")) {
            fetchLiveNews(clean)?.let { return@withContext it }
        }

        // 3. DuckDuckGo Instant Answer (fast factual GK, math, definitions)
        fetchDuckDuckGo(clean)?.let { return@withContext it }

        // 4. Wikipedia Live Search + Summary (millions of world topics)
        fetchWikipediaSummary(clean)?.let { return@withContext it }

        null
    }

    private fun extractCity(query: String): String {
        val stripped = query.lowercase(Locale.ROOT)
            .replace(Regex("\b(aaj|today|ka|ki|ke|mein|in|of|what|is|the|weather|mausam|temperature|taapman|batao|kya|hai|kaisa)\b"), " ")
            .replace(Regex("\s+"), " ")
            .trim()
        return if (stripped.length >= 2) stripped else ""
    }

    private fun fetchLiveWeather(city: String): String? {
        return try {
            val loc = if (city.isBlank()) "" else URLEncoder.encode(city, "UTF-8")
            val raw = httpGet("https://wttr.in/$loc?format=j1", 5000) ?: return null
            val json = JSONObject(raw)
            val current = json.getJSONArray("current_condition").getJSONObject(0)
            val tempC = current.optString("temp_C", "")
            val feels = current.optString("FeelsLikeC", "")
            val humidity = current.optString("humidity", "")
            val desc = current.getJSONArray("weatherDesc").getJSONObject(0).optString("value", "")
            val area = json.optJSONArray("nearest_area")
                ?.optJSONObject(0)
                ?.optJSONArray("areaName")
                ?.optJSONObject(0)
                ?.optString("value", city.ifBlank { "Aapke area" })
                ?: city.ifBlank { "Aapke area" }

            "$area mein abhi $tempC degree Celsius hai, $desc. Feels like $feels degree aur humidity $humidity percent hai."
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLiveNews(query: String): String? {
        return try {
            val lower = query.lowercase(Locale.ROOT)
            val topic = lower
                .replace(Regex("\b(aaj|ki|ke|ka|live|latest|breaking|today|news|khabar|samachar|headlines|batao|sunao)\b"), " ")
                .replace(Regex("\s+"), " ")
                .trim()

            val url = if (topic.length >= 3) {
                "https://news.google.com/rss/search?q=${URLEncoder.encode(topic, "UTF-8")}&hl=en-IN&gl=IN&ceid=IN:en"
            } else {
                "https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en"
            }

            val xml = httpGet(url, 6000) ?: return null
            val titles = Regex("<item>.*?<title>(?:<!\[CDATA\[)?(.*?)(?:\]\]>)?</title>", RegexOption.DOT_MATCHES_ALL)
                .findAll(xml)
                .map { it.groupValues[1].replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", """).trim() }
                .filter { it.isNotBlank() }
                .take(3)
                .toList()

            if (titles.isEmpty()) return null
            "Taaza live headlines: " + titles.mapIndexed { i, t -> "${i + 1}, $t." }.joinToString(" ")
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchDuckDuckGo(query: String): String? {
        return try {
            val encoded = URLEncoder.encode(cleanQuestionForSearch(query), "UTF-8")
            val raw = httpGet("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1", 4500)
                ?: return null
            val json = JSONObject(raw)
            val answer = json.optString("Answer", "").trim()
            if (answer.isNotEmpty()) return trimForVoice(answer)

            val abstractText = json.optString("AbstractText", "").trim()
            if (abstractText.isNotEmpty()) return trimForVoice(abstractText)
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchWikipediaSummary(query: String): String? {
        return try {
            val searchTopic = cleanQuestionForSearch(query)
            if (searchTopic.length < 2) return null

            val encoded = URLEncoder.encode(searchTopic, "UTF-8")
            val searchRaw = httpGet(
                "https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=1&namespace=0&format=json",
                5000
            ) ?: return null

            val arr = JSONArray(searchRaw)
            val titles = arr.optJSONArray(1) ?: return null
            if (titles.length() == 0) return null
            val bestTitle = titles.getString(0)

            val summaryRaw = httpGet(
                "https://en.wikipedia.org/api/rest_v1/page/summary/${URLEncoder.encode(bestTitle.replace(" ", "_"), "UTF-8")}",
                5000
            ) ?: return null

            val extract = JSONObject(summaryRaw).optString("extract", "").trim()
            if (extract.isNotEmpty()) trimForVoice(extract) else null
        } catch (_: Exception) {
            null
        }
    }

    private fun cleanQuestionForSearch(q: String): String {
        return q.replace(
            Regex("(?i)\b(kaun hai|kya hai|kya hota hai|batao|mujhko batao|mujhe batao|who is|what is|tell me about|explain|meaning of)\b"),
            " "
        ).replace(Regex("[?]+"), "").replace(Regex("\s+"), " ").trim()
    }

    private fun trimForVoice(text: String): String {
        val clean = text.replace(Regex("\s+"), " ").trim()
        val sentences = clean.split(Regex("(?<=[.!?])\s+"))
        val short = sentences.take(2).joinToString(" ")
        return if (short.length > 260) short.take(257) + "..." else short
    }

    private fun httpGet(urlStr: String, timeoutMs: Int): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", "UltronAI-Android/3.0")
        }
        return try {
            if (conn.responseCode in 200..299) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }
}
