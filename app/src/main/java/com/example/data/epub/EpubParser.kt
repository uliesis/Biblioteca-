package com.example.data.epub

import com.example.domain.model.EpubBookMetadata
import com.example.domain.model.EpubChapterEntry
import com.example.domain.model.EpubSpineItem
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import nl.siegmann.epublib.domain.Book as EpubLibBook
import nl.siegmann.epublib.domain.TOCReference
import nl.siegmann.epublib.epub.EpubReader
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

class EpubDrmProtectedException : Exception("EPUB is protected by DRM")

/**
 * Offline EPUB 2 & EPUB 3 parser.
 * Combines epublib-core with a resilient direct ZipFile + Jsoup XML/HTML parser so real-world
 * EPUB files (EPUB 3 nav, Calibre, malformed XML, data descriptors, large images) always load cleanly.
 */
class EpubParser {

  fun parseMetadata(file: File): EpubBookMetadata {
    if (!file.exists() || file.length() == 0L) {
      throw IllegalArgumentException("EPUB file is missing or empty")
    }

    // Prefer direct ZipFile parser first: lazy, memory-safe, handles EPUB 2 & EPUB 3 & quirks
    val zipMetadata = runCatching { parseMetadataFromZip(file) }.getOrNull()
    if (zipMetadata != null && zipMetadata.spineItems.isNotEmpty()) {
      // If ZipFile found spine but no TOC, see if epublib-core can extract an NCX TOC
      if (zipMetadata.tocEntries.isEmpty()) {
        val epubLibMeta =
          runCatching { FileInputStream(file).use { parseWithEpubLib(it) } }.getOrNull()
        if (epubLibMeta != null && epubLibMeta.tocEntries.isNotEmpty()) {
          return zipMetadata.copy(tocEntries = epubLibMeta.tocEntries, hasToc = true)
        }
      }
      return zipMetadata
    }

    // Check specifically for DRM before falling back
    checkDrm(file)

    // Fallback to epublib-core
    return FileInputStream(file).use { fis -> parseWithEpubLib(fis) }
  }

  fun parseMetadata(inputStream: InputStream): EpubBookMetadata {
    val temp = File.createTempFile("bib_epub_", ".epub")
    return try {
      temp.outputStream().use { out -> inputStream.copyTo(out) }
      parseMetadata(temp)
    } finally {
      runCatching { temp.delete() }
    }
  }

  fun loadFullBook(file: File): ParsedEpub {
    val metadata = parseMetadata(file)
    // Lazy ZipFile-backed ParsedEpub avoids loading large illustrated EPUBs entirely into RAM
    return ParsedEpub(file = file, epubBook = null, metadata = metadata)
  }

  private fun checkDrm(file: File) {
    val isDrm =
      runCatching {
        ZipFile(file).use { zip -> hasDrmEncryption(zip) }
      }.getOrDefault(false)
    if (isDrm) throw EpubDrmProtectedException()
  }

  private fun hasDrmEncryption(zip: ZipFile): Boolean {
    val encEntry = findEntry(zip, "META-INF/encryption.xml") ?: return false
    val encDoc = Jsoup.parse(readEntryText(zip, encEntry), "", Parser.xmlParser())
    val allElements = encDoc.allElements
    val hasEncryptedData =
      allElements.any { it.tagName().substringAfter(':').equals("EncryptedData", ignoreCase = true) }
    if (!hasEncryptedData) return false
    val methods =
      allElements
        .filter { it.tagName().substringAfter(':').equals("EncryptionMethod", ignoreCase = true) }
        .map { it.attr("Algorithm").lowercase() }
        .filter { it.isNotBlank() }
    if (methods.isEmpty()) return true
    return methods.any { alg ->
      !alg.contains("idpf.org/2008/embedding") && !alg.contains("ns.adobe.com/pdf/enc#rc")
    }
  }

  private fun parseMetadataFromZip(file: File): EpubBookMetadata {
    ZipFile(file).use { zip ->
      // Verify DRM early so user gets a clear error if book is Adobe/LCP encrypted
      if (hasDrmEncryption(zip)) throw EpubDrmProtectedException()

      // 1. Locate OPF path from META-INF/container.xml or scan ZIP for .opf
      val opfPath = locateOpfPath(zip) ?: error("OPF package document not found in EPUB")
      val opfEntry = findEntry(zip, opfPath) ?: error("OPF entry missing: $opfPath")
      val opfBaseDir = opfPath.substringBeforeLast('/', "")
      val opfXml = readEntryText(zip, opfEntry)
      val opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser())
      val opfElements = opfDoc.allElements

      // 2. Metadata (title & author)
      val title =
        opfElements.firstOrNull { it.tagName().substringAfter(':').equals("title", ignoreCase = true) }
          ?.text()?.trim()?.takeIf { it.isNotEmpty() }
      val authors =
        opfElements
          .filter { it.tagName().substringAfter(':').equals("creator", ignoreCase = true) }
          .map { it.text().trim() }
          .filter { it.isNotEmpty() }
      val author = authors.joinToString(", ").takeIf { it.isNotEmpty() }

      // 3. Manifest items
      data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String,
      )

