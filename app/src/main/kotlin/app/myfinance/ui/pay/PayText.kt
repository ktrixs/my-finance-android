package app.myfinance.ui.pay

import app.myfinance.data.Money
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.FilledIn
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MtnCodes
import app.myfinance.pay.Opened
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PhoneNumbers
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The words of the Pay screen. Amounts in here are the ones you are typing, so they are never hidden. */
object PayText {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    fun money(minor: Long): String = Money.format(minor, "RWF")

    /** Under a name: "0780 000 001 · 6 payments", "Number ends in 996 · 1 payment", "Code 05234". */
    fun about(payee: KnownPayee): String {
        val times = when (payee.times) {
            0 -> null
            1 -> "1 payment"
            else -> "${payee.times} payments"
        }
        return listOfNotNull(number(payee), times).joinToString(" · ")
    }

    /** Their number, code or account, or what is missing of it. */
    fun number(payee: KnownPayee): String {
        val digits = payee.digits
        val nameless = payee.given == null && payee.momoName == null
        return when (payee.kind) {
            PayeeKind.NUMBER -> when {
                digits != null -> if (nameless) "New number" else PhoneNumbers.spaced(digits)
                payee.numberEnd != null -> "Number ends in ${payee.numberEnd}"
                else -> "Number needed"
            }
            PayeeKind.SHOP -> when {
                digits != null -> if (nameless) "New code" else "Code $digits"
                else -> "Code needed"
            }
            PayeeKind.BANK -> digits?.let(BankAccounts::masked).orEmpty()
        }
    }

    /** What to look at in MTN's window before typing the PIN, for this payee. */
    fun check(state: PayUiState): String? {
        val payee = state.payee?.takeIf { it.digits != null } ?: return null
        val name = payee.nameAtMtn ?: payee.name.takeIf { payee.given == null && payee.momoName != null }
        return when {
            name != null -> sentence("MTN should show the name $name")
            state.first && payee.kind == PayeeKind.BANK -> "First time to this account: try a small amount, and check the name MTN shows before you type your PIN."
            state.first -> "First time: check the name MTN shows before you type your PIN."
            else -> null
        }
    }

    /** What still has to be filled in; null when nothing does. */
    fun missing(state: PayUiState): String? = when (state.missing) {
        Missing.PAYEE -> when (state.kind) {
            PayeeKind.NUMBER -> "Pick someone, or type their number"
            PayeeKind.SHOP -> "Pick a shop, or type its MoMoPay code"
            PayeeKind.BANK -> "Add your account first"
        }
        Missing.DIGITS -> state.payee?.let { if (it.kind == PayeeKind.SHOP) "Type the MoMoPay code of ${it.name}" else "Type the number of ${it.name}" }
        Missing.AMOUNT -> if (state.tooLarge) "MoMo sends at most ${money(MtnCodes.MOST)} at a time" else "Type how much"
        null -> null
    }

    fun button(state: PayUiState, amountMinor: Long?): String {
        val verb = if (state.kind == PayeeKind.BANK) "Move" else "Pay"
        return if (amountMinor == null) verb else "$verb ${money(amountMinor)}"
    }

    /** What MTN's window will ask for, so that nothing there comes as a surprise. */
    fun asks(kind: PayeeKind, filledIn: FilledIn): String = when (filledIn) {
        FilledIn.NOTHING -> "Next, MTN asks for ${theDigits(kind)}, how much and your PIN. The ${digitsWord(kind)} gets copied for you to paste."
        else -> "Next, MTN ${asked(filledIn)}. This app never sees it."
    }

    private fun asked(filledIn: FilledIn) = if (filledIn == FilledIn.ALL) "asks for your PIN" else "asks how much and for your PIN"

    /** Who a payment goes to, in one line: "to Aline, 0780 000 001". */
    fun toWhom(payment: StartedUi): String = listOfNotNull("to ${payment.name}", payment.to).joinToString(", ")

