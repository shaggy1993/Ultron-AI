```kotlin
package com.ultron.ai

import android.net.Uri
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
 * Zero-API-Key Live World Knowledge Engine (v4):
 * 1) Live Weather (wttr.in + Open-Meteo reliable fallback)
 * 2) Live Breaking News Headlines (Google News India RSS with clean decoding)
 * 3) Instant World GK & Encyclopedia (DuckDuckGo + English & Hindi Wikipedia)
 */
object WorldKnowledgeEngine {
  private val WEATHER_KEYWORDS = listOf(
        "weather", "mausam", "temperature", "taapman",
        "मौसम", "तापमान", "बारिश", "गरमी", "गर्मी", "सर्दी"
    )

    private val NEWS_KEYWORDS = listOf(
        "news", "khabar", "khabre", "samachar", "headlines",
        "खबर", "खबरें", "समाचार", "न्यूज़", "न्यूज", "ताजा"
    )

    private val CITY_STRIP_REGEX = Regex(
        """(?iu)\b(aaj|today|ka|ki|ke|mein|me|in|of|what|is|the|weather|mausam|temperature|taapman|batao|kya|hai|kaisa|आज|का|की|के|में|मौसम|तापमान|कैसा|है|बताओ)\b"""
    )

    private val NEWS_STRIP_REGEX = Regex(
        """(?iu)\b(aaj|ki|ke|ka|live|latest|breaking|today|news|khabar|khabre|samachar|headlines|batao|sunao|taaza|आज|की|के|का|ताजा|खबर|खबरें|समाचार|न्यूज़|न्यूज|बताओ|सुनाओ)\b"""
    )
    private val QUESTION_STRIP_REGEX = Regex(
        """(?iu)\b(kaun hai|kaun the|kya hai|kya hota hai|batao|mujhko batao|mujhe batao|who is|who was|what is|what was|tell me about|explain|meaning of|कौन है|कौन थे|क्या है|क्या होता है|बताओ|मुझे बताओ)\b"""
    )

    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val RSS_ITEM_TITLE_REGEX = Regex(
        """<item>.*?<title>(?:<!\[CDATA\[)?(.*?)(?:\]\]>)?</title>""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )

    suspend fun answerLive(query: String): String? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        val lower = clean.lowercase(Locale.ROOT)

        // 1. Live Weather Check
        if (WEATHER_KEYWORDS.any { lower.contains(it) }) {
            val city = extractCity(clean)
            fetchLiveWeather(city)?.let { return@withContext it }
        }
        // 2. Live Breaking News Headlines
        if (NEWS_KEYWORDS.any { lower.contains(it) }) {
            fetchLiveNews(clean)?.let { return@withContext it }
        }

        // 3. DuckDuckGo Instant Answer
        fetchDuckDuckGo(clean)?.let { return@withContext it }

        // 4. Wikipedia Live Search (English first, then Hindi)
        fetchWikipediaSummary(clean, "en")?.let { return@withContext it }
        fetchWikipediaSummary(clean, "hi")?.let { return@withContext it }

        null
    }

    private fun extractCity(query: String): String {
        val stripped = query.lowercase(Locale.ROOT)
            .replace(CITY_STRIP_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return if (stripped.length >= 2) stripped else ""
    }
    private fun fetchLiveWeather(city: String): String? {
        // Primary: wttr.in
        fetchWttrWeather(city)?.let { return it }
        // Reliable Fallback: Open-Meteo Geocoding + Forecast
        val targetCity = city.ifBlank { "New Delhi" }
        return fetchOpenMeteoWeather(targetCity)
    }

    private fun fetchWttrWeather(city: String): String? {
        return try {
            val loc = if (city.isBlank()) "" else URLEncoder.encode(city, "UTF-8")
            val raw = httpGet("https://wttr.in/$loc?format=j1", 4500) ?: return null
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

    private fun fetchOpenMeteoWeather(city: String): String? {
        return try {
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(city, "UTF-8")}&count=1&language=en&format=json"
            val geoRaw = httpGet(geoUrl, 4500) ?: return null
            val results = JSONObject(geoRaw).optJSONArray("results") ?: return null
            if (results.length() == 0) return null

            val place = results.getJSONObject(0)
            val name = place.optString("name", city)
            val lat = place.getDouble("latitude")
            val lon = place.getDouble("longitude")
            val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code"
            val wRaw = httpGet(weatherUrl, 4500) ?: return null
            val cur = JSONObject(wRaw).getJSONObject("current")
            val temp = cur.optDouble("temperature_2m").toInt()
            val feels = cur.optDouble("apparent_temperature").toInt()
            val hum = cur.optInt("relative_humidity_2m")
            val code = cur.optInt("weather_code", -1)
            val desc = wmoCodeToText(code)

            "$name mein abhi $temp degree Celsius hai, $desc. Feels like $feels degree aur humidity $hum percent hai."
        } catch (_: Exception) {
            null
        }
    }
    private fun wmoCodeToText(code: Int): String = when (code) {
        0 -> "asman bilkul saaf hai"
        1, 2, 3 -> "halke baadal hain"
        45, 48 -> "kohra hai"
        51, 53, 55, 61, 63, 65, 80, 81, 82 -> "baarish ho rahi hai"
        95, 96, 99 -> "tezz toofan aur baarish hai"
        else -> "mausam samanya hai"
    }

    private fun fetchLiveNews(query: String): String? {
        return try {
            val topic = query.lowercase(Locale.ROOT)
                .replace(NEWS_STRIP_REGEX, " ")
                .replace(WHITESPACE_REGEX, " ")
                .trim()

            val url = if (topic.length >= 2) {
                "https://news.google.com/rss/search?q=${URLEncoder.encode(topic, "UTF-8")}&hl=en-IN&gl=IN&ceid=IN:en"
            } else {
                "https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en"
            }
            val xml = httpGet(url, 6000) ?: return null
            val titles = RSS_ITEM_TITLE_REGEX.findAll(xml)
                .map { unescapeHtml(it.groupValues[1]).trim() }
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
            val cleaned = cleanQuestionForSearch(query)
            if (cleaned.length < 2) return null
            val encoded = URLEncoder.encode(cleaned, "UTF-8")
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

    private fun fetchWikipediaSummary(query: String, langCode: String): String? {
        return try {
            val searchTopic = cleanQuestionForSearch(query)
            if (searchTopic.length < 2) return null

            val encoded = URLEncoder.encode(searchTopic, "UTF-8")
            val searchRaw = httpGet(
                "https://$langCode.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=1&namespace=0&format=json",
                5000
            ) ?: return null
          val arr = JSONArray(searchRaw)
            val titles = arr.optJSONArray(1) ?: return null
            if (titles.length() == 0) return null
            val bestTitle = titles.getString(0)

            val safeTitle = Uri.encode(bestTitle.replace(" ", "_"))
            val summaryRaw = httpGet(
                "https://$langCode.wikipedia.org/api/rest_v1/page/summary/$safeTitle",
                5000
            ) ?: return null

            val extract = JSONObject(summaryRaw).optString("extract", "").trim()
            if (extract.isNotEmpty()) trimForVoice(extract) else null
        } catch (_: Exception) {
            null
        }
    }

    private fun cleanQuestionForSearch(q: String): String {
        return q.replace(QUESTION_STRIP_REGEX, " ")
            .replace(Regex("""[?।]+"""), "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }
    private fun unescapeHtml(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&ndash;", "-")
            .replace("&mdash;", "-")
            .replace("&nbsp;", " ")
            .replace(Regex("""<[^>]+>"""), "")
            .replace(WHITESPACE_REGEX, " ")
    }

    private fun trimForVoice(text: String): String {
        val clean = text.replace(WHITESPACE_REGEX, " ").trim()
        val sentences = clean.split(Regex("""(?<=[.!?।])\s+"""))
        val short = sentences.take(2).joinToString(" ")
        return if (short.length > 260) short.take(257) + "..." else short
    }
    private fun httpGet(urlStr: String, timeoutMs: Int): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "UltronAI-Android/4.0")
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
```
