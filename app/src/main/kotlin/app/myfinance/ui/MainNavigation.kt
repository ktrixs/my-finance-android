package app.myfinance.ui

import android.util.Log
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.reminders.OpenRequests
import app.myfinance.reminders.Opens
import app.myfinance.ui.activity.ActivityScreen
import app.myfinance.ui.binance.AddBinanceScreen
import app.myfinance.ui.binance.BinanceActions
import app.myfinance.ui.binance.BinanceConnectScreen
import app.myfinance.ui.binance.BinanceScreen
import app.myfinance.ui.binance.BuyUsdtScreen
import app.myfinance.ui.budgets.BudgetsScreen
import app.myfinance.ui.category.CategoryScreen
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.detail.TransactionScreen
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeScreen
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.independence.IndependenceScreen
import app.myfinance.ui.insights.InsightsScreen
import app.myfinance.ui.loans.LoansScreen
import app.myfinance.ui.plan.PlanScreen
import app.myfinance.ui.review.ReviewScreen
import app.myfinance.ui.rules.RulesScreen
import app.myfinance.ui.settings.SettingsScreen
import app.myfinance.ui.sort.SortScreen
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val ACTIVITY = "activity"
    const val INSIGHTS = "insights"
    const val BUDGETS = "budgets"
    const val TRANSACTION = "tx/{id}"
    const val CATEGORY = "category/{key}?month={month}&currency={currency}"
    const val BINANCE = "binance"
    const val ADD_BINANCE = "add-binance?type={type}"
    const val BUY_USDT = "buy-usdt?payment={payment}&usdt={usdt}"
    const val BINANCE_CONNECT = "binance-connect"
    const val SETTINGS = "settings"
    const val REVIEW = "review"
    const val SORT = "sort"
    const val RULES = "rules"
    const val LOANS = "loans"
    const val PLAN = "plan"
    const val INDEPENDENCE = "independence?share={share}"

    fun transaction(id: Long) = "tx/$id"

    fun addBinance(type: String? = null) = if (type == null) "add-binance" else "add-binance?type=$type"

    fun buyUsdt(paymentId: Long? = null) = if (paymentId == null) "buy-usdt" else "buy-usdt?payment=$paymentId"

    /** Picks the MoMo or I&M payment for a P2P buy that Binance told the app about. */
    fun payForUsdt(usdtTxId: Long) = "buy-usdt?usdt=$usdtTxId"

    /** Living off your savings, at the share you keep now or at [sharePercent]. */
    fun independence(sharePercent: Int? = null) = if (sharePercent == null) "independence" else "independence?share=$sharePercent"

    fun category(key: String, month: YearMonth? = null, currency: String = "RWF") =
        "category/$key?month=${month ?: YearMonth.now()}&currency=$currency"
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME(Routes.HOME, "Home", AppIcons.Home),
    ACTIVITY(Routes.ACTIVITY, "Activity", AppIcons.ReceiptLong),
    INSIGHTS(Routes.INSIGHTS, "Insights", AppIcons.Insights),
    BUDGETS(Routes.BUDGETS, "Budgets", AppIcons.Savings),
}

/** Settings every screen needs: whether amounts are hidden. */
@HiltViewModel
class MainViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    val hideAmounts: StateFlow<Boolean> = settings.settings.map { it.hideAmounts }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleHideAmounts() {
        viewModelScope.launch { settings.setHideAmounts(!hideAmounts.value) }
    }
}

private fun NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private val tabRoutes = Tab.entries.map { it.route }.toSet()

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch() =
    initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes

