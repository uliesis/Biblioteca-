package com.example.data.remote

import com.example.data.local.Book
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * Multi-source free public chapter finder (no AI, no API keys):
 * 1. Open Library (ISBN edition, work editions, and title/author search across editions).
 * 2. Wikisource MediaWiki API (ES & EN) for public-domain works and structured indexes.
 * 3. Wikipedia MediaWiki API (ES & EN) for chapter lists, tables, and structure sections.
 * 4. Google Books public Volumes API description parsing as a final lightweight fallback.
 */
class ChapterWebSearchDataSource(
  private val api: OpenLibraryApi,
  private val httpClient: OkHttpClient = defaultHttpClient(),
) {

  suspend fun fetchChaptersForBook(
    title: String,
    author: String,
    isbn: String,
  ): List<String> =
    withContext(Dispatchers.IO) {
      // 1. Open Library ISBN + deeper work/edition scan
      val olChapters = tryOpenLibrary(title, author, isbn)
      if (olChapters.size >= 2) return@withContext cleanChapterList(olChapters)

      if (title.isBlank()) return@withContext emptyList()

      // 2. Wikisource official API (ES then EN)
      val wikisourceChapters = tryWikisource(title, author)
      if (wikisourceChapters.size >= 2) return@withContext cleanChapterList(wikisourceChapters)

      // 3. Wikipedia official API (ES then EN)
      val wikipediaChapters = tryWikipedia(title, author)
      if (wikipediaChapters.size >= 2) return@withContext cleanChapterList(wikipediaChapters)

      // 4. Google Books public Volumes API fallback
      val googleBooksChapters = tryGoogleBooks(title, author, isbn)
      if (googleBooksChapters.size >= 2) return@withContext cleanChapterList(googleBooksChapters)

      // If Open Library returned a single valid entry, better than nothing
      cleanChapterList(olChapters)
    }

  private suspend fun tryOpenLibrary(title: String, author: String, isbn: String): List<String> {
    val cleanIsbn = isbn.replace("-", "").trim()
    if (cleanIsbn.isNotEmpty()) {
      val isbnResult =
        runCatching {
            val edition = api.getEditionByIsbn(cleanIsbn)
            val direct = OpenLibraryMapper.extractTocTitles(edition)
            if (direct.size >= 2) return@runCatching direct

            val workKey = edition.works?.firstOrNull()?.key?.substringAfterLast("/")
            if (!workKey.isNullOrBlank()) {
              val editions = api.getWorkEditions(workKey, limit = 20)
              for (ed in editions.entries) {
                val toc = OpenLibraryMapper.extractTocTitles(ed)
                if (toc.size >= 2) return@runCatching toc
              }
            }
            direct
          }
          .getOrDefault(emptyList())
      if (isbnResult.size >= 2) return isbnResult
    }

    if (title.isBlank()) return emptyList()

    val queries =
      buildList {
        add(OpenLibraryMapper.buildSearchQuery(title, author))
        if (author.isNotBlank()) add(title.trim())
      }.distinct()

    for (query in queries) {
      val found =
        runCatching {
            val search = api.searchBooks(query, limit = 6)
            for (doc in search.docs) {
              if (!isRelevantPageTitle(doc.title.orEmpty(), title)) continue

              for (editionKey in doc.editionKeys.orEmpty().take(4)) {
                val ed = runCatching { api.getEditionByKey(editionKey) }.getOrNull()
                val toc = OpenLibraryMapper.extractTocTitles(ed)
                if (toc.size >= 2) return@runCatching toc
              }

              val workId = doc.key?.substringAfterLast("/")
              if (!workId.isNullOrBlank()) {
                val editions = runCatching { api.getWorkEditions(workId, limit = 15) }.getOrNull()
                for (ed in editions?.entries.orEmpty()) {
                  val toc = OpenLibraryMapper.extractTocTitles(ed)
                  if (toc.size >= 2) return@runCatching toc
                }
              }
            }
            emptyList()
          }
          .getOrDefault(emptyList())
      if (found.size >= 2) return found
    }
    return emptyList()
  }

  private fun tryWikisource(title: String, author: String): List<String> {
    val hosts = listOf("es.wikisource.org", "en.wikisource.org")
    val queries =
      buildList {
        if (author.isNotBlank()) add("$title $author".trim())
        add(title.trim())
      }.distinct()

    for (host in hosts) {
      for (query in queries) {
        val pageTitles = searchMediaWikiPages(host, query, limit = 3)
        for (pageTitle in pageTitles) {
          if (!isRelevantPageTitle(pageTitle, title)) continue
          val html = fetchMediaWikiPageHtml(host, pageTitle) ?: continue
          val chapters = extractChaptersFromWikisourceHtml(html, pageTitle)
          if (chapters.size >= 2) return chapters
        }
      }
    }
    return emptyList()
  }

  private fun tryWikipedia(title: String, author: String): List<String> {
    val attempts =
      listOf(
        "es.wikipedia.org" to "$title $author".trim(),
        "es.wikipedia.org" to "$title capítulos".trim(),
        "en.wikipedia.org" to "$title $author".trim(),
        "en.wikipedia.org" to "$title chapters".trim(),
      )
    val visitedPages = mutableSetOf<String>()

    for ((host, query) in attempts) {
      val pageTitles = searchMediaWikiPages(host, query, limit = 3)
      for (pageTitle in pageTitles) {
        val visitKey = "$host::$pageTitle"
        if (!visitedPages.add(visitKey)) continue
        if (!isRelevantPageTitle(pageTitle, title)) continue

        val html = fetchMediaWikiPageHtml(host, pageTitle) ?: continue
        val chapters = extractChaptersFromWikipediaHtml(html)
        if (chapters.size >= 2) return chapters
      }
    }
    return emptyList()
  }

  private fun tryGoogleBooks(title: String, author: String, isbn: String): List<String> {
    val cleanIsbn = isbn.replace("-", "").trim()
    val query =
      when {
        cleanIsbn.isNotEmpty() -> "isbn:$cleanIsbn"
        author.isNotBlank() -> "intitle:${title.trim()}+inauthor:${author.trim()}"
        else -> "intitle:${title.trim()}"
      }

    return runCatching {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val url = "https://www.googleapis.com/books/v1/volumes?q=$encoded&maxResults=5"
        val body = httpGet(url) ?: return@runCatching emptyList()
        val root = JSONObject(body)
        val items = root.optJSONArray("items") ?: return@runCatching emptyList()
        for (i in 0 until items.length()) {
          val item = items.optJSONObject(i) ?: continue
          val info = item.optJSONObject("volumeInfo") ?: continue
          val volTitle = info.optString("title", "")
          if (cleanIsbn.isEmpty() && !isRelevantPageTitle(volTitle, title)) continue
          val description = info.optString("description", "")
          val extracted = extractChaptersFromTextBlock(description)
          if (extracted.size >= 2) return@runCatching extracted
        }
        emptyList()
      }
      .getOrDefault(emptyList())
  }

  private fun searchMediaWikiPages(host: String, query: String, limit: Int): List<String> {
    return runCatching {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val url =
          "https://$host/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=$limit&utf8=1&format=json"
        val body = httpGet(url) ?: return@runCatching emptyList()
        val root = JSONObject(body)
        val results = root.optJSONObject("query")?.optJSONArray("search") ?: return@runCatching emptyList()
        buildList {
          for (i in 0 until results.length()) {
            val t = results.optJSONObject(i)?.optString("title").orEmpty().trim()
            if (t.isNotEmpty()) add(t)
          }
        }
      }
      .getOrDefault(emptyList())
  }

  private fun fetchMediaWikiPageHtml(host: String, pageTitle: String): String? {
    return runCatching {
        val encoded = URLEncoder.encode(pageTitle, StandardCharsets.UTF_8.name())
        val url =
          "https://$host/w/api.php?action=parse&page=$encoded&prop=text&redirects=1&utf8=1&format=json"
        val body = httpGet(url) ?: return@runCatching null
        val root = JSONObject(body)
        root.optJSONObject("parse")?.optJSONObject("text")?.optString("*")?.takeIf { it.isNotBlank() }
      }
      .getOrNull()
  }

  private fun httpGet(url: String): String? {
    val request =
      Request.Builder()
        .url(url)
        .header("User-Agent", USER_AGENT)
        .header("Accept", "application/json")
        .build()
    return httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) return null
      response.body?.string()
    }
  }

  companion object {
    private const val USER_AGENT = "BibliotecaAndroid/1.0 (https://openlibrary.org; local-reader)"
    private const val MAX_CHAPTERS = 500

    private val CHAPTER_HEADING_KEYWORDS =
      listOf(
        "capitulo",
        "capitulos",
        "indice",
        "estructura",
        "contenido",
        "contenidos",
        "partes",
        "cuentos",
        "relatos",
        "volumenes",
        "tomos",
        "libros",
        "lista de capitulos",
        "lista de episodios",
        "chapter",
        "chapters",
        "table of contents",
        "contents",
        "structure",
        "list of chapters",
        "parts",
        "stories",
        "volumes",
        "books",
        "sections",
      )

    private val EXCLUDED_HEADING_KEYWORDS =
      listOf(
        "referencias",
        "enlaces externos",
        "vease tambien",
        "bibliografia",
        "notas",
        "adaptaciones",
        "personajes",
        "premios",
        "recepcion",
        "critica",
        "references",
        "external links",
        "see also",
        "bibliography",
        "notes",
        "adaptations",
        "characters",
        "awards",
        "reception",
        "film",
        "television",
        "publication history",
      )

    private val NOISE_LINK_PREFIXES =
      listOf(
        "editar",
        "edit",
        "archivo:",
        "file:",
        "categoria:",
        "category:",
        "plantilla:",
        "template:",
        "especial:",
        "special:",
        "ayuda:",
        "help:",
        "wikisource:",
        "wikipedia:",
        "discusion:",
        "talk:",
        "indice:",
        "index:",
        "autor:",
        "author:",
        "portada",
        "main page",
      )

    private fun defaultHttpClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /**
     * Checks whether a candidate Wikipedia/Wikisource/OpenLibrary page title plausibly refers
     * to the target book title.
     */
    internal fun isRelevantPageTitle(candidateTitle: String, bookTitle: String): Boolean {
      val normCandidate = normalizeForMatch(candidateTitle)
      val normBook = normalizeForMatch(bookTitle)
      if (normCandidate.isEmpty() || normBook.isEmpty()) return false
      if (normCandidate.contains(normBook) || normBook.contains(normCandidate)) return true

      val stopWords = setOf("el", "la", "los", "las", "de", "del", "un", "una", "y", "en", "the", "of", "and", "a", "an", "to", "in")
      val bookTokens = normBook.split(" ").filter { it.length >= 2 && it !in stopWords }.distinct()
      if (bookTokens.isEmpty()) return normCandidate.contains(normBook.take(4))

      val candidateTokens = normCandidate.split(" ").toSet()
      val matched = bookTokens.count { token -> candidateTokens.any { it == token || it.startsWith(token) } }
      val required = if (bookTokens.size <= 2) bookTokens.size else ((bookTokens.size * 0.6).toInt().coerceAtLeast(2))
      return matched >= required
    }

    /**
     * Extracts chapter entries from Wikisource HTML pages (subpage links or structured TOC lists).
     */
    internal fun extractChaptersFromWikisourceHtml(html: String, pageTitle: String): List<String> {
      val doc = Jsoup.parse(html)
      doc.select(".navbox, .toc, .mw-editsection, sup.reference, .header_notes, .ws-noexport, style, script").remove()
      val root = doc.selectFirst(".mw-parser-output") ?: doc.body()
      val normPage = normalizeForMatch(pageTitle)

      // 1. Prefer subpage links (e.g. href="/wiki/Don_Quijote/Capítulo_I") inside lists/tables
      val subpageCandidates = mutableListOf<String>()
      root.select("li a[href], dd a[href], td a[href], p a[href]").forEach { link ->
        val href = link.attr("href")
        val titleAttr = link.attr("title")
        val text = cleanText(link.text())
        if (text.length < 2 || isNoiseLabel(text) || isNoiseLabel(titleAttr)) return@forEach
        val isSubpage =
          href.contains("/wiki/") &&
            (href.count { it == '/' } >= 3 || normalizeForMatch(titleAttr).startsWith("$normPage "))
        if (isSubpage) {
          subpageCandidates += text
        }
      }
      val uniqueSubpages = cleanChapterList(subpageCandidates)
      if (uniqueSubpages.size >= 2) return uniqueSubpages

      // 2. Otherwise inspect ordered or unordered lists in the main body
      val listCandidates = mutableListOf<String>()
      root.select("ol, ul").forEach { list ->
        val items =
          list.children()
            .filter { it.tagName().equals("li", ignoreCase = true) }
            .map { cleanText(it.text()) }
            .filter { it.length in 2..180 && !isNoiseLabel(it) }
        if (items.size >= 2 && items.size > listCandidates.size) {
          listCandidates.clear()
          listCandidates.addAll(items)
        }
      }
      return cleanChapterList(listCandidates)
    }

    /**
     * Extracts chapter entries from Wikipedia article HTML by inspecting chapter/structure
     * sections (lists or tables) and falling back to wikitable chapter listings.
     */
    internal fun extractChaptersFromWikipediaHtml(html: String): List<String> {
      val doc = Jsoup.parse(html)
      doc.select("sup.reference, .mw-editsection, .navbox, .infobox, .hatnote, .reflist, style, script").remove()
      val root = doc.selectFirst(".mw-parser-output") ?: doc.body()

      // Pass 1: Walk top-level children looking for a chapter/structure heading
      var inChapterSection = false
      var sectionHeadingLevel = Int.MAX_VALUE
      val sectionResults = mutableListOf<String>()

      for (child in root.children()) {
        val heading = extractHeadingInfo(child)
        if (heading != null) {
          val (level, headingText) = heading
          val normHeading = normalizeForMatch(headingText)
          if (inChapterSection && level <= sectionHeadingLevel) {
            if (sectionResults.size >= 2) return cleanChapterList(sectionResults)
            inChapterSection = false
            sectionHeadingLevel = Int.MAX_VALUE
          }
          val isExcluded = EXCLUDED_HEADING_KEYWORDS.any { normHeading.contains(it) }
          val isMatch = !isExcluded && CHAPTER_HEADING_KEYWORDS.any { normHeading.contains(it) }
          if (isMatch) {
            inChapterSection = true
            sectionHeadingLevel = level
          }
          continue
        }

        if (!inChapterSection) continue

        // Extract from tables inside the chapter section
        if (child.tagName().equals("table", ignoreCase = true) || child.selectFirst("table.wikitable") != null) {
          val table = if (child.tagName().equals("table", ignoreCase = true)) child else child.selectFirst("table.wikitable")!!
          val rows = extractChaptersFromTable(table)
          if (rows.size >= 2) sectionResults.addAll(rows)
          continue
        }

        // Extract from <ol>, <ul>, or <div class="div-col"> containing lists
        val lists =
          if (child.tagName().equals("ol", ignoreCase = true) || child.tagName().equals("ul", ignoreCase = true)) {
            listOf(child)
          } else {
            child.select("> ol, > ul, .div-col > ol, .div-col > ul")
          }
        for (list in lists) {
          list.children()
            .filter { it.tagName().equals("li", ignoreCase = true) }
            .forEach { li ->
              // Grab own text before nested sub-lists, or full text if simple
              val clone = li.clone()
              clone.select("ul, ol").remove()
              val text = cleanText(clone.text())
              if (text.length in 2..180 && !isNoiseLabel(text)) {
                sectionResults.add(text)
              }
            }
        }

        // Extract from definition lists (<dl><dt>)
        if (child.tagName().equals("dl", ignoreCase = true)) {
          child.select("dt").forEach { dt ->
            val text = cleanText(dt.text())
            if (text.length in 2..160 && !isNoiseLabel(text)) {
              sectionResults.add(text)
            }
          }
        }
      }

      if (sectionResults.size >= 2) return cleanChapterList(sectionResults)

      // Pass 2: Look for any wikitable on the page whose headers explicitly denote chapters
      for (table in root.select("table.wikitable")) {
        val headerText = normalizeForMatch(table.select("tr").firstOrNull()?.text().orEmpty())
        if (
          headerText.contains("capitulo") ||
            headerText.contains("chapter") ||
            headerText.contains("titulo") && (headerText.contains("n") || headerText.contains("#")) ||
            headerText.contains("title") && (headerText.contains("no") || headerText.contains("#"))
        ) {
          val rows = extractChaptersFromTable(table)
          if (rows.size >= 2) return cleanChapterList(rows)
        }
      }

      return emptyList()
    }

    /**
     * Extracts numbered chapter lists from plain text descriptions (e.g. Google Books description).
     */
    internal fun extractChaptersFromTextBlock(text: String): List<String> {
      if (text.isBlank()) return emptyList()
      val plain = Jsoup.parse(text).wholeText()
      val explicitRegex =
        Regex(
          "(?:Cap[íi]tulo|Chapter|Parte|Part|Cap\\.?)\\s*(?:\\d+|[IVXLCDM]+)\\s*[:.\\-–—]?\\s*[^\\n;]{0,90}",
          RegexOption.IGNORE_CASE,
        )
      val explicitMatches =
        explicitRegex
          .findAll(plain)
          .map { cleanText(it.value) }
          .filter { it.length in 4..140 }
          .toList()
      if (explicitMatches.size >= 2) return cleanChapterList(explicitMatches)

      // Also detect multi-line numbered TOC blocks (1. Title \n 2. Title \n 3. Title)
      val numberedLineRegex = Regex("^\\s*(\\d{1,3})[.)\\-]\\s+(.{2,120})$")
      val lines = plain.lines().mapNotNull { line ->
        val m = numberedLineRegex.find(line.trim()) ?: return@mapNotNull null
        val num = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
        val label = cleanText(m.groupValues[2])
        if (label.isNotEmpty()) num to label else null
      }
      if (lines.size >= 3 && lines.first().first == 1) {
        return cleanChapterList(lines.map { "${it.first}. ${it.second}" })
      }
      return emptyList()
    }

    private fun extractHeadingInfo(element: Element): Pair<Int, String>? {
      val tag = element.tagName().lowercase()
      if (tag in listOf("h2", "h3", "h4")) {
        return tag.substring(1).toInt() to cleanText(element.text())
      }
      // Modern MediaWiki wraps headings inside <div class="mw-heading mw-heading2"><h2>...</h2></div>
      if (tag == "div" && element.hasClass("mw-heading")) {
        val inner = element.selectFirst("h2, h3, h4") ?: return null
        val level = inner.tagName().lowercase().substring(1).toIntOrNull() ?: return null
        return level to cleanText(inner.text())
      }
      return null
    }

    private fun extractChaptersFromTable(table: Element): List<String> {
      val rows = table.select("tr")
      if (rows.size < 3) return emptyList()

      val headerRow = rows.firstOrNull() ?: return emptyList()
      val headerCells = headerRow.select("th, td").map { normalizeForMatch(it.text()) }
      val titleCol =
        headerCells.indexOfFirst {
          it.contains("titulo") || it.contains("title") || it.contains("capitulo") || it.contains("chapter") || it.contains("nombre") || it.contains("name")
        }
      val numberCol =
        headerCells.indexOfFirst {
          it == "#" || it == "n" || it == "no" || it == "num" || it.startsWith("n ") || it.contains("numero") || it.contains("number")
        }

      val targetCol =
        when {
          titleCol >= 0 -> titleCol
          headerCells.size >= 2 && numberCol == 0 -> 1
          headerCells.isNotEmpty() -> 0
          else -> return emptyList()
        }

      val results = mutableListOf<String>()
      for (row in rows.drop(1)) {
        val cells = row.select("th, td")
        if (cells.size <= targetCol) continue
        val titleVal = cleanText(cells[targetCol].text())
        if (titleVal.length < 2 || titleVal.length > 180 || isNoiseLabel(titleVal)) continue

        val numVal =
          if (numberCol >= 0 && numberCol != targetCol && numberCol < cells.size) {
            cleanText(cells[numberCol].text())
          } else {
            ""
          }
        val combined =
          if (numVal.isNotEmpty() && numVal.length <= 12 && !titleVal.startsWith(numVal, ignoreCase = true)) {
            "$numVal. $titleVal"
          } else {
            titleVal
          }
        results.add(combined)
      }
      return results
    }

    private fun cleanChapterList(raw: List<String>): List<String> {
      val seen = LinkedHashSet<String>()
      val result = mutableListOf<String>()
      for (item in raw) {
        val cleaned = cleanText(item).take(Book.MAX_TITLE)
        if (cleaned.length < 2 || isNoiseLabel(cleaned)) continue
        val key = cleaned.lowercase()
        if (seen.add(key)) {
          result.add(cleaned)
          if (result.size >= MAX_CHAPTERS) break
        }
      }
      return result
    }

    private fun cleanText(input: String): String {
      return input
        .replace(Regex("\\[[^\\]]{1,24}]"), "") // strip footnotes like [1], [nota 2]
        .replace(Regex("\\s+"), " ")
        .trim()
        .trimEnd(':', ';', '·')
        .trim()
    }

    private fun isNoiseLabel(text: String): Boolean {
      val norm = normalizeForMatch(text)
      if (norm.isEmpty()) return true
      if (NOISE_LINK_PREFIXES.any { norm.startsWith(it) || norm == it.trimEnd(':') }) return true
      return norm.startsWith("http") || norm == "isbn" || norm.startsWith("isbn ")
    }

    private fun normalizeForMatch(input: String): String {
      val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
      return decomposed
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    }
  }
}
