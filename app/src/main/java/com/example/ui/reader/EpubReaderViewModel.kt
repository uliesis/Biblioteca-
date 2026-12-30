package com.example.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.epub.ParsedEpub
import com.example.data.local.Book
import com.example.data.local.Chapter
import com.example.data.repository.LibraryRepository
import com.example.domain.model.BookProgress
import com.example.domain.model.BookmarkSide
import com.example.domain.model.EpubChapterEntry
import com.example.domain.model.EpubSpineItem
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderPosition
import com.example.domain.model.ReaderSettings
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
  val currentSpineIndex: Int = 0,
  val currentAnchor: String? = null,
  val currentScrollY: Int = 0,
  val currentPageIndex: Int = 0,
  val totalPagesInChapter: Int = 1,
  val currentHtml: String = "",
  val currentHref: String = "",
  val settings: ReaderSettings = ReaderSettings(),
  val isLandscape: Boolean = false,
  val eInkMode: Boolean = false,
  val bookmarks: List<ReaderBookmark> = emptyList(),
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

  val displayProgressPercent: Int
    get() =
      if (progress.usesChapters) {
        progress.percent
      } else if (spineItems.isNotEmpty()) {
        (((currentSpineIndex + 1).toFloat() / spineItems.size.toFloat()) * 100f).toInt().coerceIn(0, 100)
      } else {
        progress.percent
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

  init {
    observeBookAndSettings()
    loadEpub()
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
        val changed = _uiState.value.settings != settings
        _uiState.update { it.copy(settings = settings) }
        if (changed && parsedEpub != null) {
          renderCurrentChapter(preserveOffset = true)
        }
      }
    }
    viewModelScope.launch {
      repository.observeBookBookmarks(bookId).collect { bookmarks ->
        _uiState.update { it.copy(bookmarks = bookmarks) }
      }
    }
  }

  private fun loadEpub() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, error = ReaderError.None) }
      try {
        val snapshot = repository.observeBookWithProgress(bookId).first { it != null }
        val loadedBook = snapshot!!.book
        _uiState.update {
          it.copy(book = loadedBook, bookChapters = snapshot.chapters, progress = snapshot.progress)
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

  fun setEInkMode(enabled: Boolean) {
    if (_uiState.value.eInkMode == enabled) return
    _uiState.update { it.copy(eInkMode = enabled) }
    if (parsedEpub != null) {
      renderCurrentChapter(preserveOffset = true)
    }
  }

  fun readResourceBytes(path: String): ByteArray? = parsedEpub?.readResourceBytes(path)

  fun navigateToSpine(spineIndex: Int, anchor: String? = null) {
    val parsed = parsedEpub ?: return
    val clamped = spineIndex.coerceIn(0, parsed.metadata.spineItems.lastIndex)
    _uiState.update {
      it.copy(
        currentSpineIndex = clamped,
        currentAnchor = anchor,
        currentScrollY = 0,
        currentPageIndex = 0,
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
      _uiState.update {
        it.copy(
          currentSpineIndex = targetSpine,
          currentAnchor = null,
          currentScrollY = bookmark.scrollOffsetY,
          currentPageIndex = targetPage,
        )
      }
      renderCurrentChapter(preserveOffset = true)
      persistPosition(targetSpine, bookmark.scrollOffsetY, targetPage, null)
    }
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

  fun goPreviousChapter() {
    val idx = _uiState.value.currentSpineIndex
    if (idx > 0) navigateToSpine(idx - 1)
  }

  fun goNextChapter() {
    val state = _uiState.value
    if (state.currentSpineIndex < state.spineItems.lastIndex) {
      navigateToSpine(state.currentSpineIndex + 1)
    }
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
    _uiState.update { it.copy(settings = settings) }
    if (parsedEpub != null) {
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
      repository.preferencesStore.saveGlobalReaderSettings(settings)
      onSaved()
    }
  }

  private fun renderCurrentChapter(preserveOffset: Boolean) {
    val parsed = parsedEpub ?: return
    val state = _uiState.value
    val item = parsed.metadata.spineItems.getOrNull(state.currentSpineIndex) ?: return
    val rawHtml = parsed.readSpineHtml(state.currentSpineIndex)
    val rendered =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = rawHtml,
        settings = state.settings,
        initialAnchor = state.currentAnchor,
        initialScrollY = if (preserveOffset) state.currentScrollY else 0,
        initialPageIndex = if (preserveOffset) state.currentPageIndex else 0,
        isTwoPageSpread = state.isTwoPageSpreadActive,
        eInkMode = state.eInkMode,
      )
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
