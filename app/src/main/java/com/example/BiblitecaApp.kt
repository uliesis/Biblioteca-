package com.example

import android.app.Application
import com.example.data.drive.GoogleDriveAppDataClient
import com.example.data.drive.GoogleDriveAuthManager
import com.example.data.drive.GoogleDriveSyncManager
import com.example.data.epub.EpubParser
import com.example.data.epub.EpubStorageManager
import com.example.data.local.BiblitecaDatabase
import com.example.data.local.PreferencesStore
import com.example.data.remote.ChapterWebSearchDataSource
import com.example.data.remote.OpenLibraryClient
import com.example.data.repository.LibraryRepository
import com.example.domain.usecase.BookProgressUseCase
import com.example.domain.usecase.ChapterSyncUseCase
import com.example.domain.usecase.CollectionTreeUseCase

class AppContainer(app: Application) {
  private val database by lazy { BiblitecaDatabase.getInstance(app) }
  private val openLibraryApi by lazy { OpenLibraryClient.create() }
  private val chapterWebSearch by lazy { ChapterWebSearchDataSource(openLibraryApi) }
  private val epubParser by lazy { EpubParser() }
  private val epubStorage by lazy { EpubStorageManager(app) }
  val preferencesStore by lazy { PreferencesStore(app) }
  val progressUseCase by lazy { BookProgressUseCase() }
  val chapterSyncUseCase by lazy { ChapterSyncUseCase() }
  val collectionTreeUseCase by lazy { CollectionTreeUseCase() }

  val driveAuthManager by lazy { GoogleDriveAuthManager() }
  private val driveAppDataClient by lazy { GoogleDriveAppDataClient() }
  val driveSyncManager by lazy {
    GoogleDriveSyncManager(
      bookDao = database.bookDao(),
      chapterDao = database.chapterDao(),
      publisherDao = database.publisherDao(),
      preferencesStore = preferencesStore,
      epubStorage = epubStorage,
      driveClient = driveAppDataClient,
    )
  }

  val repository by lazy {
    LibraryRepository(
      bookDao = database.bookDao(),
      chapterDao = database.chapterDao(),
      publisherDao = database.publisherDao(),
      openLibraryApi = openLibraryApi,
      chapterWebSearch = chapterWebSearch,
      epubParser = epubParser,
      epubStorage = epubStorage,
      preferencesStore = preferencesStore,
      progressUseCase = progressUseCase,
      chapterSyncUseCase = chapterSyncUseCase,
    )
  }
}

class BiblitecaApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }
}
