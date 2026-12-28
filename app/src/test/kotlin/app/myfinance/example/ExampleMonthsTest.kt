package app.myfinance.example

import app.myfinance.data.Ledger
import app.myfinance.data.WalletSummary
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.insights.CategoryType
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.category.CategoryStateBuilder
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.FirstSteps
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.HomeUiState
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.insights.InsightsStateBuilder
import app.myfinance.ui.payee.PayeeStateBuilder
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The made-up half year someone new sees: whenever the app is first opened, it has to hold together as a real one would. */
class ExampleMonthsTest {
    private val zone = ZoneId.of("Africa/Kigali")
    private val momo = SampleData.wallets.first { it.type == Wallet.MOMO }
    private val bank = SampleData.wallets.first { it.type == Wallet.IM_BANK }

    /** Early, at noon and late on each day of a year. */
    private val times: List<ZonedDateTime> = (0L..364L).flatMap { day ->
        listOf(LocalTime.of(5, 30), LocalTime.of(12, 5), LocalTime.of(22, 45)).map { LocalDate.of(2026, 12, 28).plusDays(day).atTime(it).atZone(zone) }
    }

    private val evening = LocalDate.of(2026, 12, 28).atTime(21, 0).atZone(zone)

    private fun nothingOn(vararg accounts: app.myfinance.data.db.WalletEntity) = accounts.map { WalletSummary(it, null, null, null, null, null) }

    private fun home(ledger: Ledger, at: ZonedDateTime, budgets: List<Budget> = emptyList(), plan: PlanSettings = PlanSettings()): HomeUiState =
        HomeStateBuilder.build(nothingOn(momo, bank), ledger, budgets, 0, at.toLocalDate(), zone = zone, bank = BankLink.NONE, plan = plan)

    @Test
    fun `its payments add up, end now, and can't be taken for saved ones`() {
        for (now in times) {
            val rows = ExampleMonths.ledger(momo, now).rows
            val oldestFirst = rows.map { it.entity }.asReversed()
            assertTrue("$now: nothing after it", oldestFirst.all { it.occurredAt <= now.toInstant().toEpochMilli() })
            assertEquals("$now: in order", oldestFirst.sortedBy { it.occurredAt }, oldestFirst)
            oldestFirst.zipWithNext { before, after ->
                val moved = if (after.direction == Direction.CREDIT) after.amountMinor else -(after.amountMinor + after.feeMinor)
                assertEquals("$now: ${after.counterparty}", before.balanceAfterMinor!! + moved, after.balanceAfterMinor)
            }
            assertTrue("$now: never close to nothing", oldestFirst.all { it.balanceAfterMinor!! > 20_000 })
            assertEquals("$now: ids", rows.size, rows.mapTo(HashSet()) { it.id }.size)
            assertTrue("$now: no id a saved one has", rows.all { Example.has(it.id) })
            assertEquals("$now: six months", YearMonth.from(now).minusMonths(5), YearMonth.from(rows.last().categorized.txn.date))
            assertTrue("$now: something lately", rows.first().categorized.txn.date >= now.toLocalDate().minusDays(2))
        }
    }

    @Test
    fun `a day is the same whenever it is looked at`() {
        fun payments(at: ZonedDateTime) = ExampleMonths.ledger(momo, at).rows.map { it.entity }.associateBy { it.occurredAt }
        val now = payments(evening)
        val later = payments(evening.plusDays(3))
        assertTrue(later.size > now.size)
        for ((at, one) in now) assertEquals(one, later[at])
    }

    @Test
    fun `everything in it is filed without a question`() {
        val rows = ExampleMonths.ledger(momo, evening).rows
        assertEquals(emptyList<String>(), rows.filter { it.unsorted || it.categorized.source != CategorySource.AUTO }.map { it.entity.counterparty })
        val filed = rows.groupBy { it.entity.counterparty!! }.mapValues { (_, same) -> same.map { it.categorized.category }.distinct().single() }
        assertEquals(
            mapOf(
                "Employer" to Categories.SALARY, "Landlord" to Categories.HOME_RENT, "Mama" to Categories.SENT_PEOPLE,
                "Moto" to Categories.TRANSPORT, "Lunch Cafe" to Categories.EATING_OUT, "Friday Grill" to Categories.EATING_OUT,
                "Corner Market" to Categories.GROCERIES, "Saturday Market" to Categories.GROCERIES, "Pharmacy" to Categories.HEALTH,
            ),
            filed.filterKeys { it in setOf("Employer", "Landlord", "Mama", "Moto", "Lunch Cafe", "Friday Grill", "Corner Market", "Saturday Market", "Pharmacy") },
        )
        assertTrue("money in is the salary alone", filed.filterValues { it.type == CategoryType.INCOME }.keys == setOf("Employer"))
    }

