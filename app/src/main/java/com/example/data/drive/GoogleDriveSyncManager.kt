package com.example.data.drive

import com.example.data.epub.EpubStorageManager
import com.example.data.local.Book
import com.example.data.local.BookDao
import com.example.data.local.BookFormat
import com.example.data.local.BookOwnership
import com.example.data.local.Chapter
import com.example.data.local.ChapterDao
import com.example.data.local.PreferencesStore
import com.example.data.local.Publisher
import com.example.data.local.PublisherDao
import com.example.data.local.ReadingStatus
import com.example.domain.model.BookmarkSide
import com.example.domain.model.HighlightColor
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderFontFamily
import com.example.domain.model.ReaderHighlight
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTextAlign
import com.example.domain.model.ReaderTheme
import com.squareup.moshi.Moshi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

sealed interface DriveSyncPhase {
  data object ListingCloud : DriveSyncPhase
  data object DownloadingSnapshot : DriveSyncPhase
  data class UploadingEpub(val current: Int, val total: Int, val title: String) : DriveSyncPhase
  data class DownloadingEpub(val current: Int, val total: Int, val title: String) : DriveSyncPhase
  data object UploadingSnapshot : DriveSyncPhase
}

/**
 * Coordinates full bi-directional synchronization of Biblioteca's library metadata, chapters,
 * reading progress, bookmarks, preferences, and EPUB binaries inside Google Drive's private
 * hidden appDataFolder.
 */
