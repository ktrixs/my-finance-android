package app.myfinance.insights

import app.myfinance.insights.TestTxns.categorize
import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Payments to make (school fees, a loan) and the transactions that pay them. Names and amounts are made up. */
class PlannedPaymentsTest {
    private val december = YearMonth.of(2026, 12)
    private val january = YearMonth.of(2027, 1)
    private val addedAt = LocalDateTime.of(2026, 12, 21, 15, 0)
    private val fees = PlannedPayment(1, "School fees", 450_000, monthly = false, addedAt = addedAt)
    private val loan = PlannedPayment(2, "Loan", 350_000, monthly = true, addedAt = addedAt)

    @Test
    fun `a one-off is paid by the first payment of its amount after you add it`() {
        val before = txn(LocalDate.of(2026, 12, 3), 450_000, counterparty = "SAMPLE SHOP")
        val paid = txn(LocalDate.of(2027, 1, 5), 450_000, counterparty = "LAKESIDE STARS SCHOOL")
        val again = txn(LocalDate.of(2027, 1, 9), 450_000, counterparty = "LAKESIDE STARS SCHOOL")
        val book = PlannedPayments.match(listOf(fees), categorize(before, paid, again))

        assertEquals(mapOf(paid.id to fees.id), book.links)
        assertEquals(fees, book.paymentFor(paid.id))
        assertFalse(book.linkedByYou(paid.id))
        // Set aside in December, paid in January, and gone from February's plan.
        val dec = book.forMonth(december).single()
        assertEquals(450_000, dec.dueMinor)
        assertFalse(dec.paid)
        val jan = book.forMonth(january).single()
        assertTrue(jan.paid)
        assertEquals(LocalDate.of(2027, 1, 5), jan.lastPaid)
        assertEquals(listOf(paid.id), jan.txIds)
        assertTrue(book.forMonth(YearMonth.of(2027, 2)).isEmpty())
        // Nothing before the month you added it.
        assertTrue(book.forMonth(YearMonth.of(2026, 11)).isEmpty())
    }

    @Test
    fun `a payment that came back paid nothing, so the next one pays it`() {
        val sent = txn(LocalDate.of(2026, 12, 23), 450_000, Template.MOMO_REQUEST_TO_PAY, "LAKESIDE STARS SCHOOL")
        val back = txn(
            LocalDate.of(2026, 12, 24), 450_000, Template.MOMO_RECEIVED_WITH_SENDER_INFO, "LAKESIDE STARS SCHOOL", Direction.CREDIT, TxKind.REFUND,
        )
        val again = txn(LocalDate.of(2027, 1, 5), 450_000, Template.MOMO_REQUEST_TO_PAY, "LAKESIDE STARS SCHOOL")
        val waiting = PlannedPayments.match(listOf(fees), categorize(sent, back))
        assertTrue(waiting.links.isEmpty())
        assertEquals(450_000, waiting.forMonth(december).single().dueMinor)
        assertEquals(mapOf(again.id to fees.id), PlannedPayments.match(listOf(fees), categorize(sent, back, again)).links)
        // Said by hand to be the payment, it still paid nothing once it came back.
        val said = PlannedPayments.match(listOf(fees), categorize(sent.copy(plannedChoice = fees.id), back))
        assertFalse(said.forMonth(december).single().paid)
    }

    @Test
    fun `money moving between your own accounts is never a payment to make`() {
        val own = txn(LocalDate.of(2026, 12, 22), 450_000, template = Template.IMBANK_EMAIL_ALERT, kind = TxKind.INTERNAL_TRANSFER)
        val saved = txn(LocalDate.of(2026, 12, 23), 450_000, override = "savings")
        val paid = txn(LocalDate.of(2026, 12, 24), 450_000, counterparty = "LAKESIDE STARS SCHOOL")
        val book = PlannedPayments.match(listOf(fees), categorize(own, saved, paid))
        assertEquals(mapOf(paid.id to fees.id), book.links)
    }

