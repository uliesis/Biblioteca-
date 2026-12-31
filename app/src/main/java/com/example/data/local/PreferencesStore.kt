package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.BookmarkSide
import com.example.domain.model.HighlightColor
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderFontFamily
import com.example.domain.model.ReaderHighlight
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTextAlign
import com.example.domain.model.ReaderTheme
import com.example.ui.theme.EInkDeviceDetector
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.biblitecaDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "bibliteca_prefs")

class PreferencesStore(private val context: Context) {

  val language: Flow<AppLanguage> =
    context.biblitecaDataStore.data.map { prefs ->
      AppLanguage.fromCode(prefs[KEY_LANGUAGE])
    }

  suspend fun setLanguage(language: AppLanguage) {
    context.biblitecaDataStore.edit { prefs -> prefs[KEY_LANGUAGE] = language.code }
  }

  val eInkMode: Flow<Boolean> =
    context.biblitecaDataStore.data.map { prefs ->
      prefs[KEY_EINK_MODE] ?: EInkDeviceDetector.isEInkDevice(context)
    }

  suspend fun setEInkMode(enabled: Boolean) {
    context.biblitecaDataStore.edit { prefs -> prefs[KEY_EINK_MODE] = enabled }
  }

  // --- Google Drive Sync preferences (never stores OAuth tokens) ---

  val driveSyncConnected: Flow<Boolean> =
    context.biblitecaDataStore.data.map { prefs -> prefs[KEY_DRIVE_CONNECTED] ?: false }

  suspend fun setDriveSyncConnected(connected: Boolean) {
    context.biblitecaDataStore.edit { prefs -> prefs[KEY_DRIVE_CONNECTED] = connected }
  }

  val driveSyncIncludeEpubs: Flow<Boolean> =
    context.biblitecaDataStore.data.map { prefs -> prefs[KEY_DRIVE_INCLUDE_EPUBS] ?: true }

  suspend fun setDriveSyncIncludeEpubs(includeEpubs: Boolean) {
    context.biblitecaDataStore.edit { prefs -> prefs[KEY_DRIVE_INCLUDE_EPUBS] = includeEpubs }
  }

  val lastDriveSyncAtMillis: Flow<Long> =
    context.biblitecaDataStore.data.map { prefs -> prefs[KEY_DRIVE_LAST_SYNC_MS] ?: 0L }

  suspend fun recordDriveSyncSuccess(syncedAtMillis: Long) {
    context.biblitecaDataStore.edit { prefs ->
      prefs[KEY_DRIVE_CONNECTED] = true
      prefs[KEY_DRIVE_LAST_SYNC_MS] = syncedAtMillis
    }
  }

  val globalReaderSettings: Flow<ReaderSettings> =
    context.biblitecaDataStore.data.map { prefs -> readSettings(prefs, prefix = "global_") }

  fun observeBookReaderSettings(bookId: Long): Flow<ReaderSettings> =
    context.biblitecaDataStore.data.map { prefs ->
      val hasOverride = prefs[booleanPreferencesKey("book_${bookId}_has_override")] ?: false
      if (hasOverride) {
        readSettings(prefs, prefix = "book_${bookId}_")
      } else {
        readSettings(prefs, prefix = "global_")
      }
    }

  suspend fun saveGlobalReaderSettings(
    settings: ReaderSettings,
    clearBookOverrides: Boolean = true,
  ) {
    context.biblitecaDataStore.edit { prefs ->
      writeSettings(prefs, "global_", settings)
      if (clearBookOverrides) {
        val overrideKeys =
          prefs.asMap().keys.filter { key ->
            key.name.startsWith("book_") && key.name.endsWith("_has_override")
          }
        overrideKeys.forEach { prefs.remove(it) }
      }
    }
  }

  suspend fun saveBookReaderSettings(bookId: Long, settings: ReaderSettings) {
    context.biblitecaDataStore.edit { prefs ->
      prefs[booleanPreferencesKey("book_${bookId}_has_override")] = true
      writeSettings(prefs, "book_${bookId}_", settings)
    }
  }

  // --- Per-book Reader Bookmarks ---

