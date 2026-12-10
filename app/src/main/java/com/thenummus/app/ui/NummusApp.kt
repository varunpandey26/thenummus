package com.thenummus.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.thenummus.app.data.FinanceState
import com.thenummus.app.ui.balances.BalancesScreen
import com.thenummus.app.ui.cards.CardsScreen
import com.thenummus.app.ui.components.BottomBar
import com.thenummus.app.ui.components.CoinMark
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.Tab
import com.thenummus.app.ui.deductions.DeductionEditScreen
import com.thenummus.app.ui.deductions.DeductionsScreen
import com.thenummus.app.ui.entry.AddEntryScreen
import com.thenummus.app.ui.history.HistoryScreen
import com.thenummus.app.ui.importer.ImportScreen
import com.thenummus.app.ui.home.HomeScreen
import com.thenummus.app.ui.lists.ListEditorScreen
import com.thenummus.app.ui.lists.ListKind
import com.thenummus.app.ui.onboarding.OnboardingFlow
import com.thenummus.app.ui.lock.LockOfferScreen
import com.thenummus.app.ui.settings.ModeScreen
import com.thenummus.app.ui.settings.ProfileScreen
import com.thenummus.app.ui.settings.SettingsNav
import com.thenummus.app.ui.export.ExportScreen
import com.thenummus.app.ui.settings.SettingsScreen
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.trends.TrendsScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Home, Cards, Trends and History, side by side in one swipeable pager. */
@Serializable object TabsRoute
@Serializable object BalancesRoute
/** [entryId] set: edit that entry. Its name must match AddEntryViewModel.ENTRY_ID. */
@Serializable data class AddEntryRoute(val entryId: String? = null)
@Serializable object SettingsRoute
@Serializable object ProfileRoute
@Serializable object ExchangeRoute
@Serializable data class AboutRoute(val toUpdates: Boolean = false)
@Serializable object WidgetsRoute
/** [kind] is a ListKind name; must match ListEditorViewModel.KIND. */
@Serializable data class ListEditorRoute(val kind: String)
@Serializable object DeductionsRoute
@Serializable object ExportRoute
@Serializable object ImportRoute
@Serializable object ModeRoute
/** [deductionId] null: a new deduction. Its name must match DeductionEditViewModel.DEDUCTION_ID. */
@Serializable data class DeductionEditRoute(val deductionId: String? = null)

@Composable
fun NummusApp(appViewModel: AppViewModel = hiltViewModel()) {
    val state by appViewModel.state.collectAsStateWithLifecycle()
    val offerLock by appViewModel.offerLock.collectAsStateWithLifecycle()
    val showWelcome by appViewModel.showWelcome.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { appViewModel.onAppVisible() }

    Box(Modifier.fillMaxSize().background(Nummus.colors.background)) {
        when (val s = state) {
            FinanceState.Loading -> Splash()
            FinanceState.NeedsSetup -> OnboardingFlow()
            is FinanceState.Failed -> LoadError(s.error, appViewModel::retry)
            is FinanceState.Ready -> when {
                offerLock -> LockOfferScreen()
                showWelcome -> com.thenummus.app.ui.welcome.WelcomeScreen(onDone = appViewModel::welcomeDone)
                else -> MainNav()
            }
        }
    }
}

