package com.example.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.drive.DriveAuthResult
import com.example.data.drive.DriveSyncPhase
import com.example.data.drive.DriveSyncSummary
import com.example.data.drive.DriveUnauthorizedException
import com.example.data.drive.GoogleDriveAuthManager
import com.example.data.drive.GoogleDriveSyncManager
import com.example.data.local.PreferencesStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.ReaderSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
  val language: AppLanguage = AppLanguage.ES,
  val globalReaderSettings: ReaderSettings = ReaderSettings(),
  val eInkMode: Boolean = false,
  val driveConnected: Boolean = false,
  val driveIncludeEpubs: Boolean = true,
  val lastDriveSyncAtMillis: Long = 0L,
  val isSyncingDrive: Boolean = false,
  val driveSyncPhase: DriveSyncPhase? = null,
  val lastDriveSummary: DriveSyncSummary? = null,
  val driveErrorMessage: String? = null,
  val driveNeedsReauth: Boolean = false,
)

private data class DrivePrefsSnapshot(
  val connected: Boolean = false,
  val includeEpubs: Boolean = true,
  val lastSyncAtMillis: Long = 0L,
)

private data class DriveRuntimeState(
  val isSyncing: Boolean = false,
  val phase: DriveSyncPhase? = null,
  val lastSummary: DriveSyncSummary? = null,
  val errorMessage: String? = null,
  val needsReauth: Boolean = false,
)

class SettingsViewModel(
  private val preferencesStore: PreferencesStore,
  private val driveAuthManager: GoogleDriveAuthManager,
  private val driveSyncManager: GoogleDriveSyncManager,
) : ViewModel() {

  private val driveRuntime = MutableStateFlow(DriveRuntimeState())

  private val drivePrefsFlow =
    combine(
      preferencesStore.driveSyncConnected,
      preferencesStore.driveSyncIncludeEpubs,
      preferencesStore.lastDriveSyncAtMillis,
    ) { connected, includeEpubs, lastMs ->
      DrivePrefsSnapshot(connected, includeEpubs, lastMs)
    }

  val uiState: StateFlow<SettingsUiState> =
    combine(
        preferencesStore.language,
        preferencesStore.globalReaderSettings,
        preferencesStore.eInkMode,
        drivePrefsFlow,
        driveRuntime,
      ) { lang, reader, eInk, drivePrefs, runtime ->
        SettingsUiState(
          language = lang,
          globalReaderSettings = reader,
          eInkMode = eInk,
          driveConnected = drivePrefs.connected,
          driveIncludeEpubs = drivePrefs.includeEpubs,
          lastDriveSyncAtMillis = drivePrefs.lastSyncAtMillis,
          isSyncingDrive = runtime.isSyncing,
          driveSyncPhase = runtime.phase,
          lastDriveSummary = runtime.lastSummary,
          driveErrorMessage = runtime.errorMessage,
          driveNeedsReauth = runtime.needsReauth,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState(),
      )

  fun setLanguage(language: AppLanguage) {
    viewModelScope.launch { preferencesStore.setLanguage(language) }
  }

  fun setEInkMode(enabled: Boolean) {
    viewModelScope.launch { preferencesStore.setEInkMode(enabled) }
  }

  fun setDriveIncludeEpubs(includeEpubs: Boolean) {
    viewModelScope.launch { preferencesStore.setDriveSyncIncludeEpubs(includeEpubs) }
  }

  fun saveGlobalReaderSettings(settings: ReaderSettings) {
    viewModelScope.launch { preferencesStore.saveGlobalReaderSettings(settings) }
  }

  fun requestDriveSync(
    activity: Activity,
    onNeedsConsent: (IntentSender) -> Unit,
  ) {
    if (driveRuntime.value.isSyncing) return
    driveRuntime.update {
      it.copy(isSyncing = true, phase = DriveSyncPhase.ListingCloud, errorMessage = null, needsReauth = false)
    }
    viewModelScope.launch {
      when (val auth = driveAuthManager.requestDriveAccess(activity)) {
        is DriveAuthResult.Authorized -> {
          runSyncWithToken(auth.accessToken, activity.applicationContext)
        }
        is DriveAuthResult.NeedsConsent -> {
          driveRuntime.update { it.copy(isSyncing = false, phase = null) }
          onNeedsConsent(auth.intentSender)
        }
        is DriveAuthResult.Error -> {
          driveRuntime.update {
            it.copy(isSyncing = false, phase = null, errorMessage = auth.message)
          }
        }
      }
    }
  }

  fun handleDriveConsentResult(context: Context, resultCode: Int, data: Intent?) {
    if (resultCode != Activity.RESULT_OK) {
      driveRuntime.update { it.copy(isSyncing = false, phase = null) }
      return
    }
    when (val auth = driveAuthManager.parseConsentResult(context, data)) {
      is DriveAuthResult.Authorized -> {
        driveRuntime.update {
          it.copy(isSyncing = true, phase = DriveSyncPhase.ListingCloud, errorMessage = null, needsReauth = false)
        }
        viewModelScope.launch {
          runSyncWithToken(auth.accessToken, context.applicationContext)
        }
      }
      is DriveAuthResult.Error -> {
        driveRuntime.update {
          it.copy(isSyncing = false, phase = null, errorMessage = auth.message)
        }
      }
      is DriveAuthResult.NeedsConsent -> {
        driveRuntime.update { it.copy(isSyncing = false, phase = null) }
      }
    }
  }

  fun disconnectDrive(context: Context, onDisconnected: () -> Unit) {
    if (driveRuntime.value.isSyncing) return
    viewModelScope.launch {
      driveAuthManager.clearCachedToken(context.applicationContext)
      preferencesStore.setDriveSyncConnected(false)
      driveRuntime.update {
        DriveRuntimeState()
      }
      onDisconnected()
    }
  }

  private suspend fun runSyncWithToken(accessToken: String, appContext: Context) {
    val includeEpubs = uiState.value.driveIncludeEpubs
    try {
      val summary =
        driveSyncManager.syncNow(
          accessToken = accessToken,
          includeEpubs = includeEpubs,
          onProgress = { phase ->
            driveRuntime.update { it.copy(phase = phase) }
          },
        )
      driveRuntime.update {
        it.copy(
          isSyncing = false,
          phase = null,
          lastSummary = summary,
          errorMessage = null,
          needsReauth = false,
        )
      }
    } catch (_: DriveUnauthorizedException) {
      driveAuthManager.clearCachedToken(appContext)
      driveRuntime.update {
        it.copy(
          isSyncing = false,
          phase = null,
          needsReauth = true,
          errorMessage = null,
        )
      }
    } catch (e: Exception) {
      driveRuntime.update {
        it.copy(
          isSyncing = false,
          phase = null,
          errorMessage = e.localizedMessage ?: "Error inesperado",
        )
      }
    }
  }

  class Factory(
    private val preferencesStore: PreferencesStore,
    private val driveAuthManager: GoogleDriveAuthManager,
    private val driveSyncManager: GoogleDriveSyncManager,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      SettingsViewModel(preferencesStore, driveAuthManager, driveSyncManager) as T
  }
}
