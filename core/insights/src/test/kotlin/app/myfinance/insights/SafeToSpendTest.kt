package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** How much is safe to spend a day until payday. Names and amounts are made up. */
class SafeToSpendTest {
    private val today = LocalDate.of(2026, 12, 21)
    private fun salary(on: LocalDate) = FoundSalary(1_200_000, 1_200_000, on, "ACME LTD")

    @Test
    fun `payday comes back on the salary's day, and a late salary moves it to next month`() {
        val period = SafeToSpendCalculator.period(salary(LocalDate.of(2026, 11, 25)), today)
        assertEquals(LocalDate.of(2026, 11, 25), period.start)
        assertEquals(LocalDate.of(2026, 12, 25), period.payday)

        val late = SafeToSpendCalculator.period(salary(LocalDate.of(2026, 11, 25)), LocalDate.of(2026, 12, 25))
        assertEquals(LocalDate.of(2027, 1, 25), late.payday)

        // Paid on the 31st: February's payday is its last day.
        val endOfMonth = SafeToSpendCalculator.period(salary(LocalDate.of(2027, 1, 31)), LocalDate.of(2027, 2, 10))
        assertEquals(LocalDate.of(2027, 2, 28), endOfMonth.payday)
        assertEquals(LocalDate.of(2027, 3, 31), SafeToSpendCalculator.period(salary(LocalDate.of(2027, 1, 31)), LocalDate.of(2027, 3, 1)).payday)

        val noSalary = SafeToSpendCalculator.period(null, today)
        assertEquals(LocalDate.of(2026, 12, 1), noSalary.start)
        assertEquals(LocalDate.of(2027, 1, 1), noSalary.payday)
    }

    @Test
    fun `what must come out before payday is set aside and the rest is shared over the days left`() {
        val tuitionPaid = txn(LocalDate.of(2026, 11, 26), 450_000, template = Template.MOMO_MERCHANT_PAYMENT, counterparty = "GREEN HILLS SCHOOL")
        val loanPaid = txn(LocalDate.of(2026, 10, 27), 350_000, template = Template.MOMO_MERCHANT_PAYMENT, counterparty = "SUNRISE MICROFINANCE")
        val saved = txn(LocalDate.of(2026, 12, 2), 200_000, template = Template.MOMO_CASH_OUT, counterparty = "CORNER AGENT 12", override = Categories.SAVINGS.key)
        val all = TestTxns.categorize(tuitionPaid, loanPaid, saved)
        val added = LocalDate.of(2026, 10, 1).atStartOfDay()
        val payments = listOf(
            PlannedPayment(1, "Tuition", 450_000, monthly = true, addedAt = added),
            PlannedPayment(2, "Bank loan", 350_000, monthly = true, addedAt = added),
            PlannedPayment(3, "Phone repair", 30_000, monthly = false, addedAt = LocalDate.of(2026, 12, 1).atStartOfDay()),
        )
        val planned = PlannedPayments.match(payments, all)
        val loanKey = all.first { it.txn.id == loanPaid.id }.matchKey!!
        fun bill(name: String, key: String, amount: Long, next: LocalDate, cadence: Cadence = Cadence.MONTHLY) =
            RecurringPayment(name, key, Categories.TV_SUBSCRIPTIONS, amount, cadence, next.minusDays(cadence.days.toLong()), next, 4, amount)
        val recurring = listOf(
            bill("Canal Box", "m:CANAL", 15_000, LocalDate.of(2026, 12, 23)),
            bill("Gym", "m:GYM", 20_000, LocalDate.of(2027, 1, 3)),
            bill("Water delivery", "m:WATER", 2_000, LocalDate.of(2026, 12, 22), Cadence.WEEKLY),
            // The loan itself shows up as a regular payment: it is a payment to make already.
            bill("Sunrise Microfinance", loanKey, 350_000, LocalDate.of(2026, 12, 24)),
        )

        val safe = SafeToSpendCalculator.compute(
            availableMinor = 520_000,
            all = all,
            planned = planned,
            recurring = recurring,
            salary = salary(LocalDate.of(2026, 11, 25)),
            monthlySaveMinor = 240_000,
            today = today,
        )
        assertEquals(LocalDate.of(2026, 12, 25), safe.payday)
        assertTrue(safe.paydayFromSalary)
        assertEquals(4, safe.daysLeft)
        // Tuition was paid on 26 November, after payday; the loan wasn't, and the repair is still to pay.
        assertEquals(listOf(SetAside("Bank loan", 350_000), SetAside("Phone repair", 30_000)), safe.payments)
        assertEquals(listOf(SetAside("Canal Box", 15_000), SetAside("Water delivery", 2_000)), safe.bills)
        // 240,000 to save this month, 200,000 saved on 2 December.
        assertEquals(40_000, safe.savingMinor)
        assertEquals(437_000, safe.setAsideMinor)
        assertEquals(83_000, safe.safeMinor)
        // 83,000 over 4 days is 20,750: rounded down to 20,700.
        assertEquals(20_700, safe.perDayMinor)
        assertEquals(0, safe.shortMinor)

        val short = safe.copy(availableMinor = 100_000)
        assertEquals(0, short.perDayMinor)
        assertEquals(337_000, short.shortMinor)
    }

