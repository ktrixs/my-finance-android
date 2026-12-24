package app.myfinance.ui.binance

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceState
import app.myfinance.data.CardEmailsState
import app.myfinance.insights.Analytics
import app.myfinance.insights.RateSource
import app.myfinance.insights.UsdtRate
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.TxText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.YearMonth

/** A month on Binance by what each part of it counts as, on the made-up half year the screenshots use. */
class BinanceMonthTest {
    private val data = SampleData
    private val december = YearMonth.of(2026, 12)
    private val ledger = data.cardLedger()
    private val state = data.cardState(ledger)

    private fun lines(state: BinanceState = this.state) = BinanceMonth.lines(state, december)

    @Test
    fun `everything that moved is in one of the ways, with what it counts as`() {
        assertEquals(
            listOf(
                // 60 USDT for 87,600 RWF from MoMo, and 25 at 1,465 that no payment went with.
                MoveLine(MoveKind.BOUGHT, 85_000_000, "124,225 RWF in 2 buys. Saved, not spent"),
                MoveLine(MoveKind.CAME_IN, 50_000_000, "1 transfer. Not income"),
                // The card three times, Binance Pay, and one typed in.
                MoveLine(MoveKind.PAID, -364_795_000, "5 payments, 532,600 RWF of this month's spending"),
                MoveLine(MoveKind.WENT_OUT, -40_290_000, "1 transfer. Not spending, but for 423 RWF of fees"),
            ),
            lines(),
        )
    }

    @Test
    fun `it is the same money the month's spending counts`() {
        val month = Analytics.month(ledger.inRwf, december, "RWF", data.today)
        assertEquals(532_600L + 423L, month.fromBinanceMinor)
        val without = Analytics.month(ledger.categorized, december, "RWF", data.today)
        assertEquals(month.fromBinanceMinor, month.spentMinor - without.spentMinor)
    }

    @Test
    fun `a transfer you say paid someone, or paid you, counts as that`() {
        val said = ledger.rows.map { it.entity }.map {
            when (it.template) {
                Template.BINANCE_WITHDRAWAL -> it.copy(categoryKey = "shopping")
                Template.BINANCE_DEPOSIT -> it.copy(categoryKey = "from_people")
                else -> it
            }
        }
        val rate = UsdtRate(BigDecimal("1465"), RateSource.P2P, LocalDateTime.of(2026, 12, 19, 17, 45))
        val book = AnalyticsRepository.build(said, data.wallets, data.rules, settings = data.settings, planned = data.plannedPayments, usdtRate = rate)
        val details = lines(data.cardState(book)).associate { it.kind to it.detail }
        assertEquals(setOf(MoveKind.BOUGHT, MoveKind.RECEIVED, MoveKind.PAID), details.keys)
        // 50 and 40 USDT at 1,460, and what sending took.
        assertEquals("73,000 RWF of this month's income", details[MoveKind.RECEIVED])
        assertEquals("6 payments, 591,423 RWF of this month's spending", details[MoveKind.PAID])
        assertEquals(591_423L, Analytics.month(book.inRwf, december, "RWF", data.today).fromBinanceMinor)
    }

    @Test
    fun `without a rate the USDT is shown, and what is missing to count it`() {
        val rows = ledger.rows.map { it.copy(inRwf = it.categorized) }
        val noRate = state.copy(entries = rows.filter { row -> state.entries.any { it.id == row.id } }, buys = emptyList(), rate = null)
        val details = lines(noRate).associate { it.kind to it.detail }
        assertEquals("1 buy. Saved, not spent", details[MoveKind.BOUGHT])
        assertEquals("5 payments. Set the rate to count it as spending", details[MoveKind.PAID])
        assertEquals("1 transfer. Not spending", details[MoveKind.WENT_OUT])
        assertEquals("the linked buy came as a transfer", "2 transfers. Not income", details[MoveKind.CAME_IN])
    }

    @Test
    fun `a month with nothing in it has no lines`() {
        assertTrue(BinanceMonth.lines(state, YearMonth.of(2026, 5)).isEmpty())
    }

    @Test
    fun `the switch says when the emails were last read and what came of it`() {
        fun ui(cards: CardEmailsState, state: BinanceState = this.state) = CardEmailsUi.of(state.copy(cards = cards), data.today)
        val read = ui(data.cardEmailsRead)
        assertTrue(read.on && read.gmail)
        assertEquals("Last read today 10:32. 3 card payments so far.", read.status)
        assertNull(read.error)

        assertEquals("Last read today 10:32. No card payments in them so far.", ui(data.cardEmailsRead, data.binanceSyncedState).status)
        assertEquals("Reading Binance's emails…", ui(CardEmailsState(on = true, gmail = true)).status)
        val stopped = ui(CardEmailsState(on = true, gmail = true, error = "No connection to Gmail."))
        assertNull(stopped.status)
        assertEquals("No connection to Gmail.", stopped.error)

        // Off, or without a Gmail, there is nothing to tell.
        assertNull(ui(data.cardEmailsRead.copy(on = false)).status)
        assertEquals(CardEmailsUi(on = true, gmail = false), ui(data.cardEmailsRead.copy(gmail = false, error = "Old")))
    }

    @Test
    fun `each entry is named by who was paid, or by what it did`() {
        val rows = state.entries.map { it.entity }.filter { it.id >= data.feesByCard.id }.sortedBy { it.id }
        assertEquals(
            listOf("portal.lakeside.edu", "From another wallet", "Streamly Premium", "Kamaliza Trading", "To another wallet", "Nova Shop"),
            rows.map(TxText::title),
        )
        assertEquals("Binance card email", TxText.source(rows[0].source, Wallet.BINANCE))
    }
}
