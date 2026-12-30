package com.example.domain.usecase

import com.example.data.local.Book
import com.example.data.local.ReadingStatus
import com.example.domain.model.BookWithProgress
import com.example.domain.model.CollectionFilter
import com.example.domain.model.PublisherNode
import com.example.domain.model.SeriesNode
import java.util.Locale

/**
 * Builds the Publisher -> Series -> Books tree with exact filtering and sorting rules.
 */
class CollectionTreeUseCase {

  fun buildTree(
    items: List<BookWithProgress>,
    filter: CollectionFilter,
    query: String,
    noSeriesLabel: String = "Sin serie",
  ): List<PublisherNode> {
    val trimmedQuery = query.trim().lowercase(Locale.ROOT)

    val filtered =
      items.filter { item ->
        val matchesStatus =
          when (filter) {
            CollectionFilter.HIDE_READ -> item.book.readingStatus != ReadingStatus.LEIDO
            CollectionFilter.ONLY_READ -> item.book.readingStatus == ReadingStatus.LEIDO
            CollectionFilter.SHOW_ALL -> true
          }
        val matchesQuery =
          if (trimmedQuery.isEmpty()) {
            true
          } else {
            val b = item.book
            b.title.lowercase(Locale.ROOT).contains(trimmedQuery) ||
              b.author.lowercase(Locale.ROOT).contains(trimmedQuery) ||
              b.series.lowercase(Locale.ROOT).contains(trimmedQuery) ||
              b.publisher.lowercase(Locale.ROOT).contains(trimmedQuery)
          }
        matchesStatus && matchesQuery
      }

    return filtered
      .groupBy { it.book.publisher.ifBlank { Book.DEFAULT_PUBLISHER } }
      .entries
      .sortedBy { it.key.lowercase(Locale.ROOT) }
      .map { (publisherName, publisherBooks) ->
        val seriesNodes =
          publisherBooks
            .groupBy { it.book.series.trim() }
            .entries
            .sortedWith(
              compareBy<Map.Entry<String, List<BookWithProgress>>> { it.key.isBlank() }
                .thenBy { it.key.lowercase(Locale.ROOT) }
            )
            .map { (rawSeries, booksInSeries) ->
              val sortedBooks =
                booksInSeries.sortedWith(
                  compareBy<BookWithProgress> { it.book.seriesOrder == null }
                    .thenBy { it.book.seriesOrder ?: Double.MAX_VALUE }
                    .thenBy { it.book.title.lowercase(Locale.ROOT) }
                )
              SeriesNode(
                name = if (rawSeries.isBlank()) noSeriesLabel else rawSeries,
                isNoSeries = rawSeries.isBlank(),
                books = sortedBooks,
              )
            }

        PublisherNode(
          name = publisherName,
          seriesList = seriesNodes,
          totalBooks = publisherBooks.size,
        )
      }
  }
}
