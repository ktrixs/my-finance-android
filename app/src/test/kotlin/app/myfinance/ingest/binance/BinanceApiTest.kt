package app.myfinance.ingest.binance

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.math.BigDecimal

/**
 * The Binance API with canned replies in the shapes Binance documents. Keys, secrets, order numbers and
 * nicknames are made up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BinanceApiTest {
    private val key = "k".repeat(64)
    private val secret = "s".repeat(64)

    /** Answers each path with the next canned reply, and remembers what was asked. */
    private class FakeHttp(private val replies: Map<String, MutableList<HttpResult>>) : Http {
        val asked = ArrayList<Pair<String, Map<String, String>>>()

        override fun get(url: String, headers: Map<String, String>): HttpResult {
            asked += url to headers
            val path = url.substringAfter("https://api.binance.com").substringBefore('?')
            val queue = replies[path] ?: error("Nothing canned for $path")
            return if (queue.size > 1) queue.removeAt(0) else queue.single()
        }

        fun query(path: String): List<String> = asked.filter { it.first.contains(path) }.map { it.first.substringAfter('?') }
    }

    private fun ok(body: String) = HttpResult(200, body)

    private val time = mutableListOf(ok("""{"serverTime":1766300000000}"""))

    private fun api(replies: Map<String, MutableList<HttpResult>>, now: Long = 1_766_300_000_000) =
        FakeHttp(replies + ("/api/v3/time" to time)).let { http -> http to BinanceApi(key, secret, http, now = { now }) }

    @Test
    fun `requests are signed the way Binance documents`() {
        // Binance's own example: this secret and query give this signature.
        val signature = BinanceApi.sign(
            "symbol=LTCBTC&side=BUY&type=LIMIT&timeInForce=GTC&quantity=1&price=0.1&recvWindow=5000&timestamp=1499827319559",
            "NhqPtmdSJYdKjVHjA7PZj4Mge3R5YNiP1e3UZjInClVN65XAbvqqM6A7H5fATj0j",
        )
        assertEquals("c8db56825ae71d6d79447849e617115f4a920fa2acdcab2b053c4b2838bd6b71", signature)
    }

    @Test
    fun `a signed call carries the key in its header and a signature of its own query`() {
        val (http, api) = api(mapOf("/sapi/v1/account/apiRestrictions" to mutableListOf(ok(READ_ONLY))))
        api.permissions()
        val (url, headers) = http.asked.last()
        assertEquals(key, headers["X-MBX-APIKEY"])
        val query = url.substringAfter('?')
        val signed = query.substringBeforeLast("&signature=")
        assertEquals(BinanceApi.sign(signed, secret), query.substringAfterLast("&signature="))
        assertTrue(signed.contains("timestamp=1766300000000"))
        assertTrue(signed.contains("recvWindow=10000"))
    }

    @Test
    fun `a read-only key is read-only, and a key that can trade or withdraw says what else it can do`() {
        val (_, readOnly) = api(mapOf("/sapi/v1/account/apiRestrictions" to mutableListOf(ok(READ_ONLY))))
        val permissions = readOnly.permissions()
        assertTrue(permissions.readOnly)
        assertEquals(emptyList<String>(), permissions.extras)

        val trading = READ_ONLY.replace("\"enableSpotAndMarginTrading\":false", "\"enableSpotAndMarginTrading\":true")
            .replace("\"enableWithdrawals\":false", "\"enableWithdrawals\":true")
        val (_, powerful) = api(mapOf("/sapi/v1/account/apiRestrictions" to mutableListOf(ok(trading))))
        val more = powerful.permissions()
        assertFalse(more.readOnly)
        assertEquals(listOf("withdraw", "trade"), more.extras)

        val transfers = READ_ONLY.replace("\"permitsUniversalTransfer\":false", "\"permitsUniversalTransfer\":true")
        val (_, moving) = api(mapOf("/sapi/v1/account/apiRestrictions" to mutableListOf(ok(transfers))))
        assertEquals(listOf("move money between accounts"), moving.permissions().extras)

        val notReading = READ_ONLY.replace("\"enableReading\":true", "\"enableReading\":false")
        val (_, blind) = api(mapOf("/sapi/v1/account/apiRestrictions" to mutableListOf(ok(notReading))))
        assertFalse(blind.permissions().readOnly)
    }

    @Test
    fun `every wallet comes back valued in BTC, and the BTC price is read publicly`() {
        val (http, api) = api(
            mapOf(
                "/sapi/v1/asset/wallet/balance" to mutableListOf(ok(WALLETS)),
                "/api/v3/ticker/price" to mutableListOf(ok("""{"symbol":"BTCUSDT","price":"95000.00000000"}""")),
            ),
        )
        val wallets = api.wallets()
        assertEquals(listOf("Spot", "Funding", "Earn"), wallets.map { it.name })
        assertEquals(0, BigDecimal("0.00294863").compareTo(wallets[1].btc))
        assertEquals(0, BigDecimal("95000").compareTo(api.btcPriceInUsdt()))
        assertNull(http.asked.last().second["X-MBX-APIKEY"])

        // 0.00009263 + 0.00294863 + 0 BTC at 95,000 = 8.79985 + 280.11985 USDT.
        val (total, byWallet) = BinanceValue.of(wallets, BigDecimal("95000"))
        assertEquals(288_919_700L, total)
        assertEquals(listOf("Funding", "Spot"), byWallet.keys.toList())
        assertEquals(280_119_850L, byWallet["Funding"])
    }

    @Test
    fun `P2P orders are read page by page with what you paid, the fee you paid and who it was with`() {
        val fullPage = (1..100).joinToString(",") { order("2026120900$it", "BUY", "COMPLETED") }
        val (http, api) = api(
            mapOf(
                "/sapi/v1/c2c/orderMatch/listUserOrderHistory" to mutableListOf(
                    ok("""{"code":"000000","message":"success","data":[$fullPage],"total":101,"success":true}"""),
                    ok("""{"code":"000000","message":"success","data":[${order("20261210777", "BUY", "COMPLETED", role = "MAKER")}],"total":101,"success":true}"""),
                ),
            ),
        )
        val orders = api.p2pOrders(buy = true, fromMs = 1_765_000_000_000, toMs = 1_766_300_000_000)
        assertEquals(101, orders.size)
        val pages = http.query("listUserOrderHistory")
        assertEquals(2, pages.size)
        assertTrue(pages[0].startsWith("tradeType=BUY&startTimestamp=1765000000000&endTimestamp=1766300000000&page=1&rows=100&"))
        assertTrue(pages[1].contains("&page=2&"))

        val taker = orders.first()
        assertTrue(taker.buy)
        assertTrue(taker.completed)
        assertEquals("USDT", taker.asset)
        assertEquals("RWF", taker.fiat)
        assertEquals(0, BigDecimal("60.00000000").compareTo(taker.amount))
        assertEquals(0, BigDecimal("87600.00").compareTo(taker.totalPrice))
        assertEquals(0, BigDecimal("1460.00").compareTo(taker.unitPrice))
        assertEquals(0, BigDecimal.ZERO.compareTo(taker.fee))
        assertEquals("CryptoKigali", taker.counterparty)
        // A maker pays the commission; a taker here paid none.
        assertEquals(0, BigDecimal("0.06").compareTo(orders.last().fee))
    }

    @Test
    fun `a refused key, a refused country, no connection and an unhappy Binance each say so`() {
        fun failing(result: HttpResult) = api(mapOf("/sapi/v1/account/apiRestrictions" to mutableListOf(result))).second

        val refused = expectProblem { failing(HttpResult(401, """{"code":-2015,"msg":"Invalid API-key, IP, or permissions for action."}""")).permissions() }
        assertTrue(refused.message!!.contains("didn't accept this key"))
        assertFalse(refused.retry)

        val country = expectProblem { failing(HttpResult(451, """{"code":0,"msg":"Service unavailable from a restricted location"}""")).permissions() }
        assertTrue(country.message!!.contains("refused this connection (451)"))
        assertFalse(country.retry)

        val busy = expectProblem { failing(HttpResult(429, """{"code":-1003,"msg":"Too many requests"}""")).permissions() }
        assertTrue(busy.retry)

        val offline = Http { _, _ -> throw IOException("no route") }
        val noConnection = expectProblem { BinanceApi(key, secret, offline, now = { 0L }).permissions() }
        assertTrue(noConnection.message!!.contains("No connection"))
        assertTrue(noConnection.retry)
    }

    @Test
    fun `a phone clock Binance finds off is corrected from Binance's own time and the call tried once more`() {
        val phoneNow = 1_766_300_000_000L
        time.clear()
        time += ok("""{"serverTime":1766300000000}""")
        time += ok("""{"serverTime":1766300095000}""")
        val (http, api) = api(
            mapOf(
                "/sapi/v1/account/apiRestrictions" to mutableListOf(
                    HttpResult(400, """{"code":-1021,"msg":"Timestamp for this request is outside of the recvWindow."}"""),
                    ok(READ_ONLY),
                ),
            ),
            now = phoneNow,
        )
        assertTrue(api.permissions().readOnly)
        val tries = http.query("apiRestrictions")
        assertEquals(2, tries.size)
        assertTrue(tries[1].contains("timestamp=1766300095000"))
    }

    private fun expectProblem(block: () -> Unit): BinanceProblem {
        try {
            block()
        } catch (e: BinanceProblem) {
            return e
        }
        fail("Expected a BinanceProblem")
        throw IllegalStateException()
    }

    companion object {
        const val READ_ONLY = """{"ipRestrict":false,"createTime":1765000000000,"enableReading":true,"enableWithdrawals":false,
            "enableInternalTransfer":false,"enableMargin":false,"enableFutures":false,"permitsUniversalTransfer":false,
            "enableVanillaOptions":false,"enableFixApiTrade":false,"enableFixReadOnly":false,"enableSpotAndMarginTrading":false,
            "enablePortfolioMarginTrading":false}"""

        const val WALLETS = """[{"activate":true,"balance":"0.00009263","walletName":"Spot"},
            {"activate":true,"balance":"0.00294863","walletName":"Funding"},
            {"activate":true,"balance":"0","walletName":"Earn"}]"""

        fun order(number: String, side: String, status: String, role: String = "TAKER", amount: String = "60.00000000", total: String = "87600.00") =
            """{"orderNumber":"$number","advNo":"11500000000000000001","tradeType":"$side","asset":"USDT","fiat":"RWF",
            "fiatSymbol":"FRw","amount":"$amount","totalPrice":"$total","unitPrice":"1460.00","orderStatus":"$status",
            "createTime":1765360800000,"commission":"0.06","takerCommissionRate":"0","takerCommission":"0","takerAmount":"$amount",
            "counterPartNickName":"CryptoKigali","payMethodName":"MTN MoMo","additionalKycVerify":0,"advertisementRole":"$role"}"""
    }
}
