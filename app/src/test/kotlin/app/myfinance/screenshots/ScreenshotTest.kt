package app.myfinance.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.myfinance.R
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceState
import app.myfinance.data.BinanceStateBuilder
import app.myfinance.data.CardEmailsState
import app.myfinance.data.IndependenceInputs
import app.myfinance.data.IndependenceSettings
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.settings.AppSettings
import app.myfinance.data.settings.Appearance
import app.myfinance.ingest.AccountsNews
import app.myfinance.ingest.imap.GmailState
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.IndependenceBasis
import app.myfinance.insights.LinkedBy
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.PlannedStatus
import app.myfinance.insights.UsualFlow
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import app.myfinance.pay.FilledIn
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MomoSim
import app.myfinance.pay.Network
import app.myfinance.pay.Opened
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.Sim
import app.myfinance.pay.SimCard
import app.myfinance.sms.StandInSms
import app.myfinance.ui.Format
import app.myfinance.ui.Shell
import app.myfinance.ui.Tab
import app.myfinance.ui.activity.ActivityContent
import app.myfinance.ui.activity.ActivityStateBuilder
import app.myfinance.ui.activity.FlowFilter
import app.myfinance.ui.activity.WalletFilter
import app.myfinance.ui.binance.AddBinanceContent
import app.myfinance.ui.binance.AddBinanceUiState
import app.myfinance.ui.binance.BalanceFields
import app.myfinance.ui.binance.BinanceActions
import app.myfinance.ui.binance.BinanceConnectContent
import app.myfinance.ui.binance.BinanceContent
import app.myfinance.ui.binance.BinanceUi
import app.myfinance.ui.binance.BuyForm
import app.myfinance.ui.binance.BuyUi
import app.myfinance.ui.binance.BuyUiState
import app.myfinance.ui.binance.BuyUsdtContent
import app.myfinance.ui.binance.ConnectUiState
import app.myfinance.ui.binance.EntryType
import app.myfinance.ui.budgets.BudgetCandidate
import app.myfinance.ui.budgets.BudgetsContent
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.budgets.CandidateList
import app.myfinance.ui.category.CategoryContent
import app.myfinance.ui.category.CategoryStateBuilder
import app.myfinance.ui.components.AboutTheExample
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.CategoryPickerContent
import app.myfinance.ui.components.GmailSetupSection
import app.myfinance.ui.components.GmailStatus
import app.myfinance.ui.components.JustFiled
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.LocalOnBox
import app.myfinance.ui.components.LocalSorting
import app.myfinance.ui.components.Sorting
import app.myfinance.ui.components.ask
import app.myfinance.ui.detail.TransactionContent
import app.myfinance.ui.detail.TransactionDetail
import app.myfinance.ui.home.AccountContent
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeContent
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.home.TodayContent
import app.myfinance.ui.independence.IndependenceActions
import app.myfinance.ui.independence.IndependenceContent
import app.myfinance.ui.independence.IndependenceStateBuilder
import app.myfinance.ui.insights.Folded
import app.myfinance.ui.insights.InsightsContent
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.insights.MonthsToPickFrom
import app.myfinance.ui.land.Season
import app.myfinance.ui.loans.LoansContent
import app.myfinance.ui.loans.LoansStateBuilder
import app.myfinance.ui.loans.LoansUiState
import app.myfinance.ui.lock.LockContent
import app.myfinance.ui.lock.LockUiState
import app.myfinance.ui.lock.PinAsk
import app.myfinance.ui.lock.PinChoice
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.onboarding.OnboardingContent
import app.myfinance.ui.onboarding.OnboardingUiState
import app.myfinance.ui.onboarding.Step
import app.myfinance.ui.pay.PayContent
import app.myfinance.ui.pay.PayData
import app.myfinance.ui.pay.PayForm
import app.myfinance.ui.pay.PayStep
import app.myfinance.ui.pay.PayTab
import app.myfinance.ui.pay.PayTabContent
import app.myfinance.ui.pay.PayTabState
import app.myfinance.ui.pay.PayUi
import app.myfinance.ui.pay.ReadyContent
import app.myfinance.ui.pay.ReadyUi
import app.myfinance.ui.pay.SimUsed
import app.myfinance.ui.pay.SimsToPickFrom
import app.myfinance.ui.pay.StartedContent
import app.myfinance.ui.pay.StartedUi
import app.myfinance.ui.pay.TokenUi
import app.myfinance.ui.pay.TokensContent
import app.myfinance.ui.pay.WHICH_SIM
import app.myfinance.ui.payee.PayeeActions
import app.myfinance.ui.payee.PayeeContent
import app.myfinance.ui.payee.PayeeStateBuilder
import app.myfinance.ui.plan.PaidByChoices
import app.myfinance.ui.plan.PaymentDraft
import app.myfinance.ui.plan.PaymentFields
import app.myfinance.ui.plan.PlanBasis
import app.myfinance.ui.plan.PlanContent
import app.myfinance.ui.plan.PlanStateBuilder
import app.myfinance.ui.rememberScreens
import app.myfinance.ui.review.CountDraft
import app.myfinance.ui.review.CountFields
import app.myfinance.ui.review.ReviewContent
import app.myfinance.ui.rules.RulesContent
import app.myfinance.ui.rules.RulesStateBuilder
import app.myfinance.ui.settings.AppearancePart
import app.myfinance.ui.settings.BackupPreview
import app.myfinance.ui.settings.ChangePinContent
import app.myfinance.ui.settings.DataStatus
import app.myfinance.ui.settings.GmailConnected
import app.myfinance.ui.settings.RestoreConfirmDialog
import app.myfinance.ui.settings.SettingsContent
import app.myfinance.ui.settings.SettingsFacts
import app.myfinance.ui.settings.YourDataPart
import app.myfinance.ui.sort.SortContent
import app.myfinance.ui.sort.SortStateBuilder
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.MyFinanceTheme
import app.myfinance.ui.untold.UntoldContent
import app.myfinance.widget.WidgetContent
import app.myfinance.widget.WidgetViews
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders each screen with made-up data. Every test checks that the screen composes without crashing, and that
 * once its motion has come to rest nothing is left hidden or out of place. With -Pscreenshots the images are
 * also written to app/build/screenshots for review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = PHONE, application = Application::class)
class ScreenshotTest {
    @get:Rule(order = 0)
    val phone = AnotherPhone()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val data = SampleData
    private val december = YearMonth.of(2026, 12)

