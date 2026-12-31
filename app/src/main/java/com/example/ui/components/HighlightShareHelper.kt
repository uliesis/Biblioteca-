package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent

/**
 * Formats a book highlight and optional personal note into clean plain text ready for sharing
 * to any social network or messaging app via Android's native share sheet.
 */
fun formatHighlightShareText(
  quote: String,
  note: String = "",
  bookTitle: String = "",
  author: String = "",
  chapterTitle: String = "",
  noteLabel: String = "Nota",
): String {
  val cleanQuote = quote.trim()
  val cleanNote = note.trim()
  val cleanTitle = bookTitle.trim()
  val cleanAuthor = author.trim()
  val cleanChapter = chapterTitle.trim()

  return buildString {
    if (cleanQuote.isNotEmpty()) {
      append("«")
      append(cleanQuote)
      append("»")
    }
    if (cleanNote.isNotEmpty()) {
      if (isNotEmpty()) append("\n\n")
      append(noteLabel)
      append(": ")
      append(cleanNote)
    }
    val metaParts = mutableListOf<String>()
    if (cleanTitle.isNotEmpty()) metaParts.add(cleanTitle)
    if (cleanAuthor.isNotEmpty()) metaParts.add(cleanAuthor)
    val metaLine =
      when {
        metaParts.isNotEmpty() && cleanChapter.isNotEmpty() ->
          "${metaParts.joinToString(" · ")} ($cleanChapter)"
        metaParts.isNotEmpty() -> metaParts.joinToString(" · ")
        cleanChapter.isNotEmpty() -> cleanChapter
        else -> ""
      }
    if (metaLine.isNotEmpty()) {
      if (isNotEmpty()) append("\n\n")
      append("— ")
      append(metaLine)
    }
  }
}

/** Launches Android's native share chooser (compatible with all installed social/messaging apps). */
fun shareHighlightWithNote(
  context: Context,
  quote: String,
  note: String = "",
  bookTitle: String = "",
  author: String = "",
  chapterTitle: String = "",
  noteLabel: String = "Nota",
  chooserTitle: String = "",
) {
  val text =
    formatHighlightShareText(
      quote = quote,
      note = note,
      bookTitle = bookTitle,
      author = author,
      chapterTitle = chapterTitle,
      noteLabel = noteLabel,
    )
  if (text.isBlank()) return

  val sendIntent =
    Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, text)
      if (bookTitle.isNotBlank()) {
        putExtra(Intent.EXTRA_SUBJECT, bookTitle.trim())
      }
    }
  val chooser =
    Intent.createChooser(sendIntent, chooserTitle.ifBlank { null }).apply {
      if (context !is Activity) {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }
  runCatching { context.startActivity(chooser) }
}
