package app.myfinance.parser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * Cases taken from 253 real I&M alerts (Jun to Dec 2026), rebuilt with made-up names,
 * accounts and amounts in the real layout. The owner is "Jean Mugisha"; the bank's
 * greeting writes the name surname-first, as it does for real accounts.
 */
class ImBankRealAlertTest {

    private val engine = ParserEngine.default()
    private val ctx = ParserContext(ownerName = "Jean Mugisha")

    private data class Alert(
        val banner: String,
        val description: String,
        val amount: String,
        val valueDate: String,
        val asAt: String,
        val balance: String,
        val reference: String = "2010 / 0220417",
        val currency: String = "RWF",
        val layout: String = "alert_layout_2026_12.html",
    )

    private fun html(a: Alert): String {
        val template = requireNotNull(javaClass.getResource("/fixtures/imbank/${a.layout}")).readText()
        return mapOf(
            "BANNER" to a.banner,
            "GREETING_NAME" to "MUGISHA JEAN",
            "ACCOUNT" to "1234*****56",
            "REFERENCE" to a.reference,
            "BRANCH" to "KIGALI HQ",
            "DESCRIPTION" to a.description,
            "AMOUNT" to a.amount,
            "CURRENCY" to a.currency,
            "VALUE_DATE" to a.valueDate,
            "AS_AT" to a.asAt,
            "BALANCE" to a.balance,
        ).entries.fold(template) { acc, (k, v) -> acc.replace("{{$k}}", v) }
    }

    private fun parse(a: Alert, receivedAt: String?, context: ParserContext = ctx): ParsedTransaction {
        val message = RawMessage(
            channel = SourceChannel.EMAIL,
            body = html(a),
            sender = "iMbanking@imbank.co.rw",
            subject = "IMBank RW Transaction Alert [${a.banner}: ${a.amount} ${a.currency}]",
            receivedAt = receivedAt?.let(OffsetDateTime::parse),
        )
        val result = engine.parse(message, context)
        return assertInstanceOf(ParseResult.Parsed::class.java, result, "result was $result").transaction
    }

    private fun bd(v: String) = BigDecimal(v)

    @Test
    fun `weekend transfer uses the arrival date, not the later value date`() {
        // Saturday 11:07; the bank gives Monday's value date.
        val tx = parse(
            Alert("Debit", "MB EKASH TO JEAN MUGISHA PFZ", "50,000", "21-12-2026", "11:07", "954,955"),
            receivedAt = "2026-12-19T09:08:19Z",
        )
        assertEquals(OffsetDateTime.parse("2026-12-19T11:07+02:00"), tx.timestamp)
        assertEquals(LocalDate.of(2026, 12, 21), tx.valueDate)
        assertEquals(0, bd("50000").compareTo(tx.amount))
        assertEquals(0, bd("954955").compareTo(tx.balanceAfter))
    }

    @Test
    fun `eKash to own name is a transfer to MoMo`() {
        val tx = parse(
            Alert("Debit", "MB EKASH TO JEAN MUGISHA PFZ", "50,000", "21-12-2026", "11:07", "954,955"),
            receivedAt = "2026-12-19T09:08:19Z",
        )
        assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
        assertEquals(Wallet.MOMO, tx.counterpartyWallet)
        assertEquals("JEAN MUGISHA", tx.counterparty)
    }

    @Test
    fun `eKash to own MoMo and the MoMo credit describe the same transfer`() {
        // Real pair from 2026-12-19 (names changed): I&M debit at 11:07, MoMo credit at 11:07:34.
        // No id is shared, so the app links them by amount and time.
        val bank = parse(
            Alert("Debit", "MB EKASH TO JEAN MUGISHA PFZ", "50,000", "21-12-2026", "11:07", "954,955"),
            receivedAt = "2026-12-19T09:08:19Z",
        )
        val momo = (
            engine.parse(
                RawMessage(
                    SourceChannel.SMS,
                    "You have received 50000 RWF from JEAN MUGISHA (*********915) on your mobile money account at " +
                        "2026-12-19 11:07:34. Message from Sender:JEAN MUGISHA,AcctId:XXXXXXXX002,FSP:IM Bank. " +
                        "Your new balance:32446 RWF. Financial Transaction Id: 32720526251.",
                ),
                ctx,
            ) as ParseResult.Parsed
            ).transaction
        assertEquals(TxKind.INTERNAL_TRANSFER, bank.kind)
        assertEquals(TxKind.INTERNAL_TRANSFER, momo.kind)
        assertEquals(Wallet.MOMO, bank.counterpartyWallet)
        assertEquals(Wallet.IM_BANK, momo.counterpartyWallet)
        assertEquals(0, bank.amount.compareTo(momo.amount))
        assertEquals(true, java.time.Duration.between(bank.timestamp, momo.timestamp).abs().toMinutes() < 30)
    }

