package com.example.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.drive.DriveSyncPhase
import com.example.domain.model.AppLanguage
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderTheme
import com.example.ui.components.ReaderFontFamilySelector
import com.example.ui.components.findActivity
import com.example.ui.theme.LocalEInkMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
  val eInkMode = LocalEInkMode.current
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val savedMsg = stringResource(R.string.msg_settings_saved)
  val disconnectedMsg = stringResource(R.string.settings_drive_disconnected_msg)
  val reader = state.globalReaderSettings

  val driveConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
      viewModel.handleDriveConsentResult(context, result.resultCode, result.data)
    }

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
        SettingsSectionCard(eInkMode = eInkMode) {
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

      // E-Ink display mode toggle
      item {
        SettingsSectionCard(eInkMode = eInkMode) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Contrast,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = stringResource(R.string.settings_eink_title),
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = stringResource(R.string.settings_eink_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = state.eInkMode,
              onCheckedChange = { viewModel.setEInkMode(it) },
              modifier = Modifier.testTag("settings_eink_switch"),
            )
          }
        }
      }

      // Google Drive private appDataFolder sync
      item {
        SettingsSectionCard(eInkMode = eInkMode) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector =
                  if (state.driveConnected) Icons.Filled.CloudDone else Icons.Outlined.CloudSync,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = stringResource(R.string.settings_drive_title),
                style = MaterialTheme.typography.titleLarge,
              )
            }

            Text(
              text = stringResource(R.string.settings_drive_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Connection & last sync status
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text =
                  if (state.driveConnected) stringResource(R.string.settings_drive_connected)
                  else stringResource(R.string.settings_drive_not_connected),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color =
                  if (state.driveConnected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              val lastSyncLabel =
                if (state.lastDriveSyncAtMillis > 0L) {
                  val formatted =
                    remember(state.lastDriveSyncAtMillis) {
                      SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                        .format(Date(state.lastDriveSyncAtMillis))
                    }
                  stringResource(R.string.settings_drive_last_sync, formatted)
                } else {
                  stringResource(R.string.settings_drive_never_synced)
                }
              Text(
                text = lastSyncLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            // Include EPUB files toggle (enabled by default)
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                  text = stringResource(R.string.settings_drive_include_epubs),
                  style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                  text = stringResource(R.string.settings_drive_include_epubs_desc),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = state.driveIncludeEpubs,
                onCheckedChange = { viewModel.setDriveIncludeEpubs(it) },
                enabled = !state.isSyncingDrive,
                modifier = Modifier.testTag("settings_drive_include_epubs_switch"),
              )
            }

            // Live progress while syncing
            if (state.isSyncingDrive) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                val phaseText =
                  when (val phase = state.driveSyncPhase) {
                    is DriveSyncPhase.ListingCloud, null ->
                      stringResource(R.string.settings_drive_phase_listing)
                    is DriveSyncPhase.DownloadingSnapshot ->
                      stringResource(R.string.settings_drive_phase_downloading_snapshot)
                    is DriveSyncPhase.UploadingEpub ->
                      stringResource(
                        R.string.settings_drive_phase_uploading_epub,
                        phase.current,
                        phase.total,
                        phase.title,
                      )
                    is DriveSyncPhase.DownloadingEpub ->
                      stringResource(
                        R.string.settings_drive_phase_downloading_epub,
                        phase.current,
                        phase.total,
                        phase.title,
                      )
                    is DriveSyncPhase.UploadingSnapshot ->
                      stringResource(R.string.settings_drive_phase_uploading_snapshot)
                  }
                Text(
                  text = phaseText,
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }

            // Result or error message
            state.lastDriveSummary?.let { summary ->
              Text(
                text =
                  stringResource(
                    R.string.settings_drive_sync_success,
                    summary.totalBooks,
                    summary.uploadedEpubs,
                    summary.downloadedEpubs,
                  ),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            if (state.driveNeedsReauth) {
              Text(
                text = stringResource(R.string.settings_drive_error_reauth),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            } else if (!state.driveErrorMessage.isNullOrBlank()) {
              Text(
                text = stringResource(R.string.settings_drive_error_generic, state.driveErrorMessage!!),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            }

            // Primary connect / sync button
            Button(
              onClick = {
                val activity = context.findActivity() ?: return@Button
                viewModel.requestDriveSync(
                  activity = activity,
                  onNeedsConsent = { intentSender ->
                    driveConsentLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                  },
                )
              },
              enabled = !state.isSyncingDrive,
              shape = RoundedCornerShape(50),
              modifier = Modifier.fillMaxWidth().testTag("settings_drive_sync_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.CloudSync,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.size(8.dp))
              Text(
                text =
                  if (state.driveConnected) stringResource(R.string.settings_drive_sync_now)
                  else stringResource(R.string.settings_drive_connect_sync),
              )
            }

            if (state.driveConnected) {
              OutlinedButton(
                onClick = {
                  viewModel.disconnectDrive(context) {
                    scope.launch { snackbarHostState.showSnackbar(disconnectedMsg) }
                  }
                },
                enabled = !state.isSyncingDrive,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth().testTag("settings_drive_disconnect_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.CloudOff,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.settings_drive_disconnect))
              }
            }
          }
        }
      }

      // Global reader defaults
      item {
        SettingsSectionCard(eInkMode = eInkMode) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = stringResource(R.string.settings_reader_defaults),
              style = MaterialTheme.typography.titleLarge,
            )

            Text(
              text = stringResource(R.string.reader_font_family),
              style = MaterialTheme.typography.labelLarge,
            )
            ReaderFontFamilySelector(
              selected = reader.fontFamily,
              onSelect = { family ->
                viewModel.saveGlobalReaderSettings(reader.copy(fontFamily = family))
                scope.launch { snackbarHostState.showSnackbar(savedMsg) }
              },
              tagPrefix = "settings",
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
              Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                  text = stringResource(R.string.reader_two_page_landscape),
                  style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                  text = stringResource(R.string.reader_two_page_landscape_desc),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = reader.twoPageLandscape,
                onCheckedChange = {
                  viewModel.saveGlobalReaderSettings(reader.copy(twoPageLandscape = it))
                },
                modifier = Modifier.testTag("settings_two_page_switch"),
              )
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

      // About card
      item {
        SettingsSectionCard(eInkMode = eInkMode) {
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

@Composable
private fun SettingsSectionCard(
  eInkMode: Boolean,
  content: @Composable () -> Unit,
) {
  if (eInkMode) {
    OutlinedCard(
      shape = RoundedCornerShape(24.dp),
      border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
      colors =
        CardDefaults.outlinedCardColors(
          containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
      content()
    }
  } else {
    ElevatedCard(
      shape = RoundedCornerShape(24.dp),
      colors =
        CardDefaults.elevatedCardColors(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
      content()
    }
  }
}
