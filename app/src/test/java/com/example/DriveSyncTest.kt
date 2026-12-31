package com.example

import com.example.data.drive.DriveLibrarySnapshot
import com.example.data.drive.DriveSyncKeyUtil
import com.example.data.drive.DriveSyncMerger
import com.example.data.drive.SyncedBook
import com.example.data.drive.SyncedBookmark
import com.example.data.drive.SyncedChapter
import com.example.data.drive.SyncedReaderSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveSyncTest {

  @Test
  fun `sync keys match across formatting differences and prioritize ISBN`() {
    val key1 = DriveSyncKeyUtil.computeSyncKey("Cien años de soledad", "Gabriel García Márquez", "978-84-376-0494-7")
    val key2 = DriveSyncKeyUtil.computeSyncKey("Cien Anos de Soledad", "G. Garcia Marquez", "9788437604947")
    assertEquals("isbn:9788437604947", key1)
    assertEquals(key1, key2)

    val noIsbn1 = DriveSyncKeyUtil.computeSyncKey("El Señor de los Anillos", "J. R. R. Tolkien", "")
    val noIsbn2 = DriveSyncKeyUtil.computeSyncKey("el senor de los anillos", "J R R Tolkien", "")
    assertEquals(noIsbn1, noIsbn2)
  }

  @Test
  fun `EPUB drive filename and cover URL validators reject traversal and unsafe schemes`() {
    val validSha = "a".repeat(64)
    val validName = DriveSyncKeyUtil.driveEpubFileNameForSha256(validSha)
    assertTrue(DriveSyncKeyUtil.isSafeDriveEpubName(validName))

    assertFalse(DriveSyncKeyUtil.isSafeDriveEpubName("../secret.epub"))
    assertFalse(DriveSyncKeyUtil.isSafeDriveEpubName("epub_short.epub"))
    assertFalse(DriveSyncKeyUtil.isSafeDriveEpubName("epub_${"g".repeat(64)}.epub"))
    assertFalse(DriveSyncKeyUtil.isSafeDriveEpubName(null))

    assertEquals("https://covers.openlibrary.org/b/id/1-L.jpg", DriveSyncKeyUtil.sanitizeCoverUrl("https://covers.openlibrary.org/b/id/1-L.jpg"))
    assertEquals("", DriveSyncKeyUtil.sanitizeCoverUrl("javascript:alert(1)"))
    assertEquals("", DriveSyncKeyUtil.sanitizeCoverUrl("file:///etc/passwd"))
  }

  @Test
  fun `bi-directional merge combines books, chapters, bookmarks, and EPUB links without data loss`() {
    val validSha = "0123456789abcdef".repeat(4)
    val keyDune = DriveSyncKeyUtil.computeSyncKey("Dune", "Frank Herbert", "9780441172719")
    val keyLocalOnly = DriveSyncKeyUtil.computeSyncKey("El Hobbit", "J.R.R. Tolkien", "")
    val keyRemoteOnly = DriveSyncKeyUtil.computeSyncKey("Fundación", "Isaac Asimov", "")

    val local =
      DriveLibrarySnapshot(
        updatedAtMillis = 1000L,
        publishers = listOf("Minotauro", "Debolsillo"),
        books =
          listOf(
            SyncedBook(
              syncKey = keyDune,
              title = "Dune",
              author = "Frank Herbert",
              publisher = "Debolsillo",
              readingStatus = "leyendo",
              pages = 700,
              currentPage = 120,
              isbn = "9780441172719",
              epubFileName = "dune.epub",
              epubSha256 = validSha,
              epubDriveFileName = "epub_$validSha.epub",
              epubLinkedAt = 900L,
              chapters =
                listOf(
                  SyncedChapter(1, "Libro I", isDone = true, epubSpineIndex = 1),
                  SyncedChapter(2, "Libro II", isDone = false, epubSpineIndex = 2),
                ),
              bookmarks =
                listOf(
                  SyncedBookmark("bm-1", spineIndex = 1, pageIndex = 4, scrollOffsetY = 0, side = "single", chapterTitle = "Libro I", createdAtMillis = 500L)
                ),
              highlights =
                listOf(
                  com.example.data.drive.SyncedHighlight("hl-1", spineIndex = 1, chapterTitle = "Libro I", quote = "El miedo mata la mente", note = "Cita icónica", color = "yellow", createdAtMillis = 550L)
                ),
            ),
            SyncedBook(
              syncKey = keyLocalOnly,
              title = "El Hobbit",
              author = "J.R.R. Tolkien",
              publisher = "Minotauro",
            ),
          ),
        globalReaderSettings = SyncedReaderSettings(fontSizeSp = 18f),
        eInkMode = false,
      )

    val remote =
      DriveLibrarySnapshot(
        updatedAtMillis = 2000L,
        publishers = listOf("Nova", "debolsillo"),
        books =
          listOf(
            SyncedBook(
              syncKey = keyDune,
              title = "Dune",
              author = "Frank Herbert",
              publisher = "Debolsillo",
              readingStatus = "leyendo",
              pages = 700,
              currentPage = 240,
              isbn = "9780441172719",
              coverUrl = "javascript:bad()",
              chapters =
                listOf(
                  SyncedChapter(1, "Libro I", isDone = false),
                  SyncedChapter(2, "Libro II", isDone = true),
                ),
              bookmarks =
                listOf(
                  SyncedBookmark("bm-2", spineIndex = 2, pageIndex = 9, scrollOffsetY = 0, side = "right", chapterTitle = "Libro II", createdAtMillis = 1800L)
                ),
              highlights =
                listOf(
                  com.example.data.drive.SyncedHighlight("hl-2", spineIndex = 2, chapterTitle = "Libro II", quote = "Arrakis", note = "", color = "blue", createdAtMillis = 1900L)
                ),
            ),
            SyncedBook(
              syncKey = keyRemoteOnly,
              title = "Fundación",
              author = "Isaac Asimov",
              publisher = "Nova",
              epubDriveFileName = "../malicious.epub",
            ),
          ),
        globalReaderSettings = SyncedReaderSettings(fontSizeSp = 21f),
        eInkMode = true,
      )

    val merged = DriveSyncMerger.mergeSnapshots(local, remote, nowMillis = 3000L)

    assertEquals(3000L, merged.updatedAtMillis)
    assertEquals(listOf("Debolsillo", "Minotauro", "Nova"), merged.publishers)
    assertEquals(3, merged.books.size)
    assertEquals(21f, merged.globalReaderSettings?.fontSizeSp)
    assertEquals(true, merged.eInkMode)

    val mergedDune = merged.books.first { it.syncKey == keyDune }
    assertEquals(240, mergedDune.currentPage)
    assertEquals("", mergedDune.coverUrl) // unsafe javascript: URL stripped
    assertEquals(validSha, mergedDune.epubSha256)
    assertEquals("epub_$validSha.epub", mergedDune.epubDriveFileName)
    assertEquals(2, mergedDune.chapters.size)
    assertTrue(mergedDune.chapters[0].isDone) // union of done status
    assertTrue(mergedDune.chapters[1].isDone)
    assertEquals(1, mergedDune.chapters[0].epubSpineIndex) // EPUB spine link preserved
    assertEquals(2, mergedDune.bookmarks.size) // union of bookmarks from both devices
    assertEquals(2, mergedDune.highlights.size) // union of highlights from both devices

    val mergedFundacion = merged.books.first { it.syncKey == keyRemoteOnly }
    assertNull(mergedFundacion.epubDriveFileName) // traversal filename rejected
  }
}
