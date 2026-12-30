package com.example.ui.publishers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.PublisherWithCount
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PublishersUiState(
  val publishers: List<PublisherWithCount> = emptyList(),
  val isLoading: Boolean = false,
)

class PublishersViewModel(private val repository: LibraryRepository) : ViewModel() {

  private val loadingFlow = MutableStateFlow(false)

  val uiState: StateFlow<PublishersUiState> =
    combine(repository.publishersWithCount, loadingFlow) { list, loading ->
        PublishersUiState(publishers = list, isLoading = loading)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PublishersUiState(),
      )

  fun addPublisher(name: String, onResult: (Boolean) -> Unit) {
    viewModelScope.launch {
      loadingFlow.value = true
      try {
        val ok = repository.addPublisher(name)
        onResult(ok)
      } finally {
        loadingFlow.value = false
      }
    }
  }

  fun renamePublisher(oldName: String, newName: String, onResult: (Boolean) -> Unit) {
    viewModelScope.launch {
      loadingFlow.value = true
      try {
        val ok = repository.renamePublisher(oldName, newName)
        onResult(ok)
      } finally {
        loadingFlow.value = false
      }
    }
  }

  fun deletePublisher(name: String, onDone: () -> Unit) {
    viewModelScope.launch {
      loadingFlow.value = true
      try {
        repository.deletePublisher(name)
        onDone()
      } finally {
        loadingFlow.value = false
      }
    }
  }

  class Factory(private val repository: LibraryRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      PublishersViewModel(repository) as T
  }
}
