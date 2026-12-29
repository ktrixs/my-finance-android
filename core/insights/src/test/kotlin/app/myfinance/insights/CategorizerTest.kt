package app.myfinance.insights

import app.myfinance.insights.TestTxns.txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.LocalDate
import java.time.YearMonth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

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

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "KIVU BET Ltd, betting",
        "GORILLA GAMES, betting",
        "BETPAWA RWANDA, betting",
        "1XBET, betting",
        "LAKE CASINO, betting",
        "NATIONAL LOTTERY, betting",
        "SUNNY GAMES ARCADE, entertainment",
        "ELISABET TAILORS, other",
    )
    fun `betting companies are told from games, and from names that only look like betting`(name: String, expected: String) {
        assertEquals(expected, categoryOf(txn(day, 5_000, counterparty = name)).key)
    }

    private fun received(from: String, words: String? = null, kind: TxKind = TxKind.INCOME, override: String? = null) = txn(
        day, 8_000, Template.MOMO_RECEIVED_WITH_SENDER_INFO, from, Direction.CREDIT, kind, description = words, override = override,
    )

    @Test
    fun `money back from a betting company is betting too, and a friend's words about a bet are not`() {
        assertEquals(Categories.BETTING, categoryOf(received("KIVU BET Ltd", "Withdrawal")))
        assertEquals(Categories.BETTING, categoryOf(received("KIVU BET Ltd", kind = TxKind.REFUND)))
        assertEquals(Categories.FROM_PEOPLE, categoryOf(received("Eric Nshuti", "you won the bet")))
        assertEquals(Categories.OTHER_INCOME, categoryOf(received("NOVA PAY", "Withdrawal")))
    }

    @Test
    fun `a payee you file under betting is betting both ways, and so is one payment you pick`() {
        val withRule = Categorizer(mapOf("n:ZEBRA TRADING LTD" to Categories.BETTING.key))
        val both = listOf(txn(day, 5_000, counterparty = "ZEBRA TRADING LTD"), received("ZEBRA TRADING LTD", "Withdrawal"))
        assertEquals(listOf(Categories.BETTING, Categories.BETTING), both.map { withRule.categorize(it).category })
        assertEquals(Categories.BETTING, categoryOf(received("Eric Nshuti", override = Categories.BETTING.key)))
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
        assertEquals(Categories.ONLINE_PAYMENTS, categoryOf(txn(day, 10_000, Template.MOMO_REQUEST_TO_PAY, "pawaPay")))
    }

    @Test
    fun `money put on MTN's card is a card payment until you say what the card paid for`() {
        val topUp = txn(day, 20_000, Template.MOMO_REQUEST_TO_PAY, "MOBILE MONEY RWANDA Limited")
        val back = txn(day, 3_000, Template.MOMO_RECEIVED_WITH_SENDER_INFO, "MTN", Direction.CREDIT, TxKind.REFUND, description = "Card offload")
        val asked = categorizer.categorize(topUp)
        assertEquals(Categories.CARD_PAYMENTS, asked.category)
        // No message says what the card bought, so it is asked.
        assertEquals(CategorySource.UNSORTED, asked.source)
        assertEquals(Categories.CARD_PAYMENTS, categoryOf(back))

        // One answer files every time money went on the card.
        val told = Categorizer(mapOf(asked.matchKey!! to Categories.EDUCATION.key))
        val filed = told.categorize(topUp.copy(id = 77, amountMinor = 300_000))
        assertEquals(Categories.EDUCATION, filed.category)
        assertEquals(CategorySource.RULE, filed.source)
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

    private fun alert(description: String, name: String? = description, amount: Long = 30_000) = txn(
        day, amount, Template.IMBANK_EMAIL_ALERT, name, description = description, wallet = Wallet.IM_BANK, source = SourceChannel.EMAIL,
    )

    @Test
    fun `the reason typed for a bank transfer is no bank charge, and the network it went to is no airtime`() {
        assertEquals(Categories.EDUCATION, categoryOf(alert("MB EKASH TO ALINE UWASE SCHOOL FEES", "ALINE UWASE SCHOOL FEES")))
        assertEquals(Categories.GIFTS, categoryOf(alert("MB EKASH TO ALINE UWASE BIRTHDAY", "ALINE UWASE BIRTHDAY")))
        assertEquals(Categories.TRANSPORT, categoryOf(alert("IB WITHIN INM TRANSFER TRANSPORT JULY", "Another I&M account: transport july")))
        assertEquals(Categories.SENT_PEOPLE, categoryOf(alert("IB MTN MOMO TO 250780000111 PAYEE", "0780000111")))
        // Saved before the app read the number, when the whole line stood for the name.
        assertEquals(Categories.SENT_PEOPLE, categoryOf(alert("IB MTN MOMO TO 250780000111 PAYEE")))
    }

    @Test
    fun `the bank's own charges are fees, and any other line of its own waits to be sorted`() {
        val charges = listOf(
            "LEDGER FEE", "VAT COMPONENT", "MOBILE PAYMENT MTN", "Ekash charge", "Charges for PORD Customer Payment :000002600123",
        )
        for (line in charges) assertEquals(Categories.FEES, categoryOf(alert(line, amount = 600)), line)
        assertEquals(CategorySource.UNSORTED, categorizer.categorize(alert("STANDING ORDER 0042")).source)
    }

    @Test
    fun `MoMo states its fees with the payment, so a payment for fees is no charge`() {
        val school = txn(day, 40_000, Template.MOMO_REQUEST_TO_PAY, "GREEN HILLS ACADEMY", description = "Term fees")
        assertEquals(Categories.EDUCATION, categoryOf(school))
    }

    @Test
    fun `a payment that comes back cancels out`() {
        val sent = alert("MB EKASH TO RIVER LODGE AND TOURS PAYEE", "RIVER LODGE AND TOURS", 60_000)
        val another = sent.copy(id = sent.id + 1_000, at = sent.at.minusDays(1), description = "MB EKASH TO ALINE UWASE PAY", counterparty = "ALINE UWASE")
        // The bank cuts the line short to make room for its own word.
        val back = sent.copy(
            id = sent.id + 1_001, at = sent.at.plusMinutes(4), direction = Direction.CREDIT, kind = TxKind.REFUND,
            description = "REVERSED : MB EKASH TO RIVER LODGE AND TOU", counterparty = "RIVER LODGE AND",
        )
        val month = Analytics.month(TestTxns.categorize(another, sent, back), YearMonth.from(day), "RWF", day)
        assertEquals(60_000L, month.spentMinor)
        assertEquals(0L, month.incomeMinor)
        // Sorted by hand, the payment takes the money that came back along.
        val sorted = TestTxns.categorize(sent.copy(categoryOverride = Categories.ENTERTAINMENT.key), back)
        assertEquals(listOf(Categories.ENTERTAINMENT, Categories.ENTERTAINMENT), sorted.map { it.category })
        // With the payment missing, it is money that came back from somewhere.
        assertEquals(Categories.REFUNDS, TestTxns.categorize(another, back).last().category)
    }

    @Test
    fun `a rule made while the bank's typed reason was taken for part of a name goes on for the name`() {
        val rules = mapOf("n:ALINE UWASE PAYEE" to Categories.GIFTS.key, "n:IB EKASH TO ERIC NSHUTI PAY" to Categories.HOME_RENT.key)
        val withRules = Categorizer(rules)
        assertEquals(Categories.GIFTS, withRules.categorize(alert("MB EKASH TO ALINE UWASE PAT", "ALINE UWASE")).category)
        assertEquals(Categories.GIFTS, withRules.categorize(alert("MB EKASH TO ALINE UWASE PAYEE", "ALINE UWASE PAYEE")).category)
        assertEquals(Categories.HOME_RENT, withRules.categorize(alert("IB EKASH TO ERIC NSHUTI PAY", "ERIC NSHUTI")).category)
        // A rule for the plain name is newer, so it wins.
        val both = Categorizer(rules + ("n:ALINE UWASE" to Categories.SHOPPING.key))
        assertEquals(Categories.SHOPPING, both.categorize(alert("MB EKASH TO ALINE UWASE PAY", "ALINE UWASE")).category)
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

    private fun onBinance(
        template: Template?,
        with: String?,
        direction: Direction = Direction.DEBIT,
        kind: TxKind = if (direction == Direction.DEBIT) TxKind.EXPENSE else TxKind.INCOME,
    ) = txn(day, 12_500_000, template, with, direction, kind, wallet = Wallet.BINANCE, source = SourceChannel.API, currency = "USDT")

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "portal.lakeside.edu, education",
        "lakeside.ac.uk, education",
        "visa.example.gov, taxes_gov",
        "evisa.gouv.fr, taxes_gov",
        "STREAMLY SUB, tv_subscriptions",
        "CLAUDE, tv_subscriptions",
        "NOVA FASHION BOUTIQUE, shopping",
        "GREEN HILLS ACADEMY, education",
    )
    fun `a shop paid with the Binance card goes by its name or web address`(shop: String, expected: String) {
        val c = categorizer.categorize(onBinance(Template.BINANCE_CARD_PAYMENT, shop))
        assertEquals(expected, c.category.key)
        assertEquals(CategorySource.AUTO, c.source)
        assertEquals(expected, categoryOf(onBinance(Template.BINANCE_PAY_PURCHASE, shop)).key)
    }

    @Test
    fun `a card payment to an unknown shop waits in Card payments to be sorted`() {
        for (shop in listOf("ZEBRA TRADING LTD", "zebra.example.com", null)) {
            val c = categorizer.categorize(onBinance(Template.BINANCE_CARD_PAYMENT, shop))
            assertEquals(Categories.CARD_PAYMENTS, c.category)
            assertEquals(CategorySource.UNSORTED, c.source)
        }
        // Binance Pay names the shop itself, and works online only.
        assertEquals(Categories.ONLINE_PAYMENTS, categoryOf(onBinance(Template.BINANCE_PAY_PURCHASE, "ZEBRA TRADING LTD")))
    }

    @Test
    fun `a name that is a shop on a card is a person on MoMo`() {
        assertEquals(Categories.OTHER, categoryOf(txn(day, 5_000, counterparty = "CLAUDE MUGISHA")))
        assertEquals(Categories.SENT_PEOPLE, categoryOf(txn(day, 5_000, Template.MOMO_P2P_SENT, "CLAUDE MUGISHA")))
    }

    @Test
    fun `Binance Pay between people is money sent and received, and a refund is one`() {
        assertEquals(Categories.SENT_PEOPLE, categoryOf(onBinance(Template.BINANCE_PAY_TRANSFER, "River_Fox")))
        assertEquals(Categories.FROM_PEOPLE, categoryOf(onBinance(Template.BINANCE_PAY_TRANSFER, "River_Fox", Direction.CREDIT)))
        assertEquals(Categories.REFUNDS, categoryOf(onBinance(Template.BINANCE_PAY_PURCHASE, "NOVA SHOP", Direction.CREDIT, TxKind.REFUND)))
    }

    @Test
    fun `crypto from and to other wallets is a transfer, unless you typed it in as something else`() {
        val sent = onBinance(Template.BINANCE_WITHDRAWAL, "0x12aB…9f3C", kind = TxKind.INTERNAL_TRANSFER)
        assertEquals(Categories.TRANSFERS, categoryOf(sent))
        assertEquals(Categories.TRANSFERS, categoryOf(onBinance(Template.BINANCE_DEPOSIT, null, Direction.CREDIT, TxKind.INTERNAL_TRANSFER)))
        assertEquals(CategoryType.INCOME, categoryOf(onBinance(Template.BINANCE_DEPOSIT, null, Direction.CREDIT)).type)
        assertEquals(CategoryType.SPENDING, categoryOf(onBinance(Template.BINANCE_WITHDRAWAL, null)).type)
    }

    @Test
    fun `USDT you bought or sold is neither income nor spending, whichever way it came to Binance or left it`() {
        val got = onBinance(Template.BINANCE_PAY_TRANSFER, "River_Fox", Direction.CREDIT)
        assertEquals(Categories.TRANSFERS, categoryOf(got.copy(conversionId = 77)))
        // Linked to itself: it wasn't bought with MoMo or I&M, so it stays what it was.
        assertEquals(Categories.FROM_PEOPLE, categoryOf(got.copy(conversionId = got.id)))
        assertEquals(Categories.GIFTS, categoryOf(got.copy(conversionId = 77, categoryOverride = Categories.GIFTS.key)))
    }

    @Test
    fun `nothing you spend on is green, which is for money that comes in`() {
        assertEquals(emptyList<Category>(), Categories.all.filter { it.type == CategoryType.SPENDING && it.hue == Hue.GREEN })
    }
}
