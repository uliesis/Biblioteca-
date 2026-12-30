package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.ReaderNavigationMode
import com.example.domain.model.ReaderSettings
import com.example.domain.model.ReaderTheme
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

  private fun readSettings(prefs: Preferences, prefix: String): ReaderSettings =
    ReaderSettings(
      fontSizeSp = (prefs[floatPreferencesKey("${prefix}font_size")] ?: 18f).coerceIn(12f, 34f),
      lineHeight = (prefs[floatPreferencesKey("${prefix}line_height")] ?: 1.65f).coerceIn(1.2f, 2.4f),
      horizontalMarginDp = (prefs[intPreferencesKey("${prefix}margin")] ?: 20).coerceIn(8, 48),
      theme = ReaderTheme.fromKey(prefs[stringPreferencesKey("${prefix}theme")]),
      navigationMode = ReaderNavigationMode.fromKey(prefs[stringPreferencesKey("${prefix}nav_mode")]),
      keepScreenOn = prefs[booleanPreferencesKey("${prefix}keep_screen_on")] ?: false,
    )

  private fun writeSettings(
    prefs: androidx.datastore.preferences.core.MutablePreferences,
    prefix: String,
    settings: ReaderSettings,
  ) {
    prefs[floatPreferencesKey("${prefix}font_size")] = settings.fontSizeSp
    prefs[floatPreferencesKey("${prefix}line_height")] = settings.lineHeight
    prefs[intPreferencesKey("${prefix}margin")] = settings.horizontalMarginDp
    prefs[stringPreferencesKey("${prefix}theme")] = settings.theme.key
    prefs[stringPreferencesKey("${prefix}nav_mode")] = settings.navigationMode.key
    prefs[booleanPreferencesKey("${prefix}keep_screen_on")] = settings.keepScreenOn
  }

  companion object {
    private val KEY_LANGUAGE = stringPreferencesKey("app_language")
  }
}
