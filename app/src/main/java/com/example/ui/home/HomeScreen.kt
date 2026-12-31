package com.example.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.AppLanguage
import com.example.domain.model.BookWithProgress
import com.example.ui.components.BookCoverImage
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveProgressBar
import com.example.ui.components.formatLocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  viewModel: HomeViewModel,
  onBookClick: (Long) -> Unit,
  onContinueReading: (Long) -> Unit,
  onAddBookClick: () -> Unit,
  onSettingsClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.app_name),
              style = MaterialTheme.typography.headlineLarge,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text = stringResource(R.string.home_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        actions = {
          IconButton(
            onClick = onSettingsClick,
            modifier = Modifier.testTag("home_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Settings,
              contentDescription = stringResource(R.string.action_settings),
            )
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
          ),
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = onAddBookClick,
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.padding(bottom = 84.dp).testTag("home_add_book_fab"),
      ) {
        Icon(
          imageVector = Icons.Filled.Add,
          contentDescription = stringResource(R.string.action_add_book),
          modifier = Modifier.size(24.dp),
        )
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
      contentPadding =
        PaddingValues(
          start = 16.dp,
          end = 16.dp,
          top = 8.dp,
          bottom = innerPadding.calculateBottomPadding() + 168.dp,
        ),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Status summary grid
      item(key = "summary_header") {
        StatusSummaryGrid(state = state)
      }

      // Section: Estás leyendo
      item(key = "reading_header") {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.home_section_reading),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primaryContainer,
          ) {
            Text(
              text = state.readingCount.toString(),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }

      if (state.currentlyReading.isEmpty()) {
        item(key = "empty_reading") {
          ElevatedCard(
            shape = RoundedCornerShape(24.dp),
            colors =
              CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              ),
          ) {
            EmptyStateView(
              title = stringResource(R.string.home_empty_reading_title),
              body = stringResource(R.string.home_empty_reading_body),
              illustrationRes = R.drawable.ill_empty_reading,
              actionLabel = stringResource(R.string.action_add_book),
              onAction = onAddBookClick,
            )
          }
        }
      } else {
        items(state.currentlyReading, key = { "reading_${it.book.id}" }) { item ->
          HomeReadingBookCard(
            item = item,
            onClick = { onBookClick(item.book.id) },
            onContinueReading = { onContinueReading(item.book.id) },
          )
        }
      }

      // Section: Últimos terminados
      item(key = "recent_header") {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.home_section_recent),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.tertiaryContainer,
          ) {
            Text(
              text = state.readCount.toString(),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }

      if (state.recentlyFinished.isEmpty()) {
        item(key = "empty_recent") {
          ElevatedCard(
            shape = RoundedCornerShape(24.dp),
            colors =
              CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              ),
          ) {
            EmptyStateView(
              title = stringResource(R.string.home_empty_recent_title),
              body = stringResource(R.string.home_empty_recent_body),
              illustrationRes = R.drawable.ill_empty_bookshelf,
            )
          }
        }
      } else {
        items(state.recentlyFinished, key = { "finished_${it.book.id}" }) { item ->
          HomeFinishedBookCard(
            item = item,
            language = state.language,
            onClick = { onBookClick(item.book.id) },
          )
        }
      }
    }
  }
}

@Composable
private fun StatusSummaryGrid(state: HomeUiState) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      SummaryStatCard(
        label = stringResource(R.string.status_pending),
        count = state.pendingCount,
        icon = Icons.Filled.Schedule,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f).testTag("stat_pending"),
      )
      SummaryStatCard(
        label = stringResource(R.string.status_reading),
        count = state.readingCount,
        icon = Icons.Filled.Bookmark,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.weight(1f).testTag("stat_reading"),
      )
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      SummaryStatCard(
        label = stringResource(R.string.status_read),
        count = state.readCount,
        icon = Icons.Filled.CheckCircle,
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.weight(1f).testTag("stat_read"),
      )
      SummaryStatCard(
        label = stringResource(R.string.status_paused),
        count = state.pausedCount,
        icon = Icons.Filled.PauseCircle,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.weight(1f).testTag("stat_paused"),
      )
    }
  }
}

@Composable
private fun SummaryStatCard(
  label: String,
  count: Int,
  icon: ImageVector,
  containerColor: Color,
  contentColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(24.dp),
    color = containerColor,
    contentColor = contentColor,
    tonalElevation = 2.dp,
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.linearGradient(
              colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent)
            )
          )
          .padding(16.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column {
          Text(
            text = count.toString(),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
          )
          Spacer(Modifier.height(2.dp))
          Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor.copy(alpha = 0.85f),
          )
        }
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = contentColor.copy(alpha = 0.72f),
          modifier = Modifier.size(28.dp),
        )
      }
    }
  }
}

@Composable
private fun HomeReadingBookCard(
  item: BookWithProgress,
  onClick: () -> Unit,
  onContinueReading: () -> Unit,
) {
  ElevatedCard(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .testTag("home_reading_card_${item.book.id}"),
    shape = RoundedCornerShape(24.dp),
    colors =
      CardDefaults.elevatedCardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      ),
    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BookCoverImage(
        coverUrl = item.book.coverUrl,
        title = item.book.title,
        modifier = Modifier.width(74.dp),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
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
        ExpressiveProgressBar(percent = item.progress.percent)
        val nextText =
          when {
            item.progress.nextChapter != null ->
              stringResource(R.string.home_next_chapter, item.progress.nextChapter.title)
            item.progress.usesChapters ->
              stringResource(R.string.home_all_chapters_done)
            else -> stringResource(R.string.home_no_chapters_progress)
          }
        Text(
          text = nextText,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (!item.book.epubLocalPath.isNullOrBlank()) {
          Spacer(Modifier.height(2.dp))
          Button(
            onClick = onContinueReading,
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier =
              Modifier.heightIn(min = 48.dp)
                .testTag("home_continue_reading_${item.book.id}"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.MenuBook,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.action_keep_reading),
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun HomeFinishedBookCard(
  item: BookWithProgress,
  language: AppLanguage,
  onClick: () -> Unit,
) {
  ElevatedCard(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .testTag("home_finished_card_${item.book.id}"),
    shape = RoundedCornerShape(20.dp),
    colors =
      CardDefaults.elevatedCardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      ),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BookCoverImage(
        coverUrl = item.book.coverUrl,
        title = item.book.title,
        modifier = Modifier.width(56.dp),
        cornerRadius = 10.dp,
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = item.book.title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (item.book.author.isNotBlank()) {
          Text(
            text = item.book.author,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        val dateText = formatLocalDate(item.book.readDate, language)
        if (dateText.isNotBlank()) {
          Text(
            text = stringResource(R.string.home_finished_on, dateText),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
          )
        }
      }
      Icon(
        imageVector = Icons.Filled.CheckCircle,
        contentDescription = stringResource(R.string.status_read),
        tint = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.size(22.dp),
      )
    }
  }
}
