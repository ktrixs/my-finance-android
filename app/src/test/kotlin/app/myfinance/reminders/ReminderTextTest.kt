package app.myfinance.reminders

import app.myfinance.insights.Cadence
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.RecurringPayment
import app.myfinance.insights.StillUnpaid
import app.myfinance.insights.Txn
import app.myfinance.insights.Unpaid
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

    private val loan = PlannedPayment(2, "Bank loan", 350_000, monthly = true, addedAt = LocalDate.of(2026, 10, 1).atStartOfDay())
    private val tuition = loan.copy(id = 1, name = "Tuition", amountMinor = 450_000)
    private val payday = LocalDate.of(2026, 12, 25)
    private val late = StillUnpaid(listOf(Unpaid(loan, 350_000, LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 5))), payday, true, 17)

    @Test
    fun `a payment to make is told once when it is late and once when payday is close`() {
        val first = ReminderText.unpaid(late, emptySet())!!
        assertEquals("Bank loan isn't paid yet", first.title)
        assertEquals("350,000 RWF is still to pay. You last paid it on 5\u00A0Nov.", first.text)
        assertEquals("A payment isn't made yet", first.publicTitle)
        assertEquals(Opens.PLAN, first.opens)
        assertEquals(listOf(first.key), first.tells)

        val sent = first.tells.toSet()
        assertNull(ReminderText.unpaid(late.copy(daysLeft = 16), sent))
        val close = ReminderText.unpaid(late.copy(daysLeft = 5), sent)!!
        assertEquals("350,000 RWF is still to pay. Payday is in 5 days, on 25\u00A0Dec. You last paid it on 5\u00A0Nov.", close.text)
        assertNull(ReminderText.unpaid(late.copy(daysLeft = 1), sent + close.tells))
        // Next month is another matter.
        assertNotNull(ReminderText.unpaid(late.copy(payday = payday.plusMonths(1)), sent + close.tells))
        assertNull(ReminderText.unpaid(null, emptySet()))
    }

    @Test
    fun `several unpaid payments come in one reminder, and one that joins them later comes alone`() {
        val both = StillUnpaid(listOf(Unpaid(tuition, 450_000), Unpaid(loan, 150_000, LocalDate.of(2026, 12, 10))), payday, true, 1)
        val note = ReminderText.unpaid(both, emptySet())!!
        assertEquals("Tuition and Bank loan aren't paid yet", note.title)
        assertEquals("Still to pay: Tuition 450,000 RWF and Bank loan 150,000 RWF. Payday is tomorrow, on 25\u00A0Dec.", note.text)
        assertEquals("Payments aren't made yet", note.publicTitle)
        assertEquals(2, note.tells.size)

        val alone = ReminderText.unpaid(both, setOf(note.tells.first()))!!
        assertEquals("Bank loan isn't paid yet", alone.title)
        assertEquals(listOf(note.tells.last()), alone.tells)
    }

    @Test
    fun `without a salary the reminder goes by the end of the month`() {
        val one = StillUnpaid(listOf(Unpaid(tuition, 450_000)), LocalDate.of(2027, 1, 1), false, 3)
        assertEquals("450,000 RWF is still to pay. December is over in 3 days.", ReminderText.unpaid(one, emptySet())!!.text)
        assertEquals("450,000 RWF is still to pay. December ends today.", ReminderText.unpaid(one.copy(daysLeft = 1), emptySet())!!.text)
    }
}
