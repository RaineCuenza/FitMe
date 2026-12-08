package com.fitme.app.ui.navigation

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.fitme.app.domain.recommendation.OutfitSuggestion
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fitme.app.data.repository.AuthState
import com.fitme.app.data.repository.AuthUser
import com.fitme.app.domain.recommendation.OutfitRecommender
import com.fitme.app.ui.components.FitMeLogo
import com.fitme.app.ui.scanner.*
import com.fitme.app.ui.viewmodel.ScannerViewModel
import com.fitme.app.ui.viewmodel.AuthViewModel
import com.fitme.app.ui.viewmodel.CatalogViewModel
import com.fitme.app.ui.viewmodel.OutfitViewModel
import com.fitme.app.ui.viewmodel.SettingsViewModel
import com.fitme.app.ui.viewmodel.WeatherUiState
import com.fitme.app.ui.viewmodel.WeatherViewModel
import com.fitme.app.ui.wireframe.FitBuilder
import com.fitme.app.ui.wireframe.FitClothingDetails
import com.fitme.app.ui.wireframe.FitEditOccasions
import com.fitme.app.ui.wireframe.FitEditStyles
import com.fitme.app.ui.wireframe.FitExplore
import com.fitme.app.ui.wireframe.FitFavorites
import com.fitme.app.ui.wireframe.FitForecast
import com.fitme.app.ui.wireframe.FitHome
import com.fitme.app.ui.wireframe.FitLocationSetup
import com.fitme.app.ui.wireframe.FitAccount
import com.fitme.app.ui.wireframe.FitOnboarding
import com.fitme.app.ui.wireframe.FitOutfitDetails
import com.fitme.app.ui.wireframe.FitPlanChooser
import com.fitme.app.ui.wireframe.FitPlannedOutfits
import com.fitme.app.ui.wireframe.FitPlanner
import com.fitme.app.ui.wireframe.FitProfile
import com.fitme.app.ui.wireframe.FitSelectClothing
import com.fitme.app.ui.wireframe.FitSplash
import com.fitme.app.ui.wireframe.FitStyleSetup
import com.fitme.app.ui.wireframe.FitSuggestionDetails

private data class FitTab(val route: String, val name: String, val icon: ImageVector)

private val bottomTabs = listOf(
    FitTab("home", "Home", Icons.Outlined.Home),
    FitTab("explore", "Explore", Icons.Outlined.Search),
    FitTab("builder", "Builder", Icons.Outlined.AutoAwesome),
    FitTab("favorites", "Favorites", Icons.Outlined.FavoriteBorder),
    FitTab("profile", "Profile", Icons.Outlined.PersonOutline),
)

