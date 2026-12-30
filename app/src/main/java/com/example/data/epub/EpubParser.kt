package com.example.data.epub

import com.example.domain.model.EpubBookMetadata
import com.example.domain.model.EpubChapterEntry
import com.example.domain.model.EpubSpineItem
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile
import nl.siegmann.epublib.domain.Book as EpubLibBook
import nl.siegmann.epublib.domain.TOCReference
import nl.siegmann.epublib.epub.EpubReader
import org.jsoup.Jsoup

/**
 * Wraps epublib-core for offline EPUB parsing (spine, manifest, resources, NCX + EPUB3 nav TOC).
 */
class EpubParser {

  fun parseMetadata(file: File): EpubBookMetadata {
    FileInputStream(file).use { fis -> return parseMetadata(fis) }
  }

  fun parseMetadata(inputStream: InputStream): EpubBookMetadata {
    val epubBook = EpubReader().readEpub(inputStream)
    val spineItems = extractSpineItems(epubBook)
    val tocFromNcx = flattenToc(epubBook.tableOfContents?.tocReferences.orEmpty(), spineItems)
    val tocEntries =
      if (tocFromNcx.isNotEmpty()) {
        tocFromNcx
      } else {
        extractEpub3NavToc(epubBook, spineItems)
      }

    val title = epubBook.title?.trim()?.takeIf { it.isNotEmpty() }
    val author =
      epubBook.metadata?.authors?.joinToString(", ") {
          listOfNotNull(it.firstname, it.lastname).joinToString(" ").trim()
        }?.takeIf { it.isNotEmpty() }

    return EpubBookMetadata(
      title = title,
      author = author,
      tocEntries = tocEntries,
      spineItems = spineItems,
      hasToc = tocEntries.isNotEmpty(),
    )
  }

  fun loadFullBook(file: File): ParsedEpub {
    val book = FileInputStream(file).use { EpubReader().readEpub(it) }
    val spineItems = extractSpineItems(book)
    val tocFromNcx = flattenToc(book.tableOfContents?.tocReferences.orEmpty(), spineItems)
    val tocEntries =
      if (tocFromNcx.isNotEmpty()) tocFromNcx else extractEpub3NavToc(book, spineItems)

    val metadata =
      EpubBookMetadata(
        title = book.title?.trim()?.takeIf { it.isNotEmpty() },
        author =
          book.metadata?.authors?.joinToString(", ") {
              listOfNotNull(it.firstname, it.lastname).joinToString(" ").trim()
            }?.takeIf { it.isNotEmpty() },
        tocEntries = tocEntries,
        spineItems = spineItems,
        hasToc = tocEntries.isNotEmpty(),
      )
    return ParsedEpub(file = file, epubBook = book, metadata = metadata)
  }

  private fun extractSpineItems(epubBook: EpubLibBook): List<EpubSpineItem> {
    val references = epubBook.spine?.spineReferences.orEmpty()
    return references.mapIndexed { index, ref ->
      val res = ref.resource
      val href = normalizeHref(res?.href.orEmpty())
      val title =
        res?.title?.trim()?.takeIf { it.isNotEmpty() }
          ?: href.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Sección ${index + 1}" }
      EpubSpineItem(
        spineIndex = index,
        href = href,
        mediaType = res?.mediaType?.name ?: "application/xhtml+xml",
        title = title,
      )
    }
  }

  private fun flattenToc(
    refs: List<TOCReference>,
    spineItems: List<EpubSpineItem>,
  ): List<EpubChapterEntry> {
    val result = mutableListOf<EpubChapterEntry>()
    val spineByHref = spineItems.associateBy { normalizeHref(it.href) }

    fun visit(list: List<TOCReference>) {
      for (ref in list) {
        val rawHref = ref.completeHref ?: ref.resource?.href.orEmpty()
        val (hrefPath, anchor) = splitHrefAndAnchor(rawHref, ref.fragmentId)
        val normHref = normalizeHref(hrefPath)
        val spineIdx =
          spineByHref[normHref]?.spineIndex
            ?: spineItems.indexOfFirst {
              normalizeHref(it.href).endsWith(normHref, ignoreCase = true) ||
                normHref.endsWith(normalizeHref(it.href), ignoreCase = true)
            }.coerceAtLeast(0)
        val title = ref.title?.trim().orEmpty().ifBlank { "Capítulo ${result.size + 1}" }
        result.add(
          EpubChapterEntry(
            order = result.size + 1,
            title = title,
            href = normHref,
            anchor = anchor,
            spineIndex = spineIdx,
          )
        )
        if (!ref.children.isNullOrEmpty()) {
          visit(ref.children)
        }
      }
    }

    visit(refs)
    return result
  }

