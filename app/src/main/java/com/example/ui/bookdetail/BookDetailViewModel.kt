package com.example.ui.bookdetail

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.Book
import com.example.data.local.BookFormat
import com.example.data.local.BookOwnership
import com.example.data.local.Chapter
import com.example.data.local.Publisher
import com.example.data.local.ReadingStatus
import com.example.data.repository.LibraryRepository
import com.example.domain.model.AppLanguage
import com.example.domain.model.BookProgress
import com.example.domain.model.HighlightColor
import com.example.domain.model.OpenLibraryCandidate
import com.example.domain.model.ReaderHighlight
import com.example.domain.usecase.BookValidationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BookFormState(
  val id: Long = 0,
  val title: String = "",
  val author: String = "",
  val publisher: String = Book.DEFAULT_PUBLISHER,
  val series: String = "",
  val seriesOrderText: String = "",
  val format: BookFormat = BookFormat.DIGITAL,
  val ownership: BookOwnership = BookOwnership.TENGO,
  val readingStatus: ReadingStatus = ReadingStatus.PENDIENTE,
  val pagesText: String = "",
  val currentPageText: String = "0",
  val rating: Float? = null,
  val notes: String = "",
  val readDate: String = "",
  val coverUrl: String = "",
  val isbn: String = "",
  val yearText: String = "",
  val epubFileName: String? = null,
  val epubLocalPath: String? = null,
  val epubLinkedAt: Long? = null,
  val lastReadPosition: String? = null,
) {
  fun toBook(): Book =
    Book(
      id = id,
      title = title.trim().take(Book.MAX_TITLE),
      author = author.trim().take(Book.MAX_AUTHOR),
      publisher = publisher.trim().ifBlank { Book.DEFAULT_PUBLISHER }.take(Book.MAX_PUBLISHER),
      series = series.trim().take(Book.MAX_SERIES),
      seriesOrder = seriesOrderText.trim().replace(',', '.').toDoubleOrNull(),
      format = format,
      ownership = ownership,
      readingStatus = readingStatus,
      pages = pagesText.trim().toIntOrNull()?.takeIf { it >= 0 },
      currentPage = currentPageText.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0,
      rating = rating?.coerceIn(0f, 5f),
      notes = notes.take(Book.MAX_NOTES),
      readDate = readDate.trim().takeIf { it.isNotEmpty() },
      coverUrl = coverUrl.trim(),
      isbn = isbn.trim().take(Book.MAX_ISBN),
      year = yearText.trim().toIntOrNull(),
      epubFileName = epubFileName,
      epubLocalPath = epubLocalPath,
      epubLinkedAt = epubLinkedAt,
      lastReadPosition = lastReadPosition,
    )

  companion object {
    fun fromBook(book: Book): BookFormState =
      BookFormState(
        id = book.id,
        title = book.title,
        author = book.author,
        publisher = book.publisher,
        series = book.series,
        seriesOrderText = book.seriesOrder?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }.orEmpty(),
        format = book.format,
        ownership = book.ownership,
        readingStatus = book.readingStatus,
        pagesText = book.pages?.toString().orEmpty(),
        currentPageText = book.currentPage.toString(),
        rating = book.rating,
        notes = book.notes,
        readDate = book.readDate.orEmpty(),
        coverUrl = book.coverUrl,
        isbn = book.isbn,
        yearText = book.year?.toString().orEmpty(),
        epubFileName = book.epubFileName,
        epubLocalPath = book.epubLocalPath,
        epubLinkedAt = book.epubLinkedAt,
        lastReadPosition = book.lastReadPosition,
      )
  }
}

sealed interface LoadingKind {
  data object None : LoadingKind
  data object Saving : LoadingKind
  data object SearchingCover : LoadingKind
  data object FetchingChapters : LoadingKind
  data object ProcessingEpub : LoadingKind
}

