package app.myfinance.ingest.binance

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** What an API key may do, as Binance itself reports it. */
data class KeyPermissions(
    val reading: Boolean,
    val withdrawals: Boolean,
    val spotAndMarginTrading: Boolean,
    val margin: Boolean,
    val futures: Boolean,
    val internalTransfer: Boolean,
    val universalTransfer: Boolean,
    val options: Boolean,
) {
    /** What the key can do besides reading, in words; empty for a read-only key. */
    val extras: List<String>
        get() = listOfNotNull(
            "withdraw".takeIf { withdrawals },
            "trade".takeIf { spotAndMarginTrading || margin || futures || options },
            "move money between accounts".takeIf { internalTransfer || universalTransfer },
        )

    /** It reads and can do nothing else. */
    val readOnly: Boolean get() = reading && extras.isEmpty()
}

/** One of Binance's wallets (Spot, Funding, Earn…) and what Binance says it holds, valued in BTC. */
data class WalletValue(val name: String, val btc: BigDecimal)

/** A P2P order as Binance reports it. Amounts are as Binance writes them; [fee] is in the crypto, paid by you. */
data class P2pOrder(
    val number: String,
    val buy: Boolean,
    val asset: String,
    val fiat: String,
    val amount: BigDecimal,
    val totalPrice: BigDecimal,
    val unitPrice: BigDecimal,
    val status: String,
    val createdAtMs: Long,
    val fee: BigDecimal = BigDecimal.ZERO,
    /** The other side's Binance nickname. */
    val counterparty: String? = null,
) {
    val completed: Boolean get() = status == "COMPLETED"
}

/** Why a call to Binance failed, in words for the screen. [retry] says whether trying again later can help. */
class BinanceProblem(message: String, val retry: Boolean) : Exception(message)

/** The HTTP the API needs: a GET with headers. Tests answer with Binance's documented replies. */
fun interface Http {
    /** Throws [IOException] when there is no connection. */
    fun get(url: String, headers: Map<String, String>): HttpResult
}

data class HttpResult(val code: Int, val body: String)

/** Plain HttpURLConnection, so the app needs no HTTP library for a few calls a day. */
object UrlHttp : Http {
    override fun get(url: String, headers: Map<String, String>): HttpResult {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            return HttpResult(code, body)
        } finally {
            connection.disconnect()
        }
    }
}

/** What the sync reads from Binance; [BinanceApi] reads it over the network, tests answer it themselves. */
interface BinanceReader {
    fun permissions(): KeyPermissions
    fun wallets(): List<WalletValue>
    fun btcPriceInUsdt(): BigDecimal
    fun p2pOrders(buy: Boolean, fromMs: Long, toMs: Long): List<P2pOrder>
}

/** Makes a [BinanceReader] for a key and its secret. */
fun interface BinanceClients {
    fun reader(apiKey: String, secret: String): BinanceReader
}

/**
 * Binance's REST API with a read-only key: what the key may do, the balance of every wallet, the BTC price, and
 * your P2P orders. Nothing here can trade or move money; [BinanceConnection] refuses keys that could.
 */
