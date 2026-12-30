package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BiblitecaDatabase
import com.example.data.local.Book
import com.example.data.local.Chapter
import com.example.data.local.Publisher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BiblitecaDatabaseTest {

  private lateinit var context: Context
  private lateinit var db: BiblitecaDatabase

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, BiblitecaDatabase::class.java)
        .allowMainThreadQueries()
        .addCallback(
          object : androidx.room.RoomDatabase.Callback() {
            override fun onOpen(database: SupportSQLiteDatabase) {
              super.onOpen(database)
              database.execSQL("PRAGMA foreign_keys = ON;")
            }
          }
        )
        .build()
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `deleting book cascades delete to its chapters`() = runTest {
    val bookId = db.bookDao().insertBook(Book(title = "El Aleph", publisher = "Sur"))
    db.chapterDao().insertChapters(
      listOf(
        Chapter(bookId = bookId, position = 1, title = "El inmortal"),
        Chapter(bookId = bookId, position = 2, title = "El Aleph"),
      )
    )
    assertEquals(2, db.chapterDao().getChaptersForBook(bookId).size)

    db.bookDao().deleteBookById(bookId)

    assertTrue(db.chapterDao().getChaptersForBook(bookId).isEmpty())
  }

  @Test
  fun `renaming publisher updates books and deleting publisher keeps books intact`() = runTest {
    db.publisherDao().insertPublisherIgnore(Publisher("Alfaguara"))
    val id = db.bookDao().insertBook(Book(title = "La ciudad y los perros", publisher = "Alfaguara"))

    db.publisherDao().renamePublisher("Alfaguara", "Planeta", db.bookDao())
    assertEquals("Planeta", db.bookDao().getBookById(id)?.publisher)

    db.publisherDao().deletePublisherByName("Planeta")
    assertEquals("Planeta", db.bookDao().getBookById(id)?.publisher)
    assertTrue(db.publisherDao().observeAllPublishers().first().isEmpty())
  }

  @Test
  fun `migration 1 to 2 adds epub columns and preserves existing rows`() {
    val dbName = "migration_test.db"
    context.deleteDatabase(dbName)

    val helper =
      FrameworkSQLiteOpenHelperFactory()
        .create(
          SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(
              object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(sqlite: SupportSQLiteDatabase) {
                  sqlite.execSQL(
                    """
                    CREATE TABLE books (
                      id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      title TEXT NOT NULL,
                      author TEXT NOT NULL,
                      publisher TEXT NOT NULL,
                      series TEXT NOT NULL,
                      seriesOrder REAL,
                      format TEXT NOT NULL,
                      ownership TEXT NOT NULL,
                      readingStatus TEXT NOT NULL,
                      pages INTEGER,
                      currentPage INTEGER NOT NULL,
                      rating REAL,
                      notes TEXT NOT NULL,
                      readDate TEXT,
                      coverUrl TEXT NOT NULL,
                      isbn TEXT NOT NULL,
                      year INTEGER
                    )
                    """.trimIndent()
                  )
                  sqlite.execSQL(
                    """
                    CREATE TABLE chapters (
                      id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      bookId INTEGER NOT NULL,
                      position INTEGER NOT NULL,
                      title TEXT NOT NULL,
                      isDone INTEGER NOT NULL,
                      FOREIGN KEY(bookId) REFERENCES books(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                  )
                  sqlite.execSQL(
                    "CREATE TABLE publishers (name TEXT NOT NULL PRIMARY KEY)"
                  )
                  sqlite.execSQL(
                    """
                    INSERT INTO books (title, author, publisher, series, format, ownership, readingStatus, currentPage, notes, coverUrl, isbn)
                    VALUES ('Pedro Páramo', 'Juan Rulfo', 'RM', '', 'Tapa blanda', 'tengo', 'leyendo', 12, '', '', '')
                    """.trimIndent()
                  )
                  sqlite.execSQL(
                    "INSERT INTO chapters (bookId, position, title, isDone) VALUES (1, 1, 'Parte 1', 1)"
                  )
                }

                override fun onUpgrade(
                  sqlite: SupportSQLiteDatabase,
                  oldVersion: Int,
                  newVersion: Int,
                ) = Unit
              }
            )
            .build()
        )

    // Create v1 database file and close
    helper.writableDatabase.close()

    // Re-open with Room and apply MIGRATION_1_2
    val migrated =
      Room.databaseBuilder(context, BiblitecaDatabase::class.java, dbName)
        .addMigrations(BiblitecaDatabase.MIGRATION_1_2)
        .allowMainThreadQueries()
        .build()

    try {
      val sqlite = migrated.openHelper.writableDatabase
      val bookCursor = sqlite.query("SELECT title, epubFileName, lastReadPosition FROM books")
      assertTrue(bookCursor.moveToFirst())
      assertEquals("Pedro Páramo", bookCursor.getString(0))
      assertTrue(bookCursor.isNull(1))
      assertTrue(bookCursor.isNull(2))
      bookCursor.close()

      val chCursor = sqlite.query("SELECT title, isDone, epubHref, epubSpineIndex FROM chapters")
      assertTrue(chCursor.moveToFirst())
      assertEquals("Parte 1", chCursor.getString(0))
      assertEquals(1, chCursor.getInt(1))
      assertTrue(chCursor.isNull(2))
      assertTrue(chCursor.isNull(3))
      chCursor.close()
    } finally {
      migrated.close()
      context.deleteDatabase(dbName)
    }
  }
}
