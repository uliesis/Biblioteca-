package com.example

import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.AppLanguage
import com.example.ui.components.ProvideLocalizedApp
import com.example.ui.navigation.BiblitecaAppRoot
import com.example.ui.theme.BiblitecaTheme

class MainActivity : ComponentActivity() {
  var readerKeyEventHandler: ((KeyEvent) -> Boolean)? = null

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    if (
      (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
        event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) &&
      readerKeyEventHandler?.invoke(event) == true
    ) {
      return true
    }
    return super.dispatchKeyEvent(event)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      window.attributes =
        window.attributes.apply {
          layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
    val container = (application as BiblitecaApp).container
    setContent {
      val language by
        container.preferencesStore.language.collectAsStateWithLifecycle(
          initialValue = AppLanguage.ES
        )
      val eInkMode by
        container.preferencesStore.eInkMode.collectAsStateWithLifecycle(
          initialValue = false
        )
      ProvideLocalizedApp(language = language) {
        BiblitecaTheme(eInkMode = eInkMode) {
          BiblitecaAppRoot(container = container)
        }
      }
    }
  }
}
