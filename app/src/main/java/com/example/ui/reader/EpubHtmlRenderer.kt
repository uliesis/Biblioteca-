package com.example.ui.reader

import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTheme
import org.jsoup.Jsoup

/**
 * Wraps raw EPUB XHTML content with readable CSS, theme colors, pagination/scroll JS hooks,
 * and safe anchor scrolling.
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
  ): String {
    val (bgColor, textColor, linkColor) =
      when (settings.theme) {
        ReaderTheme.LIGHT -> Triple("#FAF7F2", "#1E1D1A", "#1B4D43")
        ReaderTheme.SEPIA -> Triple("#F3E8D2", "#3A2C1D", "#8A4322")
        ReaderTheme.DARK -> Triple("#151412", "#E6E0D6", "#89D0C2")
      }

    val isPaged = settings.navigationMode == ReaderNavigationMode.PAGED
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
          height: 100vh;
          overflow: hidden;
        }
        #reader-content {
          box-sizing: border-box;
          height: 100vh;
          padding: 20px ${marginPx}px 28px ${marginPx}px;
          column-gap: ${marginPx * 2}px;
          column-fill: auto;
        }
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
        <div id="reader-content">$bodyContent</div>
        <script>
          (function() {
            var isPaged = $isPaged;
            var currentPage = $initialPageIndex;
            var totalPages = 1;
            var chapterEndReported = false;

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

            function setupPaged() {
              var container = document.getElementById('reader-content');
              var vw = window.innerWidth;
              container.style.width = 'auto';
              container.style.columnWidth = (vw - ${marginPx * 2}) + 'px';
              container.style.columnGap = '${marginPx * 2}px';
              totalPages = Math.max(1, Math.ceil(container.scrollWidth / vw));
              if (currentPage >= totalPages) currentPage = totalPages - 1;
              if (currentPage < 0) currentPage = 0;
              container.style.transform = 'translateX(-' + (currentPage * vw) + 'px)';
              container.style.transition = 'transform 180ms ease-out';
              reportProgress(0, currentPage, totalPages);
              if (currentPage >= totalPages - 1) {
                reportChapterEnd();
              }
            }

            window.biblitecaNextPage = function() {
              if (!isPaged) return false;
              if (currentPage + 1 < totalPages) {
                currentPage++;
                var vw = window.innerWidth;
                document.getElementById('reader-content').style.transform =
                  'translateX(-' + (currentPage * vw) + 'px)';
                reportProgress(0, currentPage, totalPages);
                if (currentPage >= totalPages - 1) {
                  reportChapterEnd();
                }
                return true;
              }
              return false;
            };

            window.biblitecaPrevPage = function() {
              if (!isPaged) return false;
              if (currentPage > 0) {
                currentPage--;
                var vw = window.innerWidth;
                document.getElementById('reader-content').style.transform =
                  'translateX(-' + (currentPage * vw) + 'px)';
                reportProgress(0, currentPage, totalPages);
                return true;
              }
              return false;
            };

            window.biblitecaScrollToAnchor = function(anchor) {
              if (!anchor) return;
              var el = document.getElementById(anchor) || document.getElementsByName(anchor)[0];
              if (el) {
                if (isPaged) {
                  var vw = window.innerWidth;
                  var rect = el.getBoundingClientRect();
                  var containerLeft = document.getElementById('reader-content').getBoundingClientRect().left;
                  var targetPage = Math.max(0, Math.floor((rect.left - containerLeft) / vw));
                  currentPage = Math.min(totalPages - 1, targetPage);
                  document.getElementById('reader-content').style.transform =
                    'translateX(-' + (currentPage * vw) + 'px)';
                  reportProgress(0, currentPage, totalPages);
                } else {
                  el.scrollIntoView({ behavior: 'instant', block: 'start' });
                  reportProgress(window.scrollY || 0, 0, 1);
                }
              }
            };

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
