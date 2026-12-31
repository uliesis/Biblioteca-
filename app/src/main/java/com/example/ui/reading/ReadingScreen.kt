package com.example.ui.reading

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ReadingStatus
import com.example.domain.model.BookWithProgress
import com.example.ui.components.BlockingLoadingOverlay
import com.example.ui.components.BookCoverImage
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveProgressBar
import com.example.ui.components.StatusBadge
import com.example.ui.components.localizedLabel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingScreen(
  viewModel: ReadingViewModel,
  onBookDetailClick: (Long) -> Unit,
  onOpenEpubClick: (bookId: Long, spineIndex: Int?, anchor: String?) -> Unit,
  onAddBookClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val statusUpdatedMsg = stringResource(R.string.msg_status_updated)

  Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
      containerColor = MaterialTheme.colorScheme.background,
      snackbarHost = {
        SnackbarHost(
          hostState = snackbarHostState,
          modifier = Modifier.padding(bottom = 84.dp),
        )
      },
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = stringResource(R.string.reading_title),
              style = MaterialTheme.typography.headlineLarge,
            )
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = MaterialTheme.colorScheme.background,
            ),
        )
      },
    ) { innerPadding ->
      Column(modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
        // Filter toggle button
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          FilterChip(
            selected = state.showAllReadings,
            onClick = { viewModel.toggleShowAll() },
            leadingIcon = {
              Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            label = {
              Text(
                if (state.showAllReadings) stringResource(R.string.reading_filter_reading_only)
                else stringResource(R.string.reading_filter_all)
              )
            },
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("reading_toggle_all_chip"),
          )
        }

        if (state.books.isEmpty()) {
          Box(
            modifier =
              Modifier.fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding() + 84.dp),
            contentAlignment = Alignment.Center,
          ) {
            EmptyStateView(
              title =
                if (state.showAllReadings) stringResource(R.string.reading_empty_all_title)
                else stringResource(R.string.reading_empty_title),
              body =
                if (state.showAllReadings) stringResource(R.string.reading_empty_all_body)
                else stringResource(R.string.reading_empty_body),
              illustrationRes = R.drawable.ill_empty_reading,
              actionLabel =
                if (state.showAllReadings) stringResource(R.string.action_add_book)
                else stringResource(R.string.reading_filter_all),
              onAction = {
                if (state.showAllReadings) onAddBookClick() else viewModel.toggleShowAll()
              },
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
              PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 116.dp,
              ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            items(state.books, key = { it.book.id }) { item ->
              ReadingCard(
                item = item,
                onStatusChange = { status ->
                  viewModel.changeStatus(item.book.id, status) {
                    scope.launch { snackbarHostState.showSnackbar(statusUpdatedMsg) }
                  }
                },
                onDetailClick = { onBookDetailClick(item.book.id) },
                onOpenEpubClick = {
                  if (!item.book.lastReadPosition.isNullOrBlank()) {
                    onOpenEpubClick(item.book.id, null, null)
                  } else {
                    val nextCh = item.progress.nextChapter
                    onOpenEpubClick(
                      item.book.id,
                      nextCh?.epubSpineIndex,
                      nextCh?.epubAnchor,
                    )
                  }
                },
              )
            }
          }
        }
      }
    }

    BlockingLoadingOverlay(
      visible = state.isLoading,
      message = stringResource(R.string.loading_saving),
    )
  }
}

@Composable
private fun ReadingCard(
  item: BookWithProgress,
  onStatusChange: (ReadingStatus) -> Unit,
  onDetailClick: () -> Unit,
  onOpenEpubClick: () -> Unit,
) {
  var statusMenuExpanded by remember { mutableStateOf(false) }

  ElevatedCard(
    onClick = onDetailClick,
    shape = RoundedCornerShape(24.dp),
    colors =
      CardDefaults.elevatedCardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      ),
    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
    modifier = Modifier.fillMaxWidth().testTag("reading_card_${item.book.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        BookCoverImage(
          coverUrl = item.book.coverUrl,
          title = item.book.title,
          modifier = Modifier.width(82.dp),
        )
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          StatusBadge(status = item.book.readingStatus)
          Spacer(Modifier.height(2.dp))
          Text(
            text = item.book.title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (item.book.author.isNotBlank()) {
            Text(
              text = item.book.author,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (item.book.series.isNotBlank()) {
            val orderSuffix =
              item.book.seriesOrder?.let {
                val clean = if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                " · #$clean"
              }.orEmpty()
            Text(
              text = "${item.book.series}$orderSuffix",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.secondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      Spacer(Modifier.height(12.dp))
      ExpressiveProgressBar(percent = item.progress.percent)

      val nextText =
        when {
          item.progress.nextChapter != null ->
            stringResource(R.string.home_next_chapter, item.progress.nextChapter.title)
          item.progress.usesChapters -> stringResource(R.string.home_all_chapters_done)
          else -> stringResource(R.string.home_no_chapters_progress)
        }
      Spacer(Modifier.height(4.dp))
      Text(
        text = nextText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Medium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(Modifier.height(12.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (!item.book.epubLocalPath.isNullOrBlank()) {
          Button(
            onClick = onOpenEpubClick,
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("reading_open_epub_${item.book.id}"),
          ) {
            Icon(
              Icons.AutoMirrored.Filled.MenuBook,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_continue_reading), maxLines = 1)
          }
        }

        Box {
          FilledTonalButton(
            onClick = { statusMenuExpanded = true },
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("reading_status_btn_${item.book.id}"),
          ) {
            Icon(
              Icons.Filled.SwapHoriz,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.action_change_status), maxLines = 1)
          }
          DropdownMenu(
            expanded = statusMenuExpanded,
            onDismissRequest = { statusMenuExpanded = false },
          ) {
            ReadingStatus.entries.forEach { st ->
              DropdownMenuItem(
                text = { Text(st.localizedLabel()) },
                onClick = {
                  statusMenuExpanded = false
                  onStatusChange(st)
                },
              )
            }
          }
        }

        Spacer(Modifier.weight(1f))

        TextButton(
          onClick = onDetailClick,
          modifier = Modifier.testTag("reading_detail_btn_${item.book.id}"),
        ) {
          Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(4.dp))
          Text(stringResource(R.string.action_view_detail), maxLines = 1)
        }
      }
    }
  }
}