    @Test
    fun `eKash to someone else is an expense with the code stripped from the name`() {
        val tx = parse(
            Alert("Debit", "MB EKASH TO ANGEL RUSARO PAY", "30,000", "14-12-2026", "16:18", "196,015"),
            receivedAt = "2026-12-14T14:19:02Z",
        )
        assertEquals(TxKind.EXPENSE, tx.kind)
        assertEquals("ANGEL RUSARO", tx.counterparty)
        assertEquals("MB EKASH TO ANGEL RUSARO PAY", tx.description)
        assertNull(tx.counterpartyWallet)
    }

    @Test
    fun `credit from own MoMo carries the MoMo TxId for exact matching`() {
        val tx = parse(
            Alert("Credit", "EKASH 32600000630 FROM JEAN MUGISHA", "280,000", "14-12-2026", "08:46", "291,300"),
            receivedAt = "2026-12-14T06:47:11Z",
        )
        assertEquals(Direction.CREDIT, tx.direction)
        assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
        assertEquals(Wallet.MOMO, tx.counterpartyWallet)
        assertEquals("32600000630", tx.linkedExternalId)
        assertEquals(OffsetDateTime.parse("2026-12-14T08:46+02:00"), tx.timestamp)

        // The MoMo side of the same transfer has that id as its own TxId.
        val momo = engine.parse(
            RawMessage(
                SourceChannel.SMS,
                "TransactionId: 32600000630 Your payment of 280000 RWF to JEAN MUGISHA at IMBANK with token and ET Id: " +
                    "SUCCESSFUL at 2026-12-14T08:46:32.415+02:00.Fee: 20 RWF. Balance 10585 RWF.",
            ),
            ctx,
        ) as ParseResult.Parsed
        assertEquals(momo.transaction.externalId, tx.linkedExternalId)
    }

    @Test
    fun `credit from another person is income`() {
        val tx = parse(
            Alert("Credit", "EKASH 32189810937 FROM ALICE UWASE", "1,000", "26-11-2026", "08:43", "2,045"),
            receivedAt = "2026-11-26T06:44:12Z",
        )
        assertEquals(TxKind.INCOME, tx.kind)
        assertEquals("ALICE UWASE", tx.counterparty)
        assertEquals("32189810937", tx.linkedExternalId)
        assertNull(tx.counterpartyWallet)
    }

    @Test
    fun `credit through eKash from another bank is income from the payer`() {
        val tx = parse(
            Alert("Credit", "EKASH FTCM26335AB1CD2EF FROM ACME LTD", "1,200,000", "01-12-2026", "13:32", "1,203,410"),
            receivedAt = "2026-12-01T11:33:20Z",
        )
        assertEquals(TxKind.INCOME, tx.kind)
        assertEquals("ACME LTD", tx.counterparty)
        assertEquals("FTCM26335AB1CD2EF", tx.linkedExternalId)
    }

    @Test
    fun `payroll credit names the employer after the slash`() {
        val tx = parse(
            Alert(
                "Credit", "17 261218 December 2026 Pay/ACME LTD", "1,200,000", "18-12-2026", "12:09", "1,204,995",
                reference = "2099 / S800117",
            ),
            receivedAt = "2026-12-18T10:10:19Z",
        )
        assertEquals(TxKind.INCOME, tx.kind)
        assertEquals("ACME LTD", tx.counterparty)
        assertEquals("2099 / S800117", tx.externalId)
        assertEquals("IM_BANK:id:2099/S800117:2026-12-18:C:1200000", tx.dedupKey)
    }

