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
import java.time.Instant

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

    @Test
    fun `crypto that arrived is read with its coin, network and time`() {
        val (http, api) = api(
            mapOf(
                "/sapi/v1/capital/deposit/hisrec" to mutableListOf(
                    ok(
                        """[{"id":"7001","amount":"42.5","coin":"USDT","network":"BSC","status":1,"address":"0x00aa","txId":"0x01","insertTime":1765100000000,"transferType":0},
                        {"id":"7002","amount":"0.5","coin":"SOL","network":"SOL","status":6,"address":"9f","txId":"0x02","insertTime":1765200000000},
                        {"id":"7003","amount":"9","coin":"USDT","network":"TRX","status":0,"insertTime":1765300000000},
                        {"id":"7004","amount":"9","coin":"USDT","network":"TRX","status":7,"insertTime":1765300000000},
                        {"id":"7005","amount":"0","coin":"USDT","network":null,"status":1,"insertTime":1765300000000}]""",
                    ),
                ),
            ),
        )
        val deposits = api.deposits(1_765_000_000_000, 1_766_300_000_000)
        assertEquals(
            listOf(
                CryptoMove("7001", deposit = true, "USDT", BigDecimal("42.5"), 1_765_100_000_000, network = "BSC"),
                CryptoMove("7002", deposit = true, "SOL", BigDecimal("0.5"), 1_765_200_000_000, network = "SOL"),
            ),
            deposits,
        )
        assertTrue(http.query("hisrec").single().startsWith("startTime=1765000000000&endTime=1766300000000&offset=0&limit=1000&"))
    }

    @Test
    fun `crypto that went out is read with what sending it took and where it went`() {
        fun sent(id: String, status: Int) =
            """{"id":"$id","amount":"25.5","transactionFee":"0.29","coin":"USDT","status":$status,"address":"0x12ab34cd56ef7890ab12cd34ef567890ab12cd34",
            "txId":"0x03","applyTime":"2026-12-05 16:20:45","network":"BSC","transferType":0}"""
        val (_, api) = api(
            mapOf("/sapi/v1/capital/withdraw/history" to mutableListOf(ok("[${sent("w1", 6)},${sent("w2", 1)},${sent("w3", 3)},${sent("w4", 4)}]"))),
        )
        assertEquals(
            CryptoMove(
                // 16:20:45 in UTC.
                "w1", deposit = false, "USDT", BigDecimal("25.5"), Instant.parse("2026-12-05T16:20:45Z").toEpochMilli(),
                fee = BigDecimal("0.29"), network = "BSC", sentTo = "0x12ab34cd56ef7890ab12cd34ef567890ab12cd34",
            ),
            api.withdrawals(1_765_000_000_000, 1_766_300_000_000).single(),
        )
    }

    @Test
    fun `a full page of deposits is followed by the next`() {
        val full = (1..1000).joinToString(",") { """{"id":"$it","amount":"1","coin":"USDT","status":1,"insertTime":1765100000000}""" }
        val (http, api) = api(
            mapOf(
                "/sapi/v1/capital/deposit/hisrec" to
                    mutableListOf(ok("[$full]"), ok("""[{"id":"1001","amount":"1","coin":"USDT","status":1,"insertTime":1765100000000}]""")),
            ),
        )
        assertEquals(1001, api.deposits(0, 1).size)
        assertEquals(listOf("0", "1000"), http.query("hisrec").map { it.substringAfter("offset=").substringBefore('&') })
    }

    private fun payment(id: String, type: String, amount: String, more: String = "", walletType: Int = 1) =
        """{"orderType":"$type","transactionId":"$id","transactionTime":1765100000000,"amount":"$amount","currency":"USDT","walletType":$walletType$more}"""

    private fun payments(rows: List<String>) = ok("""{"code":"000000","message":"success","data":[${rows.joinToString(",")}],"success":true}""")

    @Test
    fun `Binance Pay tells what you bought, sent, received and got back`() {
        val shop = ""","payerInfo":{"name":"Me","type":"USER"},"receiverInfo":{"name":"NOVA SHOP","type":"MERCHANT"}"""
        val rows = listOf(
            payment("P1", "PAY", "-12.5", """$shop,"fundsDetail":[{"currency":"USDT","amount":"10"},{"currency":"BNB","amount":"0.003"}]"""),
            payment("P2", "C2C", "-5", ""","receiverInfo":{"name":"River_Fox"}"""),
            payment("P3", "C2C", "20", ""","payerInfo":{"name":"River_Fox"},"receiverInfo":{"name":"Me"}"""),
            payment("P4", "PAY_REFUND", "12.5", ""","payerInfo":{"name":"NOVA SHOP"}"""),
            payment("P5", "CRYPTO_BOX_RF", "3"),
            payment("P6", "PAYOUT", "7", ""","payerInfo":{"name":"BRIGHTWAVE LTD"}"""),
            // Paid with a bank card kept in Binance Pay, and one of nothing.
            payment("P7", "PAY", "-9", shop, walletType = 4),
            payment("P8", "PAY", "0", shop),
        )
        val (http, api) = api(mapOf("/sapi/v1/pay/transactions" to mutableListOf(payments(rows))))
        val read = api.payments(1_765_000_000_000, 1_766_300_000_000)
        assertEquals(listOf("P1", "P2", "P3", "P4", "P5", "P6"), read.map { it.id })
        assertEquals(PayRecord("P1", paid = true, refund = false, purchase = true, 1_765_100_000_000, mapOf("USDT" to BigDecimal("10"), "BNB" to BigDecimal("0.003")), "NOVA SHOP"), read[0])
        assertEquals(PayRecord("P2", paid = true, refund = false, purchase = false, 1_765_100_000_000, mapOf("USDT" to BigDecimal("5")), "River_Fox"), read[1])
        assertEquals("the one who paid", "River_Fox", read[2].with)
        assertEquals(listOf(true to false, false to true), read.slice(1..3 step 2).map { it.paid to it.refund })
        assertTrue(read[3].purchase)
        assertTrue(read[4].refund && !read[4].purchase)
        assertTrue(!read[5].refund && !read[5].purchase)
        assertTrue(http.query("pay/transactions").single().startsWith("startTime=1765000000000&endTime=1766300000000&limit=100&"))
    }

    @Test
    fun `more payments than Binance gives at a time are asked for by halves`() {
        fun rows(from: Int, count: Int) = payments((from until from + count).map { payment("P$it", "C2C", "-1") })
        val (http, api) = api(mapOf("/sapi/v1/pay/transactions" to mutableListOf(rows(0, 100), rows(0, 60), rows(60, 70))))
        val read = api.payments(0, 1_000_000_000)
        assertEquals((0 until 130).map { "P$it" }, read.map { it.id })
        assertEquals(
            listOf("startTime=0&endTime=1000000000", "startTime=0&endTime=500000000", "startTime=500000001&endTime=1000000000"),
            http.query("pay/transactions").map { it.substringBefore("&limit") },
        )
    }

    @Test
    fun `Binance Pay saying no is told in its own words`() {
        val (_, api) = api(mapOf("/sapi/v1/pay/transactions" to mutableListOf(ok("""{"code":"900001","message":"Try later","data":null,"success":false}"""))))
        val problem = expectProblem { api.payments(0, 1) }
        assertTrue(problem.message!!.contains("Try later"))
        assertTrue(problem.retry)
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
