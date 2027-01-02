package app.myfinance.parser

import java.time.Duration
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.YearMonth

/**
 * MoKash, the savings account inside MTN MoMo. It writes in Kinyarwanda, from a sender of its own, and MoMo's
 * messages tell of the same money from the other side, with the same reference.
 *
 * Read are the messages about what you save, take out and earn, each of which states what is saved afterwards.
 * Loans are left to MoMo's messages, which say what was lent and paid back. MoKash's own notices about them, its
 * offers and its answers to a balance check are ignored.
 */
class MokashSmsParser : MessageParser {

    override fun canHandle(message: RawMessage): Boolean =
        message.channel != SourceChannel.EMAIL && message.sender?.contains("mokash", ignoreCase = true) == true

    override fun parse(message: RawMessage, context: ParserContext): ParseResult {
        val body = ParseUtils.normalizeSpaces(message.body)
        val receivedAt = message.receivedAt?.atZoneSameInstant(context.zone)?.toOffsetDateTime()

        saved(body, receivedAt)?.let { return ParseResult.Parsed(it) }
        takenOut(body, receivedAt, context)?.let { return ParseResult.Parsed(it) }
        interest(body, receivedAt)?.let { return ParseResult.Parsed(it) }

        return when {
            LOAN.containsMatchIn(body) -> ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO)
            LOOKS_LIKE_TRANSACTION.containsMatchIn(body) -> ParseResult.Unrecognized(Wallet.MOKASH, body.take(80))
            RoughReading.tellsOfMoney(body) -> ParseResult.Unrecognized(Wallet.MOKASH, body.take(80), since = ParseResult.IN_OTHER_WORDS)
            else -> ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO)
        }
    }

    // 1. Y'ello. Umaze kubitsa RWF 2500 kuri Mokash kuva kuri konti yawe ya Mobile Money. Ubu ufite RWF 6180 kuri
    //    Mokash.Ref 32800000001
    //    "You have just saved": it gives no time, so the SMS's own is used.
    private fun saved(body: String, receivedAt: OffsetDateTime?): ParsedTransaction? {
        val m = SAVED.find(body) ?: return null
        val (amount, balance, reference) = m.destructured
        return move(Template.MOKASH_SAVED, Direction.CREDIT, amount, balance, receivedAt ?: return null, reference)
    }

    // 2. Y'ello. Umaze kohereza RWF 5000 kuva kuri konti Mokash tariki 12/05/2026 saa 4:20 PM. Mokash ifiteho
    //    amafaranga RWF 1180. Ref 32800000002
    //    "You have just sent": to your own MoMo, which says it received the money from you.
    private fun takenOut(body: String, receivedAt: OffsetDateTime?, ctx: ParserContext): ParsedTransaction? {
        val m = TAKEN_OUT.find(body) ?: return null
        val (amount, day, month, year, hour, minute, half, balance, reference) = m.destructured
        // Just after midnight and noon it writes "0:10 AM" and "0:30 PM".
        val hourOfDay = hour.toInt() % 12 + if (half.equals("PM", ignoreCase = true)) 12 else 0
        val stated = LocalDateTime.of(year.toInt(), month.toInt(), day.toInt(), hourOfDay, minute.toInt())
            .atZone(ctx.zone).toOffsetDateTime()
        // It leaves out the seconds. The SMS comes within seconds, so its own time tells what came first in a minute.
        val at = receivedAt?.takeIf { Duration.between(stated, it).abs() < CLOSE } ?: stated
        return move(Template.MOKASH_TAKEN_OUT, Direction.DEBIT, amount, balance, at, reference)
    }

    // 3. Mukiliya mwiza, twishimiye kubamenyesha ko kwizigamira kuri MoKash biguhesha inyungu. Uhawe inyungu ya
    //    RWF 36. Ubwizigamire bwawe ni RWF 2,336. Komeza kwizigamira tukungukire.
    private fun interest(body: String, receivedAt: OffsetDateTime?): ParsedTransaction? {
        val m = INTEREST.find(body) ?: return null
        val at = receivedAt ?: return null
        val amount = ParseUtils.amount(m.groupValues[1])
        val balance = ParseUtils.amount(m.groupValues[2])
        return ParsedTransaction(
            wallet = Wallet.MOKASH,
            template = Template.MOKASH_INTEREST,
            direction = Direction.CREDIT,
            kind = TxKind.INCOME,
            amount = amount,
            currency = RWF,
            fee = NO_FEE,
            balanceAfter = balance,
            timestamp = at,
            externalId = null,
            // It has neither a reference nor a time, and the SMS's own differs a little by how it reached the app.
            dedupKey = ParseUtils.hashKey(Wallet.MOKASH, "interest", YearMonth.from(at), amount, balance),
            description = "Interest on your savings",
        )
    }

    /** Your own money, saved from MoMo or taken out to it. MoMo's message about it has the same [reference]. */
    private fun move(template: Template, direction: Direction, amount: String, balance: String, at: OffsetDateTime, reference: String) =
        ParsedTransaction(
            wallet = Wallet.MOKASH,
            template = template,
            direction = direction,
            kind = TxKind.INTERNAL_TRANSFER,
            amount = ParseUtils.amount(amount),
            currency = RWF,
            fee = NO_FEE,
            balanceAfter = ParseUtils.amount(balance),
            timestamp = at,
            externalId = reference,
            dedupKey = ParseUtils.idKey(Wallet.MOKASH, reference),
            counterpartyWallet = Wallet.MOMO,
            linkedExternalId = reference,
        )

    private companion object {
        const val RWF = "RWF"
        val NO_FEE = 0.toBigDecimal()
        val CLOSE: Duration = Duration.ofMinutes(2)
        val OPT = RegexOption.IGNORE_CASE

        /** "RWF 1000", "RWF.1,250" or "RWF, 2000". */
        const val MONEY = """RWF\s*[.,]?\s*(${ParseUtils.AMOUNT})"""
        const val REF = """Ref\s*:?\s*(\d+)"""

        val SAVED = Regex("""Umaze kubitsa $MONEY kuri Mokash\b.*?Ubu ufite $MONEY kuri Mokash\s*\.?\s*$REF""", OPT)
        val TAKEN_OUT = Regex(
            """Umaze kohereza $MONEY kuva kuri konti (?:ya )?Mokash tariki (\d{1,2})/(\d{1,2})/(\d{4}) saa (\d{1,2}):(\d{2})\s*([AP]M)""" +
                """\s*\.?\s*Mokash ifiteho amafaranga $MONEY\s*\.?\s*$REF""",
            OPT,
        )
        val INTEREST = Regex("""Uhawe inyungu ya $MONEY\s*\.?\s*Ubwizigamire bwawe ni $MONEY""", OPT)

        /** An amount and a reference: something happened to the money. */
        val LOOKS_LIKE_TRANSACTION = Regex("""$MONEY.*?$REF""", OPT)

        /** "Inguzanyo", a loan. */
        val LOAN = Regex("""inguzanyo|\bloan\b""", OPT)
    }
}
