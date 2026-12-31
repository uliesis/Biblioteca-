package com.example.ui.reader

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.ActionMode
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.graphics.Rect
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.data.epub.EpubParser
import com.example.data.remote.LookupResult
import com.example.data.remote.ReaderLookupService
import com.example.domain.model.BookmarkSide
import com.example.domain.model.HighlightColor
import com.example.domain.model.ReaderHighlight
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderTheme
import com.example.ui.components.BlockingLoadingOverlay
import com.example.ui.components.EInkCleanseFlashOverlay
import com.example.ui.components.EmptyStateView
import com.example.ui.components.findActivity
import com.example.ui.components.readBundledReaderFontBytes
import com.example.ui.components.shareHighlightWithNote
import com.example.ui.theme.LocalEInkMode
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val BookmarkRibbonRed = Color(0xFFE12226)
private val BookmarkRibbonDarkRed = Color(0xFFB31418)
private val BookmarkRibbonBrightRed = Color(0xFFEF3539)

private data class NoteEditorRequest(
  val existingId: String?,
  val quote: String,
  val initialNote: String,
  val initialColor: HighlightColor,
  val chapterTitle: String = "",
)

private data class LookupSheetState(
  val title: String,
  val query: String,
  val isTranslate: Boolean,
  val result: LookupResult,
)

