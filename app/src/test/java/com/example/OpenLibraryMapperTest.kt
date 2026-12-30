package com.example

import com.example.data.local.Book
import com.example.data.remote.OpenLibraryDocDto
import com.example.data.remote.OpenLibraryMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenLibraryMapperTest {

  @Test
  fun `toCandidate maps author publisher pages year isbn and coverUrl accurately`() {
    val dto =
      OpenLibraryDocDto(
        key = "/works/OL12345W",
        title = "Cien años de soledad",
        authorName = listOf("Gabriel García Márquez"),
        publisher = listOf("Sudamericana", "Debolsillo"),
        pagesMedian = 471,
        firstPublishYear = 1967,
        isbn = listOf("0307474720", "9780307474728"),
        coverId = 8226191L,
      )

    val candidate = OpenLibraryMapper.toCandidate(dto)!!

    assertEquals("Cien años de soledad", candidate.title)
    assertEquals("Gabriel García Márquez", candidate.author)
    assertEquals("Sudamericana", candidate.publisher)
    assertEquals(471, candidate.pages)
    assertEquals(1967, candidate.year)
    assertEquals("9780307474728", candidate.isbn) // prefers ISBN-13
    assertEquals("https://covers.openlibrary.org/b/id/8226191-L.jpg", candidate.coverUrl)
  }

  @Test
  fun `toCandidate uses default publisher and empty cover when missing`() {
    val dto = OpenLibraryDocDto(key = "/works/OL9W", title = "Sin datos")
    val candidate = OpenLibraryMapper.toCandidate(dto)!!

    assertEquals(Book.DEFAULT_PUBLISHER, candidate.publisher)
    assertEquals("", candidate.coverUrl)
    assertNull(candidate.pages)
    assertNull(candidate.year)
  }

  @Test
  fun `buildSearchQuery combines title and optional author`() {
    assertEquals("Dune", OpenLibraryMapper.buildSearchQuery("Dune", ""))
    assertEquals("Dune Frank Herbert", OpenLibraryMapper.buildSearchQuery("Dune", "Frank Herbert"))
  }
}