    @Test
    fun `a monthly payment takes the first payment of its amount in each month, from the month you add it`() {
        // Paid on the 5th, before it was added on the 21st: still this month's payment.
        val dec = txn(LocalDate.of(2026, 12, 5), 350_000, counterparty = "SAMPLE LENDER")
        val decAgain = txn(LocalDate.of(2026, 12, 28), 350_000, counterparty = "SAMPLE SHOP")
        val jan = txn(LocalDate.of(2027, 1, 4), 350_000, counterparty = "SAMPLE LENDER")
        val nov = txn(LocalDate.of(2026, 11, 5), 350_000, counterparty = "SAMPLE LENDER")
        val book = PlannedPayments.match(listOf(loan), categorize(nov, dec, decAgain, jan))

        assertEquals(mapOf(dec.id to loan.id, jan.id to loan.id), book.links)
        assertTrue(book.forMonth(december).single().paid)
        assertEquals(350_000, book.forMonth(january).single().paidMinor)
        // February: due again, nothing paid yet.
        val feb = book.forMonth(YearMonth.of(2027, 2)).single()
        assertEquals(350_000, feb.dueMinor)
        assertEquals(0, feb.paidMinor)
        assertNull(feb.lastPaid)
    }

    @Test
    fun `your answers come first`() {
        // You said the first one isn't it, so the next payment of the amount is.
        val notIt = txn(LocalDate.of(2026, 12, 22), 450_000, planned = PlannedPayments.NONE)
        val it = txn(LocalDate.of(2026, 12, 26), 450_000)
        var book = PlannedPayments.match(listOf(fees), categorize(notIt, it))
        assertEquals(mapOf(it.id to fees.id), book.links)

        // Paid in two parts that you linked yourself: nothing is matched by amount, and what's left carries over.
        val part1 = txn(LocalDate.of(2026, 12, 22), 200_000, planned = fees.id)
        val whole = txn(LocalDate.of(2026, 12, 23), 450_000)
        val part2 = txn(LocalDate.of(2027, 1, 6), 250_000, planned = fees.id)
        book = PlannedPayments.match(listOf(fees), categorize(part1, whole, part2))
        assertEquals(mapOf(part1.id to fees.id, part2.id to fees.id), book.links)
        assertTrue(book.linkedByYou(part1.id))
        val dec = book.forMonth(december).single()
        assertEquals(200_000, dec.paidMinor)
        assertEquals(250_000, dec.leftMinor)
        val jan = book.forMonth(january).single()
        assertEquals(250_000, jan.dueMinor)
        assertTrue(jan.paid)

        // A link to a payment that no longer exists is ignored.
        book = PlannedPayments.match(listOf(loan), categorize(txn(LocalDate.of(2026, 12, 22), 450_000, planned = 99)))
        assertTrue(book.links.isEmpty())
    }

    @Test
    fun `two payments of the same amount take different transactions`() {
        val rent = PlannedPayment(3, "Rent for the shop", 350_000, monthly = false, addedAt = addedAt)
        val first = txn(LocalDate.of(2026, 12, 22), 350_000)
        val second = txn(LocalDate.of(2026, 12, 23), 350_000)
        val book = PlannedPayments.match(listOf(loan, rent), categorize(first, second))
        assertEquals(mapOf(first.id to loan.id, second.id to rent.id), book.links)
    }

    @Test
    fun `payments to make come off the salary with the saving, and the rest is shared out`() {
        val usual = mapOf(Categories.HOME_RENT to 150_000L, Categories.GROCERIES to 80_000L, Categories.EATING_OUT to 60_000L)
        val plan = SalaryPlanner.plan(1_500_000, 10, usual, monthsOfHistory = 3, paymentsMinor = 800_000)
        assertEquals(150_000, plan.saveMinor)
        assertEquals(800_000, plan.paymentsMinor)
        assertEquals(550_000, plan.spendMinor)
        assertEquals(PlanFit.FITS, plan.fit)
        assertEquals(0, plan.shortMinor)

        // 865,000 can't cover 800,000 of payments and 20% saved.
        val short = SalaryPlanner.plan(865_000, 20, usual, monthsOfHistory = 3, paymentsMinor = 800_000)
        assertEquals(PlanFit.SHORT, short.fit)
        assertEquals(0, short.spendMinor)
        assertEquals(108_000, short.shortMinor)
        assertTrue(short.lines.isEmpty())

        // Without saving it fits, tightly.
        val tight = SalaryPlanner.plan(865_000, 0, usual, monthsOfHistory = 3, paymentsMinor = 800_000)
        assertEquals(65_000, tight.spendMinor)
        assertEquals(PlanFit.TIGHT, tight.fit)
        assertEquals(0, tight.flexibleMinor)
        assertTrue(tight.plannedMinor <= tight.spendMinor)
    }

