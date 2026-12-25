package com.vibex.vibes.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vibex.vibes.VibesApp
import com.vibex.vibes.ui.components.BackdropBlurController
import com.vibex.vibes.ui.components.LocalBackdropBlurController
import com.vibex.vibes.ui.components.LocalBackdropBlurSource
import com.vibex.vibes.ui.components.TopNavBar
import com.vibex.vibes.ui.components.TopTab
import com.vibex.vibes.ui.components.backdropBlurSource
import com.vibex.vibes.ui.components.rememberBackdropBlurSource
import com.vibex.vibes.ui.components.supportsNativeBackdropBlur
import com.vibex.vibes.ui.details.DetailsScreen
import com.vibex.vibes.ui.home.HomeScreen
import com.vibex.vibes.ui.library.LibraryMode
import com.vibex.vibes.ui.library.LibraryScreen
import com.vibex.vibes.ui.player.PlayerScreen
import com.vibex.vibes.ui.search.SearchScreen
import com.vibex.vibes.ui.settings.SettingsScreen
import com.vibex.vibes.ui.theme.VibesColors

object Routes {
    const val HISTORY = "history"
    const val HOME = "home"
    const val MOVIES = "movies"
    const val SERIES = "series"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val DETAILS = "details/{mediaType}/{id}?autoplay={autoplay}&season={season}&episode={episode}&picker={picker}"
    const val PLAYER = "player"

    fun details(
        mediaType: String,
        id: Int,
        autoplay: Boolean = false,
        season: Int = 0,
        episode: Int = 0,
        openPicker: Boolean = false
    ): String = "details/$mediaType/$id?autoplay=$autoplay&season=$season&episode=$episode&picker=$openPicker"
}

