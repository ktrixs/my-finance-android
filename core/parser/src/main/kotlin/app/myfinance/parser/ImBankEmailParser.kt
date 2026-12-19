package app.myfinance.parser

import app.myfinance.parser.ParseUtils.AMOUNT
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * I&M Bank (Rwanda) transaction alert emails.
 *
 * Subject: `IMBank RW Transaction Alert [Debit: 25,900 RWF]` (or Credit).
 * Body: an HTML table of label/value rows (Account, Transaction reference, Branch,
 * Description, Amount, Currency, Value Date, Current Balance) plus a line
 * "The balances on this account as at 19:04 are as follows:".
 *
 * Labels are matched case-insensitively and tolerate a trailing colon, extra
 * whitespace and label/value pairs laid out several to a row.
 */
class ImBankEmailParser : MessageParser {

    override fun canHandle(message: RawMessage): Boolean {
        if (message.channel != SourceChannel.EMAIL) return false
        val sender = message.sender?.lowercase(Locale.ROOT).orEmpty()
        val subject = message.subject.orEmpty()
        return "imbank" in sender || SUBJECT_BRAND.containsMatchIn(subject)
    }

    override fun parse(message: RawMessage, context: ParserContext): ParseResult {
        val subject = ParseUtils.normalizeSpaces(message.subject.orEmpty())
        val doc = Jsoup.parse(message.body)
        val text = ParseUtils.normalizeSpaces(doc.body()?.text() ?: doc.text())
        val fields = labelValues(doc)

        val subjectMatch = SUBJECT.find(subject)
        val direction = when {
            subjectMatch != null -> directionOf(subjectMatch.groupValues[1])
            DEBIT_BANNER.containsMatchIn(text) -> Direction.DEBIT
            CREDIT_BANNER.containsMatchIn(text) -> Direction.CREDIT
            else -> return ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO)
        }

        val amountText = fields["amount"]?.let { AMOUNT_RE.find(it)?.value }
            ?: subjectMatch?.groupValues?.get(2)
            ?: return ParseResult.Unrecognized(Wallet.IM_BANK, "no amount: $subject")
        val currency = fields["currency"]?.let { CURRENCY_RE.find(it)?.value }
            ?: subjectMatch?.groupValues?.get(3)
            ?: "RWF"

        val valueDate = fields["value date"]?.let { DATE_RE.find(it)?.value }
            ?.let { LocalDate.parse(it, DATE_FORMAT) }
            ?: return ParseResult.Unrecognized(Wallet.IM_BANK, "no value date: $subject")
        val time = BALANCE_TIME.find(text)?.groupValues?.get(1)
            ?.let { LocalTime.parse(it.padStart(5, '0'), DateTimeFormatter.ofPattern("HH:mm")) }
        // Without the "as at HH:mm" line, fall back to when the email arrived, then to midnight.
        val timestamp = when {
            time != null -> valueDate.atTime(time).atZone(context.zone).toOffsetDateTime()
            message.receivedAt != null -> message.receivedAt
            else -> valueDate.atStartOfDay(context.zone).toOffsetDateTime()
        }

        val balance = (fields["current balance"] ?: fields["available balance"])
            ?.let { AMOUNT_RE.find(it)?.value }
            ?.let(ParseUtils::amount)
        val reference = fields["transaction reference"]?.let(ParseUtils::normalizeSpaces)?.ifEmpty { null }
        val amount = ParseUtils.amount(amountText)
        val description = fields["description"]

        return ParseResult.Parsed(
            ParsedTransaction(
                wallet = Wallet.IM_BANK,
                template = Template.IMBANK_EMAIL_ALERT,
                direction = direction,
                kind = if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME,
                amount = amount,
                currency = currency.uppercase(Locale.ROOT),
                fee = BigDecimal.ZERO,
                balanceAfter = balance,
                timestamp = timestamp,
                externalId = reference,
                dedupKey = reference?.let { ParseUtils.idKey(Wallet.IM_BANK, it.replace(" ", "")) }
                    ?: ParseUtils.hashKey(Wallet.IM_BANK, timestamp, amount, description, balance),
                description = description,
                counterparty = description,
                accountMasked = fields["account"],
                branch = fields["branch"],
            ),
        )
    }

    /** Collects label -> value from table rows, keyed by lower-case label without colon. */
    private fun labelValues(doc: Document): Map<String, String> {
        val out = linkedMapOf<String, String>()
        for (row in doc.select("tr")) {
            val cells = row.select("> td, > th").map { ParseUtils.normalizeSpaces(it.text()) }
            var i = 0
            while (i < cells.size - 1) {
                val label = cells[i].trimEnd(':', ' ').lowercase(Locale.ROOT)
                if (label in KNOWN_LABELS) {
                    out.putIfAbsent(label, cells[i + 1].trimStart(':', ' '))
                    i += 2
                } else {
                    i += 1
                }
            }
        }
        // Fallback for layouts that put "Label: value" in one cell or paragraph.
        if (out.size < KNOWN_LABELS.size) {
            for (el in doc.select("td, p, div, span")) {
                if (el.childrenSize() > 0 && el.tagName() != "td") continue
                val t = ParseUtils.normalizeSpaces(el.text())
                val m = INLINE_PAIR.matchEntire(t) ?: continue
                val label = m.groupValues[1].lowercase(Locale.ROOT)
                if (label in KNOWN_LABELS) out.putIfAbsent(label, m.groupValues[2])
            }
        }
        return out
    }

    private fun directionOf(word: String) =
        if (word.equals("credit", ignoreCase = true)) Direction.CREDIT else Direction.DEBIT

    private companion object {
        val OPT = RegexOption.IGNORE_CASE
        val SUBJECT_BRAND = Regex("""\b(IMBank|I&M)\b""", OPT)
        val SUBJECT = Regex("""Transaction Alert\s*\[\s*(Debit|Credit)\s*:?\s*($AMOUNT)\s*([A-Z]{3})\s*]""", OPT)
        val DEBIT_BANNER = Regex("""Account Debit Notification""", OPT)
        val CREDIT_BANNER = Regex("""Account Credit Notification""", OPT)
        val BALANCE_TIME = Regex("""balances on this account as at (\d{1,2}:\d{2})""", OPT)
        val AMOUNT_RE = Regex(AMOUNT)
        val CURRENCY_RE = Regex("""\b[A-Z]{3}\b""")
        val DATE_RE = Regex("""\d{2}-\d{2}-\d{4}""")
        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy")
        val KNOWN_LABELS = setOf(
            "account", "transaction reference", "branch", "description", "amount",
            "currency", "value date", "current balance", "available balance",
        )
        val INLINE_PAIR = Regex("""([A-Za-z ]+?)\s*:\s*(.+)""")
    }
}