class GoogleDriveSyncManager(
  private val bookDao: BookDao,
  private val chapterDao: ChapterDao,
  private val publisherDao: PublisherDao,
  private val preferencesStore: PreferencesStore,
  private val epubStorage: EpubStorageManager,
  private val driveClient: GoogleDriveAppDataClient,
  private val moshi: Moshi = Moshi.Builder().build(),
) {

  private val snapshotAdapter = moshi.adapter(DriveLibrarySnapshot::class.java)

  suspend fun syncNow(
    accessToken: String,
    includeEpubs: Boolean,
    onProgress: (DriveSyncPhase) -> Unit = {},
  ): DriveSyncSummary =
    withContext(Dispatchers.IO) {
      val now = System.currentTimeMillis()

      // 1. List existing files in private appDataFolder
      onProgress(DriveSyncPhase.ListingCloud)
      val remoteFiles = driveClient.listAppDataFiles(accessToken)
      val remoteFilesByName = remoteFiles.associateBy { it.name }.toMutableMap()
      val snapshotFileEntry = remoteFilesByName[DriveLibrarySnapshot.SNAPSHOT_FILE_NAME]

      // 2. Download remote snapshot if it exists
      onProgress(DriveSyncPhase.DownloadingSnapshot)
      val remoteSnapshot: DriveLibrarySnapshot? =
        if (snapshotFileEntry != null) {
          val rawJson = driveClient.downloadJsonText(accessToken, snapshotFileEntry.id)
          runCatching { snapshotAdapter.fromJson(rawJson) }.getOrNull()
        } else {
          null
        }

      // 3. Build local snapshot + SHA-256 map of local EPUB files
      val localBooks = bookDao.getAllBooks()
      val localChaptersByBookId = chapterDao.getAllChapters().groupBy { it.bookId }
      val localPublishers = publisherDao.getAllPublishers().map { it.name }
      val localReaderSettings = preferencesStore.globalReaderSettings.first()
      val localEInk = preferencesStore.eInkMode.first()

      val localEpubFileBySha = mutableMapOf<String, Pair<String, File>>() // sha256 -> (bookTitle, File)
      val localSyncedBooks =
        localBooks.map { book ->
          val sha = epubStorage.computeSha256(book.epubLocalPath)
          val driveFileName = sha?.let { DriveSyncKeyUtil.driveEpubFileNameForSha256(it) }
          if (sha != null && !book.epubLocalPath.isNullOrBlank()) {
            val file = File(book.epubLocalPath)
            if (file.exists() && file.isFile) {
              localEpubFileBySha[sha] = book.title to file
            }
          }
          val chapters =
            localChaptersByBookId[book.id].orEmpty().sortedBy { it.position }.map { ch ->
              SyncedChapter(
                position = ch.position,
                title = ch.title,
                isDone = ch.isDone,
                epubHref = ch.epubHref,
                epubAnchor = ch.epubAnchor,
                epubSpineIndex = ch.epubSpineIndex,
              )
            }
          val bookmarks =
            preferencesStore.observeBookBookmarks(book.id).first().map { bm ->
              SyncedBookmark(
                id = bm.id,
                spineIndex = bm.spineIndex,
                pageIndex = bm.pageIndex,
                scrollOffsetY = bm.scrollOffsetY,
                side = bm.side.key,
                chapterTitle = bm.chapterTitle,
                createdAtMillis = bm.createdAtMillis,
              )
            }
          val highlights =
            preferencesStore.observeBookHighlights(book.id).first().map { hl ->
              SyncedHighlight(
                id = hl.id,
                spineIndex = hl.spineIndex,
                chapterTitle = hl.chapterTitle,
                quote = hl.quote,
                note = hl.note,
                color = hl.color.key,
                createdAtMillis = hl.createdAtMillis,
              )
            }
          SyncedBook(
            syncKey = DriveSyncKeyUtil.computeSyncKey(book.title, book.author, book.isbn),
            title = book.title,
            author = book.author,
            publisher = book.publisher,
            series = book.series,
            seriesOrder = book.seriesOrder,
            format = book.format.label,
            ownership = book.ownership.label,
            readingStatus = book.readingStatus.label,
            pages = book.pages,
            currentPage = book.currentPage,
            rating = book.rating,
            notes = book.notes,
            readDate = book.readDate,
            coverUrl = book.coverUrl,
            isbn = book.isbn,
            year = book.year,
            epubFileName = book.epubFileName,
            epubSha256 = sha,
            epubDriveFileName = driveFileName,
            epubLinkedAt = book.epubLinkedAt,
            lastReadPosition = book.lastReadPosition,
            chapters = chapters,
            bookmarks = bookmarks,
            highlights = highlights,
          )
        }

      val localSnapshot =
        DriveLibrarySnapshot(
          schemaVersion = DriveLibrarySnapshot.CURRENT_SCHEMA_VERSION,
          updatedAtMillis = now,
          publishers = localPublishers,
          books = localSyncedBooks,
          globalReaderSettings = localReaderSettings.toSynced(),
          eInkMode = localEInk,
        )

      // 4. Bi-directional merge
      val merged = DriveSyncMerger.mergeSnapshots(localSnapshot, remoteSnapshot, now)

      // 5. Upload any missing EPUB binaries from this device to Drive appDataFolder
      var uploadedEpubs = 0
      if (includeEpubs) {
        val toUpload =
          localEpubFileBySha.entries.filter { (sha, _) ->
            val targetName = DriveSyncKeyUtil.driveEpubFileNameForSha256(sha)
            !remoteFilesByName.containsKey(targetName)
          }
        toUpload.forEachIndexed { idx, (sha, pair) ->
          val (bookTitle, file) = pair
          val targetName = DriveSyncKeyUtil.driveEpubFileNameForSha256(sha)
          onProgress(DriveSyncPhase.UploadingEpub(idx + 1, toUpload.size, bookTitle))
          val uploadedId =
            driveClient.uploadBinaryFileResumable(
              accessToken = accessToken,
              fileName = targetName,
              mimeType = "application/epub+zip",
              file = file,
            )
          remoteFilesByName[targetName] = DriveFileEntry(id = uploadedId, name = targetName)
          uploadedEpubs++
        }
      }

      // 6. Apply merged publishers, books, chapters, bookmarks, and download missing EPUBs locally
      merged.publishers.forEach { pubName ->
        publisherDao.insertPublisherIgnore(Publisher(pubName))
      }

      val existingBooksBySyncKey =
        localBooks.associateBy { DriveSyncKeyUtil.computeSyncKey(it.title, it.author, it.isbn) }

      val pendingDownloads = mutableListOf<Triple<Long, SyncedBook, DriveFileEntry>>()

      for (synced in merged.books) {
        publisherDao.insertPublisherIgnore(Publisher(synced.publisher))
        val existing = existingBooksBySyncKey[synced.syncKey]
        val entity =
          Book(
            id = existing?.id ?: 0L,
            title = synced.title,
            author = synced.author,
            publisher = synced.publisher,
            series = synced.series,
            seriesOrder = synced.seriesOrder,
            format = BookFormat.fromLabel(synced.format),
            ownership = BookOwnership.fromLabel(synced.ownership),
            readingStatus = ReadingStatus.fromLabel(synced.readingStatus),
            pages = synced.pages,
            currentPage = synced.currentPage,
            rating = synced.rating,
            notes = synced.notes,
            readDate = synced.readDate,
            coverUrl = synced.coverUrl,
            isbn = synced.isbn,
            year = synced.year,
            epubFileName = existing?.epubFileName ?: synced.epubFileName,
            epubLocalPath = existing?.epubLocalPath,
            epubLinkedAt = existing?.epubLinkedAt ?: synced.epubLinkedAt,
            lastReadPosition = synced.lastReadPosition,
          )

        val localBookId =
          if (existing == null) {
            bookDao.insertBook(entity)
          } else {
            bookDao.updateBook(entity)
            existing.id
          }

        if (synced.chapters.isNotEmpty()) {
          val chapterEntities =
            synced.chapters.mapIndexed { idx, ch ->
              Chapter(
                bookId = localBookId,
                position = idx + 1,
                title = ch.title,
                isDone = ch.isDone,
                epubHref = ch.epubHref,
                epubAnchor = ch.epubAnchor,
                epubSpineIndex = ch.epubSpineIndex,
              )
            }
          chapterDao.replaceChaptersForBook(localBookId, chapterEntities)
        }

        if (synced.bookmarks.isNotEmpty()) {
          val restoredBookmarks =
            synced.bookmarks.map { bm ->
              ReaderBookmark(
                id = bm.id,
                spineIndex = bm.spineIndex,
                pageIndex = bm.pageIndex,
                scrollOffsetY = bm.scrollOffsetY,
                side = BookmarkSide.fromKey(bm.side),
                chapterTitle = bm.chapterTitle,
                createdAtMillis = bm.createdAtMillis,
              )
            }
          preferencesStore.saveBookBookmarks(localBookId, restoredBookmarks)
        }

        if (synced.highlights.isNotEmpty()) {
          val restoredHighlights =
            synced.highlights.map { hl ->
              ReaderHighlight(
                id = hl.id,
                spineIndex = hl.spineIndex,
                chapterTitle = hl.chapterTitle,
                quote = hl.quote,
                note = hl.note,
                color = HighlightColor.fromKey(hl.color),
                createdAtMillis = hl.createdAtMillis,
              )
            }
          preferencesStore.saveBookHighlights(localBookId, restoredHighlights)
        }

        // Queue EPUB binary download if this book has an EPUB in Drive that isn't present locally
        if (includeEpubs && DriveSyncKeyUtil.isSafeDriveEpubName(synced.epubDriveFileName)) {
          val remoteEntry = remoteFilesByName[synced.epubDriveFileName]
          if (remoteEntry != null) {
            val existingPath = existing?.epubLocalPath
            val currentLocalSha = epubStorage.computeSha256(existingPath)
            val needsDownload =
              existingPath.isNullOrBlank() ||
                !File(existingPath).exists() ||
                (synced.epubSha256 != null && currentLocalSha != synced.epubSha256)
            if (needsDownload) {
              pendingDownloads += Triple(localBookId, synced, remoteEntry)
            }
          }
        }
      }

      var downloadedEpubs = 0
      pendingDownloads.forEachIndexed { idx, (localBookId, synced, remoteEntry) ->
        onProgress(DriveSyncPhase.DownloadingEpub(idx + 1, pendingDownloads.size, synced.title))
        val tempFile = epubStorage.createTempDownloadFile(localBookId)
        try {
          driveClient.downloadBinaryFile(
            accessToken = accessToken,
            fileId = remoteEntry.id,
            destinationTempFile = tempFile,
          )
          val installedPath = epubStorage.installTempEpub(localBookId, tempFile)
          bookDao.updateEpubMetadata(
            bookId = localBookId,
            fileName = synced.epubFileName ?: "${synced.title}.epub",
            localPath = installedPath,
            linkedAt = synced.epubLinkedAt ?: now,
          )
          downloadedEpubs++
        } finally {
          if (tempFile.exists()) tempFile.delete()
        }
      }

      // Sync global reader settings if remote was newer
      if (remoteSnapshot != null && remoteSnapshot.updatedAtMillis > localSnapshot.updatedAtMillis) {
        merged.globalReaderSettings?.let {
          preferencesStore.saveGlobalReaderSettings(it.toDomain())
        }
        merged.eInkMode?.let {
          preferencesStore.setEInkMode(it)
        }
      }

      // 7. Upload the unified merged snapshot JSON back to Drive appDataFolder
      onProgress(DriveSyncPhase.UploadingSnapshot)
      val finalJson = snapshotAdapter.toJson(merged)
      driveClient.uploadJsonFile(
        accessToken = accessToken,
        fileName = DriveLibrarySnapshot.SNAPSHOT_FILE_NAME,
        jsonContent = finalJson,
        existingFileId = snapshotFileEntry?.id,
      )

      preferencesStore.recordDriveSyncSuccess(now)

      DriveSyncSummary(
        totalBooks = merged.books.size,
        uploadedEpubs = uploadedEpubs,
        downloadedEpubs = downloadedEpubs,
        syncedAtMillis = now,
      )
    }

  private fun ReaderSettings.toSynced() =
    SyncedReaderSettings(
      fontSizeSp = fontSizeSp,
      lineHeight = lineHeight,
      horizontalMarginDp = horizontalMarginDp,
      theme = theme.key,
      navigationMode = navigationMode.key,
      fontFamily = fontFamily.key,
      textAlign = textAlign.key,
      brightness = brightness,
      keepScreenOn = keepScreenOn,
      twoPageLandscape = twoPageLandscape,
    )

  private fun SyncedReaderSettings.toDomain() =
    ReaderSettings(
      fontSizeSp = fontSizeSp.coerceIn(12f, 34f),
      lineHeight = lineHeight.coerceIn(1.2f, 2.4f),
      horizontalMarginDp = horizontalMarginDp.coerceIn(8, 48),
      theme = ReaderTheme.fromKey(theme),
      navigationMode = ReaderNavigationMode.fromKey(navigationMode),
      fontFamily = ReaderFontFamily.fromKey(fontFamily),
      textAlign = ReaderTextAlign.fromKey(textAlign),
      brightness = if (brightness < 0f) -1f else brightness.coerceIn(0.05f, 1f),
      keepScreenOn = keepScreenOn,
      twoPageLandscape = twoPageLandscape,
    )
}
