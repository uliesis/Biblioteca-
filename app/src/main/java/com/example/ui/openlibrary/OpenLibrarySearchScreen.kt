package com.example.ui.openlibrary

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.OpenLibraryCandidate
import com.example.ui.components.BlockingLoadingOverlay
import com.example.ui.components.BookCoverImage
import com.example.ui.components.EmptyStateView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenLibrarySearchScreen(
  viewModel: OpenLibrarySearchViewModel,
  onBack: () -> Unit,
  onCandidateSelected: (OpenLibraryCandidate) -> Unit,
  onManualEntry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
      containerColor = MaterialTheme.colorScheme.background,
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = stringResource(R.string.ol_search_title),
              style = MaterialTheme.typography.headlineSmall,
            )
          },
          navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.testTag("ol_back_button")) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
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
      Column(
        modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = state.titleQuery,
          onValueChange = viewModel::onTitleChange,
          label = { Text(stringResource(R.string.ol_field_title)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("ol_title_input"),
        )
        OutlinedTextField(
          value = state.authorQuery,
          onValueChange = viewModel::onAuthorChange,
          label = { Text(stringResource(R.string.ol_field_author)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("ol_author_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = { viewModel.search() },
            enabled = state.titleQuery.isNotBlank() || state.authorQuery.isNotBlank(),
            shape = RoundedCornerShape(50),
            modifier = Modifier.weight(1f).testTag("ol_search_button"),
          ) {
            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.ol_search_button), maxLines = 1)
          }
          OutlinedButton(
            onClick = onManualEntry,
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("ol_manual_button"),
          ) {
            Icon(Icons.Filled.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.ol_manual_entry), maxLines = 1)
          }
        }

        Spacer(Modifier.height(4.dp))

        when {
          state.errorMessage -> {
            EmptyStateView(
              title = stringResource(R.string.error_open_library_failed),
              body = stringResource(R.string.ol_empty_prompt),
              actionLabel = stringResource(R.string.action_retry),
              onAction = { viewModel.search() },
            )
          }
          !state.hasSearched -> {
            EmptyStateView(
              title = stringResource(R.string.ol_search_title),
              body = stringResource(R.string.ol_empty_prompt),
              illustrationRes = R.drawable.ill_empty_bookshelf,
            )
          }
          state.results.isEmpty() -> {
            EmptyStateView(
              title = stringResource(R.string.ol_no_results),
              body = stringResource(R.string.ol_empty_prompt),
              actionLabel = stringResource(R.string.ol_manual_entry),
              onAction = onManualEntry,
            )
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(bottom = 24.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              itemsIndexed(
                items = state.results,
                key = { index, it -> "${index}_${it.key}_${it.isbn}" },
              ) { _, candidate ->
                OpenLibraryCandidateCard(
                  candidate = candidate,
                  onClick = { onCandidateSelected(candidate) },
                )
              }
            }
          }
        }
      }
    }

    BlockingLoadingOverlay(
      visible = state.isLoading,
      message = stringResource(R.string.loading_open_library),
    )
  }
}

@Composable
private fun OpenLibraryCandidateCard(
  candidate: OpenLibraryCandidate,
  onClick: () -> Unit,
) {
  ElevatedCard(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).testTag("ol_candidate_card"),
    shape = RoundedCornerShape(20.dp),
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
        coverUrl = candidate.coverUrl,
        title = candidate.title,
        modifier = Modifier.width(64.dp),
        cornerRadius = 10.dp,
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = candidate.title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (candidate.author.isNotBlank()) {
          Text(
            text = candidate.author,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = candidate.publisher,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          candidate.year?.let { year ->
            MetaChip(stringResource(R.string.ol_year_label, year))
          }
          candidate.pages?.let { pages ->
            MetaChip(stringResource(R.string.ol_pages_label, pages))
          }
        }
        if (candidate.isbn.isNotBlank()) {
          Text(
            text = stringResource(R.string.ol_isbn_label, candidate.isbn),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun MetaChip(text: String) {
  Surface(
    shape = RoundedCornerShape(6.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}
