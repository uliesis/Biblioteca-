package com.example.ui.reader

import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTheme
import org.jsoup.Jsoup

/**
 * Wraps raw EPUB XHTML content with readable CSS, theme colors, single/two-page spread
 * pagination, realistic 3D page-turn animations (mirror back in portrait, real front/back in
 * two-page landscape), touch swipe navigation, and scroll/anchor hooks.
 */
object EpubHtmlRenderer {
  const val VIRTUAL_HOST = "bibliteca-epub.local"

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
          margin: 0;
          padding: 0;
          width: 100vw;
          height: 100vh;
          overflow: hidden;
          touch-action: pan-y;
          -webkit-user-select: none;
          user-select: none;
        }
        #page-stage {
          position: relative;
          width: 100vw;
          height: 100vh;
          overflow: hidden;
          perspective: 1800px;
          -webkit-perspective: 1800px;
          background-color: $bgColor;
        }
        #reader-viewport {
          position: relative;
          width: 100%;
          height: 100%;
          overflow: hidden;
        }
        #reader-content, .page-clone-content {
          box-sizing: border-box;
          height: 100vh;
          padding: 20px ${marginPx}px 28px ${marginPx}px;
          column-gap: ${marginPx * 2}px;
          column-fill: auto;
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
          margin: 0;
          padding: 0;
        }
        #reader-content {
          box-sizing: border-box;
          padding: 18px ${marginPx}px 64px ${marginPx}px;
        }
        #spine-crease, #flip-overlay {
          display: none;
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
          $layoutCss
          body {
            background-color: $bgColor !important;
            color: $textColor !important;
            font-family: Georgia, "Lora", serif !important;
            font-size: ${fontSize}px !important;
            line-height: $lineHeight !important;
            word-wrap: break-word;
            overflow-wrap: break-word;
          }
          p, li, div, span, blockquote {
            color: $textColor !important;
            line-height: $lineHeight !important;
          }
          h1, h2, h3, h4, h5, h6 {
            color: $textColor !important;
            line-height: 1.25 !important;
            margin-top: 1.1em;
            margin-bottom: 0.5em;
            break-after: avoid;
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
          <div id="reader-viewport">
            <div id="reader-content">$bodyContent</div>
          </div>
          <div id="spine-crease"></div>
          <div id="flip-overlay"></div>
        </div>
        <script>
          (function() {
            var isPaged = $isPaged;
            var isSpread = $effectiveSpread;
            var isEInk = $eInkMode;
            var marginPx = $marginPx;
            var currentPage = $initialPageIndex;
            var totalPages = 1;
            var pageWidth = window.innerWidth;
            var stepPages = isSpread ? 2 : 1;
            var chapterEndReported = false;
            var isAnimating = false;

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

            function applyLiveOffset(pageIdx) {
              var container = document.getElementById('reader-content');
              container.style.transition = 'none';
              container.style.transform = 'translateX(-' + (pageIdx * pageWidth) + 'px)';
            }

            function setupPaged() {
              var container = document.getElementById('reader-content');
              var vw = window.innerWidth;
              var vh = window.innerHeight;
              pageWidth = isSpread ? Math.floor(vw / 2) : vw;
              stepPages = isSpread ? 2 : 1;

              container.style.width = 'auto';
              container.style.height = vh + 'px';
              container.style.padding = '20px ' + marginPx + 'px 28px ' + marginPx + 'px';
              container.style.columnWidth = Math.max(100, pageWidth - marginPx * 2) + 'px';
              container.style.columnGap = (marginPx * 2) + 'px';

              totalPages = Math.max(1, Math.ceil(container.scrollWidth / pageWidth));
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
              clip.style.backgroundColor = '$bgColor';

              if (pageIdx < 0 || pageIdx >= totalPages) {
                return clip;
              }

              var src = document.getElementById('reader-content');
              var clone = src.cloneNode(true);
              clone.removeAttribute('id');
              clone.className = 'page-clone-content';
              clone.style.width = 'auto';
              clone.style.height = window.innerHeight + 'px';
              clone.style.padding = src.style.padding;
              clone.style.columnWidth = src.style.columnWidth;
              clone.style.columnGap = src.style.columnGap;
              clone.style.transition = 'none';
              clone.style.transform = 'translateX(-' + (pageIdx * pageWidth) + 'px)';

              if (mirrored) {
                var mirrorWrap = document.createElement('div');
                mirrorWrap.className = 'sheet-mirror-inner';
                mirrorWrap.appendChild(clone);
                clip.appendChild(mirrorWrap);
              } else {
                clip.appendChild(clone);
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
                  // Reveal destination page underneath right away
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
                  // Keep oldPage visible underneath while previous sheet flips back from left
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
                // Landscape two-page spread: ONLY the turning half-sheet flips around center spine,
                // revealing the next page behind it and showing its real opposite page on the back!
                var staticLeft = document.createElement('div');
                staticLeft.className = 'static-half';
                staticLeft.style.left = '0px';
                staticLeft.style.width = pageWidth + 'px';

                var staticRight = document.createElement('div');
                staticRight.className = 'static-half';
                staticRight.style.left = pageWidth + 'px';
                staticRight.style.width = pageWidth + 'px';

                if (forward) {
                  // Old spread: (oldPage, oldPage + 1), New spread: (newPage, newPage + 1)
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
                  // Going backwards: left sheet lifts from center spine to right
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
                  var rect = el.getBoundingClientRect();
                  var containerLeft = document.getElementById('reader-content').getBoundingClientRect().left;
                  var targetPage = Math.max(0, Math.floor((rect.left - containerLeft) / pageWidth));
                  currentPage = clampSpreadPage(targetPage);
                  applyLiveOffset(currentPage);
                  reportProgress(0, currentPage, totalPages);
                } else {
                  el.scrollIntoView({ behavior: 'instant', block: 'start' });
                  reportProgress(window.scrollY || 0, 0, 1);
                }
              }
            };

            // Horizontal touch swipe to trigger 3D page turn in paged mode
            var touchStartX = 0;
            var touchStartY = 0;
            if (isPaged) {
              document.addEventListener('touchstart', function(e) {
                if (e.touches.length === 1) {
                  touchStartX = e.touches[0].clientX;
                  touchStartY = e.touches[0].clientY;
                }
              }, { passive: true });

              document.addEventListener('touchend', function(e) {
                if (e.changedTouches.length !== 1) return;
                var dx = e.changedTouches[0].clientX - touchStartX;
                var dy = e.changedTouches[0].clientY - touchStartY;
                if (Math.abs(dx) > 48 && Math.abs(dx) > Math.abs(dy) * 1.25) {
                  if (dx < 0) {
                    if (!window.biblitecaNextPage() && window.BiblitecaBridge) {
                      window.BiblitecaBridge.onChapterBoundarySwipe(1);
                    }
                  } else {
                    if (!window.biblitecaPrevPage() && window.BiblitecaBridge) {
                      window.BiblitecaBridge.onChapterBoundarySwipe(-1);
                    }
                  }
                }
              }, { passive: true });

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

            window.addEventListener('load', function() {
              var anchor = '$safeAnchor';
              if (isPaged) {
                setupPaged();
                if (anchor) window.biblitecaScrollToAnchor(anchor);
              } else {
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
            });
          })();
        </script>
      </body>
      </html>
    """.trimIndent()
  }
}
