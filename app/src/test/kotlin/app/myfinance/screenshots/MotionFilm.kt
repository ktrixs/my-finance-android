package app.myfinance.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.navArgument
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.settings.AppSettings
import app.myfinance.data.settings.Appearance
import app.myfinance.ingest.AccountsNews
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.parser.Wallet
import app.myfinance.pay.FilledIn
import app.myfinance.pay.MomoSim
import app.myfinance.pay.Opened
import app.myfinance.pay.PayRoute
import app.myfinance.sms.StandInSms
import app.myfinance.ui.Lockable
import app.myfinance.ui.OverTabs
import app.myfinance.ui.RootState
import app.myfinance.ui.Routes
import app.myfinance.ui.Shell
import app.myfinance.ui.Tab
import app.myfinance.ui.activity.ActivityContent
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.budgets.BudgetsContent
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.category.CategoryContent
import app.myfinance.ui.category.CategoryStateBuilder
import app.myfinance.ui.components.JustFiled
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.LocalSorting
import app.myfinance.ui.components.Sorting
import app.myfinance.ui.detail.TransactionContent
import app.myfinance.ui.detail.TransactionDetail
import app.myfinance.ui.home.AccountActions
import app.myfinance.ui.home.AccountContent
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeContent
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.home.TodayActions
import app.myfinance.ui.home.TodayContent
import app.myfinance.ui.insights.InsightsActions
import app.myfinance.ui.insights.InsightsContent
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.land.Season
import app.myfinance.ui.land.StartScreen
import app.myfinance.ui.lock.LockContent
import app.myfinance.ui.lock.LockUiState
import app.myfinance.ui.lock.PinChoice
import app.myfinance.ui.motion.AppStart
import app.myfinance.ui.motion.ColourChange
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.collectWhenSeen
import app.myfinance.ui.onboarding.OnboardingActions
import app.myfinance.ui.onboarding.OnboardingContent
import app.myfinance.ui.onboarding.OnboardingUiState
import app.myfinance.ui.onboarding.Step
import app.myfinance.ui.pay.BoughtToken
import app.myfinance.ui.pay.PayActions
import app.myfinance.ui.pay.PayContent
import app.myfinance.ui.pay.PayForm
import app.myfinance.ui.pay.PayStep
import app.myfinance.ui.pay.PayTab
import app.myfinance.ui.pay.PayTabActions
import app.myfinance.ui.pay.PayTabContent
import app.myfinance.ui.pay.PayText
import app.myfinance.ui.pay.PayUi
import app.myfinance.ui.pay.StartedActions
import app.myfinance.ui.pay.StartedContent
import app.myfinance.ui.pay.StartedUi
import app.myfinance.ui.pay.TokenUi
import app.myfinance.ui.pay.nextPage
import app.myfinance.ui.payee.PayeeActions
import app.myfinance.ui.payee.PayeeContent
import app.myfinance.ui.payee.PayeeStateBuilder
import app.myfinance.ui.plan.PlanBasis
import app.myfinance.ui.plan.PlanContent
import app.myfinance.ui.plan.PlanStateBuilder
import app.myfinance.ui.rememberScreens
import app.myfinance.ui.settings.SettingsActions
import app.myfinance.ui.settings.SettingsChanges
import app.myfinance.ui.settings.SettingsContent
import app.myfinance.ui.settings.SettingsFacts
import app.myfinance.ui.theme.MyFinanceTheme
import app.myfinance.ui.theme.isDark
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Films a walk through the app with made-up data, every frame of it, so movement can be looked at without a phone.
 * Runs only with -Pfilm, which writes the frames (60 a second) to app/build/film: the tabs in light and dark, a
 * payment, from Home's cards back to Home, and the app going from light to dark in Settings.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class MotionFilm {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val plan = PlanSettings(salaryMinor = 865_000, savePercent = 20)
    private val december = YearMonth.of(2026, 12)
    private val out by lazy { File(System.getProperty("film.dir")!!) }
    private var frames = 0
    private var finger: Offset? = null

    private val home = MutableStateFlow(HomeUiState(today = data.today))
    private var tab by mutableStateOf(Tab.HOME)
    private val payTab = MutableStateFlow(PayTab.build(data.payData(), data.payAt))
    private var form by mutableStateOf(PayForm())
    private var payment by mutableStateOf<StartedUi?>(null)
    private var month by mutableStateOf(december)
    private var made by mutableStateOf(setOf(Tab.HOME))
    private var ledger by mutableStateOf(data.ledger)
    private var flow by mutableStateOf(FlowFilter.ALL)
    private val filed = mutableStateOf(emptyMap<Long, JustFiled>())
    private val sorting = Sorting(
        filed,
        onFile = { item, category -> filed.value += item.id to JustFiled.of(ledger, ledger.rows.first { it.id == item.id }, category, everyTime = true) },
        onUndo = { id -> filed.value += id to filed.value.getValue(id).copy(takenBack = true) },
    )
    private var hidden by mutableStateOf(false)
    private var news by mutableStateOf<AccountsNews?>(null)
    private var appearance by mutableStateOf(Appearance.LIGHT)

    @Test
    fun light() = film("light", dark = false) { tabs() }

    @Test
    fun dark() = film("dark", dark = true) { tabs() }

    @Test
    fun paying() = film("paying", dark = true) { paying() }

    @Test
    fun colours() = film("colours", dark = false) { colours() }

    /** Home when its figures are only read once it is there, as on a phone that takes its time. */
    @Test
    @Config(qualifiers = PHONE)
    fun late() = film("late", dark = false) {}

    /** Today's figure, whose sun lights up point by point, and the page it grows into. */
    @Test
    @Config(qualifiers = PHONE)
    fun today() = film("today", dark = false) { intoToday() }

    @Test
    @Config(qualifiers = PHONE)
    fun todayDark() = film("today-dark", dark = true) { intoToday() }

    /** A payment gets its category where it is listed, and gives it back; then all of those that have none yet. */
    @Test
    @Config(qualifiers = PHONE)
    fun sorting() = film("sorting", dark = false) { sorting() }

    @Test
    @Config(qualifiers = PHONE)
    fun sortingDark() = film("sorting-dark", dark = true) { sorting() }

    /** From a name in Insights to the page of everything there, another month on it, and back. */
    @Test
    @Config(qualifiers = PHONE)
    fun names() = film("names", dark = false) { intoAShop() }

    @Test
    @Config(qualifiers = PHONE)
    fun namesDark() = film("names-dark", dark = true) { intoAShop() }

    /** From the field on the Pay tab to the page with everyone on it, and to someone found there. Then to them by their circle. */
    @Test
    @Config(qualifiers = PHONE)
    fun anyone() = film("anyone", dark = false) { findSomeone() }

    @Test
    @Config(qualifiers = PHONE)
    fun anyoneDark() = film("anyone-dark", dark = true) { findSomeone() }

    /** Insights with its reasons: the small ones unfold, then a line at the end of the page does, and another month comes in. */
    @Test
    @Config(qualifiers = PHONE)
    fun why() = film("why", dark = false) { findOutWhy() }

    @Test
    @Config(qualifiers = PHONE)
    fun whyDark() = film("why-dark", dark = true) { findOutWhy() }

    private fun Camera.findOutWhy() {
        tap(tab(Tab.INSIGHTS))
        roll(1_600)
        scene("month")
        tap(compose.onNodeWithContentDescription("Previous month").getBoundsInRoot())
        roll(1_200)
        tap(compose.onNodeWithContentDescription("Next month").getBoundsInRoot())
        roll(1_200)
        scene("everything else")
        repeat(2) {
            tap(text("Everything else"))
            roll(1_000)
        }
        scene("lines")
        val fees = hasText("Fees & charges") and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)
        // The bar at the bottom lies over the last 140 dp of the page.
        while (compose.onAllNodes(fees).fetchSemanticsNodes().isEmpty() || compose.onNode(fees).getBoundsInRoot().bottom.value > 760) {
            swipe(Offset(200f, 640f), Offset(200f, 340f), 200)
            roll(700)
        }
        repeat(2) {
            tap(compose.onNode(fees).getBoundsInRoot())
            roll(1_100)
        }
        scene("all")
        while (compose.onAllNodesWithText("All 13").fetchSemanticsNodes().isEmpty() || text("All 13").top.value < 100) {
            swipe(Offset(200f, 340f), Offset(200f, 640f), 200)
            roll(700)
        }
        repeat(2) {
            tap(text(if (it == 0) "All 13" else "Show less"))
            roll(1_100)
        }
    }

    private fun Camera.findSomeone() {
        tap(tab(Tab.PAY))
        roll(1_600)
        scene("field")
        tap(text(PayText.ANYONE))
        roll(1_300)
        scene("typed")
        // The phone's keyboard isn't in the picture.
        form = form.looking("al")
        roll(900)
        scene("how much")
        tap(text("MTN, 0780 000 001"))
        roll(1_200)
        tap(text("6"))
        roll(500)
        tap(back())
        roll(900)
        tap(back())
        roll(1_000)
        scene("again")
        // The other one with this name is for airtime.
        val circles = compose.onAllNodesWithText("Aline")
        tap(List(circles.fetchSemanticsNodes().size) { circles[it].getBoundsInRoot() }.minBy { it.left })
        roll(1_300)
        tap(back())
        roll(1_000)
    }

    private fun Camera.intoAShop() {
        tap(tab(Tab.INSIGHTS))
        roll(1_000)
        // The other tabs name the shop too, and are there under this one.
        fun paidMost(): Float? = if (compose.onAllNodesWithText("Paid most").fetchSemanticsNodes().isEmpty()) null else text("Paid most").bottom.value
        while (paidMost().let { it == null || it > 520 }) {
            swipe(Offset(200f, 640f), Offset(200f, 240f), 200)
            roll(700)
        }
        scene("shop")
        val shops = compose.onAllNodesWithText(SHOP)
        tap(List(shops.fetchSemanticsNodes().size) { shops[it].getBoundsInRoot() }.filter { it.top.value > paidMost()!! }.minBy { it.top })
        roll(1_300)
        scene("month")
        val bars = compose.onNodeWithContentDescription("Jul: ", substring = true).getBoundsInRoot()
        val october = bars.left + (bars.right - bars.left) * (3.5f / 6)
        tap(DpRect(october, bars.top, october, bars.bottom))
        roll(900)
        scene("list")
        swipe(Offset(200f, 640f), Offset(200f, 340f), 260)
        roll(900)
        scene("back")
        tap(back())
        roll(900)
    }

    private fun Camera.sorting() {
        tap(tab(Tab.ACTIVITY))
        roll(1_100)
        scene("file")
        file(Categories.GROCERIES)
        scene("undo")
        tap(text("Undo"))
        roll(SAVED)
        ledger = data.ledger
        roll(900)
        filed.value = emptyMap()
        roll(300)
        scene("to sort")
        tap(text("To sort: 6"))
        roll(1_000)
        repeat(2) { file(Categories.SHOPPING) }
        scene("another page")
        filed.value = emptyMap()
        roll(900)
    }

    /** The list knows it a moment after the tap, as when it is read again. */
    private fun Camera.file(category: Category) {
        tap(compose.onAllNodesWithContentDescription("File under ${category.name}").onFirst().getBoundsInRoot())
        roll(SAVED)
        val key = ledger.rows.first { it.id == filed.value.keys.last() }.categorized.matchKey
        fun Categorized.filed() = if (matchKey == key) copy(category = category, source = CategorySource.RULE) else this
        ledger = ledger.copy(rows = ledger.rows.map { it.copy(categorized = it.categorized.filed(), inRwf = it.inRwf.filed()) })
        roll(1_300)
    }

    private fun Camera.intoToday() {
        scene("page")
        tap(compose.onNodeWithContentDescription("left today", substring = true).getBoundsInRoot())
        roll(1_300)
        swipe(Offset(200f, 700f), Offset(200f, 250f), 260)
        roll(1_000)
        scene("back")
        tap(back())
        roll(900)
    }

    /** All of it in one go: the app opens, a finger goes back along Home's hills, then round the tabs and into a payment. */
    @Test
    @Config(qualifiers = PHONE)
    fun whole() = opens("whole", dark = false, Season.HOLIDAYS) {
        scene("days")
        alongHills("Your total on each", from = 381f, to = 150f)
        for (next in listOf(Tab.ACTIVITY, Tab.PAY, Tab.INSIGHTS)) {
            scene(next.label)
            tap(tab(next))
            roll(1_100)
        }
        alongHills("Spending added up day by day", from = 278f, to = 110f)
        scene(Tab.BUDGETS.label)
        tap(tab(Tab.BUDGETS))
        roll(1_100)
        scene("payment")
        tap(tab(Tab.ACTIVITY))
        roll(900)
        tap(text("Airtime"))
        roll(1_300)
        tap(back())
        roll(700)
        tap(tab(Tab.HOME))
        roll(900)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun wholeDark() = opens("whole-dark", dark = true, Season.HOLIDAYS) {
        for (next in listOf(Tab.ACTIVITY, Tab.PAY, Tab.INSIGHTS, Tab.BUDGETS, Tab.HOME)) {
            scene(next.label)
            tap(tab(next))
            roll(1_000)
        }
    }

    /** The first moments of the app, from the logo that Android shows before it, until the PIN has opened it. */
    @Test
    @Config(qualifiers = PHONE)
    fun startLocked() = opens("start-holidays", dark = false, Season.HOLIDAYS)

    @Test
    @Config(qualifiers = PHONE)
    fun startLockedDark() = opens("start-holidays-dark", dark = true, Season.HOLIDAYS)

    @Test
    @Config(qualifiers = PHONE)
    fun startEveryDay() = opens("start-every-day", dark = false, Season.EVERY_DAY)

    @Test
    @Config(qualifiers = PHONE)
    fun startEveryDayDark() = opens("start-every-day-dark", dark = true, Season.EVERY_DAY)

    @Test
    @Config(qualifiers = PHONE)
    fun startNewYear() = opens("start-new-year", dark = false, Season.NEW_YEAR)

    @Test
    @Config(qualifiers = PHONE)
    fun startNewYearDark() = opens("start-new-year-dark", dark = true, Season.NEW_YEAR)

    @Test
    @Config(qualifiers = PHONE)
    fun startNew() = start("start-setup", dark = false) { OnboardingContent(OnboardingUiState(), StandInSms(available = false), season = Season.EVERY_DAY) }

    @Test
    @Config(qualifiers = PHONE)
    fun startNewDark() = start("start-setup-dark", dark = true) { OnboardingContent(OnboardingUiState(), StandInSms(available = false), season = Season.HOLIDAYS) }

    /** From the PIN page into the app, whose tab the PIN page's land turns into. */
    @Test
    @Config(qualifiers = PHONE)
    fun unlockHome() = unlock("unlock-home", dark = false, Season.EVERY_DAY, Tab.HOME)

    @Test
    @Config(qualifiers = PHONE)
    fun unlockHomeDark() = unlock("unlock-home-dark", dark = true, Season.HOLIDAYS, Tab.HOME)

    @Test
    @Config(qualifiers = PHONE)
    fun unlockActivity() = unlock("unlock-activity", dark = false, Season.HOLIDAYS, Tab.ACTIVITY)

    @Test
    @Config(qualifiers = PHONE)
    fun unlockPay() = unlock("unlock-pay", dark = true, Season.EVERY_DAY, Tab.PAY)

    @Test
    @Config(qualifiers = PHONE)
    fun unlockInsights() = unlock("unlock-insights", dark = false, Season.EVERY_DAY, Tab.INSIGHTS)

    @Test
    @Config(qualifiers = PHONE)
    fun unlockBudgets() = unlock("unlock-budgets", dark = true, Season.NEW_YEAR, Tab.BUDGETS)

    private fun unlock(name: String, dark: Boolean, season: Season, on: Tab) {
        val dir = folder(name)
        home.value = loadedHome()
        tab = on
        made = Tab.entries.toSet()
        var pin by mutableStateOf("")
        compose.setContent {
            MyFinanceTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Lockable(
                        if (pin.length < 4) RootState.LOCKED else RootState.UNLOCKED,
                        over = { _, leaves -> LockContent(LockUiState(pin, length = 4, biometricEnabled = true), onDigit = { pin += it }, onFingerprint = {}, season = season, leaves = leaves) },
                    ) { App() }
                }
            }
        }
        with(Camera(dir)) {
            compose.mainClock.advanceTimeBy(1_200)
            for (digit in "2580") {
                tap(text("$digit"))
                roll(64)
            }
            roll(1_300)
        }
    }

    /** The end of the setup: the PIN is chosen, and with its last digit the strip of sky over the pages turns into Home. */
    @Test
    @Config(qualifiers = PHONE)
    fun setUp() = setUp("set-up", dark = false)

    @Test
    @Config(qualifiers = PHONE)
    fun setUpDark() = setUp("set-up-dark", dark = true)

    private fun setUp(name: String, dark: Boolean) {
        val dir = folder(name)
        home.value = SampleData.FirstDay.home()
        var state by mutableStateOf(OnboardingUiState(step = Step.MOMO))
        var root by mutableStateOf(RootState.ONBOARDING)
        val pin = PinChoice()
        val actions = OnboardingActions(onNext = { state = state.copy(step = Step.PIN) }, onFinish = { state = state.copy(finishing = true) })
        compose.setContent {
            MyFinanceTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Lockable(
                        root,
                        over = { _, leaves -> OnboardingContent(state, StandInSms(available = false), actions, pin, Season.EVERY_DAY, leaves) },
                    ) { App() }
                }
            }
        }
        with(Camera(dir)) {
            compose.mainClock.advanceTimeBy(1_200)
            tap(text("Next"))
            roll(700)
            for (digit in "2580") {
                tap(text("$digit"))
                roll(90)
            }
            tap(text("Next"))
            roll(700)
            for (digit in "2580") {
                tap(text("$digit"))
                roll(90)
            }
            roll(250)
            root = RootState.UNLOCKED
            roll(1_900)
        }
    }

    /** The first day: a month as an example, and the first message of one's own that takes its place. */
    @Test
    @Config(qualifiers = PHONE)
    fun firstMessage() = firstMessage("first-message", dark = false)

    @Test
    @Config(qualifiers = PHONE)
    fun firstMessageDark() = firstMessage("first-message-dark", dark = true)

    private fun firstMessage(name: String, dark: Boolean) {
        val payday = PlanSettings(nextPayday = LocalDate.of(2027, 1, 5))
        val budget = listOf(Budget(null, 350_000))
        film(name, dark, first = { SampleData.FirstDay.home() }) {
            scene("payday")
            home.value = SampleData.FirstDay.home(payday)
            roll(900)
            scene("budget")
            home.value = SampleData.FirstDay.home(payday, budget)
            roll(900)
            scene("message")
            home.value = SampleData.FirstDay.homeAfterFirst(payday, budget)
            roll(2_200)
        }
    }

    /** Round all five tabs, whose lands turn into each other, and in a hurry past one at the end. */
    @Test
    @Config(qualifiers = PHONE)
    fun around() = around("around", dark = false)

    @Test
    @Config(qualifiers = PHONE)
    fun aroundDark() = around("around-dark", dark = true)

    private fun around(name: String, dark: Boolean) = film(name, dark) {
        for (next in listOf(Tab.ACTIVITY, Tab.PAY, Tab.INSIGHTS, Tab.BUDGETS, Tab.HOME)) {
            scene(next.label)
            tap(tab(next))
            roll(900)
        }
        scene("hurry")
        tap(tab(Tab.ACTIVITY))
        roll(120)
        tap(tab(Tab.PAY))
        roll(700)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun checking() = checking("checking", dark = false)

    @Test
    @Config(qualifiers = PHONE)
    fun checkingDark() = checking("checking-dark", dark = true)

    /** Home is drawn down: first not far enough, then until the accounts are asked. A payment comes in, and the next time none. */
    private fun checking(name: String, dark: Boolean) = film(name, dark) {
        scene("a little")
        swipe(Offset(180f, 330f), Offset(186f, 420f), 300)
        roll(600)
        scene("far enough")
        swipe(Offset(180f, 330f), Offset(190f, 540f), 560, rests = 160)
        roll(1_200)
        scene("a payment")
        home.value = paidHome(home.value)
        roll(250)
        news = AccountsNews.Told(news!!.let { it as AccountsNews.Asking }.accounts, new = 1, silent = emptyList())
        roll(2_300)
        news = null
        roll(1_000)
        scene("nothing")
        swipe(Offset(180f, 330f), Offset(190f, 540f), 400)
        roll(900)
        news = AccountsNews.Told(listOf("MoMo", "I&M"), new = 0, silent = listOf("I&M"))
        roll(500)
        scene("scrolled on")
        swipe(Offset(200f, 700f), Offset(200f, 420f), 260)
        roll(700)
        news = null
        roll(400)
        scene("in Activity")
        tap(tab(Tab.ACTIVITY))
        roll(900)
        swipe(Offset(180f, 380f), Offset(190f, 590f), 480, rests = 100)
        roll(1_100)
        scene("another tab meanwhile")
        tap(tab(Tab.HOME))
        roll(1_000)
        news = AccountsNews.Told(listOf("MoMo", "I&M", "Binance"), new = 0, silent = emptyList())
        roll(1_500)
        news = null
        roll(700)
    }

    /** The app from the moment Android hands over to it until the PIN has opened it on Home, and what comes [then]. */
    private fun opens(name: String, dark: Boolean, season: Season, then: Camera.() -> Unit = {}) {
        home.value = loadedHome()
        made = Tab.entries.toSet()
        var pin by mutableStateOf("")
        start(name, dark, then) {
            Lockable(
                if (pin.length < 4) RootState.LOCKED else RootState.UNLOCKED,
                over = { _, leaves -> LockContent(LockUiState(pin, length = 4, biometricEnabled = true), onDigit = { pin += it }, onFingerprint = {}, season = season, leaves = leaves) },
            ) { App() }
        }
    }

    private fun start(name: String, dark: Boolean, then: Camera.() -> Unit = {}, page: @Composable () -> Unit) {
        val dir = folder(name)
        val start = AppStart()
        var known by mutableStateOf(false)
        compose.setContent {
            MyFinanceTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (known) {
                        LaunchedEffect(start) { start.run() }
                        CompositionLocalProvider(LocalAppStart provides start, content = page)
                    } else {
                        StartScreen()
                    }
                }
            }
        }
        with(Camera(dir)) {
            roll(96)
            known = true
            start.seen()
            roll(2_600)
            if (compose.onAllNodesWithText("5").fetchSemanticsNodes().isEmpty()) return
            for (digit in "2580") {
                tap(text("$digit"))
                roll(110)
            }
            roll(1_300)
            then()
        }
    }

    /** A finger along the hills that [say] this, from today to an earlier day, and off again. Both are given in dp from the left. */
    private fun Camera.alongHills(say: String, from: Float, to: Float) {
        val hills = compose.onNodeWithContentDescription(say, substring = true).getBoundsInRoot()
        val high = (hills.top + hills.bottom).value / 2
        swipe(Offset(from, high), Offset(to, high), 1_500, rests = 400)
        roll(900)
    }

    private fun folder(name: String): File {
        assumeTrue("only with -Pfilm", System.getProperty("film.dir") != null)
        compose.mainClock.autoAdvance = false
        return File(out, name).also {
            it.deleteRecursively()
            it.mkdirs()
        }
    }

    private fun film(name: String, dark: Boolean, first: () -> HomeUiState = ::loadedHome, scenes: Camera.() -> Unit) {
        val dir = folder(name)
        appearance = if (dark) Appearance.DARK else Appearance.LIGHT
        compose.setContent {
            ColourChange(appearance.isDark()) {
                MyFinanceTheme(it) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App() }
                }
            }
        }
        with(Camera(dir)) {
            scene("open")
            roll(150)
            home.value = first()
            roll(1_900)
            made = Tab.entries.toSet()
            scenes()
        }
    }

    private fun Camera.tabs() {
        scene("scroll")
        swipe(Offset(180f, 620f), Offset(180f, 250f), 260)
        roll(1_250)
        swipe(Offset(180f, 250f), Offset(180f, 690f), 220)
        roll(900)

        scene("hide")
        tap(compose.onNodeWithContentDescription("Hide amounts").getBoundsInRoot())
        roll(1_100)
        tap(compose.onNodeWithContentDescription("Show amounts").getBoundsInRoot())
        roll(1_200)

        scene("activity")
        tap(tab(Tab.ACTIVITY))
        roll(950)
        tap(text("Airtime"))
        roll(1_100)
        tap(back())
        roll(650)

        scene("insights")
        tap(tab(Tab.INSIGHTS))
        roll(1_400)
        swipe(Offset(64f, 510f), Offset(212f, 480f), 1_300)
        roll(350)
        tap(compose.onNodeWithContentDescription("Previous month").getBoundsInRoot())
        roll(1_150)
        tap(compose.onNodeWithContentDescription("Next month").getBoundsInRoot())
        roll(1_100)
        swipe(Offset(180f, 620f), Offset(180f, 330f), 240)
        roll(900)
        tap(text("Groceries"))
        roll(1_250)
        tap(back())
        roll(650)

        scene("budgets")
        tap(tab(Tab.BUDGETS))
        roll(1_250)
        swipe(Offset(180f, 620f), Offset(180f, 420f), 240)
        roll(900)
        // The one for the budget of the month comes first, then the one for the plan.
        tap(text("Change"))
        roll(1_200)
        swipe(ruler(), ruler() - Offset(70f, 0f), 700)
        roll(700)
        tap(back())
        roll(650)
        tap(tab(Tab.HOME))
        roll(800)
    }

    private fun Camera.paying() {
        scene("account")
        tap(text("MoMo"))
        roll(1_300)
        swipe(Offset(300f, 190f), Offset(90f, 190f), 1_100)
        roll(500)
        tap(back())
        roll(900)

        scene("pay")
        tap(tab(Tab.PAY))
        roll(1_600)

        scene("how much")
        tap(text("Electricity"))
        roll(1_300)
        "10000".forEach {
            tap(text("$it"))
            roll(230)
        }
        roll(900)
        tap(text("Pay 10,000 RWF"))
        roll(1_500)

        scene("paid")
        val token = TokenUi("12345-67890-11111-22222", "39.1", "Home")
        payment = payment!!.copy(
            status = PaymentStatus.PAID,
            paid = StartedUi.Paid(PAID_ID, amountMinor = 10_000, feeMinor = 0, balanceMinor = 592_300, name = null, category = Categories.UTILITIES, token = token),
        )
        val at = data.today.atTime(21, 58).toInstant(data.offset).toEpochMilli()
        home.value = paidHome(home.value)
        val (meter, others) = payTab.value.again.partition { it.payee.digits == "12345678901" }
        payTab.value = payTab.value.copy(
            momoMinor = 592_300,
            momoAt = at,
            again = meter + others,
            token = BoughtToken(PAID_ID, token, 10_000, at, data.offset.totalSeconds),
            tokenIsNew = true,
            tokens = payTab.value.tokens + 1,
        )
        roll(2_200)
        tap(text("Done"))
        roll(2_200)

        scene("home")
        tap(tab(Tab.HOME))
        roll(3_400)
    }

    private fun Camera.colours() {
        scene("settings")
        tap(compose.onNodeWithContentDescription("Settings").getBoundsInRoot())
        roll(1_300)
        scene("dark")
        tap(text("Dark"))
        roll(1_600)
        scene("light")
        tap(text("Light"))
        roll(1_300)
        scene("dark home")
        tap(text("Dark"))
        roll(1_100)
        tap(back())
        roll(1_300)
    }

    /** Home once 10,000 went to electricity from MoMo. */
    private fun paidHome(before: HomeUiState): HomeUiState {
        val momo = before.accounts.first { it.card.type == Wallet.MOMO }
        val row = momo.recent.first().copy(id = PAID_ID, title = "MTN Cash Power", signedMinor = -10_000, time = "21:58", category = Categories.UTILITIES, subtitle = Categories.UTILITIES.name)
        val card = momo.card.copy(amountMinor = momo.card.amountMinor!! - 10_000, note = "Today 21:58")
        return before.copy(
            totalMinor = before.totalMinor!! - 10_000,
            recent = listOf(row.copy(subtitle = "${row.subtitle} · MoMo")) + before.recent.dropLast(1),
            wallets = before.wallets.map { if (it.type == Wallet.MOMO) card else it },
            accounts = before.accounts.map { if (it === momo) it.copy(card = card, recent = listOf(row) + it.recent.dropLast(1)) else it },
        )
    }

    private fun check() {
        news = AccountsNews.Asking(listOf("MoMo", "I&M", "Binance"))
    }

    private fun loadedHome() = HomeStateBuilder.build(
        data.summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset,
        bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null), binance = data.binanceState,
        plan = plan,
    )

    @Composable
    private fun App() {
        val screens = rememberScreens()
        val touched = remember { LastTouched() }
        val justFiled = filed.value.keys
        val activity = remember(ledger, flow, justFiled) { ActivityStateBuilder.build(ledger, data.wallets, "", WalletFilter.ALL, flow, data.today, justFiled) }
        val budgets = remember { BudgetsStateBuilder.build(data.ledger, data.budgets, true, data.today, plan, data.summaries, data.binanceState) }
        CompositionLocalProvider(LocalHideAmounts provides hidden, LocalSorting provides sorting) {
            Shell(
                screens,
                tab,
                onTab = { tab = it },
                made = made,
                touched = touched,
                page = { page ->
                    when (page) {
                        Tab.HOME -> {
                            val shown by home.collectWhenSeen { it.loading }
                            HomeContent(
                                shown,
                                momoAlertsOff = false,
                                HomeActions(
                                    onToggleHide = { hidden = !hidden },
                                    onOpenSettings = { screens.open(Routes.SETTINGS) },
                                    onOpenAccount = { screens.open(Routes.account(it)) },
                                    onOpenToday = { screens.open(Routes.TODAY) },
                                    onCheck = ::check,
                                ),
                                news = news,
                            )
                        }
                        Tab.ACTIVITY -> ActivityContent(
                            activity,
                            query = "",
                            onFlow = { flow = it },
                            onOpenTransaction = { screens.open(Routes.transaction(it)) },
                            onCheck = ::check,
                            news = news,
                        )
                        Tab.PAY -> {
                            val shown by payTab.collectWhenSeen { it.loading }
                            fun open(from: PayForm) {
                                form = from
                                screens.open(PAY)
                            }
                            val actions = PayTabActions(
                                onFind = { open(PayForm(anyone = true)) },
                                onPay = { open(PayForm(it.to)) },
                                onPayAgain = { again -> open(PayUi.to(again.payee.digits!!, again.route, data.payData())!!) },
                            )
                            PayTabContent(shown, actions, today = data.today, zone = data.offset)
                        }
                        Tab.INSIGHTS -> InsightsContent(
                            remember(month) { InsightsStateBuilder.build(data.ledger, data.budgets, month, "RWF", data.today) },
                            InsightsActions(
                                onMonth = { month = it },
                                onOpenCategory = { key, m, currency -> screens.open(Routes.category(key, m, currency)) },
                                onOpenPayee = { key, m, currency -> screens.open(Routes.payee(key, m, currency)) },
                            ),
                        )
                        Tab.BUDGETS -> BudgetsContent(budgets, onOpenPlan = { screens.open(Routes.PLAN) })
                    }
                },
            ) { screens() }
        }
    }

    private fun OverTabs.screens() {
        screen(Routes.TRANSACTION) { onBack ->
            val row = data.ledger.rows.first { it.entity.counterparty == "Airtime" }
            TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today, onBack = onBack)
        }
        screen(Routes.CATEGORY) { onBack ->
            CategoryContent(remember { CategoryStateBuilder.build(data.ledger, data.budgets, Categories.GROCERIES.key, december, "RWF", data.today) }, onBack)
        }
        screen(Routes.PAYEE) { onBack ->
            var picked by remember { mutableStateOf<YearMonth?>(null) }
            val state = remember(picked) { PayeeStateBuilder.build(data.ledger, entry.arguments!!.getString("key")!!, data.today, picked = picked) }
            PayeeContent(state, PayeeActions(onBack = onBack, onMonth = { picked = it }))
        }
        screen(Routes.PLAN) { onBack ->
            var saved by remember { mutableIntStateOf(20) }
            val basis = remember { PlanBasis.from(data.ledger, data.today) }
            PlanContent(remember(saved) { PlanStateBuilder.build(basis, "865000", saved, true) }, onSavePercent = { saved = it }, onBack = onBack)
        }
        screen(PAY) { onBack -> Payment(onBack) }
        screen(Routes.ACCOUNT, listOf(navArgument("wallet") { type = NavType.StringType })) { onBack ->
            val shown by home.collectWhenSeen { it.loading }
            AccountContent(shown, Wallet.valueOf(entry.arguments!!.getString("wallet")!!), AccountActions(onBack = onBack))
        }
        screen(Routes.TODAY) { onBack ->
            val shown by home.collectWhenSeen { it.loading }
            TodayContent(shown, TodayActions(onBack = onBack))
        }
        screen(Routes.SETTINGS) { onBack ->
            SettingsContent(
                AppSettings(appearance = appearance, hideAmounts = hidden, ownerName = "Sample Owner"),
                SettingsFacts(
                    listOf(Wallet.MOMO to "Reads MoMo's SMS as they arrive", Wallet.IM_BANK to "Checked just now", Wallet.BINANCE to "Synced 19 Dec 2026, 21:40"),
                    rules = 3, fingerprint = true,
                ),
                SettingsActions(onBack = onBack),
                SettingsChanges(onAppearance = { appearance = it }, onHideAmounts = { hidden = it }),
            )
        }
    }

    @Composable
    private fun Payment(onBack: () -> Unit) {
        val known = remember { data.payData() }
        AnimatedContent(payment, contentKey = { it == null }, transitionSpec = { nextPage() }, label = "payment") { started ->
            if (started != null) {
                StartedContent(started, opened = Opened.DIALLED, actions = StartedActions(onBack = onBack))
            } else {
                PayContent(
                    form,
                    remember(form) { PayUi.build(form, known, data.today.atTime(21, 57), MomoSim.among(emptyList(), null, null)) },
                    PayActions(
                        onBack = { if (form.step == PayStep.HOW_MUCH) form = form.copy(step = PayStep.WHO) else onBack() },
                        onQuery = { form = form.looking(it) },
                        onPick = { form = form.withPayee(it) },
                        onWho = { form = form.copy(step = PayStep.WHO) },
                        onAmount = { form = form.withAmount(it) },
                        onType = { form = form.typing(it) },
                        onTakeBack = { form = form.takingBack() },
                        onPay = { payment = waiting },
                    ),
                    today = data.today,
                    zone = data.offset,
                    typesAtOnce = form == PayForm(anyone = true),
                )
            }
        }
    }

    private val waiting = StartedUi(
        id = 1, status = PaymentStatus.WAITING, route = PayRoute.ELECTRICITY, name = "Electricity for Home", to = "Meter 12345678901", nameAtMtn = null,
        amountMinor = 10_000, digits = "12345678901", filledIn = FilledIn.ALL, startedAt = Long.MAX_VALUE / 2,
    )

    private fun tab(tab: Tab): DpRect = compose.onAllNodesWithText(tab.label).onLast().getBoundsInRoot()

    /** The last [text] that can be tapped: on the page in front, as those of the closed tabs are found too, and not under the bar, where there is one. */
    private fun text(text: String): DpRect {
        val under = compose.onRoot().getBoundsInRoot().bottom - UNDER_THE_BAR
        val bar = placed(Tab.HOME.label).any { it.bottom > under }
        return placed(text).last { !bar || it.bottom < under }
    }

    private fun placed(text: String): List<DpRect> {
        val texts = compose.onAllNodesWithText(text)
        return texts.fetchSemanticsNodes().withIndex().filter { it.value.layoutInfo.isPlaced }.map { texts[it.index].getBoundsInRoot() }
    }

    private fun back(): DpRect = compose.onNodeWithContentDescription("Back").getBoundsInRoot()

    /** A place on the plan's ruler, in dp. */
    private fun ruler(): Offset = compose.onNodeWithContentDescription("Share of the salary saved", substring = true).getBoundsInRoot().let {
        Offset((it.left + it.right).value / 2, (it.top + it.bottom).value / 2)
    }

    /** Moves the clock on frame by frame and keeps each one, with a dot where the finger is. Places are in dp. */
    private inner class Camera(private val dir: File) {
        private val pixels = compose.density.density
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66808080 }

        fun scene(name: String) = File(dir, "scenes.txt").appendText("$frames $name\n")

        fun roll(millis: Int) = repeat(millis / FRAME) {
            compose.mainClock.advanceTimeBy(FRAME.toLong(), ignoreFrameDuration = true)
            val taken = compose.onRoot().captureToImage().asAndroidBitmap()
            val picture = taken.copy(Bitmap.Config.ARGB_8888, true)
            finger?.let { Canvas(picture).drawCircle(it.x * pixels, it.y * pixels, 20 * pixels, dot) }
            File(dir, "%05d.jpg".format(frames++)).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 94, it) }
            // More than a thousand of these would not fit in memory.
            picture.recycle()
            taken.recycle()
        }

        fun tap(place: DpRect) {
            touchDown(Offset((place.left + place.right).value / 2, (place.top + place.bottom).value / 2))
            roll(90)
            touchUp()
        }

        /** At its end the finger [rests] for so many milliseconds before it is lifted. */
        fun swipe(from: Offset, to: Offset, millis: Int, rests: Int = 0) {
            touchDown(from)
            val steps = millis / FRAME
            for (step in 1..steps) {
                finger = lerp(from, to, step.toFloat() / steps)
                compose.onRoot().performTouchInput { moveTo(finger!! * pixels, delayMillis = FRAME.toLong()) }
                roll(FRAME)
            }
            roll(rests)
            touchUp()
        }

        private fun touchDown(at: Offset) {
            finger = at
            compose.onRoot().performTouchInput { down(at * pixels) }
        }

        private fun touchUp() {
            compose.onRoot().performTouchInput { up() }
            finger = null
        }
    }

    private companion object {
        const val FRAME = 16
        const val PAY = "pay"

        /** How long it takes until the lists know what was filed. */
        const val SAVED = 180
        const val PAID_ID = 990_001L
        const val SHOP = "Hillview Market"
        const val PHONE = "w411dp-h914dp-420dpi"

        /** The bar along the bottom with what the phone has under it. */
        val UNDER_THE_BAR = 64.dp
    }
}
