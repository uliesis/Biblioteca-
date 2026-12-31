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
  fun `highlight serialization round trips quotes, notes, and colors faithfully`() {
    val input =
      listOf(
        com.example.domain.model.ReaderHighlight(
          id = "hl-1",
          spineIndex = 2,
          chapterTitle = "Capítulo 3",
          quote = "El baile de Navidad",
          note = "Escena clave",
          color = com.example.domain.model.HighlightColor.GREEN,
          createdAtMillis = 500L,
        ),
        com.example.domain.model.ReaderHighlight(
          id = "hl-2",
          spineIndex = 4,
          chapterTitle = "Capítulo 5",
          quote = "Una prueba inesperada",
          note = "",
          color = com.example.domain.model.HighlightColor.ORANGE,
          createdAtMillis = 900L,
        ),
      )

    val json = PreferencesStore.serializeHighlights(input)
    val restored = PreferencesStore.deserializeHighlights(json)

    assertEquals(input, restored)
  }

  @Test
  fun `EpubHtmlRenderer emits interactive finger-following paper curl, anti-clipping rules, footer, and highlights`() {
    val sampleHtml = "<html><body><h1>Cap 1</h1><p>Texto de ejemplo para el lector.</p></body></html>"
    val hl =
      com.example.domain.model.ReaderHighlight(
        id = "hl-1",
        spineIndex = 0,
        quote = "Texto de ejemplo",
        color = com.example.domain.model.HighlightColor.YELLOW,
      )

    val portraitPaged =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = sampleHtml,
        settings =
          ReaderSettings(
            navigationMode = ReaderNavigationMode.PAGED,
            textAlign = com.example.domain.model.ReaderTextAlign.LEFT,
          ),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = false,
        highlights = listOf(hl),
        bookProgressPercent = 42,
      )
    assertTrue(portraitPaged.contains("var isSpread = false;"))
    assertTrue(portraitPaged.contains("slide-sheet-inner"))
    assertTrue(portraitPaged.contains("slide-edge-shadow"))
    assertTrue(portraitPaged.contains("mountSlideShell"))
    assertTrue(portraitPaged.contains("#curl-overlay"))
    assertTrue(portraitPaged.contains("renderPaperFold"))
    assertTrue(portraitPaged.contains("translate3d("))
    assertTrue(portraitPaged.contains("display: flow-root !important;"))
    assertTrue(portraitPaged.contains("'boundary'"))
    assertTrue(portraitPaged.contains("'busy'"))
    assertTrue(portraitPaged.contains("touchmove"))
    assertTrue(portraitPaged.contains("viewport-fit=cover"))
    assertTrue(portraitPaged.contains("-webkit-text-size-adjust: 100%"))
    assertTrue(portraitPaged.contains("ResizeObserver"))
    assertTrue(portraitPaged.contains("#page-footer"))
    assertTrue(portraitPaged.contains("onTextSelected"))
    assertTrue(portraitPaged.contains("onPagePreviewsReady"))
    assertTrue(portraitPaged.contains("text-align: left !important;"))
    assertTrue(portraitPaged.contains("Texto de ejemplo"))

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
    assertTrue(html.contains("contentEl.style.transform = 'translateY(-' + safeStart + 'px)';"))
    assertTrue(html.contains("var safeStart = Math.max(0, Math.floor(s.start));"))
    assertTrue(html.contains("var GLYPH_PAD = 4;"))
    assertTrue(html.contains("cutY = Math.round((lastSafeBottom + b.top) * 0.5);"))
    assertFalse(html.contains("extraPad"))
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

  @Test
  fun `bookPercentForChapterPage computes global book percentage and negative initialPageIndex starts at last page`() {
    val spineItems =
      (0 until 4).map { idx ->
        com.example.domain.model.EpubSpineItem(
          spineIndex = idx,
          href = "ch$idx.xhtml",
          mediaType = "application/xhtml+xml",
          title = "Cap ${idx + 1}",
        )
      }
    val state =
      EpubReaderUiState(
        spineItems = spineItems,
        spineCharWeights = listOf(100, 100, 100, 100),
        currentSpineIndex = 1,
        currentPageIndex = 0,
        totalPagesInChapter = 4,
      )
    // Chapter 1 (0-indexed) spans 25%..50%; page 0 of 4 -> 31%, page 3 of 4 -> 50%
    assertEquals(31, state.bookPercentForChapterPage(0))
    assertEquals(38, state.bookPercentForChapterPage(1))
    assertEquals(44, state.bookPercentForChapterPage(2))
    assertEquals(50, state.bookPercentForChapterPage(3))

    val lastPageHtml =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = "<html><body><p>Fin del capítulo anterior.</p></body></html>",
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = -1,
        topSafeInsetDp = 42,
        bottomSafeInsetDp = 24,
      )
    assertTrue(lastPageHtml.contains("var initialPageRequested = -1;"))
    assertTrue(lastPageHtml.contains("var startAtLastPagePending = initialPageRequested < 0;"))
    // Notch-aware top padding (42 + 10 = 52px) & bottom padding (24 + 8 + 34 = 66px)
    assertTrue(lastPageHtml.contains("padding-top: 52px;"))
    assertTrue(lastPageHtml.contains("padding-bottom: 66px;"))
    assertTrue(lastPageHtml.contains("var baseTop = winEl.getBoundingClientRect().top;"))
    // Pure white background & clean solid carousel backdrop (no dimmed background text)
    assertTrue(lastPageHtml.contains("#FFFFFF"))
    assertTrue(lastPageHtml.contains("#F3F4F6"))
    assertFalse(lastPageHtml.contains("rgba(0, 0, 0, 0.50)"))
    assertTrue(lastPageHtml.contains("scale(1.22)"))
  }

  @Test
  fun `formatHighlightShareText formats quote, optional note, and book metadata cleanly`() {
    val full =
      com.example.ui.components.formatHighlightShareText(
        quote = "  No son nuestras habilidades las que muestran cómo somos.  ",
        note = "  Idea central del capítulo. ",
        bookTitle = "Harry Potter y la cámara secreta",
        author = "J. K. Rowling",
        chapterTitle = "Cap. 18",
        noteLabel = "Nota",
      )
    assertEquals(
      "«No son nuestras habilidades las que muestran cómo somos.»\n\n" +
        "Nota: Idea central del capítulo.\n\n" +
        "— Harry Potter y la cámara secreta · J. K. Rowling (Cap. 18)",
      full,
    )

    val quoteOnly =
      com.example.ui.components.formatHighlightShareText(
        quote = "Solo un pasaje destacado.",
        note = "   ",
        bookTitle = "Dune",
        author = "",
        chapterTitle = "",
        noteLabel = "Nota",
      )
    assertEquals("«Solo un pasaje destacado.»\n\n— Dune", quoteOnly)
    assertFalse(quoteOnly.contains("Nota:"))
    assertFalse(quoteOnly.contains("·"))
  }

  @Test
  fun `EPUB images normalize SVG wrappers, collapse relative paths, and detect image MIME types`() {
    assertEquals(
      "OEBPS/Images/cap22.jpg",
      com.example.data.epub.EpubParser.normalizeHref("OEBPS/Text/../Images/cap22.jpg"),
    )
    assertEquals("image/jpeg", com.example.data.epub.EpubParser.guessMimeType("Images/foto+1.jpg"))
    assertEquals("image/webp", com.example.data.epub.EpubParser.guessMimeType("Images/pic.webp"))
    assertEquals("image/avif", com.example.data.epub.EpubParser.guessMimeType("Images/pic.avif"))

    val svgXhtml =
      """
      <html><body>
        <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 600 900">
          <image width="600" height="900" xlink:href="../Images/cover.jpg"/>
        </svg>
      </body></html>
      """.trimIndent()
    val html =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = svgXhtml,
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = true,
      )
    assertTrue(html.contains("<img src=\"../Images/cover.jpg\" class=\"epub-svg-img\">"))
    assertTrue(html.contains("slide-sheet"))
    assertTrue(html.contains("slide-edge-shadow"))
    assertTrue(html.contains("window.biblitecaSetMiniCarousel"))
  }

  @Test
  fun `resolveCurrentChapterIndex focuses saved EPUB spine or first unfinished chapter`() {
    val chapters =
      listOf(
        com.example.data.local.Chapter(id = 1, bookId = 1, position = 1, title = "Cap 1", isDone = true, epubSpineIndex = 1),
        com.example.data.local.Chapter(id = 2, bookId = 1, position = 2, title = "Cap 2", isDone = true, epubSpineIndex = 3),
        com.example.data.local.Chapter(id = 3, bookId = 1, position = 3, title = "Cap 3", isDone = false, epubSpineIndex = 5),
        com.example.data.local.Chapter(id = 4, bookId = 1, position = 4, title = "Cap 4", isDone = false, epubSpineIndex = 7),
      )
    // Exact EPUB spine match
    assertEquals(
      3,
      com.example.ui.bookdetail.resolveCurrentChapterIndex(
        chapters,
        com.example.domain.model.ReaderPosition(spineIndex = 7, scrollOffsetY = 0, pageIndex = 2).serialize(),
      ),
    )
    // Fallback to first unfinished chapter when no saved position exists
    assertEquals(2, com.example.ui.bookdetail.resolveCurrentChapterIndex(chapters, null))
  }

  @Test
  fun `renderChapterHtml inlines EPUB images from relative paths svg picture object and css urls`() {
    val pngBytes =
      byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x00)
    val jpgBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
    val webpBytes = "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.US_ASCII)

    assertEquals("image/png", com.example.data.epub.EpubParser.sniffImageMimeType(pngBytes, "Images/wrong.jpg"))
    assertEquals("image/jpeg", com.example.data.epub.EpubParser.sniffImageMimeType(jpgBytes, "Images/noext"))
    assertEquals("image/webp", com.example.data.epub.EpubParser.sniffImageMimeType(webpBytes, "Images/pic.img"))

    val fakeZip: (String) -> Pair<String, ByteArray>? = { path ->
      when (path) {
        "OEBPS/Images/cover.jpg" -> "OEBPS/Images/cover.jpg" to jpgBytes
        "OEBPS/Images/ornament.png" -> "OEBPS/Images/ornament.png" to pngBytes
        "OEBPS/Images/banner.webp" -> "OEBPS/Images/banner.webp" to webpBytes
        "OEBPS/Images/diagram.img" -> "OEBPS/Images/diagram.img" to pngBytes
        else -> null
      }
    }

    val xhtml =
      """
      <html>
        <head><style>.orn { background-image: url('../Images/ornament.png'); }</style></head>
        <body>
          <svg:svg viewBox="0 0 100 100"><svg:image xlink:href="../Images/cover.jpg"/></svg:svg>
          <picture>
            <source srcset="../Images/banner.webp 2x"/>
            <img loading="lazy" alt="Banner"/>
          </picture>
          <object type="image/png" data="../Images/diagram.img">Diagram</object>
          <img data-src="../Images/ornament.png" width="100%" height="100%"/>
          <div style="background: url(../Images/cover.jpg) no-repeat"></div>
        </body>
      </html>
      """.trimIndent()

    val html =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = xhtml,
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        chapterHref = "OEBPS/Text/ch1.xhtml",
        resourceResolver = fakeZip,
      )

    assertTrue(html.contains("data:image/jpeg;base64,"))
    assertTrue(html.contains("data:image/png;base64,"))
    assertTrue(html.contains("data:image/webp;base64,"))
    assertTrue(!html.contains("loading=\"lazy\""))
    assertTrue(!html.contains("srcset="))
    assertTrue(!html.contains("width=\"100%\""))
    assertTrue(!html.contains("height=\"100%\""))
    assertTrue(html.contains("url(data:image/png;base64,"))
    assertTrue(html.contains("url(data:image/jpeg;base64,"))
    assertTrue(html.contains("img.decode"))
  }

  @Test
  fun `renderChapterHtml configures backward and forward cross-chapter entry folds and respects E-Ink mode`() {
    val backTurn =
      com.example.ui.reader.CrossChapterEntryTurn(
        direction = -1,
        fromLeftHtml = "<div><p>Inicio Cap 2</p><script>alert(1)</script></div>",
        fromRightHtml = "<div><p>Derecha Cap 2</p></div>",
        startProgress = 0.35f,
        fingerYFraction = 0.72f,
      )
    val spreadBackHtml =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = "<html><body><p>Final Cap 1</p></body></html>",
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = -1,
        isTwoPageSpread = true,
        eInkMode = false,
        hasPrevChapter = true,
        hasNextChapter = true,
        entryTurn = backTurn,
      )
    assertTrue(spreadBackHtml.contains("id=\"curl-overlay\" style=\"display:block;"))
    assertTrue(spreadBackHtml.contains("id=\"entry-under-left\""))
    assertTrue(spreadBackHtml.contains("id=\"entry-under-right\""))
    assertTrue(spreadBackHtml.contains("Inicio Cap 2"))
    assertTrue(!spreadBackHtml.contains("alert(1)"))
    assertTrue(spreadBackHtml.contains("var hasPrevChapter = true;"))
    assertTrue(spreadBackHtml.contains("var hasNextChapter = true;"))
    assertTrue(spreadBackHtml.contains("var entryTurnPending = true;"))
    assertTrue(spreadBackHtml.contains("var entryTurnDirection = -1;"))
    assertTrue(spreadBackHtml.contains("var entryStartProgress = 0.35;"))
    assertTrue(spreadBackHtml.contains("function startEntryBackwardTurn("))
    assertTrue(spreadBackHtml.contains("function beginBoundaryBackwardDragOverlay("))

    val forwardTurn =
      com.example.ui.reader.CrossChapterEntryTurn(
        direction = 1,
        fromLeftHtml = "<div><p>Final Cap 1</p></div>",
        fromRightHtml = "<div><p>Derecha Final Cap 1</p></div>",
        startProgress = 0.42f,
        fingerYFraction = 0.65f,
      )
    val forwardHtml =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = "<html><body><p>Inicio Cap 2</p></body></html>",
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = true,
        eInkMode = false,
        hasPrevChapter = true,
        hasNextChapter = true,
        entryTurn = forwardTurn,
      )
    assertTrue(forwardHtml.contains("id=\"curl-overlay\" style=\"display:block;"))
    assertTrue(forwardHtml.contains("Final Cap 1"))
    assertTrue(forwardHtml.contains("var entryTurnPending = true;"))
    assertTrue(forwardHtml.contains("var entryTurnDirection = 1;"))
    assertTrue(forwardHtml.contains("function startEntryForwardTurn("))
    assertTrue(forwardHtml.contains("function beginBoundaryForwardDragOverlay("))

    val eInkHtml =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = "<html><body><p>Final Cap 1</p></body></html>",
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = -1,
        isTwoPageSpread = false,
        eInkMode = true,
        hasPrevChapter = true,
        hasNextChapter = true,
        entryTurn = forwardTurn,
      )
    assertTrue(eInkHtml.contains("var entryTurnPending = false;"))
    assertTrue(eInkHtml.contains("<div id=\"curl-overlay\"></div>"))
  }

  @Test
  fun `renderChapterHtml serves large images via virtual entry URLs and handles self-closing XHTML head tags`() {
    val largeJpg =
      ByteArray(90 * 1024).apply {
        this[0] = 0xFF.toByte()
        this[1] = 0xD8.toByte()
        this[2] = 0xFF.toByte()
        this[3] = 0xE0.toByte()
      }
    val svgWrapperBytes =
      """<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 800 1200"><image width="800" height="1200" xlink:href="../Images/hi_res.jpg"/></svg>"""
        .toByteArray(Charsets.UTF_8)

    val fakeZip: (String) -> Pair<String, ByteArray>? = { path ->
      when (path) {
        "OEBPS/Images/hi_res.jpg" -> "OEBPS/Images/hi_res.jpg" to largeJpg
        "OEBPS/Images/cover_wrap.svg" -> "OEBPS/Images/cover_wrap.svg" to svgWrapperBytes
        else -> null
      }
    }

    val xhtml =
      """
      <?xml version="1.0" encoding="utf-8"?>
      <html>
        <head>
          <title/>
          <script src="unused.js"/>
          <style/>
        </head>
        <body>
          <p>Texto visible</p>
          <img src="../Images/hi_res.jpg"/>
          <img src="../Images/cover_wrap.svg"/>
        </body>
      </html>
      """.trimIndent()

    val html =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = xhtml,
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        chapterHref = "OEBPS/Text/cap2.xhtml",
        resourceResolver = fakeZip,
      )

    val expectedUrl = EpubHtmlRenderer.buildEntryAssetUrl("OEBPS/Images/hi_res.jpg")
    assertTrue(html.contains("Texto visible"))
    assertTrue(html.contains(expectedUrl))
    assertFalse(html.contains("cover_wrap.svg"))
    assertEquals(
      "https://bibliteca-epub.local/__bibliteca_doc__/4/OEBPS/Text/cap2.xhtml",
      EpubHtmlRenderer.buildDocumentUrl(4, "OEBPS/Text/cap2.xhtml"),
    )
  }

  @Test
  fun `Literata is default reader font, asset URLs keep slashes, SVG with background rect unwraps, and diagnostics helper is exposed`() {
    val defaults = ReaderSettings()
    assertEquals(com.example.domain.model.ReaderFontFamily.LITERATA, defaults.fontFamily)
    assertEquals(
      com.example.domain.model.ReaderFontFamily.LITERATA,
      com.example.domain.model.ReaderFontFamily.fromKey(null),
    )

    assertEquals(
      "https://bibliteca-epub.local/__bibliteca_entry__/OEBPS/Images/cover%201.jpg",
      EpubHtmlRenderer.buildEntryAssetUrl("OEBPS/Images/cover 1.jpg"),
    )

    val svgWithRectXhtml =
      """
      <html><body>
        <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 600 900">
          <rect width="600" height="900" fill="#ffffff"/>
          <image width="600" height="900" xlink:href="../Images/portada.jpg"/>
        </svg>
      </body></html>
      """.trimIndent()
    val html =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = svgWithRectXhtml,
        settings = defaults,
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
      )
    assertTrue(html.contains("BiblitecaLiterata"))
    assertTrue(html.contains("${EpubHtmlRenderer.VIRTUAL_FONT_PREFIX}literata.ttf"))
    assertTrue(html.contains("<img src=\"../Images/portada.jpg\" class=\"epub-svg-img\">"))
    assertTrue(html.contains("window.biblitecaGetImageDiagnostics"))
    assertTrue(html.contains("transform: none !important;"))
  }

  @Test
  fun `adjacent chapter previews populate boundary slide templates, uncollapseMediaAncestors runs, and touchmove checks cancelable`() {
    val prevHtml =
      EpubHtmlRenderer.extractChapterPreviewHtml(
        rawXhtml = "<html><body><div><p>Primero</p><p>Último párrafo anterior.</p></div></body></html>",
        chapterHref = "OEBPS/Text/cap21.xhtml",
        fromEnd = true,
        maxBlocks = 1,
      )
    val nextHtml =
      EpubHtmlRenderer.extractChapterPreviewHtml(
        rawXhtml = "<html><body><div><h1>Capítulo 22</h1><p>Segundo párrafo.</p></div></body></html>",
        chapterHref = "OEBPS/Text/cap22.xhtml",
        fromEnd = false,
        maxBlocks = 1,
      )
    assertTrue(prevHtml.contains("Último párrafo anterior."))
    assertFalse(prevHtml.contains("Primero"))
    assertTrue(nextHtml.contains("Capítulo 22"))
    assertFalse(nextHtml.contains("Segundo párrafo."))

    val rendered =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = "<html><body><p>Actual</p></body></html>",
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        hasPrevChapter = true,
        hasNextChapter = true,
        prevChapterPreviewHtml = prevHtml,
        nextChapterPreviewHtml = nextHtml,
      )
    assertTrue(rendered.contains("<template id=\"prev-chapter-preview\">$prevHtml</template>"))
    assertTrue(rendered.contains("<template id=\"next-chapter-preview\">$nextHtml</template>"))
    assertTrue(rendered.contains("buildAdjacentPreviewNode(false, stageW)"))
    assertTrue(rendered.contains("buildAdjacentPreviewNode(true, stageW)"))
    assertTrue(rendered.contains("uncollapseMediaAncestors(container)"))
    assertTrue(rendered.contains("if (e.cancelable) e.preventDefault();"))
    assertTrue(rendered.contains("parents: parents"))
  }

  @Test
  fun `renderChapterHtml completes boundary turn before swap and honors settled progress 1_0`() {
    val settledTurn =
      com.example.ui.reader.CrossChapterEntryTurn(
        direction = 1,
        fromLeftHtml = "<div data-preview-slot=\"1\"><p>Capítulo 22</p></div>",
        fromRightHtml = "",
        startProgress = 1.0f,
        fingerYFraction = 0.5f,
      )
    val rendered =
      EpubHtmlRenderer.renderChapterHtml(
        rawXhtml = "<html><body><p>Capítulo 22</p></body></html>",
        settings = ReaderSettings(navigationMode = ReaderNavigationMode.PAGED),
        initialAnchor = null,
        initialScrollY = 0,
        initialPageIndex = 0,
        isTwoPageSpread = false,
        eInkMode = false,
        hasPrevChapter = true,
        hasNextChapter = true,
        entryTurn = settledTurn,
      )
    assertTrue(rendered.contains("var entryStartProgress = 1.0;"))
    assertTrue(rendered.contains("function finishBoundaryTurnAndNavigate("))
    assertTrue(rendered.contains("function captureBoundaryPreviewSnapshot("))
    assertTrue(rendered.contains("if (entryStartProgress >= 0.99)"))
    assertTrue(rendered.contains("collectLineBands(winEl, el)"))
    assertTrue(rendered.contains("computePageSlices(winEl, el, maxPageHeight)"))
  }

  @Test
  fun `EInkDeviceDetector detects known E-Ink hardware and ignores standard phones`() {
    assertTrue(
      com.example.ui.theme.EInkDeviceDetector.isEInkDeviceSignature(
        manufacturer = "Bigme",
        brand = "Bigme",
        model = "B7",
        device = "B7",
        hardware = "mt8781",
        product = "Bigme_B7",
      )
    )
    assertTrue(
      com.example.ui.theme.EInkDeviceDetector.isEInkDeviceSignature(
        manufacturer = "ONYX",
        brand = "ONYX",
        model = "Palma",
        device = "Palma",
        hardware = "qcom",
        product = "BOOX_Palma",
      )
    )
    assertTrue(
      com.example.ui.theme.EInkDeviceDetector.isEInkDeviceSignature(
        manufacturer = "Hisense",
        brand = "Hisense",
        model = "A9",
        device = "HLTE556N",
        hardware = "qcom",
        product = "a9",
      )
    )
    assertTrue(
      com.example.ui.theme.EInkDeviceDetector.isEInkDeviceSignature(
        manufacturer = "PocketBook",
        brand = "PocketBook",
        model = "InkPad",
        device = "inkpad",
        hardware = "rk3566",
        product = "inkpad",
      )
    )
    assertTrue(
      com.example.ui.theme.EInkDeviceDetector.isEInkDeviceSignature(
        manufacturer = "Generic",
        brand = "Generic",
        model = "Reader",
        device = "reader",
        hardware = "soc",
        product = "reader",
        hasEpdIndicator = true,
      )
    )
    assertFalse(
      com.example.ui.theme.EInkDeviceDetector.isEInkDeviceSignature(
        manufacturer = "Google",
        brand = "google",
        model = "Pixel 9",
        device = "tokay",
        hardware = "tokay",
        product = "tokay",
        refreshRateHz = 60f,
      )
    )
    assertFalse(
      com.example.ui.theme.EInkDeviceDetector.isEInkDeviceSignature(
        manufacturer = "Samsung",
        brand = "samsung",
        model = "SM-S928B",
        device = "e3q",
        hardware = "qcom",
        product = "e3qxxx",
        refreshRateHz = 120f,
      )
    )
    assertFalse(
      com.example.ui.theme.EInkDeviceDetector.isEInkDeviceSignature(
        manufacturer = "Hisense",
        brand = "Hisense",
        model = "U965",
        device = "u965",
        hardware = "mt6761",
        product = "u965",
        refreshRateHz = 60f,
      )
    )
  }
}