      val manifestById = mutableMapOf<String, ManifestItem>()
      val manifestList = mutableListOf<ManifestItem>()
      for (el in opfElements.filter { it.tagName().substringAfter(':').equals("item", ignoreCase = true) }) {
        val id = el.attr("id").trim()
        val rawHref = el.attr("href").trim()
        if (id.isEmpty() || rawHref.isEmpty()) continue
        val resolved = resolveRelativeHref(opfBaseDir, rawHref).substringBefore('#')
        val item =
          ManifestItem(
            id = id,
            href = normalizeHref(resolved),
            mediaType = el.attr("media-type").trim(),
            properties = el.attr("properties").trim(),
          )
        manifestById[id] = item
        manifestList.add(item)
      }

      // 4. Spine reading order
      val spineEl = opfElements.firstOrNull { it.tagName().substringAfter(':').equals("spine", ignoreCase = true) }
      val spineItems = mutableListOf<EpubSpineItem>()
      for (itemref in opfElements.filter { it.tagName().substringAfter(':').equals("itemref", ignoreCase = true) }) {
        val idref = itemref.attr("idref").trim()
        val manifestItem = manifestById[idref] ?: continue
        val href = manifestItem.href
        val fallbackTitle =
          href.substringAfterLast('/').substringBeforeLast('.').ifBlank {
            "Sección ${spineItems.size + 1}"
          }
        spineItems.add(
          EpubSpineItem(
            spineIndex = spineItems.size,
            href = href,
            mediaType = manifestItem.mediaType.ifBlank { "application/xhtml+xml" },
            title = fallbackTitle,
          )
        )
      }

      // Fallback if spine was empty: pick all HTML/XHTML files in manifest or ZIP
      if (spineItems.isEmpty()) {
        val htmlManifest =
          manifestList.filter {
            it.mediaType.contains("html", ignoreCase = true) ||
              it.href.endsWith(".xhtml", ignoreCase = true) ||
              it.href.endsWith(".html", ignoreCase = true) ||
              it.href.endsWith(".htm", ignoreCase = true)
          }
        htmlManifest.forEachIndexed { idx, item ->
          spineItems.add(
            EpubSpineItem(
              spineIndex = idx,
              href = item.href,
              mediaType = item.mediaType.ifBlank { "application/xhtml+xml" },
              title = item.href.substringAfterLast('/').substringBeforeLast('.'),
            )
          )
        }
      }

      // 5. Extract TOC: try NCX first (classic EPUB 2 & dual EPUB 3), then EPUB 3 nav document
      val ncxId = spineEl?.attr("toc")?.trim().orEmpty()
      val ncxHref =
        manifestById[ncxId]?.href
          ?: manifestList.firstOrNull {
            it.mediaType.contains("ncx", ignoreCase = true) ||
              it.href.endsWith(".ncx", ignoreCase = true)
          }?.href

      val navHref =
        manifestList.firstOrNull {
          it.properties.split(Regex("\\s+")).any { p -> p.equals("nav", ignoreCase = true) }
        }?.href
          ?: manifestList.firstOrNull {
            val low = it.href.lowercase()
            (low.endsWith(".xhtml") || low.endsWith(".html")) &&
              (low.contains("nav") || low.contains("toc"))
          }?.href

      val ncxToc =
        ncxHref?.let { href -> parseNcxTocFromZip(zip, href, opfBaseDir, spineItems) }.orEmpty()
      val navToc =
        if (ncxToc.isEmpty()) {
          navHref?.let { href -> parseNavTocFromZip(zip, href, spineItems) }.orEmpty()
        } else {
          emptyList()
        }
      val tocEntries = if (ncxToc.isNotEmpty()) ncxToc else navToc