@Composable
fun EpubReaderScreen(
  viewModel: EpubReaderViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val eInkMode = LocalEInkMode.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current

  var chromeVisible by remember { mutableStateOf(false) }
  var showAaPopover by remember { mutableStateOf(false) }
  var showNavigationSheet by remember { mutableStateOf(false) }
  var navigationSheetTab by remember { mutableIntStateOf(0) } // 0 = TOC, 1 = Bookmarks, 2 = Notes
  var showSearchSheet by remember { mutableStateOf(false) }
  var initialSearchQuery by remember { mutableStateOf("") }
  var selectionAnchor by remember { mutableStateOf<TextSelectionAnchor?>(null) }
  var noteEditorRequest by remember { mutableStateOf<NoteEditorRequest?>(null) }
  var lookupSheet by remember { mutableStateOf<LookupSheetState?>(null) }
  var showDiagnosticsDialog by remember { mutableStateOf(false) }
  var diagnosticsText by remember { mutableStateOf("") }

  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var lastRenderedGen by remember { mutableIntStateOf(-1) }
  val docCache = remember { ConcurrentHashMap<Int, Pair<String, ByteArray>>() }
  val webViewEvents = remember { ConcurrentLinkedQueue<String>() }
  val recordWebViewEvent: (String) -> Unit = remember {
    { message ->
      webViewEvents.add(message)
      while (webViewEvents.size > 30) {
        webViewEvents.poll()
      }
    }
  }
  var eInkFlashTrigger by remember { mutableIntStateOf(0) }
  var lastObservedSpine by remember { mutableIntStateOf(-1) }

  // Pass localized footer templates to ViewModel
  val footerOne = stringResource(R.string.reader_pages_left_one)
  val footerMany = remember(context) { context.resources.getString(R.string.reader_pages_left_many) }
  val footerLast = stringResource(R.string.reader_last_page_in_chapter)
  LaunchedEffect(footerOne, footerMany, footerLast) {
    viewModel.setFooterLabels(footerOne, footerMany, footerLast)
  }

  LaunchedEffect(eInkMode) {
    viewModel.setEInkMode(eInkMode)
  }

  // Keep subtle footer percentage in sync as user flips pages or weights finish loading
  LaunchedEffect(state.displayProgressPercent, webViewRef) {
    webViewRef?.evaluateJavascript(
      "if(window.biblitecaUpdateFooterPercent){window.biblitecaUpdateFooterPercent(${state.displayProgressPercent});}",
      null,
    )
  }

  LaunchedEffect(state.currentSpineIndex, state.currentHtml.isNotEmpty()) {
    if (state.currentHtml.isNotEmpty()) {
      if (lastObservedSpine == -1) {
        lastObservedSpine = state.currentSpineIndex
      } else if (state.currentSpineIndex != lastObservedSpine) {
        lastObservedSpine = state.currentSpineIndex
        if (eInkMode) eInkFlashTrigger++
      }
    }
  }

  val chapterDoneMsg = stringResource(R.string.msg_chapter_done)
  val settingsSavedMsg = stringResource(R.string.msg_settings_saved)
  val bookmarkAddedMsg = stringResource(R.string.reader_bookmark_added)
  val bookmarkRemovedMsg = stringResource(R.string.reader_bookmark_removed)
  val copiedMsg = stringResource(R.string.reader_copied)
  val highlightSavedMsg = stringResource(R.string.reader_highlight_saved)
  val highlightDeletedMsg = stringResource(R.string.reader_highlight_deleted)
  val noteSavedMsg = stringResource(R.string.reader_note_saved)
  val defineTitle = stringResource(R.string.reader_define_title)
  val translateTitle = stringResource(R.string.reader_translate_title)
  val shareNoteLabel = stringResource(R.string.highlight_share_note_label)
  val shareChooserTitle = stringResource(R.string.highlight_share_chooser_title)
  val diagnosticsLoadingMsg = stringResource(R.string.reader_image_diagnostics_loading)
  val diagnosticsCopiedMsg = stringResource(R.string.reader_image_diagnostics_copied)

  val showChrome = chromeVisible || state.error != ReaderError.None
  val showSystemBars =
    showChrome || showNavigationSheet || showAaPopover || showSearchSheet || lookupSheet != null || showDiagnosticsDialog

  // Back button closes active reader overlays gracefully before leaving the book
  BackHandler(
    enabled = showAaPopover || selectionAnchor != null || chromeVisible
  ) {
    when {
      showAaPopover -> showAaPopover = false
      selectionAnchor != null -> {
        selectionAnchor = null
        webViewRef?.evaluateJavascript("window.biblitecaClearSelection()", null)
      }
      chromeVisible -> chromeVisible = false
    }
  }

  // Toggle immersive full-screen system bars cleanly without resizing the WebView
  LaunchedEffect(showSystemBars, state.settings.theme, eInkMode) {
    val window = context.findActivity()?.window ?: return@LaunchedEffect
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    val isLightSurface = if (eInkMode) true else state.settings.theme != ReaderTheme.DARK
    controller.isAppearanceLightStatusBars = isLightSurface
    controller.isAppearanceLightNavigationBars = isLightSurface
    controller.systemBarsBehavior =
      WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (showSystemBars) {
      controller.show(WindowInsetsCompat.Type.systemBars())
    } else {
      controller.hide(WindowInsetsCompat.Type.systemBars())
    }
  }

  // Apply custom per-reader screen brightness from Iluminación tab
  LaunchedEffect(state.settings.brightness) {
    val window = context.findActivity()?.window ?: return@LaunchedEffect
    val lp = window.attributes
    lp.screenBrightness =
      if (state.settings.brightness < 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
      else state.settings.brightness.coerceIn(0.05f, 1f)
    window.attributes = lp
  }

  DisposableEffect(Unit) {
    onDispose {
      val window = context.findActivity()?.window ?: return@onDispose
      val lp = window.attributes
      lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
      window.attributes = lp
      WindowCompat.getInsetsController(window, window.decorView)
        .show(WindowInsetsCompat.Type.systemBars())
    }
  }

  // Keep screen on while reading if enabled
  DisposableEffect(state.settings.keepScreenOn) {
    val window = context.findActivity()?.window
    if (state.settings.keepScreenOn) {
      window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
  }

  val readerBg =
    when (state.settings.theme) {
      ReaderTheme.LIGHT -> Color(0xFFFFFFFF)
      ReaderTheme.SEPIA -> Color(0xFFF3E8D2)
      ReaderTheme.DARK -> Color(0xFF151412)
    }
  val readerFg =
    when (state.settings.theme) {
      ReaderTheme.LIGHT -> Color(0xFF1E1D1A)
      ReaderTheme.SEPIA -> Color(0xFF3A2C1D)
      ReaderTheme.DARK -> Color(0xFFE6E0D6)
    }
  val chromeBg =
    if (eInkMode) androidx.compose.material3.MaterialTheme.colorScheme.surface else readerBg
  val chromeFg =
    if (eInkMode) androidx.compose.material3.MaterialTheme.colorScheme.onSurface else readerFg

  val navigateForward: () -> Unit = {
    val wv = webViewRef
    if (wv != null) {
      val js =
        if (state.settings.navigationMode == ReaderNavigationMode.PAGED) {
          "window.biblitecaNextPage()"
        } else {
          "window.biblitecaScrollPageDown()"
        }
      wv.evaluateJavascript(js) { result ->
        if (result == "\"boundary\"") viewModel.goNextChapter()
      }
    } else {
      viewModel.goNextChapter()
    }
  }

  val navigateBackward: () -> Unit = {
    val wv = webViewRef
    if (wv != null) {
      val js =
        if (state.settings.navigationMode == ReaderNavigationMode.PAGED) {
          "window.biblitecaPrevPage()"
        } else {
          "window.biblitecaScrollPageUp()"
        }
      wv.evaluateJavascript(js) { result ->
        if (result == "\"boundary\"") viewModel.goPreviousChapter(openAtLastPage = true)
      }
    } else {
      viewModel.goPreviousChapter(openAtLastPage = true)
    }
  }

  val latestNavigateForward by rememberUpdatedState(navigateForward)
  val latestNavigateBackward by rememberUpdatedState(navigateBackward)
  val latestCanUseVolumeKeys by
    rememberUpdatedState(
      state.error == ReaderError.None &&
        !showNavigationSheet &&
        !showAaPopover &&
        !showSearchSheet &&
        noteEditorRequest == null &&
        lookupSheet == null &&
        !state.isLoading
    )

  // Hardware Volume Down = next page, Volume Up = previous page while reading
  DisposableEffect(context) {
    val activity = context.findActivity() as? MainActivity
    activity?.readerKeyEventHandler = { event ->
      if (!latestCanUseVolumeKeys) {
        false
      } else {
        when (event.keyCode) {
          KeyEvent.KEYCODE_VOLUME_DOWN -> {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
              chromeVisible = false
              selectionAnchor = null
              latestNavigateForward()
            }
            true
          }
          KeyEvent.KEYCODE_VOLUME_UP -> {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
              chromeVisible = false
              selectionAnchor = null
              latestNavigateBackward()
            }
            true
          }
          else -> false
        }
      }
    }
    onDispose { activity?.readerKeyEventHandler = null }
  }

  fun applyHighlightToWebView(highlight: ReaderHighlight) {
    val jsId = JSONObject.quote(highlight.id)
    val jsQuote = JSONObject.quote(highlight.quote)
    val jsColor = JSONObject.quote(highlight.color.cssHex)
    webViewRef?.evaluateJavascript(
      "if(window.biblitecaApplyHighlight){window.biblitecaApplyHighlight($jsId,$jsQuote,$jsColor);}",
      null,
    )
  }

  fun removeHighlightFromWebView(id: String) {
    val jsId = JSONObject.quote(id)
    webViewRef?.evaluateJavascript(
      "if(window.biblitecaRemoveHighlight){window.biblitecaRemoveHighlight($jsId);}",
      null,
    )
  }

  fun findAndJumpInWebView(quote: String) {
    val jsQuote = JSONObject.quote(quote)
    webViewRef?.evaluateJavascript(
      "if(window.biblitecaFindAndJump){window.biblitecaFindAndJump($jsQuote);}",
      null,
    )
  }

  val density = LocalDensity.current
  val cutoutTopDp = with(density) { WindowInsets.displayCutout.getTop(this).toDp().value.roundToInt() }
  val statusTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp().value.roundToInt() }
  val navBottomDp =
    with(density) {
      maxOf(
        WindowInsets.displayCutout.getBottom(this),
        WindowInsets.navigationBars.getBottom(this),
      ).toDp().value.roundToInt()
    }
  var stableTopInsetDp by remember { mutableIntStateOf(0) }
  var stableBottomInsetDp by remember { mutableIntStateOf(0) }
  val computedTopDp = maxOf(cutoutTopDp, statusTopDp)
  if (computedTopDp > stableTopInsetDp) stableTopInsetDp = computedTopDp
  if (navBottomDp > stableBottomInsetDp) stableBottomInsetDp = navBottomDp

  LaunchedEffect(stableTopInsetDp, stableBottomInsetDp) {
    viewModel.setSafeInsets(
      topDp = maxOf(stableTopInsetDp, 24),
      bottomDp = maxOf(stableBottomInsetDp, 12),
    )
  }

  Box(modifier = modifier.fillMaxSize().background(readerBg)) {
    // Full-bleed edge-to-edge paper surface (extends behind notch); text padding inside HTML clears cutout & footer
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val isLandscape = maxWidth > maxHeight
      val pageAreaHeight = maxHeight
      val containerWidth = maxWidth
      val containerHeight = maxHeight

      LaunchedEffect(isLandscape) {
        viewModel.setLandscape(isLandscape)
      }

      when (state.error) {
        ReaderError.NoEpubLinked ->
          EmptyStateView(
            title = stringResource(R.string.reader_title),
            body = stringResource(R.string.reader_no_epub),
            actionLabel = stringResource(R.string.action_back),
            onAction = onBack,
          )
        ReaderError.FileMissing ->
          EmptyStateView(
            title = stringResource(R.string.reader_title),
            body = stringResource(R.string.reader_file_missing),
            actionLabel = stringResource(R.string.action_back),
            onAction = onBack,
          )
        ReaderError.ParseFailed ->
          EmptyStateView(
            title = stringResource(R.string.reader_title),
            body = stringResource(R.string.msg_epub_error),
            actionLabel = stringResource(R.string.action_back),
            onAction = onBack,
          )
        ReaderError.None -> {
          if (state.currentHtml.isNotEmpty()) {
            EpubWebView(
              html = state.currentHtml,
              chapterHref = state.currentHref,
              readerBgArgb = readerBg.toArgb(),
              generation = state.renderGeneration,
              lastRenderedGen = lastRenderedGen,
              docCache = docCache,
              onRenderedGen = { lastRenderedGen = it },
              onWebViewReady = { webViewRef = it },
              onInterceptResource = { path -> viewModel.readResourceBytes(path) },
              onWebViewEvent = recordWebViewEvent,
              onInterceptLink = { href -> viewModel.navigateByHref(href) },
              onPositionChanged = { y, p, total -> viewModel.onPositionChanged(y, p, total) },
              onChapterEnd = {
                viewModel.onChapterEndReached { title ->
                  scope.launch { snackbarHostState.showSnackbar("$chapterDoneMsg: $title") }
                }
              },
              onChapterBoundarySwipe = { dir ->
                if (dir > 0) viewModel.goNextChapter()
                else viewModel.goPreviousChapter(openAtLastPage = true)
              },
              onChapterBoundaryTurn = { dir, leftHtml, rightHtml, startP, yFrac ->
                if (dir < 0) {
                  viewModel.goPreviousChapter(
                    openAtLastPage = true,
                    entryTurn =
                      CrossChapterEntryTurn(
                        direction = -1,
                        fromLeftHtml = leftHtml,
                        fromRightHtml = rightHtml,
                        startProgress = startP,
                        fingerYFraction = yFrac,
                      ),
                  )
                } else {
                  viewModel.goNextChapter(
                    entryTurn =
                      CrossChapterEntryTurn(
                        direction = 1,
                        fromLeftHtml = leftHtml,
                        fromRightHtml = rightHtml,
                        startProgress = startP,
                        fingerYFraction = yFrac,
                      ),
                  )
                }
              },
              onTapZone = { zone ->
                if (selectionAnchor != null) {
                  selectionAnchor = null
                  webViewRef?.evaluateJavascript("window.biblitecaClearSelection()", null)
                } else if (showAaPopover) {
                  showAaPopover = false
                } else {
                  when (zone) {
                    "center" -> chromeVisible = !chromeVisible
                    "right" -> {
                      chromeVisible = false
                      navigateForward()
                    }
                    "left" -> {
                      chromeVisible = false
                      navigateBackward()
                    }
                  }
                }
              },
              onEInkRefresh = {
                if (eInkMode) eInkFlashTrigger++
              },
              onTextSelected = { text, topF, bottomF, centerXF ->
                chromeVisible = false
                showAaPopover = false
                selectionAnchor = TextSelectionAnchor(text, topF, bottomF, centerXF)
              },
              onSelectionCleared = {
                selectionAnchor = null
              },
              onHighlightTapped = { id ->
                val hl = viewModel.findHighlightById(id)
                if (hl != null) {
                  selectionAnchor = null
                  noteEditorRequest =
                    NoteEditorRequest(
                      existingId = hl.id,
                      quote = hl.quote,
                      initialNote = hl.note,
                      initialColor = hl.color,
                      chapterTitle = hl.chapterTitle.ifBlank { state.currentChapterTitle },
                    )
                }
              },
              onPagePreviewsReady = { json ->
                viewModel.onPagePreviewsReady(json)
              },
              onMiniCarouselSelectPage = {
                chromeVisible = false
              },
              onMiniCarouselDismiss = {
                chromeVisible = false
              },
              modifier = Modifier.fillMaxSize(),
            )

            // Bookmark ribbons & corner touch zones anchored directly to physical screen corners
            if (!showChrome) {
              val cutoutLeftDp =
                with(density) { WindowInsets.displayCutout.getLeft(this, androidx.compose.ui.unit.LayoutDirection.Ltr).toDp().value.roundToInt() }
              val cutoutRightDp =
                with(density) { WindowInsets.displayCutout.getRight(this, androidx.compose.ui.unit.LayoutDirection.Ltr).toDp().value.roundToInt() }
              val ribbonTopClearanceDp = maxOf(cutoutTopDp, statusTopDp, stableTopInsetDp.takeIf { !isLandscape } ?: 0, 12)
              Box(modifier = Modifier.fillMaxSize().zIndex(10f)) {
                BookmarkOverlayZones(
                  state = state,
                  pageAreaHeight = pageAreaHeight,
                  topClearanceDp = ribbonTopClearanceDp,
                  leftCutoutDp = cutoutLeftDp,
                  rightCutoutDp = cutoutRightDp,
                  onToggleSide = { side ->
                    viewModel.toggleBookmark(side) { added ->
                      scope.launch {
                        snackbarHostState.showSnackbar(
                          if (added) bookmarkAddedMsg else bookmarkRemovedMsg
                        )
                      }
                    }
                  },
                )
              }
            }

            // Play Books–style floating selection popup anchored near highlighted text
            val sel = selectionAnchor
            if (sel != null) {
              val popupWidth = 236.dp
              val popupHeight = 296.dp
              val xOffset =
                (containerWidth * sel.centerXFraction - popupWidth / 2)
                  .coerceIn(12.dp, (containerWidth - popupWidth - 12.dp).coerceAtLeast(12.dp))
              val preferBelow = sel.bottomFraction < 0.56f
              val yOffset =
                if (preferBelow) {
                  (containerHeight * sel.bottomFraction + 10.dp)
                    .coerceIn(16.dp, (containerHeight - popupHeight - 16.dp).coerceAtLeast(16.dp))
                } else {
                  (containerHeight * sel.topFraction - popupHeight - 10.dp)
                    .coerceIn(16.dp, (containerHeight - popupHeight - 16.dp).coerceAtLeast(16.dp))
                }

              ReaderSelectionPopup(
                onSelectHighlightColor = { color ->
                  val saved = viewModel.saveHighlight(quote = sel.text, color = color)
                  applyHighlightToWebView(saved)
                  selectionAnchor = null
                  webViewRef?.evaluateJavascript("window.biblitecaClearSelection()", null)
                  scope.launch { snackbarHostState.showSnackbar(highlightSavedMsg) }
                },
                onAddNote = {
                  val quoteText = sel.text
                  selectionAnchor = null
                  webViewRef?.evaluateJavascript("window.biblitecaClearSelection()", null)
                  noteEditorRequest =
                    NoteEditorRequest(
                      existingId = null,
                      quote = quoteText,
                      initialNote = "",
                      initialColor = HighlightColor.YELLOW,
                      chapterTitle = state.currentChapterTitle,
                    )
                },
                onDefine = {
                  val quoteText = sel.text
                  selectionAnchor = null
                  webViewRef?.evaluateJavascript("window.biblitecaClearSelection()", null)
                  val lang = Locale.getDefault().language
                  lookupSheet =
                    LookupSheetState(
                      title = defineTitle,
                      query = quoteText,
                      isTranslate = false,
                      result = LookupResult.Loading,
                    )
                  scope.launch {
                    val res = ReaderLookupService.defineWord(quoteText, lang)
                    lookupSheet = lookupSheet?.copy(result = res)
                  }
                },
                onTranslate = {
                  val quoteText = sel.text
                  selectionAnchor = null
                  webViewRef?.evaluateJavascript("window.biblitecaClearSelection()", null)
                  val lang = Locale.getDefault().language
                  lookupSheet =
                    LookupSheetState(
                      title = translateTitle,
                      query = quoteText,
                      isTranslate = true,
                      result = LookupResult.Loading,
                    )
                  scope.launch {
                    val res = ReaderLookupService.translateText(quoteText, lang)
                    lookupSheet = lookupSheet?.copy(result = res)
                  }
                },
                onCopy = {
                  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                  cm?.setPrimaryClip(ClipData.newPlainText("Biblioteca", sel.text))
                  selectionAnchor = null
                  webViewRef?.evaluateJavascript("window.biblitecaClearSelection()", null)
                  scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
                },
                onSearchInBook = {
                  val queryText = sel.text.trim().take(60)
                  selectionAnchor = null
                  webViewRef?.evaluateJavascript("window.biblitecaClearSelection()", null)
                  initialSearchQuery = queryText
                  showSearchSheet = true
                },
                modifier = Modifier.offset(x = xOffset, y = yOffset),
              )
            }
          }
        }
      }
    }

    // Play Books–style Center Mini-Page Carousel rendered live with authentic EPUB HTML formatting inside WebView
    val showMiniCarousel =
      showChrome &&
        !showAaPopover &&
        state.error == ReaderError.None &&
        state.settings.navigationMode == ReaderNavigationMode.PAGED &&
        state.totalPagesInChapter > 0
    val primaryColorHex =
      String.format(
        Locale.US,
        "#%06X",
        0xFFFFFF and androidx.compose.material3.MaterialTheme.colorScheme.primary.toArgb(),
      )
    val miniChapterTitle = state.currentChapterTitle.ifBlank { state.book?.title.orEmpty() }
    val topChromeCssPx = maxOf(stableTopInsetDp, 24) + 68
    val bottomChromeCssPx = maxOf(stableBottomInsetDp, 12) + 74

    LaunchedEffect(
      showMiniCarousel,
      state.currentPageIndex,
      state.totalPagesInChapter,
      state.displayProgressPercent,
      state.renderGeneration,
      miniChapterTitle,
      primaryColorHex,
      topChromeCssPx,
      bottomChromeCssPx,
      webViewRef,
    ) {
      val wv = webViewRef ?: return@LaunchedEffect
      if (showMiniCarousel) {
        val percents = JSONArray()
        for (i in 0 until state.totalPagesInChapter.coerceAtLeast(1)) {
          percents.put(state.bookPercentForChapterPage(i))
        }
        val jsPrimary = JSONObject.quote(primaryColorHex)
        val jsTitle = JSONObject.quote(miniChapterTitle)
        wv.evaluateJavascript(
          "if(window.biblitecaSetMiniCarousel){window.biblitecaSetMiniCarousel(true,$jsPrimary,$jsTitle,$percents,$topChromeCssPx,$bottomChromeCssPx);}",
          null,
        )
      } else {
        wv.evaluateJavascript(
          "if(window.biblitecaSetMiniCarousel){window.biblitecaSetMiniCarousel(false);}",
          null,
        )
      }
    }

    // Top Chrome Bar (Back, Search, Aa, ⋮)
    val topBarComposable: @Composable () -> Unit = {
      ReaderTopChromeBar(
        state = state,
        chromeBg = chromeBg,
        chromeFg = chromeFg,
        aaActive = showAaPopover,
        onBack = onBack,
        onOpenSearch = {
          showAaPopover = false
          initialSearchQuery = ""
          showSearchSheet = true
        },
        onToggleAaPopover = { showAaPopover = !showAaPopover },
        onOpenNavigationTab = { tab ->
          showAaPopover = false
          navigationSheetTab = tab
          showNavigationSheet = true
        },
        onToggleChapterDone = { viewModel.toggleCurrentChapterDone() },
        onOpenDiagnostics = {
          showAaPopover = false
          val summary = viewModel.getEpubImageDiagnosticsSummary()
          diagnosticsText = "$summary\n\n$diagnosticsLoadingMsg"
          showDiagnosticsDialog = true
          val wv = webViewRef
          if (wv != null) {
            wv.evaluateJavascript(
              "(function(){try{return window.biblitecaGetImageDiagnostics ? window.biblitecaGetImageDiagnostics() : '{}';}catch(e){return JSON.stringify({error:String(e)});}})()",
            ) { raw ->
              val decodedJson =
                runCatching {
                  val unwrapped = JSONArray("[$raw]").optString(0, "{}")
                  JSONObject(unwrapped).toString(2)
                }.getOrElse { raw ?: "{}" }
              val eventsBlock =
                if (webViewEvents.isEmpty()) "none"
                else webViewEvents.joinToString(separator = "\n") { "  - $it" }
              diagnosticsText =
                buildString {
                  appendLine(summary)
                  appendLine()
                  appendLine("=== DOM / Images ===")
                  appendLine(decodedJson)
                  appendLine()
                  appendLine("=== WebView Events ===")
                  appendLine(eventsBlock)
                }.trimEnd()
            }
          } else {
            val eventsBlock =
              if (webViewEvents.isEmpty()) "none"
              else webViewEvents.joinToString(separator = "\n") { "  - $it" }
            diagnosticsText = "$summary\n\n=== WebView Events ===\n$eventsBlock"
          }
        },
      )
    }

    if (eInkMode) {
      if (showChrome) {
        Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) { topBarComposable() }
      }
    } else {
      AnimatedVisibility(
        visible = showChrome,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
      ) {
        topBarComposable()
      }
    }

    // Floating Play Books–style "Aa" Popover (Texto | Iluminación)
    if (showAaPopover && showChrome) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
            ) { showAaPopover = false },
      ) {
        Box(
          modifier =
            Modifier.align(Alignment.TopEnd)
              .statusBarsPadding()
              .padding(top = 64.dp, end = 12.dp, start = 12.dp)
              .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
              ) {},
        ) {
          ReaderAppearancePopover(
            current = state.settings,
            onPreviewChange = { viewModel.updateSettingsPreview(it) },
            onSaveBook = { s ->
              viewModel.saveSettingsForBook(s) {
                showAaPopover = false
                scope.launch { snackbarHostState.showSnackbar(settingsSavedMsg) }
              }
            },
            onSaveGlobal = { s ->
              viewModel.saveSettingsGlobally(s) {
                showAaPopover = false
                scope.launch { snackbarHostState.showSnackbar(settingsSavedMsg) }
              }
            },
          )
        }
      }
    }

    // Bottom Scrubber Bar (TOC icon, Slider, global page count)
    val showBottomBar =
      showChrome && !showAaPopover && state.error == ReaderError.None && state.spineItems.isNotEmpty()
    val bottomBarComposable: @Composable () -> Unit = {
      ReaderBottomScrubberBar(
        state = state,
        chromeBg = chromeBg,
        chromeFg = chromeFg,
        onOpenToc = {
          navigationSheetTab = 0
          showNavigationSheet = true
        },
        onScrubPage = { targetPage ->
          webViewRef?.evaluateJavascript("window.biblitecaGoToPage($targetPage)", null)
        },
        onScrubSpine = { targetSpine ->
          viewModel.navigateToSpine(targetSpine)
        },
      )
    }

    if (eInkMode) {
      if (showBottomBar) {
        Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
          bottomBarComposable()
        }
      }
    } else {
      AnimatedVisibility(
        visible = showBottomBar,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
      ) {
        bottomBarComposable()
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(bottom = if (showBottomBar) 72.dp else 12.dp),
    )

    BlockingLoadingOverlay(
      visible = state.isLoading,
      message = stringResource(R.string.loading_epub),
    )

    EInkCleanseFlashOverlay(
      triggerCount = eInkFlashTrigger,
      enabled = eInkMode,
    )
  }

  // 3-Tab Navigation Bottom Sheet (Índice | Marcadores | Notas y resaltados)
  if (showNavigationSheet) {
    ReaderNavigationSheet(
      state = state,
      selectedTab = navigationSheetTab,
      onSelectTab = { navigationSheetTab = it },
      onDismiss = { showNavigationSheet = false },
      onSelectToc = { spineIdx, anchor ->
        showNavigationSheet = false
        chromeVisible = false
        viewModel.navigateToSpine(spineIdx, anchor)
      },
      onSelectBookmark = { bookmark ->
        showNavigationSheet = false
        chromeVisible = false
        viewModel.jumpToBookmark(bookmark) { pageIdx, scrollY ->
          if (state.settings.navigationMode == ReaderNavigationMode.PAGED) {
            webViewRef?.evaluateJavascript("window.biblitecaGoToPage($pageIdx)", null)
          } else {
            webViewRef?.evaluateJavascript("window.biblitecaScrollToY($scrollY)", null)
          }
        }
      },
      onDeleteBookmark = { viewModel.deleteBookmark(it) },
      onSelectHighlight = { hl ->
        showNavigationSheet = false
        chromeVisible = false
        viewModel.jumpToQuoteInSpine(hl.spineIndex, hl.quote) { q ->
          findAndJumpInWebView(q)
        }
      },
      onShareHighlight = { hl ->
        shareHighlightWithNote(
          context = context,
          quote = hl.quote,
          note = hl.note,
          bookTitle = state.book?.title.orEmpty(),
          author = state.book?.author.orEmpty(),
          chapterTitle = hl.chapterTitle,
          noteLabel = shareNoteLabel,
          chooserTitle = shareChooserTitle,
        )
      },
      onEditHighlight = { hl ->
        showNavigationSheet = false
        noteEditorRequest =
          NoteEditorRequest(
            existingId = hl.id,
            quote = hl.quote,
            initialNote = hl.note,
            initialColor = hl.color,
            chapterTitle = hl.chapterTitle,
          )
      },
      onDeleteHighlight = { id ->
        viewModel.deleteHighlight(id)
        removeHighlightFromWebView(id)
        scope.launch { snackbarHostState.showSnackbar(highlightDeletedMsg) }
      },
    )
  }

  // Full-Book Search Sheet
  if (showSearchSheet) {
    ReaderBookSearchSheet(
      initialQuery = initialSearchQuery,
      results = state.searchResults,
      isSearching = state.isSearchingBook,
      onSearch = { viewModel.searchInBook(it) },
      onSelectResult = { hit ->
        showSearchSheet = false
        chromeVisible = false
        viewModel.jumpToQuoteInSpine(hit.spineIndex, hit.query) { q ->
          findAndJumpInWebView(q)
        }
      },
      onDismiss = {
        showSearchSheet = false
        viewModel.clearSearchResults()
      },
    )
  }

  // Note / Highlight Editor Dialog
  val noteReq = noteEditorRequest
  if (noteReq != null) {
    ReaderNoteEditorDialog(
      quote = noteReq.quote,
      initialNote = noteReq.initialNote,
      initialColor = noteReq.initialColor,
      canDelete = noteReq.existingId != null,
      onDismiss = { noteEditorRequest = null },
      onSave = { noteText, color ->
        val saved =
          viewModel.saveHighlight(
            quote = noteReq.quote,
            color = color,
            note = noteText,
            existingId = noteReq.existingId,
          )
        applyHighlightToWebView(saved)
        noteEditorRequest = null
        scope.launch { snackbarHostState.showSnackbar(noteSavedMsg) }
      },
      onShare = { currentNote ->
        shareHighlightWithNote(
          context = context,
          quote = noteReq.quote,
          note = currentNote,
          bookTitle = state.book?.title.orEmpty(),
          author = state.book?.author.orEmpty(),
          chapterTitle = noteReq.chapterTitle.ifBlank { state.currentChapterTitle },
          noteLabel = shareNoteLabel,
          chooserTitle = shareChooserTitle,
        )
      },
      onDelete = {
        noteReq.existingId?.let { id ->
          viewModel.deleteHighlight(id)
          removeHighlightFromWebView(id)
        }
        noteEditorRequest = null
        scope.launch { snackbarHostState.showSnackbar(highlightDeletedMsg) }
      },
    )
  }

  // Define / Translate Bottom Sheet
  val lookup = lookupSheet
  if (lookup != null) {
    ReaderLookupSheet(
      title = lookup.title,
      result = lookup.result,
      showExternalTranslateButton = lookup.isTranslate,
      onOpenExternalTranslate = {
        val processIntent =
          Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, lookup.query)
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
          }
        val launched =
          runCatching {
            context.startActivity(Intent.createChooser(processIntent, lookup.title))
          }.isSuccess
        if (!launched) {
          val shareIntent =
            Intent(Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(Intent.EXTRA_TEXT, lookup.query)
            }
          runCatching { context.startActivity(Intent.createChooser(shareIntent, lookup.title)) }
        }
      },
      onDismiss = { lookupSheet = null },
    )
  }

  if (showDiagnosticsDialog) {
    AlertDialog(
      onDismissRequest = { showDiagnosticsDialog = false },
      title = { Text(stringResource(R.string.reader_image_diagnostics_title)) },
      text = {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(360.dp)
              .verticalScroll(rememberScrollState()),
        ) {
          Text(
            text = diagnosticsText,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.testTag("reader_diagnostics_text"),
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Biblioteca Diagnostics", diagnosticsText))
            scope.launch { snackbarHostState.showSnackbar(diagnosticsCopiedMsg) }
          },
          modifier = Modifier.testTag("reader_diagnostics_copy_button"),
        ) {
          Text(stringResource(R.string.reader_action_copy))
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showDiagnosticsDialog = false },
          modifier = Modifier.testTag("reader_diagnostics_close_button"),
        ) {
          Text(stringResource(R.string.action_close))
        }
      },
    )
  }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.BookmarkOverlayZones(
  state: EpubReaderUiState,
  pageAreaHeight: Dp,
  topClearanceDp: Int,
  leftCutoutDp: Int,
  rightCutoutDp: Int,
  onToggleSide: (BookmarkSide) -> Unit,
) {
  val cornerHeight = (topClearanceDp + 64).coerceIn(72, 140).dp

  if (state.isTwoPageSpreadActive) {
    val leftDesc = stringResource(R.string.cd_bookmark_corner_left)
    val rightDesc = stringResource(R.string.cd_bookmark_corner_right)

    AnimatedBookmarkRibbon(
      visible = state.isLeftBookmarkActive,
      ribbonWidth = 20.dp,
      ribbonHeight = (pageAreaHeight * 0.96f).coerceAtLeast(120.dp),
      modifier =
        Modifier.align(Alignment.TopCenter)
          .offset(x = (-12).dp)
          .testTag("reader_ribbon_left"),
    )

    AnimatedBookmarkRibbon(
      visible = state.isRightBookmarkActive,
      ribbonWidth = 20.dp,
      ribbonHeight = (pageAreaHeight * 0.96f).coerceAtLeast(120.dp),
      modifier =
        Modifier.align(Alignment.TopCenter)
          .offset(x = 12.dp)
          .testTag("reader_ribbon_right"),
    )

    Box(
      modifier =
        Modifier.align(Alignment.TopStart)
          .width((96 + leftCutoutDp).dp)
          .height(cornerHeight)
          .semantics { contentDescription = leftDesc }
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Button,
          ) { onToggleSide(BookmarkSide.LEFT) }
          .testTag("reader_bookmark_corner_left"),
    )

    if (state.hasRightSpreadPage) {
      Box(
        modifier =
          Modifier.align(Alignment.TopEnd)
            .width((96 + rightCutoutDp).dp)
            .height(cornerHeight)
            .semantics { contentDescription = rightDesc }
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              role = Role.Button,
            ) { onToggleSide(BookmarkSide.RIGHT) }
            .testTag("reader_bookmark_corner_right"),
      )
    }
  } else {
    val singleDesc = stringResource(R.string.cd_bookmark_corner)
    val singleRibbonHeight = (topClearanceDp + 44).coerceIn(52, 110).dp

    AnimatedBookmarkRibbon(
      visible = state.isSingleBookmarkActive,
      ribbonWidth = 22.dp,
      ribbonHeight = singleRibbonHeight,
      modifier =
        Modifier.align(Alignment.TopEnd)
          .padding(end = (18 + rightCutoutDp).dp)
          .testTag("reader_ribbon_single"),
    )

    Box(
      modifier =
        Modifier.align(Alignment.TopEnd)
          .width((96 + rightCutoutDp).dp)
          .height(cornerHeight)
          .semantics { contentDescription = singleDesc }
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Button,
          ) { onToggleSide(BookmarkSide.SINGLE) }
          .testTag("reader_bookmark_corner_single"),
    )
  }
}

