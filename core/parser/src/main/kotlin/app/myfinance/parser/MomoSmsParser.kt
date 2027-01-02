package app.myfinance.parser

import app.myfinance.parser.ParseUtils.AMOUNT
import java.math.BigDecimal

/**
 * MTN MoMo (Rwanda) alerts. Works the same whether the text came from an SMS
 * or from the SMS app's notification.
 *
 * Only successful transactions are parsed. Failed, pending and OTP messages are
 * ignored explicitly; anything else that tells of money that moved but fits no
 * template is returned as [ParseResult.Unrecognized], so that it can be looked at.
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

        // Bill payments first: they share "Your payment of ... to ..." with merchant payments.
        billPayment(body, context)?.let { return ParseResult.Parsed(it) }
        merchantPayment(body, context)?.let { return ParseResult.Parsed(it) }
        requestToPay(body, context)?.let { return ParseResult.Parsed(it) }
        p2pSent(body, context)?.let { return ParseResult.Parsed(it) }
        received(body, context)?.let { return ParseResult.Parsed(it) }
        receivedWithSenderInfo(body, context)?.let { return ParseResult.Parsed(it) }
        bankTransfer(body, context)?.let { return ParseResult.Parsed(it) }
        cashOut(body, context)?.let { return ParseResult.Parsed(it) }
        bankDeposit(body, context)?.let { return ParseResult.Parsed(it) }
        overdraftUsed(body, context)?.let { return ParseResult.Parsed(it) }
        overdraftRepaid(body, context)?.let { return ParseResult.Parsed(it) }

        return when {
            LOOKS_LIKE_TRANSACTION.containsMatchIn(body) -> ParseResult.Unrecognized(Wallet.MOMO, body.take(80))
            !NOTICE.containsMatchIn(body) && RoughReading.tellsOfMoney(body) ->
                ParseResult.Unrecognized(Wallet.MOMO, body.take(80), since = ParseResult.IN_OTHER_WORDS)
            else -> ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO)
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
    //    Until May 2026 it read ".Fee : 100 RWF. Balance: 5000 RWF. *EN#", with a space before the colon
    //    and the full phone number.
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
    //    Until Dec 2026 money from a bank, a card or a payout also came in this layout, with a
    //    "Message from sender: Sender:JEAN MUGISHA,AcctId:...,FSPId:010,FSP:IM Bank." (or "Card offload.",
    //    or "Withdrawal.") before the balance.
    private fun received(body: String, ctx: ParserContext): ParsedTransaction? =
        RECEIVED.find(body)?.let { credit(Template.MOMO_RECEIVED, it, ctx) }

    // 4. TransactionId: 32600000630 Your payment of 280000 RWF to JEAN MUGISHA at IMBANK with token
    //    and ET Id: SUCCESSFUL at 2026-12-14T08:46:32.415+02:00.Fee: 20 RWF. Balance 10585 RWF.
    //    The bank can take several words ("at EQUITY BANK", "at BANK OF KIGALI") or be left out, and
    //    ", Additional Fee: 20 RWF for SMS and USSD" can follow the fee; it is added to it.
    private fun bankTransfer(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = BANK_TRANSFER.find(body) ?: return null
        val (txId, amount, recipient, bankName, time, fee, extraFee, balance) = m.destructured
        val bank = bankName.trim().ifEmpty { null }?.let(::bankCode)
        val toSelf = ParseUtils.isOwnerName(recipient, ctx.ownerName)
        // Your own name at I&M, or with no bank named, is your own money moving; the I&M credit that
        // names this TransactionId confirms it. Your name at another bank stays an expense, since that
        // account isn't tracked.
        val internal = toSelf && (bank == null || bank == IMBANK)
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_BANK_TRANSFER,
            direction = Direction.DEBIT,
            kind = if (internal) TxKind.INTERNAL_TRANSFER else TxKind.EXPENSE,
            amount = ParseUtils.amount(amount),
            currency = RWF,
            fee = ParseUtils.amount(fee) + (extraFee.ifEmpty { null }?.let(ParseUtils::amount) ?: BigDecimal.ZERO),
            balanceAfter = ParseUtils.amount(balance),
            timestamp = ParseUtils.isoDateTime(time, ctx.zone),
            externalId = txId,
            dedupKey = ParseUtils.idKey(Wallet.MOMO, txId),
            counterparty = recipient.trim(),
            counterpartyBank = bank,
            counterpartyWallet = if (toSelf && bank == IMBANK) Wallet.IM_BANK else null,
        )
    }

    // 5. You have received 50000 RWF from JEAN MUGISHA (*********915) on your mobile money account at
    //    2026-12-19 11:07:34. Message from Sender:JEAN MUGISHA,AcctId:XXXXXXXX002,FSP:IM Bank.
    //    Your new balance:32446 RWF. Financial Transaction Id: 32720526251.
    //    The phone number can be missing, and a payout reads "Message from Withdrawal." with no "Sender:".
    private fun receivedWithSenderInfo(body: String, ctx: ParserContext): ParsedTransaction? =
        RECEIVED_WITH_SENDER_INFO.find(body)?.let { credit(Template.MOMO_RECEIVED_WITH_SENDER_INFO, it, ctx) }

    /** Both "You have received" layouts capture amount, name, phone, time, sender's message, balance and id. */
    private fun credit(template: Template, m: MatchResult, ctx: ParserContext): ParsedTransaction {
        val amount = ParseUtils.amount(m.groupValues[1])
        val counterparty = m.groupValues[2].trim()
        val phone = m.groupValues[3].trim().ifEmpty { null }
        val timestamp = ParseUtils.localDateTime(m.groupValues[4], ctx.zone)
        val senderInfo = m.groupValues[5].trim().ifEmpty { null }
        val balance = ParseUtils.amount(m.groupValues[6])
        val ftId = m.groupValues[7].ifEmpty { null }
        // "FSP" is the financial service provider the money came from, e.g. "IM Bank".
        val bank = senderInfo?.let { FSP.find(it)?.groupValues?.get(1) }?.let(::bankCode)
        val fromSelf = ParseUtils.isOwnerName(counterparty, ctx.ownerName)
        // "Message from sender: Card offload." is what was left on MoMo's virtual Visa card coming back.
        // Purchases made with the card never reach the SMS inbox, so its top-ups (a "*164*" request by
        // MOBILE MONEY RWANDA Limited) count as spending and an offload gives part of that back.
        val cardOffload = senderInfo?.let { CARD_OFFLOAD.containsMatchIn(it) } == true
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = template,
            direction = Direction.CREDIT,
            // Your own money arriving from your own account is a transfer, never income.
            kind = when {
                fromSelf -> TxKind.INTERNAL_TRANSFER
                cardOffload -> TxKind.REFUND
                else -> TxKind.INCOME
            },
            amount = amount,
            currency = RWF,
            fee = BigDecimal.ZERO,
            balanceAfter = balance,
            timestamp = timestamp,
            externalId = ftId,
            dedupKey = ftId?.let { ParseUtils.idKey(Wallet.MOMO, it) }
                ?: ParseUtils.hashKey(Wallet.MOMO, timestamp, amount, counterparty, balance),
            counterparty = counterparty,
            counterpartyPhone = phone,
            counterpartyBank = bank,
            counterpartyWallet = if (fromSelf && bank == IMBANK) Wallet.IM_BANK else null,
            description = senderInfo,
        )
    }

    // 11. *113*R*A bank deposit of 50000 RWF has been added to your mobile money account at 2026-07-13 12:44:34.
    //     Your NEW BALANCE :72556 RWF. payee.Thank you for using MTN MobileMoney.*EN#
    //     MoMo's wording until mid-2026 for money pushed in from a bank account (the "R" here is not a
    //     failure). It names no sender, so it is taken as your own money moving; matching it with the
    //     bank's debit tells which account.
    private fun bankDeposit(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = BANK_DEPOSIT.find(body) ?: return null
        val amount = ParseUtils.amount(m.groupValues[1])
        val timestamp = ParseUtils.localDateTime(m.groupValues[2], ctx.zone)
        val balance = ParseUtils.amount(m.groupValues[3])
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_BANK_DEPOSIT,
            direction = Direction.CREDIT,
            kind = TxKind.INTERNAL_TRANSFER,
            amount = amount,
            currency = RWF,
            fee = BigDecimal.ZERO,
            balanceAfter = balance,
            timestamp = timestamp,
            externalId = null,
            dedupKey = ParseUtils.hashKey(Wallet.MOMO, timestamp, amount, "bank deposit", balance),
        )
    }

    // 6. You have via agent: JOHN DOE - (*********160), withdrawn 30000 RWF at 2026-10-16 14:25:24
    //    Balance: 7733 RWF. Fee: 600 RWF. FT Id: 31272312594.
    private fun cashOut(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = CASH_OUT.find(body) ?: return null
        val agent = m.groupValues[1].trim()
        val amount = ParseUtils.amount(m.groupValues[3])
        val timestamp = ParseUtils.localDateTime(m.groupValues[4], ctx.zone)
        val balance = ParseUtils.amount(m.groupValues[5])
        val ftId = m.groupValues[7].ifEmpty { null }
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_CASH_OUT,
            direction = Direction.DEBIT,
            // Cash leaves the tracked wallets. The app may later turn it into a Binance P2P deposit
            // when the agent is one the user marked as their Binance P2P agent.
            kind = TxKind.EXPENSE,
            amount = amount,
            currency = RWF,
            fee = ParseUtils.amount(m.groupValues[6]),
            balanceAfter = balance,
            timestamp = timestamp,
            externalId = ftId,
            dedupKey = ftId?.let { ParseUtils.idKey(Wallet.MOMO, it) }
                ?: ParseUtils.hashKey(Wallet.MOMO, timestamp, amount, agent, balance),
            counterparty = agent,
            counterpartyPhone = m.groupValues[2].trim().ifEmpty { null },
        )
    }

    // 7. *162*TxId:29081636204*S*Your payment of 600 RWF to MTN Cash Power with token 12345-67890-...
    //    and ET Id: ... was completed at 2026-07-09 14:00:46. Fee 0 RWF. Balance: 0 RWF .
    //    Message: - Electricity units: 1.4kwH.. *EN#
    //    Same layout for Airtime and Canalplus, with an empty token.
    private fun billPayment(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = BILL.find(body) ?: return null
        val txId = m.groupValues[1]
        val tail = m.groupValues[7]
        val fee = FEE_IN.find(tail)?.groupValues?.get(1)?.let(ParseUtils::amount) ?: BigDecimal.ZERO
        val balance = BALANCE_IN.find(tail)?.groupValues?.get(1)?.let(ParseUtils::amount)
        // "- Electricity units: 1.4kwH.." -> "Electricity units: 1.4kwH"; "- -." -> nothing.
        val details = MESSAGE_IN.find(tail)?.groupValues?.get(1)?.trim('-', ' ', '.')?.ifEmpty { null }
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_BILL_PAYMENT,
            direction = Direction.DEBIT,
            kind = TxKind.EXPENSE,
            amount = ParseUtils.amount(m.groupValues[2]),
            currency = RWF,
            fee = fee,
            balanceAfter = balance,
            timestamp = ParseUtils.localDateTime(m.groupValues[6], ctx.zone),
            externalId = txId,
            dedupKey = ParseUtils.idKey(Wallet.MOMO, txId),
            counterparty = m.groupValues[3].trim(),
            description = details,
            token = m.groupValues[4].trim().ifEmpty { null },
        )
    }

    // 8. You have used 1600 RWF on FRI:1234567/MM with access fee 52 RWF on 2026-12-19 02:02:52 from MoMoAdvance.
    //    Your available overdraft balance is 13090 RWF. Financial transaction id: 32714854448.
    //    Arrives in the same second as a payment bigger than the wallet balance (that payment's SMS shows
    //    "Balance: 0RWF"); the amount used is the payment plus its fee.
    private fun overdraftUsed(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = ADVANCE_USED.find(body) ?: return null
        val amount = ParseUtils.amount(m.groupValues[1])
        val accessFee = ParseUtils.amount(m.groupValues[2])
        val timestamp = ParseUtils.localDateTime(m.groupValues[3], ctx.zone)
        val available = ParseUtils.amount(m.groupValues[4])
        val ftId = m.groupValues[5].ifEmpty { null }
        return ParsedTransaction(
            wallet = Wallet.MOMO_ADVANCE,
            template = Template.MOMO_ADVANCE_USED,
            // Money leaves the overdraft for the MoMo wallet, and the access fee adds to what you owe.
            direction = Direction.DEBIT,
            kind = TxKind.INTERNAL_TRANSFER,
            amount = amount,
            currency = RWF,
            fee = accessFee,
            // The message states what is still available, not what you owe.
            balanceAfter = null,
            timestamp = timestamp,
            externalId = ftId,
            dedupKey = ftId?.let { ParseUtils.idKey(Wallet.MOMO_ADVANCE, it) }
                ?: ParseUtils.hashKey(Wallet.MOMO_ADVANCE, timestamp, amount, accessFee, available),
            counterpartyWallet = Wallet.MOMO,
            overdraftAvailable = available,
        )
    }

    // 9. The amount 17554 RWF has been repaid from your account FRI:1234567/MM on 2026-12-19 11:07:34.
    //    Financial transaction id: 32720526251.
    //    MoMoAdvance takes its money back out of the next money you receive. This message comes in the
    //    same second as that credit's own SMS and carries the same transaction id.
    private fun overdraftRepaid(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = ADVANCE_REPAID.find(body) ?: return null
        val amount = ParseUtils.amount(m.groupValues[1])
        val timestamp = ParseUtils.localDateTime(m.groupValues[2], ctx.zone)
        val ftId = m.groupValues[3].ifEmpty { null }
        return ParsedTransaction(
            wallet = Wallet.MOMO_ADVANCE,
            template = Template.MOMO_ADVANCE_REPAID,
            direction = Direction.CREDIT,
            kind = TxKind.INTERNAL_TRANSFER,
            amount = amount,
            currency = RWF,
            fee = BigDecimal.ZERO,
            balanceAfter = null,
            timestamp = timestamp,
            externalId = ftId,
            // The MOMO_ADVANCE prefix keeps this apart from the credit's "MOMO:id:" key with the same id.
            dedupKey = ftId?.let { ParseUtils.idKey(Wallet.MOMO_ADVANCE, it) }
                ?: ParseUtils.hashKey(Wallet.MOMO_ADVANCE, timestamp, amount),
            counterpartyWallet = Wallet.MOMO,
            linkedExternalId = ftId,
        )
    }

    // 10. *164*S*Y'ello, A transaction of 10000 RWF by FIDOTECH RWANDA Ltd was completed at 2026-12-19 11:08:09.
    //     Balance:22446 RWF. Fee  0 RWF. FT Id: 32720531954. ET Id: b2p01ma6rx....*EN#
    //     A payment the merchant (or its payment gateway) asked for and you approved on your phone.
    private fun requestToPay(body: String, ctx: ParserContext): ParsedTransaction? {
        val m = REQUEST_TO_PAY.find(body) ?: return null
        val amount = ParseUtils.amount(m.groupValues[1])
        val merchant = m.groupValues[2].trim()
        val timestamp = ParseUtils.localDateTime(m.groupValues[3], ctx.zone)
        val balance = ParseUtils.amount(m.groupValues[4])
        val ftId = m.groupValues[6].ifEmpty { null }
        return ParsedTransaction(
            wallet = Wallet.MOMO,
            template = Template.MOMO_REQUEST_TO_PAY,
            direction = Direction.DEBIT,
            kind = TxKind.EXPENSE,
            amount = amount,
            currency = RWF,
            fee = ParseUtils.amount(m.groupValues[5]),
            balanceAfter = balance,
            timestamp = timestamp,
            externalId = ftId,
            dedupKey = ftId?.let { ParseUtils.idKey(Wallet.MOMO, it) }
                ?: ParseUtils.hashKey(Wallet.MOMO, timestamp, amount, merchant, balance),
            counterparty = merchant,
        )
    }

    /** "IM Bank", "I&M Bank" -> "IMBANK", the code MoMo uses in its own bank-transfer messages. */
    private fun bankCode(name: String): String = name.uppercase().filter { it.isLetterOrDigit() }

    private companion object {
        const val RWF = "RWF"
        const val IMBANK = "IMBANK"
        const val DATETIME = """(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})"""
        const val ISO = """(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:?\d{2})?)"""
        val OPT = RegexOption.IGNORE_CASE

        /** A stated balance: can be negative ("Balance: -1020RWF") or come without "RWF" ("Balance: 0."). */
        const val BALANCE = """(-?$AMOUNT)\s*(?:RWF)?"""

        val MOMO_MARKER = Regex("""^\*\d+\*[A-Z]\*|\*EN#|MobileMoney|TxId:|FT Id""", OPT)

        val FAILED = Regex("""\b(failed|unsuccessful|declined|insufficient)\b""", OPT)
        val PENDING = Regex("""\b(pending|awaiting|approve the transaction)\b""", OPT)
        val OTP = Regex("""\b(OTP|one[- ]time (pass)?code|verification code|PIN reset)\b""", OPT)
        val LOOKS_LIKE_TRANSACTION =
            Regex("""(\d[\d,]*\s*RWF.*\b(to|from|at)\b)|\b(TxId|FT Id|TransactionId)\b""", OPT)

        /** "Limit for your overdraft ... from MoMoAdvance has been UPDATED to 25000 RWF on 2026-10-02 09:00:00": nothing moved. */
        val NOTICE = Regex("""\b(limit for your|has been updated to|successfully activated)\b""", OPT)

        val MERCHANT = Regex(
            """TxId:\s*(\d+)\s*\*S\*\s*Your payment of ($AMOUNT)\s*RWF to (.+?) was completed at $DATETIME\s*\.?""" +
                """\s*Balance\s*:?\s*$BALANCE\.?\s*Fee\s*:?\s*($AMOUNT)\s*RWF""",
            OPT,
        )
        val REQUEST_TO_PAY = Regex(
            """A transaction of ($AMOUNT)\s*RWF by (.+?) was completed at $DATETIME\s*\.?""" +
                """\s*Balance\s*:?\s*$BALANCE\.?\s*Fee\s*:?\s*($AMOUNT)\s*RWF\.?(?:\s*FT Id:?\s*(\d+))?""",
            OPT,
        )
        val P2P_SENT = Regex(
            """($AMOUNT)\s*RWF transferred to (.+?)\s*\(([^)]*)\)\s*at $DATETIME\s*\.?""" +
                """\s*Fee\s*:?\s*($AMOUNT)\s*RWF\.?\s*Balance\s*:?\s*$BALANCE""",
            OPT,
        )
        val RECEIVED = Regex(
            """You have received ($AMOUNT)\s*RWF from (.+?)\s*\(([^)]*)\)\s*at $DATETIME\s*\.?""" +
                """\s*(?:Message from(?: sender)?:?\s*(.*?)\s*\.?\s*)?(?:Your )?(?:New )?Balance\s*:?\s*$BALANCE\.?""" +
                """(?:.*?(?:Financial Transaction Id|FT Id):?\s*(\d+))?""",
            OPT,
        )
        val RECEIVED_WITH_SENDER_INFO = Regex(
            """You have received ($AMOUNT)\s*RWF from (.+?)\s*(?:\(([^)]*)\)\s*)?on your mobile money account at $DATETIME\s*\.?""" +
                """\s*(?:Message from(?: Sender)?:?\s*(.*?)\s*\.?\s*)?(?:Your )?(?:new )?balance\s*:?\s*$BALANCE\.?""" +
                """(?:.*?(?:Financial Transaction Id|FT Id):?\s*(\d+))?""",
            OPT,
        )
        val FSP = Regex("""FSP:\s*([^,.]+)""", OPT)
        val CARD_OFFLOAD = Regex("""\bcard offload\b""", OPT)
        val BILL = Regex(
            """TxId:\s*(\d+)\s*\*S\*\s*Your payment of ($AMOUNT)\s*RWF to (.+?) with token\s*(.*?)\s*and ET Id:\s*(.*?)""" +
                """\s*was completed at $DATETIME(.*)""",
            OPT,
        )
        val FEE_IN = Regex("""Fee\s*:?\s*($AMOUNT)\s*RWF""", OPT)
        val BALANCE_IN = Regex("""Balance\s*:?\s*$BALANCE""", OPT)
        val MESSAGE_IN = Regex("""Message:\s*(.*?)\s*(?:\*EN#|$)""", OPT)
        val CASH_OUT = Regex(
            """You have via agent:?\s*(.+?)\s*-?\s*\(([^)]*)\)\s*,?\s*withdrawn ($AMOUNT)\s*RWF at $DATETIME\s*\.?""" +
                """\s*Balance\s*:?\s*$BALANCE\.?\s*Fee\s*:?\s*($AMOUNT)\s*RWF\.?(?:\s*FT Id:?\s*(\d+))?""",
            OPT,
        )
        val ADVANCE_USED = Regex(
            """You have used ($AMOUNT)\s*RWF on \S+\s+with (?:an )?access fee:?\s*($AMOUNT)\s*RWF on $DATETIME\s*""" +
                """from MoMo\s*Advance\.?\s*Your available overdraft balance is:?\s*($AMOUNT)\s*RWF\.?""" +
                """(?:.*?(?:Financial transaction id|FT Id):?\s*(\d+))?""",
            OPT,
        )
        val ADVANCE_REPAID = Regex(
            """The amount (?:of )?($AMOUNT)\s*RWF has been repaid from your account\s*\S*\s*on $DATETIME\s*\.?""" +
                """(?:.*?(?:Financial transaction id|FT Id):?\s*(\d+))?""",
            OPT,
        )
        val BANK_TRANSFER = Regex(
            """Transaction\s*Id:?\s*(\d+)\s*Your payment of ($AMOUNT)\s*RWF to (.+?)(?: at ([A-Z][A-Z0-9 &.'-]*?))? with token""" +
                """.*?SUCCESSFUL at $ISO\.?\s*Fee\s*:?\s*($AMOUNT)\s*RWF\s*,?\s*(?:Additional Fee\s*:?\s*($AMOUNT)\s*RWF[^.]*)?""" +
                """\.?\s*Balance\s*:?\s*$BALANCE""",
            OPT,
        )
        val BANK_DEPOSIT = Regex(
            """A bank deposit of ($AMOUNT)\s*RWF has been added to your mobile money account at $DATETIME\s*\.?""" +
                """\s*(?:Your )?(?:new )?balance\s*:?\s*$BALANCE""",
            OPT,
        )
    }
}
