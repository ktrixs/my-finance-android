package app.myfinance.ingest.binance

import app.myfinance.data.settings.SyncedBalance
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** How far back a sync reads, and the daily balances it keeps for Home's trend. */
class BinanceSyncTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_766_300_000_000L
    private val kigali = ZoneId.of("Africa/Kigali")

    private fun at(month: Int, date: Int, hour: Int) = LocalDateTime.of(2026, month, date, hour, 0).toInstant(ZoneOffset.ofHours(2)).toEpochMilli()

    @Test
    fun `the first sync reads the six months Binance keeps, later ones the last 45 days`() {
        assertEquals(now - 179 * day, BinanceSync.readFrom(null, now))
        assertEquals(now - 45 * day, BinanceSync.readFrom(now - 6 * 60 * 60 * 1000, now))
        // After two months away it reads from a little before the last sync, but never past six months.
        assertEquals(now - 63 * day, BinanceSync.readFrom(now - 60 * day, now))
        assertEquals(now - 179 * day, BinanceSync.readFrom(now - 300 * day, now))
    }

    @Test
    fun `each day keeps its last sync, for 40 days`() {
        var list = emptyList<SyncedBalance>()
        list = SyncedBalance.add(list, SyncedBalance(at(12, 20, 8), 100), kigali)
        list = SyncedBalance.add(list, SyncedBalance(at(12, 20, 14), 110), kigali)
        list = SyncedBalance.add(list, SyncedBalance(at(12, 21, 8), 120), kigali)
        assertEquals(listOf(110L, 120L), list.map { it.usdtMinor })
        assertEquals(list, SyncedBalance.parse(SyncedBalance.format(list)))

        // 10 November is more than 40 days before 21 December, so it goes; 12 November is just within.
        val trimmed = SyncedBalance.add(listOf(SyncedBalance(at(11, 10, 8), 50)), SyncedBalance(at(12, 21, 20), 130), kigali)
        assertEquals(listOf(130L), trimmed.map { it.usdtMinor })
        val kept = SyncedBalance.add(listOf(SyncedBalance(at(11, 12, 8), 60)), SyncedBalance(at(12, 21, 20), 130), kigali)
        assertEquals(listOf(60L, 130L), kept.map { it.usdtMinor })
        assertEquals(emptyList<SyncedBalance>(), SyncedBalance.parse("nonsense;=;12="))
    }
}