@Composable
private fun AnimatedBookmarkRibbon(
  visible: Boolean,
  ribbonWidth: Dp,
  ribbonHeight: Dp,
  modifier: Modifier = Modifier,
) {
  val eInkMode = LocalEInkMode.current
  val progress =
    if (eInkMode) {
      if (visible) 1f else 0f
    } else {
      val animated by
        animateFloatAsState(
          targetValue = if (visible) 1f else 0f,
          animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
          label = "bookmark_ribbon_progress",
        )
      animated
    }

  if (progress <= 0.01f) return

  Canvas(modifier = modifier.width(ribbonWidth).height(ribbonHeight)) {
    val w = size.width
    val h = (size.height * progress).coerceAtLeast(1f)
    val notch = (w * 0.46f).coerceAtMost(h * 0.38f)

    if (!eInkMode) {
      val shadowPath =
        Path().apply {
          moveTo(2.dp.toPx(), 0f)
          lineTo(w + 2.dp.toPx(), 0f)
          lineTo(w + 2.dp.toPx(), h + 2.dp.toPx())
          lineTo(w * 0.5f + 2.dp.toPx(), (h - notch + 2.dp.toPx()).coerceAtLeast(0f))
          lineTo(2.dp.toPx(), h + 2.dp.toPx())
          close()
        }
      drawPath(path = shadowPath, color = Color.Black.copy(alpha = 0.22f * progress.coerceIn(0f, 1f)))
    }

    val ribbonPath =
      Path().apply {
        moveTo(0f, 0f)
        lineTo(w, 0f)
        lineTo(w, h)
        lineTo(w * 0.5f, (h - notch).coerceAtLeast(0f))
        lineTo(0f, h)
        close()
      }
    drawPath(
      path = ribbonPath,
      brush =
        Brush.horizontalGradient(
          colors = listOf(BookmarkRibbonDarkRed, BookmarkRibbonRed, BookmarkRibbonBrightRed, BookmarkRibbonDarkRed)
        ),
    )

    val stitchInset = w * 0.14f
    val edgeBottom = (h - notch * 0.55f).coerceAtLeast(0f)
    drawLine(
      color = Color.White.copy(alpha = 0.24f),
      start = Offset(stitchInset, 0f),
      end = Offset(stitchInset, edgeBottom),
      strokeWidth = 1.dp.toPx(),
    )
    drawLine(
      color = Color.White.copy(alpha = 0.18f),
      start = Offset(w - stitchInset, 0f),
      end = Offset(w - stitchInset, edgeBottom),
      strokeWidth = 1.dp.toPx(),
    )
  }
}

