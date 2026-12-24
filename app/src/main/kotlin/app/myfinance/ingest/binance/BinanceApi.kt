package app.myfinance.ingest.binance

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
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

/** Crypto that came to Binance from another wallet ([deposit]), or that was sent from it to one. */
data class CryptoMove(
    val id: String,
    val deposit: Boolean,
    val coin: String,
    /** What arrived: on Binance, or in the other wallet. */
    val amount: BigDecimal,
    val atMs: Long,
    /** What sending it took on top of [amount], in the same coin. */
    val fee: BigDecimal = BigDecimal.ZERO,
    /** How it travelled: "BSC", "TRX". */
    val network: String? = null,
    /** The wallet it was sent to. Binance doesn't say which one a deposit came from. */
    val sentTo: String? = null,
)

/** A payment by Binance Pay: to a shop, or to or from someone else on Binance. */
data class PayRecord(
    val id: String,
    /** You paid, rather than were paid. */
    val paid: Boolean,
    /** Money coming back: a purchase given back, or something sent that no one took. */
    val refund: Boolean,
    /** Something bought from a shop, or its refund; otherwise it is between people. */
    val purchase: Boolean,
    val atMs: Long,
    /** What it took from your wallets or put in them, coin by coin. */
    val coins: Map<String, BigDecimal>,
    /** The shop, or the other person's nickname. */
    val with: String?,
)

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
    fun deposits(fromMs: Long, toMs: Long): List<CryptoMove>
    fun withdrawals(fromMs: Long, toMs: Long): List<CryptoMove>
    fun payments(fromMs: Long, toMs: Long): List<PayRecord>
}

/** Makes a [BinanceReader] for a key and its secret. */
fun interface BinanceClients {
    fun reader(apiKey: String, secret: String): BinanceReader
}

/**
 * Binance's REST API with a read-only key: what the key may do, the balance of every wallet, the BTC price, your P2P
 * orders, what came from and went to other wallets, and Binance Pay. Nothing here can trade or move money;
 * [BinanceConnection] refuses keys that could.
 */