    /** Paid from Binance, already in RWF at the rate of that time. */
    private fun onBinance(on: LocalDate, rwf: Long, planned: Long? = null, shop: String = "portal.lakeside.edu") =
        txn(on, rwf, Template.BINANCE_CARD_PAYMENT, shop, wallet = Wallet.BINANCE, planned = planned)

    @Test
    fun `a payment from Binance is about the amount, so it is asked about and never linked by itself`() {
        val monthly = fees.copy(monthly = true)
        val card = onBinance(LocalDate.of(2026, 12, 3), 421_000)
        val all = categorize(card, onBinance(LocalDate.of(2026, 12, 4), 404_000), onBinance(LocalDate.of(2026, 12, 5), 300_000, shop = "BOOKLY"))
        val book = PlannedPayments.match(listOf(monthly, loan), all)
        assertTrue(book.links.isEmpty())
        // The closest one, within a tenth of 450,000. Nothing is within a tenth of the loan.
        assertEquals(mapOf(monthly.id to card.id), PlannedPayments.maybePaid(book, all, december).mapValues { it.value.txn.id })
        assertTrue(PlannedPayments.maybePaid(book, all, january).isEmpty())
    }

    @Test
    fun `an exact amount from Binance is asked about as well`() {
        val all = categorize(onBinance(LocalDate.of(2026, 12, 23), 350_000))
        val book = PlannedPayments.match(listOf(loan), all)
        assertTrue(book.links.isEmpty())
        assertEquals(setOf(loan.id), PlannedPayments.maybePaid(book, all, december).keys)
    }

    @Test
    fun `once you said it was the payment, all of it is paid, though the rate made it a little less`() {
        val all = categorize(onBinance(LocalDate.of(2026, 12, 3), 421_000, planned = fees.id))
        val book = PlannedPayments.match(listOf(fees), all)
        val dec = book.forMonth(december).single()
        assertEquals(421_000, dec.paidMinor)
        assertEquals(0, dec.leftMinor)
        assertTrue(dec.paid)
        assertTrue(PlannedPayments.maybePaid(book, all, december).isEmpty())
        // A one-off paid that way doesn't come back in January for the last 29,000.
        assertTrue(book.forMonth(january).isEmpty())
    }

    @Test
    fun `what is missing stays to pay when it is more than a tenth, or wasn't paid from Binance`() {
        val far = PlannedPayments.match(listOf(fees), categorize(onBinance(LocalDate.of(2026, 12, 23), 400_000, planned = fees.id)))
        assertEquals(50_000, far.forMonth(december).single().leftMinor)
        assertEquals(50_000, far.forMonth(january).single().dueMinor)
        val momo = PlannedPayments.match(listOf(fees), categorize(txn(LocalDate.of(2026, 12, 23), 421_000, planned = fees.id)))
        assertEquals(29_000, momo.forMonth(december).single().leftMinor)
        assertFalse(momo.forMonth(december).single().paid)
    }

    @Test
    fun `a payment you said is none of them, and one already begun, aren't asked about`() {
        val none = categorize(onBinance(LocalDate.of(2026, 12, 23), 440_000, planned = PlannedPayments.NONE))
        assertTrue(PlannedPayments.maybePaid(PlannedPayments.match(listOf(fees), none), none, december).isEmpty())
        val begun = categorize(txn(LocalDate.of(2026, 12, 22), 100_000, planned = fees.id), onBinance(LocalDate.of(2026, 12, 23), 440_000))
        assertTrue(PlannedPayments.maybePaid(PlannedPayments.match(listOf(fees), begun), begun, december).isEmpty())
    }

    private val school = "LAKESIDE STARS SCHOOL"
    private val tuition = PlannedPayment(4, "Tuition", 450_000, monthly = true, addedAt = addedAt, categoryKey = Categories.EDUCATION.key)