  fun observeBookBookmarks(bookId: Long): Flow<List<ReaderBookmark>> =
    context.biblitecaDataStore.data.map { prefs ->
      deserializeBookmarks(prefs[bookmarksKey(bookId)])
    }

  suspend fun saveBookBookmarks(bookId: Long, bookmarks: List<ReaderBookmark>) {
    context.biblitecaDataStore.edit { prefs ->
      prefs[bookmarksKey(bookId)] = serializeBookmarks(bookmarks)
    }
  }

  suspend fun clearBookBookmarks(bookId: Long) {
    context.biblitecaDataStore.edit { prefs ->
      prefs.remove(bookmarksKey(bookId))
    }
  }

  // --- Per-book Reader Highlights & Notes ---

  fun observeBookHighlights(bookId: Long): Flow<List<ReaderHighlight>> =
    context.biblitecaDataStore.data.map { prefs ->
      deserializeHighlights(prefs[highlightsKey(bookId)])
    }

  suspend fun saveBookHighlights(bookId: Long, highlights: List<ReaderHighlight>) {
    context.biblitecaDataStore.edit { prefs ->
      prefs[highlightsKey(bookId)] = serializeHighlights(highlights)
    }
  }

  suspend fun clearBookHighlights(bookId: Long) {
    context.biblitecaDataStore.edit { prefs ->
      prefs.remove(highlightsKey(bookId))
    }
  }

  private fun bookmarksKey(bookId: Long) = stringPreferencesKey("book_${bookId}_bookmarks_v1")

  private fun highlightsKey(bookId: Long) = stringPreferencesKey("book_${bookId}_highlights_v1")

  private fun readSettings(prefs: Preferences, prefix: String): ReaderSettings =
    ReaderSettings(
      fontSizeSp = (prefs[floatPreferencesKey("${prefix}font_size")] ?: 18f).coerceIn(12f, 34f),
      lineHeight = (prefs[floatPreferencesKey("${prefix}line_height")] ?: 1.65f).coerceIn(1.2f, 2.4f),
      horizontalMarginDp = (prefs[intPreferencesKey("${prefix}margin")] ?: 20).coerceIn(8, 48),
      theme = ReaderTheme.fromKey(prefs[stringPreferencesKey("${prefix}theme")]),
      navigationMode = ReaderNavigationMode.fromKey(prefs[stringPreferencesKey("${prefix}nav_mode")]),
      fontFamily = ReaderFontFamily.fromKey(prefs[stringPreferencesKey("${prefix}font_family")]),
      textAlign = ReaderTextAlign.fromKey(prefs[stringPreferencesKey("${prefix}text_align")]),
      brightness = (prefs[floatPreferencesKey("${prefix}brightness")] ?: -1f).let {
        if (it < 0f) -1f else it.coerceIn(0.05f, 1f)
      },
      keepScreenOn = prefs[booleanPreferencesKey("${prefix}keep_screen_on")] ?: false,
      twoPageLandscape = prefs[booleanPreferencesKey("${prefix}two_page_landscape")] ?: true,
    )

  private fun writeSettings(
    prefs: MutablePreferences,
    prefix: String,
    settings: ReaderSettings,
  ) {
    prefs[floatPreferencesKey("${prefix}font_size")] = settings.fontSizeSp
    prefs[floatPreferencesKey("${prefix}line_height")] = settings.lineHeight
    prefs[intPreferencesKey("${prefix}margin")] = settings.horizontalMarginDp
    prefs[stringPreferencesKey("${prefix}theme")] = settings.theme.key
    prefs[stringPreferencesKey("${prefix}nav_mode")] = settings.navigationMode.key
    prefs[stringPreferencesKey("${prefix}font_family")] = settings.fontFamily.key
    prefs[stringPreferencesKey("${prefix}text_align")] = settings.textAlign.key
    prefs[floatPreferencesKey("${prefix}brightness")] = settings.brightness
    prefs[booleanPreferencesKey("${prefix}keep_screen_on")] = settings.keepScreenOn
    prefs[booleanPreferencesKey("${prefix}two_page_landscape")] = settings.twoPageLandscape
  }

