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
