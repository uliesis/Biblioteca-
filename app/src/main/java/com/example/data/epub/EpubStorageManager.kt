package com.example.data.epub

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copies SAF-picked EPUB files into private internal storage at files/epubs/<bookId>.epub.
 * Never depends on the original content:// URI after import.
 */
class EpubStorageManager(private val context: Context) {

  private val epubDir: File
    get() = File(context.filesDir, "epubs").apply { if (!exists()) mkdirs() }

  fun targetFileFor(bookId: Long): File = File(epubDir, "$bookId.epub")

  suspend fun copyFromUri(bookId: Long, uri: Uri): ImportedEpubFile =
    withContext(Dispatchers.IO) {
      val displayName = resolveDisplayName(uri) ?: "book_$bookId.epub"
      val destination = targetFileFor(bookId)
      val tempFile = File(epubDir, "$bookId.epub.tmp")
      context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(tempFile).use { output -> input.copyTo(output) }
      } ?: error("Cannot open EPUB stream from URI")
      if (destination.exists()) destination.delete()
      if (!tempFile.renameTo(destination)) {
        tempFile.copyTo(destination, overwrite = true)
        tempFile.delete()
      }
      ImportedEpubFile(
        originalFileName = displayName,
        localPath = destination.absolutePath,
        linkedAtMillis = System.currentTimeMillis(),
      )
    }

  suspend fun deleteLocalEpub(localPath: String?) {
    withContext(Dispatchers.IO) {
      if (!localPath.isNullOrBlank()) {
        runCatching { File(localPath).takeIf { it.exists() }?.delete() }
      }
    }
  }

  fun createTempDownloadFile(bookId: Long): File =
    File(epubDir, "sync_dl_${bookId}_${System.nanoTime()}.epub.tmp")

  /**
   * Atomically moves a downloaded temporary EPUB file into the confined private epubs/ directory
   * for [bookId], verifying canonical path confinement.
   */
  suspend fun installTempEpub(bookId: Long, tempFile: File): String =
    withContext(Dispatchers.IO) {
      val baseCanonical = epubDir.canonicalPath
      val destination = targetFileFor(bookId)
      val destCanonical = destination.canonicalPath
      require(destCanonical.startsWith(baseCanonical + File.separator)) {
        "Refusing EPUB write outside confined storage directory"
      }
      if (destination.exists()) destination.delete()
      if (!tempFile.renameTo(destination)) {
        tempFile.copyTo(destination, overwrite = true)
        tempFile.delete()
      }
      destination.absolutePath
    }

  suspend fun computeSha256(localPath: String?): String? =
    withContext(Dispatchers.IO) {
      if (localPath.isNullOrBlank()) return@withContext null
      val file = File(localPath)
      if (!file.exists() || !file.isFile) return@withContext null
      runCatching {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
          val buf = ByteArray(32 * 1024)
          while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            digest.update(buf, 0, read)
          }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
      }.getOrNull()
    }

  private fun resolveDisplayName(uri: Uri): String? =
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx) else null
          } else null
        }
    }.getOrNull()
}

data class ImportedEpubFile(
  val originalFileName: String,
  val localPath: String,
  val linkedAtMillis: Long,
)
