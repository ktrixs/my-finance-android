package app.myfinance.parser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.OffsetDateTime

/** MoKash's layouts, with made-up amounts, dates and references. */
class MokashSmsParserTest {
    private val engine = ParserEngine.default()
    private val received = OffsetDateTime.parse("2026-05-12T16:19:40+02:00")

    private fun read(body: String, at: OffsetDateTime? = received, sender: String = "MoKash"): ParseResult =
        engine.parse(RawMessage(SourceChannel.SMS, body, sender = sender, receivedAt = at), ParserContext())

    private fun parsed(body: String, at: OffsetDateTime? = received): ParsedTransaction {
        val result = read(body, at)
        return assertInstanceOf(ParseResult.Parsed::class.java, result, "result was $result").transaction
    }

    private fun assertAmount(expected: String, actual: BigDecimal?) = assertEquals(0, BigDecimal(expected).compareTo(actual), "was $actual")

    @Test
    fun `money saved from MoMo, at the time the SMS came`() {
        val tx = parsed(
            "Y'ello. Umaze kubitsa RWF 2500 kuri Mokash kuva kuri konti yawe ya Mobile Money. Ubu ufite RWF 6180 kuri Mokash.Ref 32800000001",
        )
        assertEquals(Wallet.MOKASH, tx.wallet)
        assertEquals(Template.MOKASH_SAVED, tx.template)
        assertEquals(Direction.CREDIT, tx.direction)
        assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
        assertAmount("2500", tx.amount)
        assertAmount("6180", tx.balanceAfter)
        assertAmount("0", tx.fee)
        assertEquals(received, tx.timestamp)
        assertEquals("32800000001", tx.externalId)
        assertEquals("32800000001", tx.linkedExternalId)
        assertEquals("MOKASH:id:32800000001", tx.dedupKey)
        assertEquals(Wallet.MOMO, tx.counterpartyWallet)
    }

    private fun takenOut(at: String) =
        "Y'ello. Umaze kohereza RWF 5,000 kuva kuri konti Mokash tariki $at. Mokash ifiteho amafaranga RWF 1180. Ref 32800000002"

    @Test
    fun `money taken out to MoMo`() {
        val tx = parsed(takenOut("12/05/2026 saa 4:20 PM"))
        assertEquals(Template.MOKASH_TAKEN_OUT, tx.template)
        assertEquals(Direction.DEBIT, tx.direction)
        assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
        assertAmount("5000", tx.amount)
        assertAmount("1180", tx.balanceAfter)
        assertEquals("32800000002", tx.linkedExternalId)
        // The message names the minute; the SMS that came with it has the seconds.
        assertEquals(received, tx.timestamp)
    }

    @ParameterizedTest
    @CsvSource(
        "12/05/2026 saa 4:20 PM, 2026-05-12T16:20:00+02:00",
        "03/02/2026 saa 0:10 AM, 2026-02-03T00:10:00+02:00",
        "21/08/2026 saa 0:30 PM, 2026-08-21T12:30:00+02:00",
        "21/08/2026 saa 12:30 PM, 2026-08-21T12:30:00+02:00",
        "5/7/2026 saa 9:05 AM, 2026-07-05T09:05:00+02:00",
    )
    fun `an SMS that came late, or with no time of its own, goes by the time it names`(written: String, expected: String) {
        val at = OffsetDateTime.parse(expected)
        assertEquals(at, parsed(takenOut(written), at = null).timestamp)
        assertEquals(at, parsed(takenOut(written), at = at.plusHours(5)).timestamp)
    }

    private val interest = "Mukiliya mwiza, twishimiye kubamenyesha ko kwizigamira kuri MoKash biguhesha inyungu. Uhawe inyungu ya RWF 36. " +
        "Ubwizigamire bwawe ni RWF 2,336. Komeza kwizigamira tukungukire."

    @Test
    fun `interest is money earned`() {
        val tx = parsed(interest)
        assertEquals(Template.MOKASH_INTEREST, tx.template)
        assertEquals(TxKind.INCOME, tx.kind)
        assertEquals(Direction.CREDIT, tx.direction)
        assertAmount("36", tx.amount)
        assertAmount("2336", tx.balanceAfter)
        assertNull(tx.externalId)
        // The same SMS read live and from the inbox has times a little apart; next month's is another.
        assertEquals(tx.dedupKey, parsed(interest, received.plusSeconds(9)).dedupKey)
        assertNotEquals(tx.dedupKey, parsed(interest, received.plusMonths(1)).dedupKey)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Y'ello. Amafaranga ya Mokash ufite ni RWF, 2000 ya tariki 15/05/2026.",
            "Y'ello. Ntabwo ufite amafaranga ahagije kuri konti yawe ya Mokash kugira ngo ukore iki gikorwa. Ufite 3100 RWF",
            "Icyifuzo cyawe cyo guhabwa inguzanyo cyemejwe. Urahabwa igisubizo mu kanya gato. Ref 20260512000000001",
            "Y'ello. Icyifuzo cyawe Mokash cyemejwe kandi cyahawe MTN Mobile Money. Inguzanyo yawe ya RWF 5450 izishyurwa tariki 11/06/2026. Ref 32800000003",
            "Y'ello. Umaze kwishyura inguzanyo RWF 5000 uvanye kuri konti yawe ya Mobile Money tariki 20/05/2026 saa 10:15 AM. Ubu ufite amafaranga RWF 75.Ref 32800000004",
            "Mukiriya wacu, twavanye RWF.1,250 kuri konti yawe ya Mokash kugira ngo hishyurwe inguzanyo yawe. Amafaranga usigaranye kwishyura ni RWF.4,200.",
            "Yello! Zigama kenshi, wungukirwe menshi! Konti isanzwe iguha inyungu igera kuri 7%. Kanda *182*5*1#.",
        ],
    )
    fun `offers, loans and answers to a balance check change nothing`(body: String) {
        assertEquals(ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO), read(body))
    }

    @Test
    fun `a move in words the app doesn't know is kept for review`() {
        val result = read("Y'ello. Wabikije RWF 5000 kuri Konti ndakorwaho. Ref 32800000005")
        assertEquals(Wallet.MOKASH, assertInstanceOf(ParseResult.Unrecognized::class.java, result).wallet)
    }

    @Test
    fun `MoMo's own message about the same money stays MoMo's`() {
        val body = "*164*S*Y'ello, A transaction of 2500 RWF by Mokash Savings Account was completed at 2026-05-12 16:19:33. " +
            "Balance:5040 RWF. Fee 0 RWF. FT Id: 32800000001. ET Id: 7000000001.*EN#"
        val tx = assertInstanceOf(ParseResult.Parsed::class.java, read(body, sender = "M-Money")).transaction
        assertEquals(Wallet.MOMO, tx.wallet)
        assertEquals("32800000001", tx.externalId)
    }
}