  /**
   * Fallback parser for EPUB 3 navigation documents (`nav epub:type="toc"`).
   */
  private fun extractEpub3NavToc(
    epubBook: EpubLibBook,
    spineItems: List<EpubSpineItem>,
  ): List<EpubChapterEntry> {
    val resources = epubBook.resources?.all.orEmpty()
    val navResource =
      resources.firstOrNull { res ->
        val href = res.href.orEmpty().lowercase()
        (href.endsWith(".xhtml") || href.endsWith(".html")) &&
          (href.contains("nav") || href.contains("toc"))
      } ?: return emptyList()

    val html =
      runCatching { navResource.data?.toString(StandardCharsets.UTF_8).orEmpty() }
        .getOrDefault("")
    if (html.isBlank()) return emptyList()

    val doc = Jsoup.parse(html)
    val links = doc.select("nav[epub\\:type=toc] a, nav#toc a, nav.toc a")
    if (links.isEmpty()) return emptyList()

    val baseDir = navResource.href.orEmpty().substringBeforeLast('/', "")
    val spineByHref = spineItems.associateBy { normalizeHref(it.href) }

    return links.mapIndexedNotNull { index, el ->
      val title = el.text().trim()
      val rawHref = el.attr("href").trim()
      if (title.isEmpty() || rawHref.isEmpty()) return@mapIndexedNotNull null
      val resolved = resolveRelativeHref(baseDir, rawHref)
      val (hrefPath, anchor) = splitHrefAndAnchor(resolved, null)
      val normHref = normalizeHref(hrefPath)
      val spineIdx =
        spineByHref[normHref]?.spineIndex
          ?: spineItems.indexOfFirst {
            normalizeHref(it.href).endsWith(normHref, ignoreCase = true)
          }.coerceAtLeast(0)
      EpubChapterEntry(
        order = index + 1,
        title = title,
        href = normHref,
        anchor = anchor,
        spineIndex = spineIdx,
      )
    }
  }

  companion object {
    fun normalizeHref(raw: String): String {
      val decoded = runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8.name()) }.getOrDefault(raw)
      return decoded.substringBefore('#').trim().removePrefix("./").removePrefix("/")
    }

    fun splitHrefAndAnchor(rawHref: String, fallbackFragment: String?): Pair<String, String?> {
      val hashIndex = rawHref.indexOf('#')
      val path = if (hashIndex >= 0) rawHref.substring(0, hashIndex) else rawHref
      val anchorFromHref =
        if (hashIndex >= 0 && hashIndex < rawHref.length - 1) rawHref.substring(hashIndex + 1) else null
      val anchor = anchorFromHref?.takeIf { it.isNotBlank() } ?: fallbackFragment?.takeIf { it.isNotBlank() }
      return path to anchor
    }

    fun resolveRelativeHref(baseDir: String, relative: String): String {
      if (relative.startsWith("http://") || relative.startsWith("https://") || relative.startsWith("data:")) {
        return relative
      }
      if (relative.startsWith("#")) return relative
      val (path, anchor) = splitHrefAndAnchor(relative, null)
      val parts = mutableListOf<String>()
      if (baseDir.isNotBlank()) {
        parts.addAll(baseDir.split('/').filter { it.isNotBlank() && it != "." })
      }
      for (segment in path.removePrefix("/").split('/')) {
        when (segment) {
          "", "." -> Unit
          ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
          else -> parts.add(segment)
        }
      }
      val resolved = parts.joinToString("/")
      return if (anchor != null) "$resolved#$anchor" else resolved
    }

    fun guessMimeType(path: String): String {
      val ext = path.substringAfterLast('.', "").lowercase()
      return when (ext) {
        "xhtml", "html", "htm" -> "application/xhtml+xml"
        "css" -> "text/css"
        "js" -> "application/javascript"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "webp" -> "image/webp"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ncx" -> "application/x-dtbncx+xml"
        else -> "application/octet-stream"
      }
    }
  }
}

class ParsedEpub(
  private val file: File,
  private val epubBook: EpubLibBook,
  val metadata: EpubBookMetadata,
) {
  private val resourceMap: Map<String, ByteArray> by lazy {
    epubBook.resources?.all.orEmpty().associate { res ->
      EpubParser.normalizeHref(res.href.orEmpty()) to (res.data ?: ByteArray(0))
    }
  }

  fun readSpineHtml(spineIndex: Int): String {
    val item = metadata.spineItems.getOrNull(spineIndex) ?: return ""
    val bytes = readResourceBytes(item.href) ?: return ""
    return String(bytes, StandardCharsets.UTF_8)
  }

  fun readResourceBytes(rawHref: String): ByteArray? {
    val normalized = EpubParser.normalizeHref(rawHref)
    resourceMap[normalized]?.let { return it }

    // Case-insensitive & suffix fallback for EPUBs with inconsistent OPF prefixes
    resourceMap.entries.firstOrNull { (k, _) ->
      k.equals(normalized, ignoreCase = true) ||
        k.endsWith("/$normalized", ignoreCase = true) ||
        normalized.endsWith("/$k", ignoreCase = true)
    }?.value?.let { return it }

    // Direct ZIP fallback if epublib missed a resource
    return runCatching {
      ZipFile(file).use { zip ->
        val entry =
          zip.getEntry(normalized)
            ?: zip.entries().asSequence().firstOrNull {
              val name = it.name.removePrefix("/")
              name.equals(normalized, ignoreCase = true) ||
                name.endsWith("/$normalized", ignoreCase = true)
            }
        entry?.let { zip.getInputStream(it).use { stream -> stream.readBytes() } }
      }
    }.getOrNull()
  }

  fun findSpineIndexByHref(rawHref: String): Int? {
    val norm = EpubParser.normalizeHref(rawHref)
    if (norm.isBlank()) return null
    return metadata.spineItems.indexOfFirst {
      val s = EpubParser.normalizeHref(it.href)
      s.equals(norm, ignoreCase = true) ||
        s.endsWith("/$norm", ignoreCase = true) ||
        norm.endsWith("/$s", ignoreCase = true)
    }.takeIf { it >= 0 }
  }
}
