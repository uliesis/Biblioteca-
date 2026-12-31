package com.example.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.LookupResult
import com.example.domain.model.HighlightColor
import com.example.ui.theme.LocalEInkMode

data class TextSelectionAnchor(
  val text: String,
  val topFraction: Float,
  val bottomFraction: Float,
  val centerXFraction: Float,
)

/**
 * Play Books–style floating selection popup menu featuring 4 circular highlight colors at top
 * followed by vertical action rows: Agregar nota, Definir, Traducir, Copiar, and Buscar.
 */
@Composable
fun ReaderSelectionPopup(
  onSelectHighlightColor: (HighlightColor) -> Unit,
  onAddNote: () -> Unit,
  onDefine: () -> Unit,
  onTranslate: () -> Unit,
  onCopy: () -> Unit,
  onSearchInBook: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val eInkMode = LocalEInkMode.current
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = if (eInkMode) 0.dp else 6.dp,
    shadowElevation = if (eInkMode) 0.dp else 10.dp,
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (eInkMode) MaterialTheme.colorScheme.outline
          else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
      ),
    modifier = modifier.widthIn(min = 216.dp, max = 252.dp).testTag("reader_selection_popup"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
      // Top row: 4 circular highlight color dots
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        HighlightColor.entries.forEach { color ->
          val descRes =
            when (color) {
              HighlightColor.YELLOW -> R.string.reader_highlight_color_yellow
              HighlightColor.ORANGE -> R.string.reader_highlight_color_orange
              HighlightColor.GREEN -> R.string.reader_highlight_color_green
              HighlightColor.BLUE -> R.string.reader_highlight_color_blue
            }
          val desc = stringResource(descRes)
          Box(
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable(role = Role.Button) { onSelectHighlightColor(color) }
                .semantics { contentDescription = desc }
                .testTag("reader_hl_color_${color.key}"),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier =
                Modifier.size(28.dp)
                  .clip(CircleShape)
                  .background(Color(color.argb))
                  .border(1.dp, Color.Black.copy(alpha = 0.14f), CircleShape),
            )
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

      SelectionActionRow(
        icon = Icons.Outlined.EditNote,
        label = stringResource(R.string.reader_action_add_note),
        onClick = onAddNote,
        tag = "reader_sel_add_note",
      )
      SelectionActionRow(
        icon = Icons.Outlined.Book,
        label = stringResource(R.string.reader_action_define),
        onClick = onDefine,
        tag = "reader_sel_define",
      )
      SelectionActionRow(
        icon = Icons.Outlined.Translate,
        label = stringResource(R.string.reader_action_translate),
        onClick = onTranslate,
        tag = "reader_sel_translate",
      )
      SelectionActionRow(
        icon = Icons.Outlined.ContentCopy,
        label = stringResource(R.string.reader_action_copy),
        onClick = onCopy,
        tag = "reader_sel_copy",
      )
      SelectionActionRow(
        icon = Icons.Outlined.Search,
        label = stringResource(R.string.reader_action_search),
        onClick = onSearchInBook,
        tag = "reader_sel_search",
      )
    }
  }
}

@Composable
private fun SelectionActionRow(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  tag: String,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 12.dp)
        .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(20.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun ReaderNoteEditorDialog(
  quote: String,
  initialNote: String,
  initialColor: HighlightColor,
  canDelete: Boolean,
  onDismiss: () -> Unit,
  onSave: (note: String, color: HighlightColor) -> Unit,
  onShare: ((currentNote: String) -> Unit)? = null,
  onDelete: (() -> Unit)? = null,
) {
  var noteText by remember(quote, initialNote) { mutableStateOf(initialNote) }
  var selectedColor by remember(quote, initialColor) { mutableStateOf(initialColor) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.reader_note_dialog_title),
          modifier = Modifier.weight(1f),
        )
        if (onShare != null) {
          IconButton(
            onClick = { onShare(noteText) },
            modifier = Modifier.testTag("reader_note_share_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Share,
              contentDescription = stringResource(R.string.reader_action_share),
            )
          }
        }
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = Color(selectedColor.argb).copy(alpha = 0.24f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "“$quote”",
            style = MaterialTheme.typography.bodySmall,
            fontStyle = FontStyle.Italic,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(10.dp),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          HighlightColor.entries.forEach { color ->
            val isSel = selectedColor == color
            Box(
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .clip(CircleShape)
                  .clickable(role = Role.RadioButton) { selectedColor = color },
              contentAlignment = Alignment.Center,
            ) {
              Box(
                modifier =
                  Modifier.size(if (isSel) 30.dp else 24.dp)
                    .clip(CircleShape)
                    .background(Color(color.argb))
                    .border(
                      width = if (isSel) 2.5.dp else 1.dp,
                      color =
                        if (isSel) MaterialTheme.colorScheme.onSurface
                        else Color.Black.copy(alpha = 0.16f),
                      shape = CircleShape,
                    ),
              )
            }
          }
        }

        OutlinedTextField(
          value = noteText,
          onValueChange = { noteText = it },
          placeholder = { Text(stringResource(R.string.reader_note_hint)) },
          minLines = 3,
          maxLines = 6,
          modifier = Modifier.fillMaxWidth().testTag("reader_note_input"),
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onSave(noteText, selectedColor) },
        modifier = Modifier.testTag("reader_note_save_button"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (canDelete && onDelete != null) {
          TextButton(
            onClick = onDelete,
            modifier = Modifier.testTag("reader_note_delete_button"),
          ) {
            Icon(
              Icons.Outlined.Delete,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(4.dp))
            Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
          }
        }
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.action_cancel))
        }
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderLookupSheet(
  title: String,
  result: LookupResult,
  showExternalTranslateButton: Boolean,
  onOpenExternalTranslate: () -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 8.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      when (result) {
        LookupResult.Loading -> {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(vertical = 12.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            Text(
              text =
                if (showExternalTranslateButton) stringResource(R.string.reader_translate_loading)
                else stringResource(R.string.reader_define_loading),
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
        is LookupResult.Success -> {
          if (result.title.isNotBlank()) {
            Text(
              text = result.title,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          if (result.subtitle.isNotBlank()) {
            Text(
              text = result.subtitle,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = result.body,
            style = MaterialTheme.typography.bodyMedium,
          )
        }
        is LookupResult.NotFound -> {
          Text(
            text = stringResource(R.string.reader_define_not_found, result.query),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        LookupResult.Offline -> {
          Text(
            text = stringResource(R.string.reader_define_offline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (showExternalTranslateButton) {
        Spacer(Modifier.height(4.dp))
        OutlinedButton(
          onClick = onOpenExternalTranslate,
          modifier = Modifier.fillMaxWidth().testTag("reader_external_translate_button"),
        ) {
          Icon(Icons.Outlined.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.size(8.dp))
          Text(stringResource(R.string.reader_translate_open_external))
        }
      }
    }
  }
}