data class BookDetailUiState(
  val form: BookFormState = BookFormState(),
  val chapters: List<Chapter> = emptyList(),
  val highlights: List<ReaderHighlight> = emptyList(),
  val progress: BookProgress = BookProgress(0, 0, 0, null, false),
  val publishers: List<Publisher> = emptyList(),
  val language: AppLanguage = AppLanguage.ES,
  val loading: LoadingKind = LoadingKind.None,
  val validationError: BookValidationResult? = null,
  val prefilledFromOpenLibrary: Boolean = false,
) {
  val isNewBook: Boolean get() = form.id == 0L
}

class BookDetailViewModel(
  private val repository: LibraryRepository,
  initialBookId: Long,
  prefillCandidate: OpenLibraryCandidate?,
) : ViewModel() {

  private val _uiState =
    MutableStateFlow(
      if (prefillCandidate != null && initialBookId == 0L) {
        BookDetailUiState(
          form =
            BookFormState(
              title = prefillCandidate.title,
              author = prefillCandidate.author,
              publisher = prefillCandidate.publisher,
              pagesText = prefillCandidate.pages?.toString().orEmpty(),
              yearText = prefillCandidate.year?.toString().orEmpty(),
              isbn = prefillCandidate.isbn,
              coverUrl = prefillCandidate.coverUrl,
              format = BookFormat.DIGITAL,
              readingStatus = ReadingStatus.PENDIENTE,
              ownership = BookOwnership.TENGO,
            ),
          prefilledFromOpenLibrary = true,
        )
      } else {
        BookDetailUiState()
      }
    )
  val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()

  private var observedBookId: Long = initialBookId

  init {
    viewModelScope.launch {
      repository.allPublishers.collect { pubs -> _uiState.update { it.copy(publishers = pubs) } }
    }
    viewModelScope.launch {
      repository.appLanguage.collect { lang -> _uiState.update { it.copy(language = lang) } }
    }
    if (initialBookId > 0L) {
      observeExistingBook(initialBookId)
    }
  }

  private fun observeExistingBook(bookId: Long) {
    observedBookId = bookId
    viewModelScope.launch {
      var loadedInitialForm = false
      repository.observeBookWithProgress(bookId).collect { bwp ->
        if (bwp != null) {
          _uiState.update { current ->
            current.copy(
              form =
                if (!loadedInitialForm) {
                  loadedInitialForm = true
                  BookFormState.fromBook(bwp.book)
                } else {
                  // Keep unsaved text edits while syncing reactive DB-owned fields
                  current.form.copy(
                    id = bwp.book.id,
                    readingStatus = bwp.book.readingStatus,
                    readDate = bwp.book.readDate.orEmpty(),
                    epubFileName = bwp.book.epubFileName,
                    epubLocalPath = bwp.book.epubLocalPath,
                    epubLinkedAt = bwp.book.epubLinkedAt,
                    lastReadPosition = bwp.book.lastReadPosition,
                  )
                },
              chapters = bwp.chapters,
              progress = bwp.progress,
            )
          }
        }
      }
    }
    viewModelScope.launch {
      repository.observeBookHighlights(bookId).collect { highlights ->
        _uiState.update { it.copy(highlights = highlights) }
      }
    }
  }

  fun updateForm(transform: (BookFormState) -> BookFormState) {
    _uiState.update {
      it.copy(form = transform(it.form), validationError = null)
    }
  }

  fun saveBook(onSaved: (Long) -> Unit) {
    val book = _uiState.value.form.toBook()
    val validation = repository.progressUseCase.validateBook(book)
    if (validation != BookValidationResult.Valid) {
      _uiState.update { it.copy(validationError = validation) }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.Saving) }
      try {
        val wasNew = book.id == 0L
        val savedId = repository.saveBook(book)
        if (wasNew) {
          _uiState.update { it.copy(form = it.form.copy(id = savedId), prefilledFromOpenLibrary = false) }
          observeExistingBook(savedId)
        } else {
          val fresh = repository.observeBookWithProgress(savedId).first()
          if (fresh != null) {
            _uiState.update {
              it.copy(
                form = BookFormState.fromBook(fresh.book),
                chapters = fresh.chapters,
                progress = fresh.progress,
              )
            }
          }
        }
        onSaved(savedId)
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun deleteBook(onDeleted: () -> Unit) {
    val id = _uiState.value.form.id
    if (id == 0L) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.Saving) }
      try {
        repository.deleteBook(id)
        onDeleted()
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun searchCoverAuto(onResult: (Boolean) -> Unit) {
    val title = _uiState.value.form.title.trim()
    val author = _uiState.value.form.author.trim()
    if (title.isBlank()) {
      onResult(false)
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.SearchingCover) }
      try {
        val url = runCatching { repository.findBestCoverUrl(title, author) }.getOrNull()
        if (!url.isNullOrBlank()) {
          _uiState.update { it.copy(form = it.form.copy(coverUrl = url)) }
          onResult(true)
        } else {
          onResult(false)
        }
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun linkEpubUri(uri: Uri, onSuccess: (Int) -> Unit, onError: (isDrm: Boolean) -> Unit) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.ProcessingEpub) }
      try {
        val syncedCount = repository.linkEpub(bookId, uri)
        onSuccess(syncedCount)
      } catch (e: Exception) {
        onError(e is com.example.data.epub.EpubDrmProtectedException)
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun removeEpub(onDone: () -> Unit) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.ProcessingEpub) }
      try {
        repository.removeEpub(bookId)
        onDone()
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun addChapter(title: String, onDone: () -> Unit) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.Saving) }
      try {
        repository.addChapter(bookId, title)
        onDone()
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun renameChapter(chapter: Chapter, newTitle: String, onDone: () -> Unit) {
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.Saving) }
      try {
        repository.renameChapter(chapter, newTitle)
        onDone()
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun toggleChapterDone(chapter: Chapter, isDone: Boolean, onDone: () -> Unit) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    viewModelScope.launch {
      repository.setChapterDone(bookId, chapter.id, isDone)
      onDone()
    }
  }

  fun deleteChapter(chapterId: Long, onDone: () -> Unit) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.Saving) }
      try {
        repository.deleteChapter(bookId, chapterId)
        onDone()
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun pasteChapters(rawText: String, onDone: (Int) -> Unit) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.Saving) }
      try {
        val count = repository.pasteChapters(bookId, rawText)
        onDone(count)
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun autoFetchChapters(onDone: (Int) -> Unit) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = LoadingKind.FetchingChapters) }
      try {
        val count = repository.autoFetchChapters(bookId)
        onDone(count)
      } finally {
        _uiState.update { it.copy(loading = LoadingKind.None) }
      }
    }
  }

  fun updateHighlight(
    highlight: ReaderHighlight,
    newNote: String,
    newColor: HighlightColor,
    onDone: () -> Unit,
  ) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    val updated =
      _uiState.value.highlights.map { item ->
        if (item.id == highlight.id) item.copy(note = newNote.trim(), color = newColor) else item
      }
    _uiState.update { it.copy(highlights = updated) }
    viewModelScope.launch {
      repository.saveBookHighlights(bookId, updated)
      onDone()
    }
  }

  fun deleteHighlight(highlightId: String, onDone: () -> Unit) {
    val bookId = _uiState.value.form.id
    if (bookId == 0L) return
    val updated = _uiState.value.highlights.filterNot { it.id == highlightId }
    _uiState.update { it.copy(highlights = updated) }
    viewModelScope.launch {
      repository.saveBookHighlights(bookId, updated)
      onDone()
    }
  }

  class Factory(
    private val repository: LibraryRepository,
    private val bookId: Long,
    private val prefillCandidate: OpenLibraryCandidate? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      BookDetailViewModel(repository, bookId, prefillCandidate) as T
  }
}
