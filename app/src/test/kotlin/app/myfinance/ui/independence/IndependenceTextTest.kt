package app.myfinance.ui.independence

import app.myfinance.data.IndependenceInputs
import app.myfinance.data.Money
import app.myfinance.insights.IndependenceBasis
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.UsualFlow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What "Live off your savings" says. Amounts are made up. */
class IndependenceTextTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val money = { minor: Long -> Money.format(minor, "RWF") }
    private val months = listOf(YearMonth.of(2026, 9), YearMonth.of(2026, 10), YearMonth.of(2026, 11))

    private fun basis(income: Long = 860_000, spent: Long = 636_423, salary: Long? = 800_000, plan: Int = 15, have: Long = 2_000_000) =
        IndependenceBasis(UsualFlow(months, income, spent, 0, 0, 0), salary, plan, have)

    private fun state(basis: IndependenceBasis, percent: Int? = null, growth: Int? = null) =
        IndependenceStateBuilder.build(IndependenceInputs(basis), percent, growth, today)

    @Test
    fun `years are whole, with words for the ends`() {
        assertEquals("About 28 years", IndependenceText.headline(27.6))
        assertEquals("About a year", IndependenceText.headline(1.2))
        assertEquals("Under a year", IndependenceText.headline(0.4))
        assertEquals("You're there", IndependenceText.headline(0.0))
        assertEquals("About 100 years", IndependenceText.headline(100.0))
        assertEquals("More than 100 years", IndependenceText.headline(100.1))
        assertEquals("More than 100 years", IndependenceText.headline(null))
        assertEquals(listOf("28 years", "1 year", "Under a year", "Now", "100+ years"), listOf(27.6, 1.2, 0.4, 0.0, null).map(IndependenceText::short))
    }

    @Test
    fun `it opens on what you keep now`() {
        val state = state(basis())
        assertEquals(26, state.estimate!!.percent)
        assertTrue(state.atNow)
        assertEquals("If you keep saving 26%", IndependenceText.label(26, state.inputs!!.basis))
        val meaning = IndependenceText.meaning(state.estimate!!, state.atNow, today, money)
        val year = IndependenceText.yearIn(today, state.estimate!!.years!!)
        assertEquals("Around $year your savings could pay the 636,000 RWF a month you live on now, if they grow 5% a year after inflation.", meaning)
        assertNull(IndependenceText.notKeeping(state.inputs!!.basis))
        // The hint is what a share a little larger would do.
        val sooner = -IndependenceText.yearsLater(state(basis(), percent = 31).estimate!!, state.now)!!
        assertTrue(sooner in 1..10)
        assertEquals("Saving 31% instead: $sooner years sooner", IndependenceText.savingMore(state.more, state.now!!))
        assertEquals("What you keep now", IndependenceText.savingMore(null, state.now!!))
        // The list has the usual shares, and yours among them.
        assertEquals(listOf(10, 20, 26, 30, 40, 50), state.shares.map { it.percent })
        assertEquals(listOf(26), state.shares.filter { it.isNow }.map { it.percent })
    }

    @Test
    fun `moving a slider says how it compares`() {
        val now = state(basis())
        val more = state(basis(), percent = 40)
        assertFalse(more.atNow)
        val sooner = IndependenceText.yearsLater(more.estimate!!, more.now)!!
        assertTrue(sooner < 0)
        assertEquals("${-sooner} years sooner than now", IndependenceText.versusNow(more.estimate!!, more.now!!))
        assertEquals("If you saved 40%", IndependenceText.label(40, basis()))
        assertTrue(IndependenceText.meaning(more.estimate!!, more.atNow, today, money).contains("the 516,000 RWF a month you'd live on"))

        val less = state(basis(), percent = 10)
        val later = IndependenceText.yearsLater(less.estimate!!, less.now)!!
        assertTrue(later > 0)
        assertEquals("$later years later than now", IndependenceText.versusNow(less.estimate!!, less.now!!))

        // The growth moves both, so the comparison is about the share alone.
        val flat = state(basis(), growth = 0)
        assertTrue(flat.atNow)
        assertEquals(0, IndependenceText.yearsLater(flat.estimate!!, flat.now))
        assertTrue(flat.estimate!!.years!! > now.estimate!!.years!!)
        assertTrue(IndependenceText.meaning(flat.estimate!!, true, today, money).endsWith("even if they don't grow at all."))
    }

    @Test
    fun `too long to say is said that way`() {
        val state = state(basis(income = 1_000_000, spent = 970_000, salary = null, have = 0), growth = 0)
        assertEquals(3, state.estimate!!.percent)
        assertEquals("More than 100 years", IndependenceText.headline(state.estimate!!.years))
        assertEquals(
            "It would take more than a lifetime to save enough to pay the 970,000 RWF a month you live on now.",
            IndependenceText.meaning(state.estimate!!, state.atNow, today, money),
        )
        val more = state(basis(income = 1_000_000, spent = 970_000, salary = null, have = 0), percent = 40, growth = 0)
        assertEquals("Now it's more than 100 years", IndependenceText.versusNow(more.estimate!!, more.now!!))
    }

    @Test
    fun `with nothing kept it starts from the plan and says why`() {
        val over = basis(income = 1_200_000, spent = 1_350_000, salary = 1_200_000, plan = 20)
        val state = state(over)
        assertEquals(20, state.estimate!!.percent)
        assertNull(state.now)
        assertFalse(state.atNow)
        assertEquals("If you saved 20%, as in your plan", IndependenceText.label(20, over))
        assertEquals("If you saved 30%", IndependenceText.label(30, over))
        assertEquals("In an average month more goes out than comes in, so this starts from your plan's 20%.", IndependenceText.notKeeping(over))
        assertEquals(
            "In an average month almost everything that comes in goes out again, so this starts from 20%, a common goal.",
            IndependenceText.notKeeping(basis(income = 1_000_000, spent = 998_000, salary = null)),
        )
        assertEquals(
            "There isn't a full month of money in and out to go on yet, so this starts from your plan's 10%.",
            IndependenceText.notKeeping(IndependenceBasis(null, 900_000, 10, 0)),
        )
        assertEquals(listOf(10, 20, 30, 40, 50), state.shares.map { it.percent })
    }

    @Test
    fun `when the savings already pay for it, it says so`() {
        val state = state(basis(have = 400_000_000))
        assertEquals("You're there", IndependenceText.headline(state.estimate!!.years))
        assertEquals("Your savings could already pay the 636,000 RWF a month you live on now.", IndependenceText.meaning(state.estimate!!, true, today, money))
    }

    @Test
    fun `payments to make are named, with what the months show of them`() {
        val added = LocalDateTime.of(2026, 12, 1, 9, 0)
        val payments = listOf(PlannedPayment(1, "School fees", 450_000, monthly = true, addedAt = added), PlannedPayment(2, "Loan", 350_000, monthly = true, addedAt = added))
        val inputs = IndependenceInputs(basis(income = 1_500_000, spent = 1_200_000), payments = payments, paymentsSeenMinor = 800_000)
        assertTrue(IndependenceText.payments(inputs, money)!!.startsWith("What goes out includes your payments to make (School fees, Loan, 800,000 RWF a month)"))
        assertTrue(IndependenceText.payments(inputs.copy(paymentsSeenMinor = 350_000), money)!!.contains("these months show only 350,000 RWF of that"))
        assertTrue(IndependenceText.payments(inputs.copy(paymentsSeenMinor = 0), money)!!.contains("don't show in these months yet"))
        assertNull(IndependenceText.payments(inputs.copy(payments = emptyList()), money))
        // Living on less than the payments take can't start until one of them ends.
        assertTrue(IndependenceStateBuilder.build(inputs, 50, 5, today).paymentsInTheWay)
        assertFalse(IndependenceStateBuilder.build(inputs, 20, 5, today).paymentsInTheWay)
    }

    @Test
    fun `small words`() {
        assertEquals("September to November", IndependenceText.months(months))
        assertEquals("November", IndependenceText.months(months.takeLast(1)))
        assertEquals("0.9%", IndependenceText.progress(1_700_000, 190_000_000))
        assertEquals("1%", IndependenceText.progress(1_900_000, 190_000_000))
        assertEquals("12%", IndependenceText.progress(24_000_000, 190_000_000))
        assertEquals("under 0.1%", IndependenceText.progress(10_000, 190_000_000))
        assertEquals("0%", IndependenceText.progress(0, 190_000_000))
        assertEquals(2055, IndependenceText.yearIn(today, 28.3))
        assertEquals(2026, IndependenceText.yearIn(today, 0.0))
    }
}
