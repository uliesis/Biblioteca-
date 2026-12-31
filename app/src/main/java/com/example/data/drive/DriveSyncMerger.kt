package com.example.data.drive

import com.example.data.local.Book
import com.example.data.local.Chapter
import com.example.data.local.ReadingStatus

/**
 * Pure, deterministic bi-directional merge engine for combining a local Biblioteca library
 * snapshot with a remote Google Drive appDataFolder snapshot.
 */
object DriveSyncMerger {

  fun mergeSnapshots(
    local: DriveLibrarySnapshot,
    remote: DriveLibrarySnapshot?,
    nowMillis: Long,
  ): DriveLibrarySnapshot {
    if (remote == null) {
      return local.copy(updatedAtMillis = nowMillis)
    }

    val remoteIsNewer = remote.updatedAtMillis > local.updatedAtMillis

    // 1. Union publishers (sanitized & deduplicated case-insensitively)
    val publishersMap = linkedMapOf<String, String>()
    (local.publishers + remote.publishers).forEach { raw ->
      val clean = raw.trim().take(Book.MAX_PUBLISHER)
      if (clean.isNotEmpty()) {
        val key = clean.lowercase()
        if (!publishersMap.containsKey(key)) {
          publishersMap[key] = clean
        }
      }
    }

    // 2. Merge books keyed by deterministic syncKey
    val localByKey = local.books.associateBy { it.syncKey }
    val remoteByKey = remote.books.associateBy { it.syncKey }
    val allKeys = (localByKey.keys + remoteByKey.keys).toList()

    val mergedBooks =
      allKeys.map { key ->
        val localBook = localByKey[key]
        val remoteBook = remoteByKey[key]
        when {
          localBook != null && remoteBook == null -> sanitizeBook(localBook)
          localBook == null && remoteBook != null -> sanitizeBook(remoteBook)
          else -> mergeBookPair(localBook!!, remoteBook!!, remoteIsNewer)
        }
      }.sortedBy { it.title.lowercase() }

    val mergedReaderSettings =
      if (remoteIsNewer) {
        remote.globalReaderSettings ?: local.globalReaderSettings
      } else {
        local.globalReaderSettings ?: remote.globalReaderSettings
      }

    val mergedEInk =
      if (remoteIsNewer) {
        remote.eInkMode ?: local.eInkMode
      } else {
        local.eInkMode ?: remote.eInkMode
      }

    return DriveLibrarySnapshot(
      schemaVersion = DriveLibrarySnapshot.CURRENT_SCHEMA_VERSION,
      updatedAtMillis = nowMillis,
      publishers = publishersMap.values.sortedBy { it.lowercase() },
      books = mergedBooks,
      globalReaderSettings = mergedReaderSettings,
      eInkMode = mergedEInk,
    )
  }

  private fun mergeBookPair(
    local: SyncedBook,
    remote: SyncedBook,
    remoteIsNewer: Boolean,
  ): SyncedBook {
    val primary = if (remoteIsNewer) remote else local
    val secondary = if (remoteIsNewer) local else remote

    val mergedPages = primary.pages ?: secondary.pages
    val maxPage = maxOf(local.currentPage, remote.currentPage).coerceAtLeast(0)
    val clampedCurrentPage = if (mergedPages != null && mergedPages > 0) maxPage.coerceAtMost(mergedPages) else maxPage

    val mergedChapters = mergeChapters(local.chapters, remote.chapters, remoteIsNewer)
    val mergedBookmarks = mergeBookmarks(local.bookmarks, remote.bookmarks)
    val mergedHighlights = mergeHighlights(local.highlights, remote.highlights)

    // Choose richer EPUB link (prefer newer epubLinkedAt if both have an EPUB)
    val localHasEpub = !local.epubSha256.isNullOrBlank() || DriveSyncKeyUtil.isSafeDriveEpubName(local.epubDriveFileName)
    val remoteHasEpub = !remote.epubSha256.isNullOrBlank() || DriveSyncKeyUtil.isSafeDriveEpubName(remote.epubDriveFileName)
    val epubSource =
      when {
        localHasEpub && !remoteHasEpub -> local
        remoteHasEpub && !localHasEpub -> remote
        localHasEpub && remoteHasEpub ->
          if ((remote.epubLinkedAt ?: 0L) > (local.epubLinkedAt ?: 0L)) remote else local
        else -> primary
      }

    val mergedStatus =
      if (local.readingStatus.equals(ReadingStatus.LEIDO.label, ignoreCase = true) ||
        remote.readingStatus.equals(ReadingStatus.LEIDO.label, ignoreCase = true)
      ) {
        ReadingStatus.LEIDO.label
      } else {
        primary.readingStatus
      }

    return sanitizeBook(
      SyncedBook(
        syncKey = local.syncKey,
        title = primary.title.ifBlank { secondary.title },
        author = primary.author.ifBlank { secondary.author },
        publisher =
          primary.publisher.takeIf { it.isNotBlank() && it != Book.DEFAULT_PUBLISHER }
            ?: secondary.publisher.ifBlank { Book.DEFAULT_PUBLISHER },
        series = primary.series.ifBlank { secondary.series },
        seriesOrder = primary.seriesOrder ?: secondary.seriesOrder,
        format = primary.format.ifBlank { secondary.format },
        ownership = primary.ownership.ifBlank { secondary.ownership },
        readingStatus = mergedStatus,
        pages = mergedPages,
        currentPage = clampedCurrentPage,
        rating = primary.rating ?: secondary.rating,
        notes = primary.notes.ifBlank { secondary.notes },
        readDate = primary.readDate?.takeIf { it.isNotBlank() } ?: secondary.readDate,
        coverUrl =
          DriveSyncKeyUtil.sanitizeCoverUrl(primary.coverUrl).ifBlank {
            DriveSyncKeyUtil.sanitizeCoverUrl(secondary.coverUrl)
          },
        isbn = primary.isbn.ifBlank { secondary.isbn },
        year = primary.year ?: secondary.year,
        epubFileName = epubSource.epubFileName,
        epubSha256 = epubSource.epubSha256,
        epubDriveFileName = epubSource.epubDriveFileName,
        epubLinkedAt = epubSource.epubLinkedAt,
        lastReadPosition = primary.lastReadPosition ?: secondary.lastReadPosition,
        chapters = mergedChapters,
        bookmarks = mergedBookmarks,
        highlights = mergedHighlights,
      )
    )
  }

