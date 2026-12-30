package com.example.ui.collection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.LibraryRepository
import com.example.domain.model.CollectionFilter
import com.example.domain.model.PublisherNode
import com.example.domain.usecase.CollectionTreeUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class CollectionUiState(
  val query: String = "",
  val filter: CollectionFilter = CollectionFilter.HIDE_READ,
  val tree: List<PublisherNode> = emptyList(),
  val totalVisibleBooks: Int = 0,
)

class CollectionViewModel(
  repository: LibraryRepository,
  private val treeUseCase: CollectionTreeUseCase,
) : ViewModel() {

  private val queryFlow = MutableStateFlow("")
  private val filterFlow = MutableStateFlow(CollectionFilter.HIDE_READ)
  private val noSeriesLabelFlow = MutableStateFlow("Sin serie")

  val uiState: StateFlow<CollectionUiState> =
    combine(repository.booksWithProgress, filterFlow, queryFlow, noSeriesLabelFlow) {
        books,
        filter,
        query,
        noSeriesLabel ->
        val tree = treeUseCase.buildTree(books, filter, query, noSeriesLabel)
        CollectionUiState(
          query = query,
          filter = filter,
          tree = tree,
          totalVisibleBooks = tree.sumOf { it.totalBooks },
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CollectionUiState(),
      )

  fun setQuery(q: String) {
    queryFlow.value = q
  }

  fun setFilter(filter: CollectionFilter) {
    filterFlow.value = filter
  }

  fun setNoSeriesLabel(label: String) {
    if (noSeriesLabelFlow.value != label) {
      noSeriesLabelFlow.value = label
    }
  }

  class Factory(
    private val repository: LibraryRepository,
    private val treeUseCase: CollectionTreeUseCase,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      CollectionViewModel(repository, treeUseCase) as T
  }
}
