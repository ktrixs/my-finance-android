package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

class OverdraftTest {
    private val d = LocalDate.of(2026, 12, 10)

    private fun pay(hour: Int, amount: Long, balance: Long) =
        txn(d, amount, Template.MOMO_MERCHANT_PAYMENT, "SAMPLE SHOP", time = LocalTime.of(hour, 0), balanceAfter = balance)

    private fun used(hour: Int, amount: Long, fee: Long, available: Long) = txn(
        d, amount, Template.MOMO_ADVANCE_USED, direction = Direction.DEBIT, kind = TxKind.INTERNAL_TRANSFER, fee = fee,
        wallet = Wallet.MOMO_ADVANCE, time = LocalTime.of(hour, 0, 1), overdraftAvailable = available,
    )

    private fun repaid(hour: Int, amount: Long) = txn(
        d, amount, Template.MOMO_ADVANCE_REPAID, direction = Direction.CREDIT, kind = TxKind.INTERNAL_TRANSFER,
        wallet = Wallet.MOMO_ADVANCE, time = LocalTime.of(hour, 0),
    )

    private fun received(hour: Int, amount: Long, balance: Long) = txn(
        d, amount, Template.MOMO_RECEIVED, "SAMPLE FRIEND", Direction.CREDIT, time = LocalTime.of(hour, 0, 2), balanceAfter = balance,
    )

    @Test
    fun `an overdraft in use shows what is owed and what is left`() {
        val state = OverdraftTracker.state(listOf(pay(8, 2_000, 1_500), pay(9, 5_000, 0), used(9, 3_500, 100, 21_400)))
        assertEquals(3_600L, state.owedMinor)
        assertEquals(25_000L, state.limitMinor)
        assertEquals(21_400L, state.availableMinor)
    }

    @Test
    fun `a MoMo balance above zero means it was all paid back`() {
        val state = OverdraftTracker.state(
            listOf(pay(8, 2_000, 1_500), pay(9, 5_000, 0), used(9, 3_500, 100, 21_400), received(15, 9_600, 6_000)),
        )
        assertEquals(0L, state.owedMinor)
        assertEquals(25_000L, state.availableMinor)
        assertEquals(d.atTime(15, 0, 2), state.clearedAt)
    }

    @Test
    fun `a partial repayment lowers what is owed`() {
        val state = OverdraftTracker.state(
            listOf(pay(8, 2_000, 1_500), pay(9, 5_000, 0), used(9, 3_500, 100, 21_400), repaid(12, 1_000), received(12, 1_000, 0)),
        )
        assertEquals(2_600L, state.owedMinor)
        assertEquals(22_400L, state.availableMinor)
        assertNull(state.clearedAt)
    }

    @Test
    fun `with earlier messages missing, a positive balance still clears it`() {
        val state = OverdraftTracker.state(listOf(used(9, 1_600, 52, 13_090), received(15, 20_000, 4_000)))
        assertEquals(0L, state.owedMinor)
        // What was available, plus what was owed and has now come back.
        assertEquals(14_742L, state.availableMinor)
    }

    @Test
    fun `never used`() {
        assertEquals(OverdraftState.NEVER_USED, OverdraftTracker.state(listOf(pay(8, 2_000, 1_500))))
    }
}
