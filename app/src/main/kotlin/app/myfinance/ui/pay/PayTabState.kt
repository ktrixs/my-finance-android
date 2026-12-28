package app.myfinance.ui.pay

import androidx.compose.runtime.Immutable
import app.myfinance.data.LedgerRow
import app.myfinance.data.WalletSummary
import app.myfinance.parser.Wallet
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PhoneNumbers
import app.myfinance.ui.components.Company
import java.time.Duration

/** Someone or something to pay again: all that is left to say is how much, and that is mostly as much as the last time. */
@Immutable
data class PayAgain(
    val payee: KnownPayee,
    val route: PayRoute,
    /** What they are called, in as few words as tell them apart: "Aline", "Diane …202" for one of two Diane K. */
    val name: String = payee.name,
    /** What you paid them last. */
    val lastMinor: Long? = null,
    /** What it is for, where the app doesn't know how much it was: "Water" for one Home. */
    val under: String? = null,
)

/** An electricity token, and the payment that brought it. */
@Immutable
data class BoughtToken(val txId: Long, val token: TokenUi, val amountMinor: Long, val at: Long, val utcOffsetSeconds: Int)

/** What the Pay tab shows. */
@Immutable
data class PayTabState(
    val loading: Boolean = true,
    /** MoMo's balance as its last message stated it, and when. */
    val momoMinor: Long? = null,
    val momoAt: Long? = null,
    /** Whose logo stands for your own bank; null when the app has none for it. */
    val bank: Company? = null,
    val again: List<PayAgain> = emptyList(),
    /** The electricity you bought last. */
    val token: BoughtToken? = null,
    /** Bought so short ago that it may still have to be typed into the meter. */
    val tokenIsNew: Boolean = false,
    /** How many tokens there are in all. */
    val tokens: Int = 0,
)

/** Works out the Pay tab from what paying knows. */
object PayTab {
    /** As many as you can look through at a glance. */
    private const val AGAIN = 10

    /** Whom and what you pay with nothing left to say but how much. Your own line and your bank have a button already. */
    private val AGAIN_KINDS = listOf(PayeeKind.NUMBER, PayeeKind.SHOP, PayeeKind.LINE, PayeeKind.METER, PayeeKind.WATER, PayeeKind.TV, PayeeKind.CANALBOX)

    /** As much of a number as it takes to know whose it is. */
    private const val NUMBER_END = 3

    /** Fewer letters than this don't say who it is: "Jo Ann" stays whole, and so does "The Hub". */
    private const val PERSON_LETTERS = 3
    private const val SHOP_LETTERS = 4

    /** Long enough to get home to the meter, or to hear that the token wasn't typed in after all. */
    private val NEW: Duration = Duration.ofDays(3)

    fun build(data: PayData, now: Long): PayTabState {
        val tokens = tokens(data)
        val last = tokens.firstOrNull()
        return PayTabState(
            loading = false,
            momoMinor = data.momoMinor,
            momoAt = data.momoAt,
            bank = bank(data.accounts, data.summaries),
            again = again(data),
            token = last,
            tokenIsNew = last != null && now - last.at < NEW.toMillis(),
            tokens = tokens.size,
        )
    }

    /** The regular ones first, whoever you paid last at the front of them. Only those whose number the app knows. */
    private fun again(data: PayData): List<PayAgain> {
        val payees = AGAIN_KINDS.flatMap(data::known)
            .filter { !it.digits.isNullOrEmpty() && it.lastAt != null }
            .sortedWith(compareByDescending<KnownPayee> { it.isRegular }.thenByDescending { it.lastAt })
            .take(AGAIN)
        val names = shortNames(payees)
        return payees.map { payee ->
            val last = payee.lastAmounts.firstOrNull()
            PayAgain(
                payee,
                PayRoute.of(payee.kind, payee.network ?: PhoneNumbers.network(payee.digits!!) ?: Network.MTN),
                names.getValue(payee.key),
                last,
                under = Bills.of(payee.kind)?.title.takeIf { last == null },
            )
        }
    }

    /**
     * What to call each of [payees] in as few words as tell them apart, by their key: the first name, or with the initial
     * of the next where two share it. MoMo cuts names short, so two people can well be the same "Diane K.": those have
     * the end of their number. A bill goes by what you called it, and has a picture of its own.
     */
    internal fun shortNames(payees: List<KnownPayee>): Map<String, String> {
        val (bills, others) = payees.partition { Bills.of(it.kind) != null }
        val first = others.associateWith { shortName(it, more = false) }
        val longer = others.associateWith { payee -> if (first.values.count { it == first[payee] } > 1) shortName(payee, more = true) else first.getValue(payee) }
        val names = others.associate { payee ->
            val shared = longer.values.count { it == longer[payee] } > 1
            payee.key to if (shared) "${first[payee]} …${payee.digits!!.takeLast(NUMBER_END)}" else longer.getValue(payee)
        }
        return names + bills.associate { it.key to it.name }
    }

    /** The first word of a name, or as many as it takes to say something, and with [more] the initial of the one after. */
    private fun shortName(payee: KnownPayee, more: Boolean): String {
        if (payee.given == null && payee.momoName == null) return payee.name
        val words = payee.name.split(' ').filter { it.isNotEmpty() }
        val enough = if (payee.kind == PayeeKind.SHOP) SHOP_LETTERS else PERSON_LETTERS
        val take = (1..words.size).firstOrNull { n -> words.take(n).sumOf { word -> word.count(Char::isLetter) } >= enough } ?: words.size
        val next = words.getOrNull(take)?.firstOrNull { it.isLetterOrDigit() }?.takeIf { more }
        return (words.take(take) + listOfNotNull(next?.let { "${it.uppercase()}." })).joinToString(" ")
    }

    /** Whose logo stands for the bank you move money to: that of the account you used last, or else the one the app follows. */
    fun bank(accounts: List<KnownPayee>, summaries: List<WalletSummary>): Company? = accounts.firstOrNull()?.let(::logoOf)
        ?: Company.of(Wallet.IM_BANK).takeIf { accounts.isEmpty() && summaries.any { it.wallet.type == Wallet.IM_BANK } }

    /** All the electricity bought from MoMo, newest first. */
    fun tokens(data: PayData): List<BoughtToken> {
        val meters = data.known(PayeeKind.METER).mapNotNull { meter -> meter.given?.let { meter.digits!! to it } }.toMap()
        return data.ledger.rows.mapNotNull { bought(it, meters) }.sortedByDescending { it.at }
    }

    private fun bought(row: LedgerRow, meters: Map<String, String>): BoughtToken? =
        TokenUi.of(row.entity, meters)?.let { BoughtToken(row.id, it, row.entity.amountMinor, row.entity.occurredAt, row.entity.utcOffsetSeconds) }
}

/** Whose logo stands for [account], when it is one of yours at a bank the app has a logo for. */
internal fun logoOf(account: KnownPayee): Company? =
    Company.of(Wallet.IM_BANK).takeIf { account.kind == PayeeKind.BANK && account.given == PayForm.MY_BANK }
