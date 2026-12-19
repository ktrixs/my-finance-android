package app.myfinance.parser

import app.myfinance.parser.ParseUtils.AMOUNT
import java.math.BigDecimal

/**
 * MTN MoMo (Rwanda) alerts. Works the same whether the text came from an SMS
 * or from the SMS app's notification.
 *
 * Only successful transactions are parsed. Failed, pending and OTP messages are
 * ignored explicitly; anything else that mentions RWF but fits no template is
 * returned as [ParseResult.Unrecognized] so new formats can be reviewed.
 */
class MomoSmsParser : MessageParser {

    override fun canHandle(message: RawMessage): Boolean {
        if (message.channel == SourceChannel.EMAIL) return false
        val sender = message.sender?.lowercase().orEmpty()
        if ("m-money" in sender || "mtn" in sender || "momo" in sender) return true
        val body = message.body
        return MOMO_MARKER.containsMatchIn(body) || "RWF" in body
    }

    override fun parse(message: RawMessage, context: ParserContext): ParseResult {
        val body = ParseUtils.normalizeSpaces(message.body)

        when {
            FAILED.containsMatchIn(body) -> return ParseResult.Ignored(IgnoreReason.FAILED)
            PENDING.containsMatchIn(body) -> return ParseResult.Ignored(IgnoreReason.PENDING)
            OTP.containsMatchIn(body) -> return ParseResult.Ignored(IgnoreReason.OTP)
        }

        merchantPayment(body, context)?.let { return ParseResult.Parsed(it) }
        p2pSent(body, context)?.let { return ParseResult.Parsed(it) }
        received(body, context)?.let { return ParseResult.Parsed(it) }
        bankTransfer(body, context)?.let { return ParseResult.Parsed(it) }

        return if (LOOKS_LIKE_TRANSACTION.containsMatchIn(body)) {
            ParseResult.Unrecognized(Wallet.MOMO, body.take(80))
        } else {
            ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO)
        }
    }

    // 1. TxId:32625512151*S*Your payment of 2,000 RWF to Emmanuel 02111 was completed at
    //    2026-12-15 09:05:24. Balance: 2,865 RWF. Fee 0 RWF.*EN#
    private fun merchantPayment(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = MERCHANT.find(body) ?: return null
        val (txId, amount, counterparty, time, balance, fee) = m.destructured
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_MERCHANT_PAYMENT,
            direction = Direction.DEBIT,
            kind = TxKind.EXPENSE,
            amount = ParseUtils.amount(amount),
            currency = RWF,
            fee = ParseUtils.amount(fee),
            balanceAfter = ParseUtils.amount(balance),
            timestamp = ParseUtils.localDateTime(time, ctx.zone),
            externalId = txId,
            dedupKey = ParseUtils.idKey(Wallet.MOMO, txId),
            counterparty = counterparty.trim(),
        )
    }

    // 2. *165*S*200 RWF transferred to Silas S. (2507XXXXXXXX) at 2026-12-14 17:40:44 .Fee: 20RWF.
    //    Balance: 4865RWF.Dial *182*1*3# and send money abroad *EN#
    private fun p2pSent(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = P2P_SENT.find(body) ?: return null
        val (amountText, name, phone, time, fee, balanceText) = m.destructured
        val amount = ParseUtils.amount(amountText)
        val balance = ParseUtils.amount(balanceText)
        val timestamp = ParseUtils.localDateTime(time, ctx.zone)
        val counterparty = name.trim()
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_P2P_SENT,
            direction = Direction.DEBIT,
            kind = TxKind.EXPENSE,
            amount = amount,
            currency = RWF,
            fee = ParseUtils.amount(fee),
            balanceAfter = balance,
            timestamp = timestamp,
            externalId = null,
            dedupKey = ParseUtils.hashKey(Wallet.MOMO, timestamp, amount, counterparty, balance),
            counterparty = counterparty,
            counterpartyPhone = phone.trim().ifEmpty { null },
        )
    }

    // 3. You have received 150000 RWF from Kwizera P. (*********996) at 2026-12-14 08:18:17 .
    //    Balance:290605 RWF. FT Id: 32601756225.
    private fun received(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = RECEIVED.find(body) ?: return null
        val amountText = m.groupValues[1]
        val name = m.groupValues[2]
        val phone = m.groupValues[3]
        val time = m.groupValues[4]
        val balanceText = m.groupValues[5]
        val ftId = m.groupValues[6].ifEmpty { null }
        val amount = ParseUtils.amount(amountText)
        val balance = ParseUtils.amount(balanceText)
        val timestamp = ParseUtils.localDateTime(time, ctx.zone)
        val counterparty = name.trim()
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_RECEIVED,
            direction = Direction.CREDIT,
            kind = TxKind.INCOME,
            amount = amount,
            currency = RWF,
            fee = BigDecimal.ZERO,
            balanceAfter = balance,
            timestamp = timestamp,
            externalId = ftId,
            dedupKey = ftId?.let { ParseUtils.idKey(Wallet.MOMO, it) }
                ?: ParseUtils.hashKey(Wallet.MOMO, timestamp, amount, counterparty, balance),
            counterparty = counterparty,
            counterpartyPhone = phone.trim().ifEmpty { null },
        )
    }

    // 4. TransactionId: 32602282630 Your payment of 280000 RWF to JEAN MUGISHA at IMBANK with token
    //    and ET Id: SUCCESSFUL at 2026-12-14T08:46:32.415+02:00.Fee: 20 RWF. Balance 10585 RWF.
    private fun bankTransfer(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = BANK_TRANSFER.find(body) ?: return null
        val (txId, amount, recipient, bank, time, fee, balance) = m.destructured
        val toOwnImBank = bank.equals("IMBANK", ignoreCase = true) && ParseUtils.isOwnerName(recipient, ctx.ownerName)
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_BANK_TRANSFER,
            direction = Direction.DEBIT,
            kind = if (toOwnImBank) TxKind.INTERNAL_TRANSFER else TxKind.EXPENSE,
            amount = ParseUtils.amount(amount),
            currency = RWF,
            fee = ParseUtils.amount(fee),
            balanceAfter = ParseUtils.amount(balance),
            timestamp = ParseUtils.isoDateTime(time, ctx.zone),
            externalId = txId,
            dedupKey = ParseUtils.idKey(Wallet.MOMO, txId),
            counterparty = recipient.trim(),
            counterpartyBank = bank.uppercase(),
            counterpartyWallet = if (toOwnImBank) Wallet.IM_BANK else null,
        )
    }

    private companion object {
        const val RWF = "RWF"
        const val DATETIME = """(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})"""
        const val ISO = """(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:?\d{2})?)"""
        val OPT = RegexOption.IGNORE_CASE

        val MOMO_MARKER = Regex("""^\*\d+\*[A-Z]\*|\*EN#|MobileMoney|TxId:|FT Id""", OPT)

        val FAILED = Regex("""\b(failed|unsuccessful|declined|reversed|insufficient)\b""", OPT)
        val PENDING = Regex("""\b(pending|awaiting|approve the transaction)\b""", OPT)
        val OTP = Regex("""\b(OTP|one[- ]time (pass)?code|verification code|PIN reset)\b""", OPT)
        val LOOKS_LIKE_TRANSACTION =
            Regex("""(\d[\d,]*\s*RWF.*\b(to|from|at)\b)|\b(TxId|FT Id|TransactionId)\b""", OPT)

        val MERCHANT = Regex(
            """TxId:\s*(\d+)\s*\*S\*\s*Your payment of ($AMOUNT)\s*RWF to (.+?) was completed at $DATETIME\s*\.?""" +
                """\s*Balance:?\s*($AMOUNT)\s*RWF\.?\s*Fee:?\s*($AMOUNT)\s*RWF""",
            OPT,
        )
        val P2P_SENT = Regex(
            """($AMOUNT)\s*RWF transferred to (.+?)\s*\(([^)]*)\)\s*at $DATETIME\s*\.?""" +
                """\s*Fee:?\s*($AMOUNT)\s*RWF\.?\s*Balance:?\s*($AMOUNT)\s*RWF""",
            OPT,
        )
        val RECEIVED = Regex(
            """You have received ($AMOUNT)\s*RWF from (.+?)\s*\(([^)]*)\)\s*at $DATETIME\s*\.?""" +
                """\s*(?:New )?Balance:?\s*($AMOUNT)\s*RWF\.?(?:.*?FT Id:?\s*(\d+))?""",
            OPT,
        )
        val BANK_TRANSFER = Regex(
            """Transaction\s*Id:?\s*(\d+)\s*Your payment of ($AMOUNT)\s*RWF to (.+?) at ([A-Z0-9]+) with token""" +
                """.*?SUCCESSFUL at $ISO\.?\s*Fee:?\s*($AMOUNT)\s*RWF\.?\s*Balance:?\s*($AMOUNT)\s*RWF""",
            OPT,
        )
    }
}
