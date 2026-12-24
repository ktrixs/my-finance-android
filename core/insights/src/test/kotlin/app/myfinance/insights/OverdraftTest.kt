package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * Made-up uses of an overdraft of 25,000 RWF, with charges as MoMo's terms and its real messages have them: 3.25% of
 * each use, stated and rounded down, 0.75% a day on what is used, stated nowhere, and charges paid back first.
 */
class OverdraftTest {
    private val d = LocalDate.of(2026, 12, 10)

    private fun pay(hour: Int, amount: Long, balance: Long, day: LocalDate = d) =
        txn(day, amount, Template.MOMO_MERCHANT_PAYMENT, "SAMPLE SHOP", time = LocalTime.of(hour, 0), balanceAfter = balance)

    private fun used(hour: Int, amount: Long, fee: Long, available: Long, day: LocalDate = d) = txn(
        day, amount, Template.MOMO_ADVANCE_USED, direction = Direction.DEBIT, kind = TxKind.INTERNAL_TRANSFER, fee = fee,
        wallet = Wallet.MOMO_ADVANCE, time = LocalTime.of(hour, 0, 1), overdraftAvailable = available,
    )

    private fun repaid(hour: Int, amount: Long, day: LocalDate = d) = txn(
        day, amount, Template.MOMO_ADVANCE_REPAID, direction = Direction.CREDIT, kind = TxKind.INTERNAL_TRANSFER,
        wallet = Wallet.MOMO_ADVANCE, time = LocalTime.of(hour, 0),
    )

    private fun received(hour: Int, amount: Long, balance: Long, day: LocalDate = d) = txn(
        day, amount, Template.MOMO_RECEIVED, "SAMPLE FRIEND", Direction.CREDIT, time = LocalTime.of(hour, 0, 2), balanceAfter = balance,
    )

    @Test
    fun `the fee is owed, but doesn't come off what is left to use`() {
        val state = OverdraftTracker.state(listOf(pay(8, 2_000, 1_500), pay(9, 5_000, 0), used(9, 3_500, 113, 21_500)))
        assertEquals(3_613L, state.owedMinor)
        assertEquals(113L, state.chargesMinor)
        assertEquals(25_000L, state.limitMinor)
        assertEquals(21_500L, state.availableMinor)
    }

    @Test
    fun `a MoMo balance above zero means it was all paid back`() {
        val state = OverdraftTracker.state(
            listOf(pay(8, 2_000, 1_500), pay(9, 5_000, 0), used(9, 3_500, 113, 21_500), received(15, 9_613, 6_000)),
        )
        assertEquals(0L, state.owedMinor)
        assertEquals(25_000L, state.availableMinor)
        assertEquals(d.atTime(15, 0, 2), state.clearedAt)
    }

    @Test
    fun `a partial repayment pays the fee first, then what was used`() {
        val state = OverdraftTracker.state(
            listOf(pay(8, 2_000, 1_500), pay(9, 5_000, 0), used(9, 3_500, 113, 21_500), repaid(12, 1_000), received(12, 1_000, 0)),
        )
        assertEquals(2_613L, state.owedMinor)
        assertEquals(0L, state.chargesMinor)
        assertEquals(22_387L, state.availableMinor)
        assertNull(state.clearedAt)
    }

    @Test
    fun `interest adds up for each night it stays open`() {
        val open = listOf(pay(8, 2_000, 1_500), used(9, 10_000, 325, 15_000))
        assertEquals(10_325L, OverdraftTracker.state(open, today = d).owedMinor)
        val later = OverdraftTracker.state(open, today = d.plusDays(2))
        assertEquals(10_475L, later.owedMinor)
        assertEquals(475L, later.chargesMinor)
        assertEquals(15_000L, later.availableMinor)
        assertTrue(later.interest.isEmpty(), "it isn't paid yet")
    }

