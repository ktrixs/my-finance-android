package app.myfinance.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.PersonNames
import app.myfinance.parser.Wallet
import app.myfinance.pay.PayRoute
import app.myfinance.reminders.Opens
import app.myfinance.ui.activity.ActivityScreen
import app.myfinance.ui.activity.ActivityViewModel
import app.myfinance.ui.binance.AddBinanceScreen
import app.myfinance.ui.binance.BinanceActions
import app.myfinance.ui.binance.BinanceConnectScreen
import app.myfinance.ui.binance.BinanceScreen
import app.myfinance.ui.binance.BuyUsdtScreen
import app.myfinance.ui.budgets.BudgetsScreen
import app.myfinance.ui.category.CategoryScreen
import app.myfinance.ui.components.ExampleSheet
import app.myfinance.ui.components.LocalExplainExample
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.detail.TransactionScreen
import app.myfinance.ui.home.AccountActions
import app.myfinance.ui.home.AccountScreen
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeScreen
import app.myfinance.ui.home.HomeViewModel
import app.myfinance.ui.home.TodayActions
import app.myfinance.ui.home.TodayScreen
import app.myfinance.ui.independence.IndependenceScreen
import app.myfinance.ui.insights.InsightsScreen
import app.myfinance.ui.loans.LoansScreen
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.pay.PayScreen
import app.myfinance.ui.pay.PayTabActions
import app.myfinance.ui.pay.PayTabScreen
import app.myfinance.ui.pay.PayViewModel
import app.myfinance.ui.pay.TokensScreen
import app.myfinance.ui.payee.PayeeScreen
import app.myfinance.ui.plan.PlanScreen
import app.myfinance.ui.review.ReviewScreen
import app.myfinance.ui.rules.RulesScreen
import app.myfinance.ui.settings.AccountSettingsScreen
import app.myfinance.ui.settings.SettingsActions
import app.myfinance.ui.settings.SettingsScreen
import app.myfinance.ui.sort.SortScreen
import app.myfinance.ui.sort.Sorter
import app.myfinance.ui.sort.SortsPayments
import app.myfinance.ui.untold.UntoldScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

object Routes {
    const val TRANSACTION = "tx/{id}"
    const val CATEGORY = "category/{key}?month={month}&currency={currency}"
    const val PAYEE = "payee/{key}?month={month}&currency={currency}"
    const val BINANCE = "binance"
    const val ADD_BINANCE = "add-binance?type={type}"
    const val BUY_USDT = "buy-usdt?payment={payment}&usdt={usdt}"
    const val BINANCE_CONNECT = "binance-connect"
    const val SETTINGS = "settings"
    const val ACCOUNT_SETTINGS = "settings/{wallet}"
    const val REVIEW = "review"
    const val SORT = "sort"
    const val RULES = "rules"
    const val LOANS = "loans"
    const val PLAN = "plan"
    const val INDEPENDENCE = "independence?share={share}"
    const val PAY = "pay/{kind}?tx={tx}&loan={loan}&to={to}&contacts={contacts}"
    const val TOKENS = "tokens"
    const val TODAY = "today"
    const val UNTOLD = "untold"
    const val ACCOUNT = "account/{wallet}"

    /** One account's own page. Binance has a page of its own kind. */
    fun account(wallet: Wallet) = "account/${wallet.name}"

    /** How one account's messages reach the app, and whether it is shown. */
    fun accountSettings(wallet: Wallet) = "settings/${wallet.name}"

    fun transaction(id: Long) = "tx/$id"

    fun addBinance(type: String? = null) = if (type == null) "add-binance" else "add-binance?type=$type"

    fun buyUsdt(paymentId: Long? = null) = if (paymentId == null) "buy-usdt" else "buy-usdt?payment=$paymentId"

    /** Picks the MoMo or I&M payment for USDT that Binance told the app about. */
    fun payForUsdt(usdtTxId: Long) = "buy-usdt?usdt=$usdtTxId"

    /** Living off your savings, at the share you keep now or at [sharePercent]. */
    fun independence(sharePercent: Int? = null) = if (sharePercent == null) "independence" else "independence?share=$sharePercent"

    /** Paying from MoMo, by [route]: to a number on MTN or Airtel, a shop, your bank or a bill. [to] is one the app knows, by number. */
    fun pay(route: PayRoute, to: String? = null) = "pay/${route.name}" + if (to == null) "" else "?to=${Uri.encode(to)}"

    /** Paying from MoMo, whoever is typed or picked there: from your [contacts], which open at once then. */
    fun payAnyone(contacts: Boolean = false) = "pay/${PayViewModel.ANYONE}" + if (contacts) "?contacts=true" else ""