/**
 * Custom WebView subclass that keeps Android's ActionMode alive (so Chromium's native blue
 * text-selection handles remain fully visible and draggable across multiple words/lines) while
 * clearing the duplicate system Copy/Share menu items so our Play Books–style popup renders cleanly.
 */
private class ReaderWebView(context: Context) : WebView(context) {
  override fun startActionMode(callback: ActionMode.Callback?): ActionMode? {
    if (callback == null) return null
    return super.startActionMode(EmptyMenuCallback(callback))
  }

  override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
    if (callback == null) return null
    val wrapped: ActionMode.Callback =
      if (callback is ActionMode.Callback2) EmptyMenuCallback2(callback)
      else EmptyMenuCallback(callback)
    return super.startActionMode(wrapped, type)
  }

  private open class EmptyMenuCallback(
    private val delegate: ActionMode.Callback,
  ) : ActionMode.Callback {
    override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
      delegate.onCreateActionMode(mode, menu)
      menu?.clear()
      return true
    }

    override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean {
      delegate.onPrepareActionMode(mode, menu)
      menu?.clear()
      return true
    }

    override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean = false

    override fun onDestroyActionMode(mode: ActionMode?) {
      delegate.onDestroyActionMode(mode)
    }
  }

  private class EmptyMenuCallback2(
    private val delegate2: ActionMode.Callback2,
  ) : ActionMode.Callback2() {
    override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
      delegate2.onCreateActionMode(mode, menu)
      menu?.clear()
      return true
    }

    override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean {
      delegate2.onPrepareActionMode(mode, menu)
      menu?.clear()
      return true
    }

    override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean = false

    override fun onDestroyActionMode(mode: ActionMode?) {
      delegate2.onDestroyActionMode(mode)
    }

    override fun onGetContentRect(mode: ActionMode?, view: View?, outRect: Rect?) {
      delegate2.onGetContentRect(mode, view, outRect)
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EpubWebView(
  html: String,
  chapterHref: String,
  readerBgArgb: Int,
  generation: Int,
  lastRenderedGen: Int,
  docCache: ConcurrentHashMap<Int, Pair<String, ByteArray>>,
  onRenderedGen: (Int) -> Unit,
  onWebViewReady: (WebView) -> Unit,
  onInterceptResource: (String) -> ByteArray?,
  onWebViewEvent: (String) -> Unit,
  onInterceptLink: (String) -> Boolean,
  onPositionChanged: (Int, Int, Int) -> Unit,
  onChapterEnd: () -> Unit,
  onChapterBoundarySwipe: (Int) -> Unit,
  onChapterBoundaryTurn: (Int, String, String, Float, Float) -> Unit,
  onTapZone: (String) -> Unit,
  onEInkRefresh: () -> Unit,
  onTextSelected: (String, Float, Float, Float) -> Unit,
  onSelectionCleared: () -> Unit,
  onHighlightTapped: (String) -> Unit,
  onPagePreviewsReady: (String) -> Unit,
  onMiniCarouselSelectPage: (Int) -> Unit,
  onMiniCarouselDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestInterceptResource by rememberUpdatedState(onInterceptResource)
  val latestWebViewEvent by rememberUpdatedState(onWebViewEvent)
  val latestInterceptLink by rememberUpdatedState(onInterceptLink)
  val latestPositionChanged by rememberUpdatedState(onPositionChanged)
  val latestChapterEnd by rememberUpdatedState(onChapterEnd)
  val latestChapterBoundarySwipe by rememberUpdatedState(onChapterBoundarySwipe)
  val latestChapterBoundaryTurn by rememberUpdatedState(onChapterBoundaryTurn)
  val latestTapZone by rememberUpdatedState(onTapZone)
  val latestEInkRefresh by rememberUpdatedState(onEInkRefresh)
  val latestTextSelected by rememberUpdatedState(onTextSelected)
  val latestSelectionCleared by rememberUpdatedState(onSelectionCleared)
  val latestHighlightTapped by rememberUpdatedState(onHighlightTapped)
  val latestPagePreviewsReady by rememberUpdatedState(onPagePreviewsReady)
  val latestMiniCarouselSelect by rememberUpdatedState(onMiniCarouselSelectPage)
  val latestMiniCarouselDismiss by rememberUpdatedState(onMiniCarouselDismiss)

  AndroidView(
    modifier = modifier.testTag("epub_webview"),
    factory = { ctx ->
      val appCtx = ctx.applicationContext
      ReaderWebView(ctx).apply {
        setBackgroundColor(readerBgArgb)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.loadsImagesAutomatically = true
        settings.blockNetworkImage = false
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.defaultTextEncodingName = "UTF-8"
        // Disable WebView Font Boosting so vertical line slices never clip top/bottom lines
        settings.textZoom = 100

        addJavascriptInterface(
          object {
            @JavascriptInterface
            fun onPositionChanged(scrollY: Int, pageIndex: Int, totalPages: Int) {
              post { latestPositionChanged(scrollY, pageIndex, totalPages) }
            }

            @JavascriptInterface
            fun onChapterEndReached() {
              post { latestChapterEnd() }
            }

            @JavascriptInterface
            fun onChapterBoundarySwipe(direction: Int) {
              post { latestChapterBoundarySwipe(direction) }
            }

            @JavascriptInterface
            fun onChapterBoundaryTurn(
              direction: Int,
              fromLeftHtml: String,
              fromRightHtml: String,
              startProgress: Float,
              fingerYFraction: Float,
            ) {
              post {
                latestChapterBoundaryTurn(
                  direction,
                  fromLeftHtml,
                  fromRightHtml,
                  startProgress,
                  fingerYFraction,
                )
              }
            }

            @JavascriptInterface
            fun onReaderTapZone(zone: String) {
              post { latestTapZone(zone) }
            }

            @JavascriptInterface
            fun onEInkRefresh() {
              post { latestEInkRefresh() }
            }

            @JavascriptInterface
            fun onTextSelected(text: String, topFraction: Float, bottomFraction: Float, centerXFraction: Float) {
              post { latestTextSelected(text, topFraction, bottomFraction, centerXFraction) }
            }

            @JavascriptInterface
            fun onSelectionCleared() {
              post { latestSelectionCleared() }
            }

            @JavascriptInterface
            fun onHighlightTapped(highlightId: String) {
              post { latestHighlightTapped(highlightId) }
            }

            @JavascriptInterface
            fun onPagePreviewsReady(jsonArray: String) {
              post { latestPagePreviewsReady(jsonArray) }
            }

            @JavascriptInterface
            fun onMiniCarouselSelectPage(pageIndex: Int) {
              post { latestMiniCarouselSelect(pageIndex) }
            }

            @JavascriptInterface
            fun onMiniCarouselDismiss() {
              post { latestMiniCarouselDismiss() }
            }
          },
          "BiblitecaBridge",
        )

        webChromeClient =
          object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
              if (consoleMessage != null) {
                val lvl = consoleMessage.messageLevel()
                if (lvl == ConsoleMessage.MessageLevel.ERROR || lvl == ConsoleMessage.MessageLevel.WARNING) {
                  latestWebViewEvent("JS[$lvl]: ${consoleMessage.message()} (@${consoleMessage.lineNumber()})")
                }
              }
              return super.onConsoleMessage(consoleMessage)
            }
          }

        webViewClient =
          object : WebViewClient() {
            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?,
            ): WebResourceResponse? {
              val uri = request?.url ?: return null
              val response =
                resolveEpubWebResource(
                  scheme = uri.scheme,
                  host = uri.host,
                  encodedPath = uri.encodedPath ?: uri.path,
                  readResource = { path -> latestInterceptResource(path) },
                  readFont = { fontName -> readBundledReaderFontBytes(appCtx, fontName) },
                  readDocument = { gen, docPath ->
                    val cached = docCache[gen]
                    if (cached != null &&
                      EpubParser.normalizeHref(docPath).equals(cached.first, ignoreCase = true)
                    ) {
                      cached.second
                    } else {
                      null
                    }
                  },
                )
              if (response != null && response.statusCode >= 400) {
                latestWebViewEvent("RES ${response.statusCode}: $uri")
              }
              return response
            }

            override fun onReceivedHttpError(
              view: WebView?,
              request: WebResourceRequest?,
              errorResponse: WebResourceResponse?,
            ) {
              super.onReceivedHttpError(view, request, errorResponse)
              if (request != null && errorResponse != null) {
                latestWebViewEvent("HTTP ${errorResponse.statusCode}: ${request.url}")
              }
            }

            override fun onReceivedError(
              view: WebView?,
              request: WebResourceRequest?,
              error: WebResourceError?,
            ) {
              super.onReceivedError(view, request, error)
              if (request != null && error != null) {
                latestWebViewEvent("ERR ${error.errorCode} (${error.description}): ${request.url}")
              }
            }

            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val uri = request?.url ?: return false
              if (uri.host == EpubHtmlRenderer.VIRTUAL_HOST) {
                val rawPath = uri.path.orEmpty().removePrefix("/")
                val decodedPath =
                  runCatching {
                    URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8.name())
                  }.getOrDefault(rawPath)
                val strippedDocPath =
                  when {
                    decodedPath.startsWith(EpubHtmlRenderer.VIRTUAL_DOC_PREFIX) -> {
                      val afterPrefix = decodedPath.removePrefix(EpubHtmlRenderer.VIRTUAL_DOC_PREFIX)
                      val slashIdx = afterPrefix.indexOf('/')
                      if (slashIdx >= 0) afterPrefix.substring(slashIdx + 1) else afterPrefix
                    }
                    decodedPath.startsWith(EpubHtmlRenderer.VIRTUAL_ENTRY_PREFIX) -> {
                      decodedPath.removePrefix(EpubHtmlRenderer.VIRTUAL_ENTRY_PREFIX)
                    }
                    else -> decodedPath
                  }
                val relative = strippedDocPath + (uri.fragment?.let { "#$it" }.orEmpty())
                return latestInterceptLink(relative)
              }
              return true
            }
          }

        onWebViewReady(this)
      }
    },
    update = { webView ->
      webView.setBackgroundColor(readerBgArgb)
      if (generation != lastRenderedGen) {
        onRenderedGen(generation)
        val normalizedHref = EpubParser.normalizeHref(chapterHref).ifBlank { "chapter.xhtml" }
        docCache[generation] = normalizedHref to html.toByteArray(StandardCharsets.UTF_8)
        docCache.keys.filter { it < generation - 3 }.forEach { docCache.remove(it) }
        webView.loadUrl(EpubHtmlRenderer.buildDocumentUrl(generation, normalizedHref))
      }
    },
  )
}

