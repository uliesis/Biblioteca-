package com.example.data.remote

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

sealed interface LookupResult {
  data object Loading : LookupResult
  data class Success(
    val title: String,
    val subtitle: String = "",
    val body: String,
  ) : LookupResult
  data class NotFound(val query: String) : LookupResult
  data object Offline : LookupResult
}

/**
 * Lightweight on-demand online lookup for Define & Translate actions inside the EPUB reader.
 * Uses free public dictionary (Wiktionary REST + Free Dictionary API) and Google Translate gtx
 * endpoints with clean offline error handling and zero API keys required.
 */
object ReaderLookupService {
  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .build()
  }

  suspend fun defineWord(rawText: String, languageCode: String): LookupResult =
    withContext(Dispatchers.IO) {
      val cleanedWord = extractPrimaryWord(rawText)
      if (cleanedWord.isBlank()) return@withContext LookupResult.NotFound(rawText.trim())

      val lang = if (languageCode.startsWith("en", ignoreCase = true)) "en" else "es"
      var hadNetworkError = false

      // 1. Try Wiktionary REST API first for Spanish (richer ES coverage), Free Dictionary first for English
      if (lang == "es") {
        when (val wiki = fetchWiktionaryDefinition(cleanedWord, "es")) {
          is LookupResult.Success -> return@withContext wiki
          LookupResult.Offline -> hadNetworkError = true
          else -> Unit
        }
        when (val dict = fetchFreeDictionaryDefinition(cleanedWord, "es")) {
          is LookupResult.Success -> return@withContext dict
          LookupResult.Offline -> hadNetworkError = true
          else -> Unit
        }
        when (val wikiEn = fetchWiktionaryDefinition(cleanedWord, "en")) {
          is LookupResult.Success -> return@withContext wikiEn
          LookupResult.Offline -> hadNetworkError = true
          else -> Unit
        }
      } else {
        when (val dict = fetchFreeDictionaryDefinition(cleanedWord, "en")) {
          is LookupResult.Success -> return@withContext dict
          LookupResult.Offline -> hadNetworkError = true
          else -> Unit
        }
        when (val wiki = fetchWiktionaryDefinition(cleanedWord, "en")) {
          is LookupResult.Success -> return@withContext wiki
          LookupResult.Offline -> hadNetworkError = true
          else -> Unit
        }
      }

      if (hadNetworkError) LookupResult.Offline else LookupResult.NotFound(cleanedWord)
    }

  suspend fun translateText(rawText: String, targetLangCode: String): LookupResult =
    withContext(Dispatchers.IO) {
      val query = rawText.trim().take(500)
      if (query.isBlank()) return@withContext LookupResult.NotFound("")

      val tl = if (targetLangCode.startsWith("en", ignoreCase = true)) "en" else "es"
      val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
      val url =
        "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t&q=$encoded"
      val request =
        Request.Builder()
          .url(url)
          .header("User-Agent", "BibliotecaAndroid/1.0")
          .build()

      try {
        client.newCall(request).execute().use { resp ->
          if (!resp.isSuccessful) return@withContext LookupResult.Offline
          val body = resp.body?.string().orEmpty()
          if (body.isBlank()) return@withContext LookupResult.NotFound(query)

          val root = JSONArray(body)
          val segments = root.optJSONArray(0) ?: return@withContext LookupResult.NotFound(query)
          val sb = StringBuilder()
          for (i in 0 until segments.length()) {
            val part = segments.optJSONArray(i)?.optString(0).orEmpty()
            if (part.isNotEmpty()) sb.append(part)
          }
          val detectedLang = root.optString(2).uppercase()
          val translated = sb.toString().trim()
          if (translated.isBlank()) {
            LookupResult.NotFound(query)
          } else {
            val subtitle =
              if (detectedLang.isNotBlank()) "$detectedLang → ${tl.uppercase()}" else tl.uppercase()
            LookupResult.Success(title = query, subtitle = subtitle, body = translated)
          }
        }
      } catch (_: Exception) {
        LookupResult.Offline
      }
    }

  private fun fetchFreeDictionaryDefinition(word: String, lang: String): LookupResult {
    val encoded = URLEncoder.encode(word.lowercase(), StandardCharsets.UTF_8.name())
    val url = "https://api.dictionaryapi.dev/api/v2/entries/$lang/$encoded"
    val request =
      Request.Builder()
        .url(url)
        .header("User-Agent", "BibliotecaAndroid/1.0")
        .build()

    return try {
      client.newCall(request).execute().use { resp ->
        if (resp.code == 404) return LookupResult.NotFound(word)
        if (!resp.isSuccessful) return LookupResult.Offline
        val body = resp.body?.string().orEmpty()
        val arr = JSONArray(body)
        if (arr.length() == 0) return LookupResult.NotFound(word)
        val entry = arr.getJSONObject(0)
        val phonetic = entry.optString("phonetic", "")
        val meanings = entry.optJSONArray("meanings") ?: return LookupResult.NotFound(word)
        val lines = mutableListOf<String>()
        for (m in 0 until minOf(meanings.length(), 3)) {
          val meaning = meanings.getJSONObject(m)
          val pos = meaning.optString("partOfSpeech", "").trim()
          val defs = meaning.optJSONArray("definitions") ?: continue
          if (pos.isNotBlank()) lines.add("[$pos]")
          for (d in 0 until minOf(defs.length(), 3)) {
            val defText = defs.getJSONObject(d).optString("definition", "").trim()
            if (defText.isNotBlank()) lines.add("• $defText")
          }
        }
        if (lines.isEmpty()) {
          LookupResult.NotFound(word)
        } else {
          LookupResult.Success(
            title = entry.optString("word", word),
            subtitle = phonetic,
            body = lines.joinToString("\n"),
          )
        }
      }
    } catch (_: Exception) {
      LookupResult.Offline
    }
  }

  private fun fetchWiktionaryDefinition(word: String, lang: String): LookupResult {
    val encoded = URLEncoder.encode(word.lowercase(), StandardCharsets.UTF_8.name())
    val url = "https://$lang.wiktionary.org/api/rest_v1/page/definition/$encoded"
    val request =
      Request.Builder()
        .url(url)
        .header("User-Agent", "BibliotecaAndroid/1.0 (personal book reader)")
        .build()

    return try {
      client.newCall(request).execute().use { resp ->
        if (resp.code == 404) return LookupResult.NotFound(word)
        if (!resp.isSuccessful) return LookupResult.Offline
        val body = resp.body?.string().orEmpty()
        val root = JSONObject(body)
        val sections = root.optJSONArray(lang) ?: root.optJSONArray("other") ?: return LookupResult.NotFound(word)
        val lines = mutableListOf<String>()
        for (s in 0 until minOf(sections.length(), 3)) {
          val sec = sections.getJSONObject(s)
          val pos = sec.optString("partOfSpeech", "").trim()
          val defs = sec.optJSONArray("definitions") ?: continue
          if (pos.isNotBlank()) lines.add("[$pos]")
          for (d in 0 until minOf(defs.length(), 3)) {
            val rawDef = defs.getJSONObject(d).optString("definition", "")
            val plain = Jsoup.parse(rawDef).text().trim()
            if (plain.isNotBlank()) lines.add("• $plain")
          }
        }
        if (lines.isEmpty()) {
          LookupResult.NotFound(word)
        } else {
          LookupResult.Success(
            title = word,
            subtitle = "Wiktionary (${lang.uppercase()})",
            body = lines.joinToString("\n"),
          )
        }
      }
    } catch (_: Exception) {
      LookupResult.Offline
    }
  }

  internal fun extractPrimaryWord(rawText: String): String {
    val token = rawText.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
    return token.trim { !it.isLetterOrDigit() }
  }
}
