package com.example.ui.reader

import com.example.data.epub.EpubParser
import com.example.domain.model.ReaderFontFamily
import com.example.domain.model.ReaderHighlight
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTextAlign
import com.example.domain.model.ReaderTheme
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/**
 * Snapshot of the outgoing page(s) used to animate a seamless cross-chapter page turn
 * (both forward and backward) without any blank frame while the adjacent chapter loads.
 */
data class CrossChapterEntryTurn(
  val direction: Int, // 1 = forward to next chapter, -1 = backward to previous chapter
  val fromLeftHtml: String,
  val fromRightHtml: String = "",
  val startProgress: Float = 0f,
  val fingerYFraction: Float = 0.78f,
)

/**
 * Wraps raw EPUB XHTML content with readable CSS, offline bundled fonts, theme colors,
 * column-free vertical line-snapped pagination positioned via sub-pixel `translateY` (zero
 * top/bottom line slicing, zero scrollTop clamping, zero ResizeObserver loops), subtle footer,
 * persistent `<mark>` highlights, live text-selection bridge, full-page preview extraction, and
 * interactive finger-following 3D book-leaf page turns (forward & backward across chapters).
 */
object EpubHtmlRenderer {
  const val VIRTUAL_HOST = "bibliteca-epub.local"
  const val VIRTUAL_FONT_PREFIX = "__bibliteca_fonts__/"
  const val VIRTUAL_DOC_PREFIX = "__bibliteca_doc__/"
  const val VIRTUAL_ENTRY_PREFIX = "__bibliteca_entry__/"
  // Inline small assets for instant zero-latency decode; serve larger artwork via shouldInterceptRequest
  // so chapter HTML stays lightweight and avoids Chromium loadDataWithBaseURL size ceilings.
  private const val MAX_INLINE_IMAGE_BYTES = 64 * 1024 // 64 KB
  private const val MAX_INLINE_CHAPTER_BYTES = 384 * 1024 // 384 KB
  private val CSS_URL_REGEX = Regex("""url\(\s*(['"]?)([^'")]+)\1\s*\)""", RegexOption.IGNORE_CASE)
  private val SCRIPT_TAG_REGEX =
    Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE)
  private val SELF_CLOSING_RAWTEXT_REGEX =
    Regex("""<(title|script|style|textarea)\b([^>]*?)\s*/>""", RegexOption.IGNORE_CASE)
  private val XML_PI_REGEX = Regex("""^\s*<\?xml[^?]*\?>\s*""", RegexOption.IGNORE_CASE)
  private val IMAGE_EXTENSIONS =
    setOf("jpg", "jpeg", "jfif", "png", "gif", "webp", "svg", "svgz", "bmp", "avif")

  fun buildBaseUrl(chapterHref: String): String {
    val dir = chapterHref.substringBeforeLast('/', "")
    return if (dir.isBlank()) "https://$VIRTUAL_HOST/" else "https://$VIRTUAL_HOST/$dir/"
  }

  /**
   * Builds a genuine HTTPS document URL loaded via `WebView.loadUrl(...)` and served by
   * `shouldInterceptRequest`, eliminating Chromium's 2 MB `loadDataWithBaseURL` limit while
   * keeping relative `<link>` stylesheet resolution anchored to [chapterHref].
   */
  fun buildDocumentUrl(generation: Int, chapterHref: String): String {
    val cleanHref = EpubParser.normalizeHref(chapterHref).ifBlank { "chapter.xhtml" }
    val encodedSegments =
      cleanHref.split('/').filter { it.isNotEmpty() }.joinToString("/") { seg ->
        URLEncoder.encode(seg, StandardCharsets.UTF_8.name()).replace("+", "%20")
      }
    return "https://$VIRTUAL_HOST/$VIRTUAL_DOC_PREFIX$generation/$encodedSegments"
  }

  fun buildEntryAssetUrl(entryPath: String): String {
    val cleanPath = EpubParser.normalizeHref(entryPath)
    val encodedSegments =
      cleanPath.split('/').filter { it.isNotEmpty() }.joinToString("/") { seg ->
        URLEncoder.encode(seg, StandardCharsets.UTF_8.name()).replace("+", "%20")
      }
    return "https://$VIRTUAL_HOST/$VIRTUAL_ENTRY_PREFIX$encodedSegments"
  }

  fun renderChapterHtml(
    rawXhtml: String,
    settings: ReaderSettings,
    initialAnchor: String?,
    initialScrollY: Int,
    initialPageIndex: Int,
    isTwoPageSpread: Boolean = false,
    eInkMode: Boolean = false,
    highlights: List<ReaderHighlight> = emptyList(),
    bookProgressPercent: Int = 0,
    footerPagesLeftSingular: String = "Queda 1 página en el capítulo",
    footerPagesLeftPlural: String = "Quedan %1\$d páginas en el capítulo",
    footerLastPageLabel: String = "Última página del capítulo",
    initialSearchQuote: String? = null,
    topSafeInsetDp: Int = 32,
    bottomSafeInsetDp: Int = 16,
    chapterHref: String = "",
    resourceResolver: ((String) -> Pair<String, ByteArray>?)? = null,
    hasPrevChapter: Boolean = false,
    hasNextChapter: Boolean = false,
    entryTurn: CrossChapterEntryTurn? = null,
    prevChapterPreviewHtml: String = "",
    nextChapterPreviewHtml: String = "",
  ): String {
    val (bgColor, textColor, linkColor) =
      when (settings.theme) {
        ReaderTheme.LIGHT -> Triple("#FFFFFF", "#1E1D1A", "#1B4D43")
        ReaderTheme.SEPIA -> Triple("#F3E8D2", "#3A2C1D", "#8A4322")
        ReaderTheme.DARK -> Triple("#151412", "#E6E0D6", "#89D0C2")
      }
    val carouselBackdropColor =
      when (settings.theme) {
        ReaderTheme.DARK -> "#0B0A09"
        ReaderTheme.SEPIA -> "#E6D9C0"
        ReaderTheme.LIGHT -> "#F3F4F6"
      }
    val carouselCardBorderColor =
      when (settings.theme) {
        ReaderTheme.DARK -> "rgba(255,255,255,0.12)"
        ReaderTheme.SEPIA -> "rgba(58,44,29,0.14)"
        ReaderTheme.LIGHT -> "rgba(0,0,0,0.08)"
      }
    val spineDarkColor =
      when (settings.theme) {
        ReaderTheme.DARK -> "rgba(0,0,0,0.55)"
        ReaderTheme.SEPIA -> "rgba(62,40,18,0.16)"
        ReaderTheme.LIGHT -> "rgba(25,20,14,0.13)"
      }
    val leafBackPaperColor =
      when (settings.theme) {
        ReaderTheme.DARK -> "#1C1A17"
        ReaderTheme.SEPIA -> "#ECDFC7"
        ReaderTheme.LIGHT -> "#F5F5F5"
      }
    val shadowEdgeColor =
      when (settings.theme) {
        ReaderTheme.DARK -> "rgba(0,0,0,0.68)"
        else -> "rgba(18,14,10,0.30)"
      }

    val fontBaseUrl = "https://$VIRTUAL_HOST/$VIRTUAL_FONT_PREFIX"
    val fontFaceCss =
      when (settings.fontFamily) {
        ReaderFontFamily.LITERATA ->
          """
          @font-face {
            font-family: "BiblitecaLiterata";
            src: url("${fontBaseUrl}literata.ttf") format("truetype");
            font-weight: normal;
            font-style: normal;
            font-display: block;
          }
          """.trimIndent()
        ReaderFontFamily.SERIF ->
          """
          @font-face {
            font-family: "BiblitecaLora";
            src: url("${fontBaseUrl}lora.ttf") format("truetype");
            font-weight: normal;
            font-style: normal;
            font-display: block;
          }
          """.trimIndent()
        ReaderFontFamily.LITERARY ->
          """
          @font-face {
            font-family: "BiblitecaMerriweather";
            src: url("${fontBaseUrl}merriweather.ttf") format("truetype");
            font-weight: normal;
            font-style: normal;
            font-display: block;
          }
          """.trimIndent()
        ReaderFontFamily.SANS_SERIF ->
          """
          @font-face {
            font-family: "BiblitecaInter";
            src: url("${fontBaseUrl}inter.ttf") format("truetype");
            font-weight: normal;
            font-style: normal;
            font-display: block;
          }
          """.trimIndent()
        ReaderFontFamily.MONO ->
          """
          @font-face {
            font-family: "BiblitecaMono";
            src: url("${fontBaseUrl}jetbrains_mono.ttf") format("truetype");
            font-weight: normal;
            font-style: normal;
            font-display: block;
          }
          """.trimIndent()
        ReaderFontFamily.PUBLISHER -> ""
      }

    val (bodyFontRule, elementFontRule) =
      when (settings.fontFamily) {
        ReaderFontFamily.LITERATA -> {
          val stack = "\"BiblitecaLiterata\", Georgia, serif"
          "font-family: $stack !important;" to "font-family: $stack !important;"
        }
        ReaderFontFamily.SERIF -> {
          val stack = "\"BiblitecaLora\", Georgia, serif"
          "font-family: $stack !important;" to "font-family: $stack !important;"
        }
        ReaderFontFamily.LITERARY -> {
          val stack = "\"BiblitecaMerriweather\", Georgia, serif"
          "font-family: $stack !important;" to "font-family: $stack !important;"
        }
        ReaderFontFamily.SANS_SERIF -> {
          val stack = "\"BiblitecaInter\", Roboto, sans-serif"
          "font-family: $stack !important;" to "font-family: $stack !important;"
        }
        ReaderFontFamily.MONO -> {
          val stack = "\"BiblitecaMono\", monospace"
          "font-family: $stack !important;" to "font-family: $stack !important;"
        }
        ReaderFontFamily.PUBLISHER -> {
          "font-family: Georgia, serif;" to ""
        }
      }

    val alignmentCss =
      when (settings.textAlign) {
        ReaderTextAlign.JUSTIFY ->
          "p, li, blockquote { text-align: justify !important; hyphens: auto !important; }"
        ReaderTextAlign.LEFT ->
          "p, li, blockquote { text-align: left !important; hyphens: none !important; }"
        ReaderTextAlign.DEFAULT ->
          "p { text-align: justify; hyphens: auto; }"
      }

    val isPaged = settings.navigationMode == ReaderNavigationMode.PAGED
    val effectiveSpread = isPaged && isTwoPageSpread
    val marginPx = settings.horizontalMarginDp
    val topPadPx = (topSafeInsetDp + 10).coerceIn(28, 112)
    val footerBottomPx = (bottomSafeInsetDp + 8).coerceIn(14, 72)
    val bottomPadPx = footerBottomPx + 34
    val fontSize = settings.fontSizeSp
    val lineHeight = settings.lineHeight
    val safeAnchor = escapeJsString(initialAnchor.orEmpty())
    val safeSearchQuote = escapeJsString(initialSearchQuote.orEmpty())
    val safeFooterOne = escapeJsString(footerPagesLeftSingular)
    val safeFooterMany = escapeJsString(footerPagesLeftPlural)
    val safeFooterLast = escapeJsString(footerLastPageLabel)
    val highlightsJson = serializeHighlightsForJs(highlights)
    val hasEntryTurn =
      isPaged &&
        !eInkMode &&
        entryTurn != null &&
        (entryTurn.fromLeftHtml.isNotBlank() || entryTurn.fromRightHtml.isNotBlank())
    val entryTurnDir = if (hasEntryTurn && entryTurn!!.direction > 0) 1 else -1
    val entryStartProgress = entryTurn?.startProgress?.coerceIn(0f, 1.0f) ?: 0f
    val entryFingerYFrac = entryTurn?.fingerYFraction?.coerceIn(0.05f, 0.95f) ?: 0.78f
    val safeEntryLeftHtml =
      if (hasEntryTurn) SCRIPT_TAG_REGEX.replace(entryTurn!!.fromLeftHtml, "") else ""
    val safeEntryRightHtml =
      if (hasEntryTurn) SCRIPT_TAG_REGEX.replace(entryTurn!!.fromRightHtml, "") else ""
    val initialOverlayMarkup =
      if (!hasEntryTurn) {
        """<div id="curl-overlay"></div>"""
      } else if (!effectiveSpread) {
        """<div id="curl-overlay" style="display:block;background-color:$bgColor;"><div id="entry-under-left" style="position:absolute;inset:0;overflow:hidden;background-color:$bgColor;">$safeEntryLeftHtml</div></div>"""
      } else {
        """<div id="curl-overlay" style="display:block;background-color:$bgColor;"><div id="entry-under-left" style="position:absolute;top:0;bottom:0;left:0;width:50%;overflow:hidden;background-color:$bgColor;">$safeEntryLeftHtml</div><div id="entry-under-right" style="position:absolute;top:0;bottom:0;left:50%;width:50%;overflow:hidden;background-color:$bgColor;">$safeEntryRightHtml</div></div>"""
      }
    val viewportMeta =
      if (isPaged) {
        "width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover"
      } else {
        "width=device-width, initial-scale=1.0, maximum-scale=2.0, user-scalable=yes, viewport-fit=cover"
      }

    val cleanedXhtml =
      rawXhtml
        .replace(XML_PI_REGEX, "")
        .replace(SELF_CLOSING_RAWTEXT_REGEX, "<$1$2></$1>")
    val parsed = Jsoup.parse(cleanedXhtml)
    parsed.select("script").remove()
    normalizeEpubImages(parsed, chapterHref = chapterHref, resourceResolver = resourceResolver)
    val bodyContent = parsed.body().html()
    val existingHeadLinks =
      parsed.head().select("link[rel=stylesheet]").joinToString("\n") { it.outerHtml() }
    val existingHeadStyles =
      parsed.head().select("style").joinToString("\n") { it.outerHtml() }

    val layoutCss =
      if (isPaged) {
        """
        html, body {
          margin: 0 !important;
          padding: 0 !important;
          width: 100% !important;
          height: 100% !important;
          overflow: hidden !important;
          -webkit-text-size-adjust: 100% !important;
          text-size-adjust: 100% !important;
          touch-action: none;
        }
        #page-stage {
          position: fixed;
          inset: 0;
          width: 100%;
          height: 100%;
          overflow: hidden;
          background-color: $bgColor;
        }
        #paged-spread {
          position: relative;
          width: 100%;
          height: 100%;
          overflow: hidden;
        }
        .page-slot {
          position: absolute;
          top: 0;
          bottom: 0;
          overflow: hidden;
          box-sizing: border-box;
          padding-top: ${topPadPx}px;
          padding-bottom: ${bottomPadPx}px;
          background-color: $bgColor;
        }
        #page-left-slot {
          left: 0;
          width: ${if (effectiveSpread) "50%" else "100%"};
        }
        #page-right-slot {
          display: ${if (effectiveSpread) "block" else "none"};
          left: 50%;
          width: 50%;
        }
        .page-window {
          position: relative;
          width: 100%;
          height: 100%;
          overflow: hidden;
        }
        #reader-content, #reader-content-right, .page-clone-content, .epub-preview-content {
          position: relative;
          display: flow-root !important;
          width: 100%;
          height: auto !important;
          min-height: 0 !important;
          box-sizing: border-box;
          margin: 0 !important;
          padding-top: 1px !important;
          padding-bottom: 1px !important;
          padding-left: ${marginPx}px !important;
          padding-right: ${marginPx}px !important;
          -webkit-user-select: text;
          user-select: text;
          will-change: transform;
        }
        #reader-content *:not(svg):not(svg *), #reader-content-right *:not(svg):not(svg *), .page-clone-content *:not(svg):not(svg *), .epub-preview-content *:not(svg):not(svg *) {
          max-width: 100% !important;
          box-sizing: border-box !important;
          page-break-before: auto !important;
          break-before: auto !important;
          page-break-after: auto !important;
          break-after: auto !important;
          page-break-inside: auto !important;
          break-inside: auto !important;
        }
        #page-footer {
          position: absolute;
          left: ${marginPx}px;
          right: ${marginPx}px;
          bottom: ${footerBottomPx}px;
          height: 22px;
          display: flex;
          justify-content: space-between;
          align-items: center;
          pointer-events: none;
          z-index: 8;
          font-size: 12px !important;
          line-height: 1.2 !important;
          opacity: 0.62;
          color: $textColor !important;
          -webkit-user-select: none;
          user-select: none;
        }
        #page-footer span {
          font-size: 12px !important;
          line-height: 1.2 !important;
          color: $textColor !important;
        }
        #spine-crease {
          display: ${if (effectiveSpread) "block" else "none"};
          position: absolute;
          top: 0;
          bottom: 0;
          left: 50%;
          width: ${if (eInkMode) "1px" else "36px"};
          margin-left: ${if (eInkMode) "0px" else "-18px"};
          pointer-events: none;
          z-index: 9;
          background: ${
            if (eInkMode) {
              "rgba(0,0,0,0.35)"
            } else {
              """linear-gradient(
            to right,
            rgba(0,0,0,0) 0%,
            $spineDarkColor 48%,
            rgba(0,0,0,0.22) 50%,
            $spineDarkColor 52%,
            rgba(0,0,0,0) 100%
          )"""
            }
          };
        }
        #curl-overlay {
          display: none;
          position: absolute;
          inset: 0;
          z-index: 25;
          overflow: hidden;
          pointer-events: none;
          background-color: transparent;
        }
        .static-half {
          position: absolute;
          top: 0;
          bottom: 0;
          overflow: hidden;
          background-color: $bgColor;
        }
        .fold-stage {
          position: absolute;
          top: 0;
          bottom: 0;
          left: 0;
          right: 0;
          overflow: hidden;
        }
        .fold-layer {
          position: absolute;
          inset: 0;
          overflow: hidden;
          background-color: $bgColor;
        }
        .slide-sheet {
          position: absolute;
          top: 0;
          left: 0;
          width: 100%;
          height: 100%;
          overflow: visible;
          background-color: $bgColor;
          will-change: transform;
        }
        .slide-sheet-inner {
          position: relative;
          width: 100%;
          height: 100%;
          overflow: hidden;
          background-color: $bgColor;
        }
        .slide-edge-shadow {
          position: absolute;
          top: 0;
          bottom: 0;
          right: -32px;
          width: 32px;
          pointer-events: none;
          background: linear-gradient(
            to right,
            rgba(0, 0, 0, 0.24) 0%,
            rgba(0, 0, 0, 0.11) 28%,
            rgba(0, 0, 0, 0.03) 65%,
            rgba(0, 0, 0, 0) 100%
          );
        }
        #mini-carousel-overlay {
          display: none;
          position: fixed;
          inset: 0;
          z-index: 40;
          background: ${if (eInkMode) bgColor else carouselBackdropColor};
          box-sizing: border-box;
          align-items: center;
          justify-content: center;
          touch-action: pan-x;
          -webkit-user-select: none;
          user-select: none;
          opacity: 1;
          transition: ${if (eInkMode) "none" else "opacity 200ms ease-out"};
        }
        #mini-carousel-track {
          display: flex;
          flex-direction: row;
          align-items: center;
          gap: 16px;
          width: 100%;
          overflow-x: auto;
          overflow-y: hidden;
          scroll-snap-type: x mandatory;
          -webkit-overflow-scrolling: touch;
          box-sizing: border-box;
          padding: 16px 36px;
          scrollbar-width: none;
          transform-origin: center center;
          -webkit-transform-origin: center center;
          will-change: transform;
        }
        #mini-carousel-track::-webkit-scrollbar {
          display: none;
        }
        .mini-page-card {
          flex: 0 0 auto;
          scroll-snap-align: center;
          background-color: $bgColor;
          border-radius: 12px;
          box-sizing: border-box;
          display: flex;
          flex-direction: column;
          overflow: hidden;
          border: 1px solid $carouselCardBorderColor;
          box-shadow: ${if (eInkMode) "none" else "0 4px 16px rgba(0, 0, 0, 0.08)"};
          cursor: pointer;
          position: relative;
        }
        .mini-page-card.mini-current {
          border: 1px solid $carouselCardBorderColor;
          box-shadow: ${if (eInkMode) "none" else "0 10px 28px rgba(0, 0, 0, 0.14)"};
        }
        .mini-card-top-pad {
          flex: 0 0 auto;
          height: 10px;
          background-color: $bgColor;
        }
        .mini-card-viewport {
          flex: 1 1 auto;
          position: relative;
          overflow: hidden;
          width: 100%;
          background-color: $bgColor;
        }
        .mini-card-scale-wrap {
          position: absolute;
          top: 0;
          left: 0;
          transform-origin: 0 0;
          -webkit-transform-origin: 0 0;
          pointer-events: none;
        }
        .mini-card-footer {
          flex: 0 0 auto;
          padding: 5px 12px 8px 12px;
          display: flex;
          justify-content: space-between;
          align-items: center;
          gap: 8px;
          font-size: 9px !important;
          line-height: 1.2 !important;
          color: $textColor !important;
          opacity: 0.68;
          font-family: system-ui, -apple-system, sans-serif !important;
        }
        .mini-card-footer span {
          font-size: 9px !important;
          line-height: 1.2 !important;
          color: $textColor !important;
          font-family: system-ui, -apple-system, sans-serif !important;
        }
        .mini-card-footer-left {
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }
        .mini-card-footer-right {
          flex-shrink: 0;
          font-weight: 600;
        }
        ${if (eInkMode) "#curl-overlay, .fold-layer, .fold-back-sheet, #mini-carousel-overlay, #mini-carousel-track { transition: none !important; }" else ""}
        """.trimIndent()
      } else {
        """
        html, body {
          margin: 0 !important;
          padding: 0 !important;
          -webkit-text-size-adjust: 100% !important;
          text-size-adjust: 100% !important;
        }
        #page-right-slot, #spine-crease, #curl-overlay, #page-footer {
          display: none;
        }
        #reader-content {
          display: flow-root;
          box-sizing: border-box;
          padding: ${topPadPx}px ${marginPx}px ${bottomPadPx + 24}px ${marginPx}px;
          -webkit-user-select: text;
          user-select: text;
        }
        """.trimIndent()
      }

    return """
      <!DOCTYPE html>
      <html>
      <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="$viewportMeta" />
        $existingHeadLinks
        $existingHeadStyles
        <style>
          $fontFaceCss
          $layoutCss
          body {
            background-color: $bgColor !important;
            color: $textColor !important;
            $bodyFontRule
            font-size: ${fontSize}px !important;
            line-height: $lineHeight !important;
            word-wrap: break-word;
            overflow-wrap: break-word;
          }
          p, li, div, span, blockquote {
            color: $textColor !important;
            line-height: $lineHeight !important;
            $elementFontRule
          }
          h1, h2, h3, h4, h5, h6 {
            color: $textColor !important;
            line-height: 1.25 !important;
            $elementFontRule
            margin-top: 1.1em;
            margin-bottom: 0.5em;
          }
          p {
            margin: 0 0 0.85em 0;
          }
          $alignmentCss
          a {
            color: $linkColor !important;
            text-decoration: underline;
          }
          mark.bib-hl {
            color: inherit !important;
            border-radius: 3px;
            padding: 1px 0;
          }
          mark.bib-search-flash {
            background-color: rgba(255, 193, 7, 0.65) !important;
            color: inherit !important;
            border-radius: 3px;
            padding: 1px 2px;
          }
          #reader-content img, #reader-content-right img, .page-clone-content img, .epub-preview-content img, #curl-overlay img, #mini-carousel-overlay img {
            max-width: 100% !important;
            max-height: calc(100vh - ${topPadPx + bottomPadPx + 24}px) !important;
            width: auto !important;
            height: auto !important;
            object-fit: contain !important;
            visibility: visible !important;
            opacity: 1 !important;
            position: static !important;
            transform: none !important;
          }
          p > img:only-child, div > img:only-child, figure img, img.epub-svg-img {
            display: block !important;
            margin: 10px auto !important;
          }
          #reader-content .cover, #reader-content .portada, #reader-content .ilustracion, #reader-content .imagen, #reader-content figure,
          .epub-preview-content .cover, .epub-preview-content .portada, .epub-preview-content .ilustracion, .epub-preview-content .imagen, .epub-preview-content figure {
            display: block !important;
            height: auto !important;
            overflow: visible !important;
            visibility: visible !important;
            opacity: 1 !important;
            max-width: 100% !important;
          }
          #reader-content svg, #reader-content-right svg, .page-clone-content svg, .epub-preview-content svg {
            max-width: 100% !important;
            max-height: calc(100vh - ${topPadPx + bottomPadPx + 24}px) !important;
            width: 100% !important;
            height: auto !important;
            display: block !important;
            margin: 10px auto !important;
            visibility: visible !important;
            opacity: 1 !important;
          }
          figure {
            max-width: 100% !important;
            margin: 12px auto;
            text-align: center;
          }
          blockquote {
            margin: 1em 1.2em;
            padding-left: 0.8em;
            border-left: 3px solid $linkColor;
            opacity: 0.9;
          }
        </style>
      </head>
      <body>
        <div id="page-stage">
          <div id="paged-spread">
            <div id="page-left-slot" class="page-slot">
              <div id="page-left-window" class="page-window">
                <div id="reader-content">$bodyContent</div>
              </div>
            </div>
            <div id="page-right-slot" class="page-slot">
              <div id="page-right-window" class="page-window">
                <div id="reader-content-right"></div>
              </div>
            </div>
          </div>
          <div id="page-footer">
            <span id="footer-left"></span>
            <span id="footer-right"></span>
          </div>
          <div id="spine-crease"></div>
          $initialOverlayMarkup
          <template id="prev-chapter-preview">$prevChapterPreviewHtml</template>
          <template id="next-chapter-preview">$nextChapterPreviewHtml</template>
          <div id="mini-carousel-overlay"></div>
        </div>
        <script>
          (function() {
            var isPaged = $isPaged;
            var isSpread = $effectiveSpread;
            var isEInk = $eInkMode;
            var hasPrevChapter = $hasPrevChapter;
            var hasNextChapter = $hasNextChapter;
            var entryTurnPending = $hasEntryTurn;
            var entryTurnDirection = $entryTurnDir;
            var entryStartProgress = $entryStartProgress;
            var entryFingerYFrac = $entryFingerYFrac;
            var boundaryDragMode = 0;
            var TOP_PAD = $topPadPx;
            var BOTTOM_PAD = $bottomPadPx;
            var GLYPH_PAD = 4;
            var FOOTER_ONE = '$safeFooterOne';
            var FOOTER_MANY = '$safeFooterMany';
            var FOOTER_LAST = '$safeFooterLast';
            var bookPercent = $bookProgressPercent;
            var initialHighlights = $highlightsJson;
            var initialSearchQuote = '$safeSearchQuote';

            var initialPageRequested = $initialPageIndex;
            var currentPage = Math.max(0, initialPageRequested);
            var startAtLastPagePending = initialPageRequested < 0;
            var totalPages = 1;
            var fullViewportWidth = Math.max(1, window.innerWidth || document.documentElement.clientWidth || 1);
            var fullViewportHeight = Math.max(1, window.innerHeight || document.documentElement.clientHeight || 1);
            var pageWidth = fullViewportWidth;
            var maxPageHeight = Math.max(120, fullViewportHeight - TOP_PAD - BOTTOM_PAD);
            var stepPages = isSpread ? 2 : 1;
            var pageSlices = [{ start: 0, end: maxPageHeight }];
            var chapterEndReported = false;
            var isAnimating = false;
            var pagedInitRetries = 0;
            var anchorApplied = false;
            var searchQuoteApplied = false;
            var lastMeasuredKey = '';
            var resizeDebounce = null;
            var selectionTimer = null;

            // Interactive Play Books–style diagonal paper-fold state
            var turnActive = false;
            var turnForward = true;
            var turnFromPage = 0;
            var turnToPage = 0;
            var turnProgress = 0; // 0.0 -> 1.0
            var turnFingerX = 0;
            var turnFingerY = 0;
            var turnCornerIsTop = false;
            var turnLastX = 0;
            var turnLastTime = 0;
            var turnVelocity = 0;
            var turnNodes = null;
            var turnRafId = 0;
            var miniCarouselOpen = false;
            var miniCarouselCards = [];
            var miniCarouselAnimToken = 0;
            var miniCarouselCloseTimer = null;

            function reportProgress(scrollY, pageIdx, pagesCount) {
              if (window.BiblitecaBridge) {
                window.BiblitecaBridge.onPositionChanged(scrollY, pageIdx, pagesCount);
              }
            }

            function reportChapterEnd() {
              if (!chapterEndReported && window.BiblitecaBridge) {
                chapterEndReported = true;
                window.BiblitecaBridge.onChapterEndReached();
              }
            }

            function updateFooter() {
              if (!isPaged) return;
              var leftEl = document.getElementById('footer-left');
              var rightEl = document.getElementById('footer-right');
              if (!leftEl || !rightEl) return;
              var remaining = Math.max(0, totalPages - (currentPage + stepPages));
              if (remaining <= 0) {
                leftEl.textContent = FOOTER_LAST;
              } else if (remaining === 1) {
                leftEl.textContent = FOOTER_ONE;
              } else {
                leftEl.textContent = FOOTER_MANY
                  .replace('%1${'$'}d', String(remaining))
                  .replace('%d', String(remaining));
              }
              rightEl.textContent = bookPercent + '%';
            }

            window.biblitecaUpdateFooterPercent = function(pct) {
              bookPercent = Math.max(0, Math.min(100, pct));
              updateFooter();
            };

            function clampSpreadPage(p) {
              var maxStart = isSpread
                ? Math.max(0, totalPages - (totalPages % 2 === 0 ? 2 : 1))
                : Math.max(0, totalPages - 1);
              var clamped = Math.max(0, Math.min(maxStart, p));
              if (isSpread && (clamped % 2 !== 0)) {
                clamped = Math.max(0, clamped - 1);
              }
              return clamped;
            }

            function normalizeText(s) {
              return (s || '').replace(/\s+/g, ' ').trim();
            }

            function hasActiveSelection() {
              if (!window.getSelection) return false;
              var sel = window.getSelection();
              return !!(sel && sel.toString().trim().length > 0);
            }

            function applyHighlightToContainer(container, id, quote, cssColor) {
              if (!container || !quote) return false;
              var cleanQuote = normalizeText(quote);
              if (!cleanQuote) return false;
              var lowerQuote = cleanQuote.toLowerCase();

              var walker = document.createTreeWalker(container, NodeFilter.SHOW_TEXT, null);
              var textNodes = [];
              var n;
              while ((n = walker.nextNode())) {
                if (n.parentElement && n.parentElement.closest && n.parentElement.closest('mark[data-hl-id="' + id + '"]')) {
                  return true;
                }
                if (n.nodeValue && n.nodeValue.length > 0) textNodes.push(n);
              }

              for (var i = 0; i < textNodes.length; i++) {
                var tn = textNodes[i];
                var idx = tn.nodeValue.toLowerCase().indexOf(lowerQuote);
                if (idx >= 0) {
                  try {
                    var range = document.createRange();
                    range.setStart(tn, idx);
                    range.setEnd(tn, Math.min(tn.nodeValue.length, idx + cleanQuote.length));
                    var mark = document.createElement('mark');
                    mark.className = 'bib-hl';
                    mark.setAttribute('data-hl-id', id);
                    mark.style.backgroundColor = cssColor;
                    range.surroundContents(mark);
                    return true;
                  } catch (e) {}
                }
              }

              var probe = lowerQuote.substring(0, Math.min(lowerQuote.length, 48));
              for (var j = 0; j < textNodes.length; j++) {
                var tn2 = textNodes[j];
                var normVal = tn2.nodeValue.replace(/\s+/g, ' ').toLowerCase();
                var pIdx = normVal.indexOf(probe);
                if (pIdx >= 0) {
                  try {
                    var r2 = document.createRange();
                    var startOff = Math.min(tn2.nodeValue.length - 1, pIdx);
                    var endOff = Math.min(tn2.nodeValue.length, startOff + cleanQuote.length);
                    r2.setStart(tn2, startOff);
                    r2.setEnd(tn2, endOff);
                    var mark2 = document.createElement('mark');
                    mark2.className = 'bib-hl';
                    mark2.setAttribute('data-hl-id', id);
                    mark2.style.backgroundColor = cssColor;
                    r2.surroundContents(mark2);
                    return true;
                  } catch (e2) {}
                }
              }
              return false;
            }

            function removeHighlightFromContainer(container, id) {
              if (!container) return;
              var marks = container.querySelectorAll('mark[data-hl-id="' + id + '"]');
              for (var i = 0; i < marks.length; i++) {
                var m = marks[i];
                var parent = m.parentNode;
                if (!parent) continue;
                while (m.firstChild) parent.insertBefore(m.firstChild, m);
                parent.removeChild(m);
                parent.normalize();
              }
            }

            function applyAllInitialHighlights() {
              var container = document.getElementById('reader-content');
              if (!container || !initialHighlights || !initialHighlights.length) return;
              for (var i = 0; i < initialHighlights.length; i++) {
                var h = initialHighlights[i];
                applyHighlightToContainer(container, h.id, h.quote, h.color);
              }
            }

            window.biblitecaApplyHighlight = function(id, quote, cssColor) {
              var left = document.getElementById('reader-content');
              removeHighlightFromContainer(left, id);
              applyHighlightToContainer(left, id, quote, cssColor);
              if (isSpread) {
                var right = document.getElementById('reader-content-right');
                if (right) {
                  removeHighlightFromContainer(right, id);
                  applyHighlightToContainer(right, id, quote, cssColor);
                }
              }
            };

            window.biblitecaRemoveHighlight = function(id) {
              removeHighlightFromContainer(document.getElementById('reader-content'), id);
              if (isSpread) {
                removeHighlightFromContainer(document.getElementById('reader-content-right'), id);
              }
            };

            window.biblitecaClearSelection = function() {
              if (window.getSelection) {
                var sel = window.getSelection();
                if (sel && sel.removeAllRanges) sel.removeAllRanges();
              }
            };

            // Measure every visual line box strictly relative to the actual clipping window (winEl)
            function collectLineBands(winEl, container) {
              var baseTop = winEl.getBoundingClientRect().top;
              var rawBands = [];

              if (document.createTreeWalker && document.createRange) {
                var range = document.createRange();
                var walker = document.createTreeWalker(container, NodeFilter.SHOW_TEXT, null);
                var node;
                while ((node = walker.nextNode())) {
                  if (!node.nodeValue || !node.nodeValue.trim()) continue;
                  range.selectNodeContents(node);
                  var rects = range.getClientRects();
                  for (var i = 0; i < rects.length; i++) {
                    var r = rects[i];
                    if (r.height > 0.5 && r.width > 0.5) {
                      rawBands.push({
                        top: Math.max(0, r.top - baseTop),
                        bottom: r.bottom - baseTop
                      });
                    }
                  }
                }
              }

              var media = container.querySelectorAll('img, svg, hr, video, canvas, table');
              for (var m = 0; m < media.length; m++) {
                var mr = media[m].getBoundingClientRect();
                if (mr.height > 0.5 && mr.width > 0.5) {
                  rawBands.push({
                    top: Math.max(0, mr.top - baseTop),
                    bottom: mr.bottom - baseTop
                  });
                }
              }

              if (rawBands.length === 0) return [];

              rawBands.sort(function(a, b) {
                return (a.top - b.top) || (a.bottom - b.bottom);
              });

              var merged = [rawBands[0]];
              for (var j = 1; j < rawBands.length; j++) {
                var prev = merged[merged.length - 1];
                var cur = rawBands[j];
                var overlap = Math.min(prev.bottom, cur.bottom) - Math.max(prev.top, cur.top);
                var minH = Math.max(1, Math.min(prev.bottom - prev.top, cur.bottom - cur.top));
                if (overlap > minH * 0.4) {
                  if (cur.top < prev.top) prev.top = cur.top;
                  if (cur.bottom > prev.bottom) prev.bottom = cur.bottom;
                } else {
                  merged.push(cur);
                }
              }
              return merged;
            }

            // Guarantee EVERY line fits completely inside its page window with clean whitespace above & below
            function computePageSlices(winEl, container, pageH) {
              var totalH = Math.ceil(container.scrollHeight);
              if (totalH <= pageH) {
                return [{ start: 0, end: Math.max(1, totalH) }];
              }

              var bands = collectLineBands(winEl, container);
              if (bands.length === 0) {
                var fallback = [];
                for (var y = 0; y < totalH; y += pageH) {
                  fallback.push({ start: y, end: Math.min(totalH, y + pageH) });
                }
                return fallback;
              }

              var slices = [];
              var curStart = 0;
              var lastSafeBottom = 0;
              var hasBandInPage = false;

              for (var i = 0; i < bands.length; i++) {
                var b = bands[i];
                if (b.bottom <= curStart + 0.5) continue;

                // Skip leading blank space taller than 65% of page so page 1 is never blank
                if (!hasBandInPage && b.top - curStart > pageH * 0.65) {
                  curStart = Math.max(0, b.top - GLYPH_PAD);
                  lastSafeBottom = curStart;
                }

                // Require clean bottom clearance so descenders never touch the page clip
                if ((b.bottom + GLYPH_PAD) - curStart <= pageH) {
                  lastSafeBottom = Math.max(lastSafeBottom, b.bottom);
                  hasBandInPage = true;
                } else {
                  if (hasBandInPage && lastSafeBottom > curStart + 2) {
                    var sliceStart = Math.max(0, Math.floor(curStart));
                    var cutY;
                    if (b.top > lastSafeBottom) {
                      // Exact midpoint of whitespace between consecutive lines: zero top or bottom slicing
                      cutY = Math.round((lastSafeBottom + b.top) * 0.5);
                    } else {
                      cutY = Math.floor(b.top);
                    }
                    var maxAllowedEnd = sliceStart + pageH;
                    var sliceEnd = Math.min(maxAllowedEnd, cutY);
                    if (sliceEnd <= sliceStart) sliceEnd = Math.min(maxAllowedEnd, Math.ceil(lastSafeBottom));
                    slices.push({ start: sliceStart, end: sliceEnd });
                    curStart = Math.max(sliceStart + 1, sliceEnd);
                    lastSafeBottom = curStart;
                    hasBandInPage = false;
                  }

                  // Handle a single atomic block (e.g. tall image) taller than one page
                  while ((b.bottom + GLYPH_PAD) - curStart > pageH) {
                    var hardStart = Math.max(0, Math.floor(curStart));
                    var hardCut = hardStart + pageH;
                    slices.push({ start: hardStart, end: hardCut });
                    curStart = hardCut;
                    lastSafeBottom = curStart;
                    hasBandInPage = false;
                  }
                  if (b.bottom > curStart) {
                    lastSafeBottom = Math.max(lastSafeBottom, b.bottom);
                    hasBandInPage = true;
                  }
                }
              }

              if (hasBandInPage && lastSafeBottom > curStart + 1) {
                slices.push({
                  start: Math.max(0, Math.floor(curStart)),
                  end: Math.ceil(Math.min(totalH + GLYPH_PAD, lastSafeBottom + GLYPH_PAD))
                });
              }

              if (slices.length === 0) {
                slices.push({ start: 0, end: Math.max(1, Math.min(totalH, pageH)) });
              }
              return slices;
            }

            // Line-accurate full-page text extraction preserving paragraphs for mini-page cards
            function extractPagePreviews(winEl, container, slices) {
              var previews = [];
              var lastBlockPerSlice = [];
              for (var s = 0; s < slices.length; s++) {
                previews.push('');
                lastBlockPerSlice.push(null);
              }
              if (!winEl || !container || !slices.length || !document.createTreeWalker) return previews;

              var baseTop = winEl.getBoundingClientRect().top;
              var range = document.createRange();
              var walker = document.createTreeWalker(container, NodeFilter.SHOW_TEXT, null);
              var node;

              function findSliceIndex(yVal) {
                for (var idx = 0; idx < slices.length; idx++) {
                  if (yVal < slices[idx].end - 0.5) return idx;
                }
                return slices.length - 1;
              }

              function appendTextToSlice(sliceIdx, textPart, blockEl) {
                var clean = textPart.replace(/\s+/g, ' ').trim();
                if (!clean || previews[sliceIdx].length >= 1400) return;
                if (previews[sliceIdx].length > 0) {
                  var sep = (blockEl && lastBlockPerSlice[sliceIdx] && blockEl !== lastBlockPerSlice[sliceIdx])
                    ? '\n\n'
                    : ' ';
                  previews[sliceIdx] += sep + clean;
                } else {
                  previews[sliceIdx] = clean;
                }
                lastBlockPerSlice[sliceIdx] = blockEl;
              }

              while ((node = walker.nextNode())) {
                var raw = node.nodeValue;
                if (!raw || !raw.trim()) continue;
                var blockEl = node.parentElement && node.parentElement.closest
                  ? node.parentElement.closest('p, div, h1, h2, h3, h4, h5, h6, li, blockquote')
                  : node.parentElement;

                range.selectNodeContents(node);
                var rects = range.getClientRects();
                if (!rects || rects.length === 0) continue;

                var firstMid = (rects[0].top + rects[0].bottom) * 0.5 - baseTop;
                var lastRect = rects[rects.length - 1];
                var lastMid = (lastRect.top + lastRect.bottom) * 0.5 - baseTop;
                var firstSlice = findSliceIndex(firstMid);
                var lastSlice = findSliceIndex(lastMid);

                if (firstSlice === lastSlice) {
                  appendTextToSlice(firstSlice, raw, blockEl);
                } else {
                  // Paragraph straddles a page break: distribute words accurately across slices using line widths
                  var totalW = 0;
                  var sliceW = {};
                  for (var rIdx = 0; rIdx < rects.length; rIdx++) {
                    var rr = rects[rIdx];
                    if (rr.height <= 0.5 || rr.width <= 0.5) continue;
                    var sIdx = findSliceIndex((rr.top + rr.bottom) * 0.5 - baseTop);
                    sliceW[sIdx] = (sliceW[sIdx] || 0) + rr.width;
                    totalW += rr.width;
                  }
                  if (totalW <= 0) {
                    appendTextToSlice(firstSlice, raw, blockEl);
                  } else {
                    var words = raw.trim().split(/\s+/);
                    var wordCursor = 0;
                    for (var si = firstSlice; si <= lastSlice; si++) {
                      var frac = (sliceW[si] || 0) / totalW;
                      var count = (si === lastSlice)
                        ? (words.length - wordCursor)
                        : Math.max(0, Math.round(words.length * frac));
                      if (count > 0 && wordCursor < words.length) {
                        var chunk = words.slice(wordCursor, Math.min(words.length, wordCursor + count)).join(' ');
                        appendTextToSlice(si, chunk, blockEl);
                        wordCursor += count;
                      }
                    }
                  }
                }
              }

              for (var k = 0; k < previews.length; k++) {
                if (previews[k].length > 1400) {
                  previews[k] = previews[k].substring(0, 1397) + '…';
                }
              }
              return previews;
            }

            // Sub-pixel accurate translateY page windowing (eliminates scrollTop clipping & clamping)
            function applySliceToSlot(winEl, contentEl, pageIdx) {
              if (!winEl || !contentEl) return;
              if (pageIdx < 0 || pageIdx >= pageSlices.length) {
                winEl.style.visibility = 'hidden';
                winEl.style.height = '1px';
                contentEl.style.transform = 'translateY(0px)';
                return;
              }
              var s = pageSlices[pageIdx];
              var safeStart = Math.max(0, Math.floor(s.start));
              var safeEnd = Math.ceil(s.end);
              var sliceH = Math.max(1, Math.min(maxPageHeight, safeEnd - safeStart));
              winEl.style.visibility = 'visible';
              winEl.style.height = sliceH + 'px';
              winEl.scrollTop = 0;
              contentEl.style.transform = 'translateY(-' + safeStart + 'px)';
            }

            function applyLiveOffset(pageIdx) {
              applySliceToSlot(
                document.getElementById('page-left-window'),
                document.getElementById('reader-content'),
                pageIdx
              );
              if (isSpread) {
                applySliceToSlot(
                  document.getElementById('page-right-window'),
                  document.getElementById('reader-content-right'),
                  pageIdx + 1
                );
              }
              updateFooter();
            }

            function setupPaged(force) {
              var stage = document.getElementById('page-stage');
              var leftSlot = document.getElementById('page-left-slot');
              var rightSlot = document.getElementById('page-right-slot');
              var leftWin = document.getElementById('page-left-window');
              var container = document.getElementById('reader-content');
              if (!stage || !leftSlot || !leftWin || !container) return;

              var vw = Math.floor(window.innerWidth || document.documentElement.clientWidth || 0);
              var vh = Math.floor(window.innerHeight || document.documentElement.clientHeight || 0);
              if (vw < 20 || vh < 40) {
                if (pagedInitRetries < 25) {
                  pagedInitRetries++;
                  setTimeout(function() { setupPaged(true); }, 60);
                }
                return;
              }
              pagedInitRetries = 0;

              var prevTransform = container.style.transform;
              container.style.transform = 'translateY(0px)';
              leftWin.scrollTop = 0;

              var scrollH = Math.ceil(container.scrollHeight);
              var key = vw + 'x' + vh + ':' + scrollH;
              if (!force && key === lastMeasuredKey) {
                container.style.transform = prevTransform;
                return;
              }
              lastMeasuredKey = key;

              fullViewportWidth = vw;
              fullViewportHeight = vh;
              pageWidth = isSpread ? Math.floor(vw / 2) : vw;
              stepPages = isSpread ? 2 : 1;
              maxPageHeight = Math.max(120, vh - TOP_PAD - BOTTOM_PAD);

              leftSlot.style.width = pageWidth + 'px';
              if (rightSlot) {
                rightSlot.style.display = isSpread ? 'block' : 'none';
                rightSlot.style.left = pageWidth + 'px';
                rightSlot.style.width = pageWidth + 'px';
              }

              leftWin.style.height = maxPageHeight + 'px';
              uncollapseMediaAncestors(container);
              void container.offsetHeight;

              pageSlices = computePageSlices(leftWin, container, maxPageHeight);
              totalPages = Math.max(1, pageSlices.length);

              var previews = extractPagePreviews(leftWin, container, pageSlices);
              if (window.BiblitecaBridge && window.BiblitecaBridge.onPagePreviewsReady) {
                window.BiblitecaBridge.onPagePreviewsReady(JSON.stringify(previews));
              }

              if (isSpread) {
                var rightContainer = document.getElementById('reader-content-right');
                if (rightContainer) {
                  rightContainer.innerHTML = container.innerHTML;
                }
              }

              if (startAtLastPagePending) {
                currentPage = clampSpreadPage(totalPages - 1);
                startAtLastPagePending = false;
              } else {
                currentPage = clampSpreadPage(currentPage);
              }

              applyLiveOffset(currentPage);
              reportProgress(0, currentPage, totalPages);
              if (currentPage + stepPages >= totalPages) {
                reportChapterEnd();
              }

              if (entryTurnPending) {
                entryTurnPending = false;
                if (entryTurnDirection > 0) {
                  startEntryForwardTurn();
                } else {
                  startEntryBackwardTurn(currentPage);
                }
              }
            }

            function buildPageClipNode(pageIdx, widthPx, mirrored, noPad, spreadBackFlip) {
              var clip = document.createElement('div');
              clip.style.position = 'relative';
              clip.style.width = widthPx + 'px';
              clip.style.height = noPad ? maxPageHeight + 'px' : '100%';
              clip.style.overflow = 'hidden';
              clip.style.boxSizing = 'border-box';
              clip.style.paddingTop = noPad ? '0px' : (TOP_PAD + 'px');
              clip.style.paddingBottom = noPad ? '0px' : (BOTTOM_PAD + 'px');
              clip.style.backgroundColor = mirrored ? '$leafBackPaperColor' : '$bgColor';

              if (pageIdx < 0 || pageIdx >= pageSlices.length) return clip;

              var s = pageSlices[pageIdx];
              var sliceH = Math.max(1, Math.min(maxPageHeight, Math.ceil(s.end - s.start)));

              var win = document.createElement('div');
              win.style.position = 'relative';
              win.style.width = '100%';
              win.style.height = sliceH + 'px';
              win.style.overflow = 'hidden';

              var src = document.getElementById('reader-content');
              var clone = src.cloneNode(true);
              clone.removeAttribute('id');
              clone.className = 'page-clone-content';
              clone.style.position = 'relative';
              clone.style.width = '100%';
              clone.style.transform = 'translateY(-' + s.start.toFixed(2) + 'px)';
              win.appendChild(clone);

              if (spreadBackFlip) {
                var flipWrap = document.createElement('div');
                flipWrap.className = 'sheet-spread-back-inner';
                flipWrap.appendChild(win);
                clip.appendChild(flipWrap);
              } else if (mirrored) {
                var mirrorWrap = document.createElement('div');
                mirrorWrap.className = 'sheet-mirror-inner';
                mirrorWrap.appendChild(win);
                clip.appendChild(mirrorWrap);
              } else {
                clip.appendChild(win);
              }
              return clip;
            }

            // --- Live Formatted Miniature Page Carousel (uses real cloned DOM pages scaled cleanly) ---
            function hydrateMiniCard(cardInfo) {
              if (!cardInfo || cardInfo.hydrated) return;
              cardInfo.hydrated = true;
              var wrap = document.createElement('div');
              wrap.className = 'mini-card-scale-wrap';
              wrap.style.width = pageWidth + 'px';
              wrap.style.height = maxPageHeight + 'px';
              wrap.style.transform = 'scale(' + cardInfo.scale.toFixed(4) + ')';
              wrap.style.webkitTransform = 'scale(' + cardInfo.scale.toFixed(4) + ')';
              wrap.appendChild(buildPageClipNode(cardInfo.pageIdx, pageWidth, false, true, false));
              cardInfo.viewport.innerHTML = '';
              cardInfo.viewport.appendChild(wrap);
            }

            function recycleMiniCard(cardInfo) {
              if (!cardInfo || !cardInfo.hydrated) return;
              cardInfo.hydrated = false;
              cardInfo.viewport.innerHTML = '';
            }

            function hydrateVisibleMiniCards(track) {
              if (!track || !miniCarouselCards.length) return;
              var viewLeft = track.scrollLeft;
              var viewRight = viewLeft + track.clientWidth;
              var margin = Math.max(track.clientWidth, 420);
              var recycleMargin = Math.max(track.clientWidth * 3, 1400);
              for (var i = 0; i < miniCarouselCards.length; i++) {
                var info = miniCarouselCards[i];
                var elLeft = info.el.offsetLeft;
                var elRight = elLeft + info.el.offsetWidth;
                if (elRight >= viewLeft - margin && elLeft <= viewRight + margin) {
                  hydrateMiniCard(info);
                } else if (miniCarouselCards.length > 18 && (elRight < viewLeft - recycleMargin || elLeft > viewRight + recycleMargin)) {
                  recycleMiniCard(info);
                }
              }
            }

            window.biblitecaSetMiniCarousel = function(visible, primaryHex, chapterTitle, pagePercents, topChromePx, bottomChromePx) {
              var overlay = document.getElementById('mini-carousel-overlay');
              if (!overlay) return;
              if (miniCarouselCloseTimer) {
                clearTimeout(miniCarouselCloseTimer);
                miniCarouselCloseTimer = null;
              }
              var myToken = ++miniCarouselAnimToken;
              if (!visible || !isPaged || totalPages <= 0) {
                var wasOpen = miniCarouselOpen;
                miniCarouselOpen = false;
                miniCarouselCards = [];
                if (!wasOpen || isEInk || overlay.style.display === 'none') {
                  overlay.style.display = 'none';
                  overlay.innerHTML = '';
                  overlay.style.opacity = '1';
                  return;
                }
                var existingTrack = document.getElementById('mini-carousel-track');
                overlay.style.opacity = '0';
                if (existingTrack) {
                  existingTrack.style.transition = 'transform 200ms cubic-bezier(0.2, 0, 0, 1)';
                  existingTrack.style.transform = 'scale(1.18)';
                }
                miniCarouselCloseTimer = setTimeout(function() {
                  if (myToken !== miniCarouselAnimToken) return;
                  overlay.style.display = 'none';
                  overlay.innerHTML = '';
                  overlay.style.opacity = '1';
                }, 210);
                return;
              }

              miniCarouselOpen = true;
              overlay.innerHTML = '';
              var topInset = Math.max(56, Number(topChromePx) || 96);
              var botInset = Math.max(56, Number(bottomChromePx) || 84);
              overlay.style.paddingTop = topInset + 'px';
              overlay.style.paddingBottom = botInset + 'px';
              overlay.style.display = 'flex';
              overlay.style.opacity = isEInk ? '1' : '0';

              var availH = Math.max(160, fullViewportHeight - topInset - botInset - 20);
              var availW = Math.max(180, fullViewportWidth - 52);
              var chromeCardH = 34;
              var pageRatio = Math.max(0.45, Math.min(1.4, pageWidth / Math.max(1, maxPageHeight)));

              var targetCardH = Math.min(availH, Math.max(200, Math.round(availH * 0.90)));
              var innerH = Math.max(110, targetCardH - chromeCardH);
              var targetCardW = Math.round(innerH * pageRatio);
              var maxCardW = Math.min(280, Math.round(availW * 0.72));
              if (targetCardW > maxCardW) {
                targetCardW = maxCardW;
                innerH = Math.round(targetCardW / pageRatio);
                targetCardH = innerH + chromeCardH;
              }
              if (targetCardW < 140) {
                targetCardW = 140;
                innerH = Math.round(targetCardW / pageRatio);
                targetCardH = Math.min(availH, innerH + chromeCardH);
              }
              var scale = Math.min(targetCardW / Math.max(1, pageWidth), innerH / Math.max(1, maxPageHeight));

              var track = document.createElement('div');
              track.id = 'mini-carousel-track';
              var sidePad = Math.max(20, Math.round((fullViewportWidth - targetCardW) * 0.5));
              track.style.paddingLeft = sidePad + 'px';
              track.style.paddingRight = sidePad + 'px';

              miniCarouselCards = [];
              var percents = Array.isArray(pagePercents) ? pagePercents : [];

              for (var idx = 0; idx < totalPages; idx++) {
                (function(pageIdx) {
                  var isCur = (pageIdx === currentPage) || (isSpread && pageIdx === currentPage + 1);
                  var card = document.createElement('div');
                  card.className = 'mini-page-card' + (isCur ? ' mini-current' : '');
                  card.style.width = targetCardW + 'px';
                  card.style.height = targetCardH + 'px';

                  var topPad = document.createElement('div');
                  topPad.className = 'mini-card-top-pad';
                  card.appendChild(topPad);

                  var vp = document.createElement('div');
                  vp.className = 'mini-card-viewport';
                  card.appendChild(vp);

                  var remaining = Math.max(0, totalPages - (pageIdx + stepPages));
                  var remText;
                  if (remaining <= 0) {
                    remText = FOOTER_LAST;
                  } else if (remaining === 1) {
                    remText = FOOTER_ONE;
                  } else {
                    remText = FOOTER_MANY
                      .replace('%1${'$'}d', String(remaining))
                      .replace('%d', String(remaining));
                  }
                  var pctVal = (typeof percents[pageIdx] === 'number') ? percents[pageIdx] : bookPercent;

                  var ftr = document.createElement('div');
                  ftr.className = 'mini-card-footer';
                  var fLeft = document.createElement('span');
                  fLeft.className = 'mini-card-footer-left';
                  fLeft.textContent = remText;
                  var fRight = document.createElement('span');
                  fRight.className = 'mini-card-footer-right';
                  fRight.textContent = pctVal + '%';
                  ftr.appendChild(fLeft);
                  ftr.appendChild(fRight);
                  card.appendChild(ftr);

                  card.addEventListener('click', function(ev) {
                    ev.stopPropagation();
                    window.biblitecaGoToPage(pageIdx);
                    window.biblitecaSetMiniCarousel(false);
                    if (window.BiblitecaBridge && window.BiblitecaBridge.onMiniCarouselSelectPage) {
                      window.BiblitecaBridge.onMiniCarouselSelectPage(pageIdx);
                    }
                  });

                  track.appendChild(card);
                  miniCarouselCards.push({
                    pageIdx: pageIdx,
                    el: card,
                    viewport: vp,
                    scale: scale,
                    hydrated: false
                  });
                })(idx);
              }

              overlay.onclick = function(ev) {
                if (ev.target === overlay || ev.target === track) {
                  window.biblitecaSetMiniCarousel(false);
                  if (window.BiblitecaBridge && window.BiblitecaBridge.onMiniCarouselDismiss) {
                    window.BiblitecaBridge.onMiniCarouselDismiss();
                  }
                }
              };

              var scrollTimerMini = null;
              track.addEventListener('scroll', function() {
                if (scrollTimerMini) clearTimeout(scrollTimerMini);
                scrollTimerMini = setTimeout(function() {
                  hydrateVisibleMiniCards(track);
                }, 40);
              }, { passive: true });

              overlay.appendChild(track);

              var targetIdx = Math.max(0, Math.min(miniCarouselCards.length - 1, currentPage));
              var targetCard = miniCarouselCards[targetIdx];
              if (targetCard) {
                var targetLeft = targetCard.el.offsetLeft - Math.max(0, (track.clientWidth - targetCardW) * 0.5);
                track.scrollLeft = Math.max(0, targetLeft);
              }
              hydrateVisibleMiniCards(track);

              if (!isEInk) {
                track.style.transition = 'none';
                track.style.transform = 'scale(1.22)';
                requestAnimationFrame(function() {
                  if (myToken !== miniCarouselAnimToken) return;
                  overlay.style.opacity = '1';
                  track.style.transition = 'transform 240ms cubic-bezier(0.2, 0, 0, 1)';
                  track.style.transform = 'scale(1)';
                });
              }
            };

            // --- Straight Horizontal Slide Page Turn with Vertical Cast Shadow (matches Play Books Slide) ---
            function buildSpreadContentNode(leftPageIdx, stageW) {
              var wrap = document.createElement('div');
              wrap.style.position = 'relative';
              wrap.style.width = stageW + 'px';
              wrap.style.height = '100%';
              wrap.style.overflow = 'hidden';
              wrap.style.backgroundColor = '$bgColor';
              if (!isSpread) {
                wrap.appendChild(buildPageClipNode(leftPageIdx, stageW, false, false, false));
              } else {
                var leftHalf = document.createElement('div');
                leftHalf.className = 'static-half';
                leftHalf.style.left = '0px';
                leftHalf.style.width = pageWidth + 'px';
                leftHalf.appendChild(buildPageClipNode(leftPageIdx, pageWidth, false, false, false));

                var rightHalf = document.createElement('div');
                rightHalf.className = 'static-half';
                rightHalf.style.left = pageWidth + 'px';
                rightHalf.style.width = (stageW - pageWidth) + 'px';
                rightHalf.appendChild(buildPageClipNode(leftPageIdx + 1, pageWidth, false, false, false));

                wrap.appendChild(leftHalf);
                wrap.appendChild(rightHalf);

                var spineLine = document.createElement('div');
                spineLine.style.position = 'absolute';
                spineLine.style.top = '0';
                spineLine.style.bottom = '0';
                spineLine.style.left = pageWidth + 'px';
                spineLine.style.width = isEInk ? '1px' : '28px';
                spineLine.style.marginLeft = isEInk ? '0px' : '-14px';
                spineLine.style.pointerEvents = 'none';
                spineLine.style.zIndex = '5';
                spineLine.style.background = isEInk
                  ? 'rgba(0,0,0,0.35)'
                  : 'linear-gradient(to right, rgba(0,0,0,0) 0%, $spineDarkColor 48%, rgba(0,0,0,0.18) 50%, $spineDarkColor 52%, rgba(0,0,0,0) 100%)';
                wrap.appendChild(spineLine);
              }
              return wrap;
            }

            function buildSnapshotSpreadNode(leftHtml, rightHtml, stageW) {
              var wrap = document.createElement('div');
              wrap.style.position = 'relative';
              wrap.style.width = stageW + 'px';
              wrap.style.height = '100%';
              wrap.style.overflow = 'hidden';
              wrap.style.backgroundColor = '$bgColor';

              if (!isSpread) {
                wrap.innerHTML = leftHtml || '';
              } else {
                var leftHalf = document.createElement('div');
                leftHalf.className = 'static-half';
                leftHalf.style.left = '0px';
                leftHalf.style.width = pageWidth + 'px';
                leftHalf.innerHTML = leftHtml || '';

                var rightHalf = document.createElement('div');
                rightHalf.className = 'static-half';
                rightHalf.style.left = pageWidth + 'px';
                rightHalf.style.width = (stageW - pageWidth) + 'px';
                rightHalf.innerHTML = rightHtml || '';

                wrap.appendChild(leftHalf);
                wrap.appendChild(rightHalf);

                var spineLine = document.createElement('div');
                spineLine.style.position = 'absolute';
                spineLine.style.top = '0';
                spineLine.style.bottom = '0';
                spineLine.style.left = pageWidth + 'px';
                spineLine.style.width = isEInk ? '1px' : '28px';
                spineLine.style.marginLeft = isEInk ? '0px' : '-14px';
                spineLine.style.pointerEvents = 'none';
                spineLine.style.zIndex = '5';
                spineLine.style.background = isEInk
                  ? 'rgba(0,0,0,0.35)'
                  : 'linear-gradient(to right, rgba(0,0,0,0) 0%, $spineDarkColor 48%, rgba(0,0,0,0.18) 50%, $spineDarkColor 52%, rgba(0,0,0,0) 100%)';
                wrap.appendChild(spineLine);
              }
              return wrap;
            }

            function buildBlankPageNode(widthPx) {
              var blank = document.createElement('div');
              blank.style.position = 'relative';
              blank.style.width = widthPx + 'px';
              blank.style.height = '100%';
              blank.style.overflow = 'hidden';
              blank.style.backgroundColor = '$bgColor';
              return blank;
            }

            function buildAdjacentPreviewNode(isNext, stageW) {
              var tplId = isNext ? 'next-chapter-preview' : 'prev-chapter-preview';
              var tpl = document.getElementById(tplId);
              if (!tpl || !tpl.innerHTML || !tpl.innerHTML.trim()) {
                return buildBlankPageNode(stageW);
              }
              var wrap = document.createElement('div');
              wrap.style.position = 'relative';
              wrap.style.width = stageW + 'px';
              wrap.style.height = '100%';
              wrap.style.overflow = 'hidden';
              wrap.style.backgroundColor = '$bgColor';

              var slotW = isSpread ? pageWidth : stageW;
              var slot = document.createElement('div');
              slot.style.position = 'absolute';
              slot.style.top = '0px';
              slot.style.bottom = '0px';
              slot.style.left = (!isNext && isSpread) ? (stageW - slotW) + 'px' : '0px';
              slot.style.width = slotW + 'px';
              slot.setAttribute('data-preview-slot', '1');
              slot.style.overflow = 'hidden';
              slot.style.boxSizing = 'border-box';
              slot.style.paddingTop = TOP_PAD + 'px';
              slot.style.paddingBottom = BOTTOM_PAD + 'px';
              slot.style.backgroundColor = '$bgColor';

              var win = document.createElement('div');
              win.style.position = 'relative';
              win.style.width = '100%';
              win.style.height = maxPageHeight + 'px';
              win.style.overflow = 'hidden';

              var content = document.createElement('div');
              content.className = 'epub-preview-content';
              content.innerHTML = tpl.innerHTML;
              if (!isNext) {
                content.setAttribute('data-align-tail', '1');
              }
              win.appendChild(content);
              slot.appendChild(win);
              wrap.appendChild(slot);
              return wrap;
            }

            function alignAdjacentPreviewTails(rootNode) {
              if (!rootNode) return;
              var tails = rootNode.querySelectorAll('.epub-preview-content');
              for (var i = 0; i < tails.length; i++) {
                var el = tails[i];
                uncollapseMediaAncestors(el);
                var winEl = el.parentElement;
                if (!winEl) continue;
                if (el.getAttribute('data-align-tail') === '1') {
                  var slices = computePageSlices(winEl, el, maxPageHeight);
                  if (slices && slices.length > 0) {
                    var last = slices[slices.length - 1];
                    var safeStart = Math.max(0, Math.floor(last.start));
                    var sliceH = Math.max(1, Math.min(maxPageHeight, Math.floor(last.end - safeStart)));
                    winEl.style.height = sliceH + 'px';
                    el.style.transform = 'translateY(-' + safeStart + 'px)';
                  }
                } else {
                  var bands = collectLineBands(winEl, el);
                  var lastSafeBottom = 0;
                  var hasBand = false;
                  for (var bIdx = 0; bIdx < bands.length; bIdx++) {
                    var b = bands[bIdx];
                    if ((b.bottom + GLYPH_PAD) <= maxPageHeight) {
                      lastSafeBottom = Math.max(lastSafeBottom, b.bottom);
                      hasBand = true;
                    } else {
                      if (hasBand && lastSafeBottom > 2) {
                        var cutY = (b.top > lastSafeBottom)
                          ? Math.round((lastSafeBottom + b.top) * 0.5)
                          : Math.floor(b.top);
                        winEl.style.height = Math.min(maxPageHeight, Math.max(1, cutY)) + 'px';
                      }
                      break;
                    }
                  }
                }
              }
            }

            function sanitizeSnapshotHtml(rawHtml) {
              if (!rawHtml) return '';
              if (rawHtml.length <= 900000) return rawHtml;
              return rawHtml.replace(/src="data:image\/[^"]+"/gi, 'src=""');
            }

            function captureCurrentSpreadSnapshot() {
              var leftNode = buildPageClipNode(currentPage, pageWidth, false, false, false);
              leftNode.style.width = '100%';
              var leftHtml = sanitizeSnapshotHtml(leftNode.outerHTML);
              var rightHtml = '';
              if (isSpread && (currentPage + 1 < pageSlices.length)) {
                var rightNode = buildPageClipNode(currentPage + 1, pageWidth, false, false, false);
                rightNode.style.width = '100%';
                rightHtml = sanitizeSnapshotHtml(rightNode.outerHTML);
              }
              return { left: leftHtml, right: rightHtml };
            }

            function mountSlideShell(overlay, stageW, underNode, sheetNode, forward, fromPage, toPage) {
              overlay.innerHTML = '';
              overlay.style.display = 'block';
              overlay.style.backgroundColor = 'transparent';

              var stage = document.createElement('div');
              stage.className = 'fold-stage';

              var underLayer = document.createElement('div');
              underLayer.className = 'fold-layer';
              underLayer.appendChild(underNode);

              var sheet = document.createElement('div');
              sheet.className = 'slide-sheet';
              var sheetInner = document.createElement('div');
              sheetInner.className = 'slide-sheet-inner';
              sheetInner.appendChild(sheetNode);
              sheet.appendChild(sheetInner);

              var edgeShadow = document.createElement('div');
              edgeShadow.className = 'slide-edge-shadow';
              if (!isEInk) sheet.appendChild(edgeShadow);

              stage.appendChild(underLayer);
              stage.appendChild(sheet);
              overlay.appendChild(stage);

              turnNodes = {
                overlay: overlay,
                sheet: sheet,
                edgeShadow: edgeShadow,
                stageW: stageW,
                forward: forward
              };
              turnFromPage = fromPage;
              turnToPage = toPage;
              turnForward = forward;
              turnActive = true;
              isAnimating = true;
            }

            function beginTurnOverlay(fromPage, toPage, forward, startY) {
              var overlay = document.getElementById('curl-overlay');
              if (!overlay) return false;
              if (turnRafId) {
                cancelAnimationFrame(turnRafId);
                turnRafId = 0;
              }
              var stageW = fullViewportWidth;
              var underNode = forward
                ? buildSpreadContentNode(toPage, stageW)
                : buildSpreadContentNode(fromPage, stageW);
              var sheetNode = forward
                ? buildSpreadContentNode(fromPage, stageW)
                : buildSpreadContentNode(toPage, stageW);
              mountSlideShell(overlay, stageW, underNode, sheetNode, forward, fromPage, toPage);
              return true;
            }

            // Finger-following straight slide at page 0 when dragging backward into the previous chapter
            function beginBoundaryBackwardDragOverlay(startY) {
              var overlay = document.getElementById('curl-overlay');
              if (!overlay) return false;
              if (turnRafId) {
                cancelAnimationFrame(turnRafId);
                turnRafId = 0;
              }
              var stageW = fullViewportWidth;
              boundaryDragMode = -1;
              var prevNode = buildAdjacentPreviewNode(false, stageW);
              mountSlideShell(
                overlay,
                stageW,
                buildSpreadContentNode(currentPage, stageW),
                prevNode,
                false,
                currentPage,
                currentPage
              );
              if (turnNodes) turnNodes.boundaryPreviewNode = prevNode;
              alignAdjacentPreviewTails(prevNode);
              return true;
            }

            // Finger-following straight slide at last page when dragging forward into the next chapter
            function beginBoundaryForwardDragOverlay(startY) {
              var overlay = document.getElementById('curl-overlay');
              if (!overlay) return false;
              if (turnRafId) {
                cancelAnimationFrame(turnRafId);
                turnRafId = 0;
              }
              var stageW = fullViewportWidth;
              boundaryDragMode = 1;
              var nextNode = buildAdjacentPreviewNode(true, stageW);
              mountSlideShell(
                overlay,
                stageW,
                nextNode,
                buildSpreadContentNode(currentPage, stageW),
                true,
                currentPage,
                currentPage
              );
              if (turnNodes) turnNodes.boundaryPreviewNode = nextNode;
              alignAdjacentPreviewTails(nextNode);
              return true;
            }

            function captureBoundaryPreviewSnapshot(previewNode, dir) {
              if (!previewNode) {
                return { left: sanitizeSnapshotHtml(buildBlankPageNode(pageWidth).outerHTML), right: '' };
              }
              var slot = previewNode.querySelector('[data-preview-slot="1"]');
              if (!slot) {
                var blankHtml = sanitizeSnapshotHtml(previewNode.innerHTML || buildBlankPageNode(pageWidth).outerHTML);
                return { left: blankHtml, right: isSpread ? blankHtml : '' };
              }
              if (!isSpread) {
                return { left: sanitizeSnapshotHtml(previewNode.innerHTML), right: '' };
              }
              var clone = slot.cloneNode(true);
              clone.style.left = '0px';
              clone.style.width = '100%';
              var slotHtml = sanitizeSnapshotHtml(clone.outerHTML);
              var emptyHtml = sanitizeSnapshotHtml(buildBlankPageNode(pageWidth).outerHTML);
              return dir > 0
                ? { left: slotHtml, right: emptyHtml }
                : { left: emptyHtml, right: slotHtml };
            }

            // Finishes the entire horizontal slide inside the current WebView before loading the adjacent chapter
            function finishBoundaryTurnAndNavigate(dir, durationMs) {
              if (!turnNodes) {
                var fallbackSnap = captureCurrentSpreadSnapshot();
                if (window.BiblitecaBridge && window.BiblitecaBridge.onChapterBoundaryTurn) {
                  window.BiblitecaBridge.onChapterBoundaryTurn(dir, fallbackSnap.left, fallbackSnap.right, 1.0, 0.5);
                }
                return;
              }
              if (turnRafId) {
                cancelAnimationFrame(turnRafId);
                turnRafId = 0;
              }
              boundaryDragMode = 0;
              turnActive = false;
              isAnimating = true;
              var previewNode = turnNodes.boundaryPreviewNode;
              var startP = turnProgress;
              var startTime = performance.now();
              var dur = Math.max(100, durationMs || 220);

              function tick(now) {
                var t = Math.min(1, (now - startTime) / dur);
                var eased = 1 - Math.pow(1 - t, 3);
                turnProgress = startP + (1 - startP) * eased;
                renderPaperFold(turnProgress, 0);
                if (t < 1) {
                  turnRafId = requestAnimationFrame(tick);
                } else {
                  turnRafId = 0;
                  var settled = captureBoundaryPreviewSnapshot(previewNode, dir);
                  if (window.BiblitecaBridge && window.BiblitecaBridge.onChapterBoundaryTurn) {
                    window.BiblitecaBridge.onChapterBoundaryTurn(dir, settled.left, settled.right, 1.0, 0.5);
                  }
                }
              }

              turnRafId = requestAnimationFrame(tick);
            }

            // Completes the straight horizontal slide into the newly loaded previous chapter's last page
            function startEntryBackwardTurn(targetLastPage) {
              var overlay = document.getElementById('curl-overlay');
              if (!overlay) return;
              if (entryStartProgress >= 0.99) {
                // Outgoing chapter already completed the full slide to p=1.0; reveal once the live page paints.
                requestAnimationFrame(function() {
                  requestAnimationFrame(function() {
                    overlay.style.display = 'none';
                    overlay.innerHTML = '';
                  });
                });
                return;
              }
              var underLeftHolder = document.getElementById('entry-under-left');
              var underRightHolder = document.getElementById('entry-under-right');
              var fromLeftHtml = underLeftHolder ? underLeftHolder.innerHTML : '';
              var fromRightHtml = underRightHolder ? underRightHolder.innerHTML : '';
              if (!fromLeftHtml && !fromRightHtml) {
                overlay.style.display = 'none';
                overlay.innerHTML = '';
                return;
              }
              var stageW = fullViewportWidth;
              mountSlideShell(
                overlay,
                stageW,
                buildSnapshotSpreadNode(fromLeftHtml, fromRightHtml, stageW),
                buildSpreadContentNode(targetLastPage, stageW),
                false,
                targetLastPage,
                targetLastPage
              );
              turnProgress = entryStartProgress;
              renderPaperFold(turnProgress, 0);
              var remainingMs = Math.max(150, Math.round(300 * (1 - entryStartProgress)));
              finishTurnAnimation(true, remainingMs);
            }

            // Completes the straight horizontal slide into the newly loaded next chapter's page 0
            function startEntryForwardTurn() {
              var overlay = document.getElementById('curl-overlay');
              if (!overlay) return;
              if (entryStartProgress >= 0.99) {
                // Outgoing chapter already completed the full slide to p=1.0; reveal once the live page paints.
                requestAnimationFrame(function() {
                  requestAnimationFrame(function() {
                    overlay.style.display = 'none';
                    overlay.innerHTML = '';
                  });
                });
                return;
              }
              var underLeftHolder = document.getElementById('entry-under-left');
              var underRightHolder = document.getElementById('entry-under-right');
              var fromLeftHtml = underLeftHolder ? underLeftHolder.innerHTML : '';
              var fromRightHtml = underRightHolder ? underRightHolder.innerHTML : '';
              if (!fromLeftHtml && !fromRightHtml) {
                overlay.style.display = 'none';
                overlay.innerHTML = '';
                return;
              }
              var stageW = fullViewportWidth;
              mountSlideShell(
                overlay,
                stageW,
                buildSpreadContentNode(0, stageW),
                buildSnapshotSpreadNode(fromLeftHtml, fromRightHtml, stageW),
                true,
                0,
                0
              );
              turnProgress = entryStartProgress;
              renderPaperFold(turnProgress, 0);
              var remainingMs = Math.max(150, Math.round(300 * (1 - entryStartProgress)));
              finishTurnAnimation(true, remainingMs);
            }

            // Renders straight horizontal slide for progress p in [0..1]
            function renderPaperFold(progress, fingerY) {
              if (!turnNodes || !turnNodes.sheet) return;
              var p = Math.max(0, Math.min(1, progress));
              var w = turnNodes.stageW;
              // Forward: current page slides from 0 -> -W; Backward: previous page slides from -W -> 0
              var tx = turnNodes.forward ? (-p * w) : ((p - 1) * w);
              var tr = 'translate3d(' + tx.toFixed(1) + 'px, 0px, 0px)';
              turnNodes.sheet.style.transform = tr;
              turnNodes.sheet.style.webkitTransform = tr;
              if (turnNodes.edgeShadow) {
                var edgeAlpha = Math.sin(p * Math.PI);
                turnNodes.edgeShadow.style.opacity = String(Math.max(0, Math.min(1, edgeAlpha * 1.15)).toFixed(3));
              }
            }

            function finishTurnAnimation(commit, durationMs) {
              var startP = turnProgress;
              var targetP = commit ? 1 : 0;
              var startTime = performance.now();
              var dur = Math.max(120, durationMs || 240);

              function tick(now) {
                var t = Math.min(1, (now - startTime) / dur);
                var eased = 1 - Math.pow(1 - t, 3);
                turnProgress = startP + (targetP - startP) * eased;
                renderPaperFold(turnProgress, 0);
                if (t < 1) {
                  turnRafId = requestAnimationFrame(tick);
                } else {
                  turnRafId = 0;
                  var finalPage = commit ? turnToPage : turnFromPage;
                  currentPage = finalPage;
                  applyLiveOffset(currentPage);
                  if (turnNodes && turnNodes.overlay) {
                    turnNodes.overlay.style.display = 'none';
                    turnNodes.overlay.innerHTML = '';
                  }
                  turnNodes = null;
                  turnActive = false;
                  isAnimating = false;
                  reportProgress(0, currentPage, totalPages);
                  if (commit && currentPage + stepPages >= totalPages) {
                    reportChapterEnd();
                  }
                }
              }

              turnRafId = requestAnimationFrame(tick);
            }

            function runAutoTurn(oldPage, newPage, forward) {
              if (!beginTurnOverlay(oldPage, newPage, forward, fullViewportHeight * 0.5)) {
                currentPage = newPage;
                applyLiveOffset(currentPage);
                reportProgress(0, currentPage, totalPages);
                return;
              }
              turnProgress = 0;
              renderPaperFold(0, 0);
              finishTurnAnimation(true, 290);
            }

            // Return explicit status: 'turned' | 'busy' | 'boundary' | 'boundary_animating'
            window.biblitecaNextPage = function() {
              if (!isPaged) return 'boundary';
              if (isAnimating) return 'busy';
              var nextTarget = currentPage + stepPages;
              if (nextTarget < totalPages) {
                if (isEInk) {
                  currentPage = nextTarget;
                  applyLiveOffset(currentPage);
                  reportProgress(0, currentPage, totalPages);
                  if (window.BiblitecaBridge && window.BiblitecaBridge.onEInkRefresh) {
                    window.BiblitecaBridge.onEInkRefresh();
                  }
                  if (currentPage + stepPages >= totalPages) {
                    reportChapterEnd();
                  }
                } else {
                  runAutoTurn(currentPage, nextTarget, true);
                }
                return 'turned';
              }
              if (hasNextChapter && !isEInk && window.BiblitecaBridge && window.BiblitecaBridge.onChapterBoundaryTurn) {
                if (beginBoundaryForwardDragOverlay(fullViewportHeight * 0.5)) {
                  turnProgress = 0;
                  renderPaperFold(0, 0);
                  finishBoundaryTurnAndNavigate(1, 260);
                } else {
                  var snap = captureCurrentSpreadSnapshot();
                  isAnimating = true;
                  window.BiblitecaBridge.onChapterBoundaryTurn(1, snap.left, snap.right, 0, 0.78);
                }
                return 'boundary_animating';
              }
              return 'boundary';
            };

            window.biblitecaPrevPage = function() {
              if (!isPaged) return 'boundary';
              if (isAnimating) return 'busy';
              if (currentPage > 0) {
                var prevTarget = Math.max(0, currentPage - stepPages);
                if (isEInk) {
                  currentPage = prevTarget;
                  applyLiveOffset(currentPage);
                  reportProgress(0, currentPage, totalPages);
                  if (window.BiblitecaBridge && window.BiblitecaBridge.onEInkRefresh) {
                    window.BiblitecaBridge.onEInkRefresh();
                  }
                } else {
                  runAutoTurn(currentPage, prevTarget, false);
                }
                return 'turned';
              }
              if (hasPrevChapter && !isEInk && window.BiblitecaBridge && window.BiblitecaBridge.onChapterBoundaryTurn) {
                if (beginBoundaryBackwardDragOverlay(fullViewportHeight * 0.5)) {
                  turnProgress = 0;
                  renderPaperFold(0, 0);
                  finishBoundaryTurnAndNavigate(-1, 260);
                } else {
                  var snap = captureCurrentSpreadSnapshot();
                  isAnimating = true;
                  window.BiblitecaBridge.onChapterBoundaryTurn(-1, snap.left, snap.right, 0, 0.78);
                }
                return 'boundary_animating';
              }
              return 'boundary';
            };

            window.biblitecaScrollPageDown = function() {
              if (isPaged) return window.biblitecaNextPage();
              var maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
              var curY = Math.round(window.scrollY || 0);
              if (curY >= maxScroll - 8) {
                reportChapterEnd();
                return 'boundary';
              }
              var step = Math.max(120, Math.round(window.innerHeight * 0.88));
              var nextY = Math.min(maxScroll, curY + step);
              window.scrollTo({ top: nextY, behavior: isEInk ? 'instant' : 'smooth' });
              reportProgress(nextY, 0, 1);
              if (isEInk && window.BiblitecaBridge && window.BiblitecaBridge.onEInkRefresh) {
                window.BiblitecaBridge.onEInkRefresh();
              }
              if (nextY >= maxScroll - 48) reportChapterEnd();
              return 'turned';
            };

            window.biblitecaScrollPageUp = function() {
              if (isPaged) return window.biblitecaPrevPage();
              var curY = Math.round(window.scrollY || 0);
              if (curY <= 8) return 'boundary';
              var step = Math.max(120, Math.round(window.innerHeight * 0.88));
              var prevY = Math.max(0, curY - step);
              window.scrollTo({ top: prevY, behavior: isEInk ? 'instant' : 'smooth' });
              reportProgress(prevY, 0, 1);
              if (isEInk && window.BiblitecaBridge && window.BiblitecaBridge.onEInkRefresh) {
                window.BiblitecaBridge.onEInkRefresh();
              }
              return 'turned';
            };

            window.biblitecaGoToPage = function(targetPage) {
              if (!isPaged) return;
              if (turnRafId) {
                cancelAnimationFrame(turnRafId);
                turnRafId = 0;
              }
              turnActive = false;
              isAnimating = false;
              turnNodes = null;
              var overlay = document.getElementById('curl-overlay');
              if (overlay) {
                overlay.style.display = 'none';
                overlay.innerHTML = '';
              }
              currentPage = clampSpreadPage(targetPage);
              applyLiveOffset(currentPage);
              reportProgress(0, currentPage, totalPages);
              if (isEInk && window.BiblitecaBridge && window.BiblitecaBridge.onEInkRefresh) {
                window.BiblitecaBridge.onEInkRefresh();
              }
              if (currentPage + stepPages >= totalPages) {
                reportChapterEnd();
              }
            };

            window.biblitecaScrollToY = function(scrollY) {
              if (isPaged) return;
              window.scrollTo({ top: Math.max(0, scrollY), behavior: isEInk ? 'instant' : 'smooth' });
              reportProgress(Math.max(0, scrollY), 0, 1);
            };

            function jumpToDomElement(el) {
              if (!el) return;
              if (isPaged) {
                var container = document.getElementById('reader-content');
                var prevT = container.style.transform;
                container.style.transform = 'translateY(0px)';
                var targetY = el.getBoundingClientRect().top - container.getBoundingClientRect().top;
                container.style.transform = prevT;
                var targetPage = 0;
                for (var i = 0; i < pageSlices.length; i++) {
                  if (targetY >= pageSlices[i].start - 4) targetPage = i;
                }
                window.biblitecaGoToPage(targetPage);
              } else {
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                reportProgress(Math.round(window.scrollY || 0), 0, 1);
              }
            }

            window.biblitecaScrollToAnchor = function(anchor) {
              if (!anchor) return;
              var el = document.getElementById(anchor) || document.getElementsByName(anchor)[0];
              if (el) jumpToDomElement(el);
            };

            window.biblitecaFindAndJump = function(query) {
              var clean = normalizeText(query).toLowerCase();
              if (!clean) return false;
              var container = document.getElementById('reader-content');
              if (!container || !document.createTreeWalker) return false;
              var walker = document.createTreeWalker(container, NodeFilter.SHOW_TEXT, null);
              var node;
              while ((node = walker.nextNode())) {
                if (!node.nodeValue) continue;
                var idx = node.nodeValue.toLowerCase().indexOf(clean);
                if (idx >= 0) {
                  try {
                    var r = document.createRange();
                    r.setStart(node, idx);
                    r.setEnd(node, Math.min(node.nodeValue.length, idx + clean.length));
                    var flash = document.createElement('mark');
                    flash.className = 'bib-search-flash';
                    r.surroundContents(flash);
                    jumpToDomElement(flash);
                    setTimeout(function() {
                      if (flash.parentNode) {
                        var p = flash.parentNode;
                        while (flash.firstChild) p.insertBefore(flash.firstChild, flash);
                        p.removeChild(flash);
                        p.normalize();
                      }
                    }, 2600);
                    return true;
                  } catch (e) {
                    jumpToDomElement(node.parentElement);
                    return true;
                  }
                }
              }
              return false;
            };

            // Selection observer: keeps popup open steadily while user drags blue selection handles
            document.addEventListener('selectionchange', function() {
              if (selectionTimer) clearTimeout(selectionTimer);
              selectionTimer = setTimeout(function() {
                var sel = window.getSelection ? window.getSelection() : null;
                var text = sel ? sel.toString().trim() : '';
                if (text.length > 0 && sel.rangeCount > 0) {
                  var rect = sel.getRangeAt(0).getBoundingClientRect();
                  var vw = Math.max(1, window.innerWidth || 1);
                  var vh = Math.max(1, window.innerHeight || 1);
                  var topF = Math.max(0, Math.min(1, rect.top / vh));
                  var bottomF = Math.max(0, Math.min(1, rect.bottom / vh));
                  var centerXF = Math.max(0.08, Math.min(0.92, ((rect.left + rect.right) * 0.5) / vw));
                  if (window.BiblitecaBridge && window.BiblitecaBridge.onTextSelected) {
                    window.BiblitecaBridge.onTextSelected(text, topF, bottomF, centerXF);
                  }
                } else {
                  if (window.BiblitecaBridge && window.BiblitecaBridge.onSelectionCleared) {
                    window.BiblitecaBridge.onSelectionCleared();
                  }
                }
              }, 180);
            });

            // Touch gestures: interactive 3D book-leaf drag + 3-zone tap (respecting active text selection)
            var touchStartX = 0;
            var touchStartY = 0;
            var touchStartTime = 0;
            var isMultiTouch = false;
            var hadSelectionOnStart = false;
            var boundarySwipeDir = 0;
            var dragTracking = false;

            document.addEventListener('touchstart', function(e) {
              if (miniCarouselOpen) return;
              if (e.touches.length === 1) {
                isMultiTouch = false;
                touchStartX = e.touches[0].clientX;
                touchStartY = e.touches[0].clientY;
                touchStartTime = Date.now();
                turnLastX = touchStartX;
                turnLastTime = touchStartTime;
                turnVelocity = 0;
                boundarySwipeDir = 0;
                dragTracking = false;
                hadSelectionOnStart = hasActiveSelection();
              } else {
                isMultiTouch = true;
              }
            }, { passive: true });

            document.addEventListener('touchmove', function(e) {
              if (miniCarouselOpen || !isPaged || isMultiTouch || e.touches.length !== 1) return;
              if (hadSelectionOnStart || hasActiveSelection()) return;

              var x = e.touches[0].clientX;
              var y = e.touches[0].clientY;
              var dx = x - touchStartX;
              var dy = y - touchStartY;

              if (!dragTracking) {
                if (Math.abs(dx) > 12 && Math.abs(dx) > Math.abs(dy) * 1.2) {
                  dragTracking = true;
                  var forward = dx < 0;
                  if (forward) {
                    var nextTarget = currentPage + stepPages;
                    if (nextTarget >= totalPages) {
                      if (hasNextChapter && !isEInk && !isAnimating && window.BiblitecaBridge && window.BiblitecaBridge.onChapterBoundaryTurn) {
                        beginBoundaryForwardDragOverlay(y);
                      } else {
                        boundarySwipeDir = 1;
                      }
                    } else if (!isEInk && !isAnimating) {
                      beginTurnOverlay(currentPage, nextTarget, true, y);
                    }
                  } else {
                    if (currentPage <= 0) {
                      if (hasPrevChapter && !isEInk && !isAnimating && window.BiblitecaBridge && window.BiblitecaBridge.onChapterBoundaryTurn) {
                        beginBoundaryBackwardDragOverlay(y);
                      } else {
                        boundarySwipeDir = -1;
                      }
                    } else if (!isEInk && !isAnimating) {
                      var prevTarget = Math.max(0, currentPage - stepPages);
                      beginTurnOverlay(currentPage, prevTarget, false, y);
                    }
                  }
                } else {
                  return;
                }
              }

              if (turnActive) {
                if (e.cancelable) e.preventDefault();
                var now = Date.now();
                var dt = Math.max(1, now - turnLastTime);
                turnVelocity = (x - turnLastX) / dt;
                turnLastX = x;
                turnLastTime = now;
                turnFingerX = x;
                turnFingerY = y;

                var dragSpan = Math.max(160, fullViewportWidth * 0.85);
                turnProgress = turnForward
                  ? Math.max(0, Math.min(1, (touchStartX - x) / dragSpan))
                  : Math.max(0, Math.min(1, (x - touchStartX) / dragSpan));
                renderPaperFold(turnProgress, y);
              }
            }, { passive: false });

            document.addEventListener('touchend', function(e) {
              if (miniCarouselOpen) return;
              if (isMultiTouch || e.changedTouches.length !== 1) return;
              var endX = e.changedTouches[0].clientX;
              var endY = e.changedTouches[0].clientY;
              var dx = endX - touchStartX;
              var dy = endY - touchStartY;
              var dt = Date.now() - touchStartTime;

              if (turnActive) {
                var fastFlick = turnForward ? (turnVelocity < -0.32) : (turnVelocity > 0.32);
                var commit = turnProgress > 0.25 || fastFlick;
                if (boundaryDragMode !== 0) {
                  var bDir = boundaryDragMode;
                  boundaryDragMode = 0;
                  dragTracking = false;
                  if (commit && window.BiblitecaBridge && window.BiblitecaBridge.onChapterBoundaryTurn) {
                    var remMs = Math.max(120, Math.round(250 * (1 - turnProgress)));
                    finishBoundaryTurnAndNavigate(bDir, remMs);
                  } else {
                    finishTurnAnimation(false, 210);
                  }
                  return;
                }
                finishTurnAnimation(commit, 230);
                dragTracking = false;
                return;
              }

              if (isPaged && boundarySwipeDir !== 0 && Math.abs(dx) > 48 && !hadSelectionOnStart) {
                var dir = boundarySwipeDir;
                boundarySwipeDir = 0;
                dragTracking = false;
                if (window.BiblitecaBridge) {
                  window.BiblitecaBridge.onChapterBoundarySwipe(dir);
                }
                return;
              }

              // E-Ink instant swipe in paged mode
              if (isPaged && isEInk && !hadSelectionOnStart && Math.abs(dx) > 44 && Math.abs(dx) > Math.abs(dy) * 1.25) {
                if (dx < 0) {
                  if (window.biblitecaNextPage() === 'boundary' && window.BiblitecaBridge) {
                    window.BiblitecaBridge.onChapterBoundarySwipe(1);
                  }
                } else {
                  if (window.biblitecaPrevPage() === 'boundary' && window.BiblitecaBridge) {
                    window.BiblitecaBridge.onChapterBoundarySwipe(-1);
                  }
                }
                return;
              }

              // Quick tap detection -> highlight tap OR left/center/right zone
              if (Math.abs(dx) < 18 && Math.abs(dy) < 18 && dt < 350) {
                if (hadSelectionOnStart || hasActiveSelection()) {
                  return; // Let tap clear selection without turning page or opening chrome
                }
                var targetEl = e.target;
                if (targetEl && targetEl.closest) {
                  var hlEl = targetEl.closest('mark.bib-hl');
                  if (hlEl) {
                    var hlId = hlEl.getAttribute('data-hl-id');
                    if (hlId && window.BiblitecaBridge && window.BiblitecaBridge.onHighlightTapped) {
                      window.BiblitecaBridge.onHighlightTapped(hlId);
                      return;
                    }
                  }
                  if (targetEl.closest('a, button, input, select, textarea, summary')) {
                    return;
                  }
                }
                var vwTap = window.innerWidth || document.documentElement.clientWidth || 1;
                var zone = (endX < vwTap * 0.25) ? 'left' : ((endX > vwTap * 0.75) ? 'right' : 'center');
                if (window.BiblitecaBridge && window.BiblitecaBridge.onReaderTapZone) {
                  window.BiblitecaBridge.onReaderTapZone(zone);
                }
              }
            }, { passive: true });

            if (isPaged) {
              function scheduleRelayout() {
                if (isAnimating) return;
                if (resizeDebounce) clearTimeout(resizeDebounce);
                resizeDebounce = setTimeout(function() {
                  if (!isAnimating) setupPaged(false);
                }, 80);
              }
              window.addEventListener('resize', scheduleRelayout);
              if (window.visualViewport) {
                window.visualViewport.addEventListener('resize', scheduleRelayout);
              }
              if (typeof ResizeObserver !== 'undefined') {
                var rc = document.getElementById('reader-content');
                if (rc) {
                  var ro = new ResizeObserver(scheduleRelayout);
                  ro.observe(rc);
                }
              }
            }

            var scrollTimer = null;
            window.addEventListener('scroll', function() {
              if (isPaged) return;
              if (scrollTimer) clearTimeout(scrollTimer);
              scrollTimer = setTimeout(function() {
                var y = Math.round(window.scrollY || 0);
                var maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
                reportProgress(y, 0, 1);
                if (maxScroll <= 10 || y >= maxScroll - 48) reportChapterEnd();
              }, 160);
            });

            function bindImageRelayoutListeners() {
              if (!isPaged) return;
              var container = document.getElementById('reader-content');
              if (!container) return;
              var imgs = container.querySelectorAll('img');
              var relayoutTimer = null;
              function scheduleRelayout() {
                if (relayoutTimer) clearTimeout(relayoutTimer);
                relayoutTimer = setTimeout(function() {
                  if (!isAnimating) setupPaged(true);
                }, 40);
              }
              for (var i = 0; i < imgs.length; i++) {
                var img = imgs[i];
                if (!img.complete || img.naturalHeight === 0) {
                  img.addEventListener('load', scheduleRelayout);
                  img.addEventListener('error', scheduleRelayout);
                  if (img.decode) {
                    img.decode().then(scheduleRelayout, scheduleRelayout);
                  }
                }
              }
            }

            function uncollapseMediaAncestors(root) {
              if (!root || !window.getComputedStyle) return;
              var maxImgH = Math.max(180, maxPageHeight - 16);
              var media = root.querySelectorAll('img, svg');
              for (var i = 0; i < media.length; i++) {
                var el = media[i];
                var tag = (el.tagName || '').toLowerCase();
                el.style.setProperty('max-height', maxImgH + 'px', 'important');
                el.style.setProperty('max-width', '100%', 'important');
                el.style.setProperty('visibility', 'visible', 'important');
                el.style.setProperty('opacity', '1', 'important');
                if (tag === 'img') {
                  var imCs = window.getComputedStyle(el);
                  var pEl = el.parentElement;
                  var pText = pEl ? (pEl.textContent || '').replace(/\s+/g, '') : '';
                  if (pText.length === 0 || imCs.display === 'none' || el.getBoundingClientRect().width < 2) {
                    el.style.setProperty('display', 'block', 'important');
                    el.style.setProperty('margin', '10px auto', 'important');
                  }
                  el.style.setProperty('width', 'auto', 'important');
                  el.style.setProperty('height', 'auto', 'important');
                }
                var cur = el.parentElement;
                var steps = 0;
                while (cur && cur !== root && steps < 10) {
                  var cs = window.getComputedStyle(cur);
                  var r = cur.getBoundingClientRect();
                  if (cs.display === 'none') {
                    cur.style.setProperty('display', 'block', 'important');
                  }
                  if (cs.visibility === 'hidden' || cs.visibility === 'collapse') {
                    cur.style.setProperty('visibility', 'visible', 'important');
                  }
                  if (parseFloat(cs.opacity) === 0) {
                    cur.style.setProperty('opacity', '1', 'important');
                  }
                  if (cs.width === '0px' || cs.maxWidth === '0px' || r.width < 2) {
                    cur.style.setProperty('display', 'block', 'important');
                    cur.style.setProperty('width', 'auto', 'important');
                    cur.style.setProperty('max-width', '100%', 'important');
                  }
                  if (cs.height === '0px' || cs.maxHeight === '0px') {
                    cur.style.setProperty('height', 'auto', 'important');
                    cur.style.setProperty('max-height', 'none', 'important');
                  }
                  if (cs.overflow === 'hidden' && (r.height < 2 || r.width < 2)) {
                    cur.style.setProperty('overflow', 'visible', 'important');
                  }
                  if (cs.clip && cs.clip !== 'auto') {
                    cur.style.setProperty('clip', 'auto', 'important');
                  }
                  if (cs.clipPath && cs.clipPath !== 'none') {
                    cur.style.setProperty('clip-path', 'none', 'important');
                  }
                  cur = cur.parentElement;
                  steps++;
                }
              }
            }

            window.biblitecaGetImageDiagnostics = function() {
              try {
                var rc = document.getElementById('reader-content');
                var imgs = rc ? rc.querySelectorAll('img') : [];
                var svgs = rc ? rc.querySelectorAll('svg') : [];
                var links = document.querySelectorAll('link[rel=stylesheet]');
                var imgList = [];
                for (var i = 0; i < Math.min(imgs.length, 15); i++) {
                  var im = imgs[i];
                  var r = im.getBoundingClientRect();
                  var cs = window.getComputedStyle(im);
                  var src = im.getAttribute('src') || '';
                  if (src.indexOf('data:') === 0) src = src.substring(0, 42) + '…(' + src.length + 'b)';
                  var parents = [];
                  var p = im.parentElement;
                  var depth = 0;
                  while (p && p !== rc && depth < 6) {
                    var pcs = window.getComputedStyle(p);
                    var pr = p.getBoundingClientRect();
                    parents.push({
                      tag: (p.tagName || '').toLowerCase(),
                      cls: p.className || '',
                      disp: pcs.display,
                      wh: pcs.width + '/' + pcs.height,
                      max: pcs.maxWidth + '/' + pcs.maxHeight,
                      ov: pcs.overflow,
                      rect: Math.round(pr.width) + 'x' + Math.round(pr.height),
                      st: (p.getAttribute('style') || '').substring(0, 80)
                    });
                    p = p.parentElement;
                    depth++;
                  }
                  imgList.push({
                    src: src,
                    ok: im.complete,
                    nat: im.naturalWidth + 'x' + im.naturalHeight,
                    rect: Math.round(r.width) + 'x' + Math.round(r.height),
                    css: cs.display + '/' + cs.visibility + '/' + cs.opacity,
                    wh: cs.width + '/' + cs.height,
                    max: cs.maxWidth + '/' + cs.maxHeight,
                    parents: parents
                  });
                }
                var svgList = [];
                for (var j = 0; j < Math.min(svgs.length, 10); j++) {
                  var sv = svgs[j];
                  var sr = sv.getBoundingClientRect();
                  var innerImgs = sv.querySelectorAll('image');
                  var href0 = innerImgs.length ? (innerImgs[0].getAttribute('href') || innerImgs[0].getAttribute('xlink:href') || '') : '';
                  if (href0.indexOf('data:') === 0) href0 = href0.substring(0, 42) + '…(' + href0.length + 'b)';
                  svgList.push({
                    rect: Math.round(sr.width) + 'x' + Math.round(sr.height),
                    vb: sv.getAttribute('viewBox') || '',
                    images: innerImgs.length,
                    href0: href0
                  });
                }
                var linkList = [];
                for (var k = 0; k < links.length; k++) {
                  linkList.push(links[k].getAttribute('href') || '');
                }
                return JSON.stringify({
                  url: window.location.href,
                  scrollH: rc ? Math.ceil(rc.scrollHeight) : 0,
                  maxPageH: maxPageHeight,
                  pages: totalPages,
                  sheets: document.styleSheets ? document.styleSheets.length : 0,
                  imgCount: imgs.length,
                  svgCount: svgs.length,
                  imgs: imgList,
                  svgs: svgList,
                  cssLinks: linkList
                });
              } catch (e) {
                return JSON.stringify({ error: String(e) });
              }
            };

            function initializeReaderLayout() {
              applyAllInitialHighlights();
              bindImageRelayoutListeners();
              var anchor = '$safeAnchor';
              if (isPaged) {
                setupPaged(true);
                setTimeout(function() { if (!isAnimating) setupPaged(true); }, 260);
                setTimeout(function() { if (!isAnimating) setupPaged(true); }, 850);
                setTimeout(function() { if (!isAnimating) setupPaged(true); }, 1250);
                if (initialSearchQuote && !searchQuoteApplied) {
                  searchQuoteApplied = true;
                  window.biblitecaFindAndJump(initialSearchQuote);
                } else if (anchor && !anchorApplied) {
                  anchorApplied = true;
                  window.biblitecaScrollToAnchor(anchor);
                }
              } else if (!anchorApplied) {
                anchorApplied = true;
                if (initialSearchQuote && !searchQuoteApplied) {
                  searchQuoteApplied = true;
                  window.biblitecaFindAndJump(initialSearchQuote);
                } else if (anchor) {
                  window.biblitecaScrollToAnchor(anchor);
                } else if ($initialScrollY > 0) {
                  window.scrollTo(0, $initialScrollY);
                }
                var maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
                if (maxScroll <= 10) reportChapterEnd();
              }
            }

            if (document.readyState === 'loading') {
              document.addEventListener('DOMContentLoaded', function() {
                requestAnimationFrame(initializeReaderLayout);
              });
            } else {
              requestAnimationFrame(initializeReaderLayout);
            }

            window.addEventListener('load', function() {
              requestAnimationFrame(function() {
                if (isPaged && !isAnimating) setupPaged(true);
              });
            });

            if (document.fonts && document.fonts.ready) {
              document.fonts.ready.then(function() {
                if (isPaged && !isAnimating) setupPaged(true);
              });
            }
          })();
        </script>
      </body>
      </html>
    """.trimIndent()
  }

  /**
   * Normalizes EPUB illustration tags so WebView renders every cover/chapter image reliably:
   * - Converts image-only `<svg>` / `<svg:svg>` wrappers into standard `<img>` elements.
   * - Mirrors `xlink:href` to `href` on `<image>` elements inside mixed vector SVGs.
   * - Promotes `<picture><source>`, `<object type="image/...">`, `data-src`, and `srcset` sources.
   * - Resolves and embeds referenced local EPUB images directly as base64 `data:` URIs when
   *   [resourceResolver] is supplied (avoiding virtual-host interception, CORS, and encoding bugs).
   * - Rewrites CSS `url(...)` image references inside `<style>` blocks and inline `style` attributes.
   */
  internal fun extractChapterPreviewHtml(
    rawXhtml: String,
    chapterHref: String,
    fromEnd: Boolean,
    resourceResolver: ((String) -> Pair<String, ByteArray>?)? = null,
    maxBlocks: Int = 14,
  ): String {
    if (rawXhtml.isBlank()) return ""
    val cleaned =
      rawXhtml
        .replace(XML_PI_REGEX, "")
        .replace(SELF_CLOSING_RAWTEXT_REGEX, "<$1$2></$1>")
    val parsed = Jsoup.parse(cleaned)
    parsed.select("script").remove()
    normalizeEpubImages(
      parsed,
      chapterHref = chapterHref,
      resourceResolver = resourceResolver,
      allowInlineBase64 = false,
    )
    var root: org.jsoup.nodes.Element = parsed.body()
    // Unwrap a single outer container div/section so we can slice its inner paragraphs cleanly
    var unwrapCount = 0
    while (unwrapCount < 3 && root.children().size == 1 && root.children()[0].tagName().lowercase() in setOf("div", "section", "article", "main")) {
      root = root.children()[0]
      unwrapCount++
    }
    val children = root.children()
    if (children.isEmpty()) return parsed.body().html().take(24_000)
    val selected =
      if (fromEnd) children.takeLast(maxBlocks)
      else children.take(maxBlocks)
    val joined = selected.joinToString("\n") { it.outerHtml() }
    return if (joined.length <= 48_000) joined else ""
  }

  internal fun normalizeEpubImages(
    doc: org.jsoup.nodes.Document,
    chapterHref: String = "",
    resourceResolver: ((String) -> Pair<String, ByteArray>?)? = null,
    allowInlineBase64: Boolean = true,
  ) {
    val body = doc.body()
    val chapterDir = chapterHref.substringBeforeLast('/', "")
    val dataUriCache = HashMap<String, String?>()
    var totalInlinedBytes = 0

    fun resolveImageSrc(
      rawSrc: String,
      baseDir: String,
      depth: Int = 0,
      forceDataUri: Boolean = false,
    ): String {
      val cleaned = cleanImageSrc(rawSrc)
      if (
        cleaned.isBlank() ||
          cleaned.startsWith("data:", ignoreCase = true) ||
          cleaned.startsWith("http://", ignoreCase = true) ||
          cleaned.startsWith("https://", ignoreCase = true) ||
          cleaned.startsWith("blob:", ignoreCase = true)
      ) {
        return cleaned
      }
      if (resourceResolver == null) return cleaned

      val relativeCandidate =
        EpubParser.normalizeHref(EpubParser.resolveRelativeHref(baseDir, cleaned))
      val rootCandidate = EpubParser.normalizeHref(cleaned)
      val cacheKey = "${if (forceDataUri) "data:" else ""}${relativeCandidate.ifBlank { rootCandidate }}"
      if (dataUriCache.containsKey(cacheKey)) {
        return dataUriCache[cacheKey] ?: cleaned
      }

      val resolvedPair =
        (if (relativeCandidate.isNotBlank()) resourceResolver(relativeCandidate) else null)
          ?: (if (rootCandidate.isNotBlank() && rootCandidate != relativeCandidate) {
            resourceResolver(rootCandidate)
          } else {
            null
          })
          ?: resourceResolver(cleaned)

      if (resolvedPair == null) {
        dataUriCache[cacheKey] = null
        return cleaned
      }

      val (matchedEntryPath, rawBytes) = resolvedPair
      if (rawBytes.isEmpty()) {
        dataUriCache[cacheKey] = null
        return cleaned
      }

      val mimeType = EpubParser.sniffImageMimeType(rawBytes, matchedEntryPath)
      val finalBytes =
        if (mimeType == "image/svg+xml" && depth < 2) {
          val svgText = String(rawBytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
          val svgDir = matchedEntryPath.substringBeforeLast('/', baseDir)
          // If an external SVG merely wraps a single raster cover/image, return that raster image directly
          val unwrappedHref = extractSingleRasterImageFromSvg(svgText)
          if (unwrappedHref != null) {
            val resolvedRaster = resolveImageSrc(unwrappedHref, svgDir, depth + 1, forceDataUri)
            dataUriCache[cacheKey] = resolvedRaster
            return resolvedRaster
          }
          val rewrittenSvg =
            rewriteSvgEmbeddedImages(svgText, svgDir, depth + 1) { subSrc, subDir, subDepth ->
              // Chromium forbids external fetches inside <img src="*.svg">; inline sub-images as data URIs
              resolveImageSrc(subSrc, subDir, subDepth, forceDataUri = true)
            }
          rewrittenSvg.toByteArray(StandardCharsets.UTF_8)
        } else {
          rawBytes
        }

      val exceedsInlineBudget =
        if (!allowInlineBase64 && !forceDataUri) {
          true
        } else if (forceDataUri) {
          finalBytes.size > 1536 * 1024
        } else {
          finalBytes.size > MAX_INLINE_IMAGE_BYTES ||
            totalInlinedBytes + finalBytes.size > MAX_INLINE_CHAPTER_BYTES
        }
      if (exceedsInlineBudget) {
        val virtualEntryUrl = buildEntryAssetUrl(matchedEntryPath)
        dataUriCache[cacheKey] = virtualEntryUrl
        return virtualEntryUrl
      }

      val b64 = Base64.getEncoder().encodeToString(finalBytes)
      val dataUri = "data:$mimeType;base64,$b64"
      if (!forceDataUri) totalInlinedBytes += finalBytes.size
      dataUriCache[cacheKey] = dataUri
      return dataUri
    }

    fun isLikelyImageUrl(raw: String): Boolean {
      val clean = cleanImageSrc(raw).substringBefore('#').substringBefore('?').lowercase()
      val ext = clean.substringAfterLast('.', "")
      return ext in IMAGE_EXTENSIONS
    }

    fun rewriteCssUrls(css: String): String {
      if (!css.contains("url(", ignoreCase = true) || resourceResolver == null) return css
      return CSS_URL_REGEX.replace(css) { match ->
        val quote = match.groupValues[1]
        val rawUrl = match.groupValues[2].trim()
        if (rawUrl.isBlank() || rawUrl.startsWith("data:", ignoreCase = true) || !isLikelyImageUrl(rawUrl)) {
          match.value
        } else {
          val resolved = resolveImageSrc(rawUrl, chapterDir)
          if (resolved.startsWith("data:")) "url($resolved)" else "url($quote$resolved$quote)"
        }
      }
    }

    // 1. Convert <object type="image/..." data="..."> elements to <img>
    for (obj in body.select("object").toList()) {
      val type = obj.attr("type").lowercase()
      val dataAttr = obj.attr("data").trim()
      if (dataAttr.isNotBlank() && (type.startsWith("image/") || isLikelyImageUrl(dataAttr))) {
        val img = doc.createElement("img")
        img.attr("src", resolveImageSrc(dataAttr, chapterDir))
        img.addClass("epub-svg-img")
        val alt = obj.text().trim()
        if (alt.isNotBlank()) img.attr("alt", alt)
        obj.replaceWith(img)
      }
    }

    // 2. Normalize <picture> so Chromium uses the resolved/inlined <img> instead of a broken <source srcset>
    for (pic in body.select("picture").toList()) {
      val img = pic.selectFirst("img")
      val firstSourceSrc =
        pic.select("source[srcset]").firstNotNullOfOrNull { srcEl ->
          pickFirstSrcsetUrl(srcEl.attr("srcset"))
        }
      if (img != null) {
        if (img.attr("src").isBlank() && !firstSourceSrc.isNullOrBlank()) {
          img.attr("src", firstSourceSrc)
        }
        img.removeAttr("srcset")
        pic.select("source").remove()
      }
    }

    // 3. Handle <svg> and namespaced <svg:svg> wrappers
    val svgElements =
      body.allElements.filter { el ->
        el.tagName().substringAfter(':').equals("svg", ignoreCase = true)
      }.toList()
    for (svg in svgElements) {
      if (svg.parent() == null) continue
      val imageEls =
        svg.allElements.filter { el ->
          val local = el.tagName().substringAfter(':').lowercase()
          local == "image" || local == "img"
        }
      val hasTextOrComplexVector =
        svg.allElements.any { el ->
          val local = el.tagName().substringAfter(':').lowercase()
          local == "text" || local == "tspan" || local == "path" || local == "circle" || local == "ellipse"
        }
      if (imageEls.size == 1 && !hasTextOrComplexVector) {
        val imageEl = imageEls.first()
        val rawSrc = extractImageAttr(imageEl)
        if (rawSrc.isNotBlank()) {
          val img = doc.createElement("img")
          img.attr("src", resolveImageSrc(rawSrc, chapterDir))
          img.addClass("epub-svg-img")
          val alt = imageEl.attr("alt").ifBlank { svg.attr("aria-label") }
          if (alt.isNotBlank()) img.attr("alt", alt)
          svg.replaceWith(img)
        }
      } else {
        // Strip percentage dimensions on mixed SVGs that also carry a viewBox so height:auto parent doesn't collapse SVG to 0px
        if (svg.hasAttr("viewBox") || svg.hasAttr("viewbox")) {
          if (svg.attr("width").trim().endsWith("%")) svg.removeAttr("width")
          if (svg.attr("height").trim().endsWith("%")) svg.removeAttr("height")
        }
        for (imageEl in imageEls) {
          val rawSrc = extractImageAttr(imageEl)
          if (rawSrc.isNotBlank()) {
            val resolved = resolveImageSrc(rawSrc, chapterDir)
            imageEl.attr("href", resolved)
            imageEl.attr("xlink:href", resolved)
          }
        }
      }
    }

    // 4. Convert stray <image> elements outside SVG into <img>
    val strayImages =
      body.allElements.filter { el ->
        val local = el.tagName().substringAfter(':').lowercase()
        local == "image" &&
          el.parents().none { p -> p.tagName().substringAfter(':').equals("svg", ignoreCase = true) }
      }.toList()
    for (el in strayImages) {
      val rawSrc = extractImageAttr(el)
      if (rawSrc.isNotBlank()) {
        val img = doc.createElement("img")
        img.attr("src", resolveImageSrc(rawSrc, chapterDir))
        el.replaceWith(img)
      }
    }

    // 5. Normalize and resolve all <img> / prefixed <*:img> elements
    val imgElements =
      body.allElements.filter { el ->
        el.tagName().substringAfter(':').equals("img", ignoreCase = true)
      }.toList()
    for (img in imgElements) {
      if (!img.tagName().equals("img", ignoreCase = true)) {
        img.tagName("img")
      }
      val rawSrc = extractImageAttr(img)
      if (rawSrc.isNotBlank()) {
        img.attr("src", resolveImageSrc(rawSrc, chapterDir))
      }
      img.removeAttr("srcset")
      img.removeAttr("loading")
      // Remove hard pixel/full-height attributes that conflict with responsive max-width/max-height
      if (img.hasAttr("width") && img.hasAttr("height")) {
        val wRaw = img.attr("width").trim()
        val hRaw = img.attr("height").trim()
        val w = wRaw.trimEnd('p', 'x', '%').toFloatOrNull()
        val h = hRaw.trimEnd('p', 'x', '%').toFloatOrNull()
        val isFullPercent = wRaw == "100%" && hRaw == "100%"
        if (isFullPercent || (w != null && h != null && (w > 260f || h > 260f))) {
          img.removeAttr("width")
          img.removeAttr("height")
        }
      }
    }

    // 6. Rewrite url(...) image references inside <style> tags and inline style attributes
    if (resourceResolver != null) {
      for (styleTag in doc.select("style")) {
        val css = styleTag.data()
        val updated = rewriteCssUrls(css)
        if (updated != css) styleTag.text(updated)
      }
      for (styled in body.select("[style]")) {
        val styleAttr = styled.attr("style")
        val updated = rewriteCssUrls(styleAttr)
        if (updated != styleAttr) styled.attr("style", updated)
      }
    }
  }

  private fun extractSingleRasterImageFromSvg(svgText: String): String? {
    if (!svgText.contains("image", ignoreCase = true)) return null
    val complexTags = setOf("text", "tspan", "path", "circle", "ellipse")
    return runCatching {
      val svgDoc = Jsoup.parse(svgText, "", Parser.xmlParser())
      val hasComplexShapes =
        svgDoc.allElements.any { el -> el.tagName().substringAfter(':').lowercase() in complexTags }
      if (hasComplexShapes) return@runCatching null
      val imageEls =
        svgDoc.allElements.filter { el ->
          val local = el.tagName().substringAfter(':').lowercase()
          local == "image" || local == "img"
        }
      if (imageEls.size != 1) return@runCatching null
      extractImageAttr(imageEls.first()).takeIf { it.isNotBlank() }
    }.getOrNull()
  }

  private fun rewriteSvgEmbeddedImages(
    svgText: String,
    svgDir: String,
    depth: Int,
    resolver: (String, String, Int) -> String,
  ): String {
    return runCatching {
      val svgDoc = Jsoup.parse(svgText, "", Parser.xmlParser())
      for (el in svgDoc.allElements) {
        val local = el.tagName().substringAfter(':').lowercase()
        if (local == "svg" && (el.hasAttr("viewBox") || el.hasAttr("viewbox"))) {
          if (el.attr("width").trim().endsWith("%")) el.removeAttr("width")
          if (el.attr("height").trim().endsWith("%")) el.removeAttr("height")
        } else if (local == "image" || local == "img") {
          val raw = extractImageAttr(el)
          if (raw.isNotBlank() && !raw.startsWith("data:", ignoreCase = true)) {
            val resolved = resolver(raw, svgDir, depth)
            el.attr("href", resolved)
            el.attr("xlink:href", resolved)
          }
        }
      }
      svgDoc.outerHtml()
    }.getOrDefault(svgText)
  }

  private fun extractImageAttr(el: org.jsoup.nodes.Element): String {
    val direct =
      listOf("src", "xlink:href", "href", "data-src", "data-original", "data-lazy-src")
        .firstNotNullOfOrNull { attr -> el.attr(attr).trim().takeIf { it.isNotBlank() } }
    if (!direct.isNullOrBlank()) return direct
    return pickFirstSrcsetUrl(el.attr("srcset")).orEmpty()
  }

  private fun pickFirstSrcsetUrl(srcset: String): String? {
    if (srcset.isBlank()) return null
    val firstEntry = srcset.split(',').firstOrNull()?.trim().orEmpty()
    return firstEntry.split(Regex("\\s+")).firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
  }

  private fun cleanImageSrc(raw: String): String {
    val trimmed = raw.replace("\r", "").replace("\n", "").replace("\t", "").trim().replace('\\', '/')
    return when {
      trimmed.startsWith("file:///") -> trimmed.removePrefix("file:///")
      trimmed.startsWith("file://") -> trimmed.removePrefix("file://")
      else -> trimmed
    }
  }

  private fun escapeJsString(value: String): String =
    value
      .replace("\\", "\\\\")
      .replace("'", "\\'")
      .replace("\"", "\\\"")
      .replace("\n", " ")
      .replace("\r", " ")
      .replace("</", "<\\/")

  private fun serializeHighlightsForJs(highlights: List<ReaderHighlight>): String {
    if (highlights.isEmpty()) return "[]"
    return highlights.joinToString(prefix = "[", postfix = "]") { h ->
      val id = escapeJsString(h.id)
      val quote = escapeJsString(h.quote)
      val color = escapeJsString(h.color.cssHex)
      """{"id":"$id","quote":"$quote","color":"$color"}"""
    }
  }
}
