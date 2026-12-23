package app.myfinance.ui.pay

import app.myfinance.data.Money
import app.myfinance.pay.BankAccounts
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

    /** One thing to do in MTN's window. */
    data class Step(val title: String, val text: String)

    /** What to do, one after the other. [byMenu] when MTN's own menu was opened, which still has to be told who and how much. */
    fun steps(payment: StartedUi, opened: Opened?, byMenu: Boolean = false): List<Step> = buildList {
        if (opened == Opened.IN_DIALER) add(Step("Tap the call button", "The code is already filled in."))
        if (byMenu) {
            add(Step("Paste ${theDigits(payment.kind)}", copied(payment)))
            add(Step("Type the amount", "${payment.amountMinor}"))
        }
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
        val shown = when (payment.kind) {
            PayeeKind.NUMBER -> ": ${PhoneNumbers.spaced(payment.digits)}"
            PayeeKind.SHOP -> ": ${payment.digits}"
            PayeeKind.BANK -> ""
        }
        return "It's copied$shown. Press and hold where you type, then tap Paste."
    }

    /**
     * Another way when MTN refuses the code, which this app can't see happen. It says all there is to do: once the menu
     * is open, it covers the steps.
     */
    fun refused(payment: StartedUi): String =
        "Try MTN's own menu instead. ${theDigits(payment.kind).replaceFirstChar(Char::uppercase)} gets copied: press and hold to paste it " +
            "there, then type ${payment.amountMinor}, then your PIN."

    /** When MTN's own menu refuses it too, nothing on this side is left to change. */
    fun refusedInMenu(kind: PayeeKind): String =
        "Then the code isn't the problem. MTN may have trouble right now, or can't pay this ${digitsWord(kind)}. Try later, or call MTN on 100."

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
