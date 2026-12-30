package com.example

import com.example.data.local.Chapter
import com.example.domain.model.EpubChapterEntry
import com.example.domain.usecase.ChapterSyncUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterSyncUseCaseTest {

  private val useCase = ChapterSyncUseCase()

  @Test
  fun `linkChaptersWithEpub matches normalized titles ignoring case accents and punctuation`() {
    val existing =
      listOf(
        Chapter(id = 1, bookId = 10, position = 1, title = "Capítulo 1: El Comienzo!", isDone = true),
        Chapter(id = 2, bookId = 10, position = 2, title = "La Búsqueda — Parte II", isDone = false),
      )
    val epubToc =
      listOf(
        EpubChapterEntry(order = 1, title = "capitulo 1 el comienzo", href = "text/ch1.xhtml", anchor = "start", spineIndex = 1),
        EpubChapterEntry(order = 2, title = "la busqueda parte ii", href = "text/ch2.xhtml", anchor = "sec2", spineIndex = 2),
        EpubChapterEntry(order = 3, title = "Epílogo", href = "text/epilogue.xhtml", anchor = null, spineIndex = 3),
      )

    val linked = useCase.linkChaptersWithEpub(10, existing, epubToc)

    assertEquals(2, linked.size)
    assertEquals("text/ch1.xhtml", linked[0].epubHref)
    assertEquals("start", linked[0].epubAnchor)
    assertEquals(1, linked[0].epubSpineIndex)
    assertTrue(linked[0].isDone)

    assertEquals("text/ch2.xhtml", linked[1].epubHref)
    assertEquals("sec2", linked[1].epubAnchor)
    assertEquals(2, linked[1].epubSpineIndex)
    assertFalse(linked[1].isDone)
  }

  @Test
  fun `linkChaptersWithEpub falls back to position when lengths match`() {
    val existing =
      listOf(
        Chapter(id = 1, bookId = 20, position = 1, title = "Alfa", isDone = true),
        Chapter(id = 2, bookId = 20, position = 2, title = "Beta", isDone = false),
      )
    val epubToc =
      listOf(
        EpubChapterEntry(order = 1, title = "One", href = "c1.xhtml", anchor = "a1", spineIndex = 0),
        EpubChapterEntry(order = 2, title = "Two", href = "c2.xhtml", anchor = "a2", spineIndex = 1),
      )

    val linked = useCase.linkChaptersWithEpub(20, existing, epubToc)

    assertEquals("c1.xhtml", linked[0].epubHref)
    assertEquals(0, linked[0].epubSpineIndex)
    assertEquals("a1", linked[0].epubAnchor)
    assertEquals("c2.xhtml", linked[1].epubHref)
    assertEquals(1, linked[1].epubSpineIndex)
    assertEquals("a2", linked[1].epubAnchor)
  }

  @Test
  fun `linkChaptersWithEpub creates chapters from TOC when book has no chapters`() {
    val epubToc =
      listOf(
        EpubChapterEntry(order = 1, title = "Prólogo", href = "prologo.xhtml", anchor = null, spineIndex = 0),
        EpubChapterEntry(order = 2, title = "Final", href = "final.xhtml", anchor = "end", spineIndex = 1),
      )

    val created = useCase.linkChaptersWithEpub(30, emptyList(), epubToc)

    assertEquals(2, created.size)
    assertEquals(1, created[0].position)
    assertEquals("Prólogo", created[0].title)
    assertEquals("prologo.xhtml", created[0].epubHref)
    assertEquals(2, created[1].position)
    assertEquals("end", created[1].epubAnchor)
  }

  @Test
  fun `paste chapters preserves done only for exact title matches`() {
    val existing =
      listOf(
        Chapter(id = 1, bookId = 1, position = 1, title = "Capítulo 1", isDone = true),
        Chapter(id = 2, bookId = 1, position = 2, title = "Capítulo 2", isDone = true),
      )
    val merged = useCase.mergePastedChapters(1, existing, "Capítulo 1\ncapítulo 2\nCapítulo 3")

    assertEquals(3, merged.size)
    assertTrue(merged[0].isDone)
    assertFalse(merged[1].isDone) // different case -> not exact match
    assertFalse(merged[2].isDone)
  }

  @Test
  fun `mergeFetchedChapters returns null on empty list and preserves done when same length`() {
    val existing =
      listOf(
        Chapter(id = 1, bookId = 1, position = 1, title = "Uno", isDone = true),
        Chapter(id = 2, bookId = 1, position = 2, title = "Dos", isDone = false),
      )
    assertNull(useCase.mergeFetchedChapters(1, existing, emptyList()))

    val merged = useCase.mergeFetchedChapters(1, existing, listOf("First", "Second"))!!
    assertEquals(2, merged.size)
    assertTrue(merged[0].isDone)
    assertFalse(merged[1].isDone)
  }

  @Test
  fun `removeAndRenumber compacts positions starting at 1`() {
    val existing =
      listOf(
        Chapter(id = 1, bookId = 1, position = 1, title = "A"),
        Chapter(id = 2, bookId = 1, position = 2, title = "B"),
        Chapter(id = 3, bookId = 1, position = 3, title = "C"),
      )
    val result = useCase.removeAndRenumber(existing, 2)
    assertEquals(listOf(1, 2), result.map { it.position })
    assertEquals(listOf("A", "C"), result.map { it.title })
  }
}
