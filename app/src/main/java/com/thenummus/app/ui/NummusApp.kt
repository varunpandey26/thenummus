package com.thenummus.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.thenummus.app.data.FinanceState
import com.thenummus.app.ui.balances.BalancesScreen
import com.thenummus.app.ui.cards.CardsScreen
import com.thenummus.app.ui.components.BottomBar
import com.thenummus.app.ui.components.CoinMark
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.Tab
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.deductions.DeductionEditScreen
import com.thenummus.app.ui.deductions.DeductionsScreen
import com.thenummus.app.ui.entry.AddEntryScreen
import com.thenummus.app.ui.history.HistoryScreen
import com.thenummus.app.ui.home.HomeScreen
import com.thenummus.app.ui.onboarding.OnboardingFlow
import com.thenummus.app.ui.settings.ProfileScreen
import com.thenummus.app.ui.settings.SettingsNav
import com.thenummus.app.ui.settings.SettingsScreen
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable object CardsRoute
@Serializable object BalancesRoute
@Serializable object HistoryRoute
/** [entryId] set: edit that entry. Its name must match AddEntryViewModel.ENTRY_ID. */
@Serializable data class AddEntryRoute(val entryId: String? = null)
@Serializable object SettingsRoute
@Serializable object ProfileRoute
@Serializable object CategoriesRoute
@Serializable object PaymentMethodsRoute
@Serializable object DeductionsRoute
/** [deductionId] null: a new deduction. Its name must match DeductionEditViewModel.DEDUCTION_ID. */
@Serializable data class DeductionEditRoute(val deductionId: String? = null)

@Composable
fun NummusApp(appViewModel: AppViewModel = hiltViewModel()) {
    val state by appViewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { appViewModel.onAppVisible() }

    Box(Modifier.fillMaxSize().background(Nummus.colors.background)) {
        when (val s = state) {
            FinanceState.Loading -> Splash()
            FinanceState.NeedsSetup -> OnboardingFlow()
            is FinanceState.Failed -> LoadError(s.error, appViewModel::retry)
            is FinanceState.Ready -> MainNav()
        }
    }
}

@Composable
private fun MainNav() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val currentTab = when {
        destination?.hasRoute<CardsRoute>() == true -> Tab.Cards
        destination?.hasRoute<BalancesRoute>() == true -> Tab.Balances
        destination?.hasRoute<HistoryRoute>() == true -> Tab.History
        destination?.hasRoute<HomeRoute>() == true -> Tab.Home
        else -> null
    }

    Scaffold(
        containerColor = Nummus.colors.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        bottomBar = {
            if (currentTab != null) {
                BottomBar(current = currentTab, onSelect = { nav.goToTab(it) }, onAdd = { nav.navigate(AddEntryRoute()) })
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = HomeRoute, modifier = Modifier.padding(padding)) {
            composable<HomeRoute> {
                HomeScreen(onOpenSettings = { nav.navigate(SettingsRoute) }, onOpenTab = { nav.goToTab(it) })
            }
            composable<CardsRoute> { CardsScreen(onEditEntry = { nav.navigate(AddEntryRoute(entryId = it)) }) }
            composable<BalancesRoute> { BalancesScreen() }
            composable<HistoryRoute> { HistoryScreen(onEditEntry = { nav.navigate(AddEntryRoute(entryId = it)) }) }
            composable<SettingsRoute> {
                SettingsScreen(
                    SettingsNav(
                        back = { nav.popBackStack() },
                        profile = { nav.navigate(ProfileRoute) },
                        categories = { nav.navigate(CategoriesRoute) },
                        paymentMethods = { nav.navigate(PaymentMethodsRoute) },
                        deductions = { nav.navigate(DeductionsRoute) },
                    ),
                )
            }
            composable<ProfileRoute> { ProfileScreen(onBack = { nav.popBackStack() }) }
            composable<CategoriesRoute> { ComingSoon("Categories", onBack = { nav.popBackStack() }) }
            composable<PaymentMethodsRoute> { ComingSoon("Payment methods", onBack = { nav.popBackStack() }) }
            composable<DeductionsRoute> {
                DeductionsScreen(onBack = { nav.popBackStack() }, onEdit = { nav.navigate(DeductionEditRoute(it)) })
            }
            composable<DeductionEditRoute> { DeductionEditScreen(onDone = { nav.popBackStack() }) }
            composable<AddEntryRoute> { AddEntryScreen(onDone = { nav.popBackStack() }) }
        }
    }
}

private fun NavHostController.goToTab(tab: Tab) {
    val route: Any = when (tab) {
        Tab.Home -> HomeRoute
        Tab.Cards -> CardsRoute
        Tab.Balances -> BalancesRoute
        Tab.History -> HistoryRoute
    }
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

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

/** Placeholder for screens that are designed but not built yet. */
@Composable
private fun ComingSoon(title: String, onBack: (() -> Unit)? = null) {
    StatusBarIcons(lightIcons = true)
    Column(Modifier.fillMaxSize()) {
        TitleHeader(title, onBack)
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Coming in the next build", style = NummusType.title, color = Nummus.colors.muted)
        }
    }
}
