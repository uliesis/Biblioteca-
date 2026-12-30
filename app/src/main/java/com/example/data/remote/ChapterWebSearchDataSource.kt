package com.example.data.remote

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

/**
 * Auto-fetches chapter lists:
 * 1. Tries Open Library table_of_contents by ISBN and its work's editions.
 * 2. Falls back to web search parsing (Wikipedia/HTML TOC hints) when Open Library has no TOC.
 * Returns emptyList() if nothing reliable is found.
 */
class ChapterWebSearchDataSource(
  private val api: OpenLibraryApi,
) {

  suspend fun fetchChaptersForBook(
    title: String,
    author: String,
    isbn: String,
  ): List<String> =
    withContext(Dispatchers.IO) {
      // 1. Open Library ISBN and edition lookup
      val olChapters = tryOpenLibrary(title, author, isbn)
      if (olChapters.isNotEmpty()) return@withContext olChapters

      // 2. Fallback web search lookup
      tryWebFallback(title, author)
    }

  private suspend fun tryOpenLibrary(title: String, author: String, isbn: String): List<String> {
    val cleanIsbn = isbn.replace("-", "").trim()
    if (cleanIsbn.isNotEmpty()) {
      runCatching {
          val edition = api.getEditionByIsbn(cleanIsbn)
          val direct = OpenLibraryMapper.extractTocTitles(edition)
          if (direct.isNotEmpty()) return direct

          val workKey = edition.works?.firstOrNull()?.key?.substringAfterLast("/")
          if (!workKey.isNullOrBlank()) {
            val editions = api.getWorkEditions(workKey, limit = 8)
            for (ed in editions.entries) {
              val toc = OpenLibraryMapper.extractTocTitles(ed)
              if (toc.isNotEmpty()) return toc
            }
          }
        }
    }

    if (title.isBlank()) return emptyList()
    return runCatching {
        val search = api.searchBooks(OpenLibraryMapper.buildSearchQuery(title, author), limit = 5)
        for (doc in search.docs) {
          for (editionKey in doc.editionKeys.orEmpty().take(3)) {
            val ed = runCatching { api.getEditionByKey(editionKey) }.getOrNull()
            val toc = OpenLibraryMapper.extractTocTitles(ed)
            if (toc.isNotEmpty()) return@runCatching toc
          }
          val workId = doc.key?.substringAfterLast("/")
          if (!workId.isNullOrBlank()) {
            val editions = runCatching { api.getWorkEditions(workId, limit = 6) }.getOrNull()
            for (ed in editions?.entries.orEmpty()) {
              val toc = OpenLibraryMapper.extractTocTitles(ed)
              if (toc.isNotEmpty()) return@runCatching toc
            }
          }
        }
        emptyList()
      }
      .getOrDefault(emptyList())
  }

  private fun tryWebFallback(title: String, author: String): List<String> {
    if (title.isBlank()) return emptyList()
    return runCatching {
        val encoded =
          URLEncoder.encode("$title $author chapters OR capítulos".trim(), StandardCharsets.UTF_8.name())
        val doc =
          Jsoup.connect("https://html.duckduckgo.com/html/?q=$encoded")
            .userAgent("Mozilla/5.0 (Linux; Android 14) Bibliteca/1.0")
            .timeout(10000)
            .get()

        val snippets = doc.select(".result__snippet").map { it.text() }
        val chapterRegex =
          Regex("(?:Cap[íi]tulo|Chapter|Cap\\.?)\\s*\\d+[^.;\\n]{0,60}", RegexOption.IGNORE_CASE)
        val extracted =
          snippets
            .flatMap { chapterRegex.findAll(it).map { m -> m.value.trim() }.toList() }
            .distinctBy { it.lowercase() }
        if (extracted.size >= 2) extracted else emptyList()
      }
      .getOrDefault(emptyList())
  }
}
