package app.myfinance.parser

import app.myfinance.parser.ParseUtils.AMOUNT
import org.jsoup.Jsoup
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale

/** A payment with the Binance card, as Binance's email about it says. */
data class CardPayment(
    val at: OffsetDateTime,
    /** In [currency], the one the shop charged. */
    val amount: BigDecimal,
    val currency: String,
    /** The shop as the card network writes it: "STREAMLY *PREMIUM". */
    val merchant: String,
)

/**
 * Binance's email about a payment with its card.
 *
 * Subject: `Binance Card - Transaction Successful - 2026-12-05 16:20:45 (UTC)`.
 * Text: "You've paid 12.50 USD at STREAMLY *PREMIUM. If this wasn't you, please contact Customer Support right away."
 *
 * The shop charges dollars, euros or anything else, which has to be turned into USDT before it can go on the Binance
 * account. That takes a price from Binance, so this isn't one of the parsers [ParserEngine] runs.
 */
object BinanceCardEmail {
    /** Binance sends these from this address. */
    const val SENDER = "do-not-reply@ses.binance.com"

    /** What the subject of a payment that went through says; failed ones and codes have other subjects. */
    const val SUBJECT = "Transaction Successful"

    fun isPayment(sender: String?, subject: String?): Boolean =
        sender?.trim().equals(SENDER, ignoreCase = true) && subject != null && PAYMENT.containsMatchIn(ParseUtils.normalizeSpaces(subject))

    /** Null when the email doesn't say what was paid the way it is known to. [sentAt] stands in for a subject without a time. */
    fun parse(subject: String?, body: String, sentAt: OffsetDateTime): CardPayment? {
        val text = ParseUtils.normalizeSpaces(if ('<' in body) Jsoup.parse(body).text() else body)
        val found = PAID.find(text) ?: PAID_AT_END.find(text) ?: return null
        val (amount, currency, merchant) = found.destructured
        val at = TIME.find(subject.orEmpty())?.let { ParseUtils.localDateTime(it.value, ZoneOffset.UTC) } ?: sentAt
        return CardPayment(at, ParseUtils.amount(amount).takeIf { it.signum() > 0 } ?: return null, currency.uppercase(Locale.ROOT), merchant.trim())
    }

    /**
     * The shop's name without what the card network adds: "STREAMLY* STREAMLY SUB" is "STREAMLY SUB", the number of an
     * order after the name goes, and "WWW.PORTAL.EXAMPLE.COM" is "portal.example.com".
     */
    fun shopName(merchant: String): String {
        val text = ParseUtils.normalizeSpaces(merchant)
        if (isWebAddress(text)) return text.lowercase(Locale.ROOT).removePrefix("www.").trimEnd('/')
        val words = ArrayList<String>()
        for (word in text.split(' ', '*')) {
            if (word.isEmpty() || word.equals(words.lastOrNull(), ignoreCase = true)) continue
            if (words.isNotEmpty() && ORDER_NUMBER.matches(word)) continue
            words += word
        }
        return words.joinToString(" ").ifEmpty { text }
    }

    /** One word with dots in it that ends in letters: "portal.example.com". */
    fun isWebAddress(text: String): Boolean = WEB_ADDRESS.matches(text)

    private val PAYMENT = Regex("""\bBinance Card\b.*\b$SUBJECT\b""", RegexOption.IGNORE_CASE)
    private val TIME = Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}""")
    private val PAID = Regex("""\bpaid ($AMOUNT) ([A-Z]{3,5}) at (.+?)\s?\.? If this was""", RegexOption.IGNORE_CASE)

    /** The same without the question that follows it, should Binance drop that. */
    private val PAID_AT_END = Regex("""\bpaid ($AMOUNT) ([A-Z]{3,5}) at (.{2,60}?)(?:\. |\.?$)""", RegexOption.IGNORE_CASE)
    private val ORDER_NUMBER = Regex("""(?=\D*\d)[A-Za-z0-9-]{6,}""")
    private val WEB_ADDRESS = Regex("""(?:[A-Z0-9-]+\.)+[A-Z]{2,}/?""", RegexOption.IGNORE_CASE)
}
