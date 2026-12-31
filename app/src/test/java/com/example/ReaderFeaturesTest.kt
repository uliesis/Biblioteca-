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

  @Test
  fun `EPUB WebView interception allows data URIs for loadDataWithBaseURL and blocks external hosts`() {
    // Chromium loads loadDataWithBaseURL HTML via data:text/html;charset=utf-8;base64,... with null host
    val dataDoc =
      com.example.ui.reader.resolveEpubWebResource(
        scheme = "data",
        host = null,
        encodedPath = null,
        readResource = { null },
      )
    org.junit.Assert.assertNull(dataDoc)

    val aboutBlank =
      com.example.ui.reader.resolveEpubWebResource(
        scheme = "about",
        host = null,
        encodedPath = "blank",
        readResource = { null },
      )
    org.junit.Assert.assertNull(aboutBlank)

    // Virtual host serves URL-decoded internal EPUB assets
    var requestedPath: String? = null
    val internalImage =
      com.example.ui.reader.resolveEpubWebResource(
        scheme = "https",
        host = EpubHtmlRenderer.VIRTUAL_HOST,
        encodedPath = "/OEBPS/Images/Cap%201.jpg",
        readResource = { path ->
          requestedPath = path
          byteArrayOf(1, 2, 3)
        },
      )
    assertEquals("OEBPS/Images/Cap 1.jpg", requestedPath)
    org.junit.Assert.assertNotNull(internalImage)

    // External hosts remain blocked
    val external =
      com.example.ui.reader.resolveEpubWebResource(
        scheme = "https",
        host = "example.com",
        encodedPath = "/tracker.png",
        readResource = { byteArrayOf(9) },
      )
    org.junit.Assert.assertNotNull(external)

    // Bundled reader fonts are served offline from the virtual font prefix
    var requestedFont: String? = null
    val fontResp =
      com.example.ui.reader.resolveEpubWebResource(
        scheme = "https",
        host = EpubHtmlRenderer.VIRTUAL_HOST,
        encodedPath = "/${EpubHtmlRenderer.VIRTUAL_FONT_PREFIX}lora.ttf",
        readResource = { null },
        readFont = { name ->
          requestedFont = name
          byteArrayOf(0, 1, 0, 0)
        },
      )
    assertEquals("lora.ttf", requestedFont)
    org.junit.Assert.assertNotNull(fontResp)
  }

  @Test
  fun `paged mode uses column-free vertical line-snapped page slicing without permanent perspective and includes tap zones`() {
    val sampleHtml = "<html><body><h1>Cap 1</h1><p>Contenido de prueba.</p></body></html>"
    val html =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = sampleHtml,
        settings =
          ReaderSettings(
            navigationMode = ReaderNavigationMode.PAGED,
            fontFamily = com.example.domain.model.ReaderFontFamily.SANS_SERIF,
          ),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = false,
      )

    // Column-free vertical slicing avoids Android WebView CSS multi-column blank-page bugs
    assertTrue(html.contains("computePageSlices"))
    assertTrue(html.contains("winEl.scrollTop = Math.max(0, Math.floor(s.start));"))
    assertFalse(html.contains("column-width"))
    assertFalse(html.contains("columnWidth"))
    assertFalse(html.contains("column-fill"))
    val stageRule = html.substringAfter("#page-stage {").substringBefore("}")
    assertFalse(stageRule.contains("perspective:"))

    // 3-zone tap bridge & scroll-step helpers
    assertTrue(html.contains("onReaderTapZone"))
    assertTrue(html.contains("window.biblitecaScrollPageDown"))
    assertTrue(html.contains("window.biblitecaScrollPageUp"))

    // Selected bundled font-face is embedded
    assertTrue(html.contains("BiblitecaInter"))
    assertTrue(html.contains("${EpubHtmlRenderer.VIRTUAL_FONT_PREFIX}inter.ttf"))

    // Publisher font mode does not force !important font-family override
    val publisherHtml =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = sampleHtml,
        settings = ReaderSettings(fontFamily = com.example.domain.model.ReaderFontFamily.PUBLISHER),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
      )
    assertFalse(publisherHtml.contains("@font-face"))
  }

  @Test
  fun `GoogleDriveAuthManager formats actionable OAuth error messages for SHA-1 and cancellation`() {
    val devErr =
      com.example.data.drive.GoogleDriveAuthManager.formatGoogleAuthError(
        statusCode = 10,
        rawMessage = "10: ",
      )
    assertTrue(devErr.contains("com.biblioteca.uliesis"))
    assertTrue(devErr.contains("SHA-1"))

    val cancelErr =
      com.example.data.drive.GoogleDriveAuthManager.formatGoogleAuthError(
        statusCode = 16,
        rawMessage = null,
      )
    assertTrue(cancelErr.contains("16"))
    assertTrue(cancelErr.contains("SHA-1"))
  }
}
