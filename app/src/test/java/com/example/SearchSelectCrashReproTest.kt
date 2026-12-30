package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.local.Book
import com.example.domain.model.OpenLibraryCandidate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SearchSelectCrashReproTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `reproduce navigate from search to book detail with prefill`() {
    composeRule.waitForIdle()
    // Tap FAB on Home to go to OpenLibrary search
    composeRule.onNodeWithTag("home_add_book_fab").performClick()
    composeRule.waitForIdle()
    // Tap manual entry to open BookDetailScreen
    composeRule.onNodeWithTag("ol_manual_button").performClick()
    composeRule.waitForIdle()
    // Verify BookDetailScreen renders and save works
    composeRule.onNodeWithTag("book_title_input").performTextInput("El Principito")
    composeRule.onNodeWithTag("detail_save_button").performClick()
    composeRule.waitForIdle()
  }
}
