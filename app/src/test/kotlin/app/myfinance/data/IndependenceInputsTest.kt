package app.myfinance.data

import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.PlannedPaymentEntity
import app.myfinance.data.db.TransactionEntity
import app.myfinance.insights.Analytics
import app.myfinance.insights.Independence
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.home.BankLink
import app.myfinance.ui.home.HomeStateBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** What living off your savings is worked out from. Made-up data. */
class IndependenceInputsTest {
    private val data = SampleData
    private val plan = IndependenceSettings(salaryMinor = 865_000, planPercent = 20)

    private fun inputs(ledger: Ledger = data.binanceLedger, settings: IndependenceSettings = plan) =
        IndependenceInputs.from(ledger, data.summaries, data.binanceState, settings, data.today)

    @Test
    fun `it starts from the total Home shows`() {
        val home = HomeStateBuilder.build(
            data.summaries, data.binanceLedger, emptyList(), 0, data.today, zone = data.offset, bank = BankLink.NONE, binance = data.binanceState,
        )
        assertNotNull(home.totalMinor)
        assertEquals(home.totalMinor, inputs().basis.haveMinor)
    }

    @Test
    fun `what you keep is what Insights says is left over, less what Binance paid for`() {
        val basis = inputs().basis
        val usual = basis.usual!!
        val leftOver = usual.months.map { Analytics.month(data.binanceLedger.categorized, it, "RWF", data.today).netMinor }
        // Each figure is rounded down on its own, so allow a franc or two.
        assertEquals((leftOver.sum() / 3 - usual.binanceSpentMinor).toDouble(), basis.keptMinor!!.toDouble(), 3.0)
        // 9.99 USDT a month for music, at 1,460 RWF.
        assertEquals(14_585L, usual.binanceSpentMinor)
        assertTrue(basis.keptPercent!! in 1..80)
    }

    @Test
    fun `the growth is the one you chose, or 5 percent`() {
        assertEquals(Independence.DEFAULT_GROWTH_PERCENT, inputs().growthPercent)
        assertEquals(0, inputs(settings = plan.copy(growthPercent = 0)).growthPercent)
        assertEquals(inputs().basis.keptPercent, inputs().start!!.percent)
    }

    // Payments to make

    private fun payment(id: Long, month: Int, amount: Long, categoryKey: String?, payee: String) = data.schoolFees.copy(
        id = id,
        amountMinor = amount,
        occurredAt = LocalDateTime.of(2026, month, 6, 9, 0).toInstant(data.offset).toEpochMilli(),
        counterparty = payee,
        description = payee,
        dedupKey = "test:$id",
        externalId = "T$id",
        categoryKey = categoryKey,
    )

    private fun planned(id: Long, name: String, amount: Long, monthly: Boolean, month: Int = 12) = PlannedPaymentEntity(
        id, name, amount, "RWF", monthly,
        createdAt = LocalDateTime.of(2026, month, 1, 8, 0).toInstant(data.offset).toEpochMilli(), utcOffsetSeconds = data.offset.totalSeconds,
    )

    private fun ledger(extra: List<TransactionEntity>, planned: List<PlannedPaymentEntity>) = AnalyticsRepository.build(
        (data.transactions + extra).sortedWith(compareByDescending<TransactionEntity> { it.occurredAt }.thenByDescending { it.id }),
        data.wallets, emptyList<CategoryRuleEntity>(), settings = data.settings, planned = planned,
    )

    @Test
    fun `a bank loan paid every month goes out, also when it is filed under Loans`() {
        val before = inputs(ledger(emptyList(), emptyList())).basis.usual!!
        val loan = (9..11).map { payment(200_000L + it, it, 150_000, "loans", "HILLTOP BANK") }

        // Filed under Loans alone, it counts as money that comes back.
        val asLoan = inputs(ledger(loan, emptyList()))
        assertEquals(before.spentMinor, asLoan.basis.usual!!.spentMinor)

        // As a payment to make it is gone every month, before you added it too.
        val asPayment = inputs(ledger(loan, listOf(planned(1, "Bank loan", 150_000, monthly = true))))
        assertEquals(before.spentMinor + 150_000, asPayment.basis.usual!!.spentMinor)
        assertEquals(listOf("Bank loan"), asPayment.payments.map { it.name })
        assertEquals(150_000, asPayment.paymentsMinor)
        assertEquals(150_000, asPayment.paymentsSeenMinor)
    }

    @Test
    fun `a payment made once is no part of a usual month`() {
        val before = inputs(ledger(emptyList(), emptyList())).basis.usual!!
        val laptop = payment(200_100, 11, 600_000, "shopping", "NOVA COMPUTERS")
        val bought = inputs(ledger(listOf(laptop), emptyList())).basis.usual!!
        assertEquals((before.spentMinor + 200_000).toDouble(), bought.spentMinor.toDouble(), 1.0)

        val once = inputs(ledger(listOf(laptop), listOf(planned(1, "Laptop", 600_000, monthly = false, month = 11))))
        assertEquals(before.spentMinor, once.basis.usual!!.spentMinor)
        assertTrue(once.payments.isEmpty())
        assertEquals(0, once.paymentsSeenMinor)
    }

    @Test
    fun `a payment that hasn't been made yet shows as not seen`() {
        val fees = (10..11).map { payment(200_200L + it, it, 90_000, "education", "LAKESIDE STARS SCHOOL") }
        val both = inputs(
            ledger(fees, listOf(planned(1, "School fees", 90_000, monthly = true), planned(2, "Bank loan", 150_000, monthly = true))),
        )
        assertEquals(240_000, both.paymentsMinor)
        assertEquals(60_000, both.paymentsSeenMinor)
    }

    @Test
    fun `without balances it starts from nothing, and without income there is no answer`() {
        val none = IndependenceInputs.from(
            AnalyticsRepository.build(emptyList(), data.wallets, emptyList()), emptyList(), null, IndependenceSettings(), data.today,
        )
        assertEquals(0, none.basis.haveMinor)
        assertNull(none.basis.usual)
        assertNull(none.start)
        // A salary in the plan is enough to start with.
        val fromPlan = IndependenceInputs.from(AnalyticsRepository.build(emptyList(), data.wallets, emptyList()), emptyList(), null, plan, data.today)
        assertEquals(20, fromPlan.start!!.percent)
    }

    @Test
    fun `the total leaves out accounts without a balance and takes off the overdraft`() {
        val only = data.summaries.filter { it.wallet.type == Wallet.MOMO }
        val momo = only.single().balanceMinor!!
        assertEquals(momo, MoneyTotal.of(only, data.ledger.overdraft, null).totalMinor)
        assertNull(MoneyTotal.of(emptyList(), data.ledger.overdraft, data.binanceState).totalMinor)
        val owing = data.ledger.overdraft.copy(owedMinor = 9_000)
        val withOverdraft = data.summaries.filter { it.wallet.type == Wallet.MOMO || it.wallet.type == Wallet.MOMO_ADVANCE }
        assertEquals(momo - 9_000, MoneyTotal.of(withOverdraft, owing, null).totalMinor)
    }
}