    /**
     * Takes [content] as a still picture. Then it is put together in the other colours and changed over, as from
     * Settings, and lastly it comes in the way it does on a phone: all three must end up the same.
     */
    private fun shoot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        var moving by mutableStateOf(false)
        var again by mutableStateOf(false)
        still(name, dark) { key(moving, again) { CompositionLocalProvider(LocalInspectionMode provides !moving, content) } }
        val picture = picture()
        inDark = !dark
        again = true
        compose.waitForIdle()
        inDark = dark
        compose.waitForIdle()
        val changedOver = picture()
        if (!changedOver.sameAs(picture)) {
            save("$name-changed-over", changedOver)
            fail("$name keeps some of its ${if (dark) "light" else "dark"} colours when it changes over")
        }
        compose.mainClock.autoAdvance = false
        moving = true
        compose.waitForIdle()
        repeat(4) { compose.mainClock.advanceTimeByFrame() }
        assertFalse("$name is simply there instead of coming in", picture().sameAs(picture))
        compose.mainClock.autoAdvance = true
        compose.mainClock.advanceTimeBy(COMES_TO_REST_MS)
        val rested = picture()
        if (rested.sameAs(picture)) return
        save("$name-moved", rested)
        fail("$name doesn't come to rest as in its still picture")
    }

    private var inDark by mutableStateOf(false)

    /** Takes a picture of something that doesn't come in by itself. */
    private fun still(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        inDark = dark
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                MyFinanceTheme(dark = inDark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
                }
            }
        }
        save(name, picture())
    }

    private fun picture(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

    private fun save(name: String, picture: Bitmap) {
        val dir = File(System.getProperty("screenshots.dir") ?: return)
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val bankConnected = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null)

    private fun homeState(summaries: List<WalletSummary> = data.summaries, gmail: GmailState = GmailState.WATCHING) = HomeStateBuilder.build(
        summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset, bank = bankConnected, binance = data.binanceState,
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    ).with(gmail)

    @Test fun home() = shoot("01-home") { HomeContent(homeState(), momoAlertsOff = false, actions = HomeActions()) }

    @Test fun homeDark() = shoot("01-home-dark", dark = true) {
        HomeContent(homeState(), momoAlertsOff = false, actions = HomeActions())
    }

    @Test @Config(qualifiers = YOURS)
    fun today() = shoot("01-today") { TodayContent(homeState()) }

    @Test @Config(qualifiers = YOURS)
    fun todayDark() = shoot("01-today-dark", dark = true) { TodayContent(homeState()) }

    @Test @Config(qualifiers = TALL)
    fun todayFull() = shoot("01-today-full") { TodayContent(homeState()) }

    @Test @Config(qualifiers = TALL)
    fun todayFullDark() = shoot("01-today-full-dark", dark = true) { TodayContent(homeState()) }

    /** Without a budget, and with something bought today that costs more than the day has. */
    private fun todayOver(): HomeUiState {
        val cafe = data.ledger.rows.first { it.entity.counterparty == "Blue Lake Cafe" }.entity
        val ledger = data.ledgerWithToday(cafe.copy(id = 999_001, amountMinor = 74_000, dedupKey = "sample:over", occurredAt = data.payAt))
        return HomeStateBuilder.build(data.summaries, ledger, emptyList(), 0, data.today, zone = data.offset, bank = bankConnected, binance = data.binanceState)
    }

    @Test @Config(qualifiers = YOURS)
    fun homeOverToday() = shoot("01-home-over-today") { HomeContent(todayOver(), momoAlertsOff = false, actions = HomeActions()) }

    @Test @Config(qualifiers = TALL)
    fun todayOverFull() = shoot("01-today-over-dark", dark = true) { TodayContent(todayOver()) }

    /** More must come out before payday than there is. */
    private fun homeShort() = homeState(data.summaries.map { if (it.wallet.type == Wallet.IM_BANK) it.copy(balanceMinor = 90_000) else it })

    @Test @Config(qualifiers = YOURS)
    fun homeShortOfMoney() = shoot("01-home-short-dark", dark = true) { HomeContent(homeShort(), momoAlertsOff = false, actions = HomeActions()) }

    @Test @Config(qualifiers = TALL)
    fun todayShort() = shoot("01-today-short") { TodayContent(homeShort()) }

    @Composable
    private fun Today(textSize: Float = 1f) = CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
        TodayContent(homeState())
    }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun todaySmall() = still("01-today-small") { Today() }

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun todayLow() = still("01-today-low-dark", dark = true) { Today() }

    @Test @Config(qualifiers = YOURS)
    fun todayLargerText() = still("01-today-text-1.3-dark", dark = true) { Today(textSize = 1.3f) }

    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi")
    fun todayLargestText() = still("01-today-text-2.0") { Today(textSize = 2f) }

    private fun account(type: Wallet, name: String, dark: Boolean = false, gmail: GmailState = GmailState.WATCHING, summaries: List<WalletSummary> = data.summaries) =
        shoot(name, dark) { AccountContent(homeState(summaries, gmail), type) }

    @Composable
    private fun HomeWhileChecking(textSize: Float = 1f) = CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
        HomeContent(homeState(gmail = GmailState.LOOKING), momoAlertsOff = false, actions = HomeActions())
    }

    @Test @Config(qualifiers = YOURS)
    fun homeChecking() = shoot("01-home-checking-dark", dark = true) { HomeWhileChecking() }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun homeCheckingSmall() = still("01-home-checking-small") { HomeWhileChecking() }

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun homeCheckingLow() = still("01-home-checking-low-dark", dark = true) { HomeWhileChecking() }

    @Test @Config(qualifiers = YOURS)
    fun homeCheckingLargerText() = still("01-home-checking-text-1.3-dark", dark = true) { HomeWhileChecking(textSize = 1.3f) }

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun homeCheckingLargestText() = still("01-home-checking-text-2.0") { HomeWhileChecking(textSize = 2f) }

    /** Drawn down, while the accounts are asked and once they were. */
    @Composable
    private fun HomeDown(news: AccountsNews, textSize: Float = 1f) = CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
        HomeContent(homeState(), momoAlertsOff = false, actions = HomeActions(), news = news)
    }

    private val everyone = listOf("MoMo", "I&M", "Binance")

    @Test @Config(qualifiers = YOURS)
    fun activityAsking() = still("02-activity-asking") { ActivityContent(activityState(), query = "", news = AccountsNews.Asking(everyone)) }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun activityAskedSmall() = still("02-activity-asked-small-dark", dark = true) {
        ActivityContent(activityState(), query = "", news = AccountsNews.Told(everyone, new = 1, silent = listOf("Binance")))
    }

    @Test @Config(qualifiers = YOURS)
    fun homeAsking() = still("01-home-asking") { HomeDown(AccountsNews.Asking(everyone)) }

    @Test @Config(qualifiers = YOURS)
    fun homeAskingDark() = still("01-home-asking-dark", dark = true) { HomeDown(AccountsNews.Asking(everyone)) }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun homeAskedSmall() = still("01-home-asked-small") { HomeDown(AccountsNews.Told(everyone, new = 2, silent = listOf("I&M", "Binance"))) }

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun homeAskedLow() = still("01-home-asked-low-dark", dark = true) { HomeDown(AccountsNews.Told(everyone, new = 0, silent = emptyList())) }

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun homeAskedLargestText() = still("01-home-asked-text-2.0") { HomeDown(AccountsNews.Told(everyone, new = 2, silent = listOf("I&M")), textSize = 2f) }

    @Test @Config(qualifiers = YOURS)
    fun homeYours() = shoot("01-home-yours") { HomeContent(homeState(data.summariesWithMokash), momoAlertsOff = false, actions = HomeActions()) }

    @Test @Config(qualifiers = YOURS)
    fun homeYoursDark() = shoot("01-home-yours-dark", dark = true) { HomeContent(homeState(data.summariesWithMokash), momoAlertsOff = false, actions = HomeActions()) }

    @Test @Config(qualifiers = YOURS)
    fun accountBankChecking() = account(Wallet.IM_BANK, "01-account-bank-checking-dark", dark = true, gmail = GmailState.LOOKING)

    @Test fun accountBankOffline() = account(Wallet.IM_BANK, "01-account-bank-offline", gmail = GmailState.OFFLINE)

    @Test @Config(qualifiers = YOURS)
    fun accountMomo() = account(Wallet.MOMO, "01-account-momo")

    @Test @Config(qualifiers = YOURS)
    fun accountMomoDark() = account(Wallet.MOMO, "01-account-momo-dark", dark = true)

    @Test fun accountBankDark() = account(Wallet.IM_BANK, "01-account-bank-dark", dark = true)

    /** I&M where money moved that no alert told of: its page says so, and lists it on one of its own. */
    private fun untoldHome() = data.untoldLedger().let { ledger ->
        HomeStateBuilder.build(data.summariesOf(ledger.rows.map { it.entity }), ledger, data.budgets, 0, data.today, zone = data.offset, bank = bankConnected).with(GmailState.WATCHING)
    }

    @Test fun accountBankUntold() = shoot("01-account-bank-untold") { AccountContent(untoldHome(), Wallet.IM_BANK) }

    @Test fun accountBankUntoldDark() = shoot("01-account-bank-untold-dark", dark = true) { AccountContent(untoldHome(), Wallet.IM_BANK) }

    @Test fun untold() = shoot("28-untold") { UntoldContent(untoldHome()) }

    @Test fun untoldDark() = shoot("28-untold-dark", dark = true) { UntoldContent(untoldHome()) }

    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi")
    fun untoldLargestText() = still("28-untold-text-2.0") {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { UntoldContent(untoldHome()) }
    }

    @Test fun untoldNone() = shoot("28-untold-none") { UntoldContent(homeState()) }

    @Test fun accountMokash() = account(Wallet.MOKASH, "01-account-mokash", summaries = data.summariesWithMokash)

    @Test fun accountMokashDark() = account(Wallet.MOKASH, "01-account-mokash-dark", dark = true, summaries = data.summariesWithMokash)

    @Composable
    private fun Account(type: Wallet, textSize: Float = 1f) = CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
        AccountContent(homeState(data.summariesWithMokash), type)
    }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun accountSmall() = still("01-account-momo-small") { Account(Wallet.MOMO) }

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun accountLow() = still("01-account-momo-low-dark", dark = true) { Account(Wallet.MOMO) }

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun accountLargestText() = still("01-account-bank-text-2.0") { Account(Wallet.IM_BANK, textSize = 2f) }

    @Test @Config(qualifiers = TALL)
    fun homeFull() = shoot("01-home-full") { HomeContent(homeState(), momoAlertsOff = true, actions = HomeActions()) }

    @Test @Config(qualifiers = TALL)
    fun homeMokash() = shoot("01-home-mokash") {
        HomeContent(homeState(data.summariesWithMokash), momoAlertsOff = false, actions = HomeActions())
    }

    @Test @Config(qualifiers = TALL)
    fun homeMokashDark() = shoot("01-home-mokash-dark", dark = true) {
        HomeContent(homeState(data.summariesWithMokash), momoAlertsOff = false, actions = HomeActions())
    }

    /** With the Binance card: December has what it paid, and this payment of about the school fees is asked about. */
    private fun cardHome(ledger: Ledger = data.cardLedger()) = HomeStateBuilder.build(
        data.summaries, ledger, data.budgets, 0, data.today, zone = data.offset, bank = bankConnected, binance = data.cardState(ledger),
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    )

    @Test @Config(qualifiers = TALL)
    fun homeWasThisYours() = shoot("01-home-was-this-yours") {
        HomeContent(cardHome(), momoAlertsOff = false, actions = HomeActions())
    }

    @Test @Config(qualifiers = TALL)
    fun homeWasThisYoursDark() = shoot("01-home-was-this-yours-dark", dark = true) {
        HomeContent(cardHome(), momoAlertsOff = false, actions = HomeActions())
    }

    /** School fees that come every month, paid from Binance this time: the next ones are not set aside from MoMo and I&M. */
    @Test @Config(qualifiers = TALL)
    fun homePaidFromBinance() = shoot("01-home-paid-from-binance-dark", dark = true) {
        val monthly = data.plannedPayments.map { it.copy(monthly = true) }
        HomeContent(cardHome(data.cardLedger(feesWere = 1, planned = monthly)), momoAlertsOff = false, actions = HomeActions())
    }

    @Test @Config(qualifiers = TALL)
    fun answeringWhatACardPaymentWas() {
        val answers = mutableListOf<Boolean>()
        val state = cardHome()
        compose.setContent {
            MyFinanceTheme {
                HomeContent(state, momoAlertsOff = false, actions = HomeActions(onMaybePaid = { maybe, yes -> answers += yes; assertEquals(data.feesByCard.id, maybe.txId) }))
            }
        }
        compose.onNodeWithText("Yes, it was").performScrollTo().performClick()
        compose.onNodeWithText("No").performScrollTo().performClick()
        assertEquals(listOf(true, false), answers)
    }

    /** Payday is in four days, and neither of two monthly payments was made. */
    private fun unpaidHome(reviewCount: Int = 0): HomeUiState {
        val ledger = data.cardLedger(feesWere = PlannedPayments.NONE, planned = data.plannedPayments.map { it.copy(monthly = true) })
        return HomeStateBuilder.build(
            data.summaries, ledger, data.budgets, reviewCount, data.today, zone = data.offset, bank = bankConnected, binance = data.cardState(ledger),
            plan = PlanSettings(salaryMinor = 865_000, savePercent = 20, nextPayday = data.today.plusDays(4), paydaySetOn = data.today),
        )
    }

    @Test @Config(qualifiers = TALL)
    fun homeUnpaid() = shoot("01-home-unpaid") { HomeContent(unpaidHome(), momoAlertsOff = false, actions = HomeActions()) }

    /** With messages the app can't read. */
    @Test @Config(qualifiers = TALL)
    fun homeUnpaidDark() = shoot("01-home-unpaid-dark", dark = true) { HomeContent(unpaidHome(reviewCount = 3), momoAlertsOff = false, actions = HomeActions()) }

    // --- Messages the app can't read --------------------------------------------------------------------

    @Test fun unread() = shoot("30-unread") { ReviewContent(data.unread) }

    @Test fun unreadDark() = shoot("30-unread-dark", dark = true) { ReviewContent(data.unread) }

    /** So many that they can go all at once. */
    @Test @Config(qualifiers = TALL)
    fun unreadMany() = shoot("30-unread-many") { ReviewContent(data.unread + data.unread.map { it.copy(id = it.id + 10) }) }

    @Test fun unreadNone() = shoot("30-unread-none") { ReviewContent(emptyList()) }

    @Composable
    private fun Counting(item: Int) =
        Asking("Count this message", "Cancel", "Count it", page = { ReviewContent(data.unread) }) {
            CountFields(CountDraft.of(data.unread[item].rawText), onChange = {})
        }

    @Test fun countOut() = shoot("30-unread-count") { Counting(0) }

    @Test fun countOutDark() = shoot("30-unread-count-dark", dark = true) { Counting(0) }

    /** I&M alerts saved without their details (before v0.3.7), while Gmail is read again to fill them in. */
    @Test fun homeBankBeingReread() = shoot("01-home-bank-reread") {
        val summaries = data.summaries.map { if (it.wallet.type == Wallet.IM_BANK) it.copy(balanceMinor = null, balanceAt = null) else it }
        val state = HomeStateBuilder.build(
            summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset,
            bank = bankConnected.copy(missingDetails = 197), binance = data.binanceState,
        )
        HomeContent(state, momoAlertsOff = false, actions = HomeActions())
    }

    /** Before the Gmail that gets I&M's alerts is connected. */
    @Test fun homeBankNotConnected() = shoot("01-home-bank-not-connected") {
        val summaries = data.summaries.map { if (it.wallet.type == Wallet.IM_BANK) it.copy(balanceMinor = null, balanceAt = null) else it }
        val state = HomeStateBuilder.build(summaries, data.ledger, data.budgets, 0, data.today, zone = data.offset, bank = BankLink.NONE)
        HomeContent(state, momoAlertsOff = false, actions = HomeActions())
    }

    private fun insightsState() = InsightsStateBuilder.build(data.ledger, data.budgets, december, "RWF", data.today, independence = independenceInputs())

    @Test fun insights() = shoot("02-insights") { InsightsContent(insightsState()) }

    @Test fun insightsDark() = shoot("02-insights-dark", dark = true) { InsightsContent(insightsState()) }

    @Test @Config(qualifiers = TALLEST)
    fun insightsFull() = shoot("02-insights-full") { InsightsContent(insightsState()) }

    @Test @Config(qualifiers = TALLEST)
    fun insightsFullDark() = shoot("02-insights-full-dark", dark = true) { InsightsContent(insightsState()) }

    /** All that the page keeps folded, open at once. */
    @Test @Config(qualifiers = UNFOLDED)
    fun insightsUnfolded() = shoot("02-insights-unfolded") { InsightsContent(insightsState(), unfolded = Folded.entries) }

    @Test @Config(qualifiers = UNFOLDED)
    fun insightsUnfoldedDark() = shoot("02-insights-unfolded-dark", dark = true) { InsightsContent(insightsState(), unfolded = Folded.entries) }

    /** Every category that made the month cost more or less. */
    @Test @Config(qualifiers = TALL)
    fun insightsEveryReason() {
        still("02-insights-every-reason") { InsightsContent(insightsState()) }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Everything else"))
        compose.onNodeWithText("Everything else").performClick()
        compose.waitForIdle()
        save("02-insights-every-reason", picture())
    }

    /** Money left the bank without an alert, which no figure here can have in it. */
    @Test @Config(qualifiers = TALLEST)
    fun insightsUntold() = shoot("02-insights-untold") {
        InsightsContent(InsightsStateBuilder.build(data.untoldLedger(), data.budgets, december, "RWF", data.today))
    }

    @Test @Config(qualifiers = TALLEST)
    fun insightsUntoldDark() = shoot("02-insights-untold-dark", dark = true) {
        InsightsContent(InsightsStateBuilder.build(data.untoldLedger(), data.budgets, december, "RWF", data.today))
    }

    /** What the name of the month opens. */
    @Test fun insightsMonths() = shoot("02-insights-months") { Months() }

    @Test fun insightsMonthsDark() = shoot("02-insights-months-dark", dark = true) { Months() }

    @Composable
    private fun Months() = Column {
        val state = insightsState()
        MonthsToPickFrom(state.months, YearMonth.of(2026, 11), state.currentMonth, state.currency, onPick = {})
    }

    /** The month with what the Binance card and Binance Pay paid in it. */
    @Test @Config(qualifiers = TALLEST)
    fun insightsWithBinance() = shoot("02-insights-with-binance-dark", dark = true) {
        InsightsContent(
            InsightsStateBuilder.build(data.cardLedger(feesWere = 1), data.budgets, december, "RWF", data.today, independence = independenceInputs()),
            unfolded = listOf(Folded.BINANCE),
        )
    }

    /** The same month in USDT, to which "Paid from Binance" leads. */
    @Test @Config(qualifiers = TALLEST)
    fun insightsInUsdt() = shoot("02-insights-usdt") {
        InsightsContent(InsightsStateBuilder.build(data.cardLedger(feesWere = 1), data.budgets, december, "USDT", data.today))
    }

    private fun activityState() = ActivityStateBuilder.build(data.ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today)

    @Test fun activity() = shoot("03-activity") { ActivityContent(activityState(), query = "") }

    @Test fun activitySearch() = shoot("03-activity-search") {
        ActivityContent(ActivityStateBuilder.build(data.ledger, data.wallets, "cafe", WalletFilter.ALL, FlowFilter.OUT, data.today), query = "cafe")
    }

    // Payments the app can't tell the category of ask what they were for where they are listed.

    @Test fun activityToSort() = shoot("03-activity-to-sort") {
        ActivityContent(ActivityStateBuilder.build(data.ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.TO_SORT, data.today), query = "")
    }

    /** Before Android lets the app notify. */
    @Test fun activityLetAsk() = shoot("03-activity-let-ask") {
        ActivityContent(ActivityStateBuilder.build(data.ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.TO_SORT, data.today), query = "", onLetAsk = {})
    }

    @Test fun activityAsksDark() = shoot("03-activity-asks-dark", dark = true) { ActivityContent(activityState(), query = "") }

    /** The newest of them was filed a moment ago, and the list doesn't know it yet. */
    @Test fun activityFiled() = shoot("03-activity-filed-dark", dark = true) { JustFiled { ActivityContent(activityState(), query = "") } }

    /** The first payment that has no category, or [row], just filed under Groceries. */
    @Composable
    private fun JustFiled(row: LedgerRow = data.ledger.rows.first { it.unsorted }, content: @Composable () -> Unit) {
        val filed = remember { JustFiled.of(data.ledger, row, Categories.GROCERIES, everyTime = true).let { mutableStateOf(mapOf(it.id to it)) } }
        CompositionLocalProvider(LocalSorting provides Sorting(filed), content = content)
    }

    @Test fun activityAllSorted() = shoot("03-activity-all-sorted") {
        val sorted = data.ledger.copy(rows = data.ledger.rows.filter { !it.unsorted })
        ActivityContent(ActivityStateBuilder.build(sorted, data.wallets, "", WalletFilter.ALL, FlowFilter.TO_SORT, data.today), query = "")
    }

    /** Everything on Binance: USDT, and under it what a payment counts for in RWF. */
    @Test @Config(qualifiers = TALL)
    fun activityBinance() = shoot("03-activity-binance-dark", dark = true) {
        ActivityContent(ActivityStateBuilder.build(data.cardLedger(), data.wallets, "", WalletFilter.BINANCE, FlowFilter.ALL, data.today), query = "")
    }

    // What someone new meets once the app is set up with nothing but MoMo, until its first message comes in.

    private val newcomer = SampleData.Newcomer

    @Composable
    private fun NewHome(alertsOff: Boolean) = HomeContent(newcomer.home, momoAlertsOff = alertsOff, actions = HomeActions())

    @Test @Config(qualifiers = YOURS)
    fun newHome() = shoot("25-new-1-home") { NewHome(alertsOff = false) }

    @Test @Config(qualifiers = YOURS)
    fun newHomeAlertsOff() = shoot("25-new-1-home-alerts-off-dark", dark = true) { NewHome(alertsOff = true) }

    @Test @Config(qualifiers = YOURS)
    fun newActivity() = shoot("25-new-2-activity") {
        ActivityContent(ActivityStateBuilder.build(newcomer.ledger, newcomer.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today), query = "")
    }

    @Test @Config(qualifiers = YOURS)
    fun newPay() = shoot("25-new-3-pay") {
        PayTabContent(PayTab.build(PayData(newcomer.summaries, newcomer.ledger), data.payAt), today = data.today, zone = data.offset)
    }

    @Test @Config(qualifiers = YOURS)
    fun newInsights() = shoot("25-new-4-insights") {
        InsightsContent(InsightsStateBuilder.build(newcomer.ledger, emptyList(), december, "RWF", data.today))
    }

    @Test @Config(qualifiers = YOURS)
    fun newBudgets() = shoot("25-new-5-budgets") { BudgetsContent(BudgetsStateBuilder.build(newcomer.ledger, emptyList(), true, data.today)) }

    @Test @Config(qualifiers = YOURS)
    fun newMomo() = shoot("25-new-6-momo") { AccountContent(newcomer.home, Wallet.MOMO) }

    @Test @Config(qualifiers = YOURS)
    fun newPlan() = shoot("25-new-7-plan") { PlanContent(PlanStateBuilder.build(PlanBasis.from(newcomer.ledger, data.today), "", 20, hasBudgets = false)) }

    // The same someone with MoMo's alerts to come: every page shows what it will look like, marked as an example.

    private val firstDay = SampleData.FirstDay

    @Composable
    private fun FirstHome(state: HomeUiState = firstDay.home(), alertsOff: Boolean = false) = HomeContent(state, momoAlertsOff = alertsOff, actions = HomeActions())

    @Test @Config(qualifiers = YOURS)
    fun firstHome() = shoot("27-example-1-home") { FirstHome() }

    @Test @Config(qualifiers = YOURS)
    fun firstHomeAlertsOff() = shoot("27-example-1-home-alerts-off-dark", dark = true) { FirstHome(alertsOff = true) }

    /** With the first steps taken, all of the page. */
    @Test @Config(qualifiers = TALL)
    fun firstHomeSet() = shoot("27-example-1-home-set") {
        FirstHome(firstDay.home(PlanSettings(nextPayday = LocalDate.of(2027, 1, 5)), listOf(Budget(null, 350_000))))
    }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun firstHomeSmall() = still("27-example-1-home-small") { FirstHome() }

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun firstHomeLow() = still("27-example-1-home-low-dark", dark = true) { FirstHome() }

    @Test @Config(qualifiers = "w360dp-h2600dp-xhdpi")
    fun firstHomeLargestText() = still("27-example-1-home-text-2.0") {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { FirstHome(alertsOff = true) }
    }

    @Test @Config(qualifiers = YOURS)
    fun firstActivity() = shoot("27-example-2-activity") {
        ActivityContent(ActivityStateBuilder.build(firstDay.ledger, newcomer.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today), query = "")
    }

    @Test @Config(qualifiers = TALLEST)
    fun firstInsights() = shoot("27-example-4-insights") {
        InsightsContent(InsightsStateBuilder.build(firstDay.ledger, emptyList(), december, "RWF", data.today))
    }

    @Test @Config(qualifiers = TALL)
    fun firstBudgets() = shoot("27-example-5-budgets-dark", dark = true) {
        BudgetsContent(BudgetsStateBuilder.build(firstDay.ledger, emptyList(), true, data.today, summaries = newcomer.summaries))
    }

    @Test @Config(qualifiers = YOURS)
    fun firstMomo() = shoot("27-example-6-momo") { AccountContent(firstDay.home(), Wallet.MOMO) }

    @Test @Config(qualifiers = TALL)
    fun firstToday() = shoot("27-example-7-today") { TodayContent(firstDay.home()) }

    @Test @Config(qualifiers = YOURS)
    fun firstCategory() = shoot("27-example-8-category-dark", dark = true) {
        CategoryContent(CategoryStateBuilder.build(firstDay.ledger, emptyList(), Categories.GROCERIES.key, december, "RWF", data.today))
    }

    @Test @Config(qualifiers = YOURS)
    fun firstPayee() = shoot("27-example-9-shop") {
        PayeeContent(PayeeStateBuilder.build(firstDay.ledger, "n:SATURDAY MARKET", data.today), PayeeActions())
    }

    /** What a tap on the mark opens. */
    @Test fun aboutTheExample() = still("27-example-about") { AboutTheExample() }

    @Test fun aboutTheExampleDark() = still("27-example-about-dark", dark = true) { AboutTheExample() }

    /** The same money as on Home, so that both say the same is left today. */
    private fun budgetsState(plan: PlanSettings = PlanSettings(salaryMinor = 865_000, savePercent = 20)) =
        BudgetsStateBuilder.build(data.binanceLedger, data.budgets, true, data.today, plan, data.summaries, data.binanceState)

    @Test fun budgets() = shoot("04-budgets") { BudgetsContent(budgetsState(PlanSettings())) }

    @Test @Config(qualifiers = TALL)
    fun budgetsFullDark() = shoot("04-budgets-full-dark", dark = true) { BudgetsContent(budgetsState()) }

    @Test fun budgetsEmpty() = shoot("04-budgets-empty") {
        BudgetsContent(BudgetsStateBuilder.build(data.ledger, emptyList(), true, data.today, summaries = data.summaries))
    }

    @Test fun budgetsWithPlan() = shoot("04-budgets-with-plan") {
        BudgetsContent(budgetsState())
    }

    /** The plan from the salary the sample alerts show, 20% saved. */
    private fun planState(salary: String, savePercent: Int = 20, hasBudgets: Boolean = true) =
        PlanStateBuilder.build(PlanBasis.from(data.ledger, data.today), salary, savePercent, hasBudgets)

    @Test @Config(qualifiers = TALLEST)
    fun plan() = shoot("12-plan") { PlanContent(planState("865000")) }

    @Test @Config(qualifiers = TALLEST)
    fun planDark() = shoot("12-plan-dark", dark = true) { PlanContent(planState("865000")) }

    /** A salary under what the sample's essentials usually take: they come down too, and flexible spending gets nothing. */
    @Test @Config(qualifiers = TALLEST)
    fun planTight() = shoot("12-plan-tight") { PlanContent(planState("420000", savePercent = 10)) }

    /** Nothing in the alerts yet and nothing typed. */
    @Test fun planStart() = shoot("12-plan-start") {
        PlanContent(PlanStateBuilder.build(PlanBasis(emptyMap(), 0, null), "", 20, hasBudgets = false))
    }

    /** Using the plan over budgets you set asks first; the dialog is its own window, so its text is checked. */
    @Test fun planAsksBeforeReplacingBudgets() {
        var used = 0
        compose.setContent { MyFinanceTheme { PlanContent(planState("865000"), onUse = { used++ }) } }
        compose.onNodeWithText("Use this plan").performScrollTo().performClick()
        compose.onNodeWithText("Replace your budgets?").assertExists()
        assertEquals(0, used)
        compose.onNode(hasText("Use this plan") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, used)
        compose.onNodeWithText("Replace your budgets?").assertDoesNotExist()
    }

    /** Salary typed in, 10% saved, and the school fees (paid) and a monthly loan (to pay) set aside first. */
    private fun plannedState(salary: String = "1500000", savePercent: Int = 10) =
        PlanStateBuilder.build(PlanBasis.from(data.plannedLedger, data.today), salary, savePercent, hasBudgets = true)

    @Test @Config(qualifiers = TALLEST)
    fun planPayments() = shoot("12-plan-payments") { PlanContent(plannedState()) }

    @Test @Config(qualifiers = TALLEST)
    fun planPaymentsDark() = shoot("12-plan-payments-dark", dark = true) { PlanContent(plannedState()) }

    /**
     * Spending like a person's who showed their plan: 1,200,000 salary, 800,000 of payments, 20% saved,
     * and about 1.6 million usually spent, most of it flexible and a third never sorted. Made-up amounts.
     */
    private val heavyBasis by lazy {
        val added = LocalDateTime.of(2026, 12, 1, 9, 0)
        PlanBasis(
            usual = mapOf(
                Categories.TRANSPORT to 50_300L, Categories.GROCERIES to 19_100L, Categories.TAXES_GOV to 9_830L,
                Categories.FEES to 8_990L, Categories.AIRTIME_DATA to 3_970L, Categories.UTILITIES to 55_000L,
                Categories.OTHER to 571_000L, Categories.CARD_PAYMENTS to 318_000L, Categories.ONLINE_PAYMENTS to 315_000L,
                Categories.SENT_PEOPLE to 135_000L, Categories.CASH to 54_500L, Categories.ENTERTAINMENT to 51_900L,
                Categories.EATING_OUT to 42_800L, Categories.GIFTS to 4_070L,
            ),
            months = 3,
            found = null,
            payments = listOf(
                PlannedStatus(PlannedPayment(1, "Tuition", 450_000, monthly = true, addedAt = added), 450_000, 0, null, emptyList()),
                PlannedStatus(PlannedPayment(2, "Bank loan", 350_000, monthly = true, addedAt = added), 350_000, 0, null, emptyList()),
            ),
            unsortedMinor = 571_000,
        )
    }

    private fun heavyState() = PlanStateBuilder.build(heavyBasis, "1200000", 20, hasBudgets = true)

    @Test @Config(qualifiers = TALLEST)
    fun planHeavy() = shoot("12-plan-heavy") { PlanContent(heavyState()) }

    @Test @Config(qualifiers = TALLEST)
    fun planHeavyDark() = shoot("12-plan-heavy-dark", dark = true) { PlanContent(heavyState()) }

    /** Each line opens its category's payments, and unsorted spending points to sorting. */
    @Test fun planLinesOpenWhatsInThem() {
        var opened: Category? = null
        var sorted = 0
        compose.setContent { MyFinanceTheme { PlanContent(heavyState(), onOpenCategory = { opened = it }, onOpenSort = { sorted++ }) } }
        compose.onNodeWithText("was never sorted", substring = true).assertExists()
        compose.onNodeWithText("Essentials keep what they take on average", substring = true).assertExists()
        compose.onNodeWithText("Sort spending").performScrollTo().performClick()
        assertEquals(1, sorted)
        compose.onNodeWithText("Card payments").performScrollTo().performClick()
        assertEquals(Categories.CARD_PAYMENTS, opened)
    }

    /** Home with the school fees paid: the chart's budget line counts them, and the card says so. */
    @Test @Config(qualifiers = TALL)
    fun homeWithPayments() = shoot("01-home-payments") {
        val state = HomeStateBuilder.build(data.summaries, data.plannedLedger, data.budgets, 0, data.today, zone = data.offset, bank = bankConnected)
        HomeContent(state, momoAlertsOff = false, actions = HomeActions())
    }

    /** 865,000 can't cover 800,000 of payments and 20% saved: the plan says so and can't be used. */
    @Test fun planShort() {
        compose.setContent { MyFinanceTheme { PlanContent(plannedState("865000", 20)) } }
        compose.onNodeWithText("come to 108,000\u00A0RWF more than your salary", substring = true).assertExists()
        compose.onNodeWithText("Use this plan").performScrollTo().assertIsNotEnabled()
    }

    /**
     * What a dialog asks, drawn in place over its [page] with a scrim: Robolectric can't capture a dialog's window where a
     * phone shows it (and its text fields never settle there).
     */
    @Composable
    private fun Asking(title: String, vararg buttons: String, page: @Composable () -> Unit, content: @Composable () -> Unit) = Box {
        page()
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)), contentAlignment = Alignment.Center) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Column(Modifier.padding(24.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(16.dp))
                    // As in a dialog, what is asked gives way to the buttons where the screen is short.
                    Box(Modifier.weight(1f, fill = false)) { content() }
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.align(Alignment.End)) { buttons.forEach { TextButton(onClick = {}) { Text(it) } } }
                }
            }
        }
    }

    @Test fun addPaymentFields() = shoot("12-plan-add-payment") {
        Asking(
            "Add a payment to make", "Cancel", "Add",
            page = { PlanContent(PlanStateBuilder.build(PlanBasis(emptyMap(), 0, null), "", 20, hasBudgets = false)) },
        ) { PaymentFields(PaymentDraft("School fees", "450000", monthly = false), onChange = {}) }
    }

    // --- A payment to make that a category pays ---------------------------------------------------------

    /**
     * School fees went by card for half a year, and the card was just said to be Education: the plan asks whether
     * Tuition is that. With [tuitionIs] the answer is in.
     */
    private fun feesPlan(tuitionIs: String? = null) =
        PlanStateBuilder.build(PlanBasis.from(data.feesByCardLedger(cardWas = "education", tuitionIs = tuitionIs), data.today), "865000", 20, hasBudgets = true)

    @Test @Config(qualifiers = TALLEST)
    fun planAsksWhatPays() = shoot("12-plan-asks-what-pays") { PlanContent(feesPlan()) }

    @Test @Config(qualifiers = TALLEST)
    fun planAsksWhatPaysDark() = shoot("12-plan-asks-what-pays-dark", dark = true) { PlanContent(feesPlan()) }

    /** After a yes: what is filed under Education pays Tuition, and usual spending has no line for it any more. */
    @Test @Config(qualifiers = TALLEST)
    fun planPaidByCategory() = shoot("12-plan-paid-by-category") { PlanContent(feesPlan("education")) }

    @Test @Config(qualifiers = TALLEST)
    fun planPaidByCategoryDark() = shoot("12-plan-paid-by-category-dark", dark = true) { PlanContent(feesPlan("education")) }

    /** The same on Budgets, where the line under Tuition begins with its amount and is the longest there is. */
    @Test @Config(qualifiers = TALL)
    fun budgetsPaidByCategory() = shoot("04-budgets-paid-by-category") {
        val ledger = data.feesByCardLedger(cardWas = "education", tuitionIs = "education")
        BudgetsContent(BudgetsStateBuilder.build(ledger, data.budgets, true, data.today, PlanSettings(salaryMinor = 865_000, savePercent = 20), data.summaries))
    }

    /** Before the card is sorted, the plan can only say that part of the spending wasn't. */
    @Test @Config(qualifiers = TALLEST)
    fun planBeforeTheCardIsSorted() = shoot("12-plan-card-not-sorted") {
        PlanContent(PlanStateBuilder.build(PlanBasis.from(data.feesByCardLedger(), data.today), "865000", 20, hasBudgets = true))
    }

    @Composable
    private fun ChangingTuition(content: @Composable () -> Unit) =
        Asking("Change this payment", "Remove", "Cancel", "Save", page = { PlanContent(feesPlan("education")) }, content = content)

    @Test fun paymentPaidBy() = shoot("12-plan-payment-paid-by") {
        ChangingTuition { PaymentFields(PaymentDraft("Tuition", "150000", monthly = true, categoryKey = "education"), onChange = {}) }
    }

    @Test fun paymentPaidByDark() = shoot("12-plan-payment-paid-by-dark", dark = true) {
        ChangingTuition { PaymentFields(PaymentDraft("Tuition", "150000", monthly = true), onChange = {}) }
    }

    @Composable
    private fun WhatPays(current: Category?) =
        Asking("What pays it?", "Back", page = { PlanContent(feesPlan("education")) }) {
            PaidByChoices(current, Modifier.heightIn(max = 460.dp), likely = PlannedPayments.categoryFor("Tuition")) {}
        }

    @Test fun paymentWhatPays() = shoot("12-plan-payment-what-pays") { WhatPays(Categories.EDUCATION) }

    @Test fun paymentWhatPaysDark() = shoot("12-plan-payment-what-pays-dark", dark = true) { WhatPays(null) }

    private fun feesHome() =
        HomeStateBuilder.build(data.summaries, data.feesByCardLedger(cardWas = "education"), data.budgets, 0, data.today, zone = data.offset, bank = bankConnected)

    @Test @Config(qualifiers = TALL)
    fun homeAsksWhatPays() = shoot("01-home-asks-what-pays") { HomeContent(feesHome(), momoAlertsOff = false, actions = HomeActions()) }

    @Test @Config(qualifiers = TALL)
    fun homeAsksWhatPaysDark() = shoot("01-home-asks-what-pays-dark", dark = true) { HomeContent(feesHome(), momoAlertsOff = false, actions = HomeActions()) }

    /** Part of this month's school fees, linked because Tuition is paid by what is filed under Education. */
    @Test fun transactionPaidByCategory() = shoot("06-transaction-paid-by-category") {
        val ledger = data.feesByCardLedger("education", "education")
        val row = ledger.rows.first { it.id == data.feesInParts.first().id }
        TransactionContent(
            TransactionDetail(row.entity, row.wallet, row, planned = row.planned, plannedBy = ledger.planned.linkedBy(row.id), plannedOptions = ledger.planned.payments),
            today = data.today,
        )
    }

    /** Money put on the card says nothing about what the card bought, so the newest of it asks, for all of it. */
    @Test @Config(qualifiers = TALL)
    fun activityAsksAboutTheCard() = shoot("03-activity-asks-about-the-card") {
        ActivityContent(ActivityStateBuilder.build(data.feesByCardLedger(), data.wallets, "", WalletFilter.ALL, FlowFilter.TO_SORT, data.today), query = "")
    }

    @Test fun sortAsksAboutTheCard() = shoot("07-sort-asks-about-the-card") { SortContent(SortStateBuilder.build(data.feesByCardLedger(), data.today)) }

    @Test fun sortAsksAboutTheCardDark() = shoot("07-sort-asks-about-the-card-dark", dark = true) {
        SortContent(SortStateBuilder.build(data.feesByCardLedger(), data.today))
    }

    @Test @Config(qualifiers = TALL)
    fun budgetsWithPayments() = shoot("04-budgets-with-payments") {
        val plan = PlanSettings(salaryMinor = 1_500_000, savePercent = 10)
        BudgetsContent(BudgetsStateBuilder.build(data.plannedLedger, data.budgets, true, data.today, plan, data.summaries))
    }

    /** The school fees, linked to the plan by their amount. */
    @Test fun transactionPlanned() = shoot("06-transaction-planned") {
        val ledger = data.plannedLedger
        val row = ledger.rows.first { it.entity.dedupKey == "sample:school-fees" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, planned = row.planned, plannedOptions = ledger.planned.payments), today = data.today)
    }

    @Test fun linkingAPayment() {
        var picked: Long? = null
        val ledger = data.plannedLedger
        val row = ledger.rows.first { it.entity.counterparty == "Blue Lake Cafe" }
        compose.setContent {
            MyFinanceTheme {
                TransactionContent(TransactionDetail(row.entity, row.wallet, row, plannedOptions = ledger.planned.payments), onPlanned = { picked = it }, today = data.today)
            }
        }
        compose.onNodeWithText("Is this a payment to make?").performScrollTo().performClick()
        compose.onNodeWithText("Which payment is this?").assertExists()
        compose.onNode(hasText("Loan") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(2L, picked)
    }

    @Test fun planWithoutBudgetsAppliesAtOnce() {
        var used = 0
        compose.setContent { MyFinanceTheme { PlanContent(planState("865000", hasBudgets = false), onUse = { used++ }) } }
        compose.onNodeWithText("Use this plan").performScrollTo().performClick()
        assertEquals(1, used)
        compose.onNodeWithText("Replace your budgets?").assertDoesNotExist()
    }

    private fun categoryState(key: String) = CategoryStateBuilder.build(data.ledger, data.budgets, key, december, "RWF", data.today)

    @Test @Config(qualifiers = TALL)
    fun category() = shoot("05-category-groceries") { CategoryContent(categoryState("groceries")) }

    @Test fun categoryNoBudget() = shoot("05-category-health") { CategoryContent(categoryState("health")) }

    @Test fun categoryFees() = shoot("05-category-fees") { CategoryContent(categoryState("fees")) }

    private fun cameBackState(month: Int) = CategoryStateBuilder.build(data.backLedger, emptyList(), "card_payments", YearMonth.of(2026, month), "RWF", data.today)

    /** What came back from the card is taken off the payment it came back from, on its day and in its month. */
    @Test @Config(qualifiers = TALL)
    fun categoryCameBack() = shoot("05-category-came-back") { CategoryContent(cameBackState(7)) }

    @Test @Config(qualifiers = TALL)
    fun categoryCameBackDark() = shoot("05-category-came-back-dark", dark = true) { CategoryContent(cameBackState(10)) }

    /** One payment of 200,000, one of 36,000 and months with nothing: the average and what is suggested go by all of them. */
    @Test @Config(qualifiers = TALL)
    fun categoryAfterALargeMonth() = shoot("05-category-after-a-large-month") { CategoryContent(cameBackState(11)) }

    /** A payment of which part came back, and what came back itself. */
    @Test fun transactionCameBack() = shoot("06-transaction-came-back") {
        val row = data.backLedger.rows.first { it.entity.direction == Direction.DEBIT && it.categorized.back.isNotEmpty() && it.categorized.countsMinor > 0 }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    @Test fun transactionCameBackDark() = shoot("06-transaction-came-back-dark", dark = true) {
        val row = data.backLedger.rows.first { it.entity.direction == Direction.CREDIT && it.categorized.back.isNotEmpty() }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    /** What you had counted from I&M's balances: it asks what it was for, like any payment to someone the app doesn't know. */
    @Test fun transactionCounted() = shoot("06-transaction-counted") {
        val ledger = data.untoldLedger(data.countedByYou)
        val row = ledger.rows.first { it.countedByYou }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, ask = ledger.ask(row, data.today)), today = data.today)
    }

    private fun bettingState(month: YearMonth) = CategoryStateBuilder.build(data.bettingLedger, data.budgets, "betting", month, "RWF", data.today)

    /** Betting runs both ways: what went in, what came back, and what that came to. */
    @Test @Config(qualifiers = TALL)
    fun categoryBetting() = shoot("05-category-betting-dark", dark = true) { CategoryContent(bettingState(december)) }

    /** The month before, which ended ahead. */
    @Test @Config(qualifiers = TALL)
    fun categoryBettingAhead() = shoot("05-category-betting-ahead") { CategoryContent(bettingState(YearMonth.of(2026, 11))) }

    /** What betting won is income, and nothing of it is spending. */
    @Test @Config(qualifiers = TALLEST)
    fun insightsBetting() = shoot("02-insights-betting-ahead") {
        InsightsContent(InsightsStateBuilder.build(data.bettingLedger, data.budgets, YearMonth.of(2026, 11), "RWF", data.today), unfolded = listOf(Folded.INCOME))
    }

    @Test fun transactionBettingPayout() = shoot("06-transaction-betting-payout") {
        val row = data.bettingLedger.rows.single { it.entity.amountMinor == 60_000L && it.categorized.category.key == "betting" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    @Test fun transaction() = shoot("06-transaction") {
        val row = data.ledger.rows.first { it.entity.counterparty == "Blue Lake Cafe" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    private fun unsorted(): TransactionDetail {
        val row = data.ledger.rows.first { it.unsorted }
        return TransactionDetail(row.entity, row.wallet, row, ask = data.ledger.ask(row, data.today))
    }

    /** One the app can't tell the category of. */
    @Test fun transactionUnsorted() = shoot("06-transaction-unsorted") { TransactionContent(unsorted(), today = data.today) }

    @Test fun transactionFiled() = shoot("06-transaction-filed-dark", dark = true) { JustFiled { TransactionContent(unsorted(), today = data.today) } }

    @Test fun transactionDark() = shoot("06-transaction-dark", dark = true) {
        val row = data.ledger.rows.first { it.entity.counterparty == "ERIC HABIMANA" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    @Test fun transactionLoan() = shoot("06-transaction-loan") {
        val row = data.ledger.rows.first { it.entity.counterparty == "PATRICK NSHUTI" && it.categorized.category.key == "loans" && it.entity.direction == Direction.DEBIT }
        val loans = data.ledger.loans
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, loans.accountFor(row.id), loans.accounts.map { it.name }), today = data.today)
    }

    /** A moto fare paid to a rider by MoMo transfer: the app guesses Transport. */
    @Test fun transactionGuess() = shoot("06-transaction-guess") {
        val row = data.ledger.rows.first { it.categorized.source == app.myfinance.insights.CategorySource.GUESS }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    /** The overdraft paid back a day later: MoMo took a night's interest with it, which no message names. */
    @Test fun transactionOverdraftInterest() {
        val row = data.ledger.rows.single { it.entity.template == app.myfinance.parser.Template.MOMO_ADVANCE_REPAID }
        assertEquals(64L, row.feeMinor)
        shoot("06-transaction-overdraft-interest-dark", dark = true) {
            TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
        }
    }

    /** With a way to everything else that was paid there. */
    @Test fun transactionOneOfMany() = shoot("06-transaction-one-of-many") {
        val row = data.ledger.rows.first { it.entity.counterparty == "Blue Lake Cafe" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, payee = PayeeStateBuilder.link(data.ledger, "n:BLUE LAKE CAFE", data.today)), today = data.today)
    }

    /** Money moved from I&M to the owner's MoMo, saved before the app knew the owner's name. */
    @Test fun transactionOwnTransfer() = shoot("06-transaction-own-transfer") {
        val row = data.ledger.rows.last { it.entity.template == app.myfinance.parser.Template.IMBANK_EMAIL_ALERT && it.entity.counterparty == "SAMPLE OWNER" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    /** The same move with a reason after the owner's name, saved as spending: a day of 43,000 rather than 93,000. */
    @Test fun activityOwnTransfer() = shoot("03-activity-own-transfer") {
        val ledger = data.ledgerWithToday(data.arrivedOnMomo, data.leftBank("SAMPLE OWNER MOMO TOP UP"))
        ActivityContent(ActivityStateBuilder.build(ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today), query = "")
    }

    @Test fun transactionOwnTransferWithReason() = shoot("06-transaction-own-transfer-reason") {
        val row = data.ledgerWithToday(data.arrivedOnMomo, data.leftBank("SAMPLE OWNER MOMO TOP UP")).rows.single { it.id == data.leftBank(null).id }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row), today = data.today)
    }

    /** A payment to someone the owner always lends to, with the "Always a loan" switch on. */
    @Test fun transactionLendPerson() = shoot("06-transaction-lend-person") {
        val row = data.ledger.rows.first { it.entity.counterparty == "UWERA SANDRINE" }
        val loans = data.ledger.loans
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, loans.accountFor(row.id), loans.accounts.map { it.name }, alwaysLoan = true), today = data.today)
    }

    private fun loansState() = LoansStateBuilder.build(data.ledger, data.rules)

    @Test @Config(qualifiers = TALL)
    fun loans() = shoot("09-loans") { LoansContent(loansState()) }

    @Test fun loansDark() = shoot("09-loans-dark", dark = true) { LoansContent(loansState()) }

    @Test fun loansEmpty() = shoot("09-loans-empty") { LoansContent(LoansUiState(loading = false)) }

    // --- One shop or person --------------------------------------------------------------------------

    @Composable
    private fun Payee(name: String, ledger: Ledger = data.ledger, picked: YearMonth? = null, currency: String = "RWF", textSize: Float = LocalDensity.current.fontScale) =
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
            PayeeContent(PayeeStateBuilder.build(ledger, name, data.today, picked = picked, currency = currency), PayeeActions())
        }

    @Test @Config(qualifiers = YOURS)
    fun payeeShop() = shoot("26-payee-shop") { Payee("n:HILLVIEW MARKET") }

    /** With another month chosen than the one it opens at. */
    @Test @Config(qualifiers = YOURS)
    fun payeeShopDark() = shoot("26-payee-shop-dark", dark = true) { Payee("n:HILLVIEW MARKET", picked = YearMonth.of(2026, 10)) }

    @Test @Config(qualifiers = TALL)
    fun payeeShopFull() = shoot("26-payee-shop-full") { Payee("n:BLUE LAKE CAFE") }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun payeeShopSmall() = still("26-payee-shop-small") { Payee("n:HILLVIEW MARKET") }

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun payeeShopLow() = still("26-payee-shop-low-dark", dark = true) { Payee("n:HILLVIEW MARKET") }

    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi")
    fun payeeShopLargestText() = still("26-payee-shop-text-2.0") { Payee("n:HILLVIEW MARKET", textSize = 2f) }

    /** Someone who owes the owner. Their name comes in three spellings, and all of it is here. */
    @Test @Config(qualifiers = TALL)
    fun payeeOwes() = shoot("26-payee-owes") { Payee("n:SANDRINE UWERA") }

    @Test @Config(qualifiers = YOURS)
    fun payeeOwesDark() = shoot("26-payee-owes-dark", dark = true) { Payee("n:SANDRINE UWERA") }

    @Test @Config(qualifiers = YOURS)
    fun payeeOwesLargerText() = still("26-payee-owes-text-1.3-dark", dark = true) { Payee("n:SANDRINE UWERA", textSize = 1.3f) }

    /** Someone the owner still owes: MoMo is one tap away. */
    @Test @Config(qualifiers = TALL)
    fun payeeToPayBack() = shoot("26-payee-pay-back") { Payee("n:GRACE INGABIRE") }

    /** Someone with a loan that is paid back, and other payments since. */
    @Test @Config(qualifiers = TALL)
    fun payeePaidBack() = shoot("26-payee-paid-back-dark", dark = true) { Payee("n:ALINE UWASE") }

    /** The landlord: the same rent every month. */
    @Test @Config(qualifiers = YOURS)
    fun payeeEveryMonth() = shoot("26-payee-every-month") { Payee("n:ERIC HABIMANA") }

    @Test @Config(qualifiers = YOURS)
    fun payeeBiller() = shoot("26-payee-biller-dark", dark = true) { Payee("n:MTN CASH POWER") }

    @Test @Config(qualifiers = YOURS)
    fun payeePaysYou() = shoot("26-payee-pays-you") { Payee("n:BRIGHTWAVE LTD") }

    @Test @Config(qualifiers = YOURS)
    fun payeeBetting() = shoot("26-payee-betting-dark", dark = true) { Payee("n:KIVU BET LTD", data.bettingLedger) }

    /** Nobody has said what it is for yet. */
    @Test @Config(qualifiers = YOURS)
    fun payeeToSort() = shoot("26-payee-to-sort") { Payee("n:KAMALIZA TRADING") }

    /** And just after someone did. */
    @Test @Config(qualifiers = YOURS)
    fun payeeFiled() = shoot("26-payee-filed-dark", dark = true) {
        val row = data.ledger.rows.first { it.entity.counterparty == "Kamaliza Trading" }
        val filed = AnalyticsRepository.build(data.transactions, data.wallets, data.rules + CategoryRuleEntity("n:KAMALIZA TRADING", "groceries", "Kamaliza Trading", 1), settings = data.settings)
        JustFiled(row) { PayeeContent(PayeeStateBuilder.build(filed, "n:KAMALIZA TRADING", data.today, justFiled = setOf(row.id)), PayeeActions()) }
    }

    /** Paid from Binance, in USDT as Insights shows it. */
    @Test @Config(qualifiers = YOURS)
    fun payeeOnBinance() = shoot("26-payee-on-binance") { Payee("d:SPOTIFY FAMILY", currency = "USDT") }

    @Test fun activityTransfers() = shoot("03-activity-between-accounts") {
        ActivityContent(ActivityStateBuilder.build(data.ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.MOVES, data.today), query = "")
    }

    @Test fun sort() = shoot("07-sort") { SortContent(SortStateBuilder.build(data.ledger, data.today)) }

    @Test fun sortWithoutAName() = shoot("07-sort-without-a-name") { OnlyNameless() }

    @Test fun sortWithoutANameDark() = shoot("07-sort-without-a-name-dark", dark = true) { OnlyNameless() }

    /** Nothing is left to sort but what left the bank without an alert, and one of the payees. */
    @Composable
    private fun OnlyNameless() =
        SortContent(SortStateBuilder.build(data.untoldLedger(data.countedByYou), data.today).let { it.copy(payees = it.payees.take(1)) })

    @Test fun categoryOther() = shoot("05-category-other") { CategoryContent(categoryState("other")) }

    // --- Binance ------------------------------------------------------------------------------------

    private fun binanceUi() = BinanceUi.build(data.binanceState, data.today)

    @Test @Config(qualifiers = TALL)
    fun binance() = shoot("13-binance") { BinanceContent(binanceUi(), BinanceActions()) }

    @Test fun binanceDark() = shoot("13-binance-dark", dark = true) { BinanceContent(binanceUi(), BinanceActions()) }

    @Test fun binanceEmpty() = shoot("13-binance-empty") {
        val state = BinanceStateBuilder.build(data.ledger.copy(rows = data.ledger.rows.filter { it.wallet.type != Wallet.BINANCE }), emptyList(), null, null, data.today, shown = true)
        BinanceContent(BinanceUi.build(state, data.today), BinanceActions())
    }

    /** The money taken out at an agent on 12 December, filed under Savings & crypto, being recorded as a buy. */
    @Test @Config(qualifiers = TALL)
    fun buyUsdt() = shoot("13-binance-buy") {
        val state = data.binanceState
        val saved = data.binanceLedger.rows.first { it.entity.dedupKey == "sample:savings" }
        val ui = BuyUiState(
            payments = BuyUi.choices(state, saved, data.today),
            form = BuyForm(selected = saved.id, usdt = BuyUi.suggestion(saved.entity.amountMinor, state.rate?.rwfPerUsdt)),
            rate = state.rate?.rwfPerUsdt,
        )
        BuyUsdtContent(ui, onBack = {}, onSelect = {}, onUsdt = {}, onAlways = {}, onSave = {})
    }

    /** Binance connected with a read-only key: the balance from this morning's sync, and a P2P buy waiting for its payment. */
    @Test @Config(qualifiers = TALL)
    fun binanceSynced() = shoot("13-binance-synced") {
        BinanceContent(BinanceUi.build(data.binanceSyncedState, data.today), BinanceActions())
    }

    @Test fun binanceSyncedDark() = shoot("13-binance-synced-dark", dark = true) {
        BinanceContent(BinanceUi.build(data.binanceSyncedState, data.today), BinanceActions())
    }

    private fun cardUi(state: BinanceState = data.cardState()) = BinanceUi.build(state, data.today)

    /** Card payments read from Binance's emails, and December by what each part of it counts as. */
    @Test @Config(qualifiers = TALLEST)
    fun binanceCards() = shoot("13-binance-cards") { BinanceContent(cardUi(), BinanceActions()) }

    @Test @Config(qualifiers = TALLEST)
    fun binanceCardsDark() = shoot("13-binance-cards-dark", dark = true) { BinanceContent(cardUi(), BinanceActions()) }

    /** Turned on with no Gmail to read them in, and a sync that couldn't read the withdrawals. */
    @Test @Config(qualifiers = TALLEST)
    fun binanceCardsNeedGmail() = shoot("13-binance-cards-need-gmail-dark", dark = true) {
        val state = data.cardState(cards = CardEmailsState(on = true))
        val link = state.link!!.copy(movesError = "Your withdrawals couldn't be read. Binance asked the app to slow down.")
        BinanceContent(cardUi(state.copy(link = link)), BinanceActions())
    }

    @Test @Config(qualifiers = TALLEST)
    fun binanceCardsStopped() = shoot("13-binance-cards-stopped") {
        BinanceContent(cardUi(data.cardState(cards = data.cardEmailsRead.copy(error = "No connection to Gmail. The app tries again later."))), BinanceActions())
    }

    @Test fun turningCardPaymentsOn() {
        val switched = mutableListOf<Boolean>()
        compose.setContent {
            MyFinanceTheme { BinanceContent(cardUi(data.cardState(cards = CardEmailsState(gmail = true))), BinanceActions(), onCardEmails = { switched += it }) }
        }
        compose.onNodeWithText("Count my card payments").performScrollTo().performClick()
        assertEquals(listOf(true), switched)
    }

    /** A card payment in euros that was the school fees: what was paid, in USDT and in RWF, and what it paid. */
    @Test @Config(qualifiers = TALL)
    fun transactionBinanceCard() = shoot("06-transaction-binance-card-dark", dark = true) {
        val ledger = data.cardLedger(feesWere = 1)
        val row = ledger.rows.single { it.id == data.feesByCard.id }
        val detail = TransactionDetail(row.entity, row.wallet, row, planned = row.planned, plannedBy = LinkedBy.YOU, plannedOptions = ledger.planned.payments)
        TransactionContent(detail, today = data.today)
    }

    /** USDT that came from another wallet: it may have been bought from an agent. */
    @Test @Config(qualifiers = TALL)
    fun transactionBinanceDeposit() = shoot("06-transaction-binance-deposit") {
        val row = data.cardLedger().rows.single { it.id == data.fromOtherWallet.id }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, syncedBuyUnpaired = true), today = data.today)
    }

    /** A sync that failed says why, with a way to try again or change the key. */
    @Test fun binanceSyncError() = shoot("13-binance-sync-error") {
        val link = data.binanceSync.link!!.copy(error = "Binance didn't accept this key. Copy the API key and the secret key again, in full.")
        val state = data.binanceSyncedState.copy(link = link)
        BinanceContent(BinanceUi.build(state, data.today), BinanceActions())
    }

    @Test @Config(qualifiers = TALL)
    fun binanceConnect() = shoot("13-binance-connect") {
        BinanceConnectContent(
            ConnectUiState(error = "This key can also trade. For your safety the app only takes a key that can do nothing but read: make one with only \"Enable Reading\" ticked, and delete this one in Binance."),
            apiKey = rememberTextFieldState("Xk3pQ9vR2mT8wL5nB7cY1dF6gH4jK0sA9zE2uI8oP3qW5rT7yU1iO4pL6kJ8hG2f"),
            secret = rememberTextFieldState("made-up-secret-for-the-screenshot-only-0000000000000000000000000"),
            onBack = {},
            onConnect = {},
        )
    }

    /** Picking the MoMo or I&M payment for the P2P buy no payment was found for. */
    @Test @Config(qualifiers = TALL)
    fun binancePickPayment() = shoot("13-binance-pick-payment") {
        val state = data.binanceSyncedState
        val row = data.syncedLedger.rows.first { it.id == data.syncedBuy.id }
        val payments = BuyUi.choices(state, null, data.today).sortedBy { kotlin.math.abs(it.row.entity.occurredAt - row.entity.occurredAt) }
        val ui = BuyUiState(
            payments = payments,
            form = BuyForm(selected = payments.firstOrNull()?.id),
            rate = state.rate?.rwfPerUsdt,
            linking = BuyUi.target(row, data.today),
        )
        BuyUsdtContent(ui, onBack = {}, onSelect = {}, onUsdt = {}, onAlways = {}, onSave = {})
    }

    @Test @Config(qualifiers = TALL)
    fun binanceEntry() = shoot("13-binance-entry") {
        AddBinanceContent(
            AddBinanceUiState(type = EntryType.SPENT, amount = "12.50", note = "Sunset Books", categoryKey = "shopping", date = data.today, rate = java.math.BigDecimal("1460")),
        )
    }

    /** The "Update balance" dialog's content, drawn over the screen (a dialog window can't be captured here). */
    @Test fun binanceBalanceDialog() = shoot("13-binance-balance") {
        Box {
            BinanceContent(binanceUi(), BinanceActions())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)), contentAlignment = Alignment.Center) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    Column(Modifier.padding(24.dp)) {
                        Text("Your Binance balance", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(16.dp))
                        BalanceFields("301.42", onValue = {}, error = null)
                        Spacer(Modifier.height(24.dp))
                        Row(Modifier.align(Alignment.End)) {
                            TextButton(onClick = {}) { Text("Cancel") }
                            TextButton(onClick = {}) { Text("Save") }
                        }
                    }
                }
            }
        }
    }

    /** The MoMo payment that bought December's USDT: savings, not spending, and linked to the USDT. */
    @Test fun transactionUsdtBuy() = shoot("06-transaction-usdt-buy") {
        val row = data.binanceLedger.rows.first { it.entity.dedupKey == "sample:usdt-buy" }
        val buy = data.binanceState.buys.first { it.paymentId == row.id }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, buy = buy), today = data.today)
    }

    /** A cash-out filed under Savings & crypto with no USDT recorded yet. */
    @Test fun transactionRecordBuy() = shoot("06-transaction-record-buy") {
        val row = data.binanceLedger.rows.first { it.entity.dedupKey == "sample:savings" }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, canRecordBuy = true), today = data.today)
    }

    @Test fun recordingABuyFromAPayment() {
        var opened: Long? = null
        val row = data.binanceLedger.rows.first { it.entity.dedupKey == "sample:savings" }
        compose.setContent {
            MyFinanceTheme {
                TransactionContent(TransactionDetail(row.entity, row.wallet, row, canRecordBuy = true), onBoughtUsdt = { opened = it }, today = data.today)
            }
        }
        compose.onNodeWithText("Did this buy USDT?").performScrollTo().performClick()
        assertEquals(row.id, opened)
    }

    @Test fun undoingABuyAsksFirst() {
        var undone = 0
        val row = data.binanceLedger.rows.first { it.entity.dedupKey == "sample:usdt-buy" }
        val buy = data.binanceState.buys.first { it.paymentId == row.id }
        compose.setContent {
            MyFinanceTheme {
                TransactionContent(TransactionDetail(row.entity, row.wallet, row, buy = buy), onUndoBuy = { undone++ }, today = data.today)
            }
        }
        compose.onNodeWithText("Undo").performScrollTo().performClick()
        compose.onNodeWithText("Undo this buy?").assertExists()
        assertEquals(0, undone)
        compose.onNodeWithText("Undo the buy").performClick()
        assertEquals(1, undone)
    }

    private val payAt = data.today.atTime(18, 30)

    private fun aline() = data.payData().people.first { it.digits == "0780000001" }

    /** Two SIM cards, both MTN's, with MoMo on the second. */
    private val sims = listOf(SimCard(id = 3, slot = 1, name = "Work", mtn = true), SimCard(id = 7, slot = 2, name = "MTN Rwandacell", mtn = true))
    private val knownSim = MomoSim.among(sims, chosen = null, messages = 7)

    @Composable
    private fun Paying(form: PayForm, payData: PayData = data.payData(), sim: Sim = Sim.FINE, momoSim: MomoSim = MomoSim()) =
        PayContent(form, PayUi.build(form, payData, payAt, momoSim), sim = sim, today = data.today, zone = data.offset)

    /** The day after electricity was bought, its token still stands out. */
    private val tokenAt = PayTab.tokens(data.payData()).first().at + 20 * 3_600_000L

    @Composable
    private fun PayPage(now: Long = data.payAt) =
        PayTabContent(PayTab.build(data.payData(), now), today = Format.at(now, data.offset.totalSeconds).toLocalDate(), zone = data.offset)

    @Test @Config(qualifiers = YOURS)
    fun payTab() = shoot("20-pay-tab") { PayPage() }

    @Test @Config(qualifiers = YOURS)
    fun payTabDark() = shoot("20-pay-tab-dark", dark = true) { PayPage() }

    @Test @Config(qualifiers = YOURS)
    fun payTabWithNewToken() = shoot("20-pay-tab-new-token-dark", dark = true) { PayPage(tokenAt) }

    /** Before anything was paid from MoMo. */
    @Test @Config(qualifiers = YOURS)
    fun payTabEmpty() = shoot("20-pay-tab-empty") { PayTabContent(PayTabState(loading = false), today = data.today, zone = data.offset) }

    @Test @Config(qualifiers = YOURS)
    fun tokens() = shoot("20-tokens") { TokensContent(PayTab.tokens(data.payData()), today = data.today) }

    @Test @Config(qualifiers = YOURS)
    fun tokensDark() = shoot("20-tokens-dark", dark = true) { TokensContent(PayTab.tokens(data.payData()), today = data.today) }

    @Composable
    private fun TabPage(tab: Tab) = when (tab) {
        Tab.HOME -> HomeContent(homeState(), momoAlertsOff = false, actions = HomeActions())
        Tab.ACTIVITY -> ActivityContent(activityState(), query = "")
        Tab.PAY -> PayPage(tokenAt)
        Tab.INSIGHTS -> InsightsContent(insightsState())
        Tab.BUDGETS -> BudgetsContent(budgetsState())
    }

    /** A [tab] in the app's frame, with the bar over its end, and in the text size set on the phone. */
    private fun inApp(name: String, tab: Tab, dark: Boolean = false, textSize: Float = 1f, tabs: List<Tab> = Tab.entries) = still(name, dark) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
            Shell(rememberScreens(), tab, onTab = {}, made = emptyList(), touched = remember { LastTouched() }, tabs = tabs, page = { TabPage(it) }) {}
        }
    }

    @Test @Config(qualifiers = YOURS)
    fun payTabInApp() = inApp("20-pay-tab-in-app-dark", Tab.PAY, dark = true)

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun payTabSmall() = inApp("20-pay-tab-small", Tab.PAY)

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun payTabLow() = inApp("20-pay-tab-low-dark", Tab.PAY, dark = true)

    @Test @Config(qualifiers = YOURS)
    fun payTabLargerText() = inApp("20-pay-tab-text-1.3", Tab.PAY, textSize = 1.3f)

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun payTabLargestText() = inApp("20-pay-tab-text-2.0-dark", Tab.PAY, dark = true, textSize = 2f)

    // Every tab in the app's frame.

    @Test @Config(qualifiers = YOURS)
    fun inAppHome() = inApp("28-in-app-1-home", Tab.HOME)

    @Test @Config(qualifiers = YOURS)
    fun inAppHomeDark() = inApp("28-in-app-1-home-dark", Tab.HOME, dark = true)

    @Test @Config(qualifiers = YOURS)
    fun inAppActivity() = inApp("28-in-app-2-activity", Tab.ACTIVITY)

    @Test @Config(qualifiers = YOURS)
    fun inAppActivityDark() = inApp("28-in-app-2-activity-dark", Tab.ACTIVITY, dark = true)

    @Test @Config(qualifiers = YOURS)
    fun inAppPay() = inApp("28-in-app-3-pay", Tab.PAY)

    @Test @Config(qualifiers = YOURS)
    fun inAppInsights() = inApp("28-in-app-4-insights", Tab.INSIGHTS)

    @Test @Config(qualifiers = YOURS)
    fun inAppInsightsDark() = inApp("28-in-app-4-insights-dark", Tab.INSIGHTS, dark = true)

    @Test @Config(qualifiers = YOURS)
    fun inAppBudgets() = inApp("28-in-app-5-budgets", Tab.BUDGETS)

    @Test @Config(qualifiers = YOURS)
    fun inAppBudgetsDark() = inApp("28-in-app-5-budgets-dark", Tab.BUDGETS, dark = true)

    /** Without MoMo there is no Pay. */
    @Test @Config(qualifiers = YOURS)
    fun inAppWithoutPay() = inApp("28-in-app-without-pay", Tab.INSIGHTS, tabs = Tab.entries - Tab.PAY)

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun inAppSmall() = inApp("28-in-app-small-text-1.3", Tab.ACTIVITY, textSize = 1.3f)

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun inAppLow() = inApp("28-in-app-low", Tab.HOME)

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun inAppLargestText() = inApp("28-in-app-small-text-2.0-dark", Tab.BUDGETS, dark = true, textSize = 2f)

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun tokensLargestText() = still("20-tokens-text-2.0") {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { TokensContent(PayTab.tokens(data.payData()), today = data.today) }
    }

    /** The page with one field: anyone, by name, number or code. */
    @Test @Config(qualifiers = YOURS)
    fun payAnyone() = shoot("16-pay-anyone") { Paying(PayForm(anyone = true)) }

    @Test @Config(qualifiers = YOURS)
    fun payAnyoneDark() = shoot("16-pay-anyone-dark", dark = true) { Paying(PayForm(anyone = true)) }

    @Test @Config(qualifiers = YOURS)
    fun payAnyoneByName() = shoot("16-pay-anyone-name") { Paying(PayForm(anyone = true).looking("al")) }

    /** Neither the number nor its network has to be said twice: how it starts tells, and can be corrected. */
    @Test @Config(qualifiers = YOURS)
    fun payAnyoneNewNumber() = shoot("16-pay-anyone-new-number-dark", dark = true) { Paying(PayForm(anyone = true).looking("0730 000 003")) }

    @Test @Config(qualifiers = YOURS)
    fun payAnyoneByCode() = shoot("16-pay-anyone-code") { Paying(PayForm(anyone = true).looking("052346")) }

    /** The start of a number, and the whole code of a shop. */
    @Test @Config(qualifiers = YOURS)
    fun payAnyoneNumberOrCode() = shoot("16-pay-anyone-number-or-code") { Paying(PayForm(anyone = true).looking("07234")) }

    @Test @Config(qualifiers = YOURS)
    fun payAnyoneWhichNetwork() = shoot("16-pay-anyone-which-network") { Paying(PayForm(anyone = true).looking("0750000001")) }

    @Test @Config(qualifiers = YOURS)
    fun payAnyoneWhichNetworkDark() = shoot("16-pay-anyone-which-network-dark", dark = true) { Paying(PayForm(anyone = true).looking("0750000001")) }

    @Test @Config(qualifiers = YOURS)
    fun payAnyoneBills() = shoot("16-pay-anyone-bills") { Paying(PayForm(anyone = true).looking("canal")) }

    @Test @Config(qualifiers = YOURS)
    fun payAnyoneNobody() = shoot("16-pay-anyone-nobody") { Paying(PayForm(anyone = true).looking("Zebra")) }

    /** Nobody was paid from here yet. */
    @Test @Config(qualifiers = YOURS)
    fun payAnyoneFirst() = shoot("16-pay-anyone-first") {
        val nothingYet = AnalyticsRepository.build(emptyList(), data.wallets, data.rules, settings = data.settings)
        Paying(PayForm(anyone = true), data.payData(saved = emptyList(), ledger = nothingYet))
    }

    /** Tapped on the Pay tab: as much as the last time, until something else is typed. */
    @Test @Config(qualifiers = YOURS)
    fun payAgain() = shoot("16-pay-again") { Paying(PayUi.to("0780000001", PayRoute.MOMO_NUMBER, data.payData())!!) }

    @Test @Config(qualifiers = YOURS)
    fun payAgainDark() = shoot("16-pay-again-dark", dark = true) { Paying(PayUi.to("0780000001", PayRoute.MOMO_NUMBER, data.payData())!!) }

    /** The first page for one way to pay: who gets it. */
    @Test fun pay() = shoot("16-pay") { Paying(PayForm()) }

    @Test fun payDark() = shoot("16-pay-dark", dark = true) { Paying(PayForm()) }

    /** Back on it with someone chosen, who is on top of the others now. */
    @Test fun payChosen() = shoot("16-pay-chosen") { Paying(PayForm(picked = aline(), amountText = "5000", step = PayStep.WHO)) }

    /** The second page: how much. */
    @Test fun payHowMuchDark() = shoot("16-pay-how-much-dark", dark = true) { Paying(PayForm(picked = aline())) }

    @Test fun paySomeone() = shoot("16-pay-someone") { Paying(PayForm(picked = aline(), amountText = "5000")) }

    @Test fun paySomeoneDark() = shoot("16-pay-someone-dark", dark = true) { Paying(PayForm(picked = aline(), amountText = "5000")) }

    /** More than there is on MoMo, and the overdraft with it. */
    @Test fun payTooMuch() = shoot("16-pay-too-much") { Paying(PayForm(picked = aline(), amountText = "2500000")) }

    private val onAirtel by lazy { data.payData(ledger = data.airtelLedger) }

    /** Who was paid on Airtel before, most of them without a number in MoMo's messages. */
    @Test fun payAirtel() = shoot("16-pay-airtel") { Paying(PayForm(network = Network.AIRTEL), onAirtel) }

    @Test fun payAirtelDark() = shoot("16-pay-airtel-dark", dark = true) { Paying(PayForm(network = Network.AIRTEL), onAirtel) }

    @Test fun payAirtelFirst() = shoot("16-pay-airtel-first") { Paying(PayForm(network = Network.AIRTEL), data.payData(saved = emptyList())) }

    @Test fun payAirtelNumberNeeded() = shoot("16-pay-airtel-number-needed-dark", dark = true) {
        val sandrine = onAirtel.people.first { it.momoName == "SANDRINE UWERA" }
        Paying(PayForm(picked = sandrine, digits = "0730000004", amountText = "15000", step = PayStep.WHO), onAirtel, momoSim = knownSim)
    }

    /** A number typed in full, on Airtel, that the app has never paid; on a phone with another operator's SIM. */
    private val newOnAirtel = PayForm(query = "0730000003", amountText = "20000")

    @Test fun payNewAirtelNumber() = shoot("16-pay-airtel-new") { Paying(newOnAirtel, sim = Sim.OTHER) }

    @Test fun payNewAirtelNumberHowMuch() = shoot("16-pay-airtel-new-how-much") { Paying(newOnAirtel.copy(step = PayStep.HOW_MUCH), sim = Sim.OTHER) }

    /** What you chose goes against how the number starts. */
    @Test fun payMovedNumber() = shoot("16-pay-airtel-moved") {
        Paying(PayForm(query = "0780000003", amountText = "20000").to(PayRoute.EKASH_NUMBER))
    }

    /** Someone paid before whose number MoMo hides, while it is typed. */
    @Test fun payNumberNeeded() = shoot("16-pay-number-needed") {
        val landlord = data.payData().people.first { it.momoName == "ERIC HABIMANA" }
        Paying(PayForm(picked = landlord, digits = "07800", amountText = "250000"))
    }

    /** MoMo has shortened a name, so it can be someone whose number the app has. Only the owner knows. */
    @Test fun payMaybeSame() = shoot("16-pay-maybe-same") {
        val shortened = KnownPayee(PayeeKind.NUMBER, digits = null, momoName = "Patrick N.", times = 1, lastAt = data.today.atTime(9, 12), lastAmounts = listOf(7_000))
        Paying(PayForm(picked = shortened, amountText = "7000"))
    }

    @Test fun payShops() = shoot("16-pay-shops-dark", dark = true) { Paying(PayForm(PayeeKind.SHOP)) }

    @Test fun payShop() = shoot("16-pay-shop") {
        val shop = data.payData().shops.first { it.digits == "052341" }
        Paying(PayForm(PayeeKind.SHOP, picked = shop, amountText = "18400"))
    }

    @Test fun payMyBank() = shoot("16-pay-bank") { Paying(PayForm(PayeeKind.BANK, amountText = "50000")) }

    @Test fun payMyAccounts() = shoot("16-pay-accounts-dark", dark = true) { Paying(PayForm(PayeeKind.BANK, amountText = "50000", step = PayStep.WHO)) }

    @Test fun payFromOneOfTwoSims() = shoot("16-pay-two-sims") { Paying(PayForm(picked = aline(), amountText = "5000"), momoSim = knownSim) }

    @Test fun payFromOneOfTwoSimsDark() =
        shoot("16-pay-two-sims-dark", dark = true) { Paying(PayForm(picked = aline(), amountText = "5000"), momoSim = knownSim) }

    /** Both SIM cards are MTN's and the app can't see MoMo's messages: only the owner knows which one MoMo is on. */
    @Test fun payWhichSim() = shoot("16-pay-which-sim") { Paying(PayForm(), momoSim = MomoSim.among(sims, null, null)) }

    @Test fun payWhichSimDark() = shoot("16-pay-which-sim-dark", dark = true) { Paying(PayForm(), momoSim = MomoSim.among(sims, null, null)) }

    @Test fun payChangingSim() = shoot("16-pay-change-sim") {
        Asking(WHICH_SIM, "Close", page = { Paying(PayForm(picked = aline(), amountText = "5000"), momoSim = knownSim) }) { SimsToPickFrom(knownSim, {}) }
    }

    @Test fun payMyBankFirst() = shoot("16-pay-bank-first") { Paying(PayForm(PayeeKind.BANK), data.payData(saved = emptyList())) }

    private fun startedPayment(
        status: PaymentStatus = PaymentStatus.WAITING,
        paid: StartedUi.Paid? = null,
        minutesAgo: Int = 0,
        filledIn: FilledIn = FilledIn.ALL,
    ) = StartedUi(
        id = 1, status = status, route = PayRoute.MOMO_NUMBER, name = "Aline", to = "0780 000 001", nameAtMtn = "Aline Uwase", amountMinor = 5_000,
        digits = "0780000001", filledIn = filledIn, startedAt = System.currentTimeMillis() - minutesAgo * 60_000L, paid = paid,
    )

    private val paidInFull = StartedUi.Paid(
        txId = 1, amountMinor = 5_000, feeMinor = 100, balanceMinor = 597_200, name = "Aline Uwase", category = Categories.SENT_PEOPLE,
    )

    /** Before the first payment, with a reason for what Android is about to ask. */
    @Test fun payReady() {
        still("16-pay-ready") { ReadyContent(ReadyUi(startedPayment(), asksForCalls = true, severalSims = true)) }
        compose.onNodeWithText("Type your MoMo PIN there").assertIsDisplayed()
    }

    @Test fun payReadyDark() =
        still("16-pay-ready-dark", dark = true) { ReadyContent(ReadyUi(startedPayment(), asksForCalls = true, severalSims = true)) }

    /** The first time by MTN's menu: all there is to paste and type there is in sight on a small phone. */
    @Test fun payReadyForMenu() {
        still("16-pay-ready-menu") { ReadyContent(ReadyUi(startedPayment(filledIn = FilledIn.KIND), asksForCalls = false)) }
        compose.onNodeWithText("Type your MoMo PIN there").assertIsDisplayed()
    }

    /** Only the PIN is left to type. MTN may refuse the code, and the way out is in sight below its window. */
    @Test fun payWaiting() {
        still("16-pay-waiting") { StartedContent(startedPayment(), Opened.DIALLED) }
        compose.onNodeWithText("Type your MoMo PIN there").assertIsDisplayed()
        compose.onNodeWithText("Open MTN's menu").assertIsDisplayed()
        compose.onNodeWithText("Open the code again").assertIsDisplayed()
    }

    @Test fun payWaitingDark() = still("16-pay-waiting-dark", dark = true) { StartedContent(startedPayment(), Opened.DIALLED) }

    /** It went out on the SIM card you chose, and MoMo's messages don't say that it is the right one. */
    private val chosenSim = SimUsed(sims[0], other = sims[1], sure = false)

    @Test fun payOnOtherSim() {
        still("16-pay-other-sim") { StartedContent(startedPayment(), Opened.DIALLED, chosenSim, severalSims = true) }
        compose.onNodeWithText("Use SIM 2 instead").assertIsDisplayed()
    }

    @Test fun payOnOtherSimDark() =
        still("16-pay-other-sim-dark", dark = true) { StartedContent(startedPayment(), Opened.DIALLED, chosenSim, severalSims = true) }

    @Test fun payByMenu() {
        still("16-pay-menu") { StartedContent(startedPayment(filledIn = FilledIn.KIND), Opened.DIALLED) }
        compose.onNodeWithText("Type your MoMo PIN there").assertIsDisplayed()
        compose.onNodeWithText("Open the menu again").assertIsDisplayed()
    }

    @Test fun payByMenuDark() = still("16-pay-menu-dark", dark = true) { StartedContent(startedPayment(filledIn = FilledIn.KIND), Opened.DIALLED) }

    @Test fun payByWholeMenu() = still("16-pay-whole-menu") { StartedContent(startedPayment(filledIn = FilledIn.NOTHING), Opened.DIALLED) }

    /** No message for minutes: what may have happened is in sight, instead of steps that are over. */
    @Test fun payLate() {
        still("16-pay-late") { StartedContent(startedPayment(minutesAgo = 3), Opened.DIALLED) }
        compose.onNodeWithText("Nothing from MoMo yet").assertIsDisplayed()
        compose.onNodeWithText("Did MTN refuse it?").assertIsDisplayed()
        compose.onNodeWithText("Check the name MTN shows").assertDoesNotExist()
    }

    /** A code for another phone has to stay readable, however long it takes. */
    @Test fun payNowhereLate() {
        still("16-pay-nowhere") { StartedContent(startedPayment(minutesAgo = 3), Opened.NOWHERE) }
        compose.onNodeWithText("*182*1*1*0780000001*5000#").assertIsDisplayed()
        compose.onNodeWithText("Nothing from MoMo yet").assertDoesNotExist()
        compose.onNodeWithText("Open MTN's menu").assertDoesNotExist()
    }

    @Test fun payInDialer() = still("16-pay-in-dialer") {
        StartedContent(startedPayment(), Opened.IN_DIALER, severalSims = true, momoReadable = false, opensByItself = false)
    }

    @Test fun payPaid() = shoot("16-pay-paid") { StartedContent(startedPayment(PaymentStatus.PAID, paidInFull)) }

    @Test fun payPaidDark() = shoot("16-pay-paid-dark", dark = true) { StartedContent(startedPayment(PaymentStatus.PAID, paidInFull)) }

    @Test fun payPaidByMenu() = shoot("16-pay-paid-by-menu") {
        val less = StartedUi.LessToType(FilledIn.ALL, chosen = false)
        StartedContent(startedPayment(PaymentStatus.PAID, paidInFull.copy(less = less), filledIn = FilledIn.KIND))
    }

    /** Ten times as much was typed in MTN's window, and less typing was chosen for the next time. */
    @Test fun payPaidOtherAmount() = shoot("16-pay-paid-other-amount") {
        val less = StartedUi.LessToType(FilledIn.ALL, chosen = true)
        StartedContent(startedPayment(PaymentStatus.PAID, paidInFull.copy(amountMinor = 50_000, less = less), filledIn = FilledIn.KIND))
    }

    @Test fun payFailed() = still("16-pay-failed") { StartedContent(startedPayment(PaymentStatus.FAILED)) }

    // Airtime and bills

    @Test fun billAirtime() = shoot("19-bill-airtime") { Paying(PayForm(PayeeKind.LINE, amountText = "2000")) }

    @Test fun billAirtimeDark() = shoot("19-bill-airtime-dark", dark = true) { Paying(PayForm(PayeeKind.LINE, amountText = "2000")) }

    @Test fun billAirtimeForWhom() = shoot("19-bill-airtime-for-whom") { Paying(PayForm(PayeeKind.LINE, step = PayStep.WHO)) }

    @Test fun billElectricityDark() = shoot("19-bill-electricity-dark", dark = true) { Paying(PayForm(PayeeKind.METER, amountText = "10000")) }

    @Test fun billMeters() = shoot("19-bill-meters") { Paying(PayForm(PayeeKind.METER, step = PayStep.WHO)) }

    @Test fun billFirstMeterDark() = shoot("19-bill-first-meter-dark", dark = true) {
        Paying(PayForm(PayeeKind.METER, digits = "12345678901", label = "Home"), data.payData(saved = emptyList()))
    }

    @Test fun billWaterDark() = shoot("19-bill-water-dark", dark = true) { Paying(PayForm(PayeeKind.WATER)) }

    @Test fun billIrembo() = shoot("19-bill-irembo") { Paying(PayForm(PayeeKind.IREMBO, digits = "880000000001"), momoSim = knownSim) }

    @Test fun billTv() = shoot("19-bill-tv") { Paying(PayForm(PayeeKind.TV)) }

    @Test fun billBundlesDark() = shoot("19-bill-bundles-dark", dark = true) { Paying(PayForm(PayeeKind.BUNDLES)) }

    @Test fun billCanalBox() = shoot("19-bill-canalbox") { Paying(PayForm(PayeeKind.CANALBOX, digits = "GP00A1B2C3", label = "Home")) }

    @Test fun billTaxesDark() = shoot("19-bill-taxes-dark", dark = true) { Paying(PayForm(PayeeKind.TAXES)) }

    private fun startedBill(form: PayForm, filledIn: FilledIn? = null): StartedUi {
        val state = PayUi.build(form, data.payData(), payAt)
        return StartedUi.of(state.payment!!, filledIn ?: state.filledIn).copy(startedAt = System.currentTimeMillis())
    }

    @Test fun billElectricityWaiting() = still("19-bill-electricity-waiting") { StartedContent(startedBill(PayForm(PayeeKind.METER, amountText = "10000")), Opened.DIALLED) }

    @Test fun billBundlesWaiting() = still("19-bill-bundles-waiting") { StartedContent(startedBill(PayForm(PayeeKind.BUNDLES)), Opened.DIALLED) }

    @Test fun billTvReadyDark() = still("19-bill-tv-ready-dark", dark = true) {
        ReadyContent(ReadyUi(startedBill(PayForm(PayeeKind.TV, digits = "20000000001")), asksForCalls = false))
    }

    private fun electricityPaid(): StartedUi {
        val bought = StartedUi.Paid(1, 10_000, 0, 587_300, null, Categories.UTILITIES, TokenUi("12345-67890-11111-22222", "39.1", "Home"))
        return startedBill(PayForm(PayeeKind.METER, amountText = "10000")).copy(status = PaymentStatus.PAID, paid = bought)
    }

    @Test fun billElectricityPaid() = shoot("19-bill-electricity-paid") { StartedContent(electricityPaid()) }

    @Test fun billElectricityPaidDark() = shoot("19-bill-electricity-paid-dark", dark = true) { StartedContent(electricityPaid()) }

    @Test fun transactionElectricityDark() = shoot("06-transaction-electricity-dark", dark = true) {
        val row = data.ledger.rows.first { it.entity.counterparty == "MTN Cash Power" }
        val token = TokenUi.of(row.entity, TokenUi.meters(data.payees))
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, payAgain = PayRoute.ELECTRICITY, token = token), today = data.today)
    }

    @Test fun transactionPayAgain() = shoot("06-transaction-pay-again") {
        val row = data.ledger.rows.first { it.entity.counterparty == "ALINE UWASE" && it.entity.direction == Direction.DEBIT }
        TransactionContent(TransactionDetail(row.entity, row.wallet, row, payAgain = PayRoute.MOMO_NUMBER), today = data.today)
    }

    @Test fun rules() = shoot("08-rules") { RulesContent(RulesStateBuilder.build(data.rules, data.ledger)) }

    private val backupAt = 1_797_854_700_000L

    @Test fun yourData() = still("10-your-data") {
        Column {
            YourDataPart(lastBackupMs = null, status = DataStatus.Idle, onBackUp = {}, onRestore = {}, onExport = {})
            YourDataPart(
                lastBackupMs = backupAt,
                status = DataStatus.Done("Backup saved, with 2,712 transactions, 14 rules and 3 budgets. Keep the file and its password somewhere safe."),
                onBackUp = {}, onRestore = {}, onExport = {},
            )
        }
    }

    @Test fun yourDataDark() = still("10-your-data-dark", dark = true) {
        YourDataPart(lastBackupMs = backupAt, status = DataStatus.Working("Locking and saving your backup…"), onBackUp = {}, onRestore = {}, onExport = {}, enabled = false)
    }

    @Composable
    private fun Settings(textSize: Float = 1f, chosen: Appearance = Appearance.PHONE) = CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
        SettingsContent(
            AppSettings(appearance = chosen, ownerName = "Sample Owner", budgetAlerts = true, monthReview = true, biometricEnabled = true),
            SettingsFacts(
                listOf(Wallet.MOMO to "Reads MoMo's SMS as they arrive", Wallet.IM_BANK to "Checked just now", Wallet.BINANCE to "Typed in by you"),
                rules = 3, toReview = 2, fingerprint = true,
            ),
        ) { YourDataPart(lastBackupMs = backupAt, status = DataStatus.Idle, onBackUp = {}, onRestore = {}, onExport = {}) }
    }

    @Test @Config(qualifiers = TALL)
    fun settings() = shoot("20-settings") { Settings(chosen = Appearance.LIGHT) }

    @Test @Config(qualifiers = TALL)
    fun settingsDark() = shoot("20-settings-dark", dark = true) { Settings(chosen = Appearance.DARK) }

    @Test @Config(qualifiers = "w411dp-h2900dp-xhdpi")
    fun settingsWhole() = still("20-settings-whole") { Settings(chosen = Appearance.LIGHT) }

    @Test @Config(qualifiers = "w411dp-h2900dp-xhdpi")
    fun settingsWholeDark() = still("20-settings-whole-dark", dark = true) { Settings(chosen = Appearance.DARK) }

    @Test @Config(qualifiers = "w360dp-h2600dp-xhdpi")
    fun settingsLargestText() = still("20-settings-text-2.0") { Settings(textSize = 2f) }

    private val typing = LockUiState(pin = "25", biometricEnabled = true)

    @Test @Config(qualifiers = YOURS)
    fun lock() = still("23-lock") { LockContent(typing, onFingerprint = {}) }

    @Test @Config(qualifiers = YOURS)
    fun lockDark() = still("23-lock-dark", dark = true) { LockContent(typing.copy(pin = "2580"), onFingerprint = {}) }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun lockSmall() = still("23-lock-small") { LockContent(typing.copy(pin = "", error = "Wrong PIN")) }

    /** With the three buttons at the bottom of the screen, on a phone that isn't as high as today's. */
    @Test @Config(qualifiers = "w360dp-h688dp-xhdpi")
    fun lockWithButtons() = still("23-lock-360x688") { LockContent(typing.copy(pin = ""), season = Season.HOLIDAYS) }

    @Test @Config(qualifiers = "w360dp-h688dp-xhdpi")
    fun lockWithButtonsDark() = still("23-lock-360x688-dark", dark = true) { LockContent(typing.copy(length = 4), onFingerprint = {}, season = Season.HOLIDAYS) }

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun lockLow() = still("23-lock-low-dark", dark = true) { LockContent(typing, onFingerprint = {}) }

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun lockLargestText() = still("23-lock-text-2.0") {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { LockContent(typing, onFingerprint = {}) }
    }

    /** A page of the setup, in the build for Google Play or, with [readsSms], in the other one. */
    private fun setup(name: String, step: Step, dark: Boolean = false, readsSms: Boolean = false, textSize: Float = 1f, state: OnboardingUiState = OnboardingUiState()) =
        still(name, dark) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
                OnboardingContent(state.copy(step = step), StandInSms(readsSms))
            }
        }

    @Test @Config(qualifiers = YOURS)
    fun setupWelcome() = setup("24-setup-1-welcome", Step.WELCOME)

    @Test @Config(qualifiers = YOURS)
    fun setupWelcomeDark() = setup("24-setup-1-welcome-dark", Step.WELCOME, dark = true)

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun setupWelcomeSmall() = setup("24-setup-1-welcome-small", Step.WELCOME)

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun setupWelcomeLargestText() = setup("24-setup-1-welcome-text-2.0", Step.WELCOME, textSize = 2f)

    @Test @Config(qualifiers = YOURS)
    fun setupName() = setup("24-setup-2-name", Step.NAME)

    @Test @Config(qualifiers = YOURS)
    fun setupAccounts() = setup("24-setup-3-accounts", Step.WALLETS)

    @Test @Config(qualifiers = YOURS)
    fun setupMomo() = setup("24-setup-4-momo", Step.MOMO)

    @Test @Config(qualifiers = YOURS)
    fun setupMomoSms() = setup("24-setup-4-momo-sms-dark", Step.MOMO, dark = true, readsSms = true)

    @Test @Config(qualifiers = YOURS)
    fun setupGmail() = setup("24-setup-5-gmail", Step.GMAIL, state = OnboardingUiState(imBank = true))

    @Test @Config(qualifiers = YOURS)
    fun setupPin() = setup("24-setup-6-pin", Step.PIN)

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun setupPinSmall() = setup("24-setup-6-pin-small", Step.PIN)

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun setupPinLow() = setup("24-setup-6-pin-low-dark", Step.PIN, dark = true)

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun setupPinLargestText() = setup("24-setup-6-pin-text-2.0", Step.PIN, textSize = 2f)

    /** The second time, after a slip of the finger the first time that was tried. */
    private fun notTheSame(first: PinAsk = PinAsk.NEW) = PinChoice(first, nowHas = 4).apply {
        if (first == PinAsk.NOW) wasRight()
        "2580".forEach(::type)
        choose()
        "2589".forEach(::type)
        isSame()
    }

    @Test @Config(qualifiers = YOURS)
    fun setupPinAgain() = still("24-setup-7-pin-again-dark", dark = true) {
        OnboardingContent(OnboardingUiState(step = Step.PIN), StandInSms(available = false), pin = notTheSame())
    }

    @Test @Config(qualifiers = YOURS)
    fun changePin() = still("20-change-pin") { OnSheet { ChangePinContent(PinChoice(PinAsk.NOW, nowHas = 4).apply { "25".forEach(::type) }) } }

    @Test @Config(qualifiers = YOURS)
    fun changePinAgain() = still("20-change-pin-again-dark", dark = true) { OnSheet { ChangePinContent(notTheSame(PinAsk.NOW)) } }

    /** The top of Settings, with [chosen] as the app's colours and the text size set on the phone. */
    @Composable
    private fun LightAndDark(chosen: Appearance, textSize: Float = 1f) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
            Scaffold(topBar = { AppTopBar("Settings", onBack = {}) }, containerColor = MaterialTheme.colorScheme.background) { padding ->
                ArrivingColumn(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), gap = 0.dp) {
                    AppearancePart(chosen, onChoose = {})
                }
            }
        }
    }

    @Test @Config(qualifiers = YOURS)
    fun lightChosen() = shoot("21-light-and-dark") { LightAndDark(Appearance.LIGHT) }

    @Test @Config(qualifiers = YOURS)
    fun darkChosen() = shoot("21-light-and-dark-dark", dark = true) { LightAndDark(Appearance.DARK) }

    @Test @Config(qualifiers = "w411dp-h914dp-night-420dpi")
    fun sameAsPhoneChosen() = shoot("21-light-and-dark-as-phone-dark", dark = true) { LightAndDark(Appearance.PHONE) }

    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi")
    fun lightAndDarkSmall() = still("21-light-and-dark-small") { LightAndDark(Appearance.PHONE) }

    @Test @Config(qualifiers = "w846dp-h387dp-420dpi")
    fun lightAndDarkLow() = still("21-light-and-dark-low-dark", dark = true) { LightAndDark(Appearance.DARK) }

    @Test @Config(qualifiers = YOURS)
    fun lightAndDarkLargerText() = still("21-light-and-dark-text-1.3") { LightAndDark(Appearance.PHONE, textSize = 1.3f) }

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun lightAndDarkLargestText() = still("21-light-and-dark-text-2.0-dark", dark = true) { LightAndDark(Appearance.DARK, textSize = 2f) }

    /** Where Settings tells how reading I&M's alerts is going. */
    @Composable
    private fun Gmail(state: GmailState, settings: AppSettings = AppSettings(imapLastSyncMs = backupAt, imapLastFound = 1, imapLastSaved = 1), textSize: Float = 1f) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GmailSetupSection("sample.owner@example.com", onEmailChange = {}, status = GmailStatus.Idle, onConnect = {}) {
                    GmailConnected("sample.owner@example.com", settings, state, missingDetails = 0, onCheckNow = {}, onReadAgain = {}, onDisconnect = {})
                }
            }
        }
    }

    @Test @Config(qualifiers = YOURS)
    fun gmailWatching() = still("22-gmail-dark", dark = true) { Gmail(GmailState.WATCHING) }

    @Test @Config(qualifiers = YOURS)
    fun gmailOffline() = still("22-gmail-offline") {
        Gmail(GmailState.OFFLINE, AppSettings(imapLastSyncMs = backupAt, imapLastError = "Could not reach Gmail.", cardEmails = true))
    }

    @Test @Config(qualifiers = "w360dp-h1500dp-xhdpi")
    fun gmailLargestText() = still("22-gmail-text-2.0-dark", dark = true) { Gmail(GmailState.LOOKING, textSize = 2f) }

    /** Dialogs open in their own window, which these screenshots can't capture: the text is checked instead. */
    @Test fun restoreConfirm() {
        compose.setContent {
            MyFinanceTheme {
                RestoreConfirmDialog(BackupPreview(backupAt, "0.3.3", transactions = 2_712, rules = 14, budgets = 3, settlements = 2), onRestore = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("Restore this backup?").assertExists()
        compose.onNodeWithText("It has 2,712 transactions, 14 rules, 3 budgets and 2 loans marked paid back.", substring = true).assertExists()
        compose.onNodeWithText("Nothing on this phone is deleted.", substring = true).assertExists()
    }

    /** What is on a sheet, drawn on the sheet's colour: the sheet itself is a separate window. */
    @Composable
    private fun OnSheet(content: @Composable () -> Unit) =
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), modifier = Modifier.padding(top = 24.dp)) {
            CompositionLocalProvider(LocalOnBox provides AppTheme.colors.dark) { Box(Modifier.padding(top = 24.dp)) { content() } }
        }

    @Test @Config(qualifiers = TALL)
    fun pickerLoanCaption() = still("11-picker-loan") {
        OnSheet {
            CategoryPickerContent(
                current = Categories.SENT_PEOPLE,
                direction = Direction.DEBIT,
                payee = "Sandrine Uwera",
                canAlwaysLoan = true,
                onPick = { _, _ -> },
            )
        }
    }

    @Composable
    private fun WhatFor() = OnSheet {
        val row = data.ledger.rows.first { it.unsorted }
        val ask = data.ledger.ask(row, data.today)!!
        CategoryPickerContent(
            current = null,
            direction = Direction.DEBIT,
            payee = ask.payee,
            title = "What was it for?",
            subtitle = "${ask.payee} · 10,000\u00A0RWF · ${ask.paidAt}",
            likely = ask.likely,
            onPick = { _, _ -> },
        )
    }

    /** What the button beside the likely categories opens. */
    @Test fun pickerWhatFor() = still("11-picker-what-for") { WhatFor() }

    @Test fun pickerWhatForDark() = still("11-picker-what-for-dark", dark = true) { WhatFor() }

    /** The same for money that came in: from a friend, from betting, or your own. */
    @Test fun pickerMoneyIn() = still("11-picker-money-in") {
        OnSheet {
            CategoryPickerContent(
                current = Categories.BETTING,
                direction = Direction.CREDIT,
                payee = "KIVU BET Ltd",
                onPick = { _, _ -> },
            )
        }
    }

    /** The list behind "Add" on Budgets. */
    @Test fun budgetsWhichCategory() = still("04-budgets-which-category") {
        OnSheet {
            CandidateList(budgetsState().candidates, onPick = {})
        }
    }

    /** The figure that comes first in a row is the one that puts it there, so the figures go down with the list. */
    @Test fun budgetCategoriesSayWhyTheyComeFirst() {
        val candidates = listOf(
            BudgetCandidate(Categories.TRANSPORT, usualMinor = 23_812, suggestedMinor = 24_000, spentMinor = 81_600),
            BudgetCandidate(Categories.EATING_OUT, usualMinor = 64_380, suggestedMinor = 65_000, spentMinor = 1_200),
            BudgetCandidate(Categories.HEALTH, usualMinor = null, suggestedMinor = null, spentMinor = 8_000),
            BudgetCandidate(Categories.EDUCATION, usualMinor = 0, suggestedMinor = null, spentMinor = 0),
        )
        compose.setContent { MyFinanceTheme { CandidateList(candidates, onPick = {}) } }
        compose.onNodeWithText("81,600\u00A0RWF this month, usually 23,800").assertExists()
        compose.onNodeWithText("Usually about 64,400\u00A0RWF a month").assertExists()
        compose.onNodeWithText("8,000\u00A0RWF this month").assertExists()
        compose.onNodeWithText("Nothing spent recently").assertExists()
    }

    /** The sample's own months, with its salary in the plan and Home's total to start from. */
    private fun independenceInputs() = IndependenceInputs.from(
        data.binanceLedger, data.summaries, data.binanceState, IndependenceSettings(salaryMinor = 865_000, planPercent = 20), data.today,
    )

    private fun independenceState(percent: Int? = null, growth: Int? = null, inputs: IndependenceInputs = independenceInputs()) =
        IndependenceStateBuilder.build(inputs, percent, growth, data.today)

    @Test fun independence() = shoot("15-independence") { IndependenceContent(independenceState()) }

    @Test fun independenceDark() = shoot("15-independence-dark", dark = true) { IndependenceContent(independenceState()) }

    @Test @Config(qualifiers = TALL)
    fun independenceFull() = shoot("15-independence-full") { IndependenceContent(independenceState()) }

    @Test @Config(qualifiers = TALL)
    fun independenceSavingMore() = shoot("15-independence-saving-more-dark", dark = true) { IndependenceContent(independenceState(percent = 45, growth = 3)) }

    /**
     * Spending more than comes in, with payments to make that are new: it starts from the plan's share and
     * says why. Made-up amounts, shaped like the plan of [heavyBasis].
     */
    private fun shortInputs(): IndependenceInputs {
        val sample = independenceInputs()
        val months = sample.basis.usual!!.months
        return IndependenceInputs(
            basis = IndependenceBasis(UsualFlow(months, 1_230_000, 1_412_300, 14_600, 402_000, 88_000), salaryMinor = 1_200_000, planPercent = 20, haveMinor = 412_350),
            payments = heavyBasis.payments.map { it.payment },
            paymentsSeenMinor = 350_000,
        )
    }

    @Test @Config(qualifiers = TALL)
    fun independenceNothingKept() = shoot("15-independence-nothing-kept") { IndependenceContent(independenceState(percent = 40, inputs = shortInputs())) }

    @Test fun independenceHidden() = shoot("15-independence-hidden") {
        CompositionLocalProvider(LocalHideAmounts provides true) { IndependenceContent(independenceState(growth = 0)) }
    }

    /** No salary seen and none typed: it asks for one, and still explains itself. */
    @Test fun independenceNoIncome() = shoot("15-independence-no-income") {
        IndependenceContent(independenceState(inputs = IndependenceInputs(IndependenceBasis(null, null, 20, 64_000))))
    }

    @Test fun independenceSlidersAndList() {
        val shares = mutableListOf<Int?>()
        val growths = mutableListOf<Int>()
        var kept = 0
        compose.setContent {
            MyFinanceTheme {
                IndependenceContent(independenceState(percent = 45), IndependenceActions(onShare = { shares += it }, onGrowth = { growths += it }, onGrowthDone = { kept++ }))
            }
        }
        compose.onNodeWithContentDescription("Share of what comes in that you save").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(33.4f) }
        assertEquals(listOf<Int?>(33), shares)
        compose.onNodeWithContentDescription("Growth of your savings a year, after inflation").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(2.8f) }
        assertEquals(listOf(3), growths)
        assertEquals(1, kept)
        compose.onNodeWithText("30%").performScrollTo().performClick()
        // Back to your own share, not to a number.
        compose.onNodeWithText("Back to the", substring = true).performScrollTo().performClick()
        assertEquals(listOf(33, 30, null), shares)
    }

    @Test fun planAndInsightsLeadToIndependence() {
        var share = 0
        compose.setContent { MyFinanceTheme { PlanContent(planState("865000"), onOpenIndependence = { share = it }) } }
        compose.onNodeWithText("When could I live off 20% saved?").performScrollTo().performClick()
        assertEquals(20, share)
    }

    /** The home screen widget as Android draws it from its RemoteViews, on a made-up wallpaper. It goes by the phone. */
    @Test fun widget() = drawWidget("14-widget")

    @Test @Config(qualifiers = "w400dp-h880dp-night-xhdpi")
    fun widgetDark() = drawWidget("14-widget-dark")

    private fun drawWidget(name: String) {
        val home = homeState()
        val at = data.today.atTime(21, 49)
        val shown = WidgetContent.from(home, hideAmounts = false, at)
        val hidden = WidgetContent.from(home, hideAmounts = true, at)
        still(name) {
            Column(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B3A55), Color(0xFF16202F)))).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Widget(shown, WidgetViews.Layout.FULL, Modifier.fillMaxWidth().height(200.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Widget(shown, WidgetViews.Layout.SQUARE, Modifier.weight(1f).height(176.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Widget(shown, WidgetViews.Layout.WORDS, Modifier.fillMaxWidth().height(80.dp))
                        Widget(hidden, WidgetViews.Layout.WORDS, Modifier.fillMaxWidth().height(80.dp))
                    }
                }
                Widget(shown, WidgetViews.Layout.WIDE, Modifier.fillMaxWidth().height(92.dp))
                Widget(hidden, WidgetViews.Layout.MEDIUM, Modifier.fillMaxWidth().height(150.dp))
                AndroidView(
                    factory = { ctx -> FrameLayout(ctx).apply { addView(LayoutInflater.from(ctx).inflate(R.layout.widget_money_preview, this, false)) } },
                    modifier = Modifier.width(300.dp).height(170.dp),
                )
            }
        }
    }

    /** One widget as a launcher shows it: nothing of it goes past its sides. */
    @Composable
    private fun Widget(content: WidgetContent, layout: WidgetViews.Layout, modifier: Modifier) = AndroidView(
        factory = { ctx -> FrameLayout(ctx).apply { addView(WidgetViews.views(ctx, content, layout).apply(ctx, this)) } },
        modifier = modifier,
    )
}

/** With -Pphone and -Ptext, every page as it is on another phone or with other text, whatever its test asks for. */
class AnotherPhone : ExternalResource() {
    override fun before() {
        System.getProperty("screenshots.phone")?.let { RuntimeEnvironment.setQualifiers(it) }
        System.getProperty("screenshots.text")?.let { RuntimeEnvironment.setFontScale(it.toFloat()) }
    }
}

private const val PHONE = "w400dp-h880dp-xhdpi"

/** A phone of 1080 by 2400, as many are. */
private const val YOURS = "w411dp-h914dp-420dpi"
private const val TALL = "w400dp-h1900dp-xhdpi"
private const val TALLEST = "w400dp-h3400dp-xhdpi"
private const val UNFOLDED = "w400dp-h5200dp-xhdpi"

/** Longer than anything on a screen moves by itself. */
private const val COMES_TO_REST_MS = 3_000L
