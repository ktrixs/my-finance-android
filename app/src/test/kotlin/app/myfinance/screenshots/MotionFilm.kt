package app.myfinance.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import app.myfinance.insights.Categories
import app.myfinance.ui.OverTabs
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
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.detail.TransactionContent
import app.myfinance.ui.detail.TransactionDetail
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeContent
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.insights.InsightsActions
import app.myfinance.ui.insights.InsightsContent
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.plan.PlanBasis
import app.myfinance.ui.plan.PlanContent
import app.myfinance.ui.plan.PlanStateBuilder
import app.myfinance.ui.rememberScreens
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assume.assumeTrue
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
 * Films a walk through the app with made-up data, every frame of it, so movement can be looked at without a phone.
 * Runs only with -Pfilm, which writes the frames (60 a second) to app/build/film.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class MotionFilm {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val december = YearMonth.of(2026, 12)
    private val out by lazy { File(System.getProperty("film.dir")!!) }
    private var frames = 0
    private var finger: Offset? = null

    private var home by mutableStateOf(HomeUiState(today = data.today))
    private var month by mutableStateOf(december)
    private var made by mutableStateOf(setOf(Tab.HOME))
    private var hidden by mutableStateOf(false)

    @Test
    fun light() = film("light", dark = false)

    @Test
    fun dark() = film("dark", dark = true)

    private fun film(name: String, dark: Boolean) {
        assumeTrue("only with -Pfilm", System.getProperty("film.dir") != null)
        val dir = File(out, name)
        dir.deleteRecursively()
        dir.mkdirs()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MyFinanceTheme(dark = dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App() }
            }
        }
        with(Camera(dir)) {
            scene("open")
            roll(150)
            home = loadedHome()
            roll(1_900)
            made = Tab.entries.toSet()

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
            tap(text("Your plan"))
            roll(1_200)
            tap(back())
            roll(650)
            tap(tab(Tab.HOME))
            roll(800)
        }
    }

    private fun loadedHome() = HomeStateBuilder.build(
        data.summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset,
        bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null), binance = data.binanceState,
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    )

    @Composable
    private fun App() {
        val screens = rememberScreens()
        val touched = remember { LastTouched() }
        var tab by remember { mutableStateOf(Tab.HOME) }
        val activity = remember { ActivityStateBuilder.build(data.ledger, data.wallets, "", WalletFilter.ALL, FlowFilter.ALL, data.today) }
        val budgets = remember { BudgetsStateBuilder.build(data.ledger, data.budgets, true, data.today).copy(salaryMinor = 865_000, savePercent = 20) }
        CompositionLocalProvider(LocalHideAmounts provides hidden) {
            Shell(
                screens,
                tab,
                onTab = { tab = it },
                made = made,
                touched = touched,
                page = { page ->
                    when (page) {
                        Tab.HOME -> HomeContent(home, momoAlertsOff = false, HomeActions(onToggleHide = { hidden = !hidden }), now = LocalTime.of(18, 30))
                        Tab.ACTIVITY -> ActivityContent(activity, query = "", onOpenTransaction = { screens.open(Routes.transaction(it)) })
                        Tab.INSIGHTS -> InsightsContent(
                            remember(month) { InsightsStateBuilder.build(data.ledger, data.budgets, month, "RWF", data.today) },
                            InsightsActions(onMonth = { month = it }, onOpenCategory = { key, m, currency -> screens.open(Routes.category(key, m, currency)) }),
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
        screen(Routes.PLAN) { onBack ->
            PlanContent(remember { PlanStateBuilder.build(PlanBasis.from(data.ledger, data.today), "865000", 20, true) }, onBack = onBack)
        }
    }

    private fun tab(tab: Tab): DpRect = compose.onAllNodesWithText(tab.label).onLast().getBoundsInRoot()

    private fun text(text: String): DpRect = compose.onAllNodesWithText(text).onLast().getBoundsInRoot()

    private fun back(): DpRect = compose.onNodeWithContentDescription("Back").getBoundsInRoot()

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

        fun swipe(from: Offset, to: Offset, millis: Int) {
            touchDown(from)
            val steps = millis / FRAME
            for (step in 1..steps) {
                finger = lerp(from, to, step.toFloat() / steps)
                compose.onRoot().performTouchInput { moveTo(finger!! * pixels, delayMillis = FRAME.toLong()) }
                roll(FRAME)
            }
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
    }
}
