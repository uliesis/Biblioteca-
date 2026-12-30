package com.example.ui.collection

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.BookWithProgress
import com.example.domain.model.CollectionFilter
import com.example.domain.model.PublisherNode
import com.example.domain.model.SeriesNode
import com.example.ui.components.BookCoverImage
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveProgressBar
import com.example.ui.components.StatusBadge
import com.example.ui.components.localizedLabel
import com.example.ui.theme.LocalEInkMode
import com.example.ui.theme.LocalEInkMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(
  viewModel: CollectionViewModel,
  onBookClick: (Long) -> Unit,
  onAddBookClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val eInkMode = LocalEInkMode.current
  val noSeriesLabel = stringResource(R.string.no_series)
  LaunchedEffect(noSeriesLabel) { viewModel.setNoSeriesLabel(noSeriesLabel) }

  val collapsedPublishers = remember { mutableStateMapOf<String, Boolean>() }
  val collapsedSeries = remember { mutableStateMapOf<String, Boolean>() }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.collection_title),
            style = MaterialTheme.typography.headlineLarge,
          )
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
        modifier = Modifier.padding(bottom = 84.dp).testTag("collection_add_book_fab"),
      ) {
        Icon(
          imageVector = Icons.Filled.Add,
          contentDescription = stringResource(R.string.action_add_book),
          modifier = Modifier.size(24.dp),
        )
      }
    },
  ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
      // Search bar
      OutlinedTextField(
        value = state.query,
        onValueChange = { viewModel.setQuery(it) },
        placeholder = { Text(stringResource(R.string.collection_search_hint), maxLines = 1) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
          if (state.query.isNotEmpty()) {
            IconButton(onClick = { viewModel.setQuery("") }) {
              Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_clear))
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(50),
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("collection_search_input"),
      )

      // Exact 3-option filter row
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = state.filter == CollectionFilter.HIDE_READ,
          onClick = { viewModel.setFilter(CollectionFilter.HIDE_READ) },
          label = { Text(stringResource(R.string.filter_hide_read)) },
          shape = RoundedCornerShape(50),
          modifier = Modifier.testTag("filter_hide_read"),
        )
        FilterChip(
          selected = state.filter == CollectionFilter.ONLY_READ,
          onClick = { viewModel.setFilter(CollectionFilter.ONLY_READ) },
          label = { Text(stringResource(R.string.filter_only_read)) },
          shape = RoundedCornerShape(50),
          modifier = Modifier.testTag("filter_only_read"),
        )
        FilterChip(
          selected = state.filter == CollectionFilter.SHOW_ALL,
          onClick = { viewModel.setFilter(CollectionFilter.SHOW_ALL) },
          label = { Text(stringResource(R.string.filter_show_all)) },
          shape = RoundedCornerShape(50),
          modifier = Modifier.testTag("filter_show_all"),
        )
      }

      if (state.tree.isEmpty()) {
        Box(
          modifier =
            Modifier.fillMaxSize()
              .padding(bottom = innerPadding.calculateBottomPadding() + 84.dp),
          contentAlignment = Alignment.Center,
        ) {
          EmptyStateView(
            title = stringResource(R.string.collection_empty_title),
            body = stringResource(R.string.collection_empty_body),
            illustrationRes = R.drawable.ill_empty_bookshelf,
            actionLabel = stringResource(R.string.action_add_book),
            onAction = onAddBookClick,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding =
            PaddingValues(
              start = 16.dp,
              end = 16.dp,
              top = 4.dp,
              bottom = innerPadding.calculateBottomPadding() + 168.dp,
            ),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          state.tree.forEach { publisherNode ->
            val pubKey = publisherNode.name
            val pubExpanded = collapsedPublishers[pubKey] != true

            item(key = "pub_$pubKey") {
              PublisherTreeHeader(
                node = publisherNode,
                expanded = pubExpanded,
                onToggle = { collapsedPublishers[pubKey] = pubExpanded },
              )
            }

            if (pubExpanded) {
              publisherNode.seriesList.forEach { seriesNode ->
                val seriesKey = "$pubKey::${seriesNode.name}"
                val seriesExpanded = collapsedSeries[seriesKey] != true

                item(key = "ser_$seriesKey") {
                  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeriesTreeHeader(
                      node = seriesNode,
                      expanded = seriesExpanded,
                      onToggle = { collapsedSeries[seriesKey] = seriesExpanded },
                    )
                    val seriesBooksContent: @Composable () -> Unit = {
                      Column(
                        modifier = Modifier.padding(start = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        seriesNode.books.forEach { bookItem ->
                          CollectionBookRow(
                            item = bookItem,
                            onClick = { onBookClick(bookItem.book.id) },
                          )
                        }
                      }
                    }
                    if (eInkMode) {
                      if (seriesExpanded) seriesBooksContent()
                    } else {
                      AnimatedVisibility(visible = seriesExpanded) {
                        seriesBooksContent()
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PublisherTreeHeader(
  node: PublisherNode,
  expanded: Boolean,
  onToggle: () -> Unit,
) {
  val eInkMode = LocalEInkMode.current
  Surface(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
    shape = RoundedCornerShape(18.dp),
    color =
      if (eInkMode) MaterialTheme.colorScheme.surface
      else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    border = if (eInkMode) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.Business,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(22.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = node.name,
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            if (node.totalBooks == 1) stringResource(R.string.collection_book_count_one)
            else stringResource(R.string.collection_book_count_many, node.totalBooks),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
        )
      }
      Icon(
        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
      )
    }
  }
}

@Composable
private fun SeriesTreeHeader(
  node: SeriesNode,
  expanded: Boolean,
  onToggle: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .padding(start = 8.dp)
        .clickable(onClick = onToggle)
        .padding(horizontal = 8.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
      imageVector = Icons.Filled.Layers,
      contentDescription = null,
      tint =
        if (node.isNoSeries) MaterialTheme.colorScheme.outline
        else MaterialTheme.colorScheme.secondary,
      modifier = Modifier.size(18.dp),
    )
    Text(
      text = node.name,
      style = MaterialTheme.typography.titleMedium,
      color =
        if (node.isNoSeries) MaterialTheme.colorScheme.onSurfaceVariant
        else MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Surface(
      shape = RoundedCornerShape(50),
      color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
      Text(
        text = node.books.size.toString(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
      )
    }
    Icon(
      imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
private fun CollectionBookRow(
  item: BookWithProgress,
  onClick: () -> Unit,
) {
  ElevatedCard(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .testTag("collection_book_${item.book.id}"),
    shape = RoundedCornerShape(18.dp),
    colors =
      CardDefaults.elevatedCardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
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
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          item.book.seriesOrder?.let { order ->
            val label = if (order % 1.0 == 0.0) order.toInt().toString() else order.toString()
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
              Text(
                text = stringResource(R.string.collection_series_order, label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
          Text(
            text = item.book.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
        }
        if (item.book.author.isNotBlank()) {
          Text(
            text = item.book.author,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          StatusBadge(status = item.book.readingStatus)
          Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
          ) {
            Text(
              text = item.book.format.localizedLabel(),
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
        Spacer(Modifier.height(2.dp))
        ExpressiveProgressBar(percent = item.progress.percent)
      }
    }
  }
}
