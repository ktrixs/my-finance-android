package app.myfinance.reminders

import app.myfinance.insights.Cadence
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.RecurringPayment
import app.myfinance.insights.Txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReminderTextTest {
    private val today = LocalDate.of(2026, 12, 22)
    private var nextId = 1L

    private fun bill(name: String, amount: Long, next: LocalDate) = RecurringPayment(
        name = name,
        matchKey = name.uppercase(),
        category = Categories.TV_SUBSCRIPTIONS,
        typicalMinor = amount,
        cadence = Cadence.MONTHLY,
        lastDate = next.minusDays(30),
        nextDate = next,
        timesSeen = 3,
        monthlyMinor = amount,
    )

    private fun categorized(category: Category, direction: Direction, kind: TxKind, amount: Long, on: LocalDate) = Categorized(
        Txn(nextId++, Wallet.MOMO, direction, kind, null, SourceChannel.SMS, amount, 0, "RWF", on.atTime(12, 0)),
        category,
        CategorySource.AUTO,
        null,
    )

    private fun spent(category: Category, amount: Long, on: LocalDate) =
        categorized(category, Direction.DEBIT, TxKind.EXPENSE, amount, on)

    private val months = listOf(
        spent(Categories.HOME_RENT, 250_000, LocalDate.of(2026, 10, 5)),
        spent(Categories.EATING_OUT, 150_000, LocalDate.of(2026, 10, 12)),
        spent(Categories.HOME_RENT, 250_000, LocalDate.of(2026, 11, 5)),
        spent(Categories.EATING_OUT, 50_000, LocalDate.of(2026, 11, 12)),
        categorized(Categories.SALARY, Direction.CREDIT, TxKind.INCOME, 865_000, LocalDate.of(2026, 11, 20)),
        categorized(Categories.SAVINGS, Direction.DEBIT, TxKind.INTERNAL_TRANSFER, 100_000, LocalDate.of(2026, 11, 21)),
        // December's own spending stays out of November's review.
        spent(Categories.EATING_OUT, 9_000, LocalDate.of(2026, 12, 1)),
    )

    @Test
    fun `one bill due tomorrow is named with its usual amount`() {
        val note = ReminderText.billsDue(listOf(bill("Canal Plus", 25_000, today.plusDays(1)), bill("Rent", 250_000, today.plusDays(5))), today)!!
        assertEquals("bills|2026-12-23", note.key)
        assertEquals("Canal Plus is due tomorrow", note.title)
        assertEquals("Usually 25,000 RWF, every month.", note.text)
        assertEquals("A bill is due tomorrow", note.publicTitle)
        assertEquals(Opens.HOME, note.opens)
    }

    @Test
    fun `bills due tomorrow come in one reminder, largest first`() {
        val tomorrow = today.plusDays(1)
        val note = ReminderText.billsDue(listOf(bill("Canal Plus", 25_000, tomorrow), bill("Rent", 250_000, tomorrow), bill("Water", 8_000, tomorrow)), today)!!
        assertEquals("3 bills due tomorrow: 283,000 RWF", note.title)
        assertEquals("Rent 250,000 RWF, Canal Plus 25,000 RWF and Water 8,000 RWF.", note.text)
        assertEquals("Bills are due tomorrow", note.publicTitle)
    }

    @Test
    fun `nothing due tomorrow sends nothing`() {
        assertNull(ReminderText.billsDue(listOf(bill("Rent", 250_000, today.plusDays(2)), bill("Water", 8_000, today)), today))
        assertNull(ReminderText.billsDue(emptyList(), today))
    }

    @Test
    fun `the month in review compares with the month before and opens Insights`() {
        val note = ReminderText.monthReview(months, LocalDate.of(2026, 12, 1))!!
        assertEquals("month|2026-11", note.key)
        assertEquals("Your November: 300,000 RWF spent", note.title)
        assertEquals(
            "25% less than October. Most went to Rent & home: 250,000 RWF. Money in: 865,000 RWF. Saved: 100,000 RWF.",
            note.text,
        )
        assertEquals("Your November in review", note.publicTitle)
        assertEquals(Opens.INSIGHTS, note.opens)
    }

    @Test
    fun `the month in review goes out only in the first days of a month, and not for an empty month`() {
        assertNotNull(ReminderText.monthReview(months, LocalDate.of(2026, 12, 3)))
        assertNull(ReminderText.monthReview(months, LocalDate.of(2026, 12, 4)))
        assertNull(ReminderText.monthReview(months, LocalDate.of(2027, 2, 1)))
        assertNull(ReminderText.monthReview(emptyList(), LocalDate.of(2026, 12, 1)))
    }
}
