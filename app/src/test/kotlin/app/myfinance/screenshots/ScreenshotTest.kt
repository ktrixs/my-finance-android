package app.myfinance.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import app.myfinance.ui.activity.ActivityContent
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.budgets.BudgetsContent
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.category.CategoryContent
import app.myfinance.ui.category.CategoryStateBuilder
import app.myfinance.ui.detail.TransactionContent
import app.myfinance.ui.detail.TransactionDetail
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeContent
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.insights.InsightsContent
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.rules.RulesContent
import app.myfinance.ui.rules.RulesStateBuilder
import app.myfinance.ui.sort.SortContent
import app.myfinance.ui.sort.SortStateBuilder
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalTime
import java.time.YearMonth

/**
 * Renders each screen with made-up data. Every test checks the screen composes without crashing; with
 * -Pscreenshots the images are also written to app/build/screenshots for review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = PHONE, application = Application::class)
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val december = YearMonth.of(2026, 12)

    private fun shoot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MyFinanceTheme(dark = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
                }
            }
        }
        compose.waitForIdle()
        val dir = System.getProperty("screenshots.dir") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun homeState() = HomeStateBuilder.build(data.summaries, data.ledger, data.budgets, 0, data.today, zone = data.offset)

    @Test fun home() = shoot("01-home") { HomeContent(homeState(), momoAlertsOff = false, actions = HomeActions(), now = LocalTime.of(18, 30)) }

    @Test fun homeDark() = shoot("01-home-dark", dark = true) {
        HomeContent(homeState(), momoAlertsOff = false, actions = HomeActions(), now = LocalTime.of(18, 30))
    }

    @Test @Config(qualifiers = TALL)
    fun homeFull() = shoot("01-home-full") { HomeContent(homeState(), momoAlertsOff = true, actions = HomeActions(), now = LocalTime.of(18, 30)) }

    private fun insightsState() = InsightsStateBuilder.build(data.ledger, data.budgets, december, "RWF", data.today)

    @Test fun insights() = shoot("02-insights") { InsightsContent(insightsState()) }

    @Test fun insightsDark() = shoot("02-insights-dark", dark = true) { InsightsContent(insightsState()) }

    @Test @Config(qualifiers = TALLEST)
    fun insightsFull() = shoot("02-insights-full") { InsightsContent(insightsState()) }

    @Test @Config(qualifiers = TALLEST)
    fun insightsFullDark() = shoot("02-insights-full-dark", dark = true) { InsightsContent(insightsState()) }

    private fun activityState() = ActivityStateBuilder.build(data.ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today)

    @Test fun activity() = shoot("03-activity") { ActivityContent(activityState(), query = "") }

    @Test fun activitySearch() = shoot("03-activity-search") {
        ActivityContent(ActivityStateBuilder.build(data.ledger, data.wallets, "cafe", WalletFilter.ALL, FlowFilter.OUT, data.today), query = "cafe")
    }

    private fun budgetsState() = BudgetsStateBuilder.build(data.ledger, data.budgets, true, data.today)

    @Test fun budgets() = shoot("04-budgets") { BudgetsContent(budgetsState()) }

    @Test @Config(qualifiers = TALL)
    fun budgetsFullDark() = shoot("04-budgets-full-dark", dark = true) { BudgetsContent(budgetsState()) }

    @Test fun budgetsEmpty() = shoot("04-budgets-empty") {
        BudgetsContent(BudgetsStateBuilder.build(data.ledger, emptyList(), true, data.today))
    }

    private fun categoryState(key: String) = CategoryStateBuilder.build(data.ledger, data.budgets, key, december, "RWF", data.today)

    @Test @Config(qualifiers = TALL)
    fun category() = shoot("05-category-groceries") { CategoryContent(categoryState("groceries")) }

    @Test fun categoryNoBudget() = shoot("05-category-health") { CategoryContent(categoryState("health")) }

    @Test fun categoryFees() = shoot("05-category-fees") { CategoryContent(categoryState("fees")) }

    @Test fun transaction() = shoot("06-transaction") {
        val row = data.ledger.rows.first { it.entity.counterparty == "Blue Lake Cafe" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    @Test fun transactionDark() = shoot("06-transaction-dark", dark = true) {
        val row = data.ledger.rows.first { it.entity.counterparty == "ERIC HABIMANA" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    @Test fun sort() = shoot("07-sort") { SortContent(SortStateBuilder.build(data.ledger)) }

    @Test fun rules() = shoot("08-rules") { RulesContent(RulesStateBuilder.build(data.rules, data.ledger)) }
}

private const val PHONE = "w400dp-h880dp-xhdpi"
private const val TALL = "w400dp-h1900dp-xhdpi"
private const val TALLEST = "w400dp-h3400dp-xhdpi"