/**
 * Resolves WebView requests for the offline EPUB reader:
 * - Allows `data:`, `about:`, and `blob:` URIs (inline assets and internal browser state).
 * - Serves bundled reader `.ttf` fonts from [EpubHtmlRenderer.VIRTUAL_FONT_PREFIX].
 * - Serves rendered chapter HTML from [EpubHtmlRenderer.VIRTUAL_DOC_PREFIX] and relative EPUB
 *   subresources (CSS, images, fonts) resolved against the chapter path.
 * - Serves larger EPUB ZIP binary entries directly from [EpubHtmlRenderer.VIRTUAL_ENTRY_PREFIX].
 * - Blocks all external network/file requests with HTTP 404.
 */
internal fun resolveEpubWebResource(
  scheme: String?,
  host: String?,
  encodedPath: String?,
  readResource: (String) -> ByteArray?,
  readFont: (String) -> ByteArray? = { null },
  readDocument: (Int, String) -> ByteArray? = { _, _ -> null },
): WebResourceResponse? {
  val normalizedScheme = scheme?.lowercase()
  if (normalizedScheme == "data" || normalizedScheme == "about" || normalizedScheme == "blob") {
    return null
  }
  if (host != EpubHtmlRenderer.VIRTUAL_HOST) {
    return WebResourceResponse(
      "text/plain",
      "UTF-8",
      404,
      "Blocked",
      emptyMap(),
      ByteArrayInputStream(ByteArray(0)),
    )
  }
  val rawPath = encodedPath.orEmpty().removePrefix("/")
  val decodedPath =
    runCatching { URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8.name()) }
      .getOrDefault(rawPath)
  val corsHeaders = mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "max-age=3600")
  if (decodedPath.startsWith(EpubHtmlRenderer.VIRTUAL_FONT_PREFIX)) {
    val fontFileName = decodedPath.removePrefix(EpubHtmlRenderer.VIRTUAL_FONT_PREFIX)
    val fontBytes = readFont(fontFileName)
    return if (fontBytes != null) {
      WebResourceResponse(
        "font/ttf",
        null,
        200,
        "OK",
        corsHeaders,
        ByteArrayInputStream(fontBytes),
      )
    } else {
      WebResourceResponse(
        "text/plain",
        "UTF-8",
        404,
        "Font Not Found",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0)),
      )
    }
  }

  val epubLookupPath: String
  val rawLookupPath: String
  if (decodedPath.startsWith(EpubHtmlRenderer.VIRTUAL_DOC_PREFIX)) {
    val afterPrefix = decodedPath.removePrefix(EpubHtmlRenderer.VIRTUAL_DOC_PREFIX)
    val slashIdx = afterPrefix.indexOf('/')
    if (slashIdx > 0) {
      val gen = afterPrefix.substring(0, slashIdx).toIntOrNull()
      val restPath = afterPrefix.substring(slashIdx + 1)
      if (gen != null) {
        val docBytes = readDocument(gen, restPath)
        if (docBytes != null) {
          return WebResourceResponse(
            "text/html",
            "UTF-8",
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store"),
            ByteArrayInputStream(docBytes),
          )
        }
      }
      epubLookupPath = restPath
      val rawAfterPrefix = rawPath.removePrefix(EpubHtmlRenderer.VIRTUAL_DOC_PREFIX)
      rawLookupPath =
        if (rawAfterPrefix.contains('/')) rawAfterPrefix.substringAfter('/') else rawAfterPrefix
    } else {
      epubLookupPath = decodedPath
      rawLookupPath = rawPath
    }
  } else if (decodedPath.startsWith(EpubHtmlRenderer.VIRTUAL_ENTRY_PREFIX)) {
    epubLookupPath = decodedPath.removePrefix(EpubHtmlRenderer.VIRTUAL_ENTRY_PREFIX)
    rawLookupPath = rawPath.removePrefix(EpubHtmlRenderer.VIRTUAL_ENTRY_PREFIX)
  } else {
    epubLookupPath = decodedPath
    rawLookupPath = rawPath
  }

  val bytes = readResource(epubLookupPath) ?: readResource(rawLookupPath)
  if (bytes == null) {
    return WebResourceResponse(
      "text/plain",
      "UTF-8",
      404,
      "Not Found",
      emptyMap(),
      ByteArrayInputStream(ByteArray(0)),
    )
  }
  val mimeType = EpubParser.sniffImageMimeType(bytes, epubLookupPath)
  val isTextual =
    mimeType.startsWith("text/") ||
      mimeType == "application/xhtml+xml" ||
      mimeType == "application/javascript" ||
      mimeType == "image/svg+xml"
  return WebResourceResponse(
    mimeType,
    if (isTextual) "UTF-8" else null,
    200,
    "OK",
    corsHeaders,
    ByteArrayInputStream(bytes),
  )
}