    /** Paying whoever got the payment [txId], again. */
    fun payAgain(txId: Long) = "${pay(PayRoute.MOMO_NUMBER)}?tx=$txId"

    /** Paying back what is owed on a loan, by its key. */
    fun payBack(loan: String) = "${pay(PayRoute.MOMO_NUMBER)}?loan=${Uri.encode(loan)}"

    fun category(key: String, month: YearMonth? = null, currency: String = "RWF") =
        "category/$key?month=${month ?: YearMonth.now()}&currency=$currency"

    /**
     * The page of a shop or a person, by the key their payments have in common. It opens at the [month] of a list of what you
     * paid, or at the latest with anything in it.
     */
    fun payee(key: String, month: YearMonth? = null, currency: String = "RWF") =
        "payee/${Uri.encode(key)}?currency=$currency" + if (month == null) "" else "&month=$month"
}

/** What every screen goes by: whether amounts are hidden, what files a payment where it is listed, and what explains an example. */
@HiltViewModel
class MainViewModel @Inject constructor(private val settings: SettingsRepository, val sorter: Sorter) : ViewModel() {
    /** Null for the moment before the setting is read. */
    val hideAmounts: StateFlow<Boolean?> = settings.settings.map { it.hideAmounts }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun toggleHideAmounts() {
        viewModelScope.launch { settings.setHideAmounts(hideAmounts.value == false) }
    }

    /** From now on what isn't there yet is said to be missing, without made-up payments in its place. */
    fun takeExampleAway() {
        viewModelScope.launch { settings.takeExampleAway() }
    }
}

@Composable
fun MainNavigation(
    viewModel: MainViewModel = hiltViewModel(),
    home: HomeViewModel = hiltViewModel(),
    activity: ActivityViewModel = hiltViewModel(),
    requests: OpenRequests = viewModel(),
) {
    var explaining by rememberSaveable { mutableStateOf(false) }
    val screens = rememberScreens(explainExample = { explaining = true })
    // Hidden until it is known: an amount that should be hidden must not show for even one frame.
    val hide = viewModel.hideAmounts.collectAsStateWithLifecycle().value ?: true
    // What is paid is paid from MoMo: without it there is no Pay.
    val pays by remember(home) { home.state.map { it.loading || it.momoShown }.distinctUntilChanged() }.collectAsStateWithLifecycle(true)
    val tabs = remember(pays) { if (pays) Tab.entries else Tab.entries - Tab.PAY }
    var chosen by rememberSaveable { mutableStateOf(Tab.HOME) }
    val tab = if (chosen in tabs) chosen else Tab.HOME
    val touched = remember { LastTouched() }

    // A tapped notification can ask for a tab (the month in review opens Insights), and a shortcut for paying.
    val opens by requests.requests.collectAsStateWithLifecycle()
    LaunchedEffect(opens) {
        val asked = opens ?: return@LaunchedEffect
        if (asked == Opens.INSIGHTS) {
            screens.closeAll()
            chosen = Tab.INSIGHTS
        }
        if (asked == Opens.TO_SORT) {
            screens.closeAll()
            activity.showToSort()
            chosen = Tab.ACTIVITY
        }
        if (asked == Opens.PLAN) {
            screens.closeAll()
            screens.open(Routes.PLAN)
        }
        asked.pays?.let { route ->
            screens.closeAll()
            screens.open(Routes.pay(route))
        }
        requests.done()
    }

    // What was just filed can be taken back where it was, for as long as you stay on that page.
    LaunchedEffect(tab, screens) { screens.nav.currentBackStackEntryFlow.collect { viewModel.sorter.turnPage() } }
    LifecycleStartEffect(viewModel.sorter) {
        viewModel.sorter.turnPage()
        onStopOrDispose {}
    }

    ForEveryScreen(hide, viewModel.sorter, explainExample = { explaining = true }) {
        Shell(screens, tab, onTab = { chosen = it }, madeTabs(tabs, tab, touched, home), touched, tabs, page = { page ->
            when (page) {
                Tab.HOME -> HomeScreen(
                    HomeActions(
                        onToggleHide = viewModel::toggleHideAmounts,
                        onOpenReview = { screens.open(Routes.REVIEW) },
                        onOpenSettings = { screens.open(Routes.SETTINGS) },
                        onConnectBank = { screens.open(Routes.accountSettings(Wallet.IM_BANK)) },
                        onOpenToday = { screens.open(Routes.TODAY) },
                        onOpenTransaction = screens::openPayment,
                        onOpenInsights = { chosen = Tab.INSIGHTS },
                        onOpenActivity = {
                            activity.showAllOf(null)
                            chosen = Tab.ACTIVITY
                        },
                        onOpenAccount = { screens.open(Routes.account(it)) },
                        onMakePlan = { screens.open(Routes.PLAN) },
                        onOpenLoans = { screens.open(Routes.LOANS) },
                        onOpenPayee = { screens.open(Routes.payee(it)) },
                        onOpenBinance = { screens.open(Routes.BINANCE) },
                    ),
                )
                Tab.ACTIVITY -> ActivityScreen(
                    onOpenTransaction = screens::openPayment,
                    onOpenPayee = { screens.open(Routes.payee(it)) },
                    onAddBinance = { screens.open(Routes.BINANCE) },
                )
                Tab.PAY -> PayTabScreen(
                    PayTabActions(
                        onFind = { screens.open(Routes.payAnyone()) },
                        onContacts = { screens.open(Routes.payAnyone(contacts = true)) },
                        onPay = { screens.open(Routes.pay(it)) },
                        onPayAgain = { screens.open(Routes.pay(it.route, to = it.payee.digits)) },
                        onOpenTokens = { screens.open(Routes.TOKENS) },
                    ),
                )
                Tab.INSIGHTS -> InsightsScreen(
                    onOpenCategory = { key, month, currency -> screens.open(Routes.category(key, month, currency)) },
                    onOpenPayee = { key, month, currency -> screens.open(Routes.payee(key, month, currency)) },
                    onOpenSort = { screens.open(Routes.SORT) },
                    onOpenBudgets = { chosen = Tab.BUDGETS },
                    onOpenLoans = { screens.open(Routes.LOANS) },
                    onOpenIndependence = { screens.open(Routes.independence()) },
                    onOpenUntold = { screens.open(Routes.UNTOLD) },
                )
                Tab.BUDGETS -> BudgetsScreen(onOpenPlan = { screens.open(Routes.PLAN) })
            }
        }) {
            mainScreens(
                screens,
                home,
                onOpenActivity = { account ->
                    activity.showAllOf(account)
                    chosen = Tab.ACTIVITY
                    screens.closeAll()
                },
                onOpenBudgets = {
                    chosen = Tab.BUDGETS
                    screens.closeAll()
                },
            )
        }
        if (explaining) {
            ExampleSheet(
                onWithout = {
                    explaining = false
                    // What is open over the tabs is about the example.
                    screens.closeAll()
                    viewModel.takeExampleAway()
                },
                onDismiss = { explaining = false },
            )
        }
    }
}

