package app.myfinance.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavType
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
import app.myfinance.ui.home.HomeViewModel
import app.myfinance.ui.independence.IndependenceScreen
import app.myfinance.ui.insights.InsightsScreen
import app.myfinance.ui.loans.LoansScreen
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.plan.PlanScreen
import app.myfinance.ui.review.ReviewScreen
import app.myfinance.ui.rules.RulesScreen
import app.myfinance.ui.settings.SettingsScreen
import app.myfinance.ui.sort.SortScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

object Routes {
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

/** Settings every screen needs: whether amounts are hidden. */
@HiltViewModel
class MainViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    /** Null for the moment before the setting is read. */
    val hideAmounts: StateFlow<Boolean?> = settings.settings.map { it.hideAmounts }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun toggleHideAmounts() {
        viewModelScope.launch { settings.setHideAmounts(hideAmounts.value == false) }
    }
}

@Composable
fun MainNavigation(viewModel: MainViewModel = hiltViewModel()) {
    val screens = rememberScreens()
    // Hidden until it is known: an amount that should be hidden must not show for even one frame.
    val hide = viewModel.hideAmounts.collectAsStateWithLifecycle().value ?: true
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val touched = remember { LastTouched() }

    // A tapped reminder can ask for a tab (the month in review opens Insights).
    val opens by OpenRequests.requests.collectAsStateWithLifecycle()
    LaunchedEffect(opens) {
        if (opens == Opens.INSIGHTS) {
            screens.closeAll()
            tab = Tab.INSIGHTS
        }
        if (opens != null) OpenRequests.done()
    }

    CompositionLocalProvider(LocalHideAmounts provides hide) {
        Shell(screens, tab, onTab = { tab = it }, madeTabs(tab, touched), touched, page = { page ->
            when (page) {
                Tab.HOME -> HomeScreen(
                    HomeActions(
                        onToggleHide = viewModel::toggleHideAmounts,
                        onOpenReview = { screens.open(Routes.REVIEW) },
                        onOpenSettings = { screens.open(Routes.SETTINGS) },
                        onOpenTransaction = { screens.open(Routes.transaction(it)) },
                        onOpenCategory = { screens.open(Routes.category(it)) },
                        onOpenInsights = { tab = Tab.INSIGHTS },
                        onOpenActivity = { tab = Tab.ACTIVITY },
                        onOpenBudgets = { tab = Tab.BUDGETS },
                        onOpenSort = { screens.open(Routes.SORT) },
                        onOpenLoans = { screens.open(Routes.LOANS) },
                        onOpenBinance = { screens.open(Routes.BINANCE) },
                    ),
                )
                Tab.ACTIVITY -> ActivityScreen(
                    onOpenTransaction = { screens.open(Routes.transaction(it)) },
                    onAddBinance = { screens.open(Routes.BINANCE) },
                )
                Tab.INSIGHTS -> InsightsScreen(
                    onOpenCategory = { key, month, currency -> screens.open(Routes.category(key, month, currency)) },
                    onOpenSort = { screens.open(Routes.SORT) },
                    onOpenBudgets = { tab = Tab.BUDGETS },
                    onOpenLoans = { screens.open(Routes.LOANS) },
                    onOpenIndependence = { screens.open(Routes.independence()) },
                )
                Tab.BUDGETS -> BudgetsScreen(onOpenPlan = { screens.open(Routes.PLAN) })
            }
        }) { mainScreens(screens) }
    }
}

/**
 * The tabs that have been put together. Once Home has something to show and nobody is touching the screen, the
 * others are made one by one, so opening them later is only a matter of showing them.
 */
@Composable
private fun madeTabs(current: Tab, touched: LastTouched, home: HomeViewModel = hiltViewModel()): Collection<Tab> {
    val made = remember { mutableStateListOf<Tab>() }
    LaunchedEffect(current) { if (current !in made) made += current }
    LaunchedEffect(Unit) {
        home.state.first { !it.loading }
        delay(HOME_FIRST_MS)
        Tab.entries.forEach { tab ->
            if (tab in made) return@forEach
            touched.quietFor(QUIET_MS)
            made += tab
            delay(BETWEEN_TABS_MS)
        }
    }
    return made
}

