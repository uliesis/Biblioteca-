package com.example.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.BookSearchResult
import com.example.domain.model.BookmarkSide
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderHighlight
import com.example.domain.model.ReaderNavigationMode
import com.example.ui.components.toComposeFontFamily
import com.example.ui.theme.LocalEInkMode
import kotlin.math.roundToInt

private val RibbonAccentRed = Color(0xFFE12226)

/**
 * Play Books–style minimal top chrome bar: Back arrow, Search icon, "Aa" button, and ⋮ overflow menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderTopChromeBar(
  state: EpubReaderUiState,
  chromeBg: Color,
  chromeFg: Color,
  aaActive: Boolean,
  onBack: () -> Unit,
  onOpenSearch: () -> Unit,
  onToggleAaPopover: () -> Unit,
  onOpenNavigationTab: (Int) -> Unit,
  onToggleChapterDone: () -> Unit,
  onOpenDiagnostics: () -> Unit = {},
) {
  val eInkMode = LocalEInkMode.current
  var moreMenuExpanded by remember { mutableStateOf(false) }

  Surface(
    color = chromeBg,
    tonalElevation = if (eInkMode) 0.dp else 2.dp,
    shadowElevation = if (eInkMode) 0.dp else 3.dp,
    modifier = Modifier.fillMaxWidth().testTag("reader_top_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
      TopAppBar(
        title = {
          Column {
            Text(
              text = state.book?.title ?: stringResource(R.string.reader_title),
              style = MaterialTheme.typography.titleSmall,
              color = chromeFg,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (state.currentChapterTitle.isNotBlank()) {
              Text(
                text = state.currentChapterTitle,
                style = MaterialTheme.typography.labelSmall,
                color = chromeFg.copy(alpha = 0.7f),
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
          IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("reader_search_button")) {
            Icon(
              Icons.Filled.Search,
              contentDescription = stringResource(R.string.action_search),
              tint = chromeFg,
            )
          }
          IconButton(
            onClick = onToggleAaPopover,
            modifier = Modifier.testTag("reader_settings_button"),
          ) {
            Text(
              text = "Aa",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = if (aaActive) FontWeight.ExtraBold else FontWeight.SemiBold,
              color = if (aaActive && !eInkMode) MaterialTheme.colorScheme.primary else chromeFg,
            )
          }
          Box {
            IconButton(
              onClick = { moreMenuExpanded = true },
              modifier = Modifier.testTag("reader_more_button"),
            ) {
              Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.cd_more_options),
                tint = chromeFg,
              )
            }
            DropdownMenu(
              expanded = moreMenuExpanded,
              onDismissRequest = { moreMenuExpanded = false },
            ) {
              if (state.bookChapters.any { it.epubSpineIndex == state.currentSpineIndex }) {
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.reader_mark_chapter_done)) },
                  leadingIcon = {
                    Icon(
                      imageVector =
                        if (state.isCurrentLinkedChapterDone) Icons.Filled.CheckCircle
                        else Icons.Outlined.CheckCircle,
                      contentDescription = null,
                    )
                  },
                  onClick = {
                    moreMenuExpanded = false
                    onToggleChapterDone()
                  },
                  modifier = Modifier.testTag("reader_toggle_done_button"),
                )
              }
              DropdownMenuItem(
                text = {
                  val suffix = if (state.bookmarks.isNotEmpty()) " (${state.bookmarks.size})" else ""
                  Text("${stringResource(R.string.reader_bookmarks)}$suffix")
                },
                leadingIcon = { Icon(Icons.Outlined.Bookmarks, contentDescription = null) },
                onClick = {
                  moreMenuExpanded = false
                  onOpenNavigationTab(1)
                },
                modifier = Modifier.testTag("reader_bookmarks_button"),
              )
              DropdownMenuItem(
                text = {
                  val suffix = if (state.highlights.isNotEmpty()) " (${state.highlights.size})" else ""
                  Text("${stringResource(R.string.reader_notes_highlights)}$suffix")
                },
                leadingIcon = { Icon(Icons.Outlined.EditNote, contentDescription = null) },
                onClick = {
                  moreMenuExpanded = false
                  onOpenNavigationTab(2)
                },
                modifier = Modifier.testTag("reader_notes_menu_button"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.reader_image_diagnostics)) },
                leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                onClick = {
                  moreMenuExpanded = false
                  onOpenDiagnostics()
                },
                modifier = Modifier.testTag("reader_diagnostics_button"),
              )
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = chromeBg),
      )
      HorizontalDivider(
        thickness = 1.dp,
        color =
          if (eInkMode) MaterialTheme.colorScheme.outline
          else chromeFg.copy(alpha = 0.1f),
      )
    }
  }
}

/**
 * Play Books–style horizontal miniature page carousel displayed in the center when chrome is open
 * in paged mode, letting the reader quickly visually flip through pages in the chapter and tap to jump.
 */