      return EpubBookMetadata(
        title = title,
        author = author,
        tocEntries = tocEntries,
        spineItems = spineItems,
        hasToc = tocEntries.isNotEmpty(),
      )
    }
  }

  private fun locateOpfPath(zip: ZipFile): String? {
    val containerEntry = findEntry(zip, "META-INF/container.xml")
    if (containerEntry != null) {
      val containerXml = readEntryText(zip, containerEntry)
      val doc = Jsoup.parse(containerXml, "", Parser.xmlParser())
      val fullPath =
        doc.allElements
          .firstOrNull { it.tagName().substringAfter(':').equals("rootfile", ignoreCase = true) }
          ?.attr("full-path")
          ?.trim()
      if (!fullPath.isNullOrBlank()) return normalizeHref(fullPath)
    }
    return zip.entries().asSequence()
      .firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }
      ?.name
      ?.let { normalizeHref(it) }
  }

  private fun parseNcxTocFromZip(
    zip: ZipFile,
    ncxHref: String,
    opfBaseDir: String,
    spineItems: List<EpubSpineItem>,
  ): List<EpubChapterEntry> {
    val entry = findEntry(zip, ncxHref) ?: return emptyList()
    val ncxBaseDir = ncxHref.substringBeforeLast('/', "")
    val doc = Jsoup.parse(readEntryText(zip, entry), "", Parser.xmlParser())
    val navMap =
      doc.allElements.firstOrNull {
        it.tagName().substringAfter(':').equals("navMap", ignoreCase = true)
      } ?: return emptyList()

    val result = mutableListOf<EpubChapterEntry>()

    fun visitNavPoints(parent: org.jsoup.nodes.Element) {
      for (child in parent.children()) {
        if (!child.tagName().substringAfter(':').equals("navPoint", ignoreCase = true)) continue
        val navLabel =
          child.children().firstOrNull {
            it.tagName().substringAfter(':').equals("navLabel", ignoreCase = true)
          }
        val label =
          navLabel?.allElements
            ?.firstOrNull { it.tagName().substringAfter(':').equals("text", ignoreCase = true) }
            ?.text()
            ?.trim()
            .orEmpty()
        val src =
          child.children()
            .firstOrNull { it.tagName().substringAfter(':').equals("content", ignoreCase = true) }
            ?.attr("src")
            ?.trim()
            .orEmpty()
        if (src.isNotEmpty()) {
          val resolved = resolveRelativeHref(ncxBaseDir, src)
          val (hrefPath, anchor) = splitHrefAndAnchor(resolved, null)
          val normHref = normalizeHref(hrefPath)
          val displayHref =
            if (opfBaseDir.isNotBlank() && normHref.startsWith("$opfBaseDir/")) {
              normHref.removePrefix("$opfBaseDir/")
            } else {
              normHref
            }
          val spineIdx = findMatchingSpineIndex(spineItems, normHref, displayHref)
          result.add(
            EpubChapterEntry(
              order = result.size + 1,
              title = label.ifBlank { "Capítulo ${result.size + 1}" },
              href = displayHref,
              anchor = anchor,
              spineIndex = spineIdx,
            )
          )
        }
        visitNavPoints(child)
      }
    }

    visitNavPoints(navMap)
    return result
  }

  private fun parseNavTocFromZip(
    zip: ZipFile,
    navHref: String,
    spineItems: List<EpubSpineItem>,
  ): List<EpubChapterEntry> {
    val entry = findEntry(zip, navHref) ?: return emptyList()
    val navBaseDir = navHref.substringBeforeLast('/', "")
    val html = readEntryText(zip, entry)
    val doc = Jsoup.parse(html)
    val tocNav =
      doc.select("nav").firstOrNull { nav ->
        nav.attr("epub:type").contains("toc", ignoreCase = true) ||
          nav.attr("type").contains("toc", ignoreCase = true) ||
          nav.id().contains("toc", ignoreCase = true) ||
          nav.className().contains("toc", ignoreCase = true)
      } ?: doc.selectFirst("nav") ?: return emptyList()

    val links = tocNav.select("a[href]")
    if (links.isEmpty()) return emptyList()

    return links.mapIndexedNotNull { index, el ->
      val title = el.text().trim()
      val rawHref = el.attr("href").trim()
      if (title.isEmpty() || rawHref.isEmpty()) return@mapIndexedNotNull null
      val resolved = resolveRelativeHref(navBaseDir, rawHref)
      val (hrefPath, anchor) = splitHrefAndAnchor(resolved, null)
      val normHref = normalizeHref(hrefPath)
      val spineIdx = findMatchingSpineIndex(spineItems, normHref, normHref)
      EpubChapterEntry(
        order = index + 1,
        title = title,
        href = normHref,
        anchor = anchor,
        spineIndex = spineIdx,
      )
    }
  }

  private fun findMatchingSpineIndex(
    spineItems: List<EpubSpineItem>,
    fullHref: String,
    relativeHref: String,
  ): Int {
    if (spineItems.isEmpty()) return 0
    val exact =
      spineItems.indexOfFirst {
        val s = normalizeHref(it.href)
        s.equals(fullHref, ignoreCase = true) || s.equals(relativeHref, ignoreCase = true)
      }
    if (exact >= 0) return exact
    val suffix =
      spineItems.indexOfFirst {
        val s = normalizeHref(it.href)
        s.endsWith("/$relativeHref", ignoreCase = true) ||
          fullHref.endsWith("/$s", ignoreCase = true) ||
          s.endsWith(relativeHref, ignoreCase = true)
      }
    return suffix.coerceAtLeast(0)
  }

  private fun parseWithEpubLib(inputStream: InputStream): EpubBookMetadata {
    val epubBook = EpubReader().readEpub(inputStream)
    val spineItems = extractSpineItems(epubBook)
    val tocFromNcx = flattenToc(epubBook.tableOfContents?.tocReferences.orEmpty(), spineItems)
    val tocEntries =
      if (tocFromNcx.isNotEmpty()) tocFromNcx else extractEpub3NavToc(epubBook, spineItems)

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
      runCatching { navResource.data?.toString(StandardCharsets.UTF_8).orEmpty() }.getOrDefault("")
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
    internal fun findEntry(zip: ZipFile, path: String): ZipEntry? {
      val norm = normalizeHref(path)
      zip.getEntry(norm)?.let { return it }
      zip.getEntry(path)?.let { return it }
      return zip.entries().asSequence().firstOrNull { entry ->
        val entryNorm = normalizeHref(entry.name)
        entryNorm.equals(norm, ignoreCase = true) ||
          entryNorm.endsWith("/$norm", ignoreCase = true) ||
          norm.endsWith("/$entryNorm", ignoreCase = true)
      }
    }

    internal fun readEntryText(zip: ZipFile, entry: ZipEntry): String {
      val bytes = zip.getInputStream(entry).use { it.readBytes() }
      return String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
    }

    fun normalizeHref(raw: String): String {
      val decoded =
        runCatching { URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8.name()) }
          .getOrDefault(raw)
      return decoded
        .replace('\\', '/')
        .substringBefore('#')
        .substringBefore('?')
        .trim()
        .removePrefix("./")
        .removePrefix("/")
    }

    fun splitHrefAndAnchor(rawHref: String, fallbackFragment: String?): Pair<String, String?> {
      val hashIndex = rawHref.indexOf('#')
      val path = if (hashIndex >= 0) rawHref.substring(0, hashIndex) else rawHref
      val anchorFromHref =
        if (hashIndex >= 0 && hashIndex < rawHref.length - 1) rawHref.substring(hashIndex + 1)
        else null
      val anchor =
        anchorFromHref?.takeIf { it.isNotBlank() } ?: fallbackFragment?.takeIf { it.isNotBlank() }
      return path to anchor
    }

    fun resolveRelativeHref(baseDir: String, relative: String): String {
      if (
        relative.startsWith("http://") ||
          relative.startsWith("https://") ||
          relative.startsWith("data:")
      ) {
        return relative
      }
      if (relative.startsWith("#")) return relative
      val (path, anchor) = splitHrefAndAnchor(relative, null)
      val parts = mutableListOf<String>()
      if (baseDir.isNotBlank()) {
        parts.addAll(baseDir.replace('\\', '/').split('/').filter { it.isNotBlank() && it != "." })
      }
      for (segment in path.replace('\\', '/').removePrefix("/").split('/')) {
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
  private val epubBook: EpubLibBook?,
  val metadata: EpubBookMetadata,
) {
  private val fallbackMap: Map<String, ByteArray> by lazy {
    epubBook?.resources?.all.orEmpty().associate { res ->
      EpubParser.normalizeHref(res.href.orEmpty()) to (res.data ?: ByteArray(0))
    }
  }

  fun readSpineHtml(spineIndex: Int): String {
    val item = metadata.spineItems.getOrNull(spineIndex) ?: return ""
    val bytes = readResourceBytes(item.href) ?: return ""
    return String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
  }

  fun readResourceBytes(rawHref: String): ByteArray? {
    val normalized = EpubParser.normalizeHref(rawHref)

    // Lazy direct ZIP lookup first (memory-efficient for image-heavy EPUBs)
    val fromZip =
      runCatching {
        ZipFile(file).use { zip ->
          val entry = EpubParser.findEntry(zip, normalized)
          entry?.let { zip.getInputStream(it).use { stream -> stream.readBytes() } }
        }
      }.getOrNull()
    if (fromZip != null) return fromZip

    if (epubBook == null) return null
    fallbackMap[normalized]?.let { return it }
    return fallbackMap.entries.firstOrNull { (k, _) ->
      k.equals(normalized, ignoreCase = true) ||
        k.endsWith("/$normalized", ignoreCase = true) ||
        normalized.endsWith("/$k", ignoreCase = true)
    }?.value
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