@Composable
private fun MainNav() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    // The four tabs sit side by side in one pager, so they can be swiped between.
    val tabs = rememberPagerState { Tab.entries.size }
    val scope = rememberCoroutineScope()
    val onTabs = destination?.hasRoute<TabsRoute>() == true
    val currentTab = if (onTabs) Tab.entries[tabs.targetPage] else null
    // The bar keeps showing its last tab while it slides out.
    var shownTab by remember { mutableStateOf(Tab.Home) }
    if (currentTab != null) shownTab = currentTab
    val goToTab: (Tab) -> Unit = { tab ->
        if (!onTabs) nav.popBackStack<TabsRoute>(inclusive = false)
        scope.launch { tabs.animateScrollToPage(tab.ordinal) }
    }

    Scaffold(
        containerColor = Nummus.colors.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        bottomBar = {
            // Slides away with the screen change instead of vanishing the moment a pushed screen starts.
            AnimatedVisibility(
                visible = currentTab != null,
                enter = slideInVertically(tween(PUSH_MS)) { it },
                exit = slideOutVertically(tween(PUSH_MS)) { it },
            ) {
                BottomBar(current = shownTab, onSelect = goToTab, onAdd = { nav.navigate(AddEntryRoute()) })
            }
        },
    ) { padding ->
        NavHost(
            nav,
            startDestination = TabsRoute,
            modifier = Modifier.padding(padding),
            // Add entry rises from the bottom, other screens slide in from the right.
            enterTransition = {
                when {
                    targetState.destination.isSheet() -> sheetIn()
                    else -> slideInHorizontally(tween(PUSH_MS)) { it / 4 } + fadeIn(tween(PUSH_MS))
                }
            },
            exitTransition = {
                when {
                    targetState.destination.isSheet() -> fadeOut(tween(PUSH_MS), targetAlpha = 0.6f)
                    else -> slideOutHorizontally(tween(PUSH_MS)) { -it / 8 } + fadeOut(tween(PUSH_MS))
                }
            },
            popEnterTransition = {
                when {
                    initialState.destination.isSheet() -> fadeIn(tween(PUSH_MS), initialAlpha = 0.6f)
                    else -> slideInHorizontally(tween(PUSH_MS)) { -it / 8 } + fadeIn(tween(PUSH_MS))
                }
            },
            popExitTransition = {
                when {
                    initialState.destination.isSheet() -> sheetOut()
                    else -> slideOutHorizontally(tween(PUSH_MS)) { it / 4 } + fadeOut(tween(PUSH_MS))
                }
            },
        ) {
            composable<TabsRoute> {
                // Back from another tab goes to Home first, as it did when tabs were separate screens.
                BackHandler(enabled = tabs.currentPage != Tab.Home.ordinal) { goToTab(Tab.Home) }
                HorizontalPager(tabs, Modifier.fillMaxSize(), key = { it }) { page ->
                    when (Tab.entries[page]) {
                        Tab.Home -> HomeScreen(onOpenSettings = { nav.navigate(SettingsRoute) }, onOpenTab = goToTab, onOpenBalances = { nav.navigate(BalancesRoute) },
                            onOpenRecurring = { id -> if (id == null) nav.navigate(DeductionsRoute) else nav.navigate(DeductionEditRoute(id)) },
                            onOpenExchange = { nav.navigate(ExchangeRoute) },
                            onOpenUpdates = { nav.navigate(AboutRoute(toUpdates = true)) },
                        )
                        Tab.Cards -> CardsScreen(onEditEntry = { nav.navigate(AddEntryRoute(entryId = it)) }, onOpenSettings = { nav.navigate(SettingsRoute) })
                        Tab.Trends -> TrendsScreen(onOpenSettings = { nav.navigate(SettingsRoute) })
                        Tab.History -> HistoryScreen(onEditEntry = { nav.navigate(AddEntryRoute(entryId = it)) }, onOpenSettings = { nav.navigate(SettingsRoute) })
                    }
                }
            }
            composable<BalancesRoute> { BalancesScreen(onBack = { nav.popBackStack() }) }
            composable<SettingsRoute> {
                SettingsScreen(
                    SettingsNav(
                        back = { nav.popBackStack() },
                        profile = { nav.navigate(ProfileRoute) },
                        exchange = { nav.navigate(ExchangeRoute) },
                        about = { nav.navigate(AboutRoute()) },
                        widgets = { nav.navigate(WidgetsRoute) },
                        categories = { nav.navigate(ListEditorRoute(ListKind.Categories.name)) },
                        paymentMethods = { nav.navigate(ListEditorRoute(ListKind.PaymentMethods.name)) },
                        deductions = { nav.navigate(DeductionsRoute) },
                        export = { nav.navigate(ExportRoute) },
                        import = { nav.navigate(ImportRoute) },
                        mode = { nav.navigate(ModeRoute) },
                    ),
                )
            }
            composable<ExportRoute> { ExportScreen(onBack = { nav.popBackStack() }) }
            composable<ImportRoute> { ImportScreen(onBack = { nav.popBackStack() }) }
            composable<ModeRoute> { ModeScreen(onBack = { nav.popBackStack() }) }
            composable<ProfileRoute> { ProfileScreen(onBack = { nav.popBackStack() }) }
            composable<ExchangeRoute> { com.thenummus.app.ui.exchange.ExchangeScreen(onBack = { nav.popBackStack() }) }
            composable<AboutRoute> { entry -> com.thenummus.app.ui.settings.AboutScreen(onBack = { nav.popBackStack() }, toUpdates = entry.toRoute<AboutRoute>().toUpdates) }
            composable<WidgetsRoute> { com.thenummus.app.ui.settings.WidgetsScreen(onBack = { nav.popBackStack() }) }
            composable<ListEditorRoute> { ListEditorScreen(onBack = { nav.popBackStack() }) }
            composable<DeductionsRoute> {
                DeductionsScreen(onBack = { nav.popBackStack() }, onEdit = { nav.navigate(DeductionEditRoute(it)) })
            }
            composable<DeductionEditRoute> { DeductionEditScreen(onDone = { nav.popBackStack() }) }
            composable<AddEntryRoute> { AddEntryScreen(onDone = { nav.popBackStack() }) }
        }

        // Opened from the import notification. After NavHost, so its graph is set by then.
        val openUpdates by com.thenummus.app.AppLinks.openUpdates.collectAsStateWithLifecycle()
        androidx.compose.runtime.LaunchedEffect(openUpdates) {
            if (openUpdates) {
                com.thenummus.app.AppLinks.openUpdates.value = false
                nav.navigate(AboutRoute(toUpdates = true)) { launchSingleTop = true }
            }
        }
        val openImport by com.thenummus.app.AppLinks.openImport.collectAsStateWithLifecycle()
        androidx.compose.runtime.LaunchedEffect(openImport) {
            if (openImport) {
                com.thenummus.app.AppLinks.openImport.value = false
                nav.navigate(ImportRoute) { launchSingleTop = true }
            }
        }
    }
}

private const val PUSH_MS = 280

private fun NavDestination.isSheet() = hasRoute<AddEntryRoute>()

private fun sheetIn(): EnterTransition = slideInVertically(tween(PUSH_MS)) { it / 3 } + fadeIn(tween(PUSH_MS))

private fun sheetOut(): ExitTransition = slideOutVertically(tween(PUSH_MS)) { it / 3 } + fadeOut(tween(PUSH_MS))

@Composable
private fun Splash() {
    StatusBarIcons(lightIcons = true)
    Box(Modifier.fillMaxSize().background(Nummus.colors.header), contentAlignment = Alignment.Center) {
        CoinMark(96.dp)
    }
}

@Composable
private fun LoadError(error: Throwable, onRetry: () -> Unit) {
    StatusBarIcons(lightIcons = Nummus.colors.isDark)
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Couldn't open your data", style = NummusType.heading, color = Nummus.colors.ink, textAlign = TextAlign.Center)
        Text(
            error.message ?: "Something went wrong while reading your files.",
            style = NummusType.body, color = Nummus.colors.muted, textAlign = TextAlign.Center,
        )
        NummusButton("Try again", onRetry)
    }
}
