package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.domain.model.AppLanguage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Wraps the Activity context so localized resources (Spanish / English) are served
 * WITHOUT breaking the ContextWrapper chain to the Activity (required by
 * rememberLauncherForActivityResult, OnBackPressedDispatcher, dialogs, and WebView).
 */
private class LocalizedContextWrapper(
  base: Context,
  private val localizedResourcesContext: Context,
) : ContextWrapper(base) {
  override fun getResources(): Resources = localizedResourcesContext.resources
  override fun getAssets(): AssetManager = localizedResourcesContext.assets
}

tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
  }

/**
 * Provides a localized Context + Configuration so switching between Spanish and English
 * in Settings updates the entire UI instantly without restarting the Activity.
 */
@Composable
fun ProvideLocalizedApp(language: AppLanguage, content: @Composable () -> Unit) {
  val baseContext = LocalContext.current
  val activityResultOwner = LocalActivityResultRegistryOwner.current
  val backPressedOwner = LocalOnBackPressedDispatcherOwner.current

  val locale = remember(language) { Locale.forLanguageTag(language.code) }
  val localizedResourcesContext =
    remember(baseContext, locale) {
      val config = Configuration(baseContext.resources.configuration)
      config.setLocale(locale)
      baseContext.createConfigurationContext(config)
    }
  val wrappedContext =
    remember(baseContext, localizedResourcesContext) {
      LocalizedContextWrapper(baseContext, localizedResourcesContext)
    }
  val localizedConfig = remember(localizedResourcesContext) {
    localizedResourcesContext.resources.configuration
  }

  val providers = buildList {
    add(LocalContext provides wrappedContext)
    add(LocalConfiguration provides localizedConfig)
    if (activityResultOwner != null) {
      add(LocalActivityResultRegistryOwner provides activityResultOwner)
    }
    if (backPressedOwner != null) {
      add(LocalOnBackPressedDispatcherOwner provides backPressedOwner)
    }
  }

  CompositionLocalProvider(*providers.toTypedArray(), content = content)
}

fun formatLocalDate(isoDate: String?, language: AppLanguage): String {
  if (isoDate.isNullOrBlank()) return ""
  return runCatching {
    val date = LocalDate.parse(isoDate)
    val locale = Locale.forLanguageTag(language.code)
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
  }.getOrDefault(isoDate)
}

fun Context.formatIsoDateLocal(isoDate: String?): String {
  if (isoDate.isNullOrBlank()) return ""
  return runCatching {
    val date = LocalDate.parse(isoDate)
    val locale = resources.configuration.locales[0] ?: Locale.getDefault()
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
  }.getOrDefault(isoDate)
}
