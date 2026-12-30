package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.AppLanguage
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val savedMsg = stringResource(R.string.msg_settings_saved)
  val reader = state.globalReaderSettings

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineSmall,
          )
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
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
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Language selector
      item {
        ElevatedCard(
          shape = RoundedCornerShape(24.dp),
          colors =
            CardDefaults.elevatedCardColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = stringResource(R.string.settings_language),
                style = MaterialTheme.typography.titleLarge,
              )
            }
            Text(
              text = stringResource(R.string.settings_language_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              AppLanguage.entries.forEachIndexed { index, lang ->
                SegmentedButton(
                  selected = state.language == lang,
                  onClick = { viewModel.setLanguage(lang) },
                  shape = SegmentedButtonDefaults.itemShape(index, AppLanguage.entries.size),
                  icon = {
                    if (state.language == lang) {
                      Icon(Icons.Filled.Check, contentDescription = null)
                    }
                  },
                  modifier = Modifier.testTag("settings_lang_${lang.code}"),
                ) {
                  Text(
                    if (lang == AppLanguage.ES) stringResource(R.string.settings_lang_es)
                    else stringResource(R.string.settings_lang_en)
                  )
                }
              }
            }
          }
        }
      }

      // Global reader defaults
      item {
        ElevatedCard(
          shape = RoundedCornerShape(24.dp),
          colors =
            CardDefaults.elevatedCardColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = stringResource(R.string.settings_reader_defaults),
              style = MaterialTheme.typography.titleLarge,
            )

            Text(
              text = "${stringResource(R.string.reader_font_size)}: ${reader.fontSizeSp.roundToInt()} sp",
              style = MaterialTheme.typography.labelLarge,
            )
            Slider(
              value = reader.fontSizeSp,
              onValueChange = {
                viewModel.saveGlobalReaderSettings(reader.copy(fontSizeSp = it))
              },
              valueRange = 12f..32f,
            )

            Text(
              text = "${stringResource(R.string.reader_line_height)}: ${"%.2f".format(reader.lineHeight)}",
              style = MaterialTheme.typography.labelLarge,
            )
            Slider(
              value = reader.lineHeight,
              onValueChange = {
                viewModel.saveGlobalReaderSettings(reader.copy(lineHeight = it))
              },
              valueRange = 1.2f..2.4f,
            )

            Text(
              text = "${stringResource(R.string.reader_margins)}: ${reader.horizontalMarginDp} dp",
              style = MaterialTheme.typography.labelLarge,
            )
            Slider(
              value = reader.horizontalMarginDp.toFloat(),
              onValueChange = {
                viewModel.saveGlobalReaderSettings(reader.copy(horizontalMarginDp = it.roundToInt()))
              },
              valueRange = 8f..48f,
            )

            Text(
              text = stringResource(R.string.reader_theme),
              style = MaterialTheme.typography.labelLarge,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              ReaderTheme.entries.forEach { t ->
                FilterChip(
                  selected = reader.theme == t,
                  onClick = {
                    viewModel.saveGlobalReaderSettings(reader.copy(theme = t))
                    scope.launch { snackbarHostState.showSnackbar(savedMsg) }
                  },
                  label = {
                    Text(
                      when (t) {
                        ReaderTheme.LIGHT -> stringResource(R.string.reader_theme_light)
                        ReaderTheme.SEPIA -> stringResource(R.string.reader_theme_sepia)
                        ReaderTheme.DARK -> stringResource(R.string.reader_theme_dark)
                      }
                    )
                  },
                  shape = RoundedCornerShape(50),
                )
              }
            }

            Text(
              text = stringResource(R.string.reader_mode),
              style = MaterialTheme.typography.labelLarge,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              ReaderNavigationMode.entries.forEach { mode ->
                FilterChip(
                  selected = reader.navigationMode == mode,
                  onClick = {
                    viewModel.saveGlobalReaderSettings(reader.copy(navigationMode = mode))
                  },
                  label = {
                    Text(
                      when (mode) {
                        ReaderNavigationMode.SCROLL -> stringResource(R.string.reader_mode_scroll)
                        ReaderNavigationMode.PAGED -> stringResource(R.string.reader_mode_paged)
                      }
                    )
                  },
                  shape = RoundedCornerShape(50),
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(R.string.reader_keep_screen_on),
                style = MaterialTheme.typography.bodyMedium,
              )
              Switch(
                checked = reader.keepScreenOn,
                onCheckedChange = {
                  viewModel.saveGlobalReaderSettings(reader.copy(keepScreenOn = it))
                },
              )
            }
          }
        }
      }

      // About offline-first card
      item {
        ElevatedCard(
          shape = RoundedCornerShape(24.dp),
          colors =
            CardDefaults.elevatedCardColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Text(
              text = stringResource(R.string.settings_about),
              style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.settings_about_desc),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