    @Test
    fun `what came back beyond the uses and their fees was interest`() {
        val back = repaid(10, 10_477, d.plusDays(2))
        val state = OverdraftTracker.state(
            listOf(pay(8, 2_000, 1_500), used(9, 10_000, 325, 15_000), back, received(10, 20_000, 9_523, d.plusDays(2))),
        )
        assertEquals(0L, state.owedMinor)
        // Two nights at 0.75% of 10,000 is 150; MoMo's own rounding made it 152.
        assertEquals(mapOf(back.id to 152L), state.interest)
    }

    @Test
    fun `interest is found whichever of the two messages about the money is read first`() {
        val back = repaid(10, 10_477, d.plusDays(2))
        // MoMo writes both in the same second, one with the balance after its part was taken, the other with that part.
        val money = received(10, 20_000, 9_523, d.plusDays(2)).copy(id = back.id - 1_000, at = back.at)
        val state = OverdraftTracker.state(listOf(pay(8, 2_000, 1_500), used(9, 10_000, 325, 15_000), money, back))
        assertEquals(0L, state.owedMinor)
        assertEquals(mapOf(back.id to 152L), state.interest)
    }

    @Test
    fun `interest runs on what is left after a partial repayment`() {
        val part = repaid(12, 5_000, d.plusDays(1))
        val rest = repaid(12, 5_441, d.plusDays(2))
        val txns = listOf(pay(8, 2_000, 1_500), used(9, 10_000, 325, 15_000), part, received(12, 5_000, 0, d.plusDays(1)))
        // The first 400 pay the fee and one night, so 5,400 is still used; the next night costs 40.5.
        val between = OverdraftTracker.state(txns, today = d.plusDays(2))
        assertEquals(5_441L, between.owedMinor)
        assertEquals(19_600L, between.availableMinor)
        val state = OverdraftTracker.state(txns + rest + received(12, 6_000, 559, d.plusDays(2)))
        assertEquals(mapOf(rest.id to 116L), state.interest)
    }

    @Test
    fun `a repayment that doesn't fit the terms isn't called interest`() {
        // A use is missing, so more came back than the messages account for.
        val state = OverdraftTracker.state(
            listOf(pay(8, 2_000, 1_500), used(9, 10_000, 325, 15_000), repaid(10, 15_000, d.plusDays(2)), received(10, 20_000, 5_000, d.plusDays(2))),
        )
        assertEquals(0L, state.owedMinor)
        assertTrue(state.interest.isEmpty())
    }

    @Test
    fun `what is left to use tells what is used when a message is missing`() {
        val state = OverdraftTracker.state(
            listOf(pay(8, 2_000, 1_500), used(9, 5_000, 162, 20_000), used(14, 2_000, 65, 10_000)),
        )
        assertEquals(25_000L, state.limitMinor)
        assertEquals(10_000L, state.availableMinor)
        // 15,000 used, though the messages only show 7,000, and the two fees they state.
        assertEquals(15_227L, state.owedMinor)
    }

    @Test
    fun `a limit MoMo raised is learned from the next use`() {
        val state = OverdraftTracker.state(
            listOf(pay(8, 2_000, 1_500), used(9, 5_000, 162, 20_000), received(12, 9_000, 3_838), used(14, 4_000, 130, 26_000)),
        )
        assertEquals(30_000L, state.limitMinor)
        assertEquals(26_000L, state.availableMinor)
        assertEquals(4_130L, state.owedMinor)
    }

    @Test
    fun `with earlier messages missing, a positive balance still clears it`() {
        val state = OverdraftTracker.state(listOf(used(9, 1_600, 52, 13_090), received(15, 20_000, 4_000)))
        assertEquals(0L, state.owedMinor)
        // What was available, plus what was used and has now come back: the limit is at least that.
        assertEquals(14_690L, state.availableMinor)
    }

    @Test
    fun `never used`() {
        assertEquals(OverdraftState.NEVER_USED, OverdraftTracker.state(listOf(pay(8, 2_000, 1_500))))
    }
}