@Composable
fun ReaderMiniPageCarousel(
  state: EpubReaderUiState,
  pageBg: Color,
  pageFg: Color,
  onSelectPage: (Int) -> Unit,
  onDismissBackdrop: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val eInkMode = LocalEInkMode.current
  val pageCount = state.totalPagesInChapter.coerceAtLeast(1)
  val listState = rememberLazyListState()

  LaunchedEffect(state.currentPageIndex, pageCount) {
    val target = state.currentPageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    listState.animateScrollToItem(target)
  }

  Box(
    modifier =
      modifier.fillMaxSize()
        .background(
          if (eInkMode) MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
          else Color.Black.copy(alpha = 0.48f)
        )
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onDismissBackdrop,
        ),
    contentAlignment = Alignment.Center,
  ) {
    LazyRow(
      state = listState,
      contentPadding = PaddingValues(horizontal = 40.dp),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      modifier = Modifier.fillMaxWidth().testTag("reader_mini_page_carousel"),
    ) {
      itemsIndexed(List(pageCount) { it }, key = { _, idx -> idx }) { _, pageIdx ->
        val isCurrent =
          pageIdx == state.currentPageIndex ||
            (state.hasRightSpreadPage && pageIdx == state.currentPageIndex + 1)
        val snippet = state.pagePreviews.getOrNull(pageIdx).orEmpty()
        val step = if (state.isTwoPageSpreadActive) 2 else 1
        val remaining = (pageCount - (pageIdx + step)).coerceAtLeast(0)
        val remainingLabel =
          when (remaining) {
            0 -> stringResource(R.string.reader_last_page_in_chapter)
            1 -> stringResource(R.string.reader_pages_left_one)
            else -> stringResource(R.string.reader_pages_left_many, remaining)
          }
        val globalBookPercent = state.bookPercentForChapterPage(pageIdx)

        Surface(
          onClick = { onSelectPage(pageIdx) },
          shape = RoundedCornerShape(10.dp),
          color = pageBg,
          shadowElevation = if (eInkMode) 0.dp else if (isCurrent) 12.dp else 5.dp,
          border =
            BorderStroke(
              width = if (isCurrent) 2.5.dp else 1.dp,
              color =
                if (isCurrent) MaterialTheme.colorScheme.primary
                else pageFg.copy(alpha = 0.22f),
            ),
          modifier =
            Modifier.width(232.dp)
              .height(376.dp)
              .testTag("reader_mini_page_$pageIdx"),
        ) {
          Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Text(
                text = state.currentChapterTitle.ifBlank { state.book?.title.orEmpty() },
                style = MaterialTheme.typography.labelSmall,
                fontSize = 8.5.sp,
                color = pageFg.copy(alpha = 0.52f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  snippet.ifBlank {
                    stringResource(R.string.reader_page_preview_label, pageIdx + 1)
                  },
                fontFamily = state.settings.fontFamily.toComposeFontFamily(),
                fontSize = 9.sp,
                lineHeight = 13.5.sp,
                color = pageFg.copy(alpha = 0.9f),
                maxLines = 22,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(Modifier.height(6.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = remainingLabel,
                fontSize = 8.5.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = pageFg.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 6.dp),
              )
              Text(
                text = "$globalBookPercent%",
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Medium,
                color = pageFg.copy(alpha = 0.72f),
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Play Books–style bottom scrubber bar: TOC icon on left, interactive page/chapter slider in center,
 * and estimated global book page counter (`251/395`) on right.
 */
@Composable
fun ReaderBottomScrubberBar(
  state: EpubReaderUiState,
  chromeBg: Color,
  chromeFg: Color,
  onOpenToc: () -> Unit,
  onScrubPage: (Int) -> Unit,
  onScrubSpine: (Int) -> Unit,
) {
  val eInkMode = LocalEInkMode.current
  val isPaged = state.settings.navigationMode == ReaderNavigationMode.PAGED
  val maxSliderVal =
    if (isPaged && state.totalPagesInChapter > 1) {
      (state.totalPagesInChapter - 1).toFloat()
    } else {
      (state.spineItems.size - 1).coerceAtLeast(1).toFloat()
    }
  val currentVal =
    if (isPaged && state.totalPagesInChapter > 1) {
      state.currentPageIndex.toFloat().coerceIn(0f, maxSliderVal)
    } else {
      state.currentSpineIndex.toFloat().coerceIn(0f, maxSliderVal)
    }

  var sliderValue by remember(currentVal, maxSliderVal) { mutableFloatStateOf(currentVal) }
  var isDragging by remember { mutableStateOf(false) }

  Surface(
    color = chromeBg,
    tonalElevation = if (eInkMode) 0.dp else 3.dp,
    shadowElevation = if (eInkMode) 0.dp else 6.dp,
    border = if (eInkMode) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
    modifier = Modifier.fillMaxWidth().testTag("reader_bottom_bar"),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 8.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      IconButton(
        onClick = onOpenToc,
        modifier = Modifier.testTag("reader_toc_button"),
      ) {
        Icon(
          Icons.AutoMirrored.Filled.FormatListBulleted,
          contentDescription = stringResource(R.string.reader_toc),
          tint = chromeFg,
        )
      }

      Slider(
        value = if (isDragging) sliderValue else currentVal,
        onValueChange = { v ->
          isDragging = true
          sliderValue = v
        },
        onValueChangeFinished = {
          isDragging = false
          val target = sliderValue.roundToInt()
          if (isPaged && state.totalPagesInChapter > 1) {
            onScrubPage(target)
          } else {
            onScrubSpine(target)
          }
        },
        valueRange = 0f..maxSliderVal,
        modifier = Modifier.weight(1f).testTag("reader_page_scrubber"),
      )

      Text(
        text = "${state.estimatedBookPage}/${state.estimatedTotalBookPages}",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = chromeFg.copy(alpha = 0.85f),
        modifier = Modifier.padding(end = 10.dp).testTag("reader_book_page_counter"),
      )
    }
  }
}

/**
 * 3-tab Navigation sheet: Índice (TOC) | Marcadores (Bookmarks) | Notas y resaltados (Highlights).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderNavigationSheet(
  state: EpubReaderUiState,
  selectedTab: Int,
  onSelectTab: (Int) -> Unit,
  onDismiss: () -> Unit,
  onSelectToc: (spineIndex: Int, anchor: String?) -> Unit,
  onSelectBookmark: (ReaderBookmark) -> Unit,
  onDeleteBookmark: (String) -> Unit,
  onSelectHighlight: (ReaderHighlight) -> Unit,
  onShareHighlight: (ReaderHighlight) -> Unit,
  onEditHighlight: (ReaderHighlight) -> Unit,
  onDeleteHighlight: (String) -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
      PrimaryTabRow(selectedTabIndex = selectedTab.coerceIn(0, 2)) {
        Tab(
          selected = selectedTab == 0,
          onClick = { onSelectTab(0) },
          text = { Text(stringResource(R.string.reader_toc), maxLines = 1) },
          modifier = Modifier.testTag("reader_sheet_tab_toc"),
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { onSelectTab(1) },
          text = {
            val countSuffix = if (state.bookmarks.isNotEmpty()) " (${state.bookmarks.size})" else ""
            Text("${stringResource(R.string.reader_bookmarks)}$countSuffix", maxLines = 1)
          },
          modifier = Modifier.testTag("reader_sheet_tab_bookmarks"),
        )
        Tab(
          selected = selectedTab == 2,
          onClick = { onSelectTab(2) },
          text = {
            val countSuffix = if (state.highlights.isNotEmpty()) " (${state.highlights.size})" else ""
            Text("${stringResource(R.string.reader_notes_highlights)}$countSuffix", maxLines = 1, overflow = TextOverflow.Ellipsis)
          },
          modifier = Modifier.testTag("reader_sheet_tab_notes"),
        )
      }

      when (selectedTab) {
        0 -> {
          val activeTocIndex =
            remember(state.tocEntries, state.spineItems, state.currentSpineIndex) {
              if (state.tocEntries.isNotEmpty()) {
                val exact = state.tocEntries.indexOfFirst { it.spineIndex == state.currentSpineIndex }
                if (exact >= 0) exact
                else state.tocEntries.indexOfLast { it.spineIndex <= state.currentSpineIndex }
              } else {
                state.spineItems.indexOfFirst { it.spineIndex == state.currentSpineIndex }
              }
            }
          val tocListState = rememberLazyListState()
          LaunchedEffect(selectedTab, activeTocIndex) {
            if (selectedTab == 0 && activeTocIndex >= 0) {
              tocListState.scrollToItem(index = (activeTocIndex - 2).coerceAtLeast(0))
            }
          }

          LazyColumn(
            state = tocListState,
            modifier = Modifier.fillMaxWidth().testTag("reader_toc_list"),
          ) {
            if (state.tocEntries.isNotEmpty()) {
              itemsIndexed(
                state.tocEntries,
                key = { _, entry -> "${entry.order}_${entry.href}_${entry.anchor}" },
              ) { index, entry ->
                val isCurrent = index == activeTocIndex
                val isDone =
                  state.bookChapters.any { it.epubSpineIndex == entry.spineIndex && it.isDone }
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .then(
                        if (isCurrent) {
                          Modifier.background(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                          )
                        } else {
                          Modifier
                        }
                      )
                      .clickable { onSelectToc(entry.spineIndex, entry.anchor) }
                      .padding(horizontal = 20.dp, vertical = 14.dp)
                      .testTag(if (isCurrent) "reader_toc_current_row" else "reader_toc_row_$index"),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  if (isCurrent) {
                    Icon(
                      Icons.AutoMirrored.Filled.MenuBook,
                      contentDescription = stringResource(R.string.chapters_current_badge),
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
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
              itemsIndexed(state.spineItems, key = { _, spine -> spine.spineIndex }) { index, spine ->
                val isCurrent = index == activeTocIndex
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .then(
                        if (isCurrent) {
                          Modifier.background(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                          )
                        } else {
                          Modifier
                        }
                      )
                      .clickable { onSelectToc(spine.spineIndex, null) }
                      .padding(horizontal = 20.dp, vertical = 14.dp)
                      .testTag(if (isCurrent) "reader_toc_current_row" else "reader_toc_row_$index"),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  if (isCurrent) {
                    Icon(
                      Icons.AutoMirrored.Filled.MenuBook,
                      contentDescription = stringResource(R.string.chapters_current_badge),
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                  Text(
                    text = spine.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color =
                      if (isCurrent) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                  )
                }
              }
            }
          }
        }
        1 -> {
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
                BookmarkRowItem(
                  bookmark = bookmark,
                  isPagedMode = state.settings.navigationMode == ReaderNavigationMode.PAGED,
                  onClick = { onSelectBookmark(bookmark) },
                  onDelete = { onDeleteBookmark(bookmark.id) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
              }
            }
          }
        }
        else -> {
          if (state.highlights.isEmpty()) {
            Box(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = stringResource(R.string.reader_notes_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } else {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
              items(state.highlights, key = { it.id }) { hl ->
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clickable { onSelectHighlight(hl) }
                      .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)
                      .testTag("highlight_item_${hl.id}"),
                  verticalAlignment = Alignment.Top,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Box(
                    modifier =
                      Modifier.padding(top = 4.dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color(hl.color.argb)),
                  )
                  Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Text(
                      text = "“${hl.quote}”",
                      style = MaterialTheme.typography.bodyMedium,
                      fontStyle = FontStyle.Italic,
                      maxLines = 3,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (hl.note.isNotBlank()) {
                      Text(
                        text = hl.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                      )
                    }
                    if (hl.chapterTitle.isNotBlank()) {
                      Text(
                        text = hl.chapterTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                  IconButton(
                    onClick = { onShareHighlight(hl) },
                    modifier = Modifier.testTag("reader_highlight_share_${hl.id}"),
                  ) {
                    Icon(
                      Icons.Outlined.Share,
                      contentDescription = stringResource(R.string.reader_action_share),
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(onClick = { onEditHighlight(hl) }) {
                    Icon(
                      Icons.Outlined.EditNote,
                      contentDescription = stringResource(R.string.action_edit),
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(onClick = { onDeleteHighlight(hl.id) }) {
                    Icon(
                      Icons.Outlined.Delete,
                      contentDescription = stringResource(R.string.action_delete),
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BookmarkRowItem(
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
      tint = RibbonAccentRed,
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

/**
 * Full-book offline EPUB search bottom sheet with chapter snippets and direct jump.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderBookSearchSheet(
  initialQuery: String,
  results: List<BookSearchResult>,
  isSearching: Boolean,
  onSearch: (String) -> Unit,
  onSelectResult: (BookSearchResult) -> Unit,
  onDismiss: () -> Unit,
) {
  var query by remember(initialQuery) { mutableStateOf(initialQuery) }

  LaunchedEffect(initialQuery) {
    if (initialQuery.trim().length >= 2) {
      onSearch(initialQuery)
    }
  }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      OutlinedTextField(
        value = query,
        onValueChange = {
          query = it
          onSearch(it)
        },
        placeholder = { Text(stringResource(R.string.reader_search_hint)) },
        singleLine = true,
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
          if (query.isNotEmpty()) {
            IconButton(onClick = {
              query = ""
              onSearch("")
            }) {
              Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_clear))
            }
          }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
        modifier = Modifier.fillMaxWidth().testTag("reader_book_search_input"),
      )

      if (isSearching) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      } else if (query.trim().length >= 2) {
        if (results.isEmpty()) {
          Text(
            text = stringResource(R.string.reader_search_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 20.dp),
          )
        } else {
          Text(
            text = stringResource(R.string.reader_search_results_count, results.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp)) {
            itemsIndexed(results, key = { i, r -> "${r.spineIndex}_$i" }) { _, hit ->
              Column(
                modifier =
                  Modifier.fillMaxWidth()
                    .clickable { onSelectResult(hit) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Text(
                  text = hit.chapterTitle,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.primary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = hit.snippet,
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 3,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
          }
        }
      }
    }
  }
}
