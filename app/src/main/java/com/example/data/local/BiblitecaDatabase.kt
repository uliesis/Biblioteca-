package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [Book::class, Chapter::class, Publisher::class],
  version = 2,
  exportSchema = false,
)
@TypeConverters(BiblitecaTypeConverters::class)
abstract class BiblitecaDatabase : RoomDatabase() {
  abstract fun bookDao(): BookDao
  abstract fun chapterDao(): ChapterDao
  abstract fun publisherDao(): PublisherDao

  companion object {
    const val DB_NAME = "bibliteca.db"

    /**
     * Migrates schema v1 (books/chapters without EPUB metadata) to v2 (full EPUB fields + index).
     */
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE books ADD COLUMN epubFileName TEXT")
          db.execSQL("ALTER TABLE books ADD COLUMN epubLocalPath TEXT")
          db.execSQL("ALTER TABLE books ADD COLUMN epubLinkedAt INTEGER")
          db.execSQL("ALTER TABLE books ADD COLUMN lastReadPosition TEXT")
          db.execSQL("ALTER TABLE chapters ADD COLUMN epubHref TEXT")
          db.execSQL("ALTER TABLE chapters ADD COLUMN epubAnchor TEXT")
          db.execSQL("ALTER TABLE chapters ADD COLUMN epubSpineIndex INTEGER")
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_chapters_bookId ON chapters(bookId)"
          )
        }
      }

    @Volatile private var instance: BiblitecaDatabase? = null

    fun getInstance(context: Context): BiblitecaDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                BiblitecaDatabase::class.java,
                DB_NAME,
              )
              .addMigrations(MIGRATION_1_2)
              .addCallback(
                object : Callback() {
                  override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execSQL("PRAGMA foreign_keys = ON;")
                  }
                }
              )
              .build()
              .also { instance = it }
        }
  }
}
