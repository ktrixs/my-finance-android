package app.myfinance.ui.pay

import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.insights.Categories
import app.myfinance.insights.CategorySource
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.Billers
import app.myfinance.pay.FilledIn
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MtnCodes
import app.myfinance.pay.Network
import app.myfinance.pay.OWN_LINE
import app.myfinance.pay.Opened
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PaymentMatch
import app.myfinance.pay.PhoneNumbers
import app.myfinance.pay.SimCard
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The words of the Pay screen. Amounts in here are the ones you are typing, so they are never hidden. */
object PayText {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    /** Every way to pay someone, in the order it is offered. The bills have a list of their own ([Bills.ALL]). */
    val ROUTES = listOf(PayRoute.MOMO_NUMBER, PayRoute.EKASH_NUMBER, PayRoute.MOMO_PAY, PayRoute.EKASH_ACCOUNT)

    fun money(minor: Long): String = Money.format(minor, "RWF")

    /** Who gets the money, in as few words as fit on a button. */
    fun route(route: PayRoute): String = when (route) {
        PayRoute.MOMO_NUMBER -> "MTN"
        PayRoute.EKASH_NUMBER -> "Airtel"
        PayRoute.MOMO_PAY -> "A shop"
        PayRoute.EKASH_ACCOUNT -> "My bank"
        else -> bill(route.to).title
    }

    private fun bill(kind: PayeeKind): Bill = checkNotNull(Bills.of(kind)) { "$kind is no bill" }