  companion object {
    private val KEY_LANGUAGE = stringPreferencesKey("app_language")
    private val KEY_EINK_MODE = booleanPreferencesKey("eink_mode")
    private val KEY_DRIVE_CONNECTED = booleanPreferencesKey("drive_sync_connected")
    private val KEY_DRIVE_INCLUDE_EPUBS = booleanPreferencesKey("drive_sync_include_epubs")
    private val KEY_DRIVE_LAST_SYNC_MS = longPreferencesKey("drive_sync_last_ms")

    internal fun serializeBookmarks(bookmarks: List<ReaderBookmark>): String {
      return bookmarks.joinToString("\n") { bm ->
        val encodedTitle = URLEncoder.encode(bm.chapterTitle, StandardCharsets.UTF_8.name())
        val safeId = bm.id.replace("|", "_").replace("\n", "")
        "$safeId|${bm.spineIndex}|${bm.pageIndex}|${bm.scrollOffsetY}|${bm.side.key}|${bm.createdAtMillis}|$encodedTitle"
      }
    }

    internal fun deserializeBookmarks(raw: String?): List<ReaderBookmark> {
      if (raw.isNullOrBlank()) return emptyList()
      return raw.lineSequence()
        .mapNotNull { line ->
          if (line.isBlank()) return@mapNotNull null
          val parts = line.split("|", limit = 7)
          if (parts.size < 6) return@mapNotNull null
          val id = parts[0].takeIf { it.isNotBlank() } ?: return@mapNotNull null
          val chapterTitle =
            parts.getOrNull(6)?.let { encoded ->
              runCatching { URLDecoder.decode(encoded, StandardCharsets.UTF_8.name()) }
                .getOrDefault(encoded)
            }.orEmpty()
          ReaderBookmark(
            id = id,
            spineIndex = parts[1].toIntOrNull()?.coerceAtLeast(0) ?: 0,
            pageIndex = parts[2].toIntOrNull()?.coerceAtLeast(0) ?: 0,
            scrollOffsetY = parts[3].toIntOrNull()?.coerceAtLeast(0) ?: 0,
            side = BookmarkSide.fromKey(parts[4]),
            chapterTitle = chapterTitle,
            createdAtMillis = parts[5].toLongOrNull() ?: 0L,
          )
        }
        .toList()
    }

    internal fun serializeHighlights(highlights: List<ReaderHighlight>): String {
      return highlights.joinToString("\n") { hl ->
        val safeId = hl.id.replace("|", "_").replace("\n", "")
        val encTitle = URLEncoder.encode(hl.chapterTitle, StandardCharsets.UTF_8.name())
        val encQuote = URLEncoder.encode(hl.quote.take(800), StandardCharsets.UTF_8.name())
        val encNote = URLEncoder.encode(hl.note.take(1200), StandardCharsets.UTF_8.name())
        "$safeId|${hl.spineIndex}|${hl.color.key}|${hl.createdAtMillis}|$encTitle|$encQuote|$encNote"
      }
    }

    internal fun deserializeHighlights(raw: String?): List<ReaderHighlight> {
      if (raw.isNullOrBlank()) return emptyList()
      return raw.lineSequence()
        .mapNotNull { line ->
          if (line.isBlank()) return@mapNotNull null
          val parts = line.split("|", limit = 7)
          if (parts.size < 6) return@mapNotNull null
          val id = parts[0].takeIf { it.isNotBlank() } ?: return@mapNotNull null
          fun dec(idx: Int): String =
            parts.getOrNull(idx)?.let { encoded ->
              runCatching { URLDecoder.decode(encoded, StandardCharsets.UTF_8.name()) }
                .getOrDefault(encoded)
            }.orEmpty()
          val quote = dec(5)
          if (quote.isBlank()) return@mapNotNull null
          ReaderHighlight(
            id = id,
            spineIndex = parts[1].toIntOrNull()?.coerceAtLeast(0) ?: 0,
            color = HighlightColor.fromKey(parts[2]),
            createdAtMillis = parts[3].toLongOrNull() ?: 0L,
            chapterTitle = dec(4),
            quote = quote,
            note = dec(6),
          )
        }
        .toList()
    }
  }
}
