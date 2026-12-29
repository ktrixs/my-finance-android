package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Money that moved on the bank account without an alert, by the balances in the alerts around it. */
class UntoldMoneyTest {
    private val third = LocalDate.of(2026, 11, 3)
    private val later = LocalDate.of(2026, 11, 20)
    private val settings = CategorizerSettings(ownerNames = listOf("SAMPLE OWNER"))

    /** An alert that [amount] left at [time] on [day], or came when it is above 0, and that [holds] was on the account then. */
    private fun alert(time: String, amount: Long, holds: Long, day: LocalDate = third, name: String = "ERIC NDOLI") = TestTxns.txn(
        day, kotlin.math.abs(amount), Template.IMBANK_EMAIL_ALERT, name,
        direction = if (amount < 0) Direction.DEBIT else Direction.CREDIT,
        description = if (amount < 0) "MB EKASH TO $name PAY" else "EKASH 31000000001 FROM $name",
        wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL, time = LocalTime.parse(time), balanceAfter = holds,
    )

    private fun find(vararg txns: Txn, today: LocalDate = later) = UntoldMoney.find(TestTxns.categorize(*txns, settings = settings), today)

    private fun amounts(vararg txns: Txn) = find(*txns).map { it.minor }

    @Test
    fun `alerts that lead to each other leave nothing out`() =
        assertEquals(emptyList<Untold>(), find(alert("07:30", -2_000, 240_300), alert("12:00", 50_000, 290_300), alert("19:40", -2_000, 288_300)))

    @Test
    fun `a payment without an alert shows in the next balance`() {
        val found = find(alert("07:30", -2_000, 240_300), alert("19:40", -2_000, 58_260)).single()
        assertEquals(-180_040L, found.minor)
        assertEquals(240_300L to 60_260L, found.fromMinor to found.toMinor)
        assertEquals(third.atTime(7, 30) to third.atTime(19, 40), found.after to found.before)
        assertEquals(YearMonth.of(2026, 11), found.month)
    }

    @Test
    fun `money that came without one does too, and the newest is first`() = assertEquals(
        listOf(-12_040L, 123_900L),
        amounts(alert("08:00", -1_000, 9_000), alert("10:00", -1_000, 131_900), alert("12:00", -3_000, 116_860)),
    )

    @Test
    fun `a charge the bank doesn't name is no payment`() =
        assertEquals(emptyList<Long>(), amounts(alert("08:00", -1_000, 9_000), alert("10:00", -1_000, 7_960), alert("12:00", -1_000, 6_860)))

    @Test
    fun `alerts of one minute can come in any order`() {
        val before = alert("10:00", -1_000, 100_000)
        val first = alert("10:16", -30_000, 70_000)
        val second = alert("10:16", -5_000, 65_000)
        val after = alert("11:00", -1_000, 64_000)
        assertEquals(emptyList<Long>(), amounts(before, first, second, after))
        assertEquals(emptyList<Long>(), amounts(before, second, first, after))
    }

    @Test
    fun `a payment given back in the same minute states the balance after both`() = assertEquals(
        emptyList<Long>(),
        amounts(alert("08:56", -3_000, 1_240_500), alert("10:16", -90_000, 1_240_500), alert("10:16", 90_000, 1_240_500), alert("11:05", -25_000, 1_215_500)),
    )

    @Test
    fun `an alert that is out of order leaves nothing out once the next are in`() = assertEquals(
        emptyList<Long>(),
        // The payment of 13:07 already has the one of 13:10 in its balance.
        amounts(alert("09:00", -1_000, 50_000), alert("13:07", -2_000, 33_500), alert("13:10", -14_500, 33_480), alert("17:00", -500, 32_980)),
    )