    @Test
    fun `a payment that names a category is paid by all that is filed there, whatever it came to and wherever it was paid from`() {
        val earlier = txn(LocalDate.of(2026, 11, 28), 90_000, counterparty = school)
        val first = txn(LocalDate.of(2026, 12, 3), 180_000, counterparty = school)
        val card = onBinance(LocalDate.of(2026, 12, 10), 150_000)
        val food = txn(LocalDate.of(2026, 12, 11), 20_000, counterparty = "KIGALI FRESH MARKET LTD")
        val next = txn(LocalDate.of(2027, 1, 6), 460_000, counterparty = school)
        val book = PlannedPayments.match(listOf(tuition, loan), categorize(earlier, first, card, food, next))

        // From the first day of the month you added it, as with an amount.
        assertEquals(mapOf(first.id to tuition.id, card.id to tuition.id, next.id to tuition.id), book.links)
        assertEquals(LinkedBy.CATEGORY, book.linkedBy(first.id))
        assertFalse(book.linkedByYou(card.id))
        assertNull(book.linkedBy(food.id))
        assertEquals(setOf(Categories.EDUCATION), book.monthlyCategories)
        val dec = book.forMonth(december).first { it.payment == tuition }
        assertEquals(330_000, dec.paidMinor)
        assertEquals(120_000, dec.leftMinor)
        assertEquals(listOf(first.id, card.id), dec.txIds)
        // More than planned is paid, and nothing of it goes on to the next month.
        val jan = book.forMonth(january).first { it.payment == tuition }
        assertEquals(460_000, jan.paidMinor)
        assertTrue(jan.paid)
        assertEquals(450_000, book.forMonth(YearMonth.of(2027, 2)).first { it.payment == tuition }.leftMinor)
    }

    @Test
    fun `what you said yourself and an exact amount come before the category`() {
        val yours = txn(LocalDate.of(2026, 12, 2), 60_000, counterparty = school, planned = loan.id)
        val none = txn(LocalDate.of(2026, 12, 3), 70_000, counterparty = school, planned = PlannedPayments.NONE)
        val exact = txn(LocalDate.of(2026, 12, 4), 450_000, counterparty = "SAMPLE SHOP")
        val byHand = txn(LocalDate.of(2027, 1, 5), 15_000, counterparty = "SAMPLE SHOP", planned = tuition.id)
        val filed = txn(LocalDate.of(2026, 12, 6), 80_000, counterparty = school)
        val book = PlannedPayments.match(listOf(loan, tuition), categorize(yours, none, exact, byHand, filed))

        assertEquals(loan, book.paymentFor(yours.id))
        assertEquals(LinkedBy.YOU, book.linkedBy(yours.id))
        assertNull(book.paymentFor(none.id))
        assertEquals(LinkedBy.AMOUNT, book.linkedBy(exact.id))
        assertEquals(LinkedBy.YOU, book.linkedBy(byHand.id))
        assertEquals(LinkedBy.CATEGORY, book.linkedBy(filed.id))
        assertEquals(450_000L + 80_000, book.forMonth(december).first { it.payment == tuition }.paidMinor)
        assertEquals(15_000, book.forMonth(january).first { it.payment == tuition }.paidMinor)
    }

    @Test
    fun `a one-off that names a category takes what is filed there until it is paid`() {
        val once = tuition.copy(monthly = false)
        val before = txn(LocalDate.of(2026, 12, 20), 100_000, counterparty = school)
        val part = txn(LocalDate.of(2026, 12, 22), 200_000, counterparty = school)
        val rest = txn(LocalDate.of(2027, 1, 5), 250_000, counterparty = school)
        val books = txn(LocalDate.of(2027, 1, 9), 30_000, counterparty = "NEZA BOOKSHOP")
        val book = PlannedPayments.match(listOf(once), categorize(before, part, rest, books))

        assertEquals(mapOf(part.id to once.id, rest.id to once.id), book.links)
        assertEquals(250_000, book.forMonth(december).single().leftMinor)
        val jan = book.forMonth(january).single()
        assertEquals(250_000, jan.dueMinor)
        assertTrue(jan.paid)
        assertTrue(book.forMonth(YearMonth.of(2027, 2)).isEmpty())
    }

    @Test
    fun `what came back of a payment filed there pays nothing`() {
        val gone = txn(LocalDate.of(2026, 12, 3), 200_000, counterparty = school)
        val back = txn(LocalDate.of(2026, 12, 4), 200_000, Template.MOMO_RECEIVED, school, Direction.CREDIT, TxKind.REFUND)
        val kept = txn(LocalDate.of(2026, 12, 8), 120_000, counterparty = school)
        val book = PlannedPayments.match(listOf(tuition), categorize(gone, back, kept))
        assertEquals(mapOf(kept.id to tuition.id), book.links)
        assertEquals(120_000, book.forMonth(december).single().paidMinor)
    }

