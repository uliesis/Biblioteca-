package com.example.ui.bookdetail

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.Chapter
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpressiveProgressBar

@Composable
fun BookChaptersTab(
  state: BookDetailUiState,
  showResumeEpubButton: Boolean = false,
  onResumeEpub: () -> Unit = {},
  onAddChapter: (String) -> Unit,
  onRenameChapter: (Chapter, String) -> Unit,
  onToggleDone: (Chapter, Boolean) -> Unit,
  onDeleteChapter: (Long) -> Unit,
  onPasteChapters: (String) -> Unit,
  onAutoFetchChapters: () -> Unit,
  onOpenChapterInReader: (Chapter) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showAddDialog by remember { mutableStateOf(false) }
  var showPasteDialog by remember { mutableStateOf(false) }
  var renamingChapter by remember { mutableStateOf<Chapter?>(null) }
  var deletingChapter by remember { mutableStateOf<Chapter?>(null) }

  if (state.isNewBook) {
    Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
      EmptyStateView(
        title = stringResource(R.string.chapters_title),
        body = stringResource(R.string.chapters_save_first),
        illustrationRes = R.drawable.ill_empty_bookshelf,
      )
    }
    return
  }

  Column(modifier = modifier.fillMaxSize()) {
    // Summary header + action buttons
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (state.chapters.isNotEmpty()) {
          Text(
            text =
              stringResource(
                R.string.chapters_progress_summary,
                state.progress.completedChapters,
                state.progress.totalChapters,
                state.progress.percent,
              ),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          ExpressiveProgressBar(percent = state.progress.percent)
          if (showResumeEpubButton && !state.form.epubLocalPath.isNullOrBlank()) {
            Button(
              onClick = onResumeEpub,
              shape = RoundedCornerShape(50),
              modifier = Modifier.fillMaxWidth().testTag("chapters_resume_epub_button"),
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
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilledTonalButton(
            onClick = { showAddDialog = true },
            shape = RoundedCornerShape(50),
            modifier = Modifier.weight(1f).testTag("chapters_add_button"),
          ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.action_add), maxLines = 1)
          }
          OutlinedButton(
            onClick = { showPasteDialog = true },
            shape = RoundedCornerShape(50),
            modifier = Modifier.weight(1f).testTag("chapters_paste_button"),
          ) {
            Icon(
              Icons.Filled.ContentPaste,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.chapters_paste), maxLines = 1)
          }
        }
        Button(
          onClick = onAutoFetchChapters,
          shape = RoundedCornerShape(50),
          modifier = Modifier.fillMaxWidth().testTag("chapters_autofetch_button"),
        ) {
          Icon(
            Icons.Filled.AutoAwesome,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.chapters_auto_fetch))
        }
      }
    }

    if (state.chapters.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyStateView(
          title = stringResource(R.string.chapters_empty_title),
          body = stringResource(R.string.chapters_empty_body),
          illustrationRes = R.drawable.ill_empty_reading,
          actionLabel = stringResource(R.string.chapters_add),
          onAction = { showAddDialog = true },
        )
      }
    } else {
      val hasEpub = !state.form.epubLocalPath.isNullOrBlank()
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(state.chapters, key = { it.id }) { chapter ->
          val canOpenInReader = hasEpub && chapter.epubSpineIndex != null
          ElevatedCard(
            shape = RoundedCornerShape(16.dp),
            colors =
              CardDefaults.elevatedCardColors(
                containerColor =
                  if (chapter.isDone)
                    MaterialTheme.colorScheme.surfaceContainerLow
                  else MaterialTheme.colorScheme.surfaceContainerLowest,
              ),
            modifier =
              Modifier.fillMaxWidth()
                .then(
                  if (canOpenInReader) Modifier.clickable { onOpenChapterInReader(chapter) }
                  else Modifier
                )
                .testTag("chapter_row_${chapter.position}"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = chapter.isDone,
                onCheckedChange = { checked -> onToggleDone(chapter, checked) },
                modifier = Modifier.testTag("chapter_check_${chapter.position}"),
              )
              Column(modifier = Modifier.weight(1f)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = "${chapter.position}.",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (chapter.isDone) TextDecoration.LineThrough else null,
                    color =
                      if (chapter.isDone) MaterialTheme.colorScheme.onSurfaceVariant
                      else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                }
                if (canOpenInReader) {
                  Spacer(Modifier.height(2.dp))
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      Icons.AutoMirrored.Filled.MenuBook,
                      contentDescription = stringResource(R.string.cd_open_epub),
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(13.dp),
                    )
                    Text(
                      text = stringResource(R.string.chapters_epub_linked_badge),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                }
              }
              IconButton(
                onClick = { renamingChapter = chapter },
                modifier = Modifier.testTag("chapter_rename_${chapter.position}"),
              ) {
                Icon(
                  Icons.Outlined.Edit,
                  contentDescription = stringResource(R.string.action_rename),
                  modifier = Modifier.size(20.dp),
                )
              }
              IconButton(
                onClick = { deletingChapter = chapter },
                modifier = Modifier.testTag("chapter_delete_${chapter.position}"),
              ) {
                Icon(
                  Icons.Outlined.Delete,
                  contentDescription = stringResource(R.string.action_delete),
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }
        }
      }
    }
  }

  if (showAddDialog) {
    ChapterTitleDialog(
      title = stringResource(R.string.chapters_add),
      initialValue = "",
      onDismiss = { showAddDialog = false },
      onConfirm = { newTitle ->
        showAddDialog = false
        onAddChapter(newTitle)
      },
    )
  }

  renamingChapter?.let { ch ->
    ChapterTitleDialog(
      title = stringResource(R.string.chapters_rename),
      initialValue = ch.title,
      onDismiss = { renamingChapter = null },
      onConfirm = { newTitle ->
        renamingChapter = null
        onRenameChapter(ch, newTitle)
      },
    )
  }

  deletingChapter?.let { ch ->
    ConfirmActionDialog(
      title = stringResource(R.string.chapters_delete_title),
      message = stringResource(R.string.chapters_delete_message, ch.title),
      confirmLabel = stringResource(R.string.action_delete),
      onDismiss = { deletingChapter = null },
      onConfirm = {
        deletingChapter = null
        onDeleteChapter(ch.id)
      },
    )
  }

  if (showPasteDialog) {
    PasteChaptersDialog(
      onDismiss = { showPasteDialog = false },
      onConfirm = { raw ->
        showPasteDialog = false
        onPasteChapters(raw)
      },
    )
  }
}