    @Test
    fun `without a salary or a plan the money lasts to the end of the month and nothing is saved`() {
        val safe = SafeToSpendCalculator.compute(90_000, emptyList(), PlannedBook.EMPTY, emptyList(), null, 0, today)
        assertFalse(safe.paydayFromSalary)
        assertEquals(LocalDate.of(2027, 1, 1), safe.payday)
        assertEquals(11, safe.daysLeft)
        assertEquals(0, safe.setAsideMinor)
        assertEquals(8_100, safe.perDayMinor)
    }

    private fun save(vararg txns: Txn, salary: FoundSalary? = salary(LocalDate.of(2026, 12, 18)), nextPayday: LocalDate? = null) =
        SafeToSpendCalculator.compute(500_000, TestTxns.categorize(*txns), PlannedBook.EMPTY, emptyList(), salary, 240_000, today, nextPayday = nextPayday)

    private fun saved(on: LocalDate, amount: Long) =
        txn(on, amount, template = Template.MOMO_CASH_OUT, counterparty = "CORNER AGENT 12", override = Categories.SAVINGS.key)

    @Test
    fun `saving far more than planned before payday isn't asked for again after it`() {
        val before = saved(LocalDate.of(2026, 12, 7), 600_000)
        assertEquals(0, save(before).savingMinor)
        // Exactly the month's saving before payday: this salary has its own to do.
        assertEquals(240_000, save(saved(LocalDate.of(2026, 12, 7), 240_000)).savingMinor)
        // 100,000 ahead, and 50,000 saved since.
        assertEquals(90_000, save(saved(LocalDate.of(2026, 12, 7), 340_000), saved(LocalDate.of(2026, 12, 19), 50_000)).savingMinor)
        // Savings that came back out were not saved.
        val back = txn(LocalDate.of(2026, 12, 14), 500_000, Template.MOMO_RECEIVED, "PAUL NDAYISABA", Direction.CREDIT, override = Categories.SAVINGS.key)
        assertEquals(240_000, save(before, back).savingMinor)
        // Two months ago is too long ago to count.
        assertEquals(240_000, save(saved(LocalDate.of(2026, 10, 20), 900_000)).savingMinor)
    }

    @Test
    fun `the payday you set ends the period that began with your last salary`() {
        val since = saved(LocalDate.of(2026, 12, 19), 50_000)
        val safe = save(since, nextPayday = LocalDate.of(2027, 1, 29))
        assertEquals(LocalDate.of(2027, 1, 29), safe.payday)
        assertEquals(39, safe.daysLeft)
        assertTrue(safe.paydaySetByYou)
        assertTrue(safe.paydayFromSalary)
        assertEquals(190_000, safe.savingMinor)
        // Without a salary it is still your payday, and a day that has passed is no longer the next one.
        assertEquals(LocalDate.of(2027, 1, 5), save(salary = null, nextPayday = LocalDate.of(2027, 1, 5)).payday)
        val passed = save(since, nextPayday = today)
        assertEquals(LocalDate.of(2027, 1, 18), passed.payday)
        assertFalse(passed.paydaySetByYou)
    }

    @Test
    fun `the plan saves the share you chose, rounded the way the plan rounds it`() {
        assertEquals(240_000, SalaryPlanner.saving(1_200_000, 20))
        assertEquals(173_000, SalaryPlanner.saving(865_000, 20))
        assertEquals(0, SalaryPlanner.saving(1_200_000, 0))
    }

    private val paidOn = LocalDate.of(2026, 12, 18)
    private val tuition = PlannedPayment(1, "Tuition", 450_000, monthly = true, addedAt = LocalDate.of(2026, 10, 1).atStartOfDay())
    private val loan = PlannedPayment(2, "Bank loan", 350_000, monthly = true, addedAt = LocalDate.of(2026, 10, 1).atStartOfDay())

    /** Paid with the Binance card, in RWF at the rate of its time, and linked to [payment]. */
    private fun byCard(on: LocalDate, rwf: Long, payment: PlannedPayment) =
        txn(on, rwf, Template.BINANCE_CARD_PAYMENT, "portal.lakeside.edu", wallet = Wallet.BINANCE, planned = payment.id)

