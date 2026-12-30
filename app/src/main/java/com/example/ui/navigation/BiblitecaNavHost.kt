package com.example.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.AppContainer
import com.example.R
import com.example.domain.model.OpenLibraryCandidate
import com.example.ui.bookdetail.BookDetailScreen
import com.example.ui.bookdetail.BookDetailViewModel
import com.example.ui.collection.CollectionScreen
import com.example.ui.collection.CollectionViewModel
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.openlibrary.OpenLibrarySearchScreen
import com.example.ui.openlibrary.OpenLibrarySearchViewModel
import com.example.ui.publishers.PublishersScreen
import com.example.ui.publishers.PublishersViewModel
import com.example.ui.reader.EpubReaderScreen
import com.example.ui.reader.EpubReaderViewModel
import com.example.ui.reading.ReadingScreen
import com.example.ui.reading.ReadingViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

sealed class BottomTab(
  val route: String,
  @StringRes val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  data object Home : BottomTab("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_tab_home")
  data object Reading :
    BottomTab(
      "reading",
      R.string.nav_reading,
      Icons.AutoMirrored.Filled.MenuBook,
      Icons.AutoMirrored.Outlined.MenuBook,
      "nav_tab_reading",
    )
  data object Collection :
    BottomTab(
      "collection",
      R.string.nav_collection,
      Icons.Filled.CollectionsBookmark,
      Icons.Outlined.CollectionsBookmark,
      "nav_tab_collection",
    )
  data object Publishers :
    BottomTab(
      "publishers",
      R.string.nav_publishers,
      Icons.Filled.Business,
      Icons.Outlined.Business,
      "nav_tab_publishers",
    )

  companion object {
    val items = listOf(Home, Reading, Collection, Publishers)
  }
}

object Routes {
  const val OPEN_LIBRARY = "open_library"
  const val SETTINGS = "settings"
  const val BOOK_DETAIL = "book_detail/{bookId}?prefill={prefill}"
  const val EPUB_READER = "epub_reader/{bookId}?spine={spine}&anchor={anchor}"

  fun bookDetail(bookId: Long, usePrefill: Boolean = false): String =
    "book_detail/$bookId?prefill=$usePrefill"

  fun epubReader(bookId: Long, spineIndex: Int? = null, anchor: String? = null): String {
    val spinePart = spineIndex?.toString() ?: "-1"
    val anchorPart =
      if (anchor.isNullOrBlank()) ""
      else URLEncoder.encode(anchor, StandardCharsets.UTF_8.name())
    return "epub_reader/$bookId?spine=$spinePart&anchor=$anchorPart"
  }
}

