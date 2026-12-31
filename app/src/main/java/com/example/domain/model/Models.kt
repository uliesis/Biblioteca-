package com.example.domain.model

import com.example.data.local.Book
import com.example.data.local.Chapter

enum class AppLanguage(val code: String) {
  ES("es"),
  EN("en");

  companion object {
    fun fromCode(code: String?): AppLanguage =
      entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ES
  }
}

enum class CollectionFilter {
  HIDE_READ,
  ONLY_READ,
  SHOW_ALL,
}

enum class ReaderTheme(val key: String) {
  LIGHT("light"),
  SEPIA("sepia"),
  DARK("dark");

  companion object {
    fun fromKey(key: String?): ReaderTheme =
      entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: LIGHT
  }
}

enum class ReaderNavigationMode(val key: String) {
  SCROLL("scroll"),
  PAGED("paged");

  companion object {
    fun fromKey(key: String?): ReaderNavigationMode =
      entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SCROLL
  }
}

enum class ReaderFontFamily(val key: String) {
  LITERATA("literata"),
  SERIF("serif"),
  LITERARY("literary"),
  SANS_SERIF("sans_serif"),
  MONO("mono"),
  PUBLISHER("publisher");

  companion object {
    fun fromKey(key: String?): ReaderFontFamily =
      entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: LITERATA
  }
}

enum class ReaderTextAlign(val key: String) {
  DEFAULT("default"),
  JUSTIFY("justify"),
  LEFT("left");

  companion object {
    fun fromKey(key: String?): ReaderTextAlign =
      entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DEFAULT
  }
}

enum class HighlightColor(val key: String, val cssHex: String, val argb: Long) {
  YELLOW("yellow", "rgba(253, 216, 53, 0.42)", 0xFFFBC02DL),
  ORANGE("orange", "rgba(255, 112, 67, 0.36)", 0xFFFF7043L),
  GREEN("green", "rgba(139, 195, 74, 0.38)", 0xFF8BC34AL),
  BLUE("blue", "rgba(38, 198, 218, 0.38)", 0xFF26C6DAL);

  companion object {
    fun fromKey(key: String?): HighlightColor =
      entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: YELLOW
  }
}

data class ReaderHighlight(
  val id: String,
  val spineIndex: Int,
  val chapterTitle: String = "",
  val quote: String,
  val note: String = "",
  val color: HighlightColor = HighlightColor.YELLOW,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

data class BookSearchResult(
  val spineIndex: Int,
  val chapterTitle: String,
  val snippet: String,
  val query: String,
)

data class ReaderSettings(
  val fontSizeSp: Float = 18f,
  val lineHeight: Float = 1.65f,
  val horizontalMarginDp: Int = 20,
  val theme: ReaderTheme = ReaderTheme.LIGHT,
  val navigationMode: ReaderNavigationMode = ReaderNavigationMode.SCROLL,
  val fontFamily: ReaderFontFamily = ReaderFontFamily.LITERATA,
  val textAlign: ReaderTextAlign = ReaderTextAlign.DEFAULT,
  val brightness: Float = -1f,
  val keepScreenOn: Boolean = false,
  val twoPageLandscape: Boolean = true,
)

enum class BookmarkSide(val key: String) {
  SINGLE("single"),
  LEFT("left"),
  RIGHT("right");

  companion object {
    fun fromKey(key: String?): BookmarkSide =
      entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SINGLE
  }
}

data class ReaderBookmark(
  val id: String,
  val spineIndex: Int,
  val pageIndex: Int,
  val scrollOffsetY: Int,
  val side: BookmarkSide = BookmarkSide.SINGLE,
  val chapterTitle: String = "",
  val createdAtMillis: Long = System.currentTimeMillis(),
)

data class ReaderPosition(
  val spineIndex: Int = 0,
  val scrollOffsetY: Int = 0,
  val pageIndex: Int = 0,
  val anchor: String? = null,
) {
  fun serialize(): String = "$spineIndex|$scrollOffsetY|$pageIndex|${anchor.orEmpty()}"

  companion object {
    fun parse(raw: String?): ReaderPosition? {
      if (raw.isNullOrBlank()) return null
      val parts = raw.split("|", limit = 4)
      if (parts.isEmpty()) return null
      return ReaderPosition(
        spineIndex = parts.getOrNull(0)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
        scrollOffsetY = parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
        pageIndex = parts.getOrNull(2)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
        anchor = parts.getOrNull(3)?.takeIf { it.isNotBlank() },
      )
    }
  }
}

data class BookProgress(
  val percent: Int,
  val completedChapters: Int,
  val totalChapters: Int,
  val nextChapter: Chapter?,
  val usesChapters: Boolean,
) {
  val fraction: Float get() = (percent / 100f).coerceIn(0f, 1f)
}

data class BookWithProgress(
  val book: Book,
  val chapters: List<Chapter>,
  val progress: BookProgress,
)

data class SeriesNode(
  val name: String,
  val isNoSeries: Boolean,
  val books: List<BookWithProgress>,
)

data class PublisherNode(
  val name: String,
  val seriesList: List<SeriesNode>,
  val totalBooks: Int,
)

data class OpenLibraryCandidate(
  val key: String,
  val title: String,
  val author: String,
  val publisher: String,
  val pages: Int?,
  val year: Int?,
  val isbn: String,
  val coverUrl: String,
)

data class EpubChapterEntry(
  val order: Int,
  val title: String,
  val href: String,
  val anchor: String?,
  val spineIndex: Int,
)

data class EpubSpineItem(
  val spineIndex: Int,
  val href: String,
  val mediaType: String,
  val title: String,
)

data class EpubBookMetadata(
  val title: String?,
  val author: String?,
  val tocEntries: List<EpubChapterEntry>,
  val spineItems: List<EpubSpineItem>,
  val hasToc: Boolean,
)
