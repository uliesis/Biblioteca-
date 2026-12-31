package com.example.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.epub.ParsedEpub
import com.example.data.local.Book
import com.example.data.local.Chapter
import com.example.data.repository.LibraryRepository
import com.example.domain.model.BookProgress
import com.example.domain.model.BookSearchResult
import com.example.domain.model.BookmarkSide
import com.example.domain.model.EpubChapterEntry
import com.example.domain.model.EpubSpineItem
import com.example.domain.model.HighlightColor
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderHighlight
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderPosition
import com.example.domain.model.ReaderSettings
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.jsoup.Jsoup

sealed interface ReaderError {
  data object None : ReaderError
  data object NoEpubLinked : ReaderError
  data object FileMissing : ReaderError
  data object ParseFailed : ReaderError
}

data class EpubReaderUiState(
  val isLoading: Boolean = true,
  val error: ReaderError = ReaderError.None,
  val book: Book? = null,
  val bookChapters: List<Chapter> = emptyList(),
  val progress: BookProgress = BookProgress(0, 0, 0, null, false),
  val tocEntries: List<EpubChapterEntry> = emptyList(),
  val spineItems: List<EpubSpineItem> = emptyList(),
  val spineCharWeights: List<Int> = emptyList(),
  val currentSpineIndex: Int = 0,
  val currentAnchor: String? = null,
  val currentScrollY: Int = 0,
  val currentPageIndex: Int = 0,
  val totalPagesInChapter: Int = 1,
  val pagePreviews: List<String> = emptyList(),
  val currentHtml: String = "",
  val currentHref: String = "",
  val settings: ReaderSettings = ReaderSettings(),
  val isLandscape: Boolean = false,
  val topSafeInsetDp: Int = 32,
  val bottomSafeInsetDp: Int = 16,
  val eInkMode: Boolean = false,
  val bookmarks: List<ReaderBookmark> = emptyList(),
  val highlights: List<ReaderHighlight> = emptyList(),
  val searchResults: List<BookSearchResult> = emptyList(),
  val isSearchingBook: Boolean = false,
  val renderGeneration: Int = 0,
) {
  val isTwoPageSpreadActive: Boolean
    get() =
      settings.navigationMode == ReaderNavigationMode.PAGED &&
        settings.twoPageLandscape &&
        isLandscape

  val hasRightSpreadPage: Boolean
    get() = isTwoPageSpreadActive && (currentPageIndex + 1 < totalPagesInChapter)

  val currentChapterTitle: String
    get() {
      val fromToc = tocEntries.firstOrNull { it.spineIndex == currentSpineIndex }?.title
      val fromBook = bookChapters.firstOrNull { it.epubSpineIndex == currentSpineIndex }?.title
      return fromToc ?: fromBook ?: spineItems.getOrNull(currentSpineIndex)?.title.orEmpty()
    }

  val isCurrentLinkedChapterDone: Boolean
    get() {
      val linked = bookChapters.filter { it.epubSpineIndex == currentSpineIndex }
      return linked.isNotEmpty() && linked.all { it.isDone }
    }

  /** Fraction [0f..1f] across the entire EPUB based on chapter character weights & page index. */
  val bookReadingFraction: Float
    get() {
      if (spineItems.isEmpty()) return (progress.percent / 100f).coerceIn(0f, 1f)
      val chapterFrac =
        if (settings.navigationMode == ReaderNavigationMode.PAGED && totalPagesInChapter > 0) {
          val pageAdvance = if (isTwoPageSpreadActive) 2 else 1
          ((currentPageIndex + pageAdvance).coerceAtMost(totalPagesInChapter).toFloat() /
            totalPagesInChapter.toFloat())
            .coerceIn(0f, 1f)
        } else {
          0.5f
        }
      if (spineCharWeights.size == spineItems.size && spineCharWeights.sum() > 0) {
        val totalChars = spineCharWeights.sum().toFloat()
        val beforeChars = spineCharWeights.take(currentSpineIndex).sum().toFloat()
        val curChars = spineCharWeights.getOrElse(currentSpineIndex) { 1 }.toFloat()
        return ((beforeChars + curChars * chapterFrac) / totalChars).coerceIn(0f, 1f)
      }
      return (((currentSpineIndex.toFloat() + chapterFrac) / spineItems.size.toFloat())).coerceIn(0f, 1f)
    }

  val displayProgressPercent: Int
    get() = (bookReadingFraction * 100f).roundToInt().coerceIn(0, 100)

  /** Global book percentage corresponding to a specific page index inside the current chapter. */
  fun bookPercentForChapterPage(pageIndex: Int): Int {
    if (spineItems.isEmpty()) return displayProgressPercent
    val totalInCh = totalPagesInChapter.coerceAtLeast(1)
    val pageAdvance = if (isTwoPageSpreadActive) 2 else 1
    val chapterFrac =
      ((pageIndex + pageAdvance).coerceAtMost(totalInCh).toFloat() / totalInCh.toFloat())
        .coerceIn(0f, 1f)
    val bookFrac =
      if (spineCharWeights.size == spineItems.size && spineCharWeights.sum() > 0) {
        val totalChars = spineCharWeights.sum().toFloat()
        val beforeChars = spineCharWeights.take(currentSpineIndex).sum().toFloat()
        val curChars = spineCharWeights.getOrElse(currentSpineIndex) { 1 }.toFloat()
        ((beforeChars + curChars * chapterFrac) / totalChars).coerceIn(0f, 1f)
      } else {
        ((currentSpineIndex.toFloat() + chapterFrac) / spineItems.size.toFloat()).coerceIn(0f, 1f)
      }
    return (bookFrac * 100f).roundToInt().coerceIn(0, 100)
  }

  val estimatedTotalBookPages: Int
    get() {
      val declared = book?.pages ?: 0
      if (declared > 0) return declared
      val totalChars = spineCharWeights.sum()
      if (totalChars > 0) {
        return (totalChars / CHARS_PER_STANDARD_PAGE).coerceAtLeast(spineItems.size.coerceAtLeast(1))
      }
      return (spineItems.size * 12).coerceAtLeast(totalPagesInChapter)
    }

  val estimatedBookPage: Int
    get() {
      val total = estimatedTotalBookPages.coerceAtLeast(1)
      return (bookReadingFraction * total).roundToInt().coerceIn(1, total)
    }

  /** Whether the single-page view currently matches a saved bookmark. */
  val isSingleBookmarkActive: Boolean
    get() = findMatchingBookmark(BookmarkSide.SINGLE) != null

  /** Whether the left page of the two-page landscape spread has a saved bookmark. */
  val isLeftBookmarkActive: Boolean
    get() = isTwoPageSpreadActive && findMatchingBookmark(BookmarkSide.LEFT) != null

  /** Whether the right page of the two-page landscape spread has a saved bookmark. */
  val isRightBookmarkActive: Boolean
    get() = hasRightSpreadPage && findMatchingBookmark(BookmarkSide.RIGHT) != null

  fun findMatchingBookmark(side: BookmarkSide): ReaderBookmark? {
    val isPaged = settings.navigationMode == ReaderNavigationMode.PAGED
    val targetPage =
      when (side) {
        BookmarkSide.RIGHT -> currentPageIndex + 1
        BookmarkSide.LEFT, BookmarkSide.SINGLE -> currentPageIndex
      }
    return bookmarks.firstOrNull { bm ->
      if (bm.spineIndex != currentSpineIndex) return@firstOrNull false
      if (isPaged) {
        bm.pageIndex == targetPage
      } else {
        abs(bm.scrollOffsetY - currentScrollY) <= SCROLL_BOOKMARK_TOLERANCE_PX
      }
    }
  }

  companion object {
    const val SCROLL_BOOKMARK_TOLERANCE_PX = 160
    private const val CHARS_PER_STANDARD_PAGE = 1450
  }
}

