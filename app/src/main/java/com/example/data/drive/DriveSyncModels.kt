package com.example.data.drive

import com.squareup.moshi.JsonClass
import java.text.Normalizer

@JsonClass(generateAdapter = true)
data class DriveLibrarySnapshot(
  val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
  val updatedAtMillis: Long = 0L,
  val publishers: List<String> = emptyList(),
  val books: List<SyncedBook> = emptyList(),
  val globalReaderSettings: SyncedReaderSettings? = null,
  val eInkMode: Boolean? = null,
) {
  companion object {
    const val CURRENT_SCHEMA_VERSION = 1
    const val SNAPSHOT_FILE_NAME = "bibliteca_snapshot_v1.json"
  }
}

@JsonClass(generateAdapter = true)
data class SyncedBook(
  val syncKey: String,
  val title: String,
  val author: String = "",
  val publisher: String = "Otra",
  val series: String = "",
  val seriesOrder: Double? = null,
  val format: String = "digital",
  val ownership: String = "tengo",
  val readingStatus: String = "pendiente",
  val pages: Int? = null,
  val currentPage: Int = 0,
  val rating: Float? = null,
  val notes: String = "",
  val readDate: String? = null,
  val coverUrl: String = "",
  val isbn: String = "",
  val year: Int? = null,
  val epubFileName: String? = null,
  val epubSha256: String? = null,
  val epubDriveFileName: String? = null,
  val epubLinkedAt: Long? = null,
  val lastReadPosition: String? = null,
  val chapters: List<SyncedChapter> = emptyList(),
  val bookmarks: List<SyncedBookmark> = emptyList(),
  val highlights: List<SyncedHighlight> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class SyncedChapter(
  val position: Int,
  val title: String,
  val isDone: Boolean = false,
  val epubHref: String? = null,
  val epubAnchor: String? = null,
  val epubSpineIndex: Int? = null,
)

@JsonClass(generateAdapter = true)
data class SyncedBookmark(
  val id: String,
  val spineIndex: Int,
  val pageIndex: Int,
  val scrollOffsetY: Int,
  val side: String,
  val chapterTitle: String,
  val createdAtMillis: Long,
)

@JsonClass(generateAdapter = true)
data class SyncedHighlight(
  val id: String,
  val spineIndex: Int,
  val chapterTitle: String = "",
  val quote: String,
  val note: String = "",
  val color: String = "yellow",
  val createdAtMillis: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class SyncedReaderSettings(
  val fontSizeSp: Float = 18f,
  val lineHeight: Float = 1.65f,
  val horizontalMarginDp: Int = 20,
  val theme: String = "light",
  val navigationMode: String = "scroll",
  val fontFamily: String = "serif",
  val textAlign: String = "default",
  val brightness: Float = -1f,
  val keepScreenOn: Boolean = false,
  val twoPageLandscape: Boolean = true,
)

@JsonClass(generateAdapter = true)
internal data class DriveFilesListResponse(
  val nextPageToken: String? = null,
  val files: List<DriveFileEntry> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class DriveFileEntry(
  val id: String,
  val name: String,
  val size: String? = null,
  val modifiedTime: String? = null,
)

@JsonClass(generateAdapter = true)
internal data class DriveFileCreateMetadata(
  val name: String,
  val parents: List<String>,
)

@JsonClass(generateAdapter = true)
internal data class DriveFileIdResponse(
  val id: String,
)

data class DriveSyncSummary(
  val totalBooks: Int,
  val uploadedEpubs: Int,
  val downloadedEpubs: Int,
  val syncedAtMillis: Long,
)

object DriveSyncKeyUtil {
  private val SAFE_EPUB_DRIVE_NAME = Regex("^epub_[0-9a-f]{64}\\.epub$")
  private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val NON_ALNUM = Regex("[^a-z0-9]+")

  /**
   * Produces a deterministic, cross-device identifier for a book so books created independently
   * on two devices match cleanly during bi-directional merge.
   */
  fun computeSyncKey(title: String, author: String, isbn: String): String {
    val cleanIsbn = isbn.uppercase().filter { it.isDigit() || it == 'X' }
    if (cleanIsbn.length >= 10) {
      return "isbn:$cleanIsbn"
    }
    val normTitle = normalizeToken(title)
    val normAuthor = normalizeToken(author)
    return "ta:$normTitle|$normAuthor"
  }

  fun driveEpubFileNameForSha256(sha256Hex: String): String =
    "epub_${sha256Hex.lowercase()}.epub"

  fun isSafeDriveEpubName(name: String?): Boolean =
    !name.isNullOrBlank() && SAFE_EPUB_DRIVE_NAME.matches(name)

  fun sanitizeCoverUrl(url: String?): String {
    val trimmed = url?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    val lower = trimmed.lowercase()
    return if (lower.startsWith("https://") || lower.startsWith("http://")) trimmed else ""
  }

  private fun normalizeToken(raw: String): String {
    val decomposed = Normalizer.normalize(raw.trim().lowercase(), Normalizer.Form.NFD)
    val stripped = COMBINING_MARKS.replace(decomposed, "")
    return NON_ALNUM.replace(stripped, " ").trim().replace(" ", "_")
  }
}
