package app.myfinance.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import app.myfinance.data.IndependenceInputs
import app.myfinance.data.IndependenceSettings
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.parser.Wallet
import app.myfinance.pay.MomoSim
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.activity.ActivityContent
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.binance.BinanceActions
import app.myfinance.ui.binance.BinanceContent
import app.myfinance.ui.binance.BinanceUi
import app.myfinance.ui.budgets.BudgetsContent
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.category.CategoryContent
import app.myfinance.ui.category.CategoryStateBuilder
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.detail.TransactionContent
import app.myfinance.ui.detail.TransactionDetail
import app.myfinance.ui.home.AccountContent
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeContent
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.home.TodayContent
import app.myfinance.ui.independence.IndependenceContent
import app.myfinance.ui.independence.IndependenceStateBuilder
import app.myfinance.ui.insights.Folded
import app.myfinance.ui.insights.InsightsContent
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.insights.MonthsToPickFrom
import app.myfinance.ui.loans.LoansContent
import app.myfinance.ui.loans.LoansStateBuilder
import app.myfinance.ui.pay.PayContent
import app.myfinance.ui.pay.PayForm
import app.myfinance.ui.pay.PayTab
import app.myfinance.ui.pay.PayTabContent
import app.myfinance.ui.pay.PayUi
import app.myfinance.ui.pay.TokensContent
import app.myfinance.ui.payee.PayeeActions
import app.myfinance.ui.payee.PayeeContent
import app.myfinance.ui.payee.PayeeStateBuilder
import app.myfinance.ui.plan.PlanBasis
import app.myfinance.ui.plan.PlanContent
import app.myfinance.ui.plan.PlanStateBuilder
import app.myfinance.ui.theme.MyFinanceTheme
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** With "Hide amounts" on, no screen may show or read out how much money there is, came in or went out. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h6000dp-mdpi", application = Application::class)
class HiddenAmountsTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val december = YearMonth.of(2026, 12)

    private fun check(content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalHideAmounts provides true) {
                MyFinanceTheme { Surface(Modifier.fillMaxSize(), content = content) }
            }
        }
        val words = words(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        assertTrue("the screen has something on it", words.size > 5)
        assertEquals("amounts in clear", emptyList<String>(), words.filter { AMOUNT.containsMatchIn(it.replace(RATE, "")) })
    }

    /** What is written in [node] and below it, or read out for it. A box to type in shows what you type. */
    private fun words(node: SemanticsNode): List<String> = if (SemanticsActions.SetText in node.config) emptyList() else listOfNotNull(
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
        node.config.getOrNull(SemanticsProperties.StateDescription),
    ) + node.children.flatMap(::words)

    @Test
    fun `the first frame after hiding has no trace of the old figure`() {
        var hidden by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalHideAmounts provides hidden) {
                MyFinanceTheme {
                    Column {
                        for (minor in listOf(1_234_567L, 8_888_888L)) RollingAmount(minor, "RWF", Modifier.testTag("$minor"), TextStyle(fontSize = 40.sp), Color.Black)
                    }
                }
            }
        }
        fun pictures() = listOf("1234567", "8888888").map { compose.onNodeWithTag(it).captureToImage().asAndroidBitmap() }
        compose.mainClock.advanceTimeBy(3_000)
        assertFalse("two different figures look different", pictures().let { (one, other) -> one.sameAs(other) })

        hidden = true
        compose.waitForIdle()
        for (frame in 1..3) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("in frame $frame", pictures().let { (one, other) -> one.sameAs(other) })
        }
    }

    @Test
    fun betting() = check { CategoryContent(CategoryStateBuilder.build(data.bettingLedger, data.budgets, "betting", december, "RWF", data.today)) }

    /** The one payout that was a win for part of it, and says how much. */
    @Test
    fun `a betting payout`() = check {
        val row = data.bettingLedger.rows.single { it.entity.amountMinor == 60_000L && it.categorized.category.key == "betting" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    private val homeState = HomeStateBuilder.build(
        data.summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset,
        bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null), binance = data.binanceState,
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    )

    @Test
    fun home() = check { HomeContent(homeState, momoAlertsOff = false, actions = HomeActions()) }

    /** With a budget of your own among the first steps. */
    @Test
    fun homeOfAnExample() = check { HomeContent(SampleData.FirstDay.home(budgets = listOf(Budget(null, 350_000))), momoAlertsOff = false, actions = HomeActions()) }

    @Test
    fun today() = check { TodayContent(homeState) }

    @Test
    fun account() = check { AccountContent(homeState, Wallet.MOMO) }

    @Test
    fun activity() = check {
        ActivityContent(ActivityStateBuilder.build(data.ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today), query = "")
    }

    @Test
    fun insights() = check {
        InsightsContent(InsightsStateBuilder.build(data.ledger, data.budgets, december, "RWF", data.today, independence = inputs()), unfolded = Folded.entries)
    }

    @Test
    fun months() = check {
        val state = InsightsStateBuilder.build(data.ledger, data.budgets, december, "RWF", data.today)
        Column { MonthsToPickFrom(state.months, state.month, state.currentMonth, state.currency, onPick = {}) }
    }

    @Test
    fun budgets() = check {
        val plan = PlanSettings(salaryMinor = 865_000, savePercent = 20)
        BudgetsContent(BudgetsStateBuilder.build(data.ledger, data.budgets, true, data.today, plan, data.summaries, data.binanceState))
    }

    @Test
    fun category() = check { CategoryContent(CategoryStateBuilder.build(data.ledger, data.budgets, Categories.GROCERIES.key, december, "RWF", data.today)) }

    @Test
    fun loans() = check { LoansContent(LoansStateBuilder.build(data.ledger, data.rules)) }

    @Test
    fun shop() = check { PayeeContent(PayeeStateBuilder.build(data.ledger, "n:HILLVIEW MARKET", data.today), PayeeActions()) }

    @Test
    fun personWithALoan() = check { PayeeContent(PayeeStateBuilder.build(data.ledger, "n:SANDRINE UWERA", data.today), PayeeActions()) }

    @Test
    fun binance() = check { BinanceContent(BinanceUi.build(data.binanceSyncedState, data.today), BinanceActions()) }

    @Test
    fun transaction() = check {
        val row = data.ledger.rows.first { it.entity.counterparty == "Blue Lake Cafe" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    @Test
    fun plan() = check { PlanContent(PlanStateBuilder.build(PlanBasis.from(data.ledger, data.today), "865000", 20, true)) }

    @Test
    fun planWithAQuestion() = check { PlanContent(PlanStateBuilder.build(PlanBasis.from(data.feesByCardLedger(cardWas = "education"), data.today), "865000", 20, true)) }

    @Test
    fun independence() = check { IndependenceContent(IndependenceStateBuilder.build(inputs(), null, null, data.today)) }

    @Test
    fun payTab() = check { PayTabContent(PayTab.build(data.payData(), data.payAt), today = data.today, zone = data.offset) }

    /** With what each of them got the last time. */
    @Test
    fun payAnyone() = check {
        val form = PayForm(anyone = true)
        PayContent(form, PayUi.build(form, data.payData(), data.today.atTime(18, 30), MomoSim()), today = data.today, zone = data.offset)
    }

    @Test
    fun tokens() = check { TokensContent(PayTab.tokens(data.payData()), today = data.today) }

    private fun inputs() = IndependenceInputs.from(
        data.binanceLedger, data.summaries, data.binanceState, IndependenceSettings(salaryMinor = 865_000, planPercent = 20), data.today,
    )

    private companion object {
        /** What a USDT costs is no secret. */
        val RATE = Regex("""[\d,]+\h?RWF per USDT|1 USDT = [\d,]+\h?RWF""")

        /** "12,500", "1.2M", "476K" or "288.92 USDT", but not a year, a day or a percentage. */
        val AMOUNT = Regex("""\d,\d{3}|\d(\.\d+)?[KM]\b|\d\h(RWF|USDT)\b""")
    }
}