@Composable
fun BiblitecaAppRoot(container: AppContainer) {
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = navBackStackEntry?.destination

  val showBottomBar =
    BottomTab.items.any { tab -> currentDestination?.hierarchy?.any { it.route == tab.route } == true }

  // Holds temporary Open Library candidate while transitioning from search to the unsaved form
  var pendingCandidate by remember { mutableStateOf<OpenLibraryCandidate?>(null) }

  Scaffold(
    bottomBar = {
      if (showBottomBar) {
        NavigationBar {
          BottomTab.items.forEach { tab ->
            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
            NavigationBarItem(
              selected = selected,
              onClick = {
                navController.navigate(tab.route) {
                  popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              },
              icon = {
                Icon(
                  imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                  contentDescription = stringResource(tab.labelRes),
                )
              },
              label = { Text(stringResource(tab.labelRes), maxLines = 1) },
              modifier = Modifier.testTag(tab.testTag),
            )
          }
        }
      }
    }
  ) { outerPadding ->
    NavHost(
      navController = navController,
      startDestination = BottomTab.Home.route,
      modifier = Modifier.padding(bottom = if (showBottomBar) outerPadding.calculateBottomPadding() else outerPadding.calculateBottomPadding()),
    ) {
      composable(BottomTab.Home.route) {
        val vm: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container.repository))
        HomeScreen(
          viewModel = vm,
          onBookClick = { id -> navController.navigate(Routes.bookDetail(id)) },
          onAddBookClick = { navController.navigate(Routes.OPEN_LIBRARY) },
          onSettingsClick = { navController.navigate(Routes.SETTINGS) },
        )
      }

      composable(BottomTab.Reading.route) {
        val vm: ReadingViewModel = viewModel(factory = ReadingViewModel.Factory(container.repository))
        ReadingScreen(
          viewModel = vm,
          onBookDetailClick = { id -> navController.navigate(Routes.bookDetail(id)) },
          onOpenEpubClick = { id, spine, anchor ->
            navController.navigate(Routes.epubReader(id, spine, anchor))
          },
          onAddBookClick = { navController.navigate(Routes.OPEN_LIBRARY) },
        )
      }

      composable(BottomTab.Collection.route) {
        val vm: CollectionViewModel =
          viewModel(
            factory =
              CollectionViewModel.Factory(container.repository, container.collectionTreeUseCase)
          )
        CollectionScreen(
          viewModel = vm,
          onBookClick = { id -> navController.navigate(Routes.bookDetail(id)) },
          onAddBookClick = { navController.navigate(Routes.OPEN_LIBRARY) },
        )
      }

      composable(BottomTab.Publishers.route) {
        val vm: PublishersViewModel =
          viewModel(factory = PublishersViewModel.Factory(container.repository))
        PublishersScreen(viewModel = vm)
      }

      composable(Routes.OPEN_LIBRARY) {
        val vm: OpenLibrarySearchViewModel =
          viewModel(factory = OpenLibrarySearchViewModel.Factory(container.repository))
        OpenLibrarySearchScreen(
          viewModel = vm,
          onBack = { navController.popBackStack() },
          onCandidateSelected = { candidate ->
            pendingCandidate = candidate
            navController.navigate(Routes.bookDetail(bookId = 0L, usePrefill = true)) {
              popUpTo(Routes.OPEN_LIBRARY) { inclusive = true }
            }
          },
          onManualEntry = {
            pendingCandidate = null
            navController.navigate(Routes.bookDetail(bookId = 0L, usePrefill = false)) {
              popUpTo(Routes.OPEN_LIBRARY) { inclusive = true }
            }
          },
        )
      }

      composable(
        route = Routes.BOOK_DETAIL,
        arguments =
          listOf(
            navArgument("bookId") { type = NavType.LongType },
            navArgument("prefill") {
              type = NavType.BoolType
              defaultValue = false
            },
          ),
      ) { entry ->
        val bookId = entry.arguments?.getLong("bookId") ?: 0L
        val usePrefill = entry.arguments?.getBoolean("prefill") ?: false
        val candidate = remember(entry.id) { if (usePrefill && bookId == 0L) pendingCandidate else null }
        val vm: BookDetailViewModel =
          viewModel(
            factory = BookDetailViewModel.Factory(container.repository, bookId, candidate)
          )
        BookDetailScreen(
          viewModel = vm,
          onBack = {
            pendingCandidate = null
            navController.popBackStack()
          },
          onOpenEpub = { id, spine, anchor ->
            navController.navigate(Routes.epubReader(id, spine, anchor))
          },
        )
      }

      composable(
        route = Routes.EPUB_READER,
        arguments =
          listOf(
            navArgument("bookId") { type = NavType.LongType },
            navArgument("spine") {
              type = NavType.IntType
              defaultValue = -1
            },
            navArgument("anchor") {
              type = NavType.StringType
              defaultValue = ""
            },
          ),
      ) { entry ->
        val bookId = entry.arguments?.getLong("bookId") ?: 0L
        val spineArg = entry.arguments?.getInt("spine") ?: -1
        val anchorArg = entry.arguments?.getString("anchor").orEmpty()
        val decodedAnchor =
          if (anchorArg.isBlank()) null
          else runCatching { URLDecoder.decode(anchorArg, StandardCharsets.UTF_8.name()) }.getOrNull()
        val vm: EpubReaderViewModel =
          viewModel(
            factory =
              EpubReaderViewModel.Factory(
                repository = container.repository,
                bookId = bookId,
                initialSpineIndex = spineArg.takeIf { it >= 0 },
                initialAnchor = decodedAnchor,
              )
          )
        EpubReaderScreen(
          viewModel = vm,
          onBack = { navController.popBackStack() },
        )
      }

      composable(Routes.SETTINGS) {
        val vm: SettingsViewModel =
          viewModel(factory = SettingsViewModel.Factory(container.preferencesStore))
        SettingsScreen(
          viewModel = vm,
          onBack = { navController.popBackStack() },
        )
      }
    }
  }
}
