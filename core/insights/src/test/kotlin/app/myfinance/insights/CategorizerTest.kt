package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate

class CategorizerTest {
    private val day = LocalDate.of(2026, 12, 10)
    private val categorizer = Categorizer()

    private fun categoryOf(t: Txn) = categorizer.categorize(t).category

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "KIGALI FRESH MARKET LTD, groceries",
        "Cafe Neza, eating_out",
        "Café Neza, eating_out",
        "ELITE BARBERSHOP, personal_care",
        "SKY BAR & GRILL, eating_out",
        "VOLT FUEL SERVICE STATION, transport",
        "PHARMACIE LA PAIX, health",
        "GREEN HILLS ACADEMY, education",
        "UMUCYO HARDWARE, home_rent",
        "NOVA FASHION BOUTIQUE, shopping",
        "IREMBO LTD, taxes_gov",
    )
    fun `merchant names give the category away`(name: String, expected: String) {
        val c = categorizer.categorize(txn(day, 5_000, counterparty = name))
        assertEquals(expected, c.category.key)
        assertEquals(CategorySource.AUTO, c.source)
    }

    @Test
    fun `an unknown merchant waits in Other to be sorted`() {
        val c = categorizer.categorize(txn(day, 7_000, counterparty = "ZEBRA TRADING LTD"))
        assertEquals(Categories.OTHER, c.category)
        assertEquals(CategorySource.UNSORTED, c.source)
        assertEquals("n:ZEBRA TRADING LTD", c.matchKey)
    }

    @Test
    fun `MoMo layouts that say what they are`() {
        assertEquals(Categories.CASH, categoryOf(txn(day, 30_000, Template.MOMO_CASH_OUT, "JOHN DOE", fee = 600)))
        assertEquals(Categories.SENT_PEOPLE, categoryOf(txn(day, 4_000, Template.MOMO_P2P_SENT, "Aline Uwase", fee = 100)))
        assertEquals(Categories.AIRTIME_DATA, categoryOf(txn(day, 1_000, Template.MOMO_BILL_PAYMENT, "Airtime")))
        assertEquals(Categories.UTILITIES, categoryOf(txn(day, 5_000, Template.MOMO_BILL_PAYMENT, "MTN Cash Power")))
        assertEquals(Categories.TV_SUBSCRIPTIONS, categoryOf(txn(day, 10_000, Template.MOMO_BILL_PAYMENT, "Canalplus")))
        assertEquals(
            Categories.CARD_PAYMENTS,
            categoryOf(txn(day, 20_000, Template.MOMO_REQUEST_TO_PAY, "MOBILE MONEY RWANDA Limited")),
        )
        assertEquals(Categories.ONLINE_PAYMENTS, categoryOf(txn(day, 10_000, Template.MOMO_REQUEST_TO_PAY, "pawaPay")))
    }

    @Test
    fun `an eKash bill payment names no one, so it waits to be sorted`() {
        val c = categorizer.categorize(txn(day, 15_000, Template.MOMO_BILL_PAYMENT, "eKash"))
        assertEquals(CategorySource.UNSORTED, c.source)
    }

    @Test
    fun `card offload lowers card spending and other money in is income`() {
        val offload = txn(
            day, 3_000, Template.MOMO_RECEIVED_WITH_SENDER_INFO, "MTN VISA CARD", Direction.CREDIT, TxKind.REFUND,
            description = "Card offload",
        )
        assertEquals(Categories.CARD_PAYMENTS, categoryOf(offload))
        assertEquals(Categories.FROM_PEOPLE, categoryOf(txn(day, 50_000, Template.MOMO_RECEIVED, "Eric Nshuti", Direction.CREDIT)))
    }

    @Test
    fun `own transfers and the overdraft count as neither spending nor income`() {
        assertEquals(
            Categories.TRANSFERS,
            categoryOf(txn(day, 80_000, Template.MOMO_BANK_TRANSFER, "JEAN MUGISHA", kind = TxKind.INTERNAL_TRANSFER)),
        )
        assertEquals(
            Categories.TRANSFERS,
            categoryOf(
                txn(day, 1_600, Template.MOMO_ADVANCE_USED, null, kind = TxKind.INTERNAL_TRANSFER, wallet = Wallet.MOMO_ADVANCE),
            ),
        )
    }

    @Test
    fun `I&M alerts read from the description`() {
        val payroll = txn(
            day, 450_000, Template.IMBANK_EMAIL_ALERT, "ACME LTD", Direction.CREDIT,
            description = "17 261218 December 2026 Pay/ACME LTD", wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL,
        )
        assertEquals(Categories.SALARY, categoryOf(payroll))
        val charge = txn(
            day, 1_000, Template.IMBANK_EMAIL_ALERT, null, description = "SMS ALERT CHARGES NOV 2026",
            wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL,
        )
        assertEquals(Categories.FEES, categoryOf(charge))
        val sent = txn(
            day, 20_000, Template.IMBANK_EMAIL_ALERT, "ALINE UWASE", description = "MB EKASH TO ALINE UWASE PFZ",
            wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL,
        )
        assertEquals(Categories.SENT_PEOPLE, categoryOf(sent))
    }

    @Test
    fun `your rule beats the app's guess, and your pick for one payment beats both`() {
        val rules = mapOf("n:ALINE UWASE" to Categories.HOME_RENT.key)
        val rent = txn(day, 150_000, Template.MOMO_P2P_SENT, "Aline  Uwase")
        val withRule = Categorizer(rules).categorize(rent)
        assertEquals(Categories.HOME_RENT, withRule.category)
        assertEquals(CategorySource.RULE, withRule.source)

        val picked = Categorizer(rules).categorize(rent.copy(categoryOverride = Categories.GIFTS.key))
        assertEquals(Categories.GIFTS, picked.category)
        assertEquals(CategorySource.YOU, picked.source)
    }

    @Test
    fun `a rule made for payments leaves money received from the same person alone`() {
        val rules = mapOf("n:ALINE UWASE" to Categories.HOME_RENT.key)
        val fromAline = txn(day, 10_000, Template.MOMO_RECEIVED, "ALINE UWASE", Direction.CREDIT)
        assertEquals(Categories.FROM_PEOPLE, Categorizer(rules).categorize(fromAline).category)
    }

    @Test
    fun `match keys ignore case, accents, punctuation, numbers and months`() {
        assertEquals("n:CAFE NEZA LTD", MatchKeys.of(txn(day, 1, counterparty = "Café  Neza Ltd.")))
        assertEquals(
            "d:SMS ALERT CHARGES",
            MatchKeys.of(txn(day, 1, Template.IMBANK_EMAIL_ALERT, null, description = "SMS ALERT CHARGES NOV 2026")),
        )
        assertNull(MatchKeys.of(txn(day, 1, Template.MOMO_BANK_DEPOSIT, null)))
    }
}
