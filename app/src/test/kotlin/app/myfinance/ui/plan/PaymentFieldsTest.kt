package app.myfinance.ui.plan

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.myfinance.insights.PlannedPayment
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/**
 * Adding a payment to make. The dialog is its own window, where Robolectric never settles once a text
 * field is in it, so its fields are typed into here on their own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PaymentFieldsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `typing a name, an amount and every month fills the payment`() {
        var last = PaymentDraft()
        compose.setContent {
            MyFinanceTheme {
                var draft by remember { mutableStateOf(PaymentDraft()) }
                PaymentFields(draft, onChange = {
                    draft = it
                    last = it
                })
            }
        }
        compose.onNode(hasSetTextAction() and hasText("What it's for")).performTextInput("School fees")
        // Pasted with a leading zero and a separator: digits only are kept.
        compose.onNode(hasSetTextAction() and hasText("Amount")).performTextInput("0450,000")
        compose.onNode(isToggleable()).performClick()
        assertEquals(PaymentDraft("School fees", "450000", monthly = true), last)
        assertEquals(450_000L, last.amountMinor)
        assertTrue(last.ready)
    }

    @Test
    fun `a payment needs a name and an amount above zero`() {
        assertFalse(PaymentDraft().ready)
        assertFalse(PaymentDraft(" ", "1000").ready)
        assertNull(PaymentDraft("Loan", "0").amountMinor)
        assertFalse(PaymentDraft().withName("Loan").withAmount("000").ready)
        assertEquals("12345678901".take(10), PaymentDraft().withAmount("12345678901").amountText)
        assertEquals(PaymentDraft.MAX_NAME, PaymentDraft().withName("x".repeat(60)).name.length)
        val loan = PlannedPayment(2, "Loan", 350_000, monthly = true, addedAt = LocalDateTime.of(2026, 12, 21, 15, 0))
        assertEquals(PaymentDraft("Loan", "350000", monthly = true), PaymentDraft.of(loan))
    }
}
