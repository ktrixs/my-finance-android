package app.myfinance.ingest.binance

import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import org.json.JSONException
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** How reading them went: how many new ones there were, and why some couldn't be read, in words for the screen. */
data class MovesRead(val added: Int, val error: String?)

/**
 * Puts what moves on Binance besides P2P orders in the ledger. Crypto from or to another wallet is neither spending nor
 * income: the app can't know whose wallet it is, so you can say what it was for. What you pay with Binance Pay is spending.
 * All of it is in USDT, other coins at the price of their day.
 */
class BinanceMoves(private val entries: BinanceEntries, private val prices: UsdtPrices) {
    /**
     * Reads what came from other wallets, what went to them, and Binance Pay, all from [fromMs] to [nowMs]. Each is
     * read on its own, so that one Binance doesn't give holds back nothing else.
     */
    suspend fun read(reader: BinanceReader, fromMs: Long, nowMs: Long): MovesRead {
        val stretches = BinanceSync.stretches(fromMs, nowMs, BinanceApi.MAX_MOVES_WINDOW_MS)
        var added = 0
        val unread = ArrayList<String>()
        var reason: String? = null
        suspend fun <T> readAll(what: String, some: (Long, Long) -> List<T>, save: suspend (T) -> Boolean) {
            try {
                for ((start, end) in stretches) for (one in some(start, end)) if (save(one)) added++
            } catch (e: BinanceProblem) {
                unread += what
                reason = e.message
            } catch (e: JSONException) {
                unread += what
                reason = "Binance answered in a way the app doesn't understand."
            }
        }
        readAll("deposits", reader::deposits) { save(it, nowMs) }
        readAll("withdrawals", reader::withdrawals) { save(it, nowMs) }
        readAll("Binance Pay payments", reader::payments) { save(it, nowMs) }
        return MovesRead(added, error = reason?.let { "Your ${inWords(unread)} couldn't be read. $it" })
    }

    /** Whether the ledger is different now. A coin Binance has no price for is left for a later sync. */
    suspend fun save(move: CryptoMove, nowMs: Long): Boolean {
        val key = "BINANCE:${if (move.deposit) "deposit" else "withdrawal"}:${move.id}"
        if (entries.knows(key)) return false
        val price = prices.of(move.coin, move.atMs) ?: return false
        return entries.save(
            BinanceEntry(
                template = if (move.deposit) Template.BINANCE_DEPOSIT else Template.BINANCE_WITHDRAWAL,
                direction = if (move.deposit) Direction.CREDIT else Direction.DEBIT,
                kind = TxKind.INTERNAL_TRANSFER,
                usdt = move.amount * price,
                fee = move.fee * price,
                atMs = move.atMs,
                source = SourceChannel.API,
                dedupKey = key,
                reference = move.id,
                with = move.sentTo?.let(::shortAddress),
                description = describe(move, price),
            ),
            nowMs,
        )
    }

    /** As the other [save], for Binance Pay. */
    suspend fun save(payment: PayRecord, nowMs: Long): Boolean {
        val key = "BINANCE:pay:${payment.id}:${if (payment.paid) "out" else "in"}"
        if (entries.knows(key)) return false
        val usdt = payment.coins.entries.fold(BigDecimal.ZERO) { sum, (coin, amount) ->
            sum + amount * (prices.of(coin, payment.atMs) ?: return false)
        }
        val shop = payment.purchase && (payment.paid || payment.refund)
        return entries.save(
            BinanceEntry(
                template = if (shop) Template.BINANCE_PAY_PURCHASE else Template.BINANCE_PAY_TRANSFER,
                direction = if (payment.paid) Direction.DEBIT else Direction.CREDIT,
                kind = when {
                    payment.paid -> TxKind.EXPENSE
                    payment.refund -> TxKind.REFUND
                    else -> TxKind.INCOME
                },
                usdt = usdt,
                atMs = payment.atMs,
                source = SourceChannel.API,
                dedupKey = key,
                reference = payment.id,
                with = payment.with,
                description = "Binance Pay" + payment.coins.filterKeys { it != BinanceOrders.CURRENCY }.takeIf { it.isNotEmpty() }
                    ?.let { coins -> ", " + coins.entries.joinToString(" and ") { (coin, amount) -> "${plain(amount)} $coin" } }.orEmpty(),
            ),
            nowMs,
        )
    }

    companion object {
        /** "On BSC", or "0.5 SOL on SOL, at 126.4 USDT each". */
        private fun describe(move: CryptoMove, price: BigDecimal): String? {
            val network = move.network?.let { "on $it" }
            if (move.coin == BinanceOrders.CURRENCY) return network?.replaceFirstChar(Char::uppercase)
            val each = price.round(MathContext(6, RoundingMode.HALF_UP))
            return listOfNotNull("${plain(move.amount)} ${move.coin}", network).joinToString(" ") + ", at ${plain(each)} USDT each"
        }

        /** "0x52aB…9f3C": enough to tell addresses apart; an email or a short id stays whole. */
        fun shortAddress(address: String): String =
            if (address.length <= 20 || '@' in address) address else address.take(6) + "\u2026" + address.takeLast(4)

        /** "1,234.5", without zeros at the end. */
        internal fun plain(amount: BigDecimal): String =
            DecimalFormat("#,##0.########", DecimalFormatSymbols(Locale.US)).format(amount)
    }
}
