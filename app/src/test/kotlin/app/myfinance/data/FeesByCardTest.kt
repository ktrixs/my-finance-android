package app.myfinance.data

import app.myfinance.data.db.TransactionEntity
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.insights.LinkedBy
import app.myfinance.insights.PlannedPayments
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.budgets.BudgetsStateBuilder
import app.myfinance.ui.components.ask
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import app.myfinance.ui.home.PlanSettings
import app.myfinance.ui.plan.CategoryAsk
import app.myfinance.ui.plan.PlanBasis
import app.myfinance.ui.plan.PlanStateBuilder
import app.myfinance.ui.sort.SortStateBuilder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * School fees that were paid with MTN's virtual card: the app can't know what a card bought, so it asks once, and a
 * payment to make that names Education is then paid by all of it. The plan counted such fees twice before, once as the
 * payment to make and once as usual spending. Made-up data.
 */
class FeesByCardTest {
    private val data = SampleData
    private val today: LocalDate = data.today
    private val december = YearMonth.from(today)
    private val education = Categories.EDUCATION

    private val asked = data.feesByCardLedger()
    private val told = data.feesByCardLedger(cardWas = education.key)
    private val named = data.feesByCardLedger(cardWas = education.key, tuitionIs = education.key)

    private fun Ledger.onCard() = rows.filter { it.categorized.matchKey == SampleData.CARD_KEY }

    private fun Ledger.usual() = PlanBasis.from(this, today).usual

    private fun Ledger.tuition() = planned.forMonth(december).first { it.payment.name == "Tuition" }

    private fun home(ledger: Ledger) = HomeStateBuilder.build(
        data.summaries, ledger, data.budgets, 0, today, zone = data.offset, bank = BankLink.NONE, binance = data.binanceState,
        plan = PlanSettings(salaryMinor = 865_000, savePercent = 20),
    )

    @Test
    fun `what went on the card is asked about once, and one answer files all of it`() {
        val paid = asked.onCard().filter { it.entity.direction == Direction.DEBIT }
        assertEquals(6, paid.size)
        assertTrue(paid.all { it.categorized.category == Categories.CARD_PAYMENTS && it.categorized.source == CategorySource.UNSORTED })
        // What came back in full is nothing to ask about.
        assertEquals(4, paid.count { it.unsorted })
        val sort = SortStateBuilder.build(asked, today)
        assertEquals(1, sort.payees.count { it.matchKey == SampleData.CARD_KEY })
        // Fees are among the three it offers, whatever the newest of them came to.
        assertTrue(education in asked.ask(paid.first { it.unsorted }, today)!!.likely)

        assertTrue(told.onCard().all { it.categorized.category == education && it.categorized.source == CategorySource.RULE })
        assertTrue(told.onCard().none { it.unsorted })
        assertTrue(SortStateBuilder.build(told, today).payees.none { it.matchKey == SampleData.CARD_KEY })
    }

    @Test
    fun `until you say what Tuition is, the plan counts the fees as usual spending as well`() {
        // September to November: 200,000 and 36,000 stayed on the card, and 20,000 went to a bookshop.
        assertEquals(236_000L / 3, asked.usual()[Categories.CARD_PAYMENTS])
        assertEquals(20_000L / 3, asked.usual()[education])
        assertNull(told.usual()[Categories.CARD_PAYMENTS])
        assertEquals(256_000L / 3, told.usual()[education])
        // Neither part of December's fees is the planned amount, so nothing pays Tuition yet.
        assertEquals(0L, told.tuition().paidMinor)
        assertTrue(told.rows.none { told.paysPlanned(it) && it.categorized.category == education })
    }

    @Test
    fun `the name of the payment points to where its payments are, and that is asked`() {
        val ask = CategoryAsk.of(told, today).single()
        assertEquals("Tuition", ask.payment)
        assertEquals(education, ask.category)
        // Since July: 50,000 that stayed on the card then, 200,000 in October, 28,000 and 8,000 in November, the bookshop's
        // 20,000 and December's two parts. What came back in full isn't a payment.
        assertEquals(7, ask.count)
        assertEquals(50_000L + 200_000 + 28_000 + 8_000 + 20_000 + 90_000 + 45_000, ask.minor)
        assertEquals(YearMonth.of(2026, 7), ask.since)
        assertEquals("7 payments are filed there since July, 441,000\u00A0RWF in all.", ask.found("441,000\u00A0RWF"))
        assertEquals(ask, home(told).categoryAsk)
        assertEquals(listOf(ask), PlanStateBuilder.build(PlanBasis.from(told, today), "865000", 20, true).categoryAsks)

        // Before the card was filed there was less to ask about, and after the answer there is nothing.
        assertEquals(3, CategoryAsk.of(asked, today).single().count)
        assertTrue(CategoryAsk.of(named, today).isEmpty())
        assertNull(home(named).categoryAsk)
        assertTrue(CategoryAsk.of(data.feesByCardLedger(education.key, PlannedPayments.NO_CATEGORY), today).isEmpty())
    }

