package app.myfinance.pay

import app.myfinance.insights.Categorized
import app.myfinance.insights.Categorizer
import app.myfinance.insights.Txn
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.TxKind
import app.myfinance.parser.Wallet
import java.time.LocalDateTime

/** Made-up payments for tests. Names, numbers and codes are invented. */
object Payments {
    private var nextId = 1L

    val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 21, 18, 30)

    fun payment(
        template: Template,
        name: String?,
        amount: Long,
        at: LocalDateTime = NOW,
        phone: String? = null,
        bank: String? = null,
        fee: Long = 0,
        kind: TxKind = TxKind.EXPENSE,
        direction: Direction = Direction.DEBIT,
        currency: String = "RWF",
    ) = Txn(
        id = nextId++,
        wallet = Wallet.MOMO,
        direction = direction,
        kind = kind,
        template = template,
        source = SourceChannel.SMS,
        amountMinor = amount,
        feeMinor = fee,
        currency = currency,
        at = at,
        counterparty = name,
        counterpartyPhone = phone,
        counterpartyBank = bank,
    )

    fun toPerson(name: String?, amount: Long, at: LocalDateTime = NOW, phone: String? = null, fee: Long = 0) =
        payment(Template.MOMO_P2P_SENT, name, amount, at, phone = phone, fee = fee)

    fun toShop(name: String, amount: Long, at: LocalDateTime = NOW) = payment(Template.MOMO_MERCHANT_PAYMENT, name, amount, at)

    fun byEkash(name: String?, bank: String?, amount: Long, at: LocalDateTime = NOW, fee: Long = 20) =
        payment(Template.MOMO_BANK_TRANSFER, name, amount, at, bank = bank, fee = fee)

    fun categorized(vararg txns: Txn): List<Categorized> = Categorizer(history = txns.toList()).categorizeAll(txns.toList())
}
