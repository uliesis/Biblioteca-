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
import com.example.domain.model.ReaderBookmark
import com.example.domain.model.ReaderFontFamily
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTheme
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
    context.biblitecaDataStore.data.map { prefs -> prefs[KEY_EINK_MODE] ?: false }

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

  suspend fun saveGlobalReaderSettings(settings: ReaderSettings) {
    context.biblitecaDataStore.edit { prefs -> writeSettings(prefs, "global_", settings) }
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

  private fun bookmarksKey(bookId: Long) = stringPreferencesKey("book_${bookId}_bookmarks_v1")

  private fun readSettings(prefs: Preferences, prefix: String): ReaderSettings =
    ReaderSettings(
      fontSizeSp = (prefs[floatPreferencesKey("${prefix}font_size")] ?: 18f).coerceIn(12f, 34f),
      lineHeight = (prefs[floatPreferencesKey("${prefix}line_height")] ?: 1.65f).coerceIn(1.2f, 2.4f),
      horizontalMarginDp = (prefs[intPreferencesKey("${prefix}margin")] ?: 20).coerceIn(8, 48),
      theme = ReaderTheme.fromKey(prefs[stringPreferencesKey("${prefix}theme")]),
      navigationMode = ReaderNavigationMode.fromKey(prefs[stringPreferencesKey("${prefix}nav_mode")]),
      fontFamily = ReaderFontFamily.fromKey(prefs[stringPreferencesKey("${prefix}font_family")]),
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
  }
}