    private fun safe(payments: List<PlannedPayment>, vararg txns: Txn, onBinance: Long = 0, plan: Long = 0): SafeToSpend {
        val all = TestTxns.categorize(*txns)
        return SafeToSpendCalculator.compute(
            700_000, all, PlannedPayments.match(payments, all), emptyList(), salary(paidOn), plan, today, onBinanceMinor = onBinance,
        )
    }

    @Test
    fun `a payment last paid from Binance comes out of what is there before MoMo and I&M keep anything for it`() {
        val card = byCard(LocalDate.of(2026, 12, 3), 421_000, tuition)
        val covered = safe(listOf(tuition, loan), card, onBinance = 620_000)
        assertEquals(listOf(SetAside("Bank loan", 350_000)), covered.payments)
        assertEquals(listOf(SetAside("Tuition", 450_000, about = LocalDate.of(2027, 1, 3))), covered.fromBinance)
        assertEquals(350_000, covered.safeMinor)

        // Not enough there: the rest has to come from MoMo and I&M.
        val part = safe(listOf(tuition), card, onBinance = 400_000)
        assertEquals(50_000, part.payments.single().amountMinor)
        assertEquals(400_000, part.fromBinance.single().amountMinor)

        // Last paid from MoMo: what is on Binance has nothing to do with it.
        val momo = txn(LocalDate.of(2026, 12, 3), 450_000, counterparty = "GREEN HILLS SCHOOL")
        val fromMomo = safe(listOf(tuition), momo, onBinance = 620_000)
        assertEquals(450_000, fromMomo.payments.single().amountMinor)
        assertTrue(fromMomo.fromBinance.isEmpty())
    }

    @Test
    fun `two payments from Binance share what is there`() {
        val both = safe(
            listOf(tuition, loan),
            byCard(LocalDate.of(2026, 12, 3), 421_000, tuition), byCard(LocalDate.of(2026, 12, 4), 350_000, loan),
            onBinance = 600_000,
        )
        assertEquals(listOf(450_000L, 150_000L), both.fromBinance.map { it.amountMinor })
        assertEquals(listOf("Bank loan" to 200_000L), both.payments.map { it.name to it.amountMinor })
    }

    @Test
    fun `paid since payday from Binance, nothing is kept for the last tenth`() {
        val paid = safe(listOf(tuition), byCard(LocalDate.of(2026, 12, 19), 421_000, tuition), onBinance = 200_000)
        assertTrue(paid.payments.isEmpty())
        assertTrue(paid.fromBinance.isEmpty())
    }

    @Test
    fun `a monthly payment is due again a month after the last one, which can be after the next payday`() {
        val before = txn(LocalDate.of(2026, 12, 3), 450_000, counterparty = "GREEN HILLS SCHOOL")
        assertEquals(LocalDate.of(2027, 1, 3), safe(listOf(tuition), before).payments.single().about)
        // Paid the day before payday, on 17 December: due again on 17 January, a day before the next one.
        val dayBefore = txn(LocalDate.of(2026, 12, 17), 450_000, counterparty = "GREEN HILLS SCHOOL")
        assertEquals(LocalDate.of(2027, 1, 17), safe(listOf(tuition), dayBefore).payments.single().about)
        // With the next payday on the 10th, that is after it: the next salary pays it.
        val all = TestTxns.categorize(dayBefore)
        val early = SafeToSpendCalculator.compute(
            700_000, all, PlannedPayments.match(listOf(tuition), all), emptyList(), salary(paidOn), 0, today, nextPayday = LocalDate.of(2027, 1, 10),
        )
        assertTrue(early.payments.isEmpty())
        // Overdue ones have no day to look forward to, and one never paid has none either.
        val late = txn(LocalDate.of(2026, 11, 5), 450_000, counterparty = "GREEN HILLS SCHOOL")
        assertEquals(SetAside("Tuition", 450_000), safe(listOf(tuition), late).payments.single())
        assertEquals(SetAside("Tuition", 450_000), safe(listOf(tuition)).payments.single())
    }

    @Test
    fun `money spent from Binance is taken off what was saved, and never asks for more than the plan`() {
        val bought = saved(LocalDate.of(2026, 12, 19), 300_000)
        val card = txn(LocalDate.of(2026, 12, 20), 100_000, Template.BINANCE_CARD_PAYMENT, "BOOKLY", wallet = Wallet.BINANCE)
        assertEquals(40_000, safe(emptyList(), bought, card, plan = 240_000).savingMinor)
        assertEquals(240_000, safe(emptyList(), card, plan = 240_000).savingMinor)
        // The tuition Binance will pay comes out of the savings too, so those have to be made up for.
        val tuitionBefore = byCard(LocalDate.of(2026, 12, 3), 421_000, tuition)
        assertEquals(240_000, safe(listOf(tuition), bought, tuitionBefore, onBinance = 620_000, plan = 240_000).savingMinor)
    }
}