class BinanceApi(
    private val apiKey: String,
    private val secret: String,
    private val http: Http = UrlHttp,
    private val now: () -> Long = System::currentTimeMillis,
    private val base: String = BASE,
) : BinanceReader {
    private val market = BinanceMarket(http, base)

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

    override fun btcPriceInUsdt(): BigDecimal = market.btcPriceInUsdt()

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

    /** Crypto from other wallets that arrived from [fromMs] to [toMs], at most [MAX_MOVES_WINDOW_MS] apart. */
    override fun deposits(fromMs: Long, toMs: Long): List<CryptoMove> = moves("/sapi/v1/capital/deposit/hisrec", fromMs, toMs) { o ->
        // 1: arrived. 6: arrived, but it can't be taken out again yet.
        if (o.optInt("status", -1) !in setOf(1, 6)) return@moves null
        CryptoMove(
            id = o.text("id") ?: o.text("txId") ?: return@moves null,
            deposit = true,
            coin = o.text("coin")?.uppercase(Locale.ROOT) ?: return@moves null,
            amount = o.amount("amount") ?: return@moves null,
            atMs = o.optLong("insertTime").takeIf { it > 0 } ?: return@moves null,
            network = o.text("network"),
        )
    }

    /** Crypto sent to other wallets from [fromMs] to [toMs], at most [MAX_MOVES_WINDOW_MS] apart. */
    override fun withdrawals(fromMs: Long, toMs: Long): List<CryptoMove> = moves("/sapi/v1/capital/withdraw/history", fromMs, toMs) { o ->
        // 6: done. The others are still under way, or never went out.
        if (o.optInt("status", -1) != 6) return@moves null
        CryptoMove(
            id = o.text("id") ?: return@moves null,
            deposit = false,
            coin = o.text("coin")?.uppercase(Locale.ROOT) ?: return@moves null,
            amount = o.amount("amount") ?: return@moves null,
            atMs = o.text("applyTime")?.let(::utc) ?: return@moves null,
            fee = o.amount("transactionFee") ?: BigDecimal.ZERO,
            network = o.text("network"),
            sentTo = o.text("address"),
        )
    }

    private fun moves(path: String, fromMs: Long, toMs: Long, parse: (JSONObject) -> CryptoMove?): List<CryptoMove> {
        val found = ArrayList<CryptoMove>()
        for (page in 0 until MAX_PAGES) {
            val array = JSONArray(signed(path, "startTime=$fromMs&endTime=$toMs&offset=${page * MOVES_ROWS}&limit=$MOVES_ROWS"))
            for (i in 0 until array.length()) parse(array.getJSONObject(i))?.let(found::add)
            if (array.length() < MOVES_ROWS) break
        }
        return found
    }

    /** What you paid and got by Binance Pay from [fromMs] to [toMs], at most [MAX_MOVES_WINDOW_MS] apart. */
    override fun payments(fromMs: Long, toMs: Long): List<PayRecord> {
        val root = JSONObject(signed("/sapi/v1/pay/transactions", "startTime=$fromMs&endTime=$toMs&limit=$PAGE_ROWS"))
        if (!root.optBoolean("success", true)) {
            throw BinanceProblem("Binance didn't give your Binance Pay payments: ${root.text("message") ?: "no reason given"}.", retry = true)
        }
        val data = root.optJSONArray("data") ?: JSONArray()
        if (data.length() >= PAGE_ROWS && toMs - fromMs > SHORTEST_PAY_WINDOW_MS) {
            // It gives no more than this at a time, nor a way to ask for the rest: each half is asked for on its own.
            val middle = fromMs + (toMs - fromMs) / 2
            return payments(fromMs, middle) + payments(middle + 1, toMs)
        }
        return (0 until data.length()).mapNotNull { parsePayment(data.getJSONObject(it)) }
    }

    private fun parsePayment(o: JSONObject): PayRecord? {
        // Paid with a bank card kept in Binance Pay: nothing left Binance, and the bank tells about it.
        if (o.optInt("walletType") in PAID_BY_CARD) return null
        val type = o.text("orderType")?.uppercase(Locale.ROOT).orEmpty()
        val amount = o.text("amount")?.toBigDecimalOrNull()?.takeIf { it.signum() != 0 } ?: return null
        val paid = amount.signum() < 0
        val coins = LinkedHashMap<String, BigDecimal>()
        val funds = o.optJSONArray("fundsDetail") ?: JSONArray()
        for (i in 0 until funds.length()) {
            val fund = funds.getJSONObject(i)
            val coin = fund.text("currency")?.uppercase(Locale.ROOT) ?: continue
            coins[coin] = (coins[coin] ?: BigDecimal.ZERO) + (fund.amount("amount") ?: continue)
        }
        if (coins.isEmpty()) coins[o.text("currency")?.uppercase(Locale.ROOT) ?: return null] = amount.abs()
        return PayRecord(
            id = o.text("transactionId") ?: return null,
            paid = paid,
            refund = !paid && (type.endsWith("_REFUND") || type.endsWith("_RF")),
            purchase = type.startsWith("PAY") && type != "PAYOUT",
            atMs = o.optLong("transactionTime").takeIf { it > 0 } ?: return null,
            coins = coins,
            with = o.optJSONObject(if (paid) "receiverInfo" else "payerInfo")?.text("name"),
        )
    }

    /** A text, or null when it is missing, empty or null. */
    private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).trim().ifEmpty { null }

    /** An amount above 0, or null. */
    private fun JSONObject.amount(name: String): BigDecimal? = text(name)?.toBigDecimalOrNull()?.abs()?.takeIf { it.signum() > 0 }

    /** "2026-12-05 16:20:45" in UTC, as milliseconds. */
    private fun utc(text: String): Long? = try {
        LocalDateTime.parse(text, APPLY_TIME).toInstant(ZoneOffset.UTC).toEpochMilli()
    } catch (e: DateTimeParseException) {
        null
    }

    /** A signed GET; a clock Binance finds too far off is learned from its own time and tried once more. */
    private fun signed(path: String, params: String = ""): String = try {
        signedOnce(path, params)
    } catch (e: ClockOff) {
        clockOffsetMs = market.serverTime() - now()
        signedOnce(path, params)
    }

    private fun signedOnce(path: String, params: String): String {
        val offset = clockOffsetMs ?: runCatching { market.serverTime() - now() }.getOrDefault(0L).also { clockOffsetMs = it }
        val query = (if (params.isEmpty()) "" else "$params&") + "recvWindow=$RECV_WINDOW&timestamp=${now() + offset}"
        return http.ask("$base$path?$query&signature=${sign(query, secret)}", mapOf("X-MBX-APIKEY" to apiKey))
    }

    companion object {
        const val BASE = "https://api.binance.com"
        private const val RECV_WINDOW = 10_000
        private const val PAGE_ROWS = 100
        private const val MOVES_ROWS = 1000
        private const val MAX_PAGES = 20

        /** The longest stretch one P2P history call may cover. */
        const val MAX_ORDER_WINDOW_MS = 30L * 24 * 60 * 60 * 1000

        /** How far back Binance keeps P2P history. */
        const val ORDER_HISTORY_MS = 180L * 24 * 60 * 60 * 1000

        /** The longest stretch one call for deposits, withdrawals or Binance Pay may cover: less than 90 days. */
        const val MAX_MOVES_WINDOW_MS = 89L * 24 * 60 * 60 * 1000

        /** More than a hundred payments in an hour are read as far as Binance gives them. */
        private const val SHORTEST_PAY_WINDOW_MS = 60L * 60 * 1000

        /** The wallets Binance Pay gives for a payment by bank card. */
        private val PAID_BY_CARD = setOf(4, 6)

        private val APPLY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

        /** HMAC-SHA256 of the query string with the secret, in hex: how Binance checks a request came from the key. */
        fun sign(query: String, secret: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(query.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }
    }
}
