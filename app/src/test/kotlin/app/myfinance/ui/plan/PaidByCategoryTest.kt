package app.myfinance.ui.plan

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.myfinance.insights.Categories
import app.myfinance.insights.LinkedBy
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.PlannedPayments
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.detail.TransactionContent
import app.myfinance.ui.detail.TransactionDetail
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeActions
import app.myfinance.ui.home.HomeContent
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A payment to make can be paid by all that is filed under one category: the plan and Home ask whether that is so where
 * the payment's name points to one, and its editor lets you choose. Made-up data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi", application = Application::class)
class PaidByCategoryTest {
    @get:Rule
    val compose = createComposeRule()

    private val data = SampleData
    private val education = Categories.EDUCATION.key
    private val question = "Is Tuition what you file under Education?"

    private fun planOf(ledger: app.myfinance.data.Ledger) = PlanStateBuilder.build(PlanBasis.from(ledger, data.today), "865000", 20, true)

    @Test
    fun `the plan asks, says what is filed there, and takes a yes or a no`() {
        val answers = ArrayList<Pair<CategoryAsk, Boolean>>()
        compose.setContent { MyFinanceTheme { PlanContent(planOf(data.feesByCardLedger(cardWas = education)), onCategoryAsk = { ask, yes -> answers += ask to yes }) } }
        compose.onNodeWithText(question).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("7 payments are filed there since July, 441,000\u00A0RWF in all.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Yes, it is").performScrollTo().performClick()
        compose.onNodeWithText("No").performScrollTo().performClick()
        assertEquals(listOf(true, false), answers.map { it.second })
        assertEquals(listOf(education, PlannedPayments.NO_CATEGORY), answers.map { (ask, yes) -> ask.answer(yes) })
        assertEquals("Tuition", answers.first().first.payment)
    }

    @Test
    fun `after the answer the plan says what pays it, and asks no more`() {
        compose.setContent { MyFinanceTheme { PlanContent(planOf(data.feesByCardLedger(cardWas = education, tuitionIs = education))) } }
        compose.onNodeWithText(question).assertDoesNotExist()
        // December's two parts are not all of it yet.
        compose.onNodeWithText(underTuition).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("15,000\u00A0RWF to go").assertIsDisplayed()
    }

    private val underTuition = "Every\u00A0month\u00A0· Education\u00A0payments\u00A0· part\u00A0paid\u00A0on\u00A015\u00A0Dec"

