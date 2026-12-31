package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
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
import com.example.ui.components.EInkCleanseFlashOverlay
import com.example.ui.components.EInkCleanseFlashOverlay
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.LocalEInkMode
import com.example.ui.theme.LocalEInkMode
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.launch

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
  const val MAIN_TABS = "main_tabs"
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
  val eInkMode = LocalEInkMode.current
  var navFlashTrigger by remember { mutableIntStateOf(0) }

  LaunchedEffect(navController, eInkMode) {
    var firstEntry = true
    navController.currentBackStackEntryFlow.collect {
      if (firstEntry) {
        firstEntry = false
      } else if (eInkMode) {
        navFlashTrigger++
      }
    }
  }

  // Holds temporary Open Library candidate while transitioning from search to the unsaved form
  var pendingCandidate by remember { mutableStateOf<OpenLibraryCandidate?>(null) }

  Surface(
    modifier = Modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      NavHost(
        navController = navController,
        startDestination = Routes.MAIN_TABS,
        enterTransition = { if (eInkMode) EnterTransition.None else fadeIn(tween(220)) },
        exitTransition = { if (eInkMode) ExitTransition.None else fadeOut(tween(180)) },
        popEnterTransition = { if (eInkMode) EnterTransition.None else fadeIn(tween(220)) },
        popExitTransition = { if (eInkMode) ExitTransition.None else fadeOut(tween(180)) },
        modifier = Modifier.fillMaxSize(),
      ) {
        composable(Routes.MAIN_TABS) {
          val homeVm: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container.repository))
          val readingVm: ReadingViewModel =
            viewModel(factory = ReadingViewModel.Factory(container.repository))
          val collectionVm: CollectionViewModel =
            viewModel(
              factory =
                CollectionViewModel.Factory(container.repository, container.collectionTreeUseCase)
            )
          val publishersVm: PublishersViewModel =
            viewModel(factory = PublishersViewModel.Factory(container.repository))

          val pagerState = rememberPagerState(initialPage = 0, pageCount = { BottomTab.items.size })
          val scope = rememberCoroutineScope()
          var lastTabPage by remember { mutableIntStateOf(pagerState.currentPage) }

          LaunchedEffect(pagerState.currentPage, eInkMode) {
            if (pagerState.currentPage != lastTabPage) {
              lastTabPage = pagerState.currentPage
              if (eInkMode) {
                navFlashTrigger++
              }
            }
          }

          BackHandler(enabled = pagerState.currentPage != 0) {
            scope.launch {
              if (eInkMode) pagerState.scrollToPage(0) else pagerState.animateScrollToPage(0)
            }
          }

          Box(modifier = Modifier.fillMaxSize()) {
          HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize().testTag("main_tabs_pager"),
          ) { page ->
            when (BottomTab.items[page]) {
              BottomTab.Home ->
                HomeScreen(
                  viewModel = homeVm,
                  onBookClick = { id -> navController.navigate(Routes.bookDetail(id)) },
                  onContinueReading = { id ->
                    navController.navigate(Routes.epubReader(id, null, null))
                  },
                  onAddBookClick = { navController.navigate(Routes.OPEN_LIBRARY) },
                  onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                )

              BottomTab.Reading ->
                ReadingScreen(
                  viewModel = readingVm,
                  onBookDetailClick = { id -> navController.navigate(Routes.bookDetail(id)) },
                  onOpenEpubClick = { id, spine, anchor ->
                    navController.navigate(Routes.epubReader(id, spine, anchor))
                  },
                  onAddBookClick = { navController.navigate(Routes.OPEN_LIBRARY) },
                )

              BottomTab.Collection ->
                CollectionScreen(
                  viewModel = collectionVm,
                  onBookClick = { id -> navController.navigate(Routes.bookDetail(id)) },
                  onAddBookClick = { navController.navigate(Routes.OPEN_LIBRARY) },
                )

              BottomTab.Publishers ->
                PublishersScreen(viewModel = publishersVm)
            }
          }

          FloatingCapsuleNavigationBar(
            tabs = BottomTab.items,
            selectedIndex = pagerState.currentPage,
            onTabSelected = { index ->
              if (index != pagerState.currentPage) {
                scope.launch {
                  if (eInkMode) pagerState.scrollToPage(index)
                  else pagerState.animateScrollToPage(index)
                }
              }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
          )
        }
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
          viewModel(
            factory =
              SettingsViewModel.Factory(
                preferencesStore = container.preferencesStore,
                driveAuthManager = container.driveAuthManager,
                driveSyncManager = container.driveSyncManager,
              )
          )
        SettingsScreen(
          viewModel = vm,
          onBack = { navController.popBackStack() },
        )
      }
      }

      EInkCleanseFlashOverlay(
        triggerCount = navFlashTrigger,
        enabled = eInkMode,
      )
    }
  }
}

@Composable
private fun FloatingCapsuleNavigationBar(
  tabs: List<BottomTab>,
  selectedIndex: Int,
  onTabSelected: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val eInkMode = LocalEInkMode.current
  Surface(
    modifier =
      modifier
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 10.dp)
        .widthIn(max = 520.dp)
        .fillMaxWidth()
        .testTag("floating_nav_bar"),
    shape = RoundedCornerShape(50),
    color =
      if (eInkMode) MaterialTheme.colorScheme.surface
      else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.90f),
    border =
      if (eInkMode) BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)
      else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    shadowElevation = if (eInkMode) 0.dp else 10.dp,
    tonalElevation = if (eInkMode) 0.dp else 4.dp,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(5.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      tabs.forEachIndexed { index, tab ->
        val isSelected = index == selectedIndex
        val targetPillColor =
          when {
            !isSelected -> Color.Transparent
            eInkMode -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
          }
        val targetContentColor =
          when {
            isSelected && eInkMode -> MaterialTheme.colorScheme.onPrimary
            isSelected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
          }
        val pillColor =
          if (eInkMode) {
            targetPillColor
          } else {
            val animated by
              animateColorAsState(
                targetValue = targetPillColor,
                animationSpec = tween(durationMillis = 220),
                label = "nav_pill_bg",
              )
            animated
          }
        val contentColor =
          if (eInkMode) {
            targetContentColor
          } else {
            val animated by
              animateColorAsState(
                targetValue = targetContentColor,
                animationSpec = tween(durationMillis = 220),
                label = "nav_pill_fg",
              )
            animated
          }
        val label = stringResource(tab.labelRes)

        Column(
          modifier =
            Modifier.weight(1f)
              .minimumInteractiveComponentSize()
              .heightIn(min = 58.dp)
              .clip(RoundedCornerShape(50))
              .background(pillColor)
              .clickable(role = Role.Tab, onClick = { onTabSelected(index) })
              .semantics { selected = isSelected }
              .padding(horizontal = 4.dp, vertical = 8.dp)
              .testTag(tab.testTag),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
          )
          Spacer(Modifier.height(3.dp))
          Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.sp),
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
