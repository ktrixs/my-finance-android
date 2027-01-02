package app.myfinance.parser

import java.math.BigDecimal
import java.time.OffsetDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Messages that tell of money in words no layout knows: none of them may be taken for an advert. All are made up. */
class RoughReadingTest {
    private val engine = ParserEngine.default()
    private val received = OffsetDateTime.parse("2026-12-14T17:40:50+02:00")

    private fun parse(body: String, sender: String = "M-Money") =
        engine.parse(RawMessage(SourceChannel.SMS, body, sender, receivedAt = received), ParserContext(ownerName = "Sample Owner"))

    @ParameterizedTest
    @ValueSource(
        strings = [
            "You sent RWF 2,000 to Silas S. (250788000001) on 2026-12-14 17:40:44. Charge RWF 100. New balance RWF 4,865.",
            "2,000 RWF sent to Silas S. (250788000001) on 2026-12-14 17:40:44. Fee 100 RWF. New balance 4,865 RWF.",
            "Wohereje 2000 RWF kuri Silas S. (250788000001) ku wa 2026-12-14 17:40:44. Ikiguzi: 100 RWF. Asigaye: 4865 RWF.",
            "Vous avez envoye 2000 RWF a Silas S. (250788000001) le 2026-12-14 17:40:44. Frais: 100 RWF. Nouveau solde: 4865 RWF.",
            "Vous avez envoyé 2 000 RWF à Silas S. Frais 100 RWF.",
            "Wishyuye 2000 RWF HILLVIEW MARKET 012345. Asigaye: 4865 RWF.",
            "Umaze kwishyura Frw 2000 HILLVIEW MARKET.",
            "Payment confirmed: RWF 2,000, HILLVIEW MARKET. Balance now RWF 4,865.",
            "RWF 2,000 HILLVIEW MARKET, 14/12/2026 17:40.",
            "Your transaction of 2000 RWF has been reversed. Your new balance: 6865 RWF.",
            "RWF 2000 has been debited.",
        ],
    )
    fun `money that moved is kept, in whatever words`(body: String) {
        val kept = assertInstanceOf(ParseResult.Unrecognized::class.java, parse(body), body)
        assertEquals(Wallet.MOMO, kept.wallet)
        assertEquals(0, BigDecimal("2000").compareTo(RoughReading.of(body)?.amount), body)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Y'ello! Get 2GB for 1,000 RWF. Dial *345# now *EN#",
            "Y'ello! Pay with MoMo and win 50,000 RWF. Valid until 2026-12-31 23:59.",
            "Send money and 500 RWF will be credited as a bonus. Dial *182#.",
            "Yello!You have successfully activated 5000Frw=7168MB worth 5,000 RWF",
            "Y'ello, Limit for your overdraft FRI:1234567/MM from MoMoAdvance has been UPDATED to 25000 RWF on 2026-10-02 09:00:00.",
            "Your balance is 4,865 RWF.",
            "Ishyura ukoresheje MoMo, utsindire 10,000 RWF! Kanda *182*8*1#.",
            "Gagnez 10 000 RWF avec MoMo avant le 31/12/2026.",
            "MoMo is open 24 hours a day. Call 100 for help.",
        ],
    )
    fun `an offer, a price and what you have stay out`(body: String) {
        assertEquals(ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO), parse(body))
    }

    @Test
    fun `what failed or waits for you still says nothing moved`() {
        assertEquals(ParseResult.Ignored(IgnoreReason.FAILED), parse("The payment of 2000 RWF to HILLVIEW MARKET failed. 2000 RWF was reversed."))
        assertEquals(ParseResult.Ignored(IgnoreReason.PENDING), parse("Payment of 2000 RWF is pending at 2026-12-14 17:40:44."))
    }

    @Test
    fun `MoKash's own notices stay out, and its moves come in`() {
        assertEquals(ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO), parse("You have paid your loan RWF 5000. Your balance is RWF 75. Ref 32800000004", "MoKash"))
        val kept = assertInstanceOf(ParseResult.Unrecognized::class.java, parse("You have saved RWF 2,500 on MoKash. Your MoKash balance is RWF 6,180.", "MoKash"))
        assertEquals(Wallet.MOKASH, kept.wallet)
    }

    @Test
    fun `only what earlier versions took for an advert says so`() {
        assertEquals(1, (parse("TxId:999 Cash out of 10,000 RWF at Agent 4455 done. Balance 3,000 RWF.") as ParseResult.Unrecognized).since)
        assertEquals(3, (parse("You sent RWF 2,000 to Silas S. New balance RWF 4,865.") as ParseResult.Unrecognized).since)
    }

    @Test
    fun `it says how much, which way, the fee and who`() {
        val sent = RoughReading.of("You sent RWF 2,000 to Silas S. (250788000001) on 2026-12-14 17:40:44. Charge RWF 100. New balance RWF 4,865.")!!
        assertEquals(RoughReading(BigDecimal("2000"), Direction.DEBIT, BigDecimal("100"), "Silas S.", "250788000001"), sent)

        val kinyarwanda = RoughReading.of("Wohereje 2000 RWF kuri Silas Sano (*********001) ku wa 2026-12-14 17:40:44. Ikiguzi: 100 RWF. Asigaye: 4865 RWF.")!!
        assertEquals(RoughReading(BigDecimal("2000"), Direction.DEBIT, BigDecimal("100"), "Silas Sano", "*********001"), kinyarwanda)

        val came = RoughReading.of("Wakiriye 15 000 RWF. Asigaye: 19865 RWF.")!!
        assertEquals(RoughReading(BigDecimal("15000"), Direction.CREDIT), came)

        val balanceFirst = RoughReading.of("New balance RWF 4,865 after RWF 2,000 paid to HILLVIEW MARKET 012345.")!!
        assertEquals(RoughReading(BigDecimal("2000"), Direction.DEBIT, null, "HILLVIEW MARKET 012345"), balanceFirst)
    }

    @Test
    fun `money that came back is money in, and a fee of nothing is no fee`() {
        val back = RoughReading.of("Your payment of 2.000 RWF to HILLVIEW MARKET was reversed. Fee 0 RWF.")!!
        assertEquals(RoughReading(BigDecimal("2000"), Direction.CREDIT, null, "HILLVIEW MARKET"), back)
    }

    @Test
    fun `where it can't tell it leaves it to you`() {
        assertNull(RoughReading.of("RWF 2,000, 14/12/2026 17:40.")!!.direction)
        assertNull(RoughReading.of("RWF 2,000 added to your mobile money account.")!!.counterparty)
        assertNull(RoughReading.of("Thank you for using MoMo."))
    }
}