    @Test
    fun `beside the words where there is room, what is still to pay`() {
        compose.setContent { MyFinanceTheme { PlanContent(planOf(data.feesByCardLedger(cardWas = education, tuitionIs = education))) } }
        compose.onNodeWithText(underTuition).performScrollTo()
        // The row is one thing to a screen reader, so its two texts are found apart from it.
        val words = compose.onNodeWithText(underTuition, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val toGo = compose.onNodeWithText("15,000\u00A0RWF to go", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$words $toGo", toGo.left >= words.right && toGo.top < words.bottom)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun `and under them on a narrow phone, where beside it they were squeezed into a few letters a line`() {
        compose.setContent { MyFinanceTheme { PlanContent(planOf(data.feesByCardLedger(cardWas = education, tuitionIs = education))) } }
        compose.onNodeWithText(underTuition).performScrollTo()
        // The row is one thing to a screen reader, so its two texts are found apart from it.
        val words = compose.onNodeWithText(underTuition, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val toGo = compose.onNodeWithText("15,000\u00A0RWF to go", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$words $toGo", toGo.top >= words.bottom)
    }

    @Test
    fun `Home asks it too, one question at a time`() {
        val ledger = data.feesByCardLedger(cardWas = education)
        val answers = ArrayList<Boolean>()
        compose.setContent {
            MyFinanceTheme {
                HomeContent(
                    HomeStateBuilder.build(data.summaries, ledger, data.budgets, 0, data.today, zone = data.offset, bank = BankLink.NONE),
                    momoAlertsOff = false,
                    HomeActions(onCategoryAsk = { _, yes -> answers += yes }),
                )
            }
        }
        compose.onNodeWithText(question).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Yes, it is").performScrollTo().performClick()
        assertEquals(listOf(true), answers)
    }

    private val tuition = PlannedPayment(1, "Tuition", 150_000, monthly = true, addedAt = data.today.atTime(9, 0))

    /**
     * The editor's two pages as its window turns from one to the other, without the window: Robolectric never settles
     * once a text field is in one. [seen] is what would be saved.
     */
    @Composable
    private fun Editor(initial: PlannedPayment?, seen: (PaymentDraft) -> Unit) {
        var draft by remember { mutableStateOf(PaymentDraft.of(initial)) }
        var picking by remember { mutableStateOf(false) }
        SideEffect { seen(draft) }
        if (picking) {
            PaidByChoices(draft.category, likely = PlannedPayments.categoryFor(draft.name)) {
                draft = draft.paidBy(it)
                picking = false
            }
        } else {
            PaymentFields(draft, onChange = { draft = it }, onPickCategory = { picking = true })
        }
    }

    @Test
    fun `the editor shows what pays a payment and lets you choose a category`() {
        var draft = PaymentDraft()
        compose.setContent { MyFinanceTheme { Editor(tuition) { draft = it } } }
        compose.onNodeWithText("Paid by").assertIsDisplayed()
        compose.onNodeWithText("A payment of exactly this amount, or one you link.").assertIsDisplayed()
        // Left as it is, nothing is said about a category, so the question can still come.
        assertNull(draft.categoryKey)

        compose.onNodeWithText("Paid by").performClick()
        compose.onNodeWithText("Only its amount").assertIsDisplayed()
        // Nothing that anything can be filed under is offered.
        for (category in listOf(Categories.CARD_PAYMENTS, Categories.OTHER, Categories.FEES, Categories.BETTING)) compose.onNodeWithText(category.name).assertDoesNotExist()
        compose.onNodeWithText("Education").performScrollTo().performClick()
        compose.onNodeWithText("All that you file under Education, whatever the amount.").assertIsDisplayed()
        assertEquals(education, draft.categoryKey)

        // And back to its amount alone, which is an answer as well.
        compose.onNodeWithText("Paid by").performClick()
        compose.onNodeWithText("Only its amount").performClick()
        compose.onNodeWithText("A payment of exactly this amount, or one you link.").assertIsDisplayed()
        assertEquals(PlannedPayments.NO_CATEGORY, draft.categoryKey)
        assertEquals(PaymentDraft("Tuition", "150000", monthly = true, categoryKey = PlannedPayments.NO_CATEGORY), draft)
    }

    @Test
    fun `what was typed stays while a category is chosen`() {
        var draft = PaymentDraft()
        compose.setContent { MyFinanceTheme { Editor(null) { draft = it } } }
        compose.onNode(hasSetTextAction() and hasText("What it's for")).performTextInput("Rent")
        compose.onNode(hasSetTextAction() and hasText("Amount")).performTextInput("200000")
        compose.onNodeWithText("Paid by").performClick()
        compose.onNodeWithText("Rent & home").performScrollTo().performClick()
        compose.onNodeWithText("All that you file under Rent & home, whatever the amount.").assertIsDisplayed()
        assertEquals(PaymentDraft("Rent", "200000", monthly = false, categoryKey = Categories.HOME_RENT.key), draft)
        assertEquals(Categories.HOME_RENT, draft.category)
    }

    @Test
    fun `the editor opens on the category a payment has`() {
        compose.setContent { MyFinanceTheme { PaymentDialog(tuition.copy(categoryKey = education), onDismiss = {}, onSave = { _, _, _, _ -> }, choosing = true) } }
        compose.onNode(hasText("Education")).performScrollTo().assertIsSelected()
    }

    @Test
    fun `a payment's page says that its category linked it`() {
        val ledger = data.feesByCardLedger(cardWas = education, tuitionIs = education)
        val row = ledger.rows.first { it.id == data.feesInParts.first().id }
        compose.setContent {
            MyFinanceTheme {
                TransactionContent(
                    TransactionDetail(row.entity, row.wallet, row, planned = row.planned, plannedBy = ledger.planned.linkedBy(row.id), plannedOptions = ledger.planned.payments),
                    today = data.today,
                )
            }
        }
        assertEquals(LinkedBy.CATEGORY, ledger.planned.linkedBy(row.id))
        compose.onNodeWithText("Tuition").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("A payment to make that is paid by what you file under Education, so it was linked. It stays out of your budgets.").assertIsDisplayed()
    }
}
