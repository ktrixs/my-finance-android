package app.myfinance.ingest.binance

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode

/** What a market closed at on a day. [BinanceMarket] asks Binance; tests answer themselves. */
fun interface DailyPrices {
    /**
     * The last price of [symbol], such as "EURUSDT", on the day that began at [dayMs] in UTC; on a day that isn't over,
     * the price now. Null when Binance has no such market. Throws [BinanceProblem] when Binance can't be asked.
     */
    fun close(symbol: String, dayMs: Long): BigDecimal?
}

/** What Binance tells anyone, without a key: its prices and its clock. */
class BinanceMarket(private val http: Http = UrlHttp, private val base: String = BinanceApi.BASE) : DailyPrices {
    override fun close(symbol: String, dayMs: Long): BigDecimal? {
        val body = try {
            http.ask("$base/api/v3/klines?symbol=$symbol&interval=1d&startTime=$dayMs&limit=1")
        } catch (e: NoSuchMarket) {
            return null
        }
        // [[opened at, open, high, low, close, ...]]; for a day before the market opened, its first day.
        val day = JSONArray(body).optJSONArray(0)?.takeIf { it.getLong(0) < dayMs + DAY_MS } ?: return null
        return day.getString(4).toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
    }

    /** What 1 BTC costs in USDT now. */
    fun btcPriceInUsdt(): BigDecimal = JSONObject(http.ask("$base/api/v3/ticker/price?symbol=BTCUSDT")).getString("price").toBigDecimal()

    fun serverTime(): Long = JSONObject(http.ask("$base/api/v3/time")).getLong("serverTime")

    companion object {
        internal const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/**
 * What coins and currencies were worth in USDT when they moved, at the closing price of that day. A dollar counts as one
 * USDT. Each price is asked for once.
 */
class UsdtPrices(private val daily: DailyPrices) {
    private val known = HashMap<Pair<String, Long>, BigDecimal?>()

    /** How many USDT 1 [unit] was at [atMs]; null when Binance has no price for it. */
    fun of(unit: String, atMs: Long): BigDecimal? {
        if (unit in DOLLARS) return BigDecimal.ONE
        if (!UNIT.matches(unit)) return null
        val day = Math.floorDiv(atMs, BinanceMarket.DAY_MS) * BinanceMarket.DAY_MS
        val key = unit to day
        if (key !in known) {
            // Most are sold for USDT; for some currencies, USDT is what is sold.
            known[key] = daily.close(unit + USDT, day)
                ?: daily.close(USDT + unit, day)?.let { BigDecimal.ONE.divide(it, DIGITS, RoundingMode.HALF_UP) }
        }
        return known[key]
    }

    private companion object {
        const val USDT = "USDT"
        const val DIGITS = 12
        val DOLLARS = setOf(USDT, "USD")
        val UNIT = Regex("[A-Z0-9]{2,12}")
    }
}

/** The phone's clock is too far off for Binance. */
internal class ClockOff : Exception()

/** Binance doesn't trade this against that. */
internal class NoSuchMarket : Exception()

/** The body of a GET that worked. Anything else is thrown as a [BinanceProblem] in words for the screen, or as one of the two above. */
internal fun Http.ask(url: String, headers: Map<String, String> = emptyMap()): String {
    val result = try {
        get(url, headers)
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
        code == UNKNOWN_SYMBOL -> NoSuchMarket()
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

private const val TIMESTAMP_OUTSIDE_WINDOW = -1021
private const val UNKNOWN_SYMBOL = -1121

/** Bad key, wrong secret (signature), or a key not allowed this call. */
private val KEY_REFUSED = setOf(-2008, -2014, -2015, -1022)
