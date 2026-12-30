package com.example.ui.openlibrary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.LibraryRepository
import com.example.domain.model.OpenLibraryCandidate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OpenLibraryUiState(
  val titleQuery: String = "",
  val authorQuery: String = "",
  val isLoading: Boolean = false,
  val hasSearched: Boolean = false,
  val results: List<OpenLibraryCandidate> = emptyList(),
  val errorMessage: Boolean = false,
)

class OpenLibrarySearchViewModel(private val repository: LibraryRepository) : ViewModel() {

  private val _uiState = MutableStateFlow(OpenLibraryUiState())
  val uiState: StateFlow<OpenLibraryUiState> = _uiState.asStateFlow()

  fun onTitleChange(value: String) {
    _uiState.update { it.copy(titleQuery = value) }
  }

  fun onAuthorChange(value: String) {
    _uiState.update { it.copy(authorQuery = value) }
  }

  fun search() {
    val title = _uiState.value.titleQuery.trim()
    val author = _uiState.value.authorQuery.trim()
    if (title.isBlank() && author.isBlank()) return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, errorMessage = false) }
      try {
        val candidates = repository.searchOpenLibrary(title, author)
        _uiState.update {
          it.copy(isLoading = false, hasSearched = true, results = candidates, errorMessage = false)
        }
      } catch (_: Exception) {
        _uiState.update {
          it.copy(isLoading = false, hasSearched = true, results = emptyList(), errorMessage = true)
        }
      }
    }
  }

  class Factory(private val repository: LibraryRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      OpenLibrarySearchViewModel(repository) as T
  }
}
