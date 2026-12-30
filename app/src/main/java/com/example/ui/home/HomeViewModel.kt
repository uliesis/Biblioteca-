package com.example.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ReadingStatus
import com.example.data.repository.LibraryRepository
import com.example.domain.model.AppLanguage
import com.example.domain.model.BookWithProgress
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HomeUiState(
  val pendingCount: Int = 0,
  val readingCount: Int = 0,
  val readCount: Int = 0,
  val pausedCount: Int = 0,
  val totalCount: Int = 0,
  val currentlyReading: List<BookWithProgress> = emptyList(),
  val recentlyFinished: List<BookWithProgress> = emptyList(),
  val language: AppLanguage = AppLanguage.ES,
)

class HomeViewModel(repository: LibraryRepository) : ViewModel() {

  val uiState: StateFlow<HomeUiState> =
    combine(repository.booksWithProgress, repository.appLanguage) { books, lang ->
        val pending = books.count { it.book.readingStatus == ReadingStatus.PENDIENTE }
        val reading = books.filter { it.book.readingStatus == ReadingStatus.LEYENDO }
        val finished =
          books
            .filter { it.book.readingStatus == ReadingStatus.LEIDO }
            .sortedWith(
              compareByDescending<BookWithProgress> { it.book.readDate.orEmpty() }
                .thenBy { it.book.title.lowercase() }
            )
        val paused = books.count { it.book.readingStatus == ReadingStatus.PAUSADO }
        HomeUiState(
          pendingCount = pending,
          readingCount = reading.size,
          readCount = finished.size,
          pausedCount = paused,
          totalCount = books.size,
          currentlyReading = reading,
          recentlyFinished = finished,
          language = lang,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState(),
      )

  class Factory(private val repository: LibraryRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(repository) as T
  }
}
