package app.myfinance.ui.pay

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.TransactionEntity
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.SavedPayee
import app.myfinance.screenshots.SampleData
import app.myfinance.ui.components.Company
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the Pay tab offers. People, numbers, codes and meters are made up. */
class PayTabTest {
    private val now: LocalDateTime = SampleData.today.atTime(18, 30)
    private var nextId = 1L

    private fun LocalDateTime.ms() = toInstant(SampleData.offset).toEpochMilli()

    private fun paid(name: String, at: LocalDateTime, template: Template, phone: String? = null, token: String? = null, description: String? = null): TransactionEntity {
        val id = nextId++
        return SampleData.schoolFees.copy(
            id = id, walletId = 1, direction = Direction.DEBIT, kind = TxKind.EXPENSE, amountMinor = 5_000, feeMinor = 0, balanceAfterMinor = null, occurredAt = at.ms(),
            counterparty = name, counterpartyPhone = phone, counterpartyBank = null, description = description, token = token, source = SourceChannel.SMS,
            template = template, externalId = "T$id", dedupKey = "test:$id", categoryKey = null, loanWith = null,
        )
    }

    private fun sent(name: String, phone: String?, at: LocalDateTime) = paid(name, at, Template.MOMO_P2P_SENT, phone)

    private fun power(at: LocalDateTime, token: String, meter: String? = null) =
        paid("MTN Cash Power", at, Template.MOMO_BILL_PAYMENT, token = token, description = "Electricity units: 27.9kwH" + meter?.let { ", meter $it" }.orEmpty())

    private fun tab(vararg txs: TransactionEntity, saved: List<SavedPayee> = emptyList(), wallets: Set<Wallet> = setOf(Wallet.MOMO)): PayTabState {
        val ledger = AnalyticsRepository.build(txs.sortedByDescending { it.occurredAt }, SampleData.wallets, emptyList())
        val summaries = SampleData.wallets.filter { it.type in wallets }.map { WalletSummary(it, 60_000, now.minusHours(1).ms(), null, null, null) }
        return PayTab.build(PayData(summaries, ledger, saved = saved), now.ms())
    }

    private fun PayTabState.offers() = again.map { it.payee.name to it.route }

    @Test
    fun `offers those paid before, the regular ones first, whoever was paid last in front`() {
        val state = tab(
            sent("ALINE UWASE", "250780000001", now.minusDays(9)),
            sent("ALINE UWASE", "250780000001", now.minusDays(20)),
            sent("ERIC NDOLI", "250790000003", now.minusHours(2)),
            paid("KAMALIZA TRADING 05234", now.minusDays(4), Template.MOMO_MERCHANT_PAYMENT),
            paid("KAMALIZA TRADING 05234", now.minusDays(5), Template.MOMO_MERCHANT_PAYMENT),
            saved = listOf(
                SavedPayee(1, PayeeKind.NUMBER, "0720000002", name = "Patrick", lastUsedAt = now.minusDays(6)),
                SavedPayee(2, PayeeKind.METER, "12345678901", name = "Home", lastUsedAt = now.minusDays(1)),
                SavedPayee(3, PayeeKind.LINE, "0780000001", name = "Aline", lastUsedAt = now.minusDays(30)),
            ),
        )
        val offered = listOf(
            "Home" to PayRoute.ELECTRICITY,
            "Kamaliza Trading" to PayRoute.MOMO_PAY,
            "Patrick" to PayRoute.EKASH_NUMBER,
            "Aline Uwase" to PayRoute.MOMO_NUMBER,
            "Aline" to PayRoute.AIRTIME,
            // Paid once so far, however recently.
            "Eric Ndoli" to PayRoute.MOMO_NUMBER,
        )
        assertEquals(offered, state.offers())
        assertEquals("each shows once, and tells itself apart from the others", offered.size, state.again.map { it.payee.key }.toSet().size)
    }

    @Test
    fun `tells those of the same name apart`() {
        val state = tab(
            sent("ALINE UWASE", "250780000001", now.minusDays(1)),
            sent("ALINE UWASE", "250780000022", now.minusDays(2)),
            sent("ERIC NDOLI", "250790000003", now.minusDays(3)),
            saved = listOf(
                SavedPayee(1, PayeeKind.METER, "12345678901", name = "Home", lastUsedAt = now.minusDays(4)),
                SavedPayee(2, PayeeKind.WATER, "30001234", name = "Home", lastUsedAt = now.minusDays(5)),
                SavedPayee(3, PayeeKind.LINE, "0790000003", name = "Eric Ndoli", lastUsedAt = now.minusDays(6)),
            ),
        )
        assertEquals(
            listOf("Home" to "Electricity", "Home" to "Water", "Eric Ndoli" to "Airtime", "Aline …001" to null, "Aline …022" to null, "Eric" to null),
            state.again.map { it.name to it.under },
        )
    }

    @Test
    fun `calls everyone by as few words as tell them apart`() {
        fun called(vararg names: String, kind: PayeeKind = PayeeKind.NUMBER): List<String> {
            val payees = names.mapIndexed { i, name -> KnownPayee(kind, if (kind == PayeeKind.SHOP) "05${100 + i}" else "0780000${100 + i}", momoName = name) }
            val short = PayTab.shortNames(payees)
            return payees.map { short.getValue(it.key) }
        }
        assertEquals(listOf("Aline", "Eric"), called("ALINE UWASE", "ERIC NDOLI"))
        assertEquals("two people of one first name", listOf("Jean M.", "Jean H.", "Eric"), called("JEAN MUGISHA", "JEAN HABIMANA", "ERIC NDOLI"))
        assertEquals("and of the same names", listOf("Diane …100", "Diane …101"), called("Diane K.", "Diane K."))
        assertEquals("nor does an initial alone say who it is", listOf("J. Mugisha", "Jo Ann"), called("J. MUGISHA", "JO ANN"))
        assertEquals("a shop", listOf("Hillview M.", "Hillview C.", "The Hub"), called("HILLVIEW MARKET 05100", "HILLVIEW CORNER 05101", "THE HUB 05102", kind = PayeeKind.SHOP))
        val nameless = KnownPayee(PayeeKind.NUMBER, "0780000009")
        assertEquals("a number stays whole", "0780 000 009", PayTab.shortNames(listOf(nameless)).getValue(nameless.key))
    }

