package com.example.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.ReaderSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
  val language: AppLanguage = AppLanguage.ES,
  val globalReaderSettings: ReaderSettings = ReaderSettings(),
)

class SettingsViewModel(private val preferencesStore: PreferencesStore) : ViewModel() {

  val uiState: StateFlow<SettingsUiState> =
    combine(preferencesStore.language, preferencesStore.globalReaderSettings) { lang, reader ->
        SettingsUiState(language = lang, globalReaderSettings = reader)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState(),
      )

  fun setLanguage(language: AppLanguage) {
    viewModelScope.launch { preferencesStore.setLanguage(language) }
  }

  fun saveGlobalReaderSettings(settings: ReaderSettings) {
    viewModelScope.launch { preferencesStore.saveGlobalReaderSettings(settings) }
  }

  class Factory(private val preferencesStore: PreferencesStore) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      SettingsViewModel(preferencesStore) as T
  }
}
