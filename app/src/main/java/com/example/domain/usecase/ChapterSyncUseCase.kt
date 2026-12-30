package com.example.domain.usecase

import com.example.data.local.Chapter
import com.example.domain.model.EpubChapterEntry
import java.text.Normalizer
import java.util.Locale

/**
 * Handles bidirectional chapter matching between Book chapters and EPUB TOC entries,
 * plus paste/auto-fetch list replacement with state preservation.
 */
class ChapterSyncUseCase {

  fun normalizeTitle(raw: String): String {
    val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
    val withoutAccents = decomposed.replace(DIACRITICS_REGEX, "")
    return withoutAccents
      .lowercase(Locale.ROOT)
      .replace(PUNCTUATION_REGEX, " ")
      .replace(WHITESPACE_REGEX, " ")
      .trim()
  }

  /**
   * Links existing book chapters with EPUB TOC entries using exact normalized match,
   * substring match, and positional fallback when lengths match.
   * When bookChapters is empty and epubToc is non-empty, creates new chapters from the EPUB TOC.
   */
  fun linkChaptersWithEpub(
    bookId: Long,
    existingChapters: List<Chapter>,
    epubToc: List<EpubChapterEntry>,
  ): List<Chapter> {
    if (epubToc.isEmpty()) {
      return existingChapters.sortedBy { it.position }
    }

    val sortedExisting = existingChapters.sortedBy { it.position }
    if (sortedExisting.isEmpty()) {
      return epubToc.sortedBy { it.order }.mapIndexed { index, entry ->
        Chapter(
          bookId = bookId,
          position = index + 1,
          title = entry.title.take(Chapter.MAX_TITLE),
          isDone = false,
          epubHref = entry.href,
          epubAnchor = entry.anchor,
          epubSpineIndex = entry.spineIndex,
        )
      }
    }

    val sortedToc = epubToc.sortedBy { it.order }
    val normalizedToc = sortedToc.map { it to normalizeTitle(it.title) }
    val usedTocIndices = mutableSetOf<Int>()
    val sameLength = sortedExisting.size == sortedToc.size

    return sortedExisting.mapIndexed { index, chapter ->
      val normChapter = normalizeTitle(chapter.title)

      // 1. Exact normalized match
      var matchedIndex =
        normalizedToc.indexOfFirst { (entry, normToc) ->
          val idx = sortedToc.indexOf(entry)
          idx !in usedTocIndices && normChapter.isNotEmpty() && normToc == normChapter
        }

      // 2. Containment (substring) match
      if (matchedIndex == -1 && normChapter.isNotEmpty()) {
        matchedIndex =
          normalizedToc.indexOfFirst { (entry, normToc) ->
            val idx = sortedToc.indexOf(entry)
            idx !in usedTocIndices &&
              normToc.isNotEmpty() &&
              (normToc.contains(normChapter) || normChapter.contains(normToc))
          }
      }

      // 3. Positional fallback if lengths match
      if (matchedIndex == -1 && sameLength && index !in usedTocIndices) {
        matchedIndex = index
      }

      if (matchedIndex != -1) {
        usedTocIndices.add(matchedIndex)
        val matched = sortedToc[matchedIndex]
        chapter.copy(
          position = index + 1,
          epubHref = matched.href,
          epubAnchor = matched.anchor,
          epubSpineIndex = matched.spineIndex,
        )
      } else {
        chapter.copy(
          position = index + 1,
          epubHref = null,
          epubAnchor = null,
          epubSpineIndex = null,
        )
      }
    }
  }

