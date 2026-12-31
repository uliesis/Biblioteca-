package com.example.ui.bookdetail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.HighlightColor
import com.example.domain.model.ReaderHighlight
import com.example.ui.components.EmptyStateView
import com.example.ui.components.shareHighlightWithNote
import com.example.ui.theme.LocalEInkMode

@Composable
internal fun BookHighlightsTab(
  state: BookDetailUiState,
  onUpdateHighlight: (ReaderHighlight, String, HighlightColor) -> Unit,
  onDeleteHighlight: (String) -> Unit,
  onCopyQuote: (String) -> Unit,
  onOpenInReader: (spineIndex: Int) -> Unit,
) {
  val eInkMode = LocalEInkMode.current
  val context = LocalContext.current
  val shareNoteLabel = stringResource(R.string.highlight_share_note_label)
  val shareChooserTitle = stringResource(R.string.highlight_share_chooser_title)
  val hasEpub = !state.form.epubLocalPath.isNullOrBlank()
  var selectedColorFilter by remember { mutableStateOf<HighlightColor?>(null) }
  var editingHighlight by remember { mutableStateOf<ReaderHighlight?>(null) }
  var deletingHighlight by remember { mutableStateOf<ReaderHighlight?>(null) }

  val filteredHighlights =
    remember(state.highlights, selectedColorFilter) {
      val filter = selectedColorFilter
      if (filter == null) state.highlights else state.highlights.filter { it.color == filter }
    }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    if (state.isNewBook || state.highlights.isEmpty()) {
      EmptyStateView(
        title = stringResource(R.string.book_highlights_empty_title),
        body = stringResource(R.string.book_highlights_empty_body),
        modifier = Modifier.fillMaxSize().testTag("book_highlights_empty"),
      )
    } else {
      LazyColumn(
        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = "${stringResource(R.string.book_highlights_title)} (${state.highlights.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text(
              text = stringResource(R.string.book_highlights_subtitle_persisted),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Color filter chips
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = selectedColorFilter == null,
                onClick = { selectedColorFilter = null },
                label = { Text(stringResource(R.string.book_highlights_filter_all)) },
                modifier = Modifier.testTag("highlights_filter_all"),
              )
              HighlightColor.entries.forEach { hc ->
                FilterChip(
                  selected = selectedColorFilter == hc,
                  onClick = {
                    selectedColorFilter = if (selectedColorFilter == hc) null else hc
                  },
                  leadingIcon = {
                    Box(
                      modifier =
                        Modifier.size(12.dp)
                          .clip(CircleShape)
                          .background(hc.toAccentColor())
                          .border(
                            0.5.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            CircleShape,
                          )
                    )
                  },
                  label = { Text(stringResource(hc.labelResId())) },
                  modifier = Modifier.testTag("highlights_filter_${hc.key}"),
                )
              }
            }
          }
        }

        items(filteredHighlights, key = { it.id }) { highlight ->
          HighlightDetailCard(
            highlight = highlight,
            hasEpub = hasEpub,
            eInkMode = eInkMode,
            onShare = {
              shareHighlightWithNote(
                context = context,
                quote = highlight.quote,
                note = highlight.note,
                bookTitle = state.form.title,
                author = state.form.author,
                chapterTitle = highlight.chapterTitle,
                noteLabel = shareNoteLabel,
                chooserTitle = shareChooserTitle,
              )
            },
            onCopy = {
              val clipboard =
                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
              val textToCopy =
                if (highlight.note.isNotBlank()) {
                  "\"${highlight.quote}\"\n— ${highlight.note}"
                } else {
                  highlight.quote
                }
              clipboard?.setPrimaryClip(ClipData.newPlainText("highlight", textToCopy))
              onCopyQuote(textToCopy)
            },
            onEdit = { editingHighlight = highlight },
            onDelete = { deletingHighlight = highlight },
            onOpenInReader = { onOpenInReader(highlight.spineIndex) },
          )
        }
      }
    }
  }

  editingHighlight?.let { target ->
    EditHighlightNoteDialog(
      highlight = target,
      onDismiss = { editingHighlight = null },
      onSave = { newNote, newColor ->
        onUpdateHighlight(target, newNote, newColor)
        editingHighlight = null
      },
    )
  }

  deletingHighlight?.let { target ->
    AlertDialog(
      onDismissRequest = { deletingHighlight = null },
      title = { Text(stringResource(R.string.book_highlights_delete_title)) },
      text = { Text(stringResource(R.string.book_highlights_delete_message)) },
      confirmButton = {
        Button(
          onClick = {
            onDeleteHighlight(target.id)
            deletingHighlight = null
          },
          modifier = Modifier.testTag("confirm_delete_highlight_button"),
        ) {
          Text(stringResource(R.string.action_delete))
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingHighlight = null }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

@Composable
private fun HighlightDetailCard(
  highlight: ReaderHighlight,
  hasEpub: Boolean,
  eInkMode: Boolean,
  onShare: () -> Unit,
  onCopy: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  onOpenInReader: () -> Unit,
) {
  val accentColor = highlight.color.toAccentColor()
  ElevatedCard(
    shape = RoundedCornerShape(16.dp),
    elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (eInkMode) 0.dp else 2.dp),
    colors =
      CardDefaults.elevatedCardColors(
        containerColor = MaterialTheme.colorScheme.surface,
      ),
    modifier = Modifier.fillMaxWidth().testTag("detail_highlight_card_${highlight.id}"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (highlight.chapterTitle.isNotBlank()) {
        Text(
          text = highlight.chapterTitle,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      // Colored quote block
      Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.width(4.dp)
              .fillMaxHeight()
              .clip(RoundedCornerShape(2.dp))
              .background(if (eInkMode) MaterialTheme.colorScheme.onSurface else accentColor)
        )
        Text(
          text = "«${highlight.quote}»",
          style = MaterialTheme.typography.bodyMedium,
          fontStyle = FontStyle.Italic,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
      }

      // Personal note surface (if present)
      if (highlight.note.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          border =
            if (eInkMode) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = highlight.note,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
          )
        }
      }

      // Action bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        if (hasEpub) {
          TextButton(
            onClick = onOpenInReader,
            modifier = Modifier.testTag("highlight_open_reader_${highlight.id}"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.MenuBook,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.book_highlights_open_in_reader))
          }
        } else {
          Spacer(Modifier.width(1.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
          IconButton(
            onClick = onShare,
            modifier = Modifier.testTag("highlight_share_${highlight.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Share,
              contentDescription = stringResource(R.string.reader_action_share),
            )
          }
          IconButton(
            onClick = onCopy,
            modifier = Modifier.testTag("highlight_copy_${highlight.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.ContentCopy,
              contentDescription = stringResource(R.string.reader_action_copy),
            )
          }
          IconButton(
            onClick = onEdit,
            modifier = Modifier.testTag("highlight_edit_${highlight.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.EditNote,
              contentDescription = stringResource(R.string.book_highlights_edit_note),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("highlight_delete_${highlight.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.action_delete),
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EditHighlightNoteDialog(
  highlight: ReaderHighlight,
  onDismiss: () -> Unit,
  onSave: (String, HighlightColor) -> Unit,
) {
  var noteText by remember(highlight.id) { mutableStateOf(highlight.note) }
  var selectedColor by remember(highlight.id) { mutableStateOf(highlight.color) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.reader_note_dialog_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "«${highlight.quote}»",
          style = MaterialTheme.typography.bodySmall,
          fontStyle = FontStyle.Italic,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 4,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          HighlightColor.entries.forEach { hc ->
            val isSelected = selectedColor == hc
            Box(
              modifier =
                Modifier.size(48.dp)
                  .clip(CircleShape)
                  .clickable(role = Role.RadioButton) { selectedColor = hc }
                  .padding(6.dp)
                  .clip(CircleShape)
                  .background(hc.toAccentColor())
                  .border(
                    width = if (isSelected) 2.5.dp else 1.dp,
                    color =
                      if (isSelected) MaterialTheme.colorScheme.onSurface
                      else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    shape = CircleShape,
                  ),
              contentAlignment = Alignment.Center,
            ) {
              if (isSelected) {
                Icon(
                  imageVector = Icons.Filled.Check,
                  contentDescription = stringResource(hc.labelResId()),
                  tint = Color(0xFF1E1D1A),
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
        OutlinedTextField(
          value = noteText,
          onValueChange = { noteText = it },
          placeholder = { Text(stringResource(R.string.reader_note_hint)) },
          minLines = 3,
          maxLines = 6,
          modifier = Modifier.fillMaxWidth().testTag("detail_edit_highlight_note_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(noteText, selectedColor) },
        modifier = Modifier.testTag("detail_save_highlight_note_button"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

private fun HighlightColor.toAccentColor(): Color =
  when (this) {
    HighlightColor.YELLOW -> Color(0xFFE6B800)
    HighlightColor.ORANGE -> Color(0xFFE07A22)
    HighlightColor.GREEN -> Color(0xFF3FA35C)
    HighlightColor.BLUE -> Color(0xFF3A82D6)
  }

private fun HighlightColor.labelResId(): Int =
  when (this) {
    HighlightColor.YELLOW -> R.string.reader_highlight_color_yellow
    HighlightColor.ORANGE -> R.string.reader_highlight_color_orange
    HighlightColor.GREEN -> R.string.reader_highlight_color_green
    HighlightColor.BLUE -> R.string.reader_highlight_color_blue
  }
