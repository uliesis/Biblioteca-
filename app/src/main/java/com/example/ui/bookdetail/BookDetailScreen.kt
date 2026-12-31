package com.example.ui.bookdetail

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.Book
import com.example.data.local.BookFormat
import com.example.data.local.BookOwnership
import com.example.data.local.ReadingStatus
import com.example.domain.usecase.BookValidationResult
import com.example.ui.components.BlockingLoadingOverlay
import com.example.ui.components.BookCoverImage
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.StarRatingInput
import com.example.ui.components.localizedLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.launch

private enum class BookDetailTab {
  CHAPTERS,
  DETAILS,
  HIGHLIGHTS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
  viewModel: BookDetailViewModel,
  onBack: () -> Unit,
  onOpenEpub: (bookId: Long, spineIndex: Int?, anchor: String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current

  var showDeleteBookDialog by remember { mutableStateOf(false) }
  var showRemoveEpubDialog by remember { mutableStateOf(false) }

  val msgSaved = stringResource(R.string.msg_book_saved)
  val msgDeleted = stringResource(R.string.msg_book_deleted)
  val msgCoverFound = stringResource(R.string.msg_cover_found)
  val msgCoverNotFound = stringResource(R.string.msg_cover_not_found)
  val msgEpubLinked = stringResource(R.string.msg_epub_linked)
  val msgEpubRemoved = stringResource(R.string.msg_epub_removed)
  val msgEpubError = stringResource(R.string.msg_epub_error)
  val msgEpubDrm = stringResource(R.string.msg_epub_drm_error)
  val msgChAdded = stringResource(R.string.msg_chapter_added)
  val msgChRenamed = stringResource(R.string.msg_chapter_renamed)
  val msgChDeleted = stringResource(R.string.msg_chapter_deleted)
  val msgChDone = stringResource(R.string.msg_chapter_done)
  val msgChUndone = stringResource(R.string.msg_chapter_undone)
  val msgChFetchEmpty = stringResource(R.string.msg_chapters_fetch_empty)
  val msgHighlightSaved = stringResource(R.string.reader_note_saved)
  val msgHighlightDeleted = stringResource(R.string.reader_highlight_deleted)
  val msgCopied = stringResource(R.string.reader_copied)

  val epubPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        viewModel.linkEpubUri(
          uri = uri,
          onSuccess = { synced ->
            scope.launch {
              val message =
                if (synced > 0) context.getString(R.string.msg_epub_linked_chapters, synced)
                else msgEpubLinked
              snackbarHostState.showSnackbar(message)
            }
          },
          onError = { isDrm ->
            scope.launch { snackbarHostState.showSnackbar(if (isDrm) msgEpubDrm else msgEpubError) }
          },
        )
      }
    }

  val loadingText =
    when (state.loading) {
      LoadingKind.Saving -> stringResource(R.string.loading_saving)
      LoadingKind.SearchingCover -> stringResource(R.string.loading_open_library)
      LoadingKind.FetchingChapters -> stringResource(R.string.loading_chapters)
      LoadingKind.ProcessingEpub -> stringResource(R.string.loading_epub)
      LoadingKind.None -> ""
    }

  Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
      containerColor = MaterialTheme.colorScheme.background,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        TopAppBar(
          title = {
            Text(
              text =
                if (state.isNewBook) stringResource(R.string.book_new_title)
                else stringResource(R.string.book_detail_title),
              style = MaterialTheme.typography.headlineSmall,
            )
          },
          navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
              )
            }
          },
          actions = {
            if (!state.isNewBook) {
              IconButton(
                onClick = { showDeleteBookDialog = true },
                modifier = Modifier.testTag("detail_delete_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Delete,
                  contentDescription = stringResource(R.string.action_delete),
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            }
            IconButton(
              onClick = {
                viewModel.saveBook {
                  scope.launch { snackbarHostState.showSnackbar(msgSaved) }
                }
              },
              modifier = Modifier.testTag("detail_save_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Save,
                contentDescription = stringResource(R.string.action_save),
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = MaterialTheme.colorScheme.background,
            ),
        )
      },
    ) { innerPadding ->
      val chaptersFirst = !state.isNewBook && state.chapters.isNotEmpty()
      val tabs =
        remember(chaptersFirst) {
          if (chaptersFirst) {
            listOf(BookDetailTab.CHAPTERS, BookDetailTab.DETAILS, BookDetailTab.HIGHLIGHTS)
          } else {
            listOf(BookDetailTab.DETAILS, BookDetailTab.CHAPTERS, BookDetailTab.HIGHLIGHTS)
          }
        }
      val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabs.size })
      val openResumeEpub: () -> Unit = { onOpenEpub(state.form.id, null, null) }
      val chaptersLabel = stringResource(R.string.book_tab_chapters)
      val chaptersTabText =
        if (state.chapters.isNotEmpty()) "$chaptersLabel (${state.chapters.size})" else chaptersLabel
      val detailsTabText = stringResource(R.string.book_tab_details)
      val highlightsLabel = stringResource(R.string.book_tab_highlights)
      val highlightsTabText =
        if (state.highlights.isNotEmpty()) "$highlightsLabel (${state.highlights.size})"
        else highlightsLabel

      Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
          tabs.forEachIndexed { index, tab ->
            val (label, tag) =
              when (tab) {
                BookDetailTab.CHAPTERS -> chaptersTabText to "detail_tab_chapters"
                BookDetailTab.DETAILS -> detailsTabText to "detail_tab_info"
                BookDetailTab.HIGHLIGHTS -> highlightsTabText to "detail_tab_highlights"
              }
            Tab(
              selected = pagerState.currentPage == index,
              onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
              text = {
                Text(
                  text = label,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              modifier = Modifier.testTag(tag),
            )
          }
        }

        HorizontalPager(
          state = pagerState,
          modifier = Modifier.fillMaxWidth().weight(1f).testTag("detail_tab_pager"),
        ) { pageIndex ->
          when (tabs[pageIndex]) {
            BookDetailTab.DETAILS -> {
              BookDetailsFormTab(
                state = state,
                showResumeEpubButton = !chaptersFirst,
                onUpdateForm = viewModel::updateForm,
                onSearchCover = {
                  viewModel.searchCoverAuto { found ->
                    scope.launch {
                      snackbarHostState.showSnackbar(if (found) msgCoverFound else msgCoverNotFound)
                    }
                  }
                },
                onSave = {
                  viewModel.saveBook {
                    scope.launch { snackbarHostState.showSnackbar(msgSaved) }
                  }
                },
                onPickEpub = {
                  epubPickerLauncher.launch(arrayOf("application/epub+zip", "application/octet-stream"))
                },
                onRemoveEpub = { showRemoveEpubDialog = true },
                onOpenEpub = openResumeEpub,
              )
            }
            BookDetailTab.CHAPTERS -> {
              BookChaptersTab(
                state = state,
                showResumeEpubButton = chaptersFirst,
                onResumeEpub = openResumeEpub,
                onAddChapter = { title ->
                  viewModel.addChapter(title) {
                    scope.launch { snackbarHostState.showSnackbar(msgChAdded) }
                  }
                },
                onRenameChapter = { ch, newTitle ->
                  viewModel.renameChapter(ch, newTitle) {
                    scope.launch { snackbarHostState.showSnackbar(msgChRenamed) }
                  }
                },
                onToggleDone = { ch, done ->
                  viewModel.toggleChapterDone(ch, done) {
                    scope.launch {
                      snackbarHostState.showSnackbar(if (done) msgChDone else msgChUndone)
                    }
                  }
                },
                onDeleteChapter = { chapterId ->
                  viewModel.deleteChapter(chapterId) {
                    scope.launch { snackbarHostState.showSnackbar(msgChDeleted) }
                  }
                },
                onPasteChapters = { raw ->
                  viewModel.pasteChapters(raw) { count ->
                    scope.launch {
                      snackbarHostState.showSnackbar(
                        context.getString(R.string.msg_chapters_pasted, count)
                      )
                    }
                  }
                },
                onAutoFetchChapters = {
                  viewModel.autoFetchChapters { count ->
                    scope.launch {
                      val msg =
                        if (count > 0) context.getString(R.string.msg_chapters_fetched, count)
                        else msgChFetchEmpty
                      snackbarHostState.showSnackbar(msg)
                    }
                  }
                },
                onOpenChapterInReader = { chapter ->
                  onOpenEpub(state.form.id, chapter.epubSpineIndex, chapter.epubAnchor)
                },
              )
            }
            BookDetailTab.HIGHLIGHTS -> {
              BookHighlightsTab(
                state = state,
                onUpdateHighlight = { hl, newNote, newColor ->
                  viewModel.updateHighlight(hl, newNote, newColor) {
                    scope.launch { snackbarHostState.showSnackbar(msgHighlightSaved) }
                  }
                },
                onDeleteHighlight = { hlId ->
                  viewModel.deleteHighlight(hlId) {
                    scope.launch { snackbarHostState.showSnackbar(msgHighlightDeleted) }
                  }
                },
                onCopyQuote = {
                  scope.launch { snackbarHostState.showSnackbar(msgCopied) }
                },
                onOpenInReader = { spineIndex ->
                  onOpenEpub(state.form.id, spineIndex, null)
                },
              )
            }
          }
        }
      }
    }

    BlockingLoadingOverlay(
      visible = state.loading != LoadingKind.None,
      message = loadingText,
    )
  }

  if (showDeleteBookDialog) {
    ConfirmActionDialog(
      title = stringResource(R.string.book_delete_title),
      message = stringResource(R.string.book_delete_message, state.form.title),
      confirmLabel = stringResource(R.string.action_delete),
      onDismiss = { showDeleteBookDialog = false },
      onConfirm = {
        showDeleteBookDialog = false
        viewModel.deleteBook {
          scope.launch { snackbarHostState.showSnackbar(msgDeleted) }
          onBack()
        }
      },
    )
  }

  if (showRemoveEpubDialog) {
    ConfirmActionDialog(
      title = stringResource(R.string.book_epub_remove_title),
      message = stringResource(R.string.book_epub_remove_message),
      confirmLabel = stringResource(R.string.epub_remove),
      onDismiss = { showRemoveEpubDialog = false },
      onConfirm = {
        showRemoveEpubDialog = false
        viewModel.removeEpub {
          scope.launch { snackbarHostState.showSnackbar(msgEpubRemoved) }
        }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookDetailsFormTab(
  state: BookDetailUiState,
  showResumeEpubButton: Boolean,
  onUpdateForm: ((BookFormState) -> BookFormState) -> Unit,
  onSearchCover: () -> Unit,
  onSave: () -> Unit,
  onPickEpub: () -> Unit,
  onRemoveEpub: () -> Unit,
  onOpenEpub: () -> Unit,
) {
  val form = state.form
  val titleError = state.validationError == BookValidationResult.TitleRequired
  val pagesError = state.validationError == BookValidationResult.CurrentPageExceedsTotal
  val dateError = state.validationError == BookValidationResult.InvalidReadDate

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (state.prefilledFromOpenLibrary) {
      item {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = stringResource(R.string.ol_prefilled),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(12.dp),
          )
        }
      }
    }

    // Cover preview + URL field + auto cover search
    item {
      ElevatedCard(
        shape = RoundedCornerShape(22.dp),
        colors =
          CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          ),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          BookCoverImage(
            coverUrl = form.coverUrl,
            title = form.title.ifBlank { "Biblioteca" },
            modifier = Modifier.width(86.dp),
          )
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = form.coverUrl,
              onValueChange = { url -> onUpdateForm { it.copy(coverUrl = url) } },
              label = { Text(stringResource(R.string.field_cover_url)) },
              singleLine = true,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("book_cover_url_input"),
            )
            FilledTonalButton(
              onClick = onSearchCover,
              shape = RoundedCornerShape(50),
              modifier = Modifier.fillMaxWidth().testTag("book_search_cover_button"),
            ) {
              Icon(
                Icons.Filled.ImageSearch,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.field_search_cover), maxLines = 1)
            }
          }
        }
      }
    }

    // EPUB section
    item {
      ElevatedCard(
        shape = RoundedCornerShape(22.dp),
        colors =
          CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          ),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = stringResource(R.string.epub_section_title),
            style = MaterialTheme.typography.titleMedium,
          )
          if (state.isNewBook) {
            Text(
              text = stringResource(R.string.epub_save_first),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            val hasEpub = !form.epubLocalPath.isNullOrBlank()
            if (hasEpub) {
              Text(
                text = stringResource(R.string.epub_linked_info, form.epubFileName.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              form.epubLinkedAt?.let { millis ->
                val locale = Locale.forLanguageTag(state.language.code)
                val formatted =
                  Instant.ofEpochMilli(millis)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                    .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
                Text(
                  text = stringResource(R.string.epub_linked_date, formatted),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (showResumeEpubButton) {
                Button(
                  onClick = onOpenEpub,
                  shape = RoundedCornerShape(50),
                  modifier = Modifier.fillMaxWidth().testTag("detail_open_epub_button"),
                ) {
                  Icon(
                    Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(6.dp))
                  Text(stringResource(R.string.action_continue_reading))
                }
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = onPickEpub,
                  shape = RoundedCornerShape(50),
                  modifier = Modifier.weight(1f).testTag("detail_change_epub_button"),
                ) {
                  Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(stringResource(R.string.epub_change), maxLines = 1)
                }
                OutlinedButton(
                  onClick = onRemoveEpub,
                  shape = RoundedCornerShape(50),
                  modifier = Modifier.weight(1f).testTag("detail_remove_epub_button"),
                ) {
                  Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(stringResource(R.string.epub_remove), maxLines = 1)
                }
              }
            } else {
              Text(
                text = stringResource(R.string.epub_not_linked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FilledTonalButton(
                onClick = onPickEpub,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().testTag("detail_link_epub_button"),
              ) {
                Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.epub_link))
              }
            }
          }
        }
      }
    }

    // Core text fields
    item {
      OutlinedTextField(
        value = form.title,
        onValueChange = { v -> onUpdateForm { it.copy(title = v.take(Book.MAX_TITLE)) } },
        label = { Text(stringResource(R.string.field_title)) },
        isError = titleError,
        supportingText =
          if (titleError) ({ Text(stringResource(R.string.error_title_required)) }) else null,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("book_title_input"),
      )
    }
    item {
      OutlinedTextField(
        value = form.author,
        onValueChange = { v -> onUpdateForm { it.copy(author = v.take(Book.MAX_AUTHOR)) } },
        label = { Text(stringResource(R.string.field_author)) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("book_author_input"),
      )
    }
    item {
      OutlinedTextField(
        value = form.publisher,
        onValueChange = { v -> onUpdateForm { it.copy(publisher = v.take(Book.MAX_PUBLISHER)) } },
        label = { Text(stringResource(R.string.field_publisher)) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("book_publisher_input"),
      )
    }
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = form.series,
          onValueChange = { v -> onUpdateForm { it.copy(series = v.take(Book.MAX_SERIES)) } },
          label = { Text(stringResource(R.string.field_series)) },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(2f).testTag("book_series_input"),
        )
        OutlinedTextField(
          value = form.seriesOrderText,
          onValueChange = { v -> onUpdateForm { it.copy(seriesOrderText = v) } },
          label = { Text(stringResource(R.string.field_series_order)) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).testTag("book_series_order_input"),
        )
      }
    }

    // Enums: format, ownership, readingStatus
    item {
      EnumDropdownField(
        label = stringResource(R.string.field_format),
        selectedLabel = form.format.localizedLabel(),
        options = BookFormat.entries,
        optionLabel = { it.localizedLabel() },
        onSelect = { selected -> onUpdateForm { it.copy(format = selected) } },
        testTag = "book_format_dropdown",
      )
    }
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(modifier = Modifier.weight(1f)) {
          EnumDropdownField(
            label = stringResource(R.string.field_ownership),
            selectedLabel = form.ownership.localizedLabel(),
            options = BookOwnership.entries,
            optionLabel = { it.localizedLabel() },
            onSelect = { selected -> onUpdateForm { it.copy(ownership = selected) } },
            testTag = "book_ownership_dropdown",
          )
        }
        Box(modifier = Modifier.weight(1f)) {
          EnumDropdownField(
            label = stringResource(R.string.field_reading_status),
            selectedLabel = form.readingStatus.localizedLabel(),
            options = ReadingStatus.entries,
            optionLabel = { it.localizedLabel() },
            onSelect = { selected -> onUpdateForm { it.copy(readingStatus = selected) } },
            testTag = "book_status_dropdown",
          )
        }
      }
    }

    // Pages & currentPage
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = form.currentPageText,
          onValueChange = { v ->
            onUpdateForm { it.copy(currentPageText = v.filter { ch -> ch.isDigit() }) }
          },
          label = { Text(stringResource(R.string.field_current_page)) },
          isError = pagesError,
          supportingText =
            if (pagesError) ({ Text(stringResource(R.string.error_current_page_exceeds)) })
            else null,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).testTag("book_current_page_input"),
        )
        OutlinedTextField(
          value = form.pagesText,
          onValueChange = { v ->
            onUpdateForm { it.copy(pagesText = v.filter { ch -> ch.isDigit() }) }
          },
          label = { Text(stringResource(R.string.field_pages)) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).testTag("book_pages_input"),
        )
      }
    }

    // Star rating
    item {
      ElevatedCard(
        shape = RoundedCornerShape(18.dp),
        colors =
          CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          ),
      ) {
        StarRatingInput(
          rating = form.rating,
          onRatingChange = { r -> onUpdateForm { it.copy(rating = r) } },
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        )
      }
    }

    // Read date, ISBN, Year
    item {
      OutlinedTextField(
        value = form.readDate,
        onValueChange = { v -> onUpdateForm { it.copy(readDate = v.take(10)) } },
        label = { Text(stringResource(R.string.field_read_date)) },
        placeholder = { Text("2026-12-29") },
        isError = dateError,
        supportingText =
          if (dateError) ({ Text(stringResource(R.string.error_invalid_date)) }) else null,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("book_read_date_input"),
      )
    }
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = form.isbn,
          onValueChange = { v -> onUpdateForm { it.copy(isbn = v.take(Book.MAX_ISBN)) } },
          label = { Text(stringResource(R.string.field_isbn)) },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(2f).testTag("book_isbn_input"),
        )
        OutlinedTextField(
          value = form.yearText,
          onValueChange = { v ->
            onUpdateForm { it.copy(yearText = v.filter { ch -> ch.isDigit() }.take(4)) }
          },
          label = { Text(stringResource(R.string.field_year)) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).testTag("book_year_input"),
        )
      }
    }

    // Notes
    item {
      OutlinedTextField(
        value = form.notes,
        onValueChange = { v -> onUpdateForm { it.copy(notes = v.take(Book.MAX_NOTES)) } },
        label = { Text(stringResource(R.string.field_notes)) },
        minLines = 3,
        maxLines = 8,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("book_notes_input"),
      )
    }

    item {
      Spacer(Modifier.height(4.dp))
      Button(
        onClick = onSave,
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("book_form_save_button"),
      ) {
        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.action_save), style = MaterialTheme.typography.titleSmall)
      }
      Spacer(Modifier.height(24.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> EnumDropdownField(
  label: String,
  selectedLabel: String,
  options: List<T>,
  optionLabel: @Composable (T) -> String,
  onSelect: (T) -> Unit,
  testTag: String,
) {
  var expanded by remember { mutableStateOf(false) }
  ExposedDropdownMenuBox(
    expanded = expanded,
    onExpandedChange = { expanded = it },
    modifier = Modifier.fillMaxWidth(),
  ) {
    OutlinedTextField(
      value = selectedLabel,
      onValueChange = {},
      readOnly = true,
      label = { Text(label) },
      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
      shape = RoundedCornerShape(14.dp),
      modifier =
        Modifier.fillMaxWidth()
          .menuAnchor(MenuAnchorType.PrimaryNotEditable)
          .testTag(testTag),
    )
    ExposedDropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false },
    ) {
      options.forEach { option ->
        DropdownMenuItem(
          text = { Text(optionLabel(option)) },
          onClick = {
            expanded = false
            onSelect(option)
          },
        )
      }
    }
  }
}
