package app.myfinance.ingest.binance

import app.myfinance.budget.BudgetWatcher
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.Money
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.WalletDao
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.MessageIngestor
import app.myfinance.ingest.imap.AlertEmail
import app.myfinance.ingest.imap.AlertEmails
import app.myfinance.ingest.imap.AlertMailbox
import app.myfinance.ingest.imap.GmailWatch
import app.myfinance.ingest.imap.ImapProblem
import app.myfinance.ingest.imap.MailSearch
import app.myfinance.ingest.imap.ReadEmails
import app.myfinance.insights.UsdtRates
import app.myfinance.parser.BinanceCardEmail
import app.myfinance.parser.CardPayment
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import app.myfinance.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads Binance's emails about payments with its card in the Gmail you connected, once you turned that on: a read-only
 * key isn't told about them. Each payment goes on the Binance account in USDT. What was paid in dollars counts one for
 * one and other currencies at the price of the day, so Binance itself can have taken a little more or less.
 */
@Singleton
class CardEmailSync @Inject constructor(
    private val settings: SettingsRepository,
    private val ingestor: MessageIngestor,
    private val analytics: AnalyticsRepository,
    private val prices: DailyPrices,
    transactions: TransactionDao,
    wallets: WalletDao,
    private val budgets: BudgetWatcher,
    private val widgets: WidgetUpdater,
) {
    private val entries = BinanceEntries(transactions, wallets)

    /** Reads what is new in [mailbox] since the last time. True when it had to stop and trying again soon can help. */
    suspend fun check(mailbox: AlertMailbox, startedAt: Instant = Instant.now()): Boolean {
        val before = settings.current()
        if (!before.cardEmails) return false
        ingestor.walletId(Wallet.BINANCE, BinanceOrders.CURRENCY)
        val since = AlertEmails.syncSince(startedAt, before.cardEmailsLastMs, before.cardEmailsReachedMs)
        val usdt = UsdtPrices(prices)
        val nowMs = startedAt.toEpochMilli()
        var added = 0
        return try {
            withContext(Dispatchers.IO) {
                val found = mailbox.find(SEARCH, since)
                val known = before.cardEmailsRead.within(mailbox.validity)
                for (uids in found.filter { it !in known }.chunked(AlertEmails.BATCH)) {
                    val emails = mailbox.read(uids)
                    for (one in emails) if (save(one, usdt, nowMs)) added++
                    emails.lastOrNull()?.let { settings.recordCardEmailsReached(it.sentAt.toEpochMilli()) }
                }
                settings.recordCardEmails(nowMs, ReadEmails.after(mailbox.validity, found))
            }
            false
        } catch (e: ImapProblem) {
            settings.recordCardEmailsError(e.message.orEmpty())
            true
        } catch (e: BinanceProblem) {
            settings.recordCardEmailsError(e.message.orEmpty())
            e.retry
        } finally {
            if (added > 0) {
                budgets.checkSoon()
                widgets.refresh()
            }
        }
    }

    /** Whether the ledger is different now. Throws a [BinanceProblem] when a price has to wait for a connection. */
    private suspend fun save(email: AlertEmail, prices: UsdtPrices, nowMs: Long): Boolean {
        // Gmail finds emails by the words in them, so it is looked at again here.
        if (!BinanceCardEmail.isPayment(email.from, email.subject)) return false
        val payment = BinanceCardEmail.parse(email.subject, email.body, email.sentAt.atOffset(ZoneOffset.UTC))
            ?: return keepForReview(email, "The app couldn't read what was paid.", nowMs)
        val key = keyOf(payment)
        if (entries.knows(key)) return false
        val usdt = inUsdt(payment, prices)
            ?: return keepForReview(email, "The app has no price for ${payment.currency}. Add what Binance took under Binance, Spent.", nowMs)
        return entries.save(
            BinanceEntry(
                template = Template.BINANCE_CARD_PAYMENT,
                direction = Direction.DEBIT,
                kind = TxKind.EXPENSE,
                usdt = usdt,
                atMs = payment.at.toInstant().toEpochMilli(),
                source = SourceChannel.EMAIL,
                dedupKey = key,
                with = BinanceCardEmail.shopName(payment.merchant),
                description = "Card payment of ${Money.format(Money.toMinor(payment.amount, payment.currency), payment.currency)}"
                    .takeIf { payment.currency !in DOLLARS },
            ),
            nowMs,
        )
    }

    private suspend fun inUsdt(payment: CardPayment, prices: UsdtPrices): BigDecimal? {
        if (payment.currency == "RWF") {
            // Binance has no price for francs, but your own buys and sales do.
            val rates = UsdtRates.of(analytics.snapshot().rows.map { it.categorized.txn }, settings.current().savedUsdtRate())
            val rate = rates.at(payment.at.atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()) ?: return null
            return payment.amount.divide(rate.rwfPerUsdt, USDT_DIGITS, RoundingMode.HALF_UP)
        }
        val price = try {
            prices.of(payment.currency, payment.at.toInstant().toEpochMilli())
        } catch (e: BinanceProblem) {
            if (e.retry) throw e else null
        }
        return price?.let { payment.amount * it }
    }

    private suspend fun keepForReview(email: AlertEmail, reason: String, nowMs: Long): Boolean {
        ingestor.keepForReview(AlertEmails.toRawMessage(email), reason, nowMs)
        return false
    }

    companion object {
        private val SEARCH = MailSearch(BinanceCardEmail.SENDER, BinanceCardEmail.SUBJECT)
        private val DOLLARS = setOf("USD", BinanceOrders.CURRENCY)
        private const val USDT_DIGITS = 6

        /** The same payment has the same time, amount and shop however often its email is read. */
        fun keyOf(payment: CardPayment): String =
            "BINANCE:card:${payment.at.toInstant()}:${payment.amount.stripTrailingZeros().toPlainString()}${payment.currency}:${payment.merchant}"
    }
}

/** Your switch for reading Binance's card emails: off until you turn it on. */
@Singleton
class CardEmails @Inject constructor(
    private val settings: SettingsRepository,
    private val ledger: LedgerRepository,
    private val gmail: GmailWatch,
) {
    suspend fun turn(on: Boolean) {
        settings.setCardEmails(on)
        if (!on) return
        ledger.ensureWallet(Wallet.BINANCE, BinanceOrders.CURRENCY)
        gmail.lookNow()
    }
}