  private fun mergeChapters(
    local: List<SyncedChapter>,
    remote: List<SyncedChapter>,
    remoteIsNewer: Boolean,
  ): List<SyncedChapter> {
    if (local.isEmpty()) return remote.mapIndexed { idx, ch -> ch.copy(position = idx + 1) }
    if (remote.isEmpty()) return local.mapIndexed { idx, ch -> ch.copy(position = idx + 1) }

    val base = if (remoteIsNewer) remote else local
    val other = if (remoteIsNewer) local else remote
    val otherByTitle = other.associateBy { it.title.trim().lowercase() }
    val baseTitles = base.map { it.title.trim().lowercase() }.toSet()

    val merged =
      base.map { ch ->
        val match = otherByTitle[ch.title.trim().lowercase()]
        if (match != null) {
          ch.copy(
            isDone = ch.isDone || match.isDone,
            epubHref = ch.epubHref ?: match.epubHref,
            epubAnchor = ch.epubAnchor ?: match.epubAnchor,
            epubSpineIndex = ch.epubSpineIndex ?: match.epubSpineIndex,
          )
        } else {
          ch
        }
      }.toMutableList()

    // Append any chapters that only existed in the other list
    other.forEach { ch ->
      if (ch.title.trim().lowercase() !in baseTitles) {
        merged += ch
      }
    }

    return merged.mapIndexed { idx, ch ->
      ch.copy(
        position = idx + 1,
        title = ch.title.trim().take(Chapter.MAX_TITLE),
      )
    }
  }

  private fun mergeBookmarks(
    local: List<SyncedBookmark>,
    remote: List<SyncedBookmark>,
  ): List<SyncedBookmark> {
    val dedup = linkedMapOf<String, SyncedBookmark>()
    (local + remote).forEach { bm ->
      val key = "${bm.spineIndex}|${bm.pageIndex}|${bm.scrollOffsetY}|${bm.side}"
      val existing = dedup[key]
      if (existing == null || bm.createdAtMillis > existing.createdAtMillis) {
        dedup[key] = bm
      }
    }
    return dedup.values.sortedWith(
      compareBy<SyncedBookmark> { it.spineIndex }
        .thenBy { it.pageIndex }
        .thenBy { it.scrollOffsetY }
    )
  }

  private fun mergeHighlights(
    local: List<SyncedHighlight>,
    remote: List<SyncedHighlight>,
  ): List<SyncedHighlight> {
    val dedup = linkedMapOf<String, SyncedHighlight>()
    (local + remote).forEach { hl ->
      val key = "${hl.spineIndex}|${hl.quote.trim().lowercase()}"
      val existing = dedup[key]
      if (existing == null || hl.createdAtMillis > existing.createdAtMillis) {
        dedup[key] =
          if (existing != null && hl.note.isBlank() && existing.note.isNotBlank()) {
            hl.copy(note = existing.note)
          } else {
            hl
          }
      }
    }
    return dedup.values.sortedWith(
      compareBy<SyncedHighlight> { it.spineIndex }.thenByDescending { it.createdAtMillis }
    )
  }

  private fun sanitizeBook(book: SyncedBook): SyncedBook {
    val validDriveName =
      book.epubDriveFileName?.takeIf { DriveSyncKeyUtil.isSafeDriveEpubName(it) }
    val cleanSha =
      book.epubSha256?.lowercase()?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    return book.copy(
      title = book.title.trim().take(Book.MAX_TITLE).ifBlank { "Sin título" },
      author = book.author.trim().take(Book.MAX_AUTHOR),
      publisher = book.publisher.trim().take(Book.MAX_PUBLISHER).ifBlank { Book.DEFAULT_PUBLISHER },
      series = book.series.trim().take(Book.MAX_SERIES),
      notes = book.notes.take(Book.MAX_NOTES),
      isbn = book.isbn.trim().take(Book.MAX_ISBN),
      coverUrl = DriveSyncKeyUtil.sanitizeCoverUrl(book.coverUrl),
      currentPage = book.currentPage.coerceAtLeast(0),
      rating = book.rating?.coerceIn(0f, 5f),
      epubSha256 = cleanSha,
      epubDriveFileName = validDriveName ?: cleanSha?.let { DriveSyncKeyUtil.driveEpubFileNameForSha256(it) },
    )
  }
}