    @Test
    fun `the name of a payment to make says which category may hold it`() {
        assertEquals(Categories.EDUCATION, PlannedPayments.categoryFor("Tuition"))
        assertEquals(Categories.EDUCATION, PlannedPayments.categoryFor("School fees"))
        assertEquals(Categories.HOME_RENT, PlannedPayments.categoryFor("rent"))
        assertEquals(Categories.INSURANCE, PlannedPayments.categoryFor("Car insurance"))
        // Nothing that anything can be filed under, and nothing that isn't spending.
        listOf("Bank Loan", "Loan", "Savings", "Bank charges", "Cash withdrawal", "Bet", "Aline", "").forEach { assertNull(PlannedPayments.categoryFor(it), it) }
    }

    @Test
    fun `a payment whose name says so is asked about once something is filed there`() {
        val today = LocalDate.of(2026, 12, 29)
        val unnamed = tuition.copy(categoryKey = null)
        val all = categorize(
            txn(LocalDate.of(2026, 5, 30), 500_000, counterparty = school),
            txn(LocalDate.of(2026, 7, 14), 300_000, counterparty = school),
            txn(LocalDate.of(2026, 10, 6), 280_000, counterparty = school),
            onBinance(LocalDate.of(2026, 12, 3), 421_000),
            txn(LocalDate.of(2026, 12, 4), 9_000, counterparty = "KIGALI FRESH MARKET LTD"),
        )
        fun questions(vararg payments: PlannedPayment, among: List<Categorized> = all) =
            PlannedPayments.categoryQuestions(PlannedPayments.match(payments.toList(), among), among, today)
        val asked = questions(loan, unnamed).single()
        assertEquals(unnamed, asked.payment)
        assertEquals(Categories.EDUCATION, asked.category)
        // The last six months and this one: May is too long ago.
        assertEquals(3, asked.count)
        assertEquals(300_000L + 280_000 + 421_000, asked.minor)
        assertEquals(YearMonth.of(2026, 7), asked.since)

        // Not again after an answer, either way, and not while nothing is filed there.
        assertTrue(questions(tuition).isEmpty())
        assertTrue(questions(unnamed.copy(categoryKey = PlannedPayments.NO_CATEGORY)).isEmpty())
        assertTrue(questions(unnamed, among = all.takeLast(1)).isEmpty())
        // One question for one category: a second with such a name isn't asked about while another has it.
        val second = PlannedPayment(5, "School uniforms", 40_000, monthly = true, addedAt = addedAt)
        assertEquals(listOf(unnamed), questions(unnamed, second).map { it.payment })
        assertTrue(questions(tuition, second).isEmpty())
        // A one-off that is paid off is no longer asked about, and no longer in the way of another.
        val paidOff = PlannedPayment(6, "School fees", 421_000, monthly = false, addedAt = LocalDateTime.of(2026, 7, 1, 9, 0), categoryKey = Categories.EDUCATION.key)
        assertEquals(listOf(second), questions(paidOff, second).map { it.payment })
        // What pays it already, by its amount or because you said so, is nothing to ask about.
        val exact = txn(LocalDate.of(2026, 12, 6), 450_000, counterparty = school)
        val yours = txn(LocalDate.of(2027, 1, 7), 20_000, counterparty = school, planned = unnamed.id)
        assertTrue(questions(unnamed, among = categorize(exact, yours)).isEmpty())
        assertEquals(listOf(all[3].txn.id), questions(unnamed, among = all.drop(3) + categorize(exact, yours)).single().txIds)
        // A little filed there is seldom this payment, and a no to that would be a no for good: asked from half its amount.
        val little = categorize(txn(LocalDate.of(2026, 9, 2), 60_000, counterparty = school), txn(LocalDate.of(2026, 11, 3), 150_000, counterparty = school))
        assertTrue(questions(unnamed, among = little).isEmpty())
        assertEquals(225_000L, questions(unnamed, among = little + categorize(txn(LocalDate.of(2026, 12, 1), 15_000, counterparty = school))).single().minor)
    }

    @Test
    fun `two payments to make are asked about with a payment each`() {
        val rent = PlannedPayment(3, "Rent for the shop", 440_000, monthly = false, addedAt = addedAt)
        val first = onBinance(LocalDate.of(2026, 12, 22), 446_000)
        val second = onBinance(LocalDate.of(2026, 12, 23), 420_000)
        val all = categorize(first, second)
        val asked = PlannedPayments.maybePaid(PlannedPayments.match(listOf(rent, fees), all), all, december)
        assertEquals(mapOf(fees.id to first.id, rent.id to second.id), asked.mapValues { it.value.txn.id })
    }
}