    @Test
    fun `every page has something to show, and nothing alarming`() {
        var overToday = 0
        for (now in times) {
            val today = now.toLocalDate()
            val ledger = ExampleMonths.ledger(momo, now)
            val home = home(ledger, now)
            val left = home.left
            assertNotNull("$now: what is left today", left)
            assertEquals("$now: enough until payday", 0L, left!!.shortMinor)
            assertEquals("$now: payday is the salary's", 25, left.safe!!.payday.dayOfMonth)
            if (left.leftMinor < 0) overToday++
            assertTrue("$now: a total", home.totalMinor!! > 0)
            assertEquals("$now: what comes last", 5, home.recent.size)
            assertTrue("$now: rent is still to come", home.upcoming.isNotEmpty())
            assertNull("$now: nobody owes anybody", home.people)

            val budgets = BudgetsStateBuilder.build(ledger, emptyList(), true, today, summaries = nothingOn(momo))
            assertTrue("$now: within the month's budget", budgets.overall!!.leftMinor > 0)
            assertEquals("$now: one figure for today", left.leftMinor, budgets.left!!.leftMinor)

            val insights = InsightsStateBuilder.build(ledger, emptyList(), YearMonth.from(today), "RWF", today)
            assertEquals("$now", 6, insights.months.size)
        }
        assertTrue("over today's share on $overToday of ${times.size} times", overToday * 5 < times.size)
    }

    @Test
    fun `Home has it on MoMo alone, and what you have set beside it`() {
        val payday = LocalDate.of(2027, 1, 15)
        val home = home(
            ExampleMonths.ledger(momo, evening), evening,
            budgets = listOf(Budget(null, 250_000), Budget(Categories.TRANSPORT.key, 10_000)),
            plan = PlanSettings(salaryMinor = 100_000, savePercent = 50, nextPayday = payday, paydaySetOn = evening.toLocalDate()),
        )
        assertTrue(home.example)
        assertEquals(FirstSteps(payday, 250_000), home.firstSteps)
        val onMomo = home.accounts.single { it.card.type == Wallet.MOMO }.card
        assertEquals("Example", onMomo.note)
        assertEquals("all there is", home.totalMinor, onMomo.amountMinor)
        assertNull("the bank isn't part of it", home.accounts.single { it.card.type == Wallet.IM_BANK }.card.amountMinor)
        // An example goes by its own budget and its own salary.
        assertEquals(400_000L, home.left!!.budget!!.limitMinor)
        assertEquals(LocalDate.of(2027, 1, 25), home.left!!.safe!!.payday)
    }

    @Test
    fun `without anything set there is nothing beside it`() {
        assertEquals(FirstSteps(null, null), home(ExampleMonths.ledger(momo, evening), evening).firstSteps)
        val passed = PlanSettings(nextPayday = evening.toLocalDate(), paydaySetOn = evening.toLocalDate().minusDays(20))
        assertEquals("a payday that has come says nothing any more", FirstSteps(null, null), home(ExampleMonths.ledger(momo, evening), evening, plan = passed).firstSteps)
        assertNull("yours is no example", home(SampleData.ledger, evening).firstSteps)
    }

    @Test
    fun `nothing in it can be filed, paid or budgeted`() {
        val ledger = ExampleMonths.ledger(momo, evening)
        val today = evening.toLocalDate()
        for (payee in ledger.byPayee.keys) {
            val page = PayeeStateBuilder.build(ledger, payee, today)
            assertTrue(page.name, page.example && page.entries.isNotEmpty())
            assertEquals(page.name, listOf(null, null, null, null), listOf(page.filedBy, page.asks, page.payAgain, page.loan))
        }
        val own = listOf(Budget(Categories.GROCERIES.key, 5_000))
        val groceries = CategoryStateBuilder.build(ledger, own, Categories.GROCERIES.key, YearMonth.from(today), "RWF", today)
        assertTrue(groceries.example)
        assertEquals("the example's own budget", 90_000L, groceries.budget!!.limitMinor)
    }
}
