package com.example.ui.reader

import com.example.domain.model.ReaderFontFamily
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTheme
import org.jsoup.Jsoup

/**
 * Wraps raw EPUB XHTML content with readable CSS, offline bundled fonts, theme colors,
 * column-free vertical line-snapped pagination (completely avoiding Android WebView CSS
 * multi-column rendering bugs), realistic 3D page-turn animations, touch swipe & tap-zone
 * navigation, and scroll/anchor hooks.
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
    val shadowEdgeColor =
      when (settings.theme) {
        ReaderTheme.DARK -> "rgba(0,0,0,0.62)"
        else -> "rgba(18,14,10,0.28)"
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
            font-display: swap;
          }
          """.trimIndent()
        ReaderFontFamily.LITERARY ->
          """
          @font-face {
            font-family: "BiblitecaMerriweather";
            src: url("${fontBaseUrl}merriweather.ttf") format("truetype");
            font-weight: normal;
            font-style: normal;
            font-display: swap;
          }
          """.trimIndent()
        ReaderFontFamily.SANS_SERIF ->
          """
          @font-face {
            font-family: "BiblitecaInter";
            src: url("${fontBaseUrl}inter.ttf") format("truetype");
            font-weight: normal;
            font-style: normal;
            font-display: swap;
          }
          """.trimIndent()
        ReaderFontFamily.MONO ->
          """
          @font-face {
            font-family: "BiblitecaMono";
            src: url("${fontBaseUrl}jetbrains_mono.ttf") format("truetype");
            font-weight: normal;
            font-style: normal;
            font-display: swap;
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

    val isPaged = settings.navigationMode == ReaderNavigationMode.PAGED
    val effectiveSpread = isPaged && isTwoPageSpread
    val marginPx = settings.horizontalMarginDp
    val fontSize = settings.fontSizeSp
    val lineHeight = settings.lineHeight
    val safeAnchor =
      initialAnchor
        ?.replace("\\", "\\\\")
        ?.replace("'", "\\'")
        ?.replace("\n", "")
        ?.replace("\r", "")
        .orEmpty()

    val parsed = Jsoup.parse(rawXhtml)
    // Remove any potentially unsafe script tags embedded in untrusted EPUBs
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
          touch-action: none;
          -webkit-user-select: none;
          user-select: none;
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
          padding-top: 28px;
          padding-bottom: 32px;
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
          display: block;
          width: 100%;
          height: auto !important;
          min-height: 0 !important;
          box-sizing: border-box;
          margin: 0 !important;
          padding: 0 ${marginPx}px 0 ${marginPx}px !important;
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
        #spine-crease {
          display: ${if (effectiveSpread) "block" else "none"};
          position: absolute;
          top: 0;
          bottom: 0;
          left: 50%;
          width: ${if (eInkMode) "1px" else "36px"};
          margin-left: ${if (eInkMode) "0px" else "-18px"};
          pointer-events: none;
          z-index: 6;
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
        #flip-overlay {
          display: none;
          position: absolute;
          inset: 0;
          z-index: 20;
          pointer-events: none;
          perspective: 1800px;
          -webkit-perspective: 1800px;
          transform-style: preserve-3d;
          -webkit-transform-style: preserve-3d;
          background-color: transparent;
        }
        .static-half {
          position: absolute;
          top: 0;
          bottom: 0;
          overflow: hidden;
          background-color: $bgColor;
        }
        .under-cast-shadow {
          position: absolute;
          inset: 0;
          pointer-events: none;
          background: $shadowEdgeColor;
          opacity: 0.42;
          transition: opacity 440ms ease-out;
        }
        .flip-leaf {
          position: absolute;
          top: 0;
          bottom: 0;
          transform-style: preserve-3d;
          -webkit-transform-style: preserve-3d;
          will-change: transform;
          transition: transform 460ms cubic-bezier(0.28, 0.12, 0.22, 1.0);
        }
        .sheet-face {
          position: absolute;
          inset: 0;
          overflow: hidden;
          background-color: $bgColor;
          backface-visibility: hidden;
          -webkit-backface-visibility: hidden;
        }
        .sheet-face.back {
          transform: rotateY(180deg);
          -webkit-transform: rotateY(180deg);
        }
        .sheet-mirror-inner {
          width: 100%;
          height: 100%;
          overflow: hidden;
          transform: scaleX(-1);
          -webkit-transform: scaleX(-1);
          opacity: 0.34;
        }
        .sheet-lighting {
          position: absolute;
          inset: 0;
          pointer-events: none;
          transition: opacity 440ms ease-out;
        }
        .sheet-lighting.front-shade {
          background: linear-gradient(to left, $shadowEdgeColor 0%, rgba(0,0,0,0.06) 24%, rgba(0,0,0,0) 65%);
          opacity: 0;
        }
        .sheet-lighting.back-shade {
          background: linear-gradient(to right, $shadowEdgeColor 0%, rgba(0,0,0,0.08) 28%, rgba(0,0,0,0) 70%);
          opacity: 0.85;
        }
        ${if (eInkMode) ".under-cast-shadow, .flip-leaf, .sheet-lighting { transition: none !important; }" else ""}
        """.trimIndent()
      } else {
        """
        html, body {
          margin: 0 !important;
          padding: 0 !important;
        }
        #page-right-slot, #spine-crease, #flip-overlay {
          display: none;
        }
        #reader-content {
          box-sizing: border-box;
          padding: 28px ${marginPx}px 68px ${marginPx}px;
        }
        """.trimIndent()
      }

    return """
      <!DOCTYPE html>
      <html>
      <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=2.0, user-scalable=yes" />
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
            text-align: justify;
            hyphens: auto;
          }
          a {
            color: $linkColor !important;
            text-decoration: underline;
          }
          img, svg, figure {
            max-width: 100% !important;
            max-height: 75vh !important;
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
          <div id="spine-crease"></div>
          <div id="flip-overlay"></div>
        </div>
        <script>
          (function() {
            var isPaged = $isPaged;
            var isSpread = $effectiveSpread;
            var isEInk = $eInkMode;
            var TOP_PAD = 28;
            var BOTTOM_PAD = 32;
            var currentPage = $initialPageIndex;
            var totalPages = 1;
            var pageWidth = Math.max(1, window.innerWidth || document.documentElement.clientWidth || 1);
            var maxPageHeight = Math.max(120, (window.innerHeight || 600) - TOP_PAD - BOTTOM_PAD);
            var stepPages = isSpread ? 2 : 1;
            var pageSlices = [{ start: 0, end: maxPageHeight }];
            var chapterEndReported = false;
            var isAnimating = false;
            var pagedInitRetries = 0;
            var anchorApplied = false;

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

            function collectLineBands(container) {
              var baseTop = container.getBoundingClientRect().top;
              var rawBands = [];

              // 1. Visual line boxes from every non-empty text node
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
                      rawBands.push({ top: r.top - baseTop, bottom: r.bottom - baseTop });
                    }
                  }
                }
              }

              // 2. Atomic media / horizontal rule blocks so images are never sliced
              var media = container.querySelectorAll('img, svg, hr, video, canvas');
              for (var m = 0; m < media.length; m++) {
                var mr = media[m].getBoundingClientRect();
                if (mr.height > 0.5 && mr.width > 0.5) {
                  rawBands.push({ top: mr.top - baseTop, bottom: mr.bottom - baseTop });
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
                if (cur.top < prev.bottom - 1.5) {
                  if (cur.bottom > prev.bottom) prev.bottom = cur.bottom;
                } else {
                  merged.push(cur);
                }
              }
              return merged;
            }

            function computePageSlices(container, pageH) {
              var totalH = Math.ceil(container.scrollHeight);
              if (totalH <= pageH) {
                return [{ start: 0, end: Math.max(1, totalH) }];
              }

              var bands = collectLineBands(container);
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

              for (var i = 0; i < bands.length; i++) {
                var b = bands[i];
                if (b.bottom <= curStart + 0.5) continue;

                // Skip empty leading whitespace taller than a full page so page 1 is never blank
                if (lastSafeBottom <= curStart + 4 && b.top - curStart > pageH * 0.75) {
                  curStart = Math.max(0, Math.floor(b.top) - 4);
                  lastSafeBottom = curStart;
                }

                if (b.bottom - curStart <= pageH) {
                  lastSafeBottom = Math.max(lastSafeBottom, b.bottom);
                } else {
                  if (lastSafeBottom > curStart + 6) {
                    var cutY = (b.top > lastSafeBottom)
                      ? Math.floor((lastSafeBottom + b.top) / 2)
                      : Math.floor(lastSafeBottom);
                    if (cutY <= curStart) cutY = Math.floor(lastSafeBottom);
                    slices.push({ start: curStart, end: cutY });
                    curStart = cutY;
                    lastSafeBottom = curStart;
                  }

                  // Handle a single atomic band taller than one full page
                  while (b.bottom - curStart > pageH) {
                    var nextCut = Math.floor(curStart + pageH);
                    slices.push({ start: curStart, end: nextCut });
                    curStart = nextCut;
                    lastSafeBottom = curStart;
                  }
                  if (b.bottom > curStart) {
                    lastSafeBottom = Math.max(lastSafeBottom, b.bottom);
                  }
                }
              }

              if (lastSafeBottom > curStart + 2) {
                slices.push({
                  start: curStart,
                  end: Math.min(totalH, Math.ceil(lastSafeBottom + 6))
                });
              }

              if (slices.length === 0) {
                slices.push({ start: 0, end: Math.max(1, Math.min(totalH, pageH)) });
              }
              return slices;
            }

            function applySliceToWindow(winEl, pageIdx) {
              if (!winEl) return;
              if (pageIdx < 0 || pageIdx >= pageSlices.length) {
                winEl.style.visibility = 'hidden';
                winEl.style.height = '1px';
                winEl.scrollTop = 0;
                return;
              }
              var s = pageSlices[pageIdx];
              var sliceH = Math.max(1, Math.min(maxPageHeight, Math.ceil(s.end - s.start)));
              winEl.style.visibility = 'visible';
              winEl.style.height = sliceH + 'px';
              winEl.scrollTop = Math.max(0, Math.floor(s.start));
            }

            function applyLiveOffset(pageIdx) {
              var leftWin = document.getElementById('page-left-window');
              applySliceToWindow(leftWin, pageIdx);
              if (isSpread) {
                var rightWin = document.getElementById('page-right-window');
                applySliceToWindow(rightWin, pageIdx + 1);
              }
            }

            function setupPaged() {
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
                  setTimeout(setupPaged, 60);
                }
                return;
              }
              pagedInitRetries = 0;

              pageWidth = isSpread ? Math.floor(vw / 2) : vw;
              stepPages = isSpread ? 2 : 1;
              maxPageHeight = Math.max(120, vh - TOP_PAD - BOTTOM_PAD);

              leftSlot.style.width = pageWidth + 'px';
              if (rightSlot) {
                rightSlot.style.display = isSpread ? 'block' : 'none';
                rightSlot.style.left = pageWidth + 'px';
                rightSlot.style.width = pageWidth + 'px';
              }

              // Reset bottom padding and scrollTop before measuring clean vertical bands
              container.style.paddingBottom = '0px';
              leftWin.style.height = maxPageHeight + 'px';
              leftWin.scrollTop = 0;

              pageSlices = computePageSlices(container, maxPageHeight);
              totalPages = Math.max(1, pageSlices.length);

              // Add trailing slack so scrollTop never clamps early on the final short page
              container.style.paddingBottom = (maxPageHeight + 40) + 'px';

              if (isSpread) {
                var rightContainer = document.getElementById('reader-content-right');
                if (rightContainer) {
                  rightContainer.innerHTML = container.innerHTML;
                  rightContainer.style.paddingBottom = (maxPageHeight + 40) + 'px';
                }
              }

              currentPage = clampSpreadPage(currentPage);
              applyLiveOffset(currentPage);
              reportProgress(0, currentPage, totalPages);
              if (currentPage + stepPages >= totalPages) {
                reportChapterEnd();
              }
            }

            function buildPageClipNode(pageIdx, mirrored) {
              var clip = document.createElement('div');
              clip.style.position = 'relative';
              clip.style.width = pageWidth + 'px';
              clip.style.height = '100%';
              clip.style.overflow = 'hidden';
              clip.style.boxSizing = 'border-box';
              clip.style.paddingTop = TOP_PAD + 'px';
              clip.style.paddingBottom = BOTTOM_PAD + 'px';
              clip.style.backgroundColor = '$bgColor';

              if (pageIdx < 0 || pageIdx >= pageSlices.length) {
                return clip;
              }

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
              clone.style.position = 'absolute';
              clone.style.top = '-' + Math.floor(s.start) + 'px';
              clone.style.left = '0px';
              clone.style.width = '100%';
              clone.style.paddingBottom = '0px';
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

            function run3DPageFlip(oldPage, newPage, forward) {
              var overlay = document.getElementById('flip-overlay');
              if (!overlay) {
                currentPage = newPage;
                applyLiveOffset(currentPage);
                reportProgress(0, currentPage, totalPages);
                return;
              }

              isAnimating = true;
              overlay.innerHTML = '';
              overlay.style.display = 'block';

              var leaf = document.createElement('div');
              leaf.className = 'flip-leaf';

              var frontFace = document.createElement('div');
              frontFace.className = 'sheet-face front';
              var frontShade = document.createElement('div');
              frontShade.className = 'sheet-lighting front-shade';

              var backFace = document.createElement('div');
              backFace.className = 'sheet-face back';
              var backShade = document.createElement('div');
              backShade.className = 'sheet-lighting back-shade';

              var underShadow = document.createElement('div');
              underShadow.className = 'under-cast-shadow';

              if (!isSpread) {
                // Portrait single-page: sheet flips from left spine, showing mirrored back
                leaf.style.left = '0px';
                leaf.style.width = pageWidth + 'px';
                leaf.style.transformOrigin = 'left center';
                leaf.style.webkitTransformOrigin = 'left center';

                if (forward) {
                  applyLiveOffset(newPage);
                  overlay.appendChild(underShadow);

                  frontFace.appendChild(buildPageClipNode(oldPage, false));
                  frontFace.appendChild(frontShade);
                  backFace.appendChild(buildPageClipNode(oldPage, true));
                  backFace.appendChild(backShade);

                  leaf.appendChild(frontFace);
                  leaf.appendChild(backFace);
                  leaf.style.transform = 'rotateY(0deg)';
                  overlay.appendChild(leaf);

                  void leaf.offsetWidth;
                  leaf.style.transform = 'rotateY(-180deg)';
                  frontShade.style.opacity = '0.85';
                  backShade.style.opacity = '0.18';
                  underShadow.style.opacity = '0';
                } else {
                  overlay.appendChild(underShadow);
                  underShadow.style.opacity = '0';

                  frontFace.appendChild(buildPageClipNode(newPage, false));
                  frontFace.appendChild(frontShade);
                  backFace.appendChild(buildPageClipNode(newPage, true));
                  backFace.appendChild(backShade);

                  leaf.appendChild(frontFace);
                  leaf.appendChild(backFace);
                  leaf.style.transition = 'none';
                  leaf.style.transform = 'rotateY(-180deg)';
                  frontShade.style.opacity = '0.8';
                  backShade.style.opacity = '0.2';
                  overlay.appendChild(leaf);

                  void leaf.offsetWidth;
                  leaf.style.transition = 'transform 460ms cubic-bezier(0.28, 0.12, 0.22, 1.0)';
                  leaf.style.transform = 'rotateY(0deg)';
                  frontShade.style.opacity = '0';
                  backShade.style.opacity = '0.85';
                  underShadow.style.opacity = '0.35';
                }
              } else {
                // Landscape two-page spread: turning half-sheet flips around center spine
                var staticLeft = document.createElement('div');
                staticLeft.className = 'static-half';
                staticLeft.style.left = '0px';
                staticLeft.style.width = pageWidth + 'px';

                var staticRight = document.createElement('div');
                staticRight.className = 'static-half';
                staticRight.style.left = pageWidth + 'px';
                staticRight.style.width = pageWidth + 'px';

                if (forward) {
                  staticLeft.appendChild(buildPageClipNode(oldPage, false));
                  staticRight.appendChild(buildPageClipNode(newPage + 1, false));
                  staticRight.appendChild(underShadow);

                  overlay.appendChild(staticLeft);
                  overlay.appendChild(staticRight);

                  leaf.style.left = pageWidth + 'px';
                  leaf.style.width = pageWidth + 'px';
                  leaf.style.transformOrigin = 'left center';
                  leaf.style.webkitTransformOrigin = 'left center';

                  frontFace.appendChild(buildPageClipNode(oldPage + 1, false));
                  frontFace.appendChild(frontShade);
                  backFace.appendChild(buildPageClipNode(newPage, false));
                  backFace.appendChild(backShade);

                  leaf.appendChild(frontFace);
                  leaf.appendChild(backFace);
                  leaf.style.transform = 'rotateY(0deg)';
                  overlay.appendChild(leaf);

                  void leaf.offsetWidth;
                  leaf.style.transform = 'rotateY(-180deg)';
                  frontShade.style.opacity = '0.78';
                  backShade.style.opacity = '0.10';
                  underShadow.style.opacity = '0';
                } else {
                  staticLeft.appendChild(buildPageClipNode(newPage, false));
                  staticLeft.appendChild(underShadow);
                  staticRight.appendChild(buildPageClipNode(oldPage + 1, false));

                  overlay.appendChild(staticLeft);
                  overlay.appendChild(staticRight);

                  leaf.style.left = '0px';
                  leaf.style.width = pageWidth + 'px';
                  leaf.style.transformOrigin = 'right center';
                  leaf.style.webkitTransformOrigin = 'right center';

                  frontFace.appendChild(buildPageClipNode(oldPage, false));
                  frontFace.appendChild(frontShade);
                  backFace.appendChild(buildPageClipNode(newPage + 1, false));
                  backFace.appendChild(backShade);

                  leaf.appendChild(frontFace);
                  leaf.appendChild(backFace);
                  leaf.style.transform = 'rotateY(0deg)';
                  overlay.appendChild(leaf);

                  void leaf.offsetWidth;
                  leaf.style.transform = 'rotateY(180deg)';
                  frontShade.style.opacity = '0.78';
                  backShade.style.opacity = '0.10';
                  underShadow.style.opacity = '0';
                }
              }

              var finished = false;
              function completeFlip() {
                if (finished) return;
                finished = true;
                currentPage = newPage;
                applyLiveOffset(currentPage);
                overlay.style.display = 'none';
                overlay.innerHTML = '';
                isAnimating = false;
                reportProgress(0, currentPage, totalPages);
                if (currentPage + stepPages >= totalPages) {
                  reportChapterEnd();
                }
              }

              leaf.addEventListener('transitionend', completeFlip, { once: true });
              setTimeout(completeFlip, 520);
            }

            window.biblitecaNextPage = function() {
              if (!isPaged || isAnimating) return false;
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
                  run3DPageFlip(currentPage, nextTarget, true);
                }
                return true;
              }
              return false;
            };

            window.biblitecaPrevPage = function() {
              if (!isPaged || isAnimating) return false;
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
                  run3DPageFlip(currentPage, prevTarget, false);
                }
                return true;
              }
              return false;
            };

            window.biblitecaScrollPageDown = function() {
              if (isPaged) return window.biblitecaNextPage();
              var maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
              var curY = Math.round(window.scrollY || 0);
              if (curY >= maxScroll - 8) {
                reportChapterEnd();
                return false;
              }
              var step = Math.max(120, Math.round(window.innerHeight * 0.88));
              var nextY = Math.min(maxScroll, curY + step);
              window.scrollTo({ top: nextY, behavior: isEInk ? 'instant' : 'smooth' });
              reportProgress(nextY, 0, 1);
              if (isEInk && window.BiblitecaBridge && window.BiblitecaBridge.onEInkRefresh) {
                window.BiblitecaBridge.onEInkRefresh();
              }
              if (nextY >= maxScroll - 48) {
                reportChapterEnd();
              }
              return true;
            };

            window.biblitecaScrollPageUp = function() {
              if (isPaged) return window.biblitecaPrevPage();
              var curY = Math.round(window.scrollY || 0);
              if (curY <= 8) {
                return false;
              }
              var step = Math.max(120, Math.round(window.innerHeight * 0.88));
              var prevY = Math.max(0, curY - step);
              window.scrollTo({ top: prevY, behavior: isEInk ? 'instant' : 'smooth' });
              reportProgress(prevY, 0, 1);
              if (isEInk && window.BiblitecaBridge && window.BiblitecaBridge.onEInkRefresh) {
                window.BiblitecaBridge.onEInkRefresh();
              }
              return true;
            };

            window.biblitecaGoToPage = function(targetPage) {
              if (!isPaged) return;
              isAnimating = false;
              var overlay = document.getElementById('flip-overlay');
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

            window.biblitecaScrollToAnchor = function(anchor) {
              if (!anchor) return;
              var el = document.getElementById(anchor) || document.getElementsByName(anchor)[0];
              if (el) {
                if (isPaged) {
                  var container = document.getElementById('reader-content');
                  var targetY = el.getBoundingClientRect().top - container.getBoundingClientRect().top;
                  var targetPage = 0;
                  for (var i = 0; i < pageSlices.length; i++) {
                    if (targetY >= pageSlices[i].start - 4) {
                      targetPage = i;
                    }
                  }
                  currentPage = clampSpreadPage(targetPage);
                  applyLiveOffset(currentPage);
                  reportProgress(0, currentPage, totalPages);
                } else {
                  el.scrollIntoView({ behavior: 'instant', block: 'start' });
                  reportProgress(window.scrollY || 0, 0, 1);
                }
              }
            };

            // Touch gestures: horizontal swipe in paged mode + 3-zone tap (left/center/right)
            var touchStartX = 0;
            var touchStartY = 0;
            var touchStartTime = 0;
            var isMultiTouch = false;

            document.addEventListener('touchstart', function(e) {
              if (e.touches.length === 1) {
                isMultiTouch = false;
                touchStartX = e.touches[0].clientX;
                touchStartY = e.touches[0].clientY;
                touchStartTime = Date.now();
              } else {
                isMultiTouch = true;
              }
            }, { passive: true });

            document.addEventListener('touchend', function(e) {
              if (isMultiTouch || e.changedTouches.length !== 1) return;
              var endX = e.changedTouches[0].clientX;
              var endY = e.changedTouches[0].clientY;
              var dx = endX - touchStartX;
              var dy = endY - touchStartY;
              var dt = Date.now() - touchStartTime;

              if (isPaged && Math.abs(dx) > 44 && Math.abs(dx) > Math.abs(dy) * 1.25) {
                if (dx < 0) {
                  if (!window.biblitecaNextPage() && window.BiblitecaBridge) {
                    window.BiblitecaBridge.onChapterBoundarySwipe(1);
                  }
                } else {
                  if (!window.biblitecaPrevPage() && window.BiblitecaBridge) {
                    window.BiblitecaBridge.onChapterBoundarySwipe(-1);
                  }
                }
                return;
              }

              // Quick tap detection -> left/center/right zone
              if (Math.abs(dx) < 18 && Math.abs(dy) < 18 && dt < 350) {
                var targetEl = e.target;
                if (targetEl && targetEl.closest && targetEl.closest('a, button, input, select, textarea, summary')) {
                  return;
                }
                if (window.getSelection && window.getSelection().toString().length > 0) {
                  return;
                }
                var vw = window.innerWidth || document.documentElement.clientWidth || 1;
                var zone = (endX < vw * 0.25) ? 'left' : ((endX > vw * 0.75) ? 'right' : 'center');
                if (window.BiblitecaBridge && window.BiblitecaBridge.onReaderTapZone) {
                  window.BiblitecaBridge.onReaderTapZone(zone);
                }
              }
            }, { passive: true });

            if (isPaged) {
              window.addEventListener('resize', function() {
                if (!isAnimating) setupPaged();
              });
            }

            var scrollTimer = null;
            window.addEventListener('scroll', function() {
              if (isPaged) return;
              if (scrollTimer) clearTimeout(scrollTimer);
              scrollTimer = setTimeout(function() {
                var y = Math.round(window.scrollY || 0);
                var maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
                reportProgress(y, 0, 1);
                if (maxScroll <= 10 || y >= maxScroll - 48) {
                  reportChapterEnd();
                }
              }, 160);
            });

            function initializeReaderLayout() {
              var anchor = '$safeAnchor';
              if (isPaged) {
                setupPaged();
                if (anchor && !anchorApplied) {
                  anchorApplied = true;
                  window.biblitecaScrollToAnchor(anchor);
                }
              } else if (!anchorApplied) {
                anchorApplied = true;
                if (anchor) {
                  window.biblitecaScrollToAnchor(anchor);
                } else if ($initialScrollY > 0) {
                  window.scrollTo(0, $initialScrollY);
                }
                var maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
                if (maxScroll <= 10) {
                  reportChapterEnd();
                }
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
              requestAnimationFrame(initializeReaderLayout);
            });

            if (document.fonts && document.fonts.ready) {
              document.fonts.ready.then(function() {
                if (isPaged && !isAnimating) {
                  setupPaged();
                }
              });
            }
          })();
        </script>
      </body>
      </html>
    """.trimIndent()
  }
}
