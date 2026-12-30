package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
  @Query("SELECT * FROM books ORDER BY title COLLATE NOCASE ASC")
  fun observeAllBooks(): Flow<List<Book>>

  @Query("SELECT * FROM books ORDER BY title COLLATE NOCASE ASC")
  suspend fun getAllBooks(): List<Book>

  @Query("SELECT * FROM books WHERE id = :bookId")
  fun observeBookById(bookId: Long): Flow<Book?>

  @Query("SELECT * FROM books WHERE id = :bookId")
  suspend fun getBookById(bookId: Long): Book?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBook(book: Book): Long

  @Update
  suspend fun updateBook(book: Book)

  @Query("DELETE FROM books WHERE id = :bookId")
  suspend fun deleteBookById(bookId: Long)

  @Query("UPDATE books SET publisher = :newName WHERE publisher = :oldName")
  suspend fun renamePublisherInBooks(oldName: String, newName: String)

  @Query("UPDATE books SET lastReadPosition = :positionJson WHERE id = :bookId")
  suspend fun updateLastReadPosition(bookId: Long, positionJson: String?)

  @Query(
    "UPDATE books SET epubFileName = :fileName, epubLocalPath = :localPath, epubLinkedAt = :linkedAt WHERE id = :bookId"
  )
  suspend fun updateEpubMetadata(
    bookId: Long,
    fileName: String?,
    localPath: String?,
    linkedAt: Long?,
  )
}

@Dao
interface ChapterDao {
  @Query("SELECT * FROM chapters ORDER BY bookId ASC, position ASC")
  fun observeAllChapters(): Flow<List<Chapter>>

  @Query("SELECT * FROM chapters ORDER BY bookId ASC, position ASC")
  suspend fun getAllChapters(): List<Chapter>

  @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY position ASC")
  fun observeChaptersForBook(bookId: Long): Flow<List<Chapter>>

  @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY position ASC")
  suspend fun getChaptersForBook(bookId: Long): List<Chapter>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertChapter(chapter: Chapter): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertChapters(chapters: List<Chapter>)

  @Update
  suspend fun updateChapter(chapter: Chapter)

  @Update
  suspend fun updateChapters(chapters: List<Chapter>)

  @Delete
  suspend fun deleteChapter(chapter: Chapter)

  @Query("DELETE FROM chapters WHERE bookId = :bookId")
  suspend fun deleteChaptersForBook(bookId: Long)

  @Transaction
  suspend fun replaceChaptersForBook(bookId: Long, newChapters: List<Chapter>) {
    deleteChaptersForBook(bookId)
    if (newChapters.isNotEmpty()) {
      insertChapters(newChapters.mapIndexed { idx, ch -> ch.copy(bookId = bookId, position = idx + 1) })
    }
  }
}

@Dao
interface PublisherDao {
  @Query(
    """
    SELECT p.name AS name, COUNT(b.id) AS bookCount
    FROM publishers p
    LEFT JOIN books b ON b.publisher = p.name
    GROUP BY p.name
    ORDER BY p.name COLLATE NOCASE ASC
    """
  )
  fun observePublishersWithCount(): Flow<List<PublisherWithCount>>

  @Query("SELECT * FROM publishers ORDER BY name COLLATE NOCASE ASC")
  fun observeAllPublishers(): Flow<List<Publisher>>

  @Query("SELECT * FROM publishers ORDER BY name COLLATE NOCASE ASC")
  suspend fun getAllPublishers(): List<Publisher>

  @Query("SELECT * FROM publishers WHERE name = :name")
  suspend fun getPublisherByName(name: String): Publisher?

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertPublisherIgnore(publisher: Publisher): Long

  @Query("DELETE FROM publishers WHERE name = :name")
  suspend fun deletePublisherByName(name: String)

  @Transaction
  suspend fun renamePublisher(oldName: String, newName: String, bookDao: BookDao) {
    insertPublisherIgnore(Publisher(newName))
    bookDao.renamePublisherInBooks(oldName, newName)
    if (oldName != newName) {
      deletePublisherByName(oldName)
    }
  }
}