@Composable
fun VibesNavHost() {
    val navController = rememberNavController()
    val app = LocalContext.current.applicationContext as VibesApp
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    val navFocusRequester = remember { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }
    val moveDownCallbacks = remember { mutableMapOf<String, () -> Boolean>() }
    val registerMoveDown: (String, (() -> Boolean)?) -> Unit = { entryId, cb ->
        if (cb != null) moveDownCallbacks[entryId] = cb
        else moveDownCallbacks.remove(entryId)
    }
    var pendingSettingsSection by remember { mutableIntStateOf(0) }

    val selectedTab = when (route) {
        Routes.HISTORY -> TopTab.HISTORY
        Routes.HOME -> TopTab.HOME
        Routes.MOVIES -> TopTab.MOVIES
        Routes.SERIES -> TopTab.SERIES
        Routes.SEARCH -> TopTab.SEARCH
        Routes.LIBRARY -> TopTab.LIBRARY
        Routes.SETTINGS -> TopTab.SETTINGS
        else -> null
    }

    val navigateToTab: (TopTab) -> Unit = { tab ->
        val target = when (tab) {
            TopTab.HISTORY -> Routes.HISTORY
            TopTab.HOME -> Routes.HOME
            TopTab.MOVIES -> Routes.MOVIES
            TopTab.SERIES -> Routes.SERIES
            TopTab.SEARCH -> Routes.SEARCH
            TopTab.LIBRARY -> Routes.LIBRARY
            TopTab.SETTINGS -> Routes.SETTINGS
        }
        if (route != target) {
            if (target == Routes.HOME) {
                val popped = navController.popBackStack(
                    route = Routes.HOME,
                    inclusive = false,
                    saveState = selectedTab != null
                )
                if (!popped) {
                    navController.navigate(Routes.HOME) {
                        popUpTo(navController.graph.id) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            } else {
                navController.navigate(target) {
                    popUpTo(Routes.HOME) {
                        saveState = selectedTab != null && selectedTab != TopTab.HOME
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == TopTab.SEARCH) {
            runCatching { navFocusRequester.requestFocus() }
        }
    }

    val blurController = remember { BackdropBlurController() }
    val navBlurSource = rememberBackdropBlurSource()
    val blurRootModifier = if (supportsNativeBackdropBlur() && blurController.activeCount > 0) {
        Modifier.blur(radius = 18.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
    } else {
        Modifier
    }

    CompositionLocalProvider(LocalBackdropBlurController provides blurController) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(blurRootModifier)
            .background(VibesColors.Obsidian)
            .onPreviewKeyEvent { event ->
                if (selectedTab != null && selectedTab != TopTab.HOME &&
                    (event.key == Key.Back || event.key == Key.Escape)
                ) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        navigateToTab(TopTab.HOME)
                    }
                    true
                } else false
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backdropBlurSource(navBlurSource)
        ) {
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None }
        ) {
            composable(Routes.HOME) { entry ->
                HomeScreen(
                    mode = "home",
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    onRegisterMoveDown = { cb -> registerMoveDown(entry.id, cb) },
                    onOpenDetails = { type, id -> navController.navigate(Routes.details(type, id)) },
                    onQuickContinue = { type, id, season, episode ->
                        navController.navigate(Routes.details(type, id, autoplay = true, season = season, episode = episode))
                    },
                    onOpenPicker = { type, id, season, episode ->
                        navController.navigate(Routes.details(type, id, autoplay = false, season = season, episode = episode, openPicker = true))
                    }
                )
            }
            composable(Routes.MOVIES) { entry ->
                HomeScreen(
                    mode = "movie",
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    onRegisterMoveDown = { cb -> registerMoveDown(entry.id, cb) },
                    onOpenDetails = { type, id -> navController.navigate(Routes.details(type, id)) },
                    onQuickContinue = { type, id, season, episode ->
                        navController.navigate(Routes.details(type, id, autoplay = true, season = season, episode = episode))
                    },
                    onOpenPicker = { type, id, season, episode ->
                        navController.navigate(Routes.details(type, id, autoplay = false, season = season, episode = episode, openPicker = true))
                    }
                )
            }
            composable(Routes.SERIES) { entry ->
                HomeScreen(
                    mode = "tv",
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    onRegisterMoveDown = { cb -> registerMoveDown(entry.id, cb) },
                    onOpenDetails = { type, id -> navController.navigate(Routes.details(type, id)) },
                    onQuickContinue = { type, id, season, episode ->
                        navController.navigate(Routes.details(type, id, autoplay = true, season = season, episode = episode))
                    },
                    onOpenPicker = { type, id, season, episode ->
                        navController.navigate(Routes.details(type, id, autoplay = false, season = season, episode = episode, openPicker = true))
                    }
                )
            }
            composable(Routes.SEARCH) { entry ->
                SearchScreen(
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    onRegisterMoveDown = { cb -> registerMoveDown(entry.id, cb) },
                    onOpenDetails = { type, id -> navController.navigate(Routes.details(type, id)) }
                )
            }
            composable(Routes.HISTORY) { entry ->
                LibraryScreen(
                    mode = LibraryMode.HISTORY,
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    onRegisterMoveDown = { cb -> registerMoveDown(entry.id, cb) },
                    onOpenDetails = { type, id -> navController.navigate(Routes.details(type, id)) }
                )
            }
            composable(Routes.LIBRARY) { entry ->
                LibraryScreen(
                    mode = LibraryMode.FAVORITES,
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    onRegisterMoveDown = { cb -> registerMoveDown(entry.id, cb) },
                    onOpenDetails = { type, id -> navController.navigate(Routes.details(type, id)) }
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    initialSection = pendingSettingsSection,
                    onConsumeInitialSection = { pendingSettingsSection = 0 }
                )
            }
            composable(
                route = Routes.DETAILS,
                arguments = listOf(
                    navArgument("mediaType") { type = NavType.StringType },
                    navArgument("id") { type = NavType.IntType },
                    navArgument("autoplay") { type = NavType.BoolType; defaultValue = false },
                    navArgument("season") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("episode") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("picker") { type = NavType.BoolType; defaultValue = false }
                )
            ) { entry ->
                val mediaType = entry.arguments?.getString("mediaType") ?: "movie"
                val id = entry.arguments?.getInt("id") ?: 0
                val autoplay = entry.arguments?.getBoolean("autoplay") ?: false
                val season = entry.arguments?.getInt("season") ?: 0
                val episode = entry.arguments?.getInt("episode") ?: 0
                val openPicker = entry.arguments?.getBoolean("picker") ?: false

                DetailsScreen(
                    mediaType = mediaType,
                    tmdbId = id,
                    autoLaunch = autoplay,
                    initialSeason = season,
                    initialEpisode = episode,
                    initialOpenPicker = openPicker,
                    navFocusRequester = navFocusRequester,
                    onRegisterMoveDown = { cb -> registerMoveDown(entry.id, cb) },
                    onBack = { navController.popBackStack() },
                    onOpenDetails = { t, i ->
                        val detailsDepth = navController.currentBackStack.value.count { it.destination.route == Routes.DETAILS }
                        val curDestId = navController.currentDestination?.id
                        navController.navigate(Routes.details(t, i)) {
                            if (detailsDepth >= 4 && curDestId != null) {
                                popUpTo(curDestId) { inclusive = true }
                            }
                        }
                    },
                    onLaunchPlayer = { session ->
                        app.activePlaybackSession = session
                        navController.navigate(Routes.PLAYER)
                    }
                )
            }
            composable(Routes.PLAYER) {
                val session = app.activePlaybackSession
                if (session == null) {
                    navController.popBackStack()
                } else {
                    PlayerScreen(
                        initialSession = session,
                        onExit = { navController.popBackStack() }
                    )
                }
            }
        }
        }

        if (route != null && route != Routes.PLAYER) {
            CompositionLocalProvider(LocalBackdropBlurSource provides navBlurSource) {
                TopNavBar(
                    selectedTab = selectedTab,
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    onMoveDown = { backStack?.id?.let { moveDownCallbacks[it]?.invoke() } == true },
                    onSelectTab = navigateToTab,
                    updateBannerFlow = app.appUpdateManager.bannerRelease,
                    onUpdateBannerFocusChanged = { app.appUpdateManager.setBannerFocused(it) },
                    onClickUpdateBanner = { release ->
                        pendingSettingsSection = 3
                        navigateToTab(TopTab.SETTINGS)
                        app.appUpdateManager.downloadAndInstall(release)
                    }
                )
            }
        }
    }
    }

    // Placed after NavHost so secondary tabs always return cleanly to Home
    BackHandler(enabled = selectedTab != null && selectedTab != TopTab.HOME) {
        navigateToTab(TopTab.HOME)
    }
}
