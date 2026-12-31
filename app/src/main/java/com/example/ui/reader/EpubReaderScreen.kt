package com.example.ui.reader

import android.annotation.SuppressLint
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.data.epub.EpubParser
import com.example.domain.model.BookmarkSide
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTheme
import com.example.ui.components.BlockingLoadingOverlay
import com.example.ui.components.EInkCleanseFlashOverlay
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ReaderFontFamilySelector
import com.example.ui.components.findActivity
import com.example.ui.components.readBundledReaderFontBytes
import com.example.ui.theme.LocalEInkMode
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val BookmarkRibbonRed = Color(0xFFE12226)
private val BookmarkRibbonDarkRed = Color(0xFFB31418)
private val BookmarkRibbonBrightRed = Color(0xFFEF3539)

@OptIn(ExperimentalMaterial3Api::class)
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
  var showNavigationSheet by remember { mutableStateOf(false) }
  var navigationSheetTab by remember { mutableIntStateOf(0) } // 0 = TOC, 1 = Bookmarks
  var showSettingsSheet by remember { mutableStateOf(false) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var lastRenderedGen by remember { mutableIntStateOf(-1) }
  var eInkFlashTrigger by remember { mutableIntStateOf(0) }
  var lastObservedSpine by remember { mutableIntStateOf(-1) }

  LaunchedEffect(eInkMode) {
    viewModel.setEInkMode(eInkMode)
  }

  LaunchedEffect(state.currentSpineIndex, state.currentHtml.isNotEmpty()) {
    if (state.currentHtml.isNotEmpty()) {
      if (lastObservedSpine == -1) {
        lastObservedSpine = state.currentSpineIndex
      } else if (state.currentSpineIndex != lastObservedSpine) {
        lastObservedSpine = state.currentSpineIndex
        if (eInkMode) {
          eInkFlashTrigger++
        }
      }
    }
  }

  val chapterDoneMsg = stringResource(R.string.msg_chapter_done)
  val settingsSavedMsg = stringResource(R.string.msg_settings_saved)
  val bookmarkAddedMsg = stringResource(R.string.reader_bookmark_added)
  val bookmarkRemovedMsg = stringResource(R.string.reader_bookmark_removed)

  val showChrome = chromeVisible || state.error != ReaderError.None
  val showSystemBars = showChrome || showNavigationSheet || showSettingsSheet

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

  DisposableEffect(Unit) {
    onDispose {
      val window = context.findActivity()?.window ?: return@onDispose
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

  // Book page background/foreground stay untouched even in E-Ink mode
  val readerBg =
    when (state.settings.theme) {
      ReaderTheme.LIGHT -> Color(0xFFFAF7F2)
      ReaderTheme.SEPIA -> Color(0xFFF3E8D2)
      ReaderTheme.DARK -> Color(0xFF151412)
    }
  val readerFg =
    when (state.settings.theme) {
      ReaderTheme.LIGHT -> Color(0xFF1E1D1A)
      ReaderTheme.SEPIA -> Color(0xFF3A2C1D)
      ReaderTheme.DARK -> Color(0xFFE6E0D6)
    }
  val chromeBg = if (eInkMode) MaterialTheme.colorScheme.surface else readerBg
  val chromeFg = if (eInkMode) MaterialTheme.colorScheme.onSurface else readerFg

  val pageStep = if (state.isTwoPageSpreadActive) 2 else 1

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
        if (result != "true") {
          viewModel.goNextChapter()
        }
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
        if (result != "true") {
          viewModel.goPreviousChapter()
        }
      }
    } else {
      viewModel.goPreviousChapter()
    }
  }

  val latestNavigateForward by rememberUpdatedState(navigateForward)
  val latestNavigateBackward by rememberUpdatedState(navigateBackward)
  val latestCanUseVolumeKeys by
    rememberUpdatedState(
      state.error == ReaderError.None && !showNavigationSheet && !showSettingsSheet && !state.isLoading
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
              latestNavigateForward()
            }
            true
          }
          KeyEvent.KEYCODE_VOLUME_UP -> {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
              chromeVisible = false
              latestNavigateBackward()
            }
            true
          }
          else -> false
        }
      }
    }
    onDispose {
      activity?.readerKeyEventHandler = null
    }
  }

  Box(modifier = modifier.fillMaxSize().background(readerBg)) {
    // Full-screen reading canvas (never resized when toggling chrome to prevent re-pagination jumps)
    BoxWithConstraints(modifier = Modifier.fillMaxSize().displayCutoutPadding()) {
      val isLandscape = maxWidth > maxHeight
      val pageAreaHeight = maxHeight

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
              baseUrl = EpubHtmlRenderer.buildBaseUrl(state.currentHref),
              generation = state.renderGeneration,
              lastRenderedGen = lastRenderedGen,
              onRenderedGen = { lastRenderedGen = it },
              onWebViewReady = { webViewRef = it },
              onInterceptResource = { path -> viewModel.readResourceBytes(path) },
              onInterceptLink = { href -> viewModel.navigateByHref(href) },
              onPositionChanged = { y, p, total -> viewModel.onPositionChanged(y, p, total) },
              onChapterEnd = {
                viewModel.onChapterEndReached { title ->
                  scope.launch {
                    snackbarHostState.showSnackbar("$chapterDoneMsg: $title")
                  }
                }
              },
              onChapterBoundarySwipe = { dir ->
                if (dir > 0) viewModel.goNextChapter() else viewModel.goPreviousChapter()
              },
              onTapZone = { zone ->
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
              },
              onEInkRefresh = {
                if (eInkMode) {
                  eInkFlashTrigger++
                }
              },
              modifier = Modifier.fillMaxSize(),
            )

            // Bookmark ribbons & corner touch zones overlaid ONLY on the reading page area
            if (state.isTwoPageSpreadActive) {
              val leftDesc = stringResource(R.string.cd_bookmark_corner_left)
              val rightDesc = stringResource(R.string.cd_bookmark_corner_right)

              // Full-height red ribbon on left side of central spine
              AnimatedBookmarkRibbon(
                visible = state.isLeftBookmarkActive,
                ribbonWidth = 20.dp,
                ribbonHeight = (pageAreaHeight * 0.96f).coerceAtLeast(120.dp),
                modifier =
                  Modifier.align(Alignment.TopCenter)
                    .offset(x = (-12).dp)
                    .testTag("reader_ribbon_left"),
              )

              // Full-height red ribbon on right side of central spine
              AnimatedBookmarkRibbon(
                visible = state.isRightBookmarkActive,
                ribbonWidth = 20.dp,
                ribbonHeight = (pageAreaHeight * 0.96f).coerceAtLeast(120.dp),
                modifier =
                  Modifier.align(Alignment.TopCenter)
                    .offset(x = 12.dp)
                    .testTag("reader_ribbon_right"),
              )

              // Top-left corner tap zone for left page
              Box(
                modifier =
                  Modifier.align(Alignment.TopStart)
                    .size(64.dp)
                    .semantics { contentDescription = leftDesc }
                    .clickable(
                      interactionSource = remember { MutableInteractionSource() },
                      indication = null,
                      role = Role.Button,
                    ) {
                      viewModel.toggleBookmark(BookmarkSide.LEFT) { added ->
                        scope.launch {
                          snackbarHostState.showSnackbar(
                            if (added) bookmarkAddedMsg else bookmarkRemovedMsg
                          )
                        }
                      }
                    }
                    .testTag("reader_bookmark_corner_left"),
              )

              // Top-right corner tap zone for right page
              if (state.hasRightSpreadPage) {
                Box(
                  modifier =
                    Modifier.align(Alignment.TopEnd)
                      .size(64.dp)
                      .semantics { contentDescription = rightDesc }
                      .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                      ) {
                        viewModel.toggleBookmark(BookmarkSide.RIGHT) { added ->
                          scope.launch {
                            snackbarHostState.showSnackbar(
                              if (added) bookmarkAddedMsg else bookmarkRemovedMsg
                            )
                          }
                        }
                      }
                      .testTag("reader_bookmark_corner_right"),
                )
              }
            } else {
              val singleDesc = stringResource(R.string.cd_bookmark_corner)

              // Small animated red ribbon in top-right corner (portrait / single-page)
              AnimatedBookmarkRibbon(
                visible = state.isSingleBookmarkActive,
                ribbonWidth = 22.dp,
                ribbonHeight = 46.dp,
                modifier =
                  Modifier.align(Alignment.TopEnd)
                    .padding(end = 18.dp)
                    .testTag("reader_ribbon_single"),
              )

              // Top-right corner ONLY touch zone
              Box(
                modifier =
                  Modifier.align(Alignment.TopEnd)
                    .size(60.dp)
                    .semantics { contentDescription = singleDesc }
                    .clickable(
                      interactionSource = remember { MutableInteractionSource() },
                      indication = null,
                      role = Role.Button,
                    ) {
                      viewModel.toggleBookmark(BookmarkSide.SINGLE) { added ->
                        scope.launch {
                          snackbarHostState.showSnackbar(
                            if (added) bookmarkAddedMsg else bookmarkRemovedMsg
                          )
                        }
                      }
                    }
                    .testTag("reader_bookmark_corner_single"),
              )
            }
          }
        }
      }
    }

    // Overlaid Top Reader Bar (starts hidden, toggles on center tap)
    val topBarContent: @Composable () -> Unit = {
      Surface(
        color = chromeBg,
        tonalElevation = if (eInkMode) 0.dp else 3.dp,
        shadowElevation = if (eInkMode) 0.dp else 4.dp,
        modifier = Modifier.fillMaxWidth().testTag("reader_top_bar"),
      ) {
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
          TopAppBar(
            title = {
              Column {
                Text(
                  text = state.book?.title ?: stringResource(R.string.reader_title),
                  style = MaterialTheme.typography.titleMedium,
                  color = chromeFg,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (state.currentChapterTitle.isNotBlank()) {
                  Text(
                    text = state.currentChapterTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = chromeFg.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            },
            navigationIcon = {
              IconButton(onClick = onBack, modifier = Modifier.testTag("reader_back_button")) {
                Icon(
                  Icons.AutoMirrored.Filled.ArrowBack,
                  contentDescription = stringResource(R.string.action_back),
                  tint = chromeFg,
                )
              }
            },
            actions = {
              if (state.bookChapters.any { it.epubSpineIndex == state.currentSpineIndex }) {
                IconButton(
                  onClick = { viewModel.toggleCurrentChapterDone() },
                  modifier = Modifier.testTag("reader_toggle_done_button"),
                ) {
                  Icon(
                    imageVector =
                      if (state.isCurrentLinkedChapterDone) Icons.Filled.CheckCircle
                      else Icons.Outlined.CheckCircle,
                    contentDescription = stringResource(R.string.reader_mark_chapter_done),
                    tint =
                      if (state.isCurrentLinkedChapterDone) MaterialTheme.colorScheme.primary
                      else chromeFg,
                  )
                }
              }
              IconButton(
                onClick = {
                  navigationSheetTab = 1
                  showNavigationSheet = true
                },
                modifier = Modifier.testTag("reader_bookmarks_button"),
              ) {
                Icon(
                  imageVector =
                    if (state.bookmarks.isNotEmpty()) Icons.Filled.Bookmarks
                    else Icons.Outlined.Bookmarks,
                  contentDescription = stringResource(R.string.reader_bookmarks),
                  tint =
                    if (state.bookmarks.isNotEmpty()) {
                      if (eInkMode) chromeFg else BookmarkRibbonRed
                    } else {
                      chromeFg
                    },
                )
              }
              IconButton(
                onClick = {
                  navigationSheetTab = 0
                  showNavigationSheet = true
                },
                modifier = Modifier.testTag("reader_toc_button"),
              ) {
                Icon(
                  Icons.AutoMirrored.Filled.FormatListBulleted,
                  contentDescription = stringResource(R.string.reader_toc),
                  tint = chromeFg,
                )
              }
              IconButton(
                onClick = { showSettingsSheet = true },
                modifier = Modifier.testTag("reader_settings_button"),
              ) {
                Icon(
                  Icons.Outlined.TextFields,
                  contentDescription = stringResource(R.string.reader_settings),
                  tint = chromeFg,
                )
              }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = chromeBg),
          )
          HorizontalDivider(
            thickness = 1.dp,
            color =
              if (eInkMode) MaterialTheme.colorScheme.outline
              else chromeFg.copy(alpha = 0.12f),
          )
        }
      }
    }

    if (eInkMode) {
      if (showChrome) {
        Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
          topBarContent()
        }
      }
    } else {
      AnimatedVisibility(
        visible = showChrome,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
      ) {
        topBarContent()
      }
    }

    // Overlaid Bottom Reader Progress Bar
    val showBottomBar = showChrome && state.error == ReaderError.None && state.spineItems.isNotEmpty()
    val bottomBarContent: @Composable () -> Unit = {
      Surface(
        color = chromeBg,
        tonalElevation = if (eInkMode) 0.dp else 3.dp,
        shadowElevation = if (eInkMode) 0.dp else 6.dp,
        border = if (eInkMode) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        modifier = Modifier.fillMaxWidth().testTag("reader_bottom_bar"),
      ) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
          LinearProgressIndicator(
            progress = { (state.displayProgressPercent / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(5.dp),
          )
          Spacer(Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            IconButton(
              onClick = { navigateBackward() },
              enabled =
                state.currentSpineIndex > 0 ||
                  (state.settings.navigationMode == ReaderNavigationMode.PAGED &&
                    state.currentPageIndex > 0),
              modifier = Modifier.testTag("reader_prev_button"),
            ) {
              Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.reader_prev),
                tint = chromeFg,
              )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text =
                  "${stringResource(R.string.reader_chapter_progress, state.currentSpineIndex + 1, state.spineItems.size)} · ${state.displayProgressPercent}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = chromeFg,
              )
              val pageCounterContent: @Composable () -> Unit = {
                val pageLabel =
                  if (state.hasRightSpreadPage) {
                    stringResource(
                      R.string.reader_spread_counter,
                      state.currentPageIndex + 1,
                      state.currentPageIndex + 2,
                      state.totalPagesInChapter,
                    )
                  } else {
                    stringResource(
                      R.string.reader_page_counter,
                      state.currentPageIndex + 1,
                      state.totalPagesInChapter,
                    )
                  }
                Text(
                  text = pageLabel,
                  style = MaterialTheme.typography.labelSmall,
                  color = chromeFg.copy(alpha = 0.72f),
                )
              }
              if (eInkMode) {
                if (state.settings.navigationMode == ReaderNavigationMode.PAGED) {
                  pageCounterContent()
                }
              } else {
                AnimatedVisibility(
                  visible = state.settings.navigationMode == ReaderNavigationMode.PAGED
                ) {
                  pageCounterContent()
                }
              }
            }

            IconButton(
              onClick = { navigateForward() },
              enabled =
                state.currentSpineIndex < state.spineItems.lastIndex ||
                  (state.settings.navigationMode == ReaderNavigationMode.PAGED &&
                    state.currentPageIndex + pageStep < state.totalPagesInChapter),
              modifier = Modifier.testTag("reader_next_button"),
            ) {
              Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(R.string.reader_next),
                tint = chromeFg,
              )
            }
          }
        }
      }
    }

    if (eInkMode) {
      if (showBottomBar) {
        Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
          bottomBarContent()
        }
      }
    } else {
      AnimatedVisibility(
        visible = showBottomBar,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
      ) {
        bottomBarContent()
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(bottom = if (showBottomBar) 88.dp else 12.dp),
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

  if (showNavigationSheet) {
    ModalBottomSheet(onDismissRequest = { showNavigationSheet = false }) {
      Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        PrimaryTabRow(selectedTabIndex = navigationSheetTab) {
          Tab(
            selected = navigationSheetTab == 0,
            onClick = { navigationSheetTab = 0 },
            text = { Text(stringResource(R.string.reader_toc)) },
            modifier = Modifier.testTag("reader_sheet_tab_toc"),
          )
          Tab(
            selected = navigationSheetTab == 1,
            onClick = { navigationSheetTab = 1 },
            text = {
              val countSuffix = if (state.bookmarks.isNotEmpty()) " (${state.bookmarks.size})" else ""
              Text("${stringResource(R.string.reader_bookmarks)}$countSuffix")
            },
            modifier = Modifier.testTag("reader_sheet_tab_bookmarks"),
          )
        }

        if (navigationSheetTab == 0) {
          LazyColumn(modifier = Modifier.fillMaxWidth()) {
            if (state.tocEntries.isNotEmpty()) {
              items(state.tocEntries, key = { "${it.order}_${it.href}_${it.anchor}" }) { entry ->
                val isCurrent = entry.spineIndex == state.currentSpineIndex
                val isDone =
                  state.bookChapters.any { it.epubSpineIndex == entry.spineIndex && it.isDone }
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clickable {
                        showNavigationSheet = false
                        viewModel.navigateToSpine(entry.spineIndex, entry.anchor)
                      }
                      .padding(horizontal = 20.dp, vertical = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color =
                      if (isCurrent) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  if (isDone) {
                    Icon(
                      Icons.Filled.CheckCircle,
                      contentDescription = stringResource(R.string.reader_chapter_completed),
                      tint = MaterialTheme.colorScheme.tertiary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            } else {
              items(state.spineItems, key = { it.spineIndex }) { spine ->
                val isCurrent = spine.spineIndex == state.currentSpineIndex
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clickable {
                        showNavigationSheet = false
                        viewModel.navigateToSpine(spine.spineIndex)
                      }
                      .padding(horizontal = 20.dp, vertical = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = spine.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color =
                      if (isCurrent) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurface,
                  )
                }
              }
            }
          }
        } else {
          if (state.bookmarks.isEmpty()) {
            Box(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = stringResource(R.string.reader_bookmarks_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } else {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
              items(state.bookmarks, key = { it.id }) { bookmark ->
                BookmarkListRow(
                  bookmark = bookmark,
                  isPagedMode = state.settings.navigationMode == ReaderNavigationMode.PAGED,
                  onClick = {
                    showNavigationSheet = false
                    viewModel.jumpToBookmark(bookmark) { pageIdx, scrollY ->
                      if (state.settings.navigationMode == ReaderNavigationMode.PAGED) {
                        webViewRef?.evaluateJavascript("window.biblitecaGoToPage($pageIdx)", null)
                      } else {
                        webViewRef?.evaluateJavascript("window.biblitecaScrollToY($scrollY)", null)
                      }
                    }
                  },
                  onDelete = { viewModel.deleteBookmark(bookmark.id) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
              }
            }
          }
        }
      }
    }
  }

  if (showSettingsSheet) {
    ReaderSettingsSheet(
      current = state.settings,
      onDismiss = { showSettingsSheet = false },
      onPreviewChange = { viewModel.updateSettingsPreview(it) },
      onSaveBook = { s ->
        viewModel.saveSettingsForBook(s) {
          showSettingsSheet = false
          scope.launch { snackbarHostState.showSnackbar(settingsSavedMsg) }
        }
      },
      onSaveGlobal = { s ->
        viewModel.saveSettingsGlobally(s) {
          showSettingsSheet = false
          scope.launch { snackbarHostState.showSnackbar(settingsSavedMsg) }
        }
      },
    )
  }
}

/**
 * Animated red cloth-style bookmark ribbon with a crisp V swallowtail tip that unfurls smoothly
 * from the top edge with a spring bounce and retracts when dismissed.
 */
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
          animationSpec =
            spring(
              dampingRatio = 0.62f,
              stiffness = Spring.StiffnessMediumLow,
            ),
          label = "bookmark_ribbon_progress",
        )
      animated
    }

  if (progress <= 0.01f) return

  Canvas(
    modifier = modifier.width(ribbonWidth).height(ribbonHeight),
  ) {
    val w = size.width
    val h = (size.height * progress).coerceAtLeast(1f)
    val notch = (w * 0.46f).coerceAtMost(h * 0.38f)

    if (!eInkMode) {
      // Soft cast shadow behind ribbon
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

    // Main red ribbon silhouette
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

    // Subtle fabric edge highlights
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

@Composable
private fun BookmarkListRow(
  bookmark: ReaderBookmark,
  isPagedMode: Boolean,
  onClick: () -> Unit,
  onDelete: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)
        .testTag("bookmark_item_${bookmark.id}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(
      imageVector = Icons.Filled.Bookmark,
      contentDescription = null,
      tint = BookmarkRibbonRed,
      modifier = Modifier.size(22.dp),
    )
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text =
          bookmark.chapterTitle.ifBlank {
            stringResource(R.string.reader_chapter_progress, bookmark.spineIndex + 1, bookmark.spineIndex + 1)
          },
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      val locationText =
        if (isPagedMode || bookmark.pageIndex > 0) {
          val pagePart = stringResource(R.string.reader_bookmark_page_label, bookmark.pageIndex + 1)
          val sidePart =
            when (bookmark.side) {
              BookmarkSide.LEFT -> " · ${stringResource(R.string.reader_bookmark_side_left)}"
              BookmarkSide.RIGHT -> " · ${stringResource(R.string.reader_bookmark_side_right)}"
              BookmarkSide.SINGLE -> ""
            }
          "$pagePart$sidePart"
        } else {
          stringResource(R.string.reader_bookmark_scroll_label)
        }
      Text(
        text = locationText,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    IconButton(
      onClick = onDelete,
      modifier = Modifier.testTag("bookmark_delete_${bookmark.id}"),
    ) {
      Icon(
        imageVector = Icons.Outlined.Delete,
        contentDescription = stringResource(R.string.action_delete),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EpubWebView(
  html: String,
  baseUrl: String,
  generation: Int,
  lastRenderedGen: Int,
  onRenderedGen: (Int) -> Unit,
  onWebViewReady: (WebView) -> Unit,
  onInterceptResource: (String) -> ByteArray?,
  onInterceptLink: (String) -> Boolean,
  onPositionChanged: (Int, Int, Int) -> Unit,
  onChapterEnd: () -> Unit,
  onChapterBoundarySwipe: (Int) -> Unit,
  onTapZone: (String) -> Unit,
  onEInkRefresh: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestInterceptResource by rememberUpdatedState(onInterceptResource)
  val latestInterceptLink by rememberUpdatedState(onInterceptLink)
  val latestPositionChanged by rememberUpdatedState(onPositionChanged)
  val latestChapterEnd by rememberUpdatedState(onChapterEnd)
  val latestChapterBoundarySwipe by rememberUpdatedState(onChapterBoundarySwipe)
  val latestTapZone by rememberUpdatedState(onTapZone)
  val latestEInkRefresh by rememberUpdatedState(onEInkRefresh)

  AndroidView(
    modifier = modifier.testTag("epub_webview"),
    factory = { ctx ->
      val appCtx = ctx.applicationContext
      WebView(ctx).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.defaultTextEncodingName = "UTF-8"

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
            fun onReaderTapZone(zone: String) {
              post { latestTapZone(zone) }
            }

            @JavascriptInterface
            fun onEInkRefresh() {
              post { latestEInkRefresh() }
            }
          },
          "BiblitecaBridge",
        )

        webViewClient =
          object : WebViewClient() {
            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?,
            ): WebResourceResponse? {
              val uri = request?.url ?: return null
              return resolveEpubWebResource(
                scheme = uri.scheme,
                host = uri.host,
                encodedPath = uri.encodedPath ?: uri.path,
                readResource = { path -> latestInterceptResource(path) },
                readFont = { fontName -> readBundledReaderFontBytes(appCtx, fontName) },
              )
            }

            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val uri = request?.url ?: return false
              if (uri.host == EpubHtmlRenderer.VIRTUAL_HOST) {
                val rawPath = uri.path.orEmpty().removePrefix("/")
                val decodedPath =
                  runCatching { URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name()) }
                    .getOrDefault(rawPath)
                val relative = decodedPath + (uri.fragment?.let { "#$it" }.orEmpty())
                return latestInterceptLink(relative)
              }
              return true
            }
          }

        onWebViewReady(this)
      }
    },
    update = { webView ->
      if (generation != lastRenderedGen) {
        onRenderedGen(generation)
        webView.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
      }
    },
  )
}

/**
 * Resolves WebView requests for the offline EPUB reader:
 * - Allows `data:`, `about:`, and `blob:` URIs (required by Chromium WebView's
 *   `loadDataWithBaseURL` HTML document load and inline base64 EPUB assets).
 * - Serves bundled reader `.ttf` fonts from [EpubHtmlRenderer.VIRTUAL_FONT_PREFIX].
 * - Serves EPUB-internal resources from the virtual host [EpubHtmlRenderer.VIRTUAL_HOST].
 * - Blocks all external network/file requests with HTTP 404.
 */
internal fun resolveEpubWebResource(
  scheme: String?,
  host: String?,
  encodedPath: String?,
  readResource: (String) -> ByteArray?,
  readFont: (String) -> ByteArray? = { null },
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
    runCatching { URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name()) }.getOrDefault(rawPath)
  if (decodedPath.startsWith(EpubHtmlRenderer.VIRTUAL_FONT_PREFIX)) {
    val fontFileName = decodedPath.removePrefix(EpubHtmlRenderer.VIRTUAL_FONT_PREFIX)
    val fontBytes = readFont(fontFileName)
    return if (fontBytes != null) {
      WebResourceResponse(
        "font/ttf",
        "UTF-8",
        200,
        "OK",
        mapOf("Access-Control-Allow-Origin" to "*"),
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
  val bytes = readResource(decodedPath) ?: readResource(rawPath)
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
  return WebResourceResponse(
    EpubParser.guessMimeType(decodedPath),
    "UTF-8",
    200,
    "OK",
    emptyMap(),
    ByteArrayInputStream(bytes),
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsSheet(
  current: ReaderSettings,
  onDismiss: () -> Unit,
  onPreviewChange: (ReaderSettings) -> Unit,
  onSaveBook: (ReaderSettings) -> Unit,
  onSaveGlobal: (ReaderSettings) -> Unit,
) {
  var draft by remember(current) { mutableStateOf(current) }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(stringResource(R.string.reader_settings), style = MaterialTheme.typography.headlineSmall)

      Text(stringResource(R.string.reader_font_family), style = MaterialTheme.typography.labelLarge)
      ReaderFontFamilySelector(
        selected = draft.fontFamily,
        onSelect = { family ->
          draft = draft.copy(fontFamily = family)
          onPreviewChange(draft)
        },
        tagPrefix = "reader",
      )

      Text(
        text = "${stringResource(R.string.reader_font_size)}: ${draft.fontSizeSp.roundToInt()} sp",
        style = MaterialTheme.typography.labelLarge,
      )
      Slider(
        value = draft.fontSizeSp,
        onValueChange = {
          draft = draft.copy(fontSizeSp = it)
          onPreviewChange(draft)
        },
        valueRange = 12f..32f,
      )

      Text(
        text = "${stringResource(R.string.reader_line_height)}: ${"%.2f".format(draft.lineHeight)}",
        style = MaterialTheme.typography.labelLarge,
      )
      Slider(
        value = draft.lineHeight,
        onValueChange = {
          draft = draft.copy(lineHeight = it)
          onPreviewChange(draft)
        },
        valueRange = 1.2f..2.4f,
      )

      Text(
        text = "${stringResource(R.string.reader_margins)}: ${draft.horizontalMarginDp} dp",
        style = MaterialTheme.typography.labelLarge,
      )
      Slider(
        value = draft.horizontalMarginDp.toFloat(),
        onValueChange = {
          draft = draft.copy(horizontalMarginDp = it.roundToInt())
          onPreviewChange(draft)
        },
        valueRange = 8f..48f,
      )

      Text(stringResource(R.string.reader_theme), style = MaterialTheme.typography.labelLarge)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderTheme.entries.forEach { t ->
          FilterChip(
            selected = draft.theme == t,
            onClick = {
              draft = draft.copy(theme = t)
              onPreviewChange(draft)
            },
            label = {
              Text(
                when (t) {
                  ReaderTheme.LIGHT -> stringResource(R.string.reader_theme_light)
                  ReaderTheme.SEPIA -> stringResource(R.string.reader_theme_sepia)
                  ReaderTheme.DARK -> stringResource(R.string.reader_theme_dark)
                }
              )
            },
            shape = RoundedCornerShape(50),
          )
        }
      }

      Text(stringResource(R.string.reader_mode), style = MaterialTheme.typography.labelLarge)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderNavigationMode.entries.forEach { m ->
          FilterChip(
            selected = draft.navigationMode == m,
            onClick = {
              draft = draft.copy(navigationMode = m)
              onPreviewChange(draft)
            },
            label = {
              Text(
                when (m) {
                  ReaderNavigationMode.SCROLL -> stringResource(R.string.reader_mode_scroll)
                  ReaderNavigationMode.PAGED -> stringResource(R.string.reader_mode_paged)
                }
              )
            },
            shape = RoundedCornerShape(50),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = stringResource(R.string.reader_two_page_landscape),
            style = MaterialTheme.typography.bodyMedium,
          )
          Text(
            text = stringResource(R.string.reader_two_page_landscape_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = draft.twoPageLandscape,
          onCheckedChange = {
            draft = draft.copy(twoPageLandscape = it)
            onPreviewChange(draft)
          },
          modifier = Modifier.testTag("reader_two_page_switch"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(stringResource(R.string.reader_keep_screen_on), style = MaterialTheme.typography.bodyMedium)
        Switch(
          checked = draft.keepScreenOn,
          onCheckedChange = {
            draft = draft.copy(keepScreenOn = it)
            onPreviewChange(draft)
          },
        )
      }

      Button(
        onClick = { onSaveBook(draft) },
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().testTag("reader_save_book_settings"),
      ) {
        Text(stringResource(R.string.reader_scope_book))
      }
      OutlinedButton(
        onClick = { onSaveGlobal(draft) },
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().testTag("reader_save_global_settings"),
      ) {
        Text(stringResource(R.string.reader_scope_global))
      }
      Spacer(Modifier.height(16.dp))
    }
  }
}
