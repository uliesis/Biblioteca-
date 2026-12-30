package com.example.ui.reader

import android.annotation.SuppressLint
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.epub.EpubParser
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTheme
import com.example.ui.components.BlockingLoadingOverlay
import com.example.ui.components.EmptyStateView
import com.example.ui.components.findActivity
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubReaderScreen(
  viewModel: EpubReaderViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current

  var showTocSheet by remember { mutableStateOf(false) }
  var showSettingsSheet by remember { mutableStateOf(false) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var lastRenderedGen by remember { mutableIntStateOf(-1) }

  val chapterDoneMsg = stringResource(R.string.msg_chapter_done)
  val settingsSavedMsg = stringResource(R.string.msg_settings_saved)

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

  Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
      containerColor = readerBg,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        TopAppBar(
          title = {
            Column {
              Text(
                text = state.book?.title ?: stringResource(R.string.reader_title),
                style = MaterialTheme.typography.titleMedium,
                color = readerFg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (state.currentChapterTitle.isNotBlank()) {
                Text(
                  text = state.currentChapterTitle,
                  style = MaterialTheme.typography.labelSmall,
                  color = readerFg.copy(alpha = 0.72f),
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
                tint = readerFg,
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
                    else readerFg,
                )
              }
            }
            IconButton(
              onClick = { showTocSheet = true },
              modifier = Modifier.testTag("reader_toc_button"),
            ) {
              Icon(
                Icons.AutoMirrored.Filled.FormatListBulleted,
                contentDescription = stringResource(R.string.reader_toc),
                tint = readerFg,
              )
            }
            IconButton(
              onClick = { showSettingsSheet = true },
              modifier = Modifier.testTag("reader_settings_button"),
            ) {
              Icon(
                Icons.Outlined.TextFields,
                contentDescription = stringResource(R.string.reader_settings),
                tint = readerFg,
              )
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(containerColor = readerBg),
        )
      },
      bottomBar = {
        if (state.error == ReaderError.None && state.spineItems.isNotEmpty()) {
          Surface(
            color = readerBg,
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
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
                  onClick = {
                    if (state.settings.navigationMode == ReaderNavigationMode.PAGED &&
                      state.currentPageIndex > 0
                    ) {
                      webViewRef?.evaluateJavascript("window.biblitecaPrevPage()", null)
                    } else {
                      viewModel.goPreviousChapter()
                    }
                  },
                  enabled =
                    state.currentSpineIndex > 0 ||
                      (state.settings.navigationMode == ReaderNavigationMode.PAGED &&
                        state.currentPageIndex > 0),
                  modifier = Modifier.testTag("reader_prev_button"),
                ) {
                  Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.reader_prev),
                    tint = readerFg,
                  )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text(
                    text =
                      "${stringResource(R.string.reader_chapter_progress, state.currentSpineIndex + 1, state.spineItems.size)} · ${state.displayProgressPercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = readerFg,
                  )
                  AnimatedVisibility(
                    visible = state.settings.navigationMode == ReaderNavigationMode.PAGED
                  ) {
                    Text(
                      text =
                        stringResource(
                          R.string.reader_page_counter,
                          state.currentPageIndex + 1,
                          state.totalPagesInChapter,
                        ),
                      style = MaterialTheme.typography.labelSmall,
                      color = readerFg.copy(alpha = 0.72f),
                    )
                  }
                }

                IconButton(
                  onClick = {
                    if (state.settings.navigationMode == ReaderNavigationMode.PAGED &&
                      state.currentPageIndex + 1 < state.totalPagesInChapter
                    ) {
                      webViewRef?.evaluateJavascript("window.biblitecaNextPage()", null)
                    } else {
                      viewModel.goNextChapter()
                    }
                  },
                  enabled =
                    state.currentSpineIndex < state.spineItems.lastIndex ||
                      (state.settings.navigationMode == ReaderNavigationMode.PAGED &&
                        state.currentPageIndex + 1 < state.totalPagesInChapter),
                  modifier = Modifier.testTag("reader_next_button"),
                ) {
                  Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.reader_next),
                    tint = readerFg,
                  )
                }
              }
            }
          }
        }
      },
    ) { innerPadding ->
      Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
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
                modifier = Modifier.fillMaxSize(),
              )
            }
          }
        }
      }
    }

    BlockingLoadingOverlay(
      visible = state.isLoading,
      message = stringResource(R.string.loading_epub),
    )
  }

  if (showTocSheet) {
    ModalBottomSheet(onDismissRequest = { showTocSheet = false }) {
      Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text(
          text = stringResource(R.string.reader_toc),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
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
                      showTocSheet = false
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
                      showTocSheet = false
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
  modifier: Modifier = Modifier,
) {
  AndroidView(
    modifier = modifier.testTag("epub_webview"),
    factory = { ctx ->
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
              post { onPositionChanged(scrollY, pageIndex, totalPages) }
            }

            @JavascriptInterface
            fun onChapterEndReached() {
              post { onChapterEnd() }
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
              if (uri.host != EpubHtmlRenderer.VIRTUAL_HOST) {
                return WebResourceResponse("text/plain", "UTF-8", 404, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
              }
              val path = uri.path.orEmpty().removePrefix("/")
              val bytes = onInterceptResource(path) ?: return null
              return WebResourceResponse(
                EpubParser.guessMimeType(path),
                "UTF-8",
                ByteArrayInputStream(bytes),
              )
            }

            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val uri = request?.url ?: return false
              if (uri.host == EpubHtmlRenderer.VIRTUAL_HOST) {
                val relative = uri.path.orEmpty().removePrefix("/") +
                  (uri.fragment?.let { "#$it" }.orEmpty())
                return onInterceptLink(relative)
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
