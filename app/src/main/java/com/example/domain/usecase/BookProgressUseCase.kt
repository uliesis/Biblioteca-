package com.example.domain.usecase

import com.example.data.local.Book
import com.example.data.local.Chapter
import com.example.data.local.ReadingStatus
import com.example.domain.model.BookProgress
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Single source of truth for reading progress, next unread chapter, and automatic status transitions.
 */
class BookProgressUseCase(
  private val todayProvider: () -> String = { LocalDate.now().toString() },
) {

  fun calculate(book: Book, chapters: List<Chapter>): BookProgress {
    val sorted = chapters.sortedBy { it.position }
    if (sorted.isNotEmpty()) {
      val doneCount = sorted.count { it.isDone }
      val total = sorted.size
      val percent = ((doneCount.toDouble() / total.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
      val next = sorted.firstOrNull { !it.isDone }
      return BookProgress(
        percent = percent,
        completedChapters = doneCount,
        totalChapters = total,
        nextChapter = next,
        usesChapters = true,
      )
    }

    val totalPages = book.pages
    val percent =
      if (totalPages != null && totalPages > 0) {
        ((book.currentPage.coerceIn(0, totalPages).toDouble() / totalPages.toDouble()) * 100.0)
          .roundToInt()
          .coerceIn(0, 100)
      } else {
        0
      }

    return BookProgress(
      percent = percent,
      completedChapters = 0,
      totalChapters = 0,
      nextChapter = null,
      usesChapters = false,
    )
  }

  /**
   * Applies status and readDate transitions after chapter completion states changed:
   * - If the book has chapters and all are done -> status = leido, readDate = today if missing.
   * - If a previously read book now has at least one undone chapter -> status = leyendo (keeps readDate).
   */
  fun applyChapterStateTransition(book: Book, updatedChapters: List<Chapter>): Book {
    if (updatedChapters.isEmpty()) return book
    val allDone = updatedChapters.all { it.isDone }
    return when {
      allDone -> {
        val nextDate = book.readDate?.takeIf { it.isNotBlank() } ?: todayProvider()
        book.copy(readingStatus = ReadingStatus.LEIDO, readDate = nextDate)
      }
      book.readingStatus == ReadingStatus.LEIDO -> {
        book.copy(readingStatus = ReadingStatus.LEYENDO)
      }
      else -> book
    }
  }

  /**
   * Applies manual reading status changes per specification:
   * - Marking as leido sets readDate to today if it did not already have one.
   * - Marking as leyendo leaves readDate and chapters untouched.
   */
  fun applyManualStatusChange(book: Book, newStatus: ReadingStatus): Book {
    val newReadDate =
      if (newStatus == ReadingStatus.LEIDO && book.readDate.isNullOrBlank()) {
        todayProvider()
      } else {
        book.readDate
      }
    return book.copy(readingStatus = newStatus, readDate = newReadDate)
  }

  fun validateBook(book: Book): BookValidationResult {
    if (book.title.isBlank()) return BookValidationResult.TitleRequired
    if (book.pages != null && book.pages >= 0 && book.currentPage > book.pages) {
      return BookValidationResult.CurrentPageExceedsTotal
    }
    if (!book.readDate.isNullOrBlank() && !DATE_REGEX.matches(book.readDate)) {
      return BookValidationResult.InvalidReadDate
    }
    return BookValidationResult.Valid
  }

  companion object {
    private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
  }
}

sealed interface BookValidationResult {
  data object Valid : BookValidationResult
  data object TitleRequired : BookValidationResult
  data object CurrentPageExceedsTotal : BookValidationResult
  data object InvalidReadDate : BookValidationResult
}