    @Test
    fun `says what each got the last time, or what it is for where no message tells`() {
        val state = tab(
            sent("ALINE UWASE", "250780000001", now.minusDays(1)).copy(amountMinor = 12_000),
            sent("ALINE UWASE", "250780000001", now.minusDays(9)).copy(amountMinor = 7_500),
            power(now.minusDays(2), "12345-67890-11111-22222", "12345678901").copy(amountMinor = 10_500),
            saved = listOf(
                SavedPayee(1, PayeeKind.METER, "12345678901", name = "Home", lastUsedAt = now.minusDays(2)),
                SavedPayee(2, PayeeKind.METER, "99999999999", name = "Shop", lastUsedAt = now.minusDays(3)),
                SavedPayee(3, PayeeKind.WATER, "30001234", name = "Parents", lastUsedAt = now.minusDays(4)),
            ),
        )
        assertEquals(
            listOf(Triple("Aline", 12_000L, null), Triple("Home", 10_500L, null), Triple("Shop", null, "Electricity"), Triple("Parents", null, "Water")),
            state.again.map { Triple(it.name, it.lastMinor, it.under) },
        )
    }

    @Test
    fun `offers only what has nothing left to say but how much`() {
        val state = tab(
            sent("DAVID GASANA", "*********009", now.minusDays(1)),
            sent("DAVID GASANA", "*********009", now.minusDays(2)),
            paid("Airtime", now.minusDays(1), Template.MOMO_BILL_PAYMENT),
            saved = listOf(
                SavedPayee(1, PayeeKind.BANK, "20000000123", name = "I&M Bank", lastUsedAt = now.minusDays(1)),
                SavedPayee(2, PayeeKind.METER, "12345678901", name = "Never paid"),
            ),
        )
        assertEquals("no number, your own line, your bank, and a meter that was only typed", emptyList<Any>(), state.offers())
    }

    @Test
    fun `a number goes by the network you said it is on`() {
        val moved = SavedPayee(1, PayeeKind.NUMBER, "0780000001", name = "Aline", network = Network.AIRTEL, lastUsedAt = now.minusDays(1))
        assertEquals(listOf("Aline" to PayRoute.EKASH_NUMBER), tab(saved = listOf(moved)).offers())
    }

    @Test
    fun `offers no more than you can look through`() {
        val everyone = (1..30L).map { SavedPayee(it, PayeeKind.NUMBER, "07800001%02d".format(it), lastUsedAt = now.minusDays(it)) }
        assertEquals((1..10).map { "0780 000 1%02d".format(it) }, tab(saved = everyone).again.map { it.payee.name })
    }

    @Test
    fun `the last token stands out until you had time to type it in`() {
        val home = SavedPayee(1, PayeeKind.METER, "12345678901", name = "Home")
        val older = power(now.minusDays(30), "11111-11111-11111-11111")
        val fresh = tab(older, power(now.minusDays(2), "12345-67890-11111-22222", "12345678901"), saved = listOf(home))
        assertTrue(fresh.tokenIsNew)
        assertEquals(2, fresh.tokens)
        assertEquals(TokenUi("12345-67890-11111-22222", "27.9", "Home"), fresh.token?.token)
        assertEquals("the payment it came with", 5_000L to 2L, fresh.token?.let { it.amountMinor to it.txId })

        val before = tab(older, power(now.minusDays(4), "12345-67890-11111-22222", "12345678901"))
        assertFalse(before.tokenIsNew)
        assertEquals("meter 12345678901", before.token?.token?.meter)

        val none = tab(paid("MTN Cash Power", now, Template.MOMO_BILL_PAYMENT))
        assertNull("a message without one", none.token)
        assertFalse(none.tokenIsNew)
        assertEquals(0, none.tokens)
    }

    @Test
    fun `lists every token, the newest first`() {
        val ledger = AnalyticsRepository.build(
            listOf(power(now.minusDays(1), "33333-33333-33333-33333"), power(now.minusDays(9), "22222-22222-22222-22222"), power(now.minusDays(40), "11111-11111-11111-11111")),
            SampleData.wallets, emptyList(),
        )
        assertEquals(listOf("33333", "22222", "11111"), PayTab.tokens(PayData(emptyList(), ledger)).map { it.token.digits.take(5) })
    }

    @Test
    fun `the bank's logo is that of the account you move money to`() {
        fun account(name: String?, daysAgo: Long) = SavedPayee(daysAgo, PayeeKind.BANK, "2000000012$daysAgo", name = name, lastUsedAt = now.minusDays(daysAgo))
        val both = setOf(Wallet.MOMO, Wallet.IM_BANK)
        assertEquals(Company.IM_BANK, tab(saved = listOf(account("I&M Bank", 1))).bank)
        assertEquals("the one used last", Company.IM_BANK, tab(saved = listOf(account("Lakeside Bank", 5), account("I&M Bank", 1))).bank)
        assertNull("another bank than the one the app follows", tab(saved = listOf(account("Lakeside Bank", 1), account("I&M Bank", 5)), wallets = both).bank)
        assertEquals("no account yet: most likely the one the app follows", Company.IM_BANK, tab(wallets = both).bank)
        assertNull(tab().bank)
    }
}
