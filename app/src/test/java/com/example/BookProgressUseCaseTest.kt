package com.example

import com.example.data.local.Book
import com.example.data.local.Chapter
import com.example.data.local.ReadingStatus
import com.example.domain.usecase.BookProgressUseCase
import com.example.domain.usecase.BookValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookProgressUseCaseTest {

  private val useCase = BookProgressUseCase(todayProvider = { "2026-12-29" })

  @Test
  fun `progress with chapters computes percentage and next unread chapter`() {
    val book = Book(id = 1, title = "Dune", pages = 500, currentPage = 400)
    val chapters =
      listOf(
        Chapter(id = 1, bookId = 1, position = 1, title = "Cap 1", isDone = true),
        Chapter(id = 2, bookId = 1, position = 2, title = "Cap 2", isDone = false),
        Chapter(id = 3, bookId = 1, position = 3, title = "Cap 3", isDone = true),
        Chapter(id = 4, bookId = 1, position = 4, title = "Cap 4", isDone = false),
      )

    val progress = useCase.calculate(book, chapters)

    assertTrue(progress.usesChapters)
    assertEquals(50, progress.percent)
    assertEquals(2, progress.completedChapters)
    assertEquals(4, progress.totalChapters)
    assertEquals("Cap 2", progress.nextChapter?.title)
  }

  @Test
  fun `progress without chapters falls back to currentPage over pages`() {
    val book = Book(id = 2, title = "Pedro Páramo", pages = 200, currentPage = 50)
    val progress = useCase.calculate(book, emptyList())

    assertFalse(progress.usesChapters)
    assertEquals(25, progress.percent)
    assertNull(progress.nextChapter)
  }

  @Test
  fun `progress without chapters and without pages is zero`() {
    val book = Book(id = 3, title = "Sin páginas", pages = null, currentPage = 20)
    val progress = useCase.calculate(book, emptyList())

    assertFalse(progress.usesChapters)
    assertEquals(0, progress.percent)
    assertNull(progress.nextChapter)
  }

  @Test
  fun `completing last chapter transitions book to leido with today readDate`() {
    val book = Book(id = 4, title = "Ficciones", readingStatus = ReadingStatus.LEYENDO, readDate = null)
    val allDone =
      listOf(
        Chapter(id = 1, bookId = 4, position = 1, title = "Uno", isDone = true),
        Chapter(id = 2, bookId = 4, position = 2, title = "Dos", isDone = true),
      )

    val updated = useCase.applyChapterStateTransition(book, allDone)

    assertEquals(ReadingStatus.LEIDO, updated.readingStatus)
    assertEquals("2026-12-29", updated.readDate)
  }

  @Test
  fun `completing last chapter keeps existing readDate`() {
    val book =
      Book(id = 4, title = "Ficciones", readingStatus = ReadingStatus.LEYENDO, readDate = "2025-05-10")
    val allDone = listOf(Chapter(id = 1, bookId = 4, position = 1, title = "Uno", isDone = true))

    val updated = useCase.applyChapterStateTransition(book, allDone)

    assertEquals(ReadingStatus.LEIDO, updated.readingStatus)
    assertEquals("2025-05-10", updated.readDate)
  }

  @Test
  fun `unchecking chapter in leido book reverts status to leyendo`() {
    val book = Book(id = 5, title = "Rayuela", readingStatus = ReadingStatus.LEIDO, readDate = "2026-01-15")
    val chapters =
      listOf(
        Chapter(id = 1, bookId = 5, position = 1, title = "Cap 1", isDone = true),
        Chapter(id = 2, bookId = 5, position = 2, title = "Cap 2", isDone = false),
      )

    val updated = useCase.applyChapterStateTransition(book, chapters)

    assertEquals(ReadingStatus.LEYENDO, updated.readingStatus)
    assertEquals("2026-01-15", updated.readDate)
  }

  @Test
  fun `manual transition to leido sets today date if empty`() {
    val book = Book(id = 6, title = "1984", readingStatus = ReadingStatus.LEYENDO, readDate = null)
    val updated = useCase.applyManualStatusChange(book, ReadingStatus.LEIDO)
    assertEquals(ReadingStatus.LEIDO, updated.readingStatus)
    assertEquals("2026-12-29", updated.readDate)
  }

  @Test
  fun `manual transition to leyendo leaves readDate untouched`() {
    val book = Book(id = 7, title = "1984", readingStatus = ReadingStatus.PAUSADO, readDate = "2024-03-01")
    val updated = useCase.applyManualStatusChange(book, ReadingStatus.LEYENDO)
    assertEquals(ReadingStatus.LEYENDO, updated.readingStatus)
    assertEquals("2024-03-01", updated.readDate)
  }

  @Test
  fun `validation rejects blank title and currentPage greater than pages`() {
    assertEquals(
      BookValidationResult.TitleRequired,
      useCase.validateBook(Book(title = "   ")),
    )
    assertEquals(
      BookValidationResult.CurrentPageExceedsTotal,
      useCase.validateBook(Book(title = "Libro", pages = 100, currentPage = 101)),
    )
    assertEquals(
      BookValidationResult.Valid,
      useCase.validateBook(Book(title = "Libro", pages = 100, currentPage = 100)),
    )
  }
}
