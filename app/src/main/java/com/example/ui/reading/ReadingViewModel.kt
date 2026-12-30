package com.example.ui.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ReadingStatus
import com.example.data.repository.LibraryRepository
import com.example.domain.model.BookWithProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReadingUiState(
  val showAllReadings: Boolean = false,
  val books: List<BookWithProgress> = emptyList(),
  val isLoading: Boolean = false,
)

class ReadingViewModel(private val repository: LibraryRepository) : ViewModel() {

  private val showAllFlow = MutableStateFlow(false)
  private val loadingFlow = MutableStateFlow(false)

  val uiState: StateFlow<ReadingUiState> =
    combine(repository.booksWithProgress, showAllFlow, loadingFlow) { allBooks, showAll, loading ->
        val filtered =
          if (showAll) {
            allBooks.sortedWith(
              compareBy<BookWithProgress> {
                  when (it.book.readingStatus) {
                    ReadingStatus.LEYENDO -> 0
                    ReadingStatus.PAUSADO -> 1
                    ReadingStatus.PENDIENTE -> 2
                    ReadingStatus.LEIDO -> 3
                  }
                }
                .thenBy { it.book.title.lowercase() }
            )
          } else {
            allBooks.filter { it.book.readingStatus == ReadingStatus.LEYENDO }
          }
        ReadingUiState(showAllReadings = showAll, books = filtered, isLoading = loading)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReadingUiState(),
      )

  fun toggleShowAll() {
    showAllFlow.value = !showAllFlow.value
  }

  fun changeStatus(bookId: Long, newStatus: ReadingStatus, onDone: () -> Unit) {
    viewModelScope.launch {
      loadingFlow.value = true
      try {
        repository.updateBookStatus(bookId, newStatus)
        onDone()
      } finally {
        loadingFlow.value = false
      }
    }
  }

  class Factory(private val repository: LibraryRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = ReadingViewModel(repository) as T
  }
}