@Composable
private fun ChapterTitleDialog(
  title: String,
  initialValue: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var text by remember(initialValue) { mutableStateOf(initialValue) }
  var error by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = {
          text = it.take(Chapter.MAX_TITLE)
          error = false
        },
        label = { Text(stringResource(R.string.chapters_title_label)) },
        singleLine = true,
        isError = error,
        supportingText = if (error) ({ Text(stringResource(R.string.error_chapter_empty)) }) else null,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("chapter_title_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = {
          if (text.trim().isEmpty()) error = true else onConfirm(text.trim())
        },
        shape = RoundedCornerShape(50),
        modifier = Modifier.testTag("chapter_dialog_confirm"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
    },
  )
}

@Composable
private fun PasteChaptersDialog(
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var rawText by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.chapters_paste), style = MaterialTheme.typography.headlineSmall) },
    text = {
      OutlinedTextField(
        value = rawText,
        onValueChange = { rawText = it },
        label = { Text(stringResource(R.string.chapters_paste_label)) },
        placeholder = { Text(stringResource(R.string.chapters_paste_hint)) },
        minLines = 6,
        maxLines = 12,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("chapters_paste_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(rawText) },
        enabled = rawText.isNotBlank(),
        shape = RoundedCornerShape(50),
        modifier = Modifier.testTag("chapters_paste_confirm"),
      ) {
        Text(stringResource(R.string.action_confirm))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
    },
  )
}