class BinanceApi(
    private val apiKey: String,
    private val secret: String,
    private val http: Http = UrlHttp,
    private val now: () -> Long = System::currentTimeMillis,
    private val base: String = BASE,
) : BinanceReader {
    /** Binance's clock minus this phone's, learned on the first signed call. */
    private var clockOffsetMs: Long? = null

    override fun permissions(): KeyPermissions {
        val o = JSONObject(signed("/sapi/v1/account/apiRestrictions"))
        return KeyPermissions(
            reading = o.optBoolean("enableReading"),
            withdrawals = o.optBoolean("enableWithdrawals"),
            spotAndMarginTrading = o.optBoolean("enableSpotAndMarginTrading"),
            margin = o.optBoolean("enableMargin"),
            futures = o.optBoolean("enableFutures"),
            internalTransfer = o.optBoolean("enableInternalTransfer"),
            universalTransfer = o.optBoolean("permitsUniversalTransfer"),
            options = o.optBoolean("enableVanillaOptions") || o.optBoolean("enablePortfolioMarginTrading") || o.optBoolean("enableFixApiTrade"),
        )
    }

    /** Every wallet Binance has for you (Spot, Funding, Earn and the rest), valued in BTC. */
    override fun wallets(): List<WalletValue> {
        val array = JSONArray(signed("/sapi/v1/asset/wallet/balance"))
        return (0 until array.length()).mapNotNull { i ->
            val o = array.getJSONObject(i)
            val name = o.optString("walletName").ifBlank { return@mapNotNull null }
            val btc = o.optString("balance").toBigDecimalOrNull() ?: return@mapNotNull null
            WalletValue(name, btc)
        }
    }

    /** What 1 BTC costs in USDT now (a public price, no key needed). */
    override fun btcPriceInUsdt(): BigDecimal {
        val body = call("$base/api/v3/ticker/price?symbol=BTCUSDT", emptyMap())
        return JSONObject(body).getString("price").toBigDecimal()
    }

    /**
     * Your P2P orders created from [fromMs] to [toMs] (at most 30 days apart, as Binance allows), every page of
     * them. [buy] picks the side: bought crypto, or sold it.
     */
    override fun p2pOrders(buy: Boolean, fromMs: Long, toMs: Long): List<P2pOrder> {
        val orders = ArrayList<P2pOrder>()
        for (page in 1..MAX_PAGES) {
            val body = signed(
                "/sapi/v1/c2c/orderMatch/listUserOrderHistory",
                "tradeType=${if (buy) "BUY" else "SELL"}&startTimestamp=$fromMs&endTimestamp=$toMs&page=$page&rows=$PAGE_ROWS",
            )
            val root = JSONObject(body)
            if (root.has("success") && !root.optBoolean("success", true)) {
                throw BinanceProblem("Binance didn't give your P2P orders: ${root.optString("message").ifBlank { "no reason given" }}.", retry = true)
            }
            val data = root.optJSONArray("data") ?: JSONArray()
            for (i in 0 until data.length()) parseOrder(data.getJSONObject(i))?.let(orders::add)
            if (data.length() < PAGE_ROWS) break
        }
        return orders
    }

    private fun parseOrder(o: JSONObject): P2pOrder? {
        val number = o.optString("orderNumber").ifBlank { return null }
        val amount = o.optString("amount").toBigDecimalOrNull() ?: return null
        val maker = o.optString("advertisementRole").equals("MAKER", ignoreCase = true)
        val fee = (if (maker) o.optString("commission") else o.optString("takerCommission")).toBigDecimalOrNull()
        return P2pOrder(
            number = number,
            buy = o.optString("tradeType").equals("BUY", ignoreCase = true),
            asset = o.optString("asset").uppercase(),
            fiat = o.optString("fiat").uppercase(),
            amount = amount,
            totalPrice = o.optString("totalPrice").toBigDecimalOrNull() ?: BigDecimal.ZERO,
            unitPrice = o.optString("unitPrice").toBigDecimalOrNull() ?: BigDecimal.ZERO,
            status = o.optString("orderStatus").uppercase(),
            createdAtMs = o.optLong("createTime"),
            fee = fee?.takeIf { it.signum() > 0 } ?: BigDecimal.ZERO,
            counterparty = o.optString("counterPartNickName").trim().takeIf { it.isNotEmpty() && it != "null" },
        )
    }

    /** A signed GET; a clock Binance finds too far off is learned from its own time and tried once more. */
    private fun signed(path: String, params: String = ""): String = try {
        signedOnce(path, params)
    } catch (e: ClockOff) {
        clockOffsetMs = serverTime() - now()
        signedOnce(path, params)
    }

    private fun signedOnce(path: String, params: String): String {
        val offset = clockOffsetMs ?: runCatching { serverTime() - now() }.getOrDefault(0L).also { clockOffsetMs = it }
        val query = (if (params.isEmpty()) "" else "$params&") + "recvWindow=$RECV_WINDOW&timestamp=${now() + offset}"
        return call("$base$path?$query&signature=${sign(query, secret)}", mapOf("X-MBX-APIKEY" to apiKey))
    }

    private fun serverTime(): Long = JSONObject(call("$base/api/v3/time", emptyMap())).getLong("serverTime")

    private fun call(url: String, headers: Map<String, String>): String {
        val result = try {
            http.get(url, headers)
        } catch (e: IOException) {
            throw BinanceProblem("No connection to Binance. The app tries again later.", retry = true)
        }
        if (result.code in 200..299) return result.body
        val code = try {
            JSONObject(result.body).optInt("code", 0)
        } catch (e: JSONException) {
            0
        }
        throw when {
            code == TIMESTAMP_OUTSIDE_WINDOW -> ClockOff()
            code in KEY_REFUSED -> BinanceProblem(
                "Binance didn't accept this key. Copy the API key and the secret key again, in full.",
                retry = false,
            )
            result.code == 418 || result.code == 429 -> BinanceProblem("Binance asked the app to slow down. It tries again later.", retry = true)
            result.code == 403 || result.code == 451 -> BinanceProblem(
                "Binance refused this connection (${result.code}). It may not serve this network or country.",
                retry = false,
            )
            result.code >= 500 -> BinanceProblem("Binance didn't answer properly. The app tries again later.", retry = true)
            else -> BinanceProblem("Binance said no (${result.code}${if (code != 0) ", code $code" else ""}).", retry = false)
        }
    }

    private class ClockOff : Exception()

    companion object {
        const val BASE = "https://api.binance.com"
        private const val RECV_WINDOW = 10_000
        private const val PAGE_ROWS = 100
        private const val MAX_PAGES = 20

        /** The longest stretch one P2P history call may cover. */
        const val MAX_ORDER_WINDOW_MS = 30L * 24 * 60 * 60 * 1000

        /** How far back Binance keeps P2P history. */
        const val ORDER_HISTORY_MS = 180L * 24 * 60 * 60 * 1000

        private const val TIMESTAMP_OUTSIDE_WINDOW = -1021

        /** Bad key, wrong secret (signature), or a key not allowed this call. */
        private val KEY_REFUSED = setOf(-2008, -2014, -2015, -1022)

        /** HMAC-SHA256 of the query string with the secret, in hex: how Binance checks a request came from the key. */
        fun sign(query: String, secret: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(query.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }
    }
}
