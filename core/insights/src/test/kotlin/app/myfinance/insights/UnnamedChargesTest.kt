package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class UnnamedChargesTest {
    private val d = LocalDate.of(2026, 12, 10)

    private fun bank(time: LocalTime, amount: Long, balance: Long?, description: String = "MB EKASH TO ALICE UWASE PDF", direction: Direction = Direction.DEBIT) = txn(
        d, amount, Template.IMBANK_EMAIL_ALERT, "ALICE UWASE", direction, description = description, wallet = Wallet.IM_BANK,
        source = SourceChannel.EMAIL, time = time, balanceAfter = balance,
    )

    private fun charges(vararg txns: Txn) = UnnamedCharges.of(txns.toList(), OverdraftState.NEVER_USED)

    @Test
    fun `an eKash transfer cost what the balance fell beyond its amount`() {
        val before = bank(LocalTime.of(9, 0), 10_000, 100_000, "EKASH 32600000630 FROM ERIC NDOLI", Direction.CREDIT)
        val sent = bank(LocalTime.of(9, 30), 5_000, 94_980)
        val next = bank(LocalTime.of(9, 45), 1_000, 93_960)
        assertEquals(mapOf(sent.id to 20L, next.id to 20L), charges(before, sent, next))
    }

    @Test
    fun `alerts of one minute are read by their balances, whichever was saved first`() {
        val before = bank(LocalTime.of(9, 0), 10_000, 100_000, "EKASH 32600000630 FROM ERIC NDOLI", Direction.CREDIT)
        val second = bank(LocalTime.of(9, 30), 2_000, 92_960)
        val first = bank(LocalTime.of(9, 30), 5_000, 94_980)
        assertEquals(mapOf(second.id to 20L, first.id to 20L), charges(before, second, first))
    }

    @Test
    fun `a gap left by a missing alert is not a charge, nor is one after another kind of payment`() {
        val before = bank(LocalTime.of(9, 0), 10_000, 100_000, "EKASH 32600000630 FROM ERIC NDOLI", Direction.CREDIT)
        val afterMissing = bank(LocalTime.of(9, 30), 5_000, 91_960)
        val cheque = bank(LocalTime.of(10, 0), 1_000, 90_940, "CHEQUE 0012")
        assertEquals(emptyMap<Long, Long>(), charges(before, afterMissing, cheque))
        assertEquals(emptyMap<Long, Long>(), charges(bank(LocalTime.of(9, 0), 5_000, null)))
    }

    @Test
    fun `charges no message names count as fees, by where they come from`() {
        val transfer = bank(LocalTime.of(9, 30), 5_000, 94_980).copy(feeMinor = 20, feeWorkedOut = true)
        val interest = txn(
            d, 10_477, Template.MOMO_ADVANCE_REPAID, direction = Direction.CREDIT, wallet = Wallet.MOMO_ADVANCE, fee = 152,
        )
        val month = Analytics.month(TestTxns.categorize(transfer, interest), YearMonth.of(2026, 12), "RWF", d)
        assertEquals(172L, month.feesMinor)
        assertEquals(listOf(FeeLine("Overdraft interest", 152), FeeLine("Bank charges", 20)), month.fees)
        assertEquals(152L, month.overdraftFeesMinor)
        assertEquals(5_172L, month.spentMinor)
    }
}