@Composable
fun FitMeApp(
    settingsViewModel: SettingsViewModel,
    authViewModel: AuthViewModel = viewModel()
) {
    val authState by authViewModel.state.collectAsStateWithLifecycle()
    val preferences by settingsViewModel.preferences.collectAsStateWithLifecycle()
    val settingsError by settingsViewModel.saveError.collectAsStateWithLifecycle()
    if (settingsError != null) {
        AlertDialog(
            onDismissRequest = settingsViewModel::dismissSaveError,
            title = { Text("Preferences") },
            text = { Text(settingsError.orEmpty()) },
            confirmButton = { TextButton(onClick = settingsViewModel::dismissSaveError) { Text("OK") } }
        )
    }

    val accountScope: AccountScopeModel = viewModel()
    val activeUser = (authState as? AuthState.Authenticated)?.user
    val accountOwner = accountScope.ownerFor(activeUser?.uid)
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        authViewModel.refresh()
        onPauseOrDispose { }
    }
    when (val state = authState) {
        AuthState.Initializing -> FitSessionLoading()
        AuthState.SetupRequired -> FitAccount(authViewModel, setupRequired = true)
        AuthState.SignedOut -> FitAccount(authViewModel)
        is AuthState.Authenticated -> {
            if (!state.user.verified || !state.user.profileReady) {
                FitAccount(authViewModel, user = state.user)
            } else if (!preferences.isLoaded || preferences.ownerUid != state.user.uid) {
                FitSessionLoading()
            } else {
                key(state.user.uid) {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides accountOwner) {
                        FitMeNavigation(
                            settingsViewModel = settingsViewModel,
                            onboardingCompleted = preferences.onboardingCompleted,
                            user = state.user,
                            authViewModel = authViewModel,
                            onLogout = authViewModel::signOut
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FitSessionLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/** Retained through Activity recreation; discarded immediately when identity changes. */
class AccountScopeModel : androidx.lifecycle.ViewModel() {
    private var uid: String? = null
    private var owner = newOwner()
    private fun newOwner() = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    fun ownerFor(nextUid: String?): ViewModelStoreOwner {
        if (nextUid != uid) { owner.viewModelStore.clear(); owner = newOwner(); uid = nextUid }
        return owner
    }
    override fun onCleared() { owner.viewModelStore.clear() }
}

@Composable
private fun FitMeNavigation(
    settingsViewModel: SettingsViewModel,
    onboardingCompleted: Boolean,
    user: AuthUser,
    authViewModel: AuthViewModel,
    onLogout: () -> Unit
) {
    val navController = rememberNavController()
    val application = LocalContext.current.applicationContext as Application
    val factory = remember(application) {
        ViewModelProvider.AndroidViewModelFactory.getInstance(application)
    }
    val catalog: CatalogViewModel = viewModel(factory = factory)
    val weather: WeatherViewModel = viewModel(factory = factory)
    val outfits: OutfitViewModel = viewModel(factory = factory)
    val scanner: ScannerViewModel = viewModel(factory = factory)
    val startDestination = remember {
        if (onboardingCompleted) "home" else "splash"
    }
    val backEntry by navController.currentBackStackEntryAsState()
    val route = backEntry?.destination?.route
    val message by outfits.message.collectAsStateWithLifecycle()
    val weatherState by weather.weather.collectAsStateWithLifecycle()
    val wardrobe by outfits.catalog.collectAsStateWithLifecycle()
    val preferences by settingsViewModel.preferences.collectAsStateWithLifecycle()
    val situation = remember(weatherState) { (weatherState as? WeatherUiState.Ready)?.let { OutfitRecommender.describe(it.weather) } }
    var look by remember(wardrobe, situation, preferences.occasion, preferences.styles) { mutableStateOf<OutfitSuggestion?>(null) }
    LaunchedEffect(wardrobe, situation, preferences.occasion, preferences.styles) {
        look = withContext(Dispatchers.Default) {
            OutfitRecommender.suggest(wardrobe, situation, preferences.occasion, preferences.styles, limit = 1).firstOrNull()
        }
    }
    var pendingOutfit by remember { mutableStateOf<OutfitSuggestion?>(null) }

    fun back() {
        navController.popBackStack()
    }

    fun openTab(target: String) {
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun customize(suggestion: OutfitSuggestion) {
        val draft = outfits.builder.value
        if (draft.busy) return
        if (draft.selections.isNotEmpty() || draft.name.isNotBlank() || draft.editingId != null) pendingOutfit = suggestion
        else { outfits.useSuggestion(suggestion); navController.navigate("builder") { launchSingleTop = true } }
    }

    fun showHome() {
        navController.navigate("home") {
            popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
            launchSingleTop = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (bottomTabs.any { it.route == route }) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    bottomTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { openTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.name) },
                            alwaysShowLabel = true,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(padding)
        ) {
            composable("splash") {
                FitSplash {
                    navController.navigate("onboarding") {
                        popUpTo("splash") { inclusive = true }
                    }
                }
            }
            composable("onboarding") {
                FitOnboarding(
                    onNext = { navController.navigate("setup_styles") },
                    onSkip = {
                        settingsViewModel.completeOnboarding()
                        showHome()
                    }
                )
            }
            composable("setup_styles") {
                FitStyleSetup(settingsViewModel) {
                    navController.navigate("setup_location")
                }
            }
            composable("setup_location") {
                FitLocationSetup(
                    settingsViewModel,
                    true,
                    onConfirm = {
                        settingsViewModel.completeOnboarding()
                        showHome()
                    }
                )
            }
            composable("home") {
                FitHome(
                    settingsViewModel,
                    weather,
                    look,
                    situation,
                    onLocation = { navController.navigate("location") },
                    onForecast = { navController.navigate("forecast") },
                    onExplore = { openTab("explore") },
                    onBuilder = { openTab("builder") },
                    onRecommendation = { navController.navigate("recommendation") },
                    onSaved = { openTab("favorites") },
                    onScanner = { scanner.newScan(); navController.navigate("scanner") },
                    onCategory = { category -> catalog.setCategory(category); openTab("explore") }
                )
            }
            composable("scanner") {
                ScannerScreen(scanner, wardrobe, situation, preferences.occasion, preferences.styles, ::back,
                    onHistory = { navController.navigate("scan_history") }, onFavorites = { navController.navigate("shopping_favorites") },
                    onAdd = { item -> outfits.addItem(item); navController.navigate("builder") },
                    onBuild = ::customize,
                    onSave = { outfits.saveSuggestion(it) { navController.navigate("favorites") } },
                    onMixAndMatch = { item -> navController.navigate("mix_and_match/${item.id}") })
            }
            composable(
                "mix_and_match/{itemId}",
                arguments = listOf(navArgument("itemId") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("itemId") ?: -1L
                val baseItem = wardrobe.firstOrNull { it.id == id } ?: wardrobe.firstOrNull()
                if (baseItem != null) {
                    MixAndMatchScreen(
                        baseItem = baseItem,
                        catalog = wardrobe,
                        weather = situation,
                        outfitViewModel = outfits,
                        onBack = ::back,
                        onSaved = { openTab("favorites") }
                    )
                }
            }
            composable("scan_history") { ScanHistoryScreen(scanner, ::back) { navController.popBackStack("scanner", false) } }
            composable("shopping_favorites") { ShoppingFavoritesScreen(scanner, ::back) }
            composable("forecast") {
                FitForecast(weather, settingsViewModel, onBack = ::back)
            }
            composable("recommendation") {
                FitSuggestionDetails(
                    look,
                    onBack = ::back,
                    onSave = {
                        look?.let { suggestion ->
                            outfits.saveSuggestion(suggestion) { openTab("favorites") }
                        }
                    },
                    onBuilder = { look?.let(::customize) },
                    onItem = { id -> navController.navigate("clothing/$id") }
                )
            }
            composable("explore") {
                FitExplore(catalog, onClothing = { id -> navController.navigate("clothing/$id") })
            }
            composable(
                "clothing/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                FitClothingDetails(
                    itemId = entry.arguments?.getLong("id") ?: -1L,
                    vm = catalog,
                    onBack = ::back,
                    onAdd = { item ->
                        outfits.addItem(item)
                        openTab("builder")
                    }
                )
            }
            composable("builder") {
                FitBuilder(
                    outfits,
                    onSelect = { category -> navController.navigate("select/$category") },
                    onSaved = { navController.navigate("outfit/$it") }
                )
            }
            composable(
                "builder/edit/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                LaunchedEffect(id) { outfits.startEdit(id) }
                FitBuilder(
                    outfits,
                    onSelect = { category -> navController.navigate("select/$category") },
                    onSaved = { navController.navigate("outfit/$it") }
                )
            }
            composable(
                "select/{category}",
                arguments = listOf(navArgument("category") { type = NavType.StringType })
            ) { entry ->
                FitSelectClothing(
                    outfits,
                    entry.arguments?.getString("category") ?: "Tops",
                    onBack = ::back
                )
            }
            composable("favorites") {
                FitFavorites(
                    outfits,
                    onOpen = { navController.navigate("outfit/$it") },
                    onEdit = { navController.navigate("builder/edit/$it") },
                    onBuild = {
                        outfits.clearBuilder(preferences.occasion)
                        openTab("builder")
                    }
                )
            }
            composable(
                "outfit/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                FitOutfitDetails(
                    outfits,
                    id,
                    onBack = ::back,
                    onEdit = { navController.navigate("builder/edit/$it") },
                    onPlan = { navController.navigate("planner/$it") },
                    onClothing = { navController.navigate("clothing/$it") }
                )
            }
            composable(
                "planner/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                FitPlanner(
                    outfits,
                    entry.arguments?.getLong("id") ?: -1L,
                    onBack = ::back,
                    onChooseOutfit = { navController.navigate("choose_plan") }
                )
            }
            composable("choose_plan") {
                FitPlanChooser(
                    outfits,
                    onBack = ::back,
                    onSelect = { id ->
                        val previous = navController.previousBackStackEntry
                        if (previous?.destination?.route == "planner/{id}") {
                            navController.popBackStack()
                            navController.popBackStack()
                        } else navController.popBackStack()
                        navController.navigate("planner/$id")
                    }
                )
            }
            composable("planned") {
                FitPlannedOutfits(
                    outfits,
                    onBack = ::back,
                    onOpen = { navController.navigate("outfit/$it") },
                    onBuild = { navController.navigate("choose_plan") }
                )
            }
            composable("profile") {
                FitProfile(
                    settingsVM = settingsViewModel,
                    accountName = user.name,
                    onLocation = { navController.navigate("location") },
                    onStyles = { navController.navigate("styles") },
                    onOccasions = { navController.navigate("occasions") },
                    onPlanned = { navController.navigate("planned") },
                    onReplay = { navController.navigate("onboarding") },
                    onAccount = { navController.navigate("account") },
                    onLogout = onLogout
                )
            }
            composable("account") { FitAccount(authViewModel, user = user, onBack = ::back) }
            composable("location") {
                FitLocationSetup(
                    settingsViewModel,
                    false,
                    onConfirm = ::back,
                    onBack = ::back
                )
            }
            composable("styles") {
                FitEditStyles(settingsViewModel, onBack = ::back)
            }
            composable("occasions") {
                FitEditOccasions(settingsViewModel, onBack = ::back)
            }
        }
    }

    pendingOutfit?.let { next ->
        AlertDialog(onDismissRequest = { pendingOutfit = null }, title = { Text("Replace your Builder draft?") },
            text = { Text("The recommended outfit will replace your current draft. Saved outfits stay in Favorites.") },
            confirmButton = { TextButton(onClick = {
                pendingOutfit = null; outfits.useSuggestion(next); navController.navigate("builder") { launchSingleTop = true }
            }) { Text("Replace draft") } },
            dismissButton = { TextButton(onClick = { pendingOutfit = null }) { Text("Keep draft") } })
    }

    if (message != null) {
        AlertDialog(
            onDismissRequest = outfits::dismissMessage,
            title = { FitMeLogo(size = 56.dp) },
            text = { Text(message.orEmpty()) },
            confirmButton = {
                TextButton(onClick = outfits::dismissMessage) { Text("OK") }
            }
        )
    }
}