    @Test
    fun `a payment and its charge share a reference, and both are kept`() {
        val payment = parse(
            Alert("Debit", "MB MTN MOMO TO 250780000111 PAYEE", "45,000", "03-08-2026", "15:20", "220,400", reference = "2010 / 0240117"),
            receivedAt = "2026-08-02T13:20:40Z",
        )
        val charge = parse(
            Alert("Debit", "MOBILE PAYMENT MTN", "900", "03-08-2026", "15:20", "220,400", reference = "2010 / 0240117"),
            receivedAt = "2026-08-02T13:20:41Z",
        )
        assertNotEquals(payment.dedupKey, charge.dedupKey)
    }

    @Test
    fun `the same reference on another day is another payment`() {
        fun on(valueDate: String, receivedAt: String) =
            parse(Alert("Debit", "MB EKASH TO ANGEL RUSARO PAY", "2,000", valueDate, "09:12", "10,000", reference = "2010 / 02500"), receivedAt)
        assertNotEquals(on("03-12-2026", "2026-12-03T07:12:20Z").dedupKey, on("17-12-2026", "2026-12-17T07:12:20Z").dedupKey)
    }

    @Test
    fun `an alert the bank sends again after midnight is the same payment`() {
        fun sent(asAt: String, receivedAt: String) =
            parse(Alert("Debit", "MB EKASH TO ANGEL RUSARO PAY", "4,000", "31-08-2026", asAt, "1,310", reference = "2010 / 0219004"), receivedAt)
        val first = sent("23:41", "2026-08-31T21:41:30Z")
        val again = sent("00:00", "2026-08-31T22:00:20Z")
        assertNotEquals(first.timestamp, again.timestamp)
        assertEquals(first.dedupKey, again.dedupKey)
    }

    @Test
    fun `a transfer made on the bank's website reads like one from the phone app`() {
        fun to(name: String) = parse(
            Alert("Debit", "IB EKASH TO $name", "12,000", "05-10-2026", "10:15", "61,000"),
            receivedAt = "2026-10-05T08:15:20Z",
        )
        assertEquals("ANGEL RUSARO", to("ANGEL RUSARO PAY").counterparty)
        assertEquals(TxKind.EXPENSE, to("ANGEL RUSARO PAY").kind)
        assertEquals("JEAN MUGISHA", to("JEAN MUGISHA PAYEE").counterparty)
        assertEquals(TxKind.INTERNAL_TRANSFER, to("JEAN MUGISHA PAYEE").kind)
    }

    @Test
    fun `money sent to a phone by its number goes to that number`() {
        val tx = parse(
            Alert("Debit", "IB MTN MOMO TO 250780000111 PAYEE", "8,500", "09-07-2026", "12:05", "40,300"),
            receivedAt = "2026-07-09T10:05:30Z",
        )
        assertEquals(TxKind.EXPENSE, tx.kind)
        assertEquals("0780000111", tx.counterparty)
        assertEquals("250780000111", tx.counterpartyPhone)
    }

    @Test
    fun `money the bank takes from a phone comes from that number, with MoMo's number for it`() {
        val tx = parse(
            Alert("Credit", "PUSHPULL - 250780000111/28800000055", "6,000", "09-07-2026", "12:30", "46,300"),
            receivedAt = "2026-07-09T10:30:30Z",
        )
        assertEquals(TxKind.INCOME, tx.kind)
        assertEquals("0780000111", tx.counterparty)
        assertEquals("250780000111", tx.counterpartyPhone)
        assertEquals("28800000055", tx.linkedExternalId)
    }

    @Test
    fun `a transfer to an account says where it went, and why when that was typed`() {
        fun by(description: String) = parse(
            Alert("Debit", description, "90,000", "09-07-2026", "13:10", "12,300"),
            receivedAt = "2026-07-09T11:10:30Z",
        )
        assertEquals("Another I&M account", by("MB WITHIN INM TRANSFER PAYEE").counterparty)
        assertEquals("Another I&M account: garden work", by("IB WITHIN INM TRANSFER GARDEN WORK").counterparty)
        assertEquals("Account at another bank", by("000002600123 IB Local Transfer payee").counterparty)
        assertEquals("IB WITHIN INM TRANSFER GARDEN WORK", by("IB WITHIN INM TRANSFER GARDEN WORK").description)
    }