@Composable
fun MainNavigation(viewModel: MainViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val hide by viewModel.hideAmounts.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val onTab = route == null || route in tabRoutes
    // A tapped reminder can ask for a tab (the month in review opens Insights).
    val opens by OpenRequests.requests.collectAsStateWithLifecycle()
    LaunchedEffect(opens) {
        if (opens == Opens.INSIGHTS) {
            // A tab that can't open yet just leaves you on Home.
            runCatching { nav.openTab(Routes.INSIGHTS) }.onFailure { Log.w("MainNavigation", "Couldn't open Insights", it) }
        }
        if (opens != null) OpenRequests.done()
    }

    CompositionLocalProvider(LocalHideAmounts provides hide) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (onTab) {
                    NavigationBar(containerColor = AppTheme.colors.card, tonalElevation = 0.dp) {
                        Tab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = route == tab.route || (route == null && tab == Tab.HOME),
                                onClick = { if (route != tab.route) nav.openTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                ),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = Routes.HOME,
                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                enterTransition = {
                    if (isTabSwitch()) fadeIn(tween(200)) else slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(280)) + fadeIn(tween(280))
                },
                exitTransition = { if (isTabSwitch()) fadeOut(tween(150)) else fadeOut(tween(200)) },
                popEnterTransition = { fadeIn(tween(220)) },
                popExitTransition = {
                    if (isTabSwitch()) fadeOut(tween(150)) else slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(260)) + fadeOut(tween(260))
                },
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        HomeActions(
                            onToggleHide = viewModel::toggleHideAmounts,
                            onOpenReview = { nav.navigate(Routes.REVIEW) },
                            onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                            onOpenTransaction = { nav.navigate(Routes.transaction(it)) },
                            onOpenCategory = { nav.navigate(Routes.category(it)) },
                            onOpenInsights = { nav.openTab(Routes.INSIGHTS) },
                            onOpenActivity = { nav.openTab(Routes.ACTIVITY) },
                            onOpenBudgets = { nav.openTab(Routes.BUDGETS) },
                            onOpenSort = { nav.navigate(Routes.SORT) },
                            onOpenLoans = { nav.navigate(Routes.LOANS) },
                            onOpenBinance = { nav.navigate(Routes.BINANCE) },
                        ),
                    )
                }
                composable(Routes.ACTIVITY) {
                    ActivityScreen(
                        onOpenTransaction = { nav.navigate(Routes.transaction(it)) },
                        onAddBinance = { nav.navigate(Routes.BINANCE) },
                    )
                }
                composable(Routes.INSIGHTS) {
                    InsightsScreen(
                        onOpenCategory = { key, month, currency -> nav.navigate(Routes.category(key, month, currency)) },
                        onOpenSort = { nav.navigate(Routes.SORT) },
                        onOpenBudgets = { nav.openTab(Routes.BUDGETS) },
                        onOpenLoans = { nav.navigate(Routes.LOANS) },
                        onOpenIndependence = { nav.navigate(Routes.independence()) },
                    )
                }
                composable(Routes.BUDGETS) {
                    BudgetsScreen(onOpenPlan = { nav.navigate(Routes.PLAN) })
                }
                composable(Routes.TRANSACTION, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                    TransactionScreen(
                        onBack = { nav.popBackStack() },
                        onOpenLoans = { nav.navigate(Routes.LOANS) },
                        onBoughtUsdt = { nav.navigate(Routes.buyUsdt(it)) },
                        onOpenBinance = { nav.navigate(Routes.BINANCE) },
                        onOpenTransaction = { nav.navigate(Routes.transaction(it)) },
                        onPickPayment = { nav.navigate(Routes.payForUsdt(it)) },
                    )
                }
                composable(
                    Routes.CATEGORY,
                    arguments = listOf(
                        navArgument("key") { type = NavType.StringType },
                        navArgument("month") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument("currency") {
                            type = NavType.StringType
                            defaultValue = "RWF"
                        },
                    ),
                ) {
                    CategoryScreen(onBack = { nav.popBackStack() }, onOpenTransaction = { nav.navigate(Routes.transaction(it)) })
                }
                composable(Routes.BINANCE) {
                    BinanceScreen(
                        BinanceActions(
                            onBack = { nav.popBackStack() },
                            onBuy = { nav.navigate(Routes.buyUsdt(it)) },
                            onAdd = { nav.navigate(Routes.addBinance(it?.name)) },
                            onOpenTransaction = { nav.navigate(Routes.transaction(it)) },
                            onConnect = { nav.navigate(Routes.BINANCE_CONNECT) },
                            onPickPayment = { nav.navigate(Routes.payForUsdt(it)) },
                        ),
                    )
                }
                composable(Routes.BINANCE_CONNECT) {
                    BinanceConnectScreen(onBack = { nav.popBackStack() }, onConnected = { nav.popBackStack() })
                }
                composable(
                    Routes.ADD_BINANCE,
                    arguments = listOf(
                        navArgument("type") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) {
                    AddBinanceScreen(onDone = { nav.popBackStack() })
                }
                composable(
                    Routes.BUY_USDT,
                    arguments = listOf(
                        navArgument("payment") {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                        navArgument("usdt") {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                    ),
                ) {
                    BuyUsdtScreen(onDone = { nav.popBackStack() })
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenReview = { nav.navigate(Routes.REVIEW) },
                        onOpenRules = { nav.navigate(Routes.RULES) },
                        onOpenSort = { nav.navigate(Routes.SORT) },
                        onOpenLoans = { nav.navigate(Routes.LOANS) },
                        onConnectBinance = { nav.navigate(Routes.BINANCE_CONNECT) },
                    )
                }
                composable(Routes.REVIEW) {
                    ReviewScreen(onBack = { nav.popBackStack() })
                }
                composable(Routes.SORT) {
                    SortScreen(onBack = { nav.popBackStack() })
                }
                composable(Routes.RULES) {
                    RulesScreen(onBack = { nav.popBackStack() })
                }
                composable(Routes.PLAN) {
                    PlanScreen(
                        onBack = { nav.popBackStack() },
                        onOpenCategory = { key, month -> nav.navigate(Routes.category(key, month)) },
                        onOpenSort = { nav.navigate(Routes.SORT) },
                        onOpenIndependence = { nav.navigate(Routes.independence(it)) },
                    )
                }
                composable(
                    Routes.INDEPENDENCE,
                    arguments = listOf(
                        navArgument("share") {
                            type = NavType.IntType
                            defaultValue = 0
                        },
                    ),
                ) {
                    IndependenceScreen(
                        onBack = { nav.popBackStack() },
                        onOpenPlan = { nav.navigate(Routes.PLAN) },
                        onOpenSort = { nav.navigate(Routes.SORT) },
                    )
                }
                composable(Routes.LOANS) {
                    LoansScreen(onBack = { nav.popBackStack() }, onOpenTransaction = { nav.navigate(Routes.transaction(it)) })
                }
            }
        }
    }
}
