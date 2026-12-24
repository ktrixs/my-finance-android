package app.myfinance.pay

import app.myfinance.insights.MatchKeys
import app.myfinance.insights.Txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import java.time.Duration
import java.time.LocalDateTime

/** A payment whose code the app opened, waiting for MoMo's message to say it went through. */
data class WaitingPayment(
    val id: Long,
    val route: PayRoute,
    /** The number, shop's code or account it goes to. */
    val digits: String,
    val amountMinor: Long,
    val startedAt: LocalDateTime,
    /** The payee's name as MoMo wrote it last time; null for someone new. */
    val momoName: String? = null,
    /** You said you didn't pay after all, or MoMo said it failed. A message that it went through still wins. */
    val dropped: Boolean = false,
)

/**
 * Finds the payment a MoMo message is about. The app only opens the code: whether you went on and typed your PIN is
 * something only the message can tell.
 */
object PaymentMatch {
    /** MTN's clock and the phone's can differ a little. */
    val EARLY: Duration = Duration.ofMinutes(2)

    /** Long enough to look for your PIN and try again, short enough not to take a later payment for this one. */
    val LATE: Duration = Duration.ofMinutes(20)

    /**
     * The payment [message] says went through, or null when it is about one the app didn't start. MTN's window may ask
     * how much, so it can end up being another amount than the one filled in here; then the message has to show the
     * payee beyond doubt.
     */
    fun find(message: Txn, waiting: List<WaitingPayment>): WaitingPayment? {
        val (same, other) = waiting.filter { fits(message, it) }.partition { it.amountMinor == message.amountMinor }
        return best(message, same) ?: best(message, other.filter { !it.dropped && showsPayee(message, it) })
    }

    private fun best(message: Txn, payments: List<WaitingPayment>): WaitingPayment? = payments.minWithOrNull(
        compareByDescending<WaitingPayment> { evidence(message, it) }.thenBy { it.dropped }.thenBy { away(it, message.at) },
    )

    /**
     * The payment a message that says "failed" is about. Those come in several wordings and name the payee in none
     * of the reliable ones, so the amount and the time have to do.
     */
    fun findFailed(text: String, at: LocalDateTime, waiting: List<WaitingPayment>): WaitingPayment? {
        val amounts = AMOUNT.findAll(text).mapNotNull { it.groupValues[1].replace(",", "").toLongOrNull() }.toSet()
        return waiting.filter { !it.dropped && it.amountMinor in amounts && isAround(at, it) }.minByOrNull { away(it, at) }
    }

    /** The ways a payment can have gone, by the message MoMo sent about it. None for anything but a payment by MoMo. */
    fun routesOf(t: Txn): Set<PayRoute> {
        if (t.direction != Direction.DEBIT) return emptySet()
        return when (t.template) {
            Template.MOMO_P2P_SENT -> setOf(PayRoute.MOMO_NUMBER)
            Template.MOMO_MERCHANT_PAYMENT, Template.MOMO_REQUEST_TO_PAY -> setOf(PayRoute.MOMO_PAY)
            Template.MOMO_BANK_TRANSFER -> when {
                t.counterpartyBank == null -> EITHER_EKASH
                isAirtel(t.counterpartyBank) -> setOf(PayRoute.EKASH_NUMBER)
                else -> setOf(PayRoute.EKASH_ACCOUNT)
            }
            Template.MOMO_BILL_PAYMENT -> if (namesOnlyEkash(t.counterparty)) EITHER_EKASH else emptySet()
            else -> emptySet()
        }
    }

    /** MoMo has also written eKash payments as a bill paid to "eKash", which doesn't say who got the money. */
    fun namesOnlyEkash(name: String?): Boolean = name != null && MatchKeys.normalize(name).replace(" ", "") == "EKASH"

    private fun isAirtel(bank: String?): Boolean = bank?.startsWith("AIRTEL") == true

    private fun fits(message: Txn, payment: WaitingPayment): Boolean =
        message.currency == "RWF" && payment.route in routesOf(message) && isAround(message.at, payment) && evidence(message, payment) >= 0

    private fun isAround(at: LocalDateTime, payment: WaitingPayment): Boolean =
        !at.isBefore(payment.startedAt.minus(EARLY)) && !at.isAfter(payment.startedAt.plus(LATE))

    private fun away(payment: WaitingPayment, at: LocalDateTime): Duration = Duration.between(payment.startedAt, at).abs()

    /**
     * How sure the message makes it: 2 when it shows this payee's own number or code, 1 when it has the name MoMo
     * wrote before, 0 when it says nothing either way, and -1 when it is about someone else.
     */
    private fun evidence(message: Txn, payment: WaitingPayment): Int {
        val number = when (payment.route) {
            // The digits after a shop's name are most likely its code; other digits there prove nothing.
            PayRoute.MOMO_PAY -> message.counterparty?.let(ShopNames::codeIn)?.let { it == payment.digits }?.takeIf { it }
            PayRoute.EKASH_ACCOUNT -> null
            PayRoute.MOMO_NUMBER, PayRoute.EKASH_NUMBER -> PhoneNumbers.matches(message.counterpartyPhone, payment.digits)
        }
        if (number != null) return if (number) 2 else -1
        return when (sameName(message.counterparty, payment.momoName)) {
            true -> 1
            null -> 0
            false -> -1
        }
    }

    /** By their number or code, or their whole name the way MoMo wrote it before. */
    private fun showsPayee(message: Txn, payment: WaitingPayment): Boolean = when (evidence(message, payment)) {
        2 -> true
        1 -> MatchKeys.normalize(message.counterparty.orEmpty()) == MatchKeys.normalize(payment.momoName.orEmpty())
        else -> false
    }

    /**
     * Whether two names MoMo wrote can be the same payee; null when one of them is missing. One word in common is
     * enough, because MoMo changes how it writes names ("SILAS SIBOMANA" became "Silas S.").
     */
    private fun sameName(name: String?, before: String?): Boolean? {
        if (name.isNullOrBlank() || before.isNullOrBlank() || namesOnlyEkash(name)) return null
        val known = words(before)
        return words(name).any { it in known }
    }

    private fun words(name: String): Set<String> = MatchKeys.normalize(name).split(' ').filter { it.length > 1 }.toSet()

    private val EITHER_EKASH = setOf(PayRoute.EKASH_NUMBER, PayRoute.EKASH_ACCOUNT)
    private val AMOUNT = Regex("""(\d[\d,]*)(?:\.0+)?\s*RWF""", RegexOption.IGNORE_CASE)
}
