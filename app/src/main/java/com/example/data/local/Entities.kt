package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class Book(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val title: String,
  val author: String = "",
  val publisher: String = DEFAULT_PUBLISHER,
  val series: String = "",
  val seriesOrder: Double? = null,
  val format: BookFormat = BookFormat.DIGITAL,
  val ownership: BookOwnership = BookOwnership.TENGO,
  val readingStatus: ReadingStatus = ReadingStatus.PENDIENTE,
  val pages: Int? = null,
  val currentPage: Int = 0,
  val rating: Float? = null,
  val notes: String = "",
  val readDate: String? = null,
  val coverUrl: String = "",
  val isbn: String = "",
  val year: Int? = null,
  val epubFileName: String? = null,
  val epubLocalPath: String? = null,
  val epubLinkedAt: Long? = null,
  val lastReadPosition: String? = null,
) {
  companion object {
    const val DEFAULT_PUBLISHER = "Otra"
    const val MAX_TITLE = 300
    const val MAX_AUTHOR = 200
    const val MAX_PUBLISHER = 120
    const val MAX_SERIES = 200
    const val MAX_NOTES = 20000
    const val MAX_ISBN = 20
  }
}

@Entity(
  tableName = "chapters",
  foreignKeys = [
    ForeignKey(
      entity = Book::class,
      parentColumns = ["id"],
      childColumns = ["bookId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["bookId"])],
)
data class Chapter(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val bookId: Long,
  val position: Int,
  val title: String,
  val isDone: Boolean = false,
  val epubHref: String? = null,
  val epubAnchor: String? = null,
  val epubSpineIndex: Int? = null,
) {
  companion object {
    const val MAX_TITLE = 300
  }
}

@Entity(tableName = "publishers")
data class Publisher(
  @PrimaryKey val name: String,
)

data class PublisherWithCount(
  @ColumnInfo(name = "name") val name: String,
  @ColumnInfo(name = "bookCount") val bookCount: Int,
)
