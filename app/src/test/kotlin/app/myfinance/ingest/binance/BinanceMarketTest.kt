package app.myfinance.ingest.binance

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant

/** What coins and currencies were worth on a day, from Binance's public prices in the shape Binance documents. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BinanceMarketTest {
    private val day = Instant.parse("2026-12-05T00:00:00Z").toEpochMilli()

    private val euro =
        """[[$day,"1.16500000","1.17000000","1.16000000","1.16800000","1000.0",${day + BinanceMarket.DAY_MS - 1},"1168.0",10,"500.0","584.0","0"]]"""

    @Test
    fun `a day's price is what the market closed at`() {
        val asked = ArrayList<String>()
        val market = BinanceMarket({ url, headers ->
            assertTrue("no key is sent", headers.isEmpty())
            asked += url
            HttpResult(200, euro)
        })
        assertEquals(0, BigDecimal("1.168").compareTo(market.close("EURUSDT", day)))
        assertEquals(listOf("https://api.binance.com/api/v3/klines?symbol=EURUSDT&interval=1d&startTime=$day&limit=1"), asked)
    }

    @Test
    fun `a market that isn't there, or wasn't yet, has no price`() {
        val none = BinanceMarket({ _, _ -> HttpResult(400, """{"code":-1121,"msg":"Invalid symbol."}""") })
        assertNull(none.close("XYZUSDT", day))
        // Asked for a day before its first one, Binance answers with that first day.
        assertNull(BinanceMarket({ _, _ -> HttpResult(200, euro) }).close("EURUSDT", day - 3 * BinanceMarket.DAY_MS))
        assertNull(BinanceMarket({ _, _ -> HttpResult(200, "[]") }).close("EURUSDT", day))
    }

    @Test
    fun `without a connection there is no answer, rather than no price`() {
        val offline = BinanceMarket({ _, _ -> throw IOException("no route") })
        assertTrue(assertThrows(BinanceProblem::class.java) { offline.close("EURUSDT", day) }.retry)
    }

    private val asked = ArrayList<String>()
    private val prices = UsdtPrices { symbol, dayMs ->
        asked += symbol
        assertEquals("the start of the day", day, dayMs)
        mapOf("EURUSDT" to BigDecimal("1.168"), "USDTJPY" to BigDecimal("160"), "SOLUSDT" to BigDecimal("126.4"))[symbol]
    }
    private val evening = day + 19 * 60 * 60 * 1000

    @Test
    fun `a dollar is one USDT, and nothing is asked for it`() {
        assertEquals(BigDecimal.ONE, prices.of("USD", evening))
        assertEquals(BigDecimal.ONE, prices.of("USDT", evening))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `coins and currencies sell for USDT, and some currencies buy it`() {
        assertEquals(BigDecimal("1.168"), prices.of("EUR", evening))
        assertEquals(BigDecimal("126.4"), prices.of("SOL", evening))
        assertEquals(0, BigDecimal("0.00625").compareTo(prices.of("JPY", evening)))
        assertEquals(listOf("EURUSDT", "SOLUSDT", "JPYUSDT", "USDTJPY"), asked)
    }

    @Test
    fun `each day's price is asked for once, also when there is none`() {
        repeat(3) { assertEquals(BigDecimal("1.168"), prices.of("EUR", evening + it)) }
        repeat(3) { assertNull(prices.of("XYZ", evening + it)) }
        assertEquals(listOf("EURUSDT", "XYZUSDT", "USDTXYZ"), asked)
        // What can't be a coin or a currency isn't asked for at all.
        assertNull(prices.of("A&B", evening))
        assertEquals(3, asked.size)
    }
}