class EpubReaderViewModel(
  private val repository: LibraryRepository,
  private val bookId: Long,
  private val initialSpineIndex: Int?,
  private val initialAnchor: String?,
) : ViewModel() {

  private val _uiState = MutableStateFlow(EpubReaderUiState())
  val uiState: StateFlow<EpubReaderUiState> = _uiState.asStateFlow()

  private var parsedEpub: ParsedEpub? = null
  private var lastSavedPosition: ReaderPosition? = null
  private var lastPersistedSettings: ReaderSettings? = null
  private var pendingSearchQuote: String? = null
  private var pendingEntryTurn: CrossChapterEntryTurn? = null
  private var searchJob: Job? = null

  private var footerSingular: String = "Queda 1 página en el capítulo"
  private var footerPlural: String = "Quedan %1\$d páginas en el capítulo"
  private var footerLast: String = "Última página del capítulo"

  init {
    observeBookAndSettings()
    loadEpub()
  }

  fun setFooterLabels(singular: String, plural: String, lastPage: String) {
    val changed =
      footerSingular != singular || footerPlural != plural || footerLast != lastPage
    footerSingular = singular
    footerPlural = plural
    footerLast = lastPage
    if (changed && parsedEpub != null) {
      renderCurrentChapter(preserveOffset = true)
    }
  }

  private fun observeBookAndSettings() {
    viewModelScope.launch {
      repository.observeBookWithProgress(bookId).collect { bwp ->
        if (bwp != null) {
          _uiState.update {
            it.copy(book = bwp.book, bookChapters = bwp.chapters, progress = bwp.progress)
          }
        }
      }
    }
    viewModelScope.launch {
      repository.observeBookReaderSettings(bookId).collect { settings ->
        val prevPersisted = lastPersistedSettings
        lastPersistedSettings = settings
        if (prevPersisted == settings && _uiState.value.settings == settings) return@collect
        val prev = _uiState.value.settings
        val needsHtmlRerender =
          prev.copy(brightness = settings.brightness) != settings
        _uiState.update { it.copy(settings = settings) }
        if (needsHtmlRerender && parsedEpub != null) {
          renderCurrentChapter(preserveOffset = true)
        }
      }
    }
    viewModelScope.launch {
      repository.observeBookBookmarks(bookId).collect { bookmarks ->
        _uiState.update { it.copy(bookmarks = bookmarks) }
      }
    }
    viewModelScope.launch {
      repository.observeBookHighlights(bookId).collect { highlights ->
        _uiState.update { it.copy(highlights = highlights) }
      }
    }
  }

  private fun loadEpub() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, error = ReaderError.None) }
      try {
        val persistedSettings = repository.observeBookReaderSettings(bookId).first()
        lastPersistedSettings = persistedSettings
        val snapshot = repository.observeBookWithProgress(bookId).first { it != null }
        val loadedBook = snapshot!!.book
        _uiState.update {
          it.copy(
            settings = persistedSettings,
            book = loadedBook,
            bookChapters = snapshot.chapters,
            progress = snapshot.progress,
          )
        }
        finishLoad(loadedBook)
      } catch (_: Exception) {
        _uiState.update { it.copy(isLoading = false, error = ReaderError.ParseFailed) }
      }
    }
  }

  private suspend fun finishLoad(book: Book) {
    if (book.epubLocalPath.isNullOrBlank()) {
      _uiState.update { it.copy(isLoading = false, error = ReaderError.NoEpubLinked) }
      return
    }
    val parsed =
      runCatching { repository.openParsedEpub(book) }.getOrNull()
        ?: run {
          _uiState.update { it.copy(isLoading = false, error = ReaderError.FileMissing) }
          return
        }
    parsedEpub = parsed
    val spineItems = parsed.metadata.spineItems
    if (spineItems.isEmpty()) {
      _uiState.update { it.copy(isLoading = false, error = ReaderError.ParseFailed) }
      return
    }

    val savedPos = ReaderPosition.parse(book.lastReadPosition)
    val startSpine =
      when {
        initialSpineIndex != null -> initialSpineIndex.coerceIn(0, spineItems.lastIndex)
        savedPos != null -> savedPos.spineIndex.coerceIn(0, spineItems.lastIndex)
        else -> 0
      }
    val startAnchor =
      if (initialSpineIndex != null) initialAnchor else savedPos?.anchor
    val startScrollY = if (initialSpineIndex != null) 0 else savedPos?.scrollOffsetY ?: 0
    val startPage = if (initialSpineIndex != null) 0 else savedPos?.pageIndex ?: 0

    _uiState.update {
      it.copy(
        isLoading = false,
        error = ReaderError.None,
        tocEntries = parsed.metadata.tocEntries,
        spineItems = spineItems,
        currentSpineIndex = startSpine,
        currentAnchor = startAnchor,
        currentScrollY = startScrollY,
        currentPageIndex = startPage,
      )
    }
    renderCurrentChapter(preserveOffset = true)
    persistPosition(startSpine, startScrollY, startPage, startAnchor)
    computeBookSpineWeights(parsed)
  }

  private fun computeBookSpineWeights(parsed: ParsedEpub) {
    viewModelScope.launch(Dispatchers.Default) {
      val weights =
        parsed.metadata.spineItems.indices.map { idx ->
          val html = parsed.readSpineHtml(idx)
          Jsoup.parse(html).body().text().length.coerceAtLeast(100)
        }
      _uiState.update { it.copy(spineCharWeights = weights) }
    }
  }

  fun setLandscape(isLandscape: Boolean) {
    val prev = _uiState.value
    if (prev.isLandscape == isLandscape) return
    val prevSpread = prev.isTwoPageSpreadActive
    _uiState.update { it.copy(isLandscape = isLandscape) }
    val nextSpread = _uiState.value.isTwoPageSpreadActive
    if (prevSpread != nextSpread && parsedEpub != null) {
      renderCurrentChapter(preserveOffset = true)
    }
  }

  fun setSafeInsets(topDp: Int, bottomDp: Int) {
    val clampedTop = topDp.coerceIn(0, 96)
    val clampedBottom = bottomDp.coerceIn(0, 72)
    val prev = _uiState.value
    if (abs(prev.topSafeInsetDp - clampedTop) < 2 && abs(prev.bottomSafeInsetDp - clampedBottom) < 2) {
      return
    }
    _uiState.update { it.copy(topSafeInsetDp = clampedTop, bottomSafeInsetDp = clampedBottom) }
    if (parsedEpub != null) {
      renderCurrentChapter(preserveOffset = true)
    }
  }

  fun setEInkMode(enabled: Boolean) {
    if (_uiState.value.eInkMode == enabled) return
    _uiState.update { it.copy(eInkMode = enabled) }
    if (parsedEpub != null) {
      renderCurrentChapter(preserveOffset = true)
    }
  }

  fun readResourceBytes(path: String): ByteArray? = parsedEpub?.readResourceBytes(path)

  fun getEpubImageDiagnosticsSummary(): String {
    val state = _uiState.value
    val epub = parsedEpub
    val sb = StringBuilder()
    sb.appendLine("Book: ${state.book?.title.orEmpty()}")
    sb.appendLine("Spine: ${state.currentSpineIndex}/${state.spineItems.size}")
    sb.appendLine("Href: ${state.currentHref}")
    sb.appendLine("Pages: ${state.currentPageIndex + 1}/${state.totalPagesInChapter}")
    sb.appendLine("Font: ${state.settings.fontFamily.key}")
    if (epub == null) {
      sb.appendLine("EPUB handle: null")
    } else {
      val (total, sample) = epub.listImageEntryNames(20)
      sb.appendLine("EPUB image entries: $total")
      sample.forEach { sb.appendLine("  - $it") }
    }
    return sb.toString().trimEnd()
  }

  override fun onCleared() {
    parsedEpub?.close()
    parsedEpub = null
    super.onCleared()
  }

  fun navigateToSpine(spineIndex: Int, anchor: String? = null) {
    val parsed = parsedEpub ?: return
    val clamped = spineIndex.coerceIn(0, parsed.metadata.spineItems.lastIndex)
    pendingSearchQuote = null
    pendingEntryTurn = null
    _uiState.update {
      it.copy(
        currentSpineIndex = clamped,
        currentAnchor = anchor,
        currentScrollY = 0,
        currentPageIndex = 0,
        pagePreviews = emptyList(),
      )
    }
    renderCurrentChapter(preserveOffset = false)
    persistPosition(clamped, 0, 0, anchor)
  }

  fun jumpToBookmark(bookmark: ReaderBookmark, onSameChapterJump: (pageIndex: Int, scrollY: Int) -> Unit) {
    val parsed = parsedEpub ?: return
    val state = _uiState.value
    val targetSpine = bookmark.spineIndex.coerceIn(0, parsed.metadata.spineItems.lastIndex)
    val targetPage =
      if (state.isTwoPageSpreadActive && bookmark.pageIndex % 2 != 0) {
        (bookmark.pageIndex - 1).coerceAtLeast(0)
      } else {
        bookmark.pageIndex.coerceAtLeast(0)
      }

    if (targetSpine == state.currentSpineIndex) {
      _uiState.update {
        it.copy(
          currentPageIndex = targetPage,
          currentScrollY = bookmark.scrollOffsetY,
          currentAnchor = null,
        )
      }
      persistPosition(targetSpine, bookmark.scrollOffsetY, targetPage, null)
      onSameChapterJump(targetPage, bookmark.scrollOffsetY)
    } else {
      pendingSearchQuote = null
      _uiState.update {
        it.copy(
          currentSpineIndex = targetSpine,
          currentAnchor = null,
          currentScrollY = bookmark.scrollOffsetY,
          currentPageIndex = targetPage,
          pagePreviews = emptyList(),
        )
      }
      renderCurrentChapter(preserveOffset = true)
      persistPosition(targetSpine, bookmark.scrollOffsetY, targetPage, null)
    }
  }

  fun jumpToQuoteInSpine(
    spineIndex: Int,
    quote: String,
    onSameChapterFind: (quote: String) -> Unit,
  ) {
    val parsed = parsedEpub ?: return
    val clamped = spineIndex.coerceIn(0, parsed.metadata.spineItems.lastIndex)
    if (clamped == _uiState.value.currentSpineIndex) {
      onSameChapterFind(quote)
    } else {
      pendingSearchQuote = quote
      _uiState.update {
        it.copy(
          currentSpineIndex = clamped,
          currentAnchor = null,
          currentScrollY = 0,
          currentPageIndex = 0,
          pagePreviews = emptyList(),
        )
      }
      renderCurrentChapter(preserveOffset = false)
      persistPosition(clamped, 0, 0, null)
    }
  }

  fun saveHighlight(
    quote: String,
    color: HighlightColor,
    note: String = "",
    existingId: String? = null,
  ): ReaderHighlight {
    val state = _uiState.value
    val cleanQuote = quote.replace(Regex("\\s+"), " ").trim()
    val existing =
      existingId?.let { id -> state.highlights.firstOrNull { it.id == id } }
        ?: state.highlights.firstOrNull {
          it.spineIndex == state.currentSpineIndex &&
            it.quote.equals(cleanQuote, ignoreCase = true)
        }
    val item =
      if (existing != null) {
        existing.copy(
          color = color,
          note = note.trim(),
          chapterTitle = existing.chapterTitle.ifBlank { state.currentChapterTitle },
        )
      } else {
        ReaderHighlight(
          id = UUID.randomUUID().toString(),
          spineIndex = state.currentSpineIndex,
          chapterTitle = state.currentChapterTitle,
          quote = cleanQuote,
          note = note.trim(),
          color = color,
          createdAtMillis = System.currentTimeMillis(),
        )
      }
    val updated =
      (state.highlights.filterNot { it.id == item.id } + item)
        .sortedWith(compareBy<ReaderHighlight> { it.spineIndex }.thenBy { it.createdAtMillis })
    _uiState.update { it.copy(highlights = updated) }
    viewModelScope.launch { repository.saveBookHighlights(bookId, updated) }
    return item
  }

  fun deleteHighlight(highlightId: String) {
    val updated = _uiState.value.highlights.filterNot { it.id == highlightId }
    _uiState.update { it.copy(highlights = updated) }
    viewModelScope.launch { repository.saveBookHighlights(bookId, updated) }
  }

  fun findHighlightById(id: String): ReaderHighlight? =
    _uiState.value.highlights.firstOrNull { it.id == id }

  fun searchInBook(rawQuery: String) {
    val parsed = parsedEpub ?: return
    val query = rawQuery.trim()
    searchJob?.cancel()
    if (query.length < 2) {
      _uiState.update { it.copy(searchResults = emptyList(), isSearchingBook = false) }
      return
    }
    searchJob =
      viewModelScope.launch {
        _uiState.update { it.copy(isSearchingBook = true) }
        val results =
          withContext(Dispatchers.Default) {
            val state = _uiState.value
            val found = mutableListOf<BookSearchResult>()
            val lowerQuery = query.lowercase()
            for (spine in parsed.metadata.spineItems) {
              if (found.size >= 80) break
              val plain =
                Jsoup.parse(parsed.readSpineHtml(spine.spineIndex))
                  .body()
                  .text()
                  .replace(Regex("\\s+"), " ")
              if (plain.isBlank()) continue
              val lowerPlain = plain.lowercase()
              val chTitle =
                state.tocEntries.firstOrNull { it.spineIndex == spine.spineIndex }?.title
                  ?: spine.title
              var startIdx = 0
              var perChapterHits = 0
              while (perChapterHits < 8 && found.size < 80) {
                val hit = lowerPlain.indexOf(lowerQuery, startIdx)
                if (hit < 0) break
                val snippetStart = (hit - 48).coerceAtLeast(0)
                val snippetEnd = (hit + query.length + 72).coerceAtMost(plain.length)
                val prefix = if (snippetStart > 0) "…" else ""
                val suffix = if (snippetEnd < plain.length) "…" else ""
                val snippet = prefix + plain.substring(snippetStart, snippetEnd).trim() + suffix
                found.add(
                  BookSearchResult(
                    spineIndex = spine.spineIndex,
                    chapterTitle = chTitle,
                    snippet = snippet,
                    query = query,
                  )
                )
                startIdx = hit + query.length
                perChapterHits++
              }
            }
            found
          }
        _uiState.update { it.copy(searchResults = results, isSearchingBook = false) }
      }
  }

  fun clearSearchResults() {
    searchJob?.cancel()
    _uiState.update { it.copy(searchResults = emptyList(), isSearchingBook = false) }
  }

  fun onPagePreviewsReady(jsonArrayStr: String) {
    val parsedList =
      runCatching {
        val arr = JSONArray(jsonArrayStr)
        List(arr.length()) { i -> arr.optString(i, "") }
      }.getOrDefault(emptyList())
    _uiState.update { it.copy(pagePreviews = parsedList) }
  }

  fun toggleBookmark(side: BookmarkSide, onResult: (added: Boolean) -> Unit) {
    val state = _uiState.value
    if (side == BookmarkSide.RIGHT && !state.hasRightSpreadPage) return

    val existing = state.findMatchingBookmark(side)
    val updated =
      if (existing != null) {
        state.bookmarks.filterNot { it.id == existing.id }
      } else {
        val isPaged = state.settings.navigationMode == ReaderNavigationMode.PAGED
        val pageIdx =
          if (!isPaged) 0
          else if (side == BookmarkSide.RIGHT) state.currentPageIndex + 1
          else state.currentPageIndex
        val newBookmark =
          ReaderBookmark(
            id = UUID.randomUUID().toString(),
            spineIndex = state.currentSpineIndex,
            pageIndex = pageIdx,
            scrollOffsetY = if (isPaged) 0 else state.currentScrollY,
            side = if (state.isTwoPageSpreadActive) side else BookmarkSide.SINGLE,
            chapterTitle = state.currentChapterTitle,
            createdAtMillis = System.currentTimeMillis(),
          )
        (state.bookmarks + newBookmark).sortedWith(
          compareBy<ReaderBookmark> { it.spineIndex }
            .thenBy { it.pageIndex }
            .thenBy { it.scrollOffsetY }
        )
      }

    _uiState.update { it.copy(bookmarks = updated) }
    viewModelScope.launch { repository.saveBookBookmarks(bookId, updated) }
    onResult(existing == null)
  }

  fun deleteBookmark(bookmarkId: String) {
    val updated = _uiState.value.bookmarks.filterNot { it.id == bookmarkId }
    _uiState.update { it.copy(bookmarks = updated) }
    viewModelScope.launch { repository.saveBookBookmarks(bookId, updated) }
  }

  fun navigateByHref(rawHref: String): Boolean {
    val parsed = parsedEpub ?: return false
    val hashIdx = rawHref.indexOf('#')
    val pathPart = if (hashIdx >= 0) rawHref.substring(0, hashIdx) else rawHref
    val anchorPart =
      if (hashIdx >= 0 && hashIdx < rawHref.length - 1) rawHref.substring(hashIdx + 1) else null

    if (pathPart.isBlank() && anchorPart != null) {
      _uiState.update { it.copy(currentAnchor = anchorPart) }
      persistPosition(_uiState.value.currentSpineIndex, 0, 0, anchorPart)
      return true
    }

    val targetSpine = parsed.findSpineIndexByHref(pathPart) ?: return false
    navigateToSpine(targetSpine, anchorPart)
    return true
  }

  fun goPreviousChapter(
    openAtLastPage: Boolean = true,
    entryTurn: CrossChapterEntryTurn? = null,
  ) {
    val state = _uiState.value
    val idx = state.currentSpineIndex
    if (idx <= 0) return
    val targetSpine = idx - 1
    val isPaged = state.settings.navigationMode == ReaderNavigationMode.PAGED
    val startPage = if (openAtLastPage && isPaged) -1 else 0
    pendingSearchQuote = null
    pendingEntryTurn =
      if (openAtLastPage && isPaged && !state.eInkMode) entryTurn else null
    _uiState.update {
      it.copy(
        currentSpineIndex = targetSpine,
        currentAnchor = null,
        currentScrollY = 0,
        currentPageIndex = startPage,
        pagePreviews = emptyList(),
      )
    }
    renderCurrentChapter(preserveOffset = startPage < 0)
    persistPosition(targetSpine, 0, startPage.coerceAtLeast(0), null)
  }

  fun goNextChapter(entryTurn: CrossChapterEntryTurn? = null) {
    val state = _uiState.value
    if (state.currentSpineIndex >= state.spineItems.lastIndex) return
    val targetSpine = state.currentSpineIndex + 1
    val isPaged = state.settings.navigationMode == ReaderNavigationMode.PAGED
    pendingSearchQuote = null
    pendingEntryTurn =
      if (isPaged && !state.eInkMode) entryTurn else null
    _uiState.update {
      it.copy(
        currentSpineIndex = targetSpine,
        currentAnchor = null,
        currentScrollY = 0,
        currentPageIndex = 0,
        pagePreviews = emptyList(),
      )
    }
    renderCurrentChapter(preserveOffset = false)
    persistPosition(targetSpine, 0, 0, null)
  }

  fun onPositionChanged(scrollY: Int, pageIndex: Int, totalPages: Int) {
    _uiState.update {
      it.copy(
        currentScrollY = scrollY,
        currentPageIndex = pageIndex,
        totalPagesInChapter = totalPages.coerceAtLeast(1),
      )
    }
    persistPosition(
      spineIndex = _uiState.value.currentSpineIndex,
      scrollY = scrollY,
      pageIndex = pageIndex,
      anchor = _uiState.value.currentAnchor,
    )
  }

  fun onChapterEndReached(onAutoMarkedDone: (String) -> Unit) {
    val spineIdx = _uiState.value.currentSpineIndex
    viewModelScope.launch {
      val updated = repository.markChapterDoneBySpineIndex(bookId, spineIdx)
      if (updated.isNotEmpty()) {
        onAutoMarkedDone(updated.first().title)
      }
    }
  }

  fun toggleCurrentChapterDone() {
    val state = _uiState.value
    val linked = state.bookChapters.filter { it.epubSpineIndex == state.currentSpineIndex }
    if (linked.isEmpty()) return
    val newDone = !linked.all { it.isDone }
    viewModelScope.launch {
      linked.forEach { ch -> repository.setChapterDone(bookId, ch.id, newDone) }
    }
  }

  fun updateSettingsPreview(settings: ReaderSettings) {
    val prev = _uiState.value.settings
    val onlyBrightnessChanged =
      prev.copy(brightness = settings.brightness) == settings
    _uiState.update { it.copy(settings = settings) }
    if (!onlyBrightnessChanged && parsedEpub != null) {
      renderCurrentChapter(preserveOffset = true)
    }
  }

  fun saveSettingsForBook(settings: ReaderSettings, onSaved: () -> Unit) {
    viewModelScope.launch {
      repository.preferencesStore.saveBookReaderSettings(bookId, settings)
      onSaved()
    }
  }

  fun saveSettingsGlobally(settings: ReaderSettings, onSaved: () -> Unit) {
    viewModelScope.launch {
      repository.preferencesStore.saveGlobalReaderSettings(settings, clearBookOverrides = true)
      lastPersistedSettings = settings
      _uiState.update { it.copy(settings = settings) }
      onSaved()
    }
  }

  private fun renderCurrentChapter(preserveOffset: Boolean) {
    val parsed = parsedEpub ?: return
    val state = _uiState.value
    val item = parsed.metadata.spineItems.getOrNull(state.currentSpineIndex) ?: return
    val rawHtml = parsed.readSpineHtml(state.currentSpineIndex)
    val chapterHighlights = state.highlights.filter { it.spineIndex == state.currentSpineIndex }
    val searchQuote = pendingSearchQuote
    pendingSearchQuote = null
    val entryTurn = pendingEntryTurn
    pendingEntryTurn = null
    val isPagedMode = state.settings.navigationMode == ReaderNavigationMode.PAGED
    val prevItem =
      if (isPagedMode && state.currentSpineIndex > 0) {
        parsed.metadata.spineItems.getOrNull(state.currentSpineIndex - 1)
      } else null
    val nextItem =
      if (isPagedMode && state.currentSpineIndex < state.spineItems.lastIndex) {
        parsed.metadata.spineItems.getOrNull(state.currentSpineIndex + 1)
      } else null
    val rendered =
      parsed.withResourceSession { resourceLookup ->
        val prevPreviewHtml =
          if (prevItem != null) {
            runCatching {
              EpubHtmlRenderer.extractChapterPreviewHtml(
                rawXhtml = parsed.readSpineHtml(state.currentSpineIndex - 1),
                chapterHref = prevItem.href,
                fromEnd = true,
                resourceResolver = resourceLookup,
              )
            }.getOrDefault("")
          } else ""
        val nextPreviewHtml =
          if (nextItem != null) {
            runCatching {
              EpubHtmlRenderer.extractChapterPreviewHtml(
                rawXhtml = parsed.readSpineHtml(state.currentSpineIndex + 1),
                chapterHref = nextItem.href,
                fromEnd = false,
                resourceResolver = resourceLookup,
              )
            }.getOrDefault("")
          } else ""
        EpubHtmlRenderer.renderChapterHtml(
          rawXhtml = rawHtml,
          settings = state.settings,
          initialAnchor = state.currentAnchor,
          initialScrollY = if (preserveOffset) state.currentScrollY else 0,
          initialPageIndex = if (preserveOffset) state.currentPageIndex else 0,
          isTwoPageSpread = state.isTwoPageSpreadActive,
          eInkMode = state.eInkMode,
          highlights = chapterHighlights,
          bookProgressPercent = state.displayProgressPercent,
          footerPagesLeftSingular = footerSingular,
          footerPagesLeftPlural = footerPlural,
          footerLastPageLabel = footerLast,
          initialSearchQuote = searchQuote,
          topSafeInsetDp = state.topSafeInsetDp,
          bottomSafeInsetDp = state.bottomSafeInsetDp,
          chapterHref = item.href,
          resourceResolver = resourceLookup,
          hasPrevChapter = state.currentSpineIndex > 0,
          hasNextChapter = state.currentSpineIndex < state.spineItems.lastIndex,
          entryTurn = entryTurn,
          prevChapterPreviewHtml = prevPreviewHtml,
          nextChapterPreviewHtml = nextPreviewHtml,
        )
      }
    _uiState.update {
      it.copy(
        currentHref = item.href,
        currentHtml = rendered,
        renderGeneration = it.renderGeneration + 1,
      )
    }
  }

  private fun persistPosition(spineIndex: Int, scrollY: Int, pageIndex: Int, anchor: String?) {
    val pos = ReaderPosition(spineIndex, scrollY, pageIndex, anchor)
    if (pos == lastSavedPosition) return
    lastSavedPosition = pos
    viewModelScope.launch { repository.saveReaderPosition(bookId, pos) }
  }

  class Factory(
    private val repository: LibraryRepository,
    private val bookId: Long,
    private val initialSpineIndex: Int?,
    private val initialAnchor: String?,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      EpubReaderViewModel(repository, bookId, initialSpineIndex, initialAnchor) as T
  }
}