    /** One thing to do in MTN's window. */
    data class Step(val title: String, val text: String)

    /** What to do, one after the other. MTN has to be told whatever the code leaves out. */
    fun steps(payment: StartedUi, opened: Opened? = null): List<Step> = buildList {
        if (opened == Opened.IN_DIALER) add(Step("Tap the call button", "The code is already filled in."))
        if (payment.filledIn == FilledIn.NOTHING) add(Step("Paste ${theDigits(payment.kind)}", copied(payment)))
        if (payment.filledIn != FilledIn.ALL) add(Step("Type the amount", "${payment.amountMinor}"))
        add(
            Step(
                "Check the name MTN shows",
                when {
                    payment.nameAtMtn != null -> sentence("It should be ${payment.nameAtMtn}")
                    payment.kind == PayeeKind.BANK -> "It should be your own."
                    else -> "It should be who you mean to pay. If it isn't, cancel there."
                },
            ),
        )
        add(Step("Type your MoMo PIN there", "This app never sees it. Once it's paid, this page says so."))
    }

    private fun copied(payment: StartedUi): String {
        val what = when (payment.kind) {
            PayeeKind.NUMBER -> PhoneNumbers.spaced(payment.digits)
            PayeeKind.SHOP -> payment.digits
            PayeeKind.BANK -> "It"
        }
        return "$what is copied for you. Press and hold where you type, then tap Paste."
    }

    /**
     * What to do when MTN refuses the code, which this app can't see happen. It says all of it: once MTN's window is
     * open again, it covers the steps. [surer] is what the next code has filled in.
     */
    fun refused(payment: StartedUi, surer: FilledIn): String = when (surer) {
        FilledIn.NOTHING ->
            "Use MTN's own menu, like before. The ${digitsWord(payment.kind)} gets copied: press and hold to paste it there, then type " +
                "${payment.amountMinor}, then your PIN."
        else -> "Let MTN ask how much, like before. Type ${payment.amountMinor} there, then your PIN."
    }

    fun openSurer(surer: FilledIn): String = if (surer == FilledIn.NOTHING) "Open MTN's menu" else "Open it without the amount"

    /** When MTN refuses the code it tells people to dial itself, nothing on this side is left to change. */
    fun refusedAnyway(kind: PayeeKind): String =
        "MTN may have trouble right now, or can't pay this ${digitsWord(kind)}. Try later, or call MTN on 100."

    /** After a payment went through: what the app can fill in too, the next time. */
    fun typeLess(kind: PayeeKind, more: FilledIn): String {
        val what = if (more == FilledIn.ALL) "the amount" else theDigits(kind)
        return "The app can fill in $what too, so that MTN only ${asked(more)}. If MTN refuses that, nothing is paid, and the app goes back to this way."
    }

    /** What you said yes to in [typeLess]. */
    fun lessNextTime(more: FilledIn): String = "The next time, MTN only ${asked(more)}."

    private fun theDigits(kind: PayeeKind): String = when (kind) {
        PayeeKind.NUMBER -> "the number"
        PayeeKind.SHOP -> "the shop's code"
        PayeeKind.BANK -> "your account number"
    }

    /** A name at the end can bring its own full stop: MoMo writes "Diane K.". */
    private fun sentence(text: String): String = if (text.endsWith('.')) text else "$text."

    /** What a payee's digits are called. */
    fun digitsWord(kind: PayeeKind): String = when (kind) {
        PayeeKind.NUMBER -> "number"
        PayeeKind.SHOP -> "code"
        PayeeKind.BANK -> "account number"
    }

    /** Paying the same again within minutes. */
    fun same(same: SamePayment, payee: KnownPayee): String {
        val time = same.at.format(TIME)
        return if (same.confirmed) {
            "You already paid ${payee.name} this amount at $time. This would be a second payment."
        } else {
            "You opened this same payment at $time and MoMo hasn't said how it went. Make sure before you pay again."
        }
    }
}