  /**
   * Used when replacing an existing EPUB with a new one:
   * Re-runs linking while preserving done states by normalized title or position if lengths match.
   */
  fun relinkOnEpubReplace(
    bookId: Long,
    previousChapters: List<Chapter>,
    newEpubToc: List<EpubChapterEntry>,
  ): List<Chapter> {
    if (previousChapters.isEmpty()) {
      return linkChaptersWithEpub(bookId, emptyList(), newEpubToc)
    }
    if (newEpubToc.isEmpty()) {
      return previousChapters.sortedBy { it.position }.mapIndexed { i, ch ->
        ch.copy(position = i + 1, epubHref = null, epubAnchor = null, epubSpineIndex = null)
      }
    }
    val linked = linkChaptersWithEpub(bookId, previousChapters, newEpubToc)
    val prevSorted = previousChapters.sortedBy { it.position }
    val prevDoneByNorm =
      prevSorted.filter { it.isDone }.associate { normalizeTitle(it.title) to true }
    val sameLength = prevSorted.size == linked.size
    return linked.mapIndexed { i, ch ->
      val preserved =
        prevDoneByNorm[normalizeTitle(ch.title)] == true ||
          (sameLength && prevSorted[i].isDone) ||
          ch.isDone
      ch.copy(position = i + 1, isDone = preserved)
    }
  }

  /**
   * Replaces chapter list from pasted lines (one per line).
   * Preserves isDone state for chapters whose title matches an existing one EXACTLY.
   */
  fun mergePastedChapters(
    bookId: Long,
    existingChapters: List<Chapter>,
    rawText: String,
  ): List<Chapter> {
    val lines =
      rawText
        .lines()
        .map { it.trim().take(Chapter.MAX_TITLE) }
        .filter { it.isNotEmpty() }

    val existingByExactTitle = existingChapters.groupBy { it.title }
    val consumedIds = mutableSetOf<Long>()

    return lines.mapIndexed { index, title ->
      val previous = existingByExactTitle[title]?.firstOrNull { it.id !in consumedIds }
      if (previous != null) consumedIds.add(previous.id)
      Chapter(
        bookId = bookId,
        position = index + 1,
        title = title,
        isDone = previous?.isDone ?: false,
        epubHref = previous?.epubHref,
        epubAnchor = previous?.epubAnchor,
        epubSpineIndex = previous?.epubSpineIndex,
      )
    }
  }

  /**
   * Merges auto-fetched chapters from Open Library or web search:
   * - If fetched list is empty, returns null (meaning no change should be applied).
   * - If same length, preserves isDone by position; if titles match (normalized), preserves by title.
   */
  fun mergeFetchedChapters(
    bookId: Long,
    existingChapters: List<Chapter>,
    fetchedTitles: List<String>,
  ): List<Chapter>? {
    val cleanTitles = fetchedTitles.map { it.trim().take(Chapter.MAX_TITLE) }.filter { it.isNotEmpty() }
    if (cleanTitles.isEmpty()) return null

    val sortedExisting = existingChapters.sortedBy { it.position }
    val sameLength = sortedExisting.size == cleanTitles.size
    val doneByNormTitle = sortedExisting.associate { normalizeTitle(it.title) to it.isDone }

    return cleanTitles.mapIndexed { index, title ->
      val norm = normalizeTitle(title)
      val preservedDone =
        when {
          doneByNormTitle[norm] == true -> true
          sameLength -> sortedExisting[index].isDone
          else -> false
        }
      val existingMatch =
        sortedExisting.firstOrNull { normalizeTitle(it.title) == norm }
          ?: if (sameLength) sortedExisting[index] else null
      Chapter(
        bookId = bookId,
        position = index + 1,
        title = title,
        isDone = preservedDone,
        epubHref = existingMatch?.epubHref,
        epubAnchor = existingMatch?.epubAnchor,
        epubSpineIndex = existingMatch?.epubSpineIndex,
      )
    }
  }

  /**
   * Removes a chapter and renumbers the remaining ones starting at 1.
   */
  fun removeAndRenumber(existingChapters: List<Chapter>, chapterId: Long): List<Chapter> =
    existingChapters
      .filterNot { it.id == chapterId }
      .sortedBy { it.position }
      .mapIndexed { index, chapter -> chapter.copy(position = index + 1) }

  companion object {
    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val PUNCTUATION_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
    private val WHITESPACE_REGEX = Regex("\\s+")
  }
}
