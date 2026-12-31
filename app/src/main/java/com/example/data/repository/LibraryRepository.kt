package com.example.data.repository

import android.net.Uri
import com.example.data.epub.EpubParser
import com.example.data.epub.EpubStorageManager
import com.example.data.epub.ParsedEpub
import com.example.data.local.Book
import com.example.data.local.BookDao
import com.example.data.local.Chapter
import com.example.data.local.ChapterDao
import com.example.data.local.PreferencesStore
import com.example.data.local.Publisher
import com.example.data.local.PublisherDao
import com.example.data.local.PublisherWithCount
import com.example.data.local.ReadingStatus
import com.example.data.remote.ChapterWebSearchDataSource
import com.example.data.remote.OpenLibraryApi
import com.example.data.remote.OpenLibraryMapper
import com.example.domain.model.AppLanguage
import com.example.domain.model.BookWithProgress
import com.example.domain.model.OpenLibraryCandidate
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderHighlight
import com.example.domain.model.ReaderPosition
import com.example.domain.model.ReaderSettings
import com.example.domain.usecase.BookProgressUseCase
import com.example.domain.usecase.ChapterSyncUseCase
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

class LibraryRepository(
  private val bookDao: BookDao,
  private val chapterDao: ChapterDao,
  private val publisherDao: PublisherDao,
  private val openLibraryApi: OpenLibraryApi,
  private val chapterWebSearch: ChapterWebSearchDataSource,
  private val epubParser: EpubParser,
  private val epubStorage: EpubStorageManager,
  val preferencesStore: PreferencesStore,
  val progressUseCase: BookProgressUseCase = BookProgressUseCase(),
  val chapterSyncUseCase: ChapterSyncUseCase = ChapterSyncUseCase(),
) {

  // --- Reactive streams ---

  val booksWithProgress: Flow<List<BookWithProgress>> =
    combine(bookDao.observeAllBooks(), chapterDao.observeAllChapters()) { books, allChapters ->
      val chaptersByBook = allChapters.groupBy { it.bookId }
      books.map { book ->
        val chs = chaptersByBook[book.id].orEmpty().sortedBy { it.position }
        BookWithProgress(
          book = book,
          chapters = chs,
          progress = progressUseCase.calculate(book, chs),
        )
      }
    }

  val publishersWithCount: Flow<List<PublisherWithCount>> = publisherDao.observePublishersWithCount()
  val allPublishers: Flow<List<Publisher>> = publisherDao.observeAllPublishers()
  val appLanguage: Flow<AppLanguage> = preferencesStore.language

  fun observeBookWithProgress(bookId: Long): Flow<BookWithProgress?> =
    combine(bookDao.observeBookById(bookId), chapterDao.observeChaptersForBook(bookId)) { book, chs ->
      book?.let {
        val sorted = chs.sortedBy { c -> c.position }
        BookWithProgress(
          book = it,
          chapters = sorted,
          progress = progressUseCase.calculate(it, sorted),
        )
      }
    }

  fun observeBookReaderSettings(bookId: Long): Flow<ReaderSettings> =
    preferencesStore.observeBookReaderSettings(bookId)

  fun observeBookBookmarks(bookId: Long): Flow<List<ReaderBookmark>> =
    preferencesStore.observeBookBookmarks(bookId)

  suspend fun saveBookBookmarks(bookId: Long, bookmarks: List<ReaderBookmark>) {
    preferencesStore.saveBookBookmarks(bookId, bookmarks)
  }

  fun observeBookHighlights(bookId: Long): Flow<List<ReaderHighlight>> =
    preferencesStore.observeBookHighlights(bookId)

  suspend fun saveBookHighlights(bookId: Long, highlights: List<ReaderHighlight>) {
    preferencesStore.saveBookHighlights(bookId, highlights)
  }

  val globalReaderSettings: Flow<ReaderSettings> = preferencesStore.globalReaderSettings

  // --- Books ---

  suspend fun saveBook(book: Book): Long {
    val normalizedPublisher = book.publisher.trim().ifBlank { Book.DEFAULT_PUBLISHER }.take(Book.MAX_PUBLISHER)
    val sanitized =
      book.copy(
        title = book.title.trim().take(Book.MAX_TITLE),
        author = book.author.trim().take(Book.MAX_AUTHOR),
        publisher = normalizedPublisher,
        series = book.series.trim().take(Book.MAX_SERIES),
        notes = book.notes.take(Book.MAX_NOTES),
        isbn = book.isbn.trim().take(Book.MAX_ISBN),
        readDate = book.readDate?.trim()?.takeIf { it.isNotEmpty() },
        coverUrl = book.coverUrl.trim(),
      )
    val withStatusRule =
      if (sanitized.readingStatus == ReadingStatus.LEIDO && sanitized.readDate.isNullOrBlank()) {
        progressUseCase.applyManualStatusChange(sanitized, ReadingStatus.LEIDO)
      } else {
        sanitized
      }
    // Auto-register publisher if it does not exist yet
    publisherDao.insertPublisherIgnore(Publisher(withStatusRule.publisher))
    return if (withStatusRule.id == 0L) {
      bookDao.insertBook(withStatusRule)
    } else {
      bookDao.updateBook(withStatusRule)
      withStatusRule.id
    }
  }

  suspend fun updateBookStatus(bookId: Long, newStatus: ReadingStatus) {
    val book = bookDao.getBookById(bookId) ?: return
    val updated = progressUseCase.applyManualStatusChange(book, newStatus)
    bookDao.updateBook(updated)
  }

  suspend fun deleteBook(bookId: Long) {
    val book = bookDao.getBookById(bookId)
    bookDao.deleteBookById(bookId)
    epubStorage.deleteLocalEpub(book?.epubLocalPath)
    preferencesStore.clearBookBookmarks(bookId)
    preferencesStore.clearBookHighlights(bookId)
  }

  // --- Publishers ---

  suspend fun addPublisher(name: String): Boolean {
    val clean = name.trim().take(Book.MAX_PUBLISHER)
    if (clean.isEmpty()) return false
    if (publisherDao.getPublisherByName(clean) != null) return false
    publisherDao.insertPublisherIgnore(Publisher(clean))
    return true
  }

  suspend fun renamePublisher(oldName: String, newName: String): Boolean {
    val clean = newName.trim().take(Book.MAX_PUBLISHER)
    if (clean.isEmpty() || oldName == clean) return false
    publisherDao.renamePublisher(oldName, clean, bookDao)
    return true
  }

  suspend fun deletePublisher(name: String) {
    // Never delete books: books retain publisher name as free text
    publisherDao.deletePublisherByName(name)
  }

  // --- Chapters ---

  suspend fun addChapter(bookId: Long, title: String) {
    val clean = title.trim().take(Chapter.MAX_TITLE)
    if (clean.isEmpty()) return
    val existing = chapterDao.getChaptersForBook(bookId)
    val newChapter =
      Chapter(
        bookId = bookId,
        position = existing.size + 1,
        title = clean,
        isDone = false,
      )
    chapterDao.insertChapter(newChapter)
    syncBookStatusFromChapters(bookId)
  }

  suspend fun renameChapter(chapter: Chapter, newTitle: String) {
    val clean = newTitle.trim().take(Chapter.MAX_TITLE)
    if (clean.isEmpty()) return
    chapterDao.updateChapter(chapter.copy(title = clean))
  }

  suspend fun setChapterDone(bookId: Long, chapterId: Long, isDone: Boolean) {
    val chapters = chapterDao.getChaptersForBook(bookId)
    val target = chapters.firstOrNull { it.id == chapterId } ?: return
    if (target.isDone == isDone) return
    val updatedTarget = target.copy(isDone = isDone)
    chapterDao.updateChapter(updatedTarget)
    syncBookStatusFromChapters(bookId)
  }

  suspend fun markChapterDoneBySpineIndex(bookId: Long, spineIndex: Int): List<Chapter> {
    val chapters = chapterDao.getChaptersForBook(bookId)
    val matching = chapters.filter { it.epubSpineIndex == spineIndex && !it.isDone }
    if (matching.isEmpty()) return emptyList()
    val updated = matching.map { it.copy(isDone = true) }
    chapterDao.updateChapters(updated)
    syncBookStatusFromChapters(bookId)
    return updated
  }

  suspend fun deleteChapter(bookId: Long, chapterId: Long) {
    val existing = chapterDao.getChaptersForBook(bookId)
    val renumbered = chapterSyncUseCase.removeAndRenumber(existing, chapterId)
    chapterDao.replaceChaptersForBook(bookId, renumbered)
    syncBookStatusFromChapters(bookId)
  }

  suspend fun pasteChapters(bookId: Long, rawText: String): Int {
    val existing = chapterDao.getChaptersForBook(bookId)
    val merged = chapterSyncUseCase.mergePastedChapters(bookId, existing, rawText)
    chapterDao.replaceChaptersForBook(bookId, merged)
    syncBookStatusFromChapters(bookId)
    return merged.size
  }

  suspend fun autoFetchChapters(bookId: Long): Int {
    val book = bookDao.getBookById(bookId) ?: return 0
    val fetched = chapterWebSearch.fetchChaptersForBook(book.title, book.author, book.isbn)
    if (fetched.isEmpty()) return 0
    val existing = chapterDao.getChaptersForBook(bookId)
    val merged = chapterSyncUseCase.mergeFetchedChapters(bookId, existing, fetched) ?: return 0
    chapterDao.replaceChaptersForBook(bookId, merged)
    syncBookStatusFromChapters(bookId)
    return merged.size
  }

  private suspend fun syncBookStatusFromChapters(bookId: Long) {
    val book = bookDao.getBookById(bookId) ?: return
    val chapters = chapterDao.getChaptersForBook(bookId)
    val updated = progressUseCase.applyChapterStateTransition(book, chapters)
    if (updated != book) {
      bookDao.updateBook(updated)
    }
  }

  // --- Open Library ---

  suspend fun searchOpenLibrary(title: String, author: String): List<OpenLibraryCandidate> =
    withContext(Dispatchers.IO) {
      val query = OpenLibraryMapper.buildSearchQuery(title, author)
      if (query.isBlank()) return@withContext emptyList()
      openLibraryApi.searchBooks(query).docs.mapNotNull { OpenLibraryMapper.toCandidate(it) }
    }

  suspend fun findBestCoverUrl(title: String, author: String): String? =
    withContext(Dispatchers.IO) {
      searchOpenLibrary(title, author).firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
    }

  // --- EPUB import, sync, unlink, load ---

  suspend fun linkEpub(bookId: Long, uri: Uri): Int =
    withContext(Dispatchers.IO) {
      val book = bookDao.getBookById(bookId) ?: error("Book not found")
      val isReplace = !book.epubLocalPath.isNullOrBlank()
      val imported = epubStorage.copyFromUri(bookId, uri)
      val metadata = epubParser.parseMetadata(File(imported.localPath))

      bookDao.updateEpubMetadata(
        bookId = bookId,
        fileName = imported.originalFileName,
        localPath = imported.localPath,
        linkedAt = imported.linkedAtMillis,
      )

      val existingChapters = chapterDao.getChaptersForBook(bookId)
      val syncedChapters =
        if (isReplace) {
          chapterSyncUseCase.relinkOnEpubReplace(bookId, existingChapters, metadata.tocEntries)
        } else {
          chapterSyncUseCase.linkChaptersWithEpub(bookId, existingChapters, metadata.tocEntries)
        }

      if (syncedChapters.isNotEmpty()) {
        chapterDao.replaceChaptersForBook(bookId, syncedChapters)
        syncBookStatusFromChapters(bookId)
      }
      syncedChapters.count { it.epubSpineIndex != null }
    }

  suspend fun removeEpub(bookId: Long) {
    val book = bookDao.getBookById(bookId) ?: return
    epubStorage.deleteLocalEpub(book.epubLocalPath)
    bookDao.updateEpubMetadata(bookId, null, null, null)
    bookDao.updateLastReadPosition(bookId, null)
    preferencesStore.clearBookBookmarks(bookId)
    // Preserve highlights, notes, chapters, and their isDone state even after the EPUB is removed
    val existing = chapterDao.getChaptersForBook(bookId)
    if (existing.isNotEmpty()) {
      chapterDao.updateChapters(
        existing.map { it.copy(epubHref = null, epubAnchor = null, epubSpineIndex = null) }
      )
    }
  }

  suspend fun openParsedEpub(book: Book): ParsedEpub? =
    withContext(Dispatchers.IO) {
      val path = book.epubLocalPath ?: return@withContext null
      val file = File(path)
      if (!file.exists()) return@withContext null
      epubParser.loadFullBook(file)
    }

  suspend fun saveReaderPosition(bookId: Long, position: ReaderPosition) {
    bookDao.updateLastReadPosition(bookId, position.serialize())
  }
}
