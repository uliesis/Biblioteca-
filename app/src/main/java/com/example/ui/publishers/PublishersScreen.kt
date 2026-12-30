package com.example.ui.publishers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.Book
import com.example.data.local.PublisherWithCount
import com.example.ui.components.BlockingLoadingOverlay
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublishersScreen(
  viewModel: PublishersViewModel,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var showAddDialog by remember { mutableStateOf(false) }
  var renamingPublisher by remember { mutableStateOf<PublisherWithCount?>(null) }
  var deletingPublisher by remember { mutableStateOf<PublisherWithCount?>(null) }

  val msgAdded = stringResource(R.string.msg_publisher_added)
  val msgRenamed = stringResource(R.string.msg_publisher_renamed)
  val msgDeleted = stringResource(R.string.msg_publisher_deleted)
  val errEmpty = stringResource(R.string.error_publisher_empty)
  val errExists = stringResource(R.string.error_publisher_exists)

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
              text = stringResource(R.string.publishers_title),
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
          onClick = { showAddDialog = true },
          shape = RoundedCornerShape(18.dp),
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.padding(bottom = 84.dp).testTag("publishers_add_fab"),
        ) {
          Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = stringResource(R.string.publishers_add),
            modifier = Modifier.size(24.dp),
          )
        }
      },
    ) { innerPadding ->
      if (state.publishers.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxSize().padding(innerPadding).padding(bottom = 84.dp),
          contentAlignment = Alignment.Center,
        ) {
          EmptyStateView(
            title = stringResource(R.string.publishers_empty_title),
            body = stringResource(R.string.publishers_empty_body),
            illustrationRes = R.drawable.ill_empty_bookshelf,
            actionLabel = stringResource(R.string.publishers_add),
            onAction = { showAddDialog = true },
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
          contentPadding =
            PaddingValues(
              start = 16.dp,
              end = 16.dp,
              top = 8.dp,
              bottom = innerPadding.calculateBottomPadding() + 168.dp,
            ),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(state.publishers, key = { it.name }) { publisher ->
            ElevatedCard(
              shape = RoundedCornerShape(20.dp),
              colors =
                CardDefaults.elevatedCardColors(
                  containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                ),
              modifier = Modifier.fillMaxWidth().testTag("publisher_card_${publisher.name}"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.primaryContainer,
                  modifier = Modifier.size(44.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Filled.Business,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                  }
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = publisher.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text =
                      if (publisher.bookCount == 1)
                        stringResource(R.string.publishers_books_count_one)
                      else stringResource(R.string.publishers_books_count_many, publisher.bookCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(
                  onClick = { renamingPublisher = publisher },
                  modifier = Modifier.testTag("rename_publisher_${publisher.name}"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.action_rename),
                  )
                }
                IconButton(
                  onClick = { deletingPublisher = publisher },
                  modifier = Modifier.testTag("delete_publisher_${publisher.name}"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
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

  if (showAddDialog) {
    PublisherNameDialog(
      title = stringResource(R.string.publishers_add),
      initialValue = "",
      errorEmpty = errEmpty,
      onDismiss = { showAddDialog = false },
      onConfirm = { name ->
        showAddDialog = false
        viewModel.addPublisher(name) { ok ->
          scope.launch { snackbarHostState.showSnackbar(if (ok) msgAdded else errExists) }
        }
      },
    )
  }

  renamingPublisher?.let { target ->
    PublisherNameDialog(
      title = stringResource(R.string.publishers_rename),
      initialValue = target.name,
      errorEmpty = errEmpty,
      onDismiss = { renamingPublisher = null },
      onConfirm = { newName ->
        renamingPublisher = null
        viewModel.renamePublisher(target.name, newName) { ok ->
          if (ok) {
            scope.launch { snackbarHostState.showSnackbar(msgRenamed) }
          }
        }
      },
    )
  }

  deletingPublisher?.let { target ->
    ConfirmActionDialog(
      title = stringResource(R.string.publishers_delete_title),
      message = stringResource(R.string.publishers_delete_message, target.name),
      confirmLabel = stringResource(R.string.action_delete),
      onDismiss = { deletingPublisher = null },
      onConfirm = {
        deletingPublisher = null
        viewModel.deletePublisher(target.name) {
          scope.launch { snackbarHostState.showSnackbar(msgDeleted) }
        }
      },
    )
  }
}

@Composable
private fun PublisherNameDialog(
  title: String,
  initialValue: String,
  errorEmpty: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var text by remember(initialValue) { mutableStateOf(initialValue) }
  var showError by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = {
          text = it.take(Book.MAX_PUBLISHER)
          showError = false
        },
        label = { Text(stringResource(R.string.publishers_name_label)) },
        singleLine = true,
        isError = showError,
        supportingText = if (showError) ({ Text(errorEmpty) }) else null,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("publisher_name_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = {
          if (text.trim().isEmpty()) {
            showError = true
          } else {
            onConfirm(text.trim())
          }
        },
        shape = RoundedCornerShape(50),
        modifier = Modifier.testTag("publisher_dialog_confirm"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
    },
  )
}