    @Test
    fun `once Tuition is what you file under Education, all of it pays it and none of it is usual spending`() {
        // December's two parts pay it, though neither is its amount.
        val tuition = named.tuition()
        assertEquals(135_000L, tuition.paidMinor)
        assertEquals(15_000L, tuition.leftMinor)
        assertEquals(data.feesInParts.map { it.id }, tuition.txIds)
        assertTrue(tuition.txIds.all { named.planned.linkedBy(it) == LinkedBy.CATEGORY })

        // What the card paid before the payment was added is the same payment, so the plan sets it aside only once.
        val usual = named.usual()
        assertNull(usual[education])
        assertNull(usual[Categories.CARD_PAYMENTS])
        val earlier = named.onCard().filter { it.entity.direction == Direction.DEBIT }
        assertTrue(earlier.all { it.planned == null })
        // Each of them that cost something, that is: what came back whole paid for nothing.
        assertTrue(earlier.all { (named.plannedFor(it)?.name == "Tuition") == (it.categorized.countsMinor > 0) })
        assertTrue(earlier.any { it.categorized.countsMinor == 0L } && earlier.any { it.categorized.countsMinor > 0 })
        // Everything else is as it was.
        assertEquals(told.usual() - education, usual)
        val plan = PlanStateBuilder.build(PlanBasis.from(named, today), "865000", 20, true).plan!!
        assertTrue(plan.lines.none { it.category == education })
        assertEquals(500_000L, plan.paymentsMinor)
    }

    @Test
    fun `a budget is not offered for what a monthly payment takes all of, and other suggestions leave it out`() {
        val before = BudgetsStateBuilder.build(told, data.budgets, true, today, PlanSettings(salaryMinor = 865_000), data.summaries, data.binanceState)
        val after = BudgetsStateBuilder.build(named, data.budgets, true, today, PlanSettings(salaryMinor = 865_000), data.summaries, data.binanceState)
        assertTrue(before.candidates.any { it.category == education })
        assertFalse(after.candidates.any { it.category == education })
        // December's parts are out of the month's budgets, as any payment to make is.
        assertEquals(before.summary!!.spentMinor - 135_000, after.summary!!.spentMinor)
        // A usual month, for a budget to start from, is without the fees of the months before as well: of September's
        // nothing, October's 200,000 and November's 56,000 the middle one was usual.
        assertEquals(56_000L, BudgetsStateBuilder.usual(told, education.key, december))
        assertEquals(0L, BudgetsStateBuilder.usual(named, education.key, december) ?: 0L)
        assertTrue(after.overallUsualMinor!! < before.overallUsualMinor!!)
    }

    @Test
    fun `your own money moving is no earlier payment of it, whatever the amount`() {
        // 150,000 from MoMo to your own bank account in October: the amount of Tuition to the franc.
        val moved = data.schoolFees.copy(
            id = 450_001, walletId = 1, kind = TxKind.INTERNAL_TRANSFER, amountMinor = 150_000, feeMinor = 20,
            occurredAt = LocalDateTime.of(2026, 10, 9, 12, 0).toInstant(data.offset).toEpochMilli(),
            counterparty = "SAMPLE OWNER", description = null, template = Template.MOMO_BANK_TRANSFER, externalId = "S450001", dedupKey = "sample:450001",
        )
        fun with(extra: TransactionEntity) = AnalyticsRepository.build(
            (data.transactions + data.cameBack + data.feesInParts + extra).sortedByDescending { it.occurredAt },
            data.wallets, data.rules, settings = data.settings, planned = data.tuition(),
        )
        val own = with(moved)
        assertNull(own.plannedFor(own.rows.first { it.id == moved.id }))
        // Paid to someone, the same amount is last term's Tuition, and its fee stays in what the plan counts.
        val paid = moved.copy(kind = TxKind.EXPENSE, counterparty = "LAKESIDE STARS SCHOOL", template = Template.MOMO_P2P_SENT)
        val school = with(paid)
        val row = school.rows.first { it.id == paid.id }
        assertEquals("Tuition", school.plannedFor(row)?.name)
        assertTrue(school.everyday.none { it.txn.id == paid.id })
        val kept = school.usualForPlan.single { it.txn.id == paid.id }
        assertEquals(Categories.FEES, kept.category)
        assertEquals(0L, kept.countsMinor)
        assertEquals(20L, kept.txn.feeMinor)
    }

    @Test
    fun `said of one payment that it is none of them, it counts as spending again`() {
        val none = data.feesInParts.first().copy(plannedPaymentId = PlannedPayments.NONE)
        val ledger = AnalyticsRepository.build(
            (data.transactions + data.cameBack + none + data.feesInParts.last()).sortedByDescending { it.occurredAt },
            data.wallets, data.rules, settings = data.settings, planned = data.tuition(education.key),
        )
        assertEquals(45_000L, ledger.planned.forMonth(december).first { it.payment.name == "Tuition" }.paidMinor)
        val row = ledger.rows.first { it.id == none.id }
        assertNull(ledger.plannedFor(row))
        assertFalse(ledger.paysPlanned(row))
    }
}