    @Test
    fun `reversed transfer is a refund, not income`() {
        val tx = parse(
            Alert("Credit", "REVERSED : MB EKASH TO ERIC NDOLI PAY", "230,000", "26-10-2026", "16:10", "241,500"),
            receivedAt = "2026-10-26T14:11:05Z",
        )
        assertEquals(TxKind.REFUND, tx.kind)
        assertEquals("ERIC NDOLI", tx.counterparty)
    }

    @Test
    fun `alert that arrives after midnight keeps the previous day`() {
        val tx = parse(
            Alert("Debit", "MB EKASH TO ANGEL RUSARO PAY", "5,000", "21-12-2026", "23:59", "10,000"),
            receivedAt = "2026-12-20T00:01:30+02:00",
        )
        assertEquals(OffsetDateTime.parse("2026-12-19T23:59+02:00"), tx.timestamp)
    }

    @Test
    fun `older layout with tbody and padded labels`() {
        // Sunday transfer, Monday value date; this layout's Date header is in +02:00.
        val tx = parse(
            Alert(
                "Credit", "EKASH 30377317068 FROM JEAN MUGISHA", "150,000", "07-09-2026", "08:59", "150,995",
                reference = "2010 / 0230206", layout = "alert_layout_2026_09.html",
            ),
            receivedAt = "2026-09-06T08:59:41+02:00",
        )
        assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
        assertEquals("1234*****56", tx.accountMasked)
        assertEquals("KIGALI HQ", tx.branch)
        assertEquals(0, bd("150000").compareTo(tx.amount))
        assertEquals(0, bd("150995").compareTo(tx.balanceAfter))
        assertEquals(OffsetDateTime.parse("2026-09-06T08:59+02:00"), tx.timestamp)
        assertEquals(LocalDate.of(2026, 9, 7), tx.valueDate)
    }

    @Test
    fun `owner name matches in either order`() {
        val tx = parse(
            Alert("Credit", "EKASH 32600000630 FROM JEAN MUGISHA", "280,000", "14-12-2026", "08:46", "291,300"),
            receivedAt = "2026-12-14T06:47:11Z",
            context = ParserContext(ownerName = "mugisha jean"),
        )
        assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
    }

    @Test
    fun `without a typed name, the greeting's name still marks money from yourself as a transfer`() {
        val tx = parse(
            Alert("Credit", "EKASH 32600000630 FROM JEAN MUGISHA", "280,000", "14-12-2026", "08:46", "291,300"),
            receivedAt = "2026-12-14T06:47:11Z",
            context = ParserContext(ownerName = null),
        )
        assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
        assertEquals(Wallet.MOMO, tx.counterpartyWallet)
        assertEquals("MUGISHA JEAN", tx.accountHolder)
    }

