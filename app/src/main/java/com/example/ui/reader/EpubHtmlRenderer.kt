package com.example.ui.reader

import com.example.domain.model.ReaderFontFamily
import com.example.domain.model.ReaderHighlight
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTextAlign
import com.example.domain.model.ReaderTheme
import org.jsoup.Jsoup

/**
 * Wraps raw EPUB XHTML content with readable CSS, offline bundled fonts, theme colors,
 * column-free vertical line-snapped pagination positioned via sub-pixel `translateY` (zero
 * top/bottom line slicing, zero scrollTop clamping, zero ResizeObserver loops), subtle footer,
 * persistent `<mark>` highlights, live text-selection bridge, full-page preview extraction, and
 * interactive finger-following 3D book-leaf page turns.
 */
object EpubHtmlRenderer {
  const val VIRTUAL_HOST = "bibliteca-epub.local"
  const val VIRTUAL_FONT_PREFIX = "__bibliteca_fonts__/"

  fun buildBaseUrl(chapterHref: String): String {
    val dir = chapterHref.substringBeforeLast('/', "")
    return if (dir.isBlank()) "https://$VIRTUAL_HOST/" else "https://$VIRTUAL_HOST/$dir/"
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
  ): String {
    val (bgColor, textColor, linkColor) =
      when (settings.theme) {
        ReaderTheme.LIGHT -> Triple("#FAF7F2", "#1E1D1A", "#1B4D43")
        ReaderTheme.SEPIA -> Triple("#F3E8D2", "#3A2C1D", "#8A4322")
        ReaderTheme.DARK -> Triple("#151412", "#E6E0D6", "#89D0C2")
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
        ReaderTheme.LIGHT -> "#F4EFE6"
      }
    val shadowEdgeColor =
      when (settings.theme) {
        ReaderTheme.DARK -> "rgba(0,0,0,0.68)"
        else -> "rgba(18,14,10,0.30)"
      }

    val fontBaseUrl = "https://$VIRTUAL_HOST/$VIRTUAL_FONT_PREFIX"
    val fontFaceCss =
      when (settings.fontFamily) {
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
    val bottomPadPx = footerBottomPx + 30
    val fontSize = settings.fontSizeSp
    val lineHeight = settings.lineHeight
    val safeAnchor = escapeJsString(initialAnchor.orEmpty())
    val safeSearchQuote = escapeJsString(initialSearchQuote.orEmpty())
    val safeFooterOne = escapeJsString(footerPagesLeftSingular)
    val safeFooterMany = escapeJsString(footerPagesLeftPlural)
    val safeFooterLast = escapeJsString(footerLastPageLabel)
    val highlightsJson = serializeHighlightsForJs(highlights)
    val viewportMeta =
      if (isPaged) {
        "width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover"
      } else {
        "width=device-width, initial-scale=1.0, maximum-scale=2.0, user-scalable=yes, viewport-fit=cover"
      }

    val parsed = Jsoup.parse(rawXhtml)
    parsed.select("script").remove()
    val bodyContent = parsed.body().html()
    val existingHeadLinks =
      parsed.head().select("link[rel=stylesheet]").joinToString("\n") { it.outerHtml() }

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
        #reader-content, #reader-content-right, .page-clone-content {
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
        #reader-content *, #reader-content-right *, .page-clone-content * {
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
          overflow: hidden;
        }
        .fold-layer {
          position: absolute;
          inset: 0;
          overflow: hidden;
          will-change: clip-path, transform;
        }
        .fold-flap-shadow-host {
          position: absolute;
          inset: 0;
          pointer-events: none;
          filter: drop-shadow(0px 6px 14px rgba(0, 0, 0, 0.28));
          -webkit-filter: drop-shadow(0px 6px 14px rgba(0, 0, 0, 0.28));
        }
        .fold-back-sheet {
          position: absolute;
          top: 0;
          left: 0;
          width: 100%;
          height: 100%;
          overflow: hidden;
          background-color: $leafBackPaperColor;
          transform-origin: 0 0;
          -webkit-transform-origin: 0 0;
          will-change: transform, clip-path;
        }
        .sheet-mirror-inner {
          width: 100%;
          height: 100%;
          overflow: hidden;
          opacity: 0.24;
        }
        .fold-under-shadow {
          position: absolute;
          pointer-events: none;
          transform-origin: 0 50%;
          -webkit-transform-origin: 0 50%;
          background: linear-gradient(
            to right,
            $shadowEdgeColor 0%,
            rgba(0, 0, 0, 0.16) 28%,
            rgba(0, 0, 0, 0.05) 62%,
            rgba(0, 0, 0, 0) 100%
          );
        }
        .fold-back-sheen {
          position: absolute;
          pointer-events: none;
          transform-origin: 0 50%;
          -webkit-transform-origin: 0 50%;
          background: linear-gradient(
            to right,
            rgba(0, 0, 0, 0.22) 0%,
            rgba(255, 255, 255, 0.30) 16%,
            rgba(255, 255, 255, 0.06) 44%,
            rgba(0, 0, 0, 0.04) 100%
          );
        }
        ${if (eInkMode) "#curl-overlay, .fold-layer, .fold-back-sheet { transition: none !important; }" else ""}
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
          img, svg, figure {
            max-width: 100% !important;
            max-height: 68vh !important;
            height: auto !important;
            display: block;
            margin: 12px auto;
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
          <div id="curl-overlay"></div>
        </div>
        <script>
          (function() {
            var isPaged = $isPaged;
            var isSpread = $effectiveSpread;
            var isEInk = $eInkMode;
            var TOP_PAD = $topPadPx;
            var BOTTOM_PAD = $bottomPadPx;
            var GLYPH_PAD = 6;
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
                  var parentEl = node.parentElement;
                  var extraPad = 1.5;
                  if (parentEl && window.getComputedStyle) {
                    var cs = window.getComputedStyle(parentEl);
                    var fs = parseFloat(cs.fontSize) || 18;
                    var lh = parseFloat(cs.lineHeight);
                    if (isFinite(lh) && lh > fs) {
                      extraPad = Math.min(4.5, Math.max(1.5, (lh - fs) * 0.22));
                    }
                  }
                  range.selectNodeContents(node);
                  var rects = range.getClientRects();
                  for (var i = 0; i < rects.length; i++) {
                    var r = rects[i];
                    if (r.height > 0.5 && r.width > 0.5) {
                      rawBands.push({
                        top: Math.max(0, (r.top - baseTop) - extraPad),
                        bottom: (r.bottom - baseTop) + extraPad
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

                // Require GLYPH_PAD clearance below the band so descenders never touch the bottom clip
                if ((b.bottom + GLYPH_PAD) - curStart <= pageH) {
                  lastSafeBottom = Math.max(lastSafeBottom, b.bottom);
                  hasBandInPage = true;
                } else {
                  if (hasBandInPage && lastSafeBottom > curStart + 2) {
                    var gap = b.top - lastSafeBottom;
                    var pad = gap > 0 ? Math.min(GLYPH_PAD, gap * 0.5) : 0;
                    var sliceEnd = lastSafeBottom + pad;
                    var nextStart = gap > 0 ? Math.max(sliceEnd, b.top - pad) : b.top;
                    if (sliceEnd <= curStart) sliceEnd = lastSafeBottom;
                    slices.push({ start: curStart, end: sliceEnd });
                    curStart = Math.max(0, nextStart);
                    lastSafeBottom = curStart;
                    hasBandInPage = false;
                  }

                  // Handle a single atomic block (e.g. tall image) taller than one page
                  while ((b.bottom + GLYPH_PAD) - curStart > pageH) {
                    var hardCut = curStart + pageH;
                    slices.push({ start: curStart, end: hardCut });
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
                  start: curStart,
                  end: Math.min(totalH + GLYPH_PAD, lastSafeBottom + GLYPH_PAD)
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
              var sliceH = Math.max(1, Math.min(maxPageHeight, Math.ceil(s.end - s.start)));
              winEl.style.visibility = 'visible';
              winEl.style.height = sliceH + 'px';
              winEl.scrollTop = 0;
              contentEl.style.transform = 'translateY(-' + s.start.toFixed(2) + 'px)';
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
            }

            function buildPageClipNode(pageIdx, widthPx, mirrored) {
              var clip = document.createElement('div');
              clip.style.position = 'relative';
              clip.style.width = widthPx + 'px';
              clip.style.height = '100%';
              clip.style.overflow = 'hidden';
              clip.style.boxSizing = 'border-box';
              clip.style.paddingTop = TOP_PAD + 'px';
              clip.style.paddingBottom = BOTTOM_PAD + 'px';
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

              if (mirrored) {
                var mirrorWrap = document.createElement('div');
                mirrorWrap.className = 'sheet-mirror-inner';
                mirrorWrap.appendChild(win);
                clip.appendChild(mirrorWrap);
              } else {
                clip.appendChild(win);
              }
              return clip;
            }

            // --- Interactive Play Books–Style Geometric Paper Curl / Diagonal Fold ---
            // Clips rectangle [0, w] x [0, h] against half-plane: sign * ((x - mx)*nx + (y - my)*ny) <= 0
            function clipRectHalfPlane(w, h, mx, my, nx, ny, keepNegative) {
              var poly = [
                { x: 0, y: 0 },
                { x: w, y: 0 },
                { x: w, y: h },
                { x: 0, y: h }
              ];
              var out = [];
              var sgn = keepNegative ? 1 : -1;
              for (var i = 0; i < poly.length; i++) {
                var a = poly[i];
                var b = poly[(i + 1) % poly.length];
                var da = sgn * ((a.x - mx) * nx + (a.y - my) * ny);
                var db = sgn * ((b.x - mx) * nx + (b.y - my) * ny);
                var aIn = da <= 0.001;
                var bIn = db <= 0.001;
                if (aIn) out.push(a);
                if (aIn !== bIn) {
                  var t = da / (da - db);
                  out.push({
                    x: a.x + (b.x - a.x) * t,
                    y: a.y + (b.y - a.y) * t
                  });
                }
              }
              return out;
            }

            function polyToCss(poly) {
              if (!poly || poly.length < 3) return 'polygon(0px 0px, 0px 0px, 0px 0px)';
              var parts = [];
              for (var i = 0; i < poly.length; i++) {
                parts.push(poly[i].x.toFixed(1) + 'px ' + poly[i].y.toFixed(1) + 'px');
              }
              return 'polygon(' + parts.join(', ') + ')';
            }

            function beginTurnOverlay(fromPage, toPage, forward, startY) {
              var overlay = document.getElementById('curl-overlay');
              if (!overlay) return false;
              if (turnRafId) {
                cancelAnimationFrame(turnRafId);
                turnRafId = 0;
              }
              overlay.innerHTML = '';
              overlay.style.display = 'block';

              var stageW = isSpread ? pageWidth : fullViewportWidth;
              var stageH = fullViewportHeight;
              var stageLeft = 0;
              var fromRightEdge = true; // true = fold peels from right edge toward left spine

              var underLayer = document.createElement('div');
              underLayer.className = 'fold-layer';
              var underShadow = document.createElement('div');
              underShadow.className = 'fold-under-shadow';

              var frontLayer = document.createElement('div');
              frontLayer.className = 'fold-layer';

              var backHost = document.createElement('div');
              backHost.className = 'fold-flap-shadow-host';
              var backSheet = document.createElement('div');
              backSheet.className = 'fold-back-sheet';
              var backSheen = document.createElement('div');
              backSheen.className = 'fold-back-sheen';

              var foldStage = document.createElement('div');
              foldStage.className = 'fold-stage';

              if (!isSpread) {
                stageLeft = 0;
                fromRightEdge = true;
                var underIdx = forward ? toPage : fromPage;
                var leafIdx = forward ? fromPage : toPage;

                underLayer.appendChild(buildPageClipNode(underIdx, stageW, false));
                underLayer.appendChild(underShadow);
                frontLayer.appendChild(buildPageClipNode(leafIdx, stageW, false));
                backSheet.appendChild(buildPageClipNode(leafIdx, stageW, true));
                backSheet.appendChild(backSheen);
              } else {
                var staticLeft = document.createElement('div');
                staticLeft.className = 'static-half';
                staticLeft.style.left = '0px';
                staticLeft.style.width = pageWidth + 'px';

                var staticRight = document.createElement('div');
                staticRight.className = 'static-half';
                staticRight.style.left = pageWidth + 'px';
                staticRight.style.width = pageWidth + 'px';

                if (forward) {
                  staticLeft.appendChild(buildPageClipNode(fromPage, pageWidth, false));
                  staticRight.appendChild(buildPageClipNode(toPage + 1, pageWidth, false));
                  overlay.appendChild(staticLeft);
                  overlay.appendChild(staticRight);

                  stageLeft = pageWidth;
                  fromRightEdge = true;
                  underLayer.appendChild(buildPageClipNode(toPage + 1, pageWidth, false));
                  underLayer.appendChild(underShadow);
                  frontLayer.appendChild(buildPageClipNode(fromPage + 1, pageWidth, false));
                  backSheet.appendChild(buildPageClipNode(toPage, pageWidth, false));
                  backSheet.appendChild(backSheen);
                } else {
                  staticLeft.appendChild(buildPageClipNode(toPage, pageWidth, false));
                  staticRight.appendChild(buildPageClipNode(fromPage + 1, pageWidth, false));
                  overlay.appendChild(staticLeft);
                  overlay.appendChild(staticRight);

                  stageLeft = 0;
                  fromRightEdge = false;
                  underLayer.appendChild(buildPageClipNode(toPage, pageWidth, false));
                  underLayer.appendChild(underShadow);
                  frontLayer.appendChild(buildPageClipNode(fromPage, pageWidth, false));
                  backSheet.appendChild(buildPageClipNode(toPage + 1, pageWidth, false));
                  backSheet.appendChild(backSheen);
                }
              }

              foldStage.style.left = stageLeft + 'px';
              foldStage.style.width = stageW + 'px';
              foldStage.appendChild(underLayer);
              foldStage.appendChild(frontLayer);
              backHost.appendChild(backSheet);
              foldStage.appendChild(backHost);
              overlay.appendChild(foldStage);

              turnCornerIsTop = (typeof startY === 'number') ? (startY < stageH * 0.42) : false;
              turnNodes = {
                overlay: overlay,
                frontLayer: frontLayer,
                backSheet: backSheet,
                underShadow: underShadow,
                backSheen: backSheen,
                stageW: stageW,
                stageH: stageH,
                fromRightEdge: fromRightEdge
              };
              turnFromPage = fromPage;
              turnToPage = toPage;
              turnForward = forward;
              turnActive = true;
              isAnimating = true;
              return true;
            }

            // Renders real diagonal paper curl for progress p in [0..1] and finger Y position
            function renderPaperFold(progress, fingerY) {
              if (!turnNodes) return;
              var p = Math.max(0, Math.min(1, progress));
              var w = turnNodes.stageW;
              var h = turnNodes.stageH;
              // In portrait backward turn, p=0 shows the old page (folded past left), p=1 brings prev page fully flat
              var curlAmt = (!isSpread && !turnForward) ? (1 - p) : p;

              // Resting edges: 0 = completely flat current leaf, 1 = completely turned away
              if (curlAmt <= 0.002) {
                turnNodes.frontLayer.style.clipPath = 'none';
                turnNodes.frontLayer.style.webkitClipPath = 'none';
                turnNodes.backSheet.style.display = 'none';
                turnNodes.underShadow.style.opacity = '0';
                return;
              }
              if (curlAmt >= 0.998) {
                turnNodes.frontLayer.style.clipPath = 'polygon(0px 0px, 0px 0px, 0px 0px)';
                turnNodes.frontLayer.style.webkitClipPath = 'polygon(0px 0px, 0px 0px, 0px 0px)';
                turnNodes.backSheet.style.display = 'none';
                turnNodes.underShadow.style.opacity = '0';
                return;
              }

              turnNodes.backSheet.style.display = 'block';

              // Corner C being lifted & target fingertip F
              var cx = turnNodes.fromRightEdge ? w : 0;
              var cy = turnCornerIsTop ? 0 : h;

              // Sweep F from corner C across to (-w) (or 2*w for left-to-right spread) so fold line reaches spine cleanly
              var fx = turnNodes.fromRightEdge
                ? (w - curlAmt * (2.02 * w))
                : (curlAmt * (2.02 * w));

              // Natural diagonal curl following finger Y, gently flattening as page crosses spine
              var flatten = Math.sin(curlAmt * Math.PI);
              var rawY = (typeof fingerY === 'number' && isFinite(fingerY)) ? fingerY : (turnCornerIsTop ? h * 0.22 : h * 0.78);
              var clampedOffset = Math.max(-h * 0.34, Math.min(h * 0.34, (rawY - cy) * 0.42));
              // Ensure subtle realistic paper angle even on purely horizontal drags
              if (Math.abs(clampedOffset) < 18) {
                clampedOffset = turnCornerIsTop ? 26 : -26;
              }
              var fy = cy + clampedOffset * flatten;

              // Fold line = perpendicular bisector of segment C -> F
              var dx = cx - fx;
              var dy = cy - fy;
              var len = Math.sqrt(dx * dx + dy * dy);
              if (len < 1) return;
              var nx = dx / len;
              var ny = dy / len;
              var mx = (cx + fx) * 0.5;
              var my = (cy + fy) * 0.5;

              // Clip front page to unfolded side (L <= 0) and back flap to folded side (L >= 0)
              var unfoldedPoly = clipRectHalfPlane(w, h, mx, my, nx, ny, true);
              var foldedPoly = clipRectHalfPlane(w, h, mx, my, nx, ny, false);

              var unfoldedCss = polyToCss(unfoldedPoly);
              var foldedCss = polyToCss(foldedPoly);

              turnNodes.frontLayer.style.clipPath = unfoldedCss;
              turnNodes.frontLayer.style.webkitClipPath = unfoldedCss;

              // Exact 2D affine reflection matrix across line (M, N)
              var a = 1 - 2 * nx * nx;
              var b = -2 * nx * ny;
              var c = -2 * nx * ny;
              var d = 1 - 2 * ny * ny;
              var dot = mx * nx + my * ny;
              var tx = 2 * dot * nx;
              var ty = 2 * dot * ny;

              turnNodes.backSheet.style.clipPath = foldedCss;
              turnNodes.backSheet.style.webkitClipPath = foldedCss;
              var mat = 'matrix(' +
                a.toFixed(4) + ',' + b.toFixed(4) + ',' +
                c.toFixed(4) + ',' + d.toFixed(4) + ',' +
                tx.toFixed(2) + ',' + ty.toFixed(2) + ')';
              turnNodes.backSheet.style.transform = mat;
              turnNodes.backSheet.style.webkitTransform = mat;

              // Align cast shadow (on next page) & cylindrical paper highlight (on back flap) to the exact fold line
              var diag = Math.ceil(Math.sqrt(w * w + h * h) * 1.4);
              var angleDeg = Math.atan2(ny, nx) * (180 / Math.PI);
              var shadowW = Math.round(Math.max(24, Math.min(72, len * 0.22)));
              var sheenW = Math.round(Math.max(36, Math.min(110, len * 0.34)));

              var us = turnNodes.underShadow;
              us.style.left = mx.toFixed(1) + 'px';
              us.style.top = (my - diag * 0.5).toFixed(1) + 'px';
              us.style.width = shadowW + 'px';
              us.style.height = diag + 'px';
              us.style.transform = 'rotate(' + angleDeg.toFixed(2) + 'deg)';
              us.style.webkitTransform = 'rotate(' + angleDeg.toFixed(2) + 'deg)';
              us.style.opacity = String((Math.sin(curlAmt * Math.PI) * 0.92).toFixed(3));

              var bs = turnNodes.backSheen;
              bs.style.left = mx.toFixed(1) + 'px';
              bs.style.top = (my - diag * 0.5).toFixed(1) + 'px';
              bs.style.width = sheenW + 'px';
              bs.style.height = diag + 'px';
              bs.style.transform = 'rotate(' + angleDeg.toFixed(2) + 'deg)';
              bs.style.webkitTransform = 'rotate(' + angleDeg.toFixed(2) + 'deg)';
              bs.style.opacity = String((0.45 + Math.sin(curlAmt * Math.PI) * 0.45).toFixed(3));
            }

            function finishTurnAnimation(commit, durationMs) {
              var startP = turnProgress;
              var targetP = commit ? 1 : 0;
              var startY = turnFingerY;
              var endY = turnCornerIsTop ? fullViewportHeight * 0.20 : fullViewportHeight * 0.80;
              var startTime = performance.now();
              var dur = Math.max(120, durationMs || 240);

              function tick(now) {
                var t = Math.min(1, (now - startTime) / dur);
                var eased = 1 - Math.pow(1 - t, 3);
                turnProgress = startP + (targetP - startP) * eased;
                var curY = startY + (endY - startY) * eased;
                renderPaperFold(turnProgress, curY);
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
              var autoY = fullViewportHeight * 0.78;
              if (!beginTurnOverlay(oldPage, newPage, forward, autoY)) {
                currentPage = newPage;
                applyLiveOffset(currentPage);
                reportProgress(0, currentPage, totalPages);
                return;
              }
              turnProgress = 0;
              turnFingerY = autoY;
              renderPaperFold(0, autoY);
              finishTurnAnimation(true, 340);
            }

            // Return explicit status: 'turned' | 'busy' | 'boundary' (never confuses busy with chapter change!)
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
              if (!isPaged || isMultiTouch || e.touches.length !== 1) return;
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
                      boundarySwipeDir = 1;
                    } else if (!isEInk && !isAnimating) {
                      beginTurnOverlay(currentPage, nextTarget, true, y);
                    }
                  } else {
                    if (currentPage <= 0) {
                      boundarySwipeDir = -1;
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
                e.preventDefault();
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
              if (isMultiTouch || e.changedTouches.length !== 1) return;
              var endX = e.changedTouches[0].clientX;
              var endY = e.changedTouches[0].clientY;
              var dx = endX - touchStartX;
              var dy = endY - touchStartY;
              var dt = Date.now() - touchStartTime;

              if (turnActive) {
                var fastFlick = turnForward ? (turnVelocity < -0.32) : (turnVelocity > 0.32);
                var commit = turnProgress > 0.25 || fastFlick;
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

            function initializeReaderLayout() {
              applyAllInitialHighlights();
              var anchor = '$safeAnchor';
              if (isPaged) {
                setupPaged(true);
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