@Composable
private fun ForEveryScreen(hideAmounts: Boolean, sorter: Sorter, explainExample: () -> Unit, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalHideAmounts provides hideAmounts, LocalExplainExample provides explainExample) { SortsPayments(sorter, content) }

/**
 * The tabs that have been put together. Once Home has something to show and nobody is touching the screen, the
 * others are made one by one, so opening them later is only a matter of showing them.
 */
@Composable
private fun madeTabs(tabs: List<Tab>, current: Tab, touched: LastTouched, home: HomeViewModel): Collection<Tab> {
    val made = remember { mutableStateListOf<Tab>() }
    val there by rememberUpdatedState(tabs)
    LaunchedEffect(current) { if (current !in made) made += current }
    LaunchedEffect(Unit) {
        home.state.first { !it.loading }
        delay(HOME_FIRST_MS)
        Tab.entries.forEach { tab ->
            if (tab in made || tab !in there) return@forEach
            touched.quietFor(QUIET_MS)
            made += tab
            delay(BETWEEN_TABS_MS)
        }
    }
    return made
}

/** Every screen that opens over the tabs. [onOpenActivity] shows everything on one account, in its tab, and [onOpenBudgets] that tab. */
private fun OverTabs.mainScreens(screens: Screens, home: HomeViewModel, onOpenActivity: (Wallet) -> Unit, onOpenBudgets: () -> Unit) {
    screen(Routes.TODAY) { onBack ->
        TodayScreen(TodayActions(onBack, onOpenTransaction = screens::openPayment, onOpenBudgets), home)
    }
    screen(Routes.UNTOLD) { onBack -> UntoldScreen(onBack, onOpenTransaction = screens::openPayment, home) }
    screen(Routes.ACCOUNT, listOf(WALLET)) { onBack ->
        // What the page shows is part of what Home knows.
        val wallet = wallet()
        AccountScreen(
            wallet,
            AccountActions(
                onBack = onBack,
                onOpenSettings = { screens.open(Routes.accountSettings(wallet)) },
                onOpenTransaction = screens::openPayment,
                onOpenActivity = { onOpenActivity(wallet) },
                onPay = { screens.open(Routes.pay(it)) },
                onOpenUntold = { screens.open(Routes.UNTOLD) },
            ),
            home,
        )
    }
    screen(Routes.TRANSACTION, listOf(navArgument("id") { type = NavType.LongType })) { onBack ->
        TransactionScreen(
            onBack = onBack,
            onOpenLoans = { screens.open(Routes.LOANS) },
            onBoughtUsdt = { screens.open(Routes.buyUsdt(it)) },
            onOpenBinance = { screens.open(Routes.BINANCE) },
            onOpenTransaction = screens::openPayment,
            onOpenPayee = { if (screens.cameFromPayee(it)) onBack() else screens.open(Routes.payee(it)) },
            onPickPayment = { screens.open(Routes.payForUsdt(it)) },
            onPayAgain = { screens.open(Routes.payAgain(it)) },
        )
    }
    screen(
        Routes.PAY,
        listOf(
            navArgument("kind") { type = NavType.StringType },
            navArgument("tx") {
                type = NavType.LongType
                defaultValue = -1L
            },
            navArgument("loan") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("to") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
            navArgument("contacts") {
                type = NavType.BoolType
                defaultValue = false
            },
        ),
    ) { onBack ->
        PayScreen(
            onBack = onBack,
            onOpenTransaction = screens::openPayment,
            onOpenSettings = { screens.open(Routes.accountSettings(Wallet.MOMO)) },
            onPaid = home::paid,
        )
    }
    screen(Routes.TOKENS) { onBack -> TokensScreen(onBack, onOpenTransaction = screens::openPayment) }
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
    ) { onBack ->
        CategoryScreen(
            onBack = onBack,
            onOpenTransaction = screens::openPayment,
            onOpenPayee = { key, month, currency -> screens.open(Routes.payee(key, month, currency)) },
        )
    }
    screen(
        Routes.PAYEE,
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
    ) { onBack ->
        PayeeScreen(
            onBack = onBack,
            onOpenTransaction = screens::openPayment,
            onPayAgain = { screens.open(Routes.payAgain(it)) },
            onPayBack = { screens.open(Routes.payBack(it)) },
        )
    }
    screen(Routes.BINANCE) { onBack ->
        BinanceScreen(
            BinanceActions(
                onBack = onBack,
                onBuy = { screens.open(Routes.buyUsdt(it)) },
                onAdd = { screens.open(Routes.addBinance(it?.name)) },
                onOpenTransaction = screens::openPayment,
                onConnect = { screens.open(Routes.BINANCE_CONNECT) },
                onPickPayment = { screens.open(Routes.payForUsdt(it)) },
                onConnectGmail = { screens.open(Routes.accountSettings(Wallet.IM_BANK)) },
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
            SettingsActions(
                onBack = onBack,
                onOpenAccount = { screens.open(Routes.accountSettings(it)) },
                onOpenReview = { screens.open(Routes.REVIEW) },
                onOpenRules = { screens.open(Routes.RULES) },
                onOpenSort = { screens.open(Routes.SORT) },
                onOpenLoans = { screens.open(Routes.LOANS) },
            ),
        )
    }
    screen(Routes.ACCOUNT_SETTINGS, listOf(WALLET)) { onBack ->
        AccountSettingsScreen(wallet(), onBack, onConnectBinance = { screens.open(Routes.BINANCE_CONNECT) })
    }
    screen(Routes.REVIEW) { onBack -> ReviewScreen(onBack, onOpenTransaction = screens::openPayment) }
    screen(Routes.SORT) { onBack -> SortScreen(onBack, onOpenTransaction = screens::openPayment) }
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
    screen(Routes.LOANS) { onBack -> LoansScreen(onBack, onOpenPayee = { screens.open(Routes.payee(it)) }) }
}

/** Whether the page on top was opened from the page of [payee], by whatever spelling of them, which is then right under it. */
private fun Screens.cameFromPayee(payee: String): Boolean {
    val key = nav.previousBackStackEntry?.takeIf { it.destination.route == Routes.PAYEE }?.arguments?.getString("key") ?: return false
    return key == payee || PersonNames.same(key.substringAfter(':'), payee.substringAfter(':'))
}

private val WALLET = navArgument("wallet") { type = NavType.StringType }

/** Which account a page is of. */
private fun OverTabs.Place.wallet() = Wallet.valueOf(checkNotNull(entry.arguments?.getString("wallet")))

/** Long enough for Home to finish coming in. */
private const val HOME_FIRST_MS = 1_300L
private const val BETWEEN_TABS_MS = 350L
