package app.myfinance.ui.home

import app.myfinance.data.WalletSummary
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What each account's card on Home has on it and under it. */
class HomeAccountsTest {
    private val data = SampleData

    private fun accounts(summaries: List<WalletSummary> = data.summaries) = HomeStateBuilder.build(
        summaries, data.binanceLedger, data.budgets, 0, data.today, zone = data.offset,
        bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = null), binance = data.binanceState,
    ).accounts

    @Test
    fun `every account has a card, and the overdraft is a line on MoMo's`() {
        assertEquals(listOf(Wallet.MOMO, Wallet.IM_BANK, Wallet.BINANCE), accounts().map { it.card.type })
        assertEquals(listOf(Wallet.MOMO, Wallet.IM_BANK, Wallet.MOKASH, Wallet.BINANCE), accounts(data.summariesWithMokash).map { it.card.type })
        assertEquals(listOf(Wallet.MOMO), accounts().filter { it.overdraft != null }.map { it.card.type })
        assertEquals("one you hid has none", listOf(Wallet.MOMO), accounts(data.summaries.filter { it.wallet.type == Wallet.MOMO }).map { it.card.type })
        assertNull("nor has an overdraft you hid a line", accounts(data.summaries.filter { it.wallet.type == Wallet.MOMO }).single().overdraft)
    }

    @Test
    fun `under it is what moved on that account, newest first, without naming it again`() {
        val rows = data.binanceLedger.rows
        accounts().forEach { account ->
            val own = rows.filter { it.wallet.type == account.card.type || it.wallet.type == Wallet.MOMO_ADVANCE && account.card.type == Wallet.MOMO }
            assertEquals(own.take(10).map { it.id }, account.recent.map { it.id })
            assertFalse(account.recent.any { account.card.name in it.subtitle })
        }
    }

    @Test
    fun `its line ends at what it holds now, in its own currency`() {
        accounts().forEach { account ->
            assertEquals(30, account.trend.size)
            assertEquals(account.card.name, account.card.amountMinor, account.trend.last())
        }
        assertTrue(accounts().single { it.card.type == Wallet.BINANCE }.card.currency == "USDT")
    }
}