/** Every screen that opens over the tabs. */
private fun OverTabs.mainScreens(screens: Screens) {
    screen(Routes.TRANSACTION, listOf(navArgument("id") { type = NavType.LongType })) { onBack ->
        TransactionScreen(
            onBack = onBack,
            onOpenLoans = { screens.open(Routes.LOANS) },
            onBoughtUsdt = { screens.open(Routes.buyUsdt(it)) },
            onOpenBinance = { screens.open(Routes.BINANCE) },
            onOpenTransaction = { screens.open(Routes.transaction(it)) },
            onPickPayment = { screens.open(Routes.payForUsdt(it)) },
        )
    }
    screen(
        Routes.CATEGORY,
        listOf(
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
    ) { onBack -> CategoryScreen(onBack = onBack, onOpenTransaction = { screens.open(Routes.transaction(it)) }) }
    screen(Routes.BINANCE) { onBack ->
        BinanceScreen(
            BinanceActions(
                onBack = onBack,
                onBuy = { screens.open(Routes.buyUsdt(it)) },
                onAdd = { screens.open(Routes.addBinance(it?.name)) },
                onOpenTransaction = { screens.open(Routes.transaction(it)) },
                onConnect = { screens.open(Routes.BINANCE_CONNECT) },
                onPickPayment = { screens.open(Routes.payForUsdt(it)) },
            ),
        )
    }
    screen(Routes.BINANCE_CONNECT) { onBack -> BinanceConnectScreen(onBack = onBack, onConnected = onBack) }
    screen(
        Routes.ADD_BINANCE,
        listOf(
            navArgument("type") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) { onBack -> AddBinanceScreen(onDone = onBack) }
    screen(
        Routes.BUY_USDT,
        listOf(
            navArgument("payment") {
                type = NavType.LongType
                defaultValue = -1L
            },
            navArgument("usdt") {
                type = NavType.LongType
                defaultValue = -1L
            },
        ),
    ) { onBack -> BuyUsdtScreen(onDone = onBack) }
    screen(Routes.SETTINGS) { onBack ->
        SettingsScreen(
            onBack = onBack,
            onOpenReview = { screens.open(Routes.REVIEW) },
            onOpenRules = { screens.open(Routes.RULES) },
            onOpenSort = { screens.open(Routes.SORT) },
            onOpenLoans = { screens.open(Routes.LOANS) },
            onConnectBinance = { screens.open(Routes.BINANCE_CONNECT) },
        )
    }
    screen(Routes.REVIEW) { onBack -> ReviewScreen(onBack = onBack) }
    screen(Routes.SORT) { onBack -> SortScreen(onBack = onBack) }
    screen(Routes.RULES) { onBack -> RulesScreen(onBack = onBack) }
    screen(Routes.PLAN) { onBack ->
        PlanScreen(
            onBack = onBack,
            onOpenCategory = { key, month -> screens.open(Routes.category(key, month)) },
            onOpenSort = { screens.open(Routes.SORT) },
            onOpenIndependence = { screens.open(Routes.independence(it)) },
        )
    }
    screen(
        Routes.INDEPENDENCE,
        listOf(
            navArgument("share") {
                type = NavType.IntType
                defaultValue = 0
            },
        ),
    ) { onBack ->
        IndependenceScreen(
            onBack = onBack,
            onOpenPlan = { screens.open(Routes.PLAN) },
            onOpenSort = { screens.open(Routes.SORT) },
        )
    }
    screen(Routes.LOANS) { onBack -> LoansScreen(onBack = onBack, onOpenTransaction = { screens.open(Routes.transaction(it)) }) }
}

/** Long enough for Home to finish coming in. */
private const val HOME_FIRST_MS = 1_300L
private const val QUIET_MS = 700L
private const val BETWEEN_TABS_MS = 350L