    /** What to tap to pay such a payment again; null for one that comes only once. */
    fun again(route: PayRoute): String? = when (route.to) {
        PayeeKind.BANK -> "Move money again"
        PayeeKind.LINE, PayeeKind.METER, PayeeKind.BUNDLES -> "Buy again"
        PayeeKind.IREMBO, PayeeKind.TAXES -> null
        else -> "Pay again"
    }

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
            PayeeKind.BUNDLES -> OWN
            PayeeKind.LINE -> when {
                digits == OWN_LINE -> OWN
                nameless -> "New number"
                else -> digits?.let(PhoneNumbers::spaced).orEmpty()
            }
            // With no name to show above it, the number itself is there already.
            else -> if (nameless) bill(payee.kind).number?.name.orEmpty() else billNumber(payee.kind, digits.orEmpty()).orEmpty()
        }
    }

    private const val OWN = "The line your MoMo is on"

    /** What the one field that takes anyone is called. */
    const val ANYONE = "Name, number or shop code"

    /**
     * Under a name where anyone fits, so that it also says what they are: "MTN, 0780 000 001", "Shop, code 05234",
     * "Electricity, meter 12345678901".
     */
    fun found(payee: KnownPayee): String {
        val digits = payee.digits.orEmpty()
        val nameless = payee.given == null && payee.momoName == null
        val new = payee.times == 0 && payee.lastAt == null
        val network = (payee.network ?: PhoneNumbers.network(digits))?.let(::name)
        return when (payee.kind) {
            // A number without a name is there already, as its name.
            PayeeKind.NUMBER -> when {
                digits.isEmpty() -> number(payee)
                nameless -> listOfNotNull(if (new) "A new number" else "A number you paid", network?.let { "on $it" }).joinToString(", ")
                else -> listOfNotNull(network, PhoneNumbers.spaced(digits)).joinToString(", ")
            }
            PayeeKind.SHOP -> if (nameless) "A MoMoPay code" else "Shop, ${number(payee).replaceFirstChar { it.lowercase() }}"
            PayeeKind.BANK -> "Your own account, ${number(payee)}"
            else -> listOfNotNull(bill(payee.kind).title, number(payee).replaceFirstChar { it.lowercase() }.takeIf { it.isNotEmpty() }).joinToString(", ")
        }
    }

    /** Over those you paid before, and over what they got. */
    const val BEFORE = "Paid before"
    const val LAST_TIME = "Last time"

    /** What a bill is one of, here and on the Pay tab. */
    const val BILLS = "Bills and top-ups"

    /** Under digits that are a shop's code as well as the beginning of a number. */
    const val OR_SHOP = "If that is a MoMoPay code"

    /** Of a number that nothing tells the network of. */
    const val WHICH_NETWORK = "Is this number on MTN or on Airtel?"

    /** The answers to [WHICH_NETWORK], and the way to pay that goes with each. */
    val WALLETS: List<Pair<String, PayRoute>> get() = Network.entries.map { wallet(it) to PayRoute.of(PayeeKind.NUMBER, it) }

    /** "Meter 12345678901". */
    private fun billNumber(kind: PayeeKind, digits: String): String? = Billers.numberFor(kind, digits)?.replaceFirstChar { it.uppercase() }

    /** What a bill is for, and then its number where that says more: "Electricity for Home" and "Meter 12345678901". */
    fun billFor(payee: KnownPayee): Pair<String, String?> {
        val title = bill(payee.kind).title
        val digits = payee.digits.orEmpty()
        return when {
            payee.kind == PayeeKind.BUNDLES || (payee.kind == PayeeKind.LINE && digits == OWN_LINE) -> "$title for your own line" to null
            payee.kind == PayeeKind.LINE -> "$title for ${payee.name}" to PhoneNumbers.spaced(digits).takeIf { payee.given != null }
            else -> (if (payee.given == null) title else "$title for ${payee.given}") to billNumber(payee.kind, digits)
        }
    }

    /** What to look at in MTN's window before typing the PIN, for this payee. */
    fun check(state: PayUiState): String? {
        val payee = state.payee?.takeIf { it.digits != null } ?: return null
        if (payee.kind == PayeeKind.LINE) {
            return "This number starts like an Airtel number. MTN may refuse airtime for it.".takeIf { payee.digits?.let(PhoneNumbers::network) == Network.AIRTEL }
        }
        if (payee.kind.isBill) return null
        val name = payee.nameAtMtn ?: payee.name.takeIf { payee.given == null && payee.momoName != null }
        return when {
            name != null -> sentence("MTN should show the name $name")
            state.first && payee.kind == PayeeKind.BANK -> "First time to this account: try a small amount, and check the name MTN shows before you type your PIN."
            state.first -> "First time: check the name MTN shows before you type your PIN."
            else -> null
        }
    }

    /** How the money gets to their number, where that isn't what you'd expect, or isn't what you chose; null otherwise. */
    fun network(state: PayUiState): String? {
        val starts = state.startsLike
        return when {
            starts == null -> "By eKash, from your MoMo to their Airtel Money.".takeIf { state.network == Network.AIRTEL && !state.anyone }
            starts == state.network -> "This number starts like an ${name(starts)} number, so it goes ${if (starts == Network.MTN) "by MoMo" else "by eKash"}."
            else -> "This number starts like an ${name(starts)} number. Is it really on ${wallet(other(starts))}?"
        }
    }

    /** What to tap when [network] is wrong about a number, and the way to pay that goes with it. */
    fun otherNetwork(state: PayUiState): Pair<String, PayRoute>? {
        val network = state.network?.takeIf { state.startsLike != null || state.networkByStart } ?: return null
        val instead = other(network)
        return "It's on ${wallet(instead)}" to PayRoute.of(PayeeKind.NUMBER, instead)
    }

    private fun other(network: Network) = if (network == Network.MTN) Network.AIRTEL else Network.MTN

    private fun name(network: Network) = if (network == Network.MTN) "MTN" else "Airtel"

    private fun wallet(network: Network) = if (network == Network.MTN) "MTN MoMo" else "Airtel Money"

    /** What still has to be filled in; null when nothing does. */
    fun missing(state: PayUiState): String? = when (state.missing) {
        Missing.SIM -> "Choose the SIM your MoMo is on"
        Missing.PAYEE -> when {
            state.anyone -> "Choose who gets it"
            state.kind == PayeeKind.NUMBER || state.kind == PayeeKind.LINE -> "Pick someone, or type a number"
            state.kind == PayeeKind.SHOP -> "Pick a shop, or type its code"
            state.kind == PayeeKind.BANK -> "Add your account first"
            else -> "Type ${theDigits(state.kind)}"
        }
        Missing.DIGITS -> if (state.kind == PayeeKind.SHOP) "Type its MoMoPay code" else "Type their number"
        Missing.NETWORK -> "Choose MTN or Airtel"
        Missing.AMOUNT -> if (state.tooLarge) "At most ${money(MtnCodes.MOST)} at a time" else "Type how much"
        null -> null
    }

    /** Where a list of people or shops would be, when there is no one in it. [route] is null where it could have anyone in it. */
    fun nobody(nothingTyped: Boolean, route: PayRoute?): String {
        val shop = route == PayRoute.MOMO_PAY
        return when {
            route == null && !nothingTyped -> "No one like that yet. Type the whole number, or a shop's code."
            route == null -> "Type a number or a shop's code, or pick someone from your contacts. Whoever you paid before shows up here."
            !nothingTyped -> "No one like that yet. Type the whole ${if (shop) "code" else "number"}."
            shop -> "Type the code a shop shows for MoMoPay. Shops you paid before show up here."
            route == PayRoute.EKASH_NUMBER -> "Type a number that starts with 072 or 073, or pick someone from your contacts. People you paid on Airtel show up here."
            else -> "Type a number, or pick someone from your contacts. People you paid before show up here."
        }
    }

    /** What it will be filed under, as the lists will have it. */
    fun filed(filed: Filed): String = when (filed.source) {
        CategorySource.UNSORTED -> "What is it for?"
        CategorySource.GUESS -> "${filed.category.name} (guess)"
        else -> filed.category.name
    }

    /** Under who gets it, once that is settled: "0780 000 001 · MTN", "Code 052341", "•••• 123". */
    fun goesTo(state: PayUiState, payee: KnownPayee): String = listOfNotNull(number(payee), state.network?.let(::name)).joinToString(" · ")

    fun button(state: PayUiState, amountMinor: Long?): String {
        if (state.kind.isBill && !PayRoute.of(state.kind).asksHowMuch) return bill(state.kind).button
        val verb = if (state.kind == PayeeKind.BANK) "Move" else "Pay"
        return if (amountMinor == null) verb else "$verb ${money(amountMinor)}"
    }

    /** What MoMo charges for a bill, where the app has no amount to work it out from; null when nobody says. */
    fun billFee(state: PayUiState): String? = when {
        state.kind == PayeeKind.TAXES -> "30 to 5,000 RWF, by the amount"
        state.billFee == 0L -> "None"
        else -> state.billFee?.let { "About ${money(it)}" }
    }

    /** What MTN's window will do once it opens for what [state] has filled in. */
    fun next(state: PayUiState): String {
        val bundles = if (state.kind == PayeeKind.BUNDLES) " Choose to pay with MoMo: a bundle paid from your airtime won't be in your lists." else ""
        return asks(state.kind, state.filledIn, state.payee?.digits) + bundles
    }

    /** What MTN's window will ask for, so that nothing there comes as a surprise. [digits] get copied when it asks for them. */
    fun asks(kind: PayeeKind, filledIn: FilledIn, digits: String? = null): String {
        val copied = if (digits == OWN_LINE) "" else " The ${digitsWord(kind)} gets copied for you to paste."
        return when (filledIn) {
            FilledIn.NOTHING -> "Next, choose ${choice(kind)} in MTN's menu. It then ${asked(kind, filledIn)}.$copied"
            FilledIn.KIND -> "Next, MTN ${asked(kind, filledIn)}.$copied"
            else -> "Next, MTN ${asked(kind, filledIn)}. This app never sees it."
        }
    }

    private fun asked(kind: PayeeKind, filledIn: FilledIn) = when {
        filledIn == FilledIn.ALL -> "asks for your PIN"
        filledIn == FilledIn.PAYEE -> if (PayRoute.of(kind).asksHowMuch) "asks how much and for your PIN" else "shows ${bill(kind).shows}, and asks for your PIN"
        kind.isBill -> "asks for ${bill(kind).asks}"
        else -> "asks for ${theDigits(kind)}, how much and your PIN"
    }

    /** What to choose in MTN's whole menu. */
    private fun choice(kind: PayeeKind) = when {
        kind == PayeeKind.SHOP -> "MoMoPay"
        kind.isBill -> bill(kind).menu.first
        else -> "Send money"
    }

    private fun choiceAfter(route: PayRoute) = when (route) {
        PayRoute.MOMO_NUMBER -> "to another MTN number"
        PayRoute.EKASH_NUMBER -> "to an Airtel number, by eKash"
        PayRoute.EKASH_ACCOUNT -> "to a bank account, by eKash"
        PayRoute.MOMO_PAY -> "to pay a shop"
        else -> bill(route.to).menu.second
    }

    /** "SIM 2, MTN Rwandacell". */
    fun sim(card: SimCard): String = listOf(simNumber(card), card.name).filter { it.isNotBlank() }.joinToString(", ")

    private fun simNumber(card: SimCard) = "SIM ${card.slot}"

    /** What was dialled, and on which SIM card where there are two. */
    fun code(payment: StartedUi, sim: SimCard?): String = "The code: ${payment.code}" + if (sim == null) "" else "\nDialled on ${sim(sim)}"

    /** Why Android asks about phone calls. */
    fun asksForCalls(severalSims: Boolean): String {
        val dials = if (severalSims) "dial MTN's code, on the SIM with your MoMo," else "dial MTN's code,"
        return "Whether My Finance may make phone calls. It only uses that to $dials so that MTN's window opens by itself. " +
            "Without it, the code opens in your dialer and you tap call."
    }

    /** Who a payment goes to, or what it is for: "to Aline", "Electricity for Home". */
    fun name(payment: StartedUi): String = if (payment.kind.isBill) payment.name else "to ${payment.name}"

    /** The same with the number, in one line: "to Aline, 0780 000 001". */
    fun toWhom(payment: StartedUi): String = listOfNotNull(name(payment), payment.to).joinToString(", ")

    /** One thing to do in MTN's window. */
    data class Step(val title: String, val text: String)

    /** What to do, one after the other. MTN has to be told whatever the code leaves out. */
    fun steps(payment: StartedUi, opened: Opened? = null, severalSims: Boolean = false): List<Step> = buildList {
        if (opened == Opened.IN_DIALER) {
            add(Step("Tap the call button", "The code is already filled in." + if (severalSims) " Call from the SIM with your MoMo." else ""))
        }
        if (payment.filledIn == FilledIn.NOTHING) add(Step("Choose ${choice(payment.kind)}", "Then ${choiceAfter(payment.route)}."))
        if (payment.filledIn <= FilledIn.KIND) addAll(if (payment.kind.isBill) inMenu(payment) else listOf(Step("Paste ${theDigits(payment.kind)}", copied(payment))))
        if (payment.filledIn != FilledIn.ALL && payment.route.asksHowMuch && payment.kind != PayeeKind.LINE) add(typeAmount(payment))
        if (payment.kind.isBill) {
            add(Step("Check what MTN shows", "Look at ${bill(payment.kind).shows}. If something is wrong, cancel there."))
        } else {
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
        }
        add(Step("Type your MoMo PIN there", "This app never sees it. Once it's paid, this page ${if (payment.kind == PayeeKind.METER) "shows the token" else "says so"}."))
    }

    private fun typeAmount(payment: StartedUi) = Step("Type the amount", "${payment.amountMinor}")

    /** What MTN's menu for a bill asks, one thing after the other. */
    private fun inMenu(payment: StartedUi): List<Step> {
        val number = bill(payment.kind).number
        val paste = when {
            payment.digits.isNotEmpty() -> Step("Paste ${theDigits(payment.kind)}", copied(payment))
            number != null -> Step("Type ${number.the}", number.where)
            else -> null
        }
        return when (payment.kind) {
            PayeeKind.LINE -> listOfNotNull(
                Step("Choose airtime", if (payment.digits == OWN_LINE) "Then for your own number." else "Then for another number."),
                // MTN asks how much before it asks for whom.
                typeAmount(payment),
                paste,
            )
            PayeeKind.TV -> listOfNotNull(Step("Choose your TV company", "Then the package, if MTN asks."), paste)
            PayeeKind.BUNDLES -> listOf(
                Step("Choose a bundle", "MTN shows what there is and what each costs."),
                Step("Choose MoMo to pay", "Paid from your airtime, it won't be in your lists."),
            )
            else -> listOfNotNull(paste)
        }
    }

    private fun copied(payment: StartedUi): String {
        val what = when (payment.kind) {
            PayeeKind.NUMBER, PayeeKind.LINE -> PhoneNumbers.spaced(payment.digits)
            PayeeKind.BANK -> "It"
            else -> payment.digits
        }
        return "$what is copied for you. Press and hold where you type, then tap Paste."
    }

    /**
     * What to do when MTN refuses the code, which this app can't see happen. It says all of it: once MTN's window is
     * open again, it covers the steps. [surer] is what the next code has filled in.
     */
    fun refused(payment: StartedUi, surer: FilledIn): String {
        val amount = "type ${payment.amountMinor}".takeIf { payment.route.asksHowMuch }
        val number = "press and hold to paste it there".takeIf { payment.digits != OWN_LINE }
        // Airtime wants the amount first.
        val order = if (payment.kind == PayeeKind.LINE) listOf("choose airtime", amount, number) else listOf(number, amount)
        val toDo = order.filterNotNull().ifEmpty { listOf("follow what MTN asks") }.joinToString(", then ") + if (amount == null) ", then type your PIN." else ", then your PIN."
        val paste = if (number != null) "The ${digitsWord(payment.kind)} gets copied: $toDo" else toDo.replaceFirstChar { it.uppercase() }
        return when (surer) {
            FilledIn.NOTHING -> "Try MTN's whole menu. Choose ${choice(payment.kind)} there, then ${choiceAfter(payment.route)}. $paste"
            FilledIn.KIND -> "Go through MTN's menu instead. $paste"
            else -> "Let MTN ask how much instead. Type ${payment.amountMinor} there, then your PIN."
        }
    }

    fun openSurer(surer: FilledIn): String = when (surer) {
        FilledIn.NOTHING -> "Open MTN's whole menu"
        FilledIn.KIND -> "Open MTN's menu"
        else -> "Open it without the amount"
    }

    /** MTN refuses everything on a SIM card without MoMo, in the same words as for any other reason. */
    fun refusedOnSim(card: SimCard): String = "MTN says no at once when a SIM has no MoMo. This went out on ${sim(card)}."

    fun openOnSim(card: SimCard): String = "Use ${simNumber(card)} instead"

    /** When MTN refuses its own menu, nothing on this side is left to change. */
    fun refusedAnyway(kind: PayeeKind): String =
        "MTN may have trouble right now${if (kind == PayeeKind.BUNDLES) "" else ", or can't pay this ${digitsWord(kind)}"}. Try later, or call MTN on 100."

    /** After a payment that had [now] filled in went through: how the app can save more typing the next time. */
    fun typeLess(kind: PayeeKind, now: FilledIn, more: FilledIn): String {
        val does = if (more == FilledIn.KIND) {
            "choose ${choice(kind)} for you"
        } else {
            val what = listOfNotNull(theDigits(kind).takeIf { now < FilledIn.PAYEE }, "the amount".takeIf { more == FilledIn.ALL })
            "fill in ${what.joinToString(" and ")} too"
        }
        return "The app can $does, so that MTN only ${asked(kind, more)}. If MTN refuses that, nothing is paid, and the app goes back to this way."
    }

    /** What you said yes to in [typeLess]. */
    fun lessNextTime(kind: PayeeKind, more: FilledIn): String = "The next time, MTN only ${asked(kind, more)}."

    private fun theDigits(kind: PayeeKind): String = when (kind) {
        PayeeKind.NUMBER, PayeeKind.LINE -> "the number"
        PayeeKind.SHOP -> "the shop's code"
        PayeeKind.BANK -> "your account number"
        else -> bill(kind).number?.the ?: "what MTN asks"
    }

    /** A name at the end can bring its own full stop: MoMo writes "Diane K.". */
    private fun sentence(text: String): String = if (text.endsWith('.')) text else "$text."

    /** What a payee's digits are called. */
    fun digitsWord(kind: PayeeKind): String = when (kind) {
        PayeeKind.NUMBER, PayeeKind.LINE -> "number"
        PayeeKind.SHOP -> "code"
        PayeeKind.BANK -> "account number"
        else -> theDigits(kind).removePrefix("your ").removePrefix("the ")
    }

    /** Paying the same again within minutes. */
    fun same(same: SamePayment, payee: KnownPayee): String {
        val time = same.at.format(TIME)
        return if (same.confirmed) {
            // MoMo names only the company of a bill, not whose it was.
            val whom = if (payee.kind.isBill) "this amount for ${bill(payee.kind).title.lowercase()}" else "${payee.name} this amount"
            "You already paid $whom at $time. This would be a second payment."
        } else {
            "You opened this same payment at $time and MoMo hasn't said how it went. Make sure before you pay again."
        }
    }
}

/**
 * The way this payment went, for paying there again. A betting company has none: it asks for the money itself, on its
 * own page.
 */
val LedgerRow.payAgain: PayRoute?
    get() = PaymentMatch.routesOf(categorized.txn).firstOrNull().takeUnless { categorized.category == Categories.BETTING }