    @Test
    fun `without a typed name, money sent to your own name goes to your MoMo`() {
        val tx = parse(
            Alert("Debit", "MB EKASH TO JEAN MUGISHA PFZ", "50,000", "19-12-2026", "11:07", "30,600"),
            receivedAt = "2026-12-19T09:07:40Z",
            context = ParserContext(ownerName = null),
        )
        assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
        assertEquals(Wallet.MOMO, tx.counterpartyWallet)
        assertEquals("JEAN MUGISHA", tx.counterparty)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "MB EKASH TO JEAN MUGISHA MOMO PFZ", "MB EKASH TO JEAN MUGISHA MOMO TOP UP PFZ", "MB EKASH TO MUGISHA JEAN MOMO WALLET FOR FOOD",
            "MB EKASH TO JEAN MUGISHA, MOMO - WEEK 51 PAY", "JEAN MUGISHA MOMO WALLET TRANSFER", "MUGISHA JEAN MOBILE MONEY 0780000000",
        ],
    )
    fun `money sent to your own name goes to your MoMo, whatever reason follows it`(description: String) {
        val alert = Alert("Debit", description, "50,000", "22-12-2026", "13:23", "104,000")
        // With the name you typed, and with only the bank's greeting to go by.
        for (name in listOf("Jean Mugisha", null)) {
            val tx = parse(alert, receivedAt = "2026-12-22T11:24:10Z", context = ParserContext(ownerName = name))
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertEquals(Wallet.MOMO, tx.counterpartyWallet)
            assertEquals(description, tx.description)
        }
    }

    @Test
    fun `your own money keeps the words the bank wrote`() {
        val out = parse(
            Alert("Debit", "MB EKASH TO JEAN MUGISHA MOMO TOP UP PFZ", "50,000", "22-12-2026", "13:23", "104,000"),
            receivedAt = "2026-12-22T11:24:10Z",
        )
        assertEquals("JEAN MUGISHA MOMO TOP UP", out.counterparty)
        val back = parse(
            Alert("Credit", "EKASH 32600000630 FROM JEAN MUGISHA MOMO SAVING", "20,000", "22-12-2026", "15:02", "124,000"),
            receivedAt = "2026-12-22T13:03:10Z",
        )
        assertEquals(TxKind.INTERNAL_TRANSFER, back.kind)
        assertEquals(Wallet.MOMO, back.counterpartyWallet)
        assertEquals("32600000630", back.linkedExternalId)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "MB EKASH TO JEAN BOSCO MUGISHA NDOLI PFZ", "MB EKASH TO ANGEL RUSARO FROM JEAN MUGISHA PFZ", "MB EKASH TO JEAN MOMO TOP UP PFZ",
            "JEAN MUGISHA LOAN REPAYMENT DECEMBER", "ATM WITHDRAWAL KIGALI JEAN MUGISHA",
        ],
    )
    fun `your name in part, in a reason or on another kind of payment isn't a transfer to your MoMo`(description: String) {
        val tx = parse(Alert("Debit", description, "50,000", "22-12-2026", "13:23", "104,000"), receivedAt = "2026-12-22T11:24:10Z")
        assertEquals(TxKind.EXPENSE, tx.kind)
        assertNull(tx.counterpartyWallet)
    }

    @Test
    fun `money sent to someone else stays spending`() {
        val tx = parse(
            Alert("Debit", "MB EKASH TO ANGEL RUSARO PAY", "12,000", "19-12-2026", "11:07", "30,600"),
            receivedAt = "2026-12-19T09:07:40Z",
            context = ParserContext(ownerName = null),
        )
        assertEquals(TxKind.EXPENSE, tx.kind)
        assertNull(tx.counterpartyWallet)
        assertEquals("ANGEL RUSARO", tx.counterparty)
    }

    @Test
    fun `a generic greeting names no one`() {
        val body = html(Alert("Credit", "EKASH 32600000630 FROM JEAN MUGISHA", "280,000", "14-12-2026", "08:46", "291,300"))
            .replace("MUGISHA JEAN", "Valued Customer")
        val result = engine.parse(
            RawMessage(
                channel = SourceChannel.EMAIL,
                body = body,
                sender = "iMbanking@imbank.co.rw",
                subject = "IMBank RW Transaction Alert [Credit: 280,000 RWF]",
                receivedAt = OffsetDateTime.parse("2026-12-14T06:47:11Z"),
            ),
            ParserContext(ownerName = null),
        )
        val tx = assertInstanceOf(ParseResult.Parsed::class.java, result).transaction
        assertNull(tx.accountHolder)
        assertEquals(TxKind.INCOME, tx.kind)
    }

    @Test
    fun `login notice from the same sender is ignored`() {
        val result = engine.parse(
            RawMessage(
                SourceChannel.EMAIL,
                "<p>You have logged in to your Mobile Banking Application successfully at 16-12-2026 20:52:04</p>",
                sender = "iMbanking@imbank.co.rw",
                subject = "LOGIN SUCCESSFUL!!",
            ),
            ctx,
        )
        assertEquals(ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO), result)
    }
}
