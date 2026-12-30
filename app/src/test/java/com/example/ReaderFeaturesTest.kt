package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.local.PreferencesStore
import com.example.domain.model.BookmarkSide
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTheme
import com.example.ui.reader.EpubHtmlRenderer
import com.example.ui.reader.EpubReaderUiState
import com.example.ui.settings.SettingsUiState
import com.example.ui.theme.EInkColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderFeaturesTest {

  @Test
  fun `twoPageLandscape is enabled by default and only activates in landscape paged mode`() {
    val defaults = ReaderSettings()
    assertTrue(defaults.twoPageLandscape)

    // Scroll mode in landscape must NOT activate two-page spread
    val scrollLandscape =
      EpubReaderUiState(
        settings = defaults.copy(navigationMode = ReaderNavigationMode.SCROLL, twoPageLandscape = true),
        isLandscape = true,
      )
    assertFalse(scrollLandscape.isTwoPageSpreadActive)

    // Paged mode in landscape with setting ON activates two-page spread
    val pagedLandscape =
      EpubReaderUiState(
        settings = defaults.copy(navigationMode = ReaderNavigationMode.PAGED, twoPageLandscape = true),
        isLandscape = true,
      )
    assertTrue(pagedLandscape.isTwoPageSpreadActive)

    // Paged mode in landscape with setting OFF stays single page
    val pagedLandscapeDisabled =
      EpubReaderUiState(
        settings = defaults.copy(navigationMode = ReaderNavigationMode.PAGED, twoPageLandscape = false),
        isLandscape = true,
      )
    assertFalse(pagedLandscapeDisabled.isTwoPageSpreadActive)

    // Paged mode in portrait stays single page
    val pagedPortrait =
      EpubReaderUiState(
        settings = defaults.copy(navigationMode = ReaderNavigationMode.PAGED, twoPageLandscape = true),
        isLandscape = false,
      )
    assertFalse(pagedPortrait.isTwoPageSpreadActive)
  }

  @Test
  fun `spread bookmark matching distinguishes left and right visible pages independently`() {
    val leftBm =
      ReaderBookmark(
        id = "bm-left",
        spineIndex = 1,
        pageIndex = 2,
        scrollOffsetY = 0,
        side = BookmarkSide.LEFT,
        chapterTitle = "Capítulo 2",
      )
    val rightBm =
      ReaderBookmark(
        id = "bm-right",
        spineIndex = 1,
        pageIndex = 3,
        scrollOffsetY = 0,
        side = BookmarkSide.RIGHT,
        chapterTitle = "Capítulo 2",
      )

    val stateWithRightOnly =
      EpubReaderUiState(
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED, twoPageLandscape = true),
        isLandscape = true,
        currentSpineIndex = 1,
        currentPageIndex = 2,
        totalPagesInChapter = 6,
        bookmarks = listOf(rightBm),
      )
    assertFalse(stateWithRightOnly.isLeftBookmarkActive)
    assertTrue(stateWithRightOnly.isRightBookmarkActive)

    val stateWithBoth = stateWithRightOnly.copy(bookmarks = listOf(leftBm, rightBm))
    assertTrue(stateWithBoth.isLeftBookmarkActive)
    assertTrue(stateWithBoth.isRightBookmarkActive)
  }

  @Test
  fun `bookmark serialization round trips multiple bookmarks faithfully`() {
    val input =
      listOf(
        ReaderBookmark("id-1", spineIndex = 0, pageIndex = 1, scrollOffsetY = 0, side = BookmarkSide.SINGLE, chapterTitle = "Prólogo", createdAtMillis = 100L),
        ReaderBookmark("id-2", spineIndex = 2, pageIndex = 5, scrollOffsetY = 0, side = BookmarkSide.RIGHT, chapterTitle = "Capítulo 2", createdAtMillis = 200L),
      )

    val json = PreferencesStore.serializeBookmarks(input)
    val restored = PreferencesStore.deserializeBookmarks(json)

    assertEquals(input, restored)
  }

  @Test
  fun `EpubHtmlRenderer emits 3D flip with mirror back in portrait and two-page spread in landscape`() {
    val sampleHtml = "<html><body><h1>Cap 1</h1><p>Texto de ejemplo.</p></body></html>"

    val portraitPaged =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = sampleHtml,
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = false,
      )
    assertTrue(portraitPaged.contains("var isSpread = false;"))
    assertTrue(portraitPaged.contains("sheet-mirror-inner"))
    assertTrue(portraitPaged.contains("rotateY(-180deg)"))

    val landscapeSpread =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = sampleHtml,
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED, twoPageLandscape = true),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = true,
      )
    assertTrue(landscapeSpread.contains("var isSpread = true;"))
    assertTrue(landscapeSpread.contains("display: block;"))
    assertTrue(landscapeSpread.contains("static-half"))

    val scrollMode =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = sampleHtml,
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.SCROLL, twoPageLandscape = true),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = true,
      )
    assertTrue(scrollMode.contains("var isPaged = false;"))
    assertTrue(scrollMode.contains("var isSpread = false;"))
  }

  @Test
  fun `E-Ink mode defaults to off, uses monochrome palette, and disables reader animations without altering page colors`() {
    assertFalse(SettingsUiState().eInkMode)
    assertFalse(EpubReaderUiState().eInkMode)

    assertEquals(Color(0xFFFFFFFF), EInkColorScheme.background)
    assertEquals(Color(0xFF000000), EInkColorScheme.onBackground)
    assertEquals(Color(0xFF000000), EInkColorScheme.primary)
    assertEquals(Color(0xFF000000), EInkColorScheme.outline)

    val sampleHtml = "<html><body><h1>Cap 1</h1><p>Texto con color.</p><img src=\"cover.jpg\"/></body></html>"
    val sepiaEInkHtml =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = sampleHtml,
        settings = ReaderSettings(theme = ReaderTheme.SEPIA, navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = false,
        eInkMode = true,
      )
    assertTrue(sepiaEInkHtml.contains("var isEInk = true;"))
    assertTrue(sepiaEInkHtml.contains("onEInkRefresh()"))
    assertTrue(sepiaEInkHtml.contains("transition: none !important;"))
    // Sepia book page background stays untouched (no grayscale filter forced on pages/images)
    assertTrue(sepiaEInkHtml.contains("#F3E8D2"))
    assertFalse(sepiaEInkHtml.contains("grayscale("))
  }
}