    @Test
    fun `your own money moving between I&M and MoMo is told by either of them`() {
        fun arrived(time: String, amount: Long) = TestTxns.txn(
            third, amount, Template.MOMO_RECEIVED, "SAMPLE OWNER", Direction.CREDIT, time = LocalTime.parse(time),
        ).copy(counterpartyBank = Categorizer.IMBANK)
        val sent = TestTxns.txn(third, 200_000, Template.MOMO_BANK_TRANSFER, "SAMPLE OWNER", time = LocalTime.parse("09:17"), fee = 20)
        assertEquals(emptyList<Long>(), amounts(alert("07:00", -1_000, 50_000), arrived("08:00", 2_500), alert("09:00", -1_000, 46_480)))
        assertEquals(listOf(-10_540L), amounts(alert("07:00", -1_000, 50_000), arrived("08:00", 2_500), alert("09:00", -1_000, 35_960)))
        assertEquals("money that went to the bank, and some that left it again", listOf(-96_300L), amounts(alert("08:00", -1_000, 50_000), sent, alert("18:00", -1_000, 152_700)))
        val both = alert("08:01", -2_500, 47_500, name = "SAMPLE OWNER")
        assertEquals("told by both it is still one", emptyList<Long>(), amounts(alert("07:00", -1_000, 50_000), arrived("08:00", 2_500), both, alert("09:00", -1_000, 46_480)))
    }

    @Test
    fun `an alert that is sent once more at midnight was in the balance already`() {
        val evening = arrayOf(alert("09:00", -1_000, 80_600), alert("23:29", -9_000, 600))
        val atMidnight = alert("00:00", 9_000, 600, day = third.plusDays(1))
        val next = alert("08:00", -500, 100, day = third.plusDays(1))
        assertEquals("one payment is missing, not two", listOf(-80_000L), amounts(*evening, atMidnight, next))
        assertEquals(third.atTime(23, 29), find(*evening, atMidnight, next).single().before)
    }

    @Test
    fun `an alert that could only be read in part is no payment that is missing`() {
        val before = alert("07:30", -2_000, 240_300)
        val inPart = alert("12:00", -30_000, 0).copy(balanceAfterMinor = null, description = null, counterparty = null)
        assertEquals("the balances have it", emptyList<Long>(), amounts(before, inPart, alert("19:40", -2_000, 208_300)))
        assertEquals("a copy of one that is there in full", emptyList<Long>(), amounts(before, alert("12:00", -30_000, 210_300), inPart, alert("19:40", -2_000, 208_300)))
        assertEquals("and more than that left", listOf(-5_000L), amounts(before, inPart, alert("19:40", -2_000, 203_300)))
    }

    @Test
    fun `an alert has until the end of the next day to come in`() {
        val txns = arrayOf(alert("07:30", -2_000, 240_300), alert("19:40", -2_000, 58_260))
        assertEquals(emptyList<Untold>(), find(*txns, today = third.plusDays(1)))
        assertEquals(1, find(*txns, today = third.plusDays(2)).size)
    }

    @Test
    fun `what you had counted is no longer left out, and goes when an alert for it comes after all`() {
        val counted = TestTxns.txn(third, 180_040, template = null, description = "Left without an alert", wallet = Wallet.IM_BANK, source = SourceChannel.MANUAL, time = LocalTime.of(19, 40))
        val before = alert("07:30", -2_000, 240_300)
        val after = alert("19:40", -2_000, 58_260)
        assertEquals(emptyList<Long>(), amounts(before, counted, after))
        fun double(vararg txns: Txn) = UntoldMoney.toldAfterAll(TestTxns.categorize(*txns, settings = settings))
        assertEquals(emptySet<Long>(), double(before, counted, after))
        val late = alert("12:10", -180_000, 60_280, name = "HILLTOP HOMES")
        assertEquals(setOf(counted.id), double(before, late, counted, after))
        assertTrue(amounts(before, late, after).isEmpty())
    }

    @Test
    fun `one alert alone, or none, says nothing`() {
        assertEquals(emptyList<Long>(), amounts())
        assertEquals(emptyList<Long>(), amounts(alert("07:30", -2_000, 240_300)))
    }

    private fun assertEquals(why: String, expected: Any, actual: Any) = assertEquals(expected, actual, why)
}
