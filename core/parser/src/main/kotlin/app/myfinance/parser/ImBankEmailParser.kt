package app.myfinance.parser

import app.myfinance.parser.ParseUtils.AMOUNT
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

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
 *
 * Checked against 253 real alerts (Jun to Dec 2026). Pass the email's Date header as
 * [RawMessage.receivedAt]: it is needed for the right transaction date.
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
        val table = labelValues(doc)
        // A plain-text copy of the alert has no table: its lines are read instead.
        val fields = if (table.size >= MIN_TABLE_LABELS) table else textLabelValues(message.body) + table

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
        val asAt = BALANCE_TIME.find(text)?.groupValues?.get(1)
            ?.let { LocalTime.parse(it.padStart(5, '0'), DateTimeFormatter.ofPattern("HH:mm")) }
        val timestamp = timestampOf(message.receivedAt, asAt, valueDate, context)
            ?: return ParseResult.Unrecognized(Wallet.IM_BANK, "no date: $subject")

        val balance = (fields["current balance"] ?: fields["available balance"])
            ?.let { BALANCE_RE.find(it)?.destructured }
            ?.let { (minus, amount) -> ParseUtils.amount(amount).let { if (minus.isEmpty()) it else it.negate() } }
        val reference = fields["transaction reference"]?.let(ParseUtils::normalizeSpaces)?.ifEmpty { null }
        val amount = ParseUtils.amount(amountText)
        val description = fields["description"]?.let(ParseUtils::normalizeSpaces)?.ifEmpty { null }
        val holder = accountHolder(text)
        val meaning = describe(direction, description, context, holder)

        return ParseResult.Parsed(
            ParsedTransaction(
                wallet = Wallet.IM_BANK,
                template = Template.IMBANK_EMAIL_ALERT,
                direction = direction,
                kind = meaning.kind,
                amount = amount,
                currency = currency.uppercase(Locale.ROOT),
                fee = BigDecimal.ZERO,
                balanceAfter = balance,
                timestamp = timestamp,
                externalId = reference,
                dedupKey = reference?.let { ImBankKeys.of(it, valueDate?.toString(), direction, amount) }
                    ?: ParseUtils.hashKey(Wallet.IM_BANK, timestamp, amount, description, balance),
                counterparty = meaning.counterparty,
                counterpartyPhone = meaning.counterpartyPhone,
                counterpartyWallet = meaning.counterpartyWallet,
                linkedExternalId = meaning.linkedExternalId,
                description = description,
                accountMasked = fields["account"],
                branch = fields["branch"],
                valueDate = valueDate,
                accountHolder = holder,
            ),
        )
    }

    /**
     * The account holder's name from the greeting ("Dear MUGISHA JEAN, this alert was generated..."),
     * written surname-first. Generic greetings ("Dear Customer") give null.
     */
    private fun accountHolder(text: String): String? {
        val name = GREETING.find(text)?.groupValues?.get(1)?.let(ParseUtils::normalizeSpaces) ?: return null
        val words = name.uppercase(Locale.ROOT).split(' ')
        return name.takeIf { words.size >= 2 && words.none { it in GENERIC_GREETING_WORDS } }
    }

    /**
     * When the money moved. The "as at HH:mm" balance time is the transaction time, but its
     * date is NOT the value date: a Saturday transfer carries Monday's value date. So the date
     * comes from when the email arrived, stepping back a day if the email crossed midnight.
     * The value date is only a fallback when the arrival time is unknown.
     */
    private fun timestampOf(
        receivedAt: OffsetDateTime?,
        asAt: LocalTime?,
        valueDate: LocalDate?,
        context: ParserContext,
    ): OffsetDateTime? {
        if (receivedAt != null) {
            if (asAt == null) return receivedAt
            val received = receivedAt.atZoneSameInstant(context.zone)
            var candidate = received.toLocalDate().atTime(asAt).atZone(context.zone)
            if (candidate.isAfter(received.plusMinutes(MAX_ALERT_DELAY_AHEAD_MINUTES))) candidate = candidate.minusDays(1)
            return candidate.toOffsetDateTime()
        }
        if (valueDate == null) return null
        return (if (asAt != null) valueDate.atTime(asAt) else valueDate.atStartOfDay())
            .atZone(context.zone).toOffsetDateTime()
    }

    private data class Meaning(
        val kind: TxKind,
        val counterparty: String?,
        val counterpartyWallet: Wallet? = null,
        val linkedExternalId: String? = null,
        val counterpartyPhone: String? = null,
    )

    /**
     * Reads the Description line: transfers to and from phones and other accounts, reversals, payroll credits. A
     * transfer to or from a phone that names you (as you typed your name, or as the greeting writes it) is your own
     * money moving between I&M and your MoMo, whatever reason follows the name.
     */
    private fun describe(direction: Direction, description: String?, context: ParserContext, holder: String?): Meaning {
        fun isOwner(name: String) = listOf(context.ownerName, holder).any {
            ParseUtils.isOwnerName(name, it) || ParseUtils.startsWithOwnerName(name, it)
        }
        val plain = Meaning(if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME, description)
        if (description == null) return plain
        val yours = MOBILE_MONEY.containsMatchIn(description) && isOwner(description)
        val default = if (yours) Meaning(TxKind.INTERNAL_TRANSFER, description, Wallet.MOMO) else plain

        // A credit that gives back a failed outgoing transfer: not income.
        if (direction == Direction.CREDIT) {
            REVERSED.matchEntire(description)?.let { m ->
                val original = m.groupValues[1].trim()
                val name = EKASH_OUT.matchEntire(original)?.let { ImBankNames.withoutEmptyReason(it.groupValues[1]) }
                return Meaning(TxKind.REFUND, name ?: original.ifEmpty { null })
            }
        }

        if (direction == Direction.DEBIT) {
            EKASH_OUT.matchEntire(description)?.let { m ->
                val raw = m.groupValues[1].trim()
                val toSelf = isOwner(raw)
                return Meaning(
                    kind = if (toSelf) TxKind.INTERNAL_TRANSFER else TxKind.EXPENSE,
                    counterparty = ImBankNames.withoutEmptyReason(raw),
                    // eKash sends to a mobile money number; for the owner that is their own MoMo wallet.
                    counterpartyWallet = if (toSelf) Wallet.MOMO else null,
                )
            }
            PHONE_OUT.matchEntire(description)?.let { m ->
                return Meaning(TxKind.EXPENSE, localNumber(m.groupValues[1]), counterpartyPhone = m.groupValues[1])
            }
            ACCOUNT_OUT.matchEntire(description)?.let { m ->
                val where = if (m.groupValues[1].equals("LOCAL", ignoreCase = true)) "Account at another bank" else "Another I&M account"
                val reason = m.groupValues[2].trim().takeUnless { it.isEmpty() || ImBankNames.isEmptyReason(it) }
                return Meaning(TxKind.EXPENSE, listOfNotNull(where, reason?.lowercase(Locale.ROOT)).joinToString(": "))
            }
            return default
        }

        EKASH_IN.matchEntire(description)?.let { m ->
            val ref = m.groupValues[1]
            val name = m.groupValues[2].trim()
            val fromSelf = isOwner(name)
            val momoTxId = MOMO_TX_ID.matches(ref)
            return Meaning(
                kind = if (fromSelf) TxKind.INTERNAL_TRANSFER else TxKind.INCOME,
                counterparty = name,
                counterpartyWallet = if (fromSelf && momoTxId) Wallet.MOMO else null,
                linkedExternalId = ref,
            )
        }
        PHONE_IN.matchEntire(description)?.let { m ->
            return Meaning(
                kind = TxKind.INCOME,
                counterparty = localNumber(m.groupValues[1]),
                linkedExternalId = m.groupValues[2],
                counterpartyPhone = m.groupValues[1],
            )
        }
        PAYER_AFTER_SLASH.matchEntire(description)?.let { m ->
            return Meaning(TxKind.INCOME, m.groupValues[1].trim())
        }
        return default
    }

    /** 250780000111 as people know it: 0780000111. */
    private fun localNumber(digits: String): String = "0" + digits.takeLast(LOCAL_DIGITS)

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

    /**
     * Label -> value from an alert that came as plain text: "Amount: 2,000", "Amount   2,000" (a table
     * written out as text), or the label alone on a line with its value on the next one.
     */
    private fun textLabelValues(body: String): Map<String, String> {
        if (HTML_TAG.containsMatchIn(body)) return emptyMap()
        val lines = body.lines().map(ParseUtils::normalizeSpaces).filter { it.isNotEmpty() }
        val out = linkedMapOf<String, String>()
        for ((i, line) in lines.withIndex()) {
            if (DEBIT_BANNER.containsMatchIn(line) || CREDIT_BANNER.containsMatchIn(line)) continue
            val label = LABELS_LONGEST_FIRST.firstOrNull { startsWithLabel(line, it) } ?: continue
            val rest = line.substring(label.length).trimStart(':', ' ', '-', '=').trim()
            val value = rest.ifEmpty {
                lines.getOrNull(i + 1)?.takeIf { next -> LABELS_LONGEST_FIRST.none { startsWithLabel(next, it) } }.orEmpty()
            }
            if (value.isNotEmpty()) out.putIfAbsent(label, value)
        }
        return out
    }

    private fun startsWithLabel(line: String, label: String): Boolean =
        line.startsWith(label, ignoreCase = true) && (line.length == label.length || !line[label.length].isLetterOrDigit())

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

        /** The bank's own charges can take an account below zero: "-1,250.00". */
        val BALANCE_RE = Regex("""([-\u2212]?)\s?($AMOUNT)""")
        val CURRENCY_RE = Regex("""\b[A-Z]{3}\b""")
        val DATE_RE = Regex("""\d{2}-\d{2}-\d{4}""")
        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy")
        val KNOWN_LABELS = setOf(
            "account", "transaction reference", "branch", "description", "amount",
            "currency", "value date", "current balance", "available balance",
        )
        val INLINE_PAIR = Regex("""([A-Za-z ]+?)\s*:\s*(.+)""")
        val LABELS_LONGEST_FIRST = KNOWN_LABELS.sortedByDescending { it.length }
        val HTML_TAG = Regex("""<\s*(html|body|table|div|p|br|td|span)\b""", OPT)

        /** A layout read as a table names at least this many of the labels; fewer means it wasn't one. */
        const val MIN_TABLE_LABELS = 3

        /** "EKASH 32600000630 FROM JEAN MUGISHA" or "EKASH FTCM26335AB1CD2EF FROM ACME LTD". */
        val EKASH_IN = Regex("""EKASH\s+(\S+)\s+FROM\s+(.+)""", OPT)

        /** "MB EKASH TO ANGEL RUSARO PAY" from the phone app, "IB EKASH TO ..." from the website. */
        val EKASH_OUT = Regex("""(?:MB|IB)\s+EKASH\s+TO\s+(.+)""", OPT)

        /** "IB MTN MOMO TO 250780000111 PAYEE": to a phone by its number, before I&M had eKash. No name in it. */
        val PHONE_OUT = Regex("""(?:MB|IB)\s+\w+\s+(?:MOMO|MONEY)\s+TO\s+(\d{9,12})\b.*""", OPT)

        /** "PUSHPULL - 250780000111/28800000055": taken from a phone's MoMo into I&M, with MoMo's own number for it. */
        val PHONE_IN = Regex("""PUSHPULL\s*-\s*(\d{9,12})\s*/\s*(\d{8,})""", OPT)

        /** "IB WITHIN INM TRANSFER RENT JULY" and "000002650000 MB Local Transfer payee": to an account, and why. */
        val ACCOUNT_OUT = Regex("""(?:\d+\s+)?(?:MB|IB)\s+(WITHIN\s+INM|LOCAL)\s+TRANSFER\b(.*)""", OPT)

        /** "REVERSED : MB EKASH TO ..." */
        val REVERSED = Regex("""REVERSED\s*:\s*(.*)""", OPT)

        /** A line about money going to or coming from a phone, worded in some other way. */
        val MOBILE_MONEY = Regex("""\b(?:E-?KASH|MOMO|MOBILE\s*MONEY|WALLET)\b""", OPT)

        /** Payroll credits such as "17 261218 December 2026 Pay/ACME LTD". */
        val PAYER_AFTER_SLASH = Regex(""".+/\s*([^/]*[A-Za-z][^/]*)""")

        /** "Dear MUGISHA JEAN, this alert was generated to notify you..." */
        val GREETING = Regex("""\bDear\s+([A-Za-z][A-Za-z .'&-]{1,80}?)\s*,""", OPT)

        /** Words that make a greeting generic rather than a name. */
        val GENERIC_GREETING_WORDS = setOf("CUSTOMER", "CLIENT", "VALUED", "ESTEEMED", "SIR", "MADAM", "SIR/MADAM", "ACCOUNT", "HOLDER")

        /** MoMo transaction ids are all digits (11 so far). */
        val MOMO_TX_ID = Regex("""\d{8,}""")

        /** Digits of a Rwandan number after the 0 or the country code. */
        const val LOCAL_DIGITS = 9

        /** An alert can arrive a little before the bank's "as at" clock (clock skew). */
        const val MAX_ALERT_DELAY_AHEAD_MINUTES = 10L
    }
}
