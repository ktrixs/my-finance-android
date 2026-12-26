package app.myfinance.pay

/** How a payment travels, which decides the code MTN wants for it. */
enum class PayRoute(
    val to: PayeeKind,
    /** The network of the number it goes to; null where it goes to no number. */
    val network: Network? = null,
    /** As much as a code for it can hold. Where that isn't all, MTN asks how much, or says what the bill comes to. */
    val most: FilledIn = FilledIn.ALL,
) {
    /** MoMo to another MTN number. */
    MOMO_NUMBER(PayeeKind.NUMBER, Network.MTN),

    /** eKash, the national switch, to an Airtel Money number. */
    EKASH_NUMBER(PayeeKind.NUMBER, Network.AIRTEL),

    /** eKash to a bank account. */
    EKASH_ACCOUNT(PayeeKind.BANK),

    /** MoMoPay, to a shop's code. */
    MOMO_PAY(PayeeKind.SHOP),

    /** Airtime for an MTN line, your own or someone else's. */
    AIRTIME(PayeeKind.LINE),

    /** Electricity for a meter: Cash Power, whose token comes in MoMo's message. */
    ELECTRICITY(PayeeKind.METER),

    /** Water, to WASAC. */
    WATER(PayeeKind.WATER, most = FilledIn.PAYEE),

    /** A bill made out by Irembo. */
    IREMBO(PayeeKind.IREMBO, most = FilledIn.PAYEE),

    /** CANAL+, StarTimes and the like. */
    TV(PayeeKind.TV, most = FilledIn.KIND),

    /** Data, calls and SMS for your own line, picked in MTN's menu. */
    BUNDLES(PayeeKind.BUNDLES, most = FilledIn.KIND),

    /** Internet at home, from CanalBox. */
    CANALBOX(PayeeKind.CANALBOX, most = FilledIn.KIND),

    /** Taxes, to Rwanda Revenue Authority. */
    TAXES(PayeeKind.TAXES, most = FilledIn.PAYEE);

    /** How much is typed in the app; for the others it is said in MTN's window ([AMOUNT_AT_MTN]). */
    val asksHowMuch: Boolean get() = most == FilledIn.ALL

    companion object {
        /** The way to pay [kind]; a number on [network] goes by MoMo within MTN and by eKash to Airtel. */
        fun of(kind: PayeeKind, network: Network = Network.MTN): PayRoute =
            entries.first { it.to == kind && (it.network == null || it.network == network) }
    }
}

/**
 * The codes that open MTN's own window for a payment, with as much of it filled in as MTN takes ([FilledIn]).
 * MTN asks for the rest, shows the name and asks for the PIN: nothing is paid until you type it there, and the app
 * never sees it.
 *
 * MTN doesn't publish these in one place. They are the ones people dial, and the ones other payment apps in Rwanda
 * open (December 2026). All of them are here, so that a change of MTN's menus is one place to follow. No source shows
 * a meter's number and an amount after *720*1, or a number after the menus for water and taxes: those follow the order
 * in which MTN asks, and the way out when MTN refuses one is the menu itself ([CodeWay.surer]).
 */
object MtnCodes {
    /** The most eKash takes at a time, and the end of MoMo's own list of fees, in RWF. */
    const val MOST = 10_000_000L

    /** The MoMoPay codes seen so far have 4 to 6 digits; some room on either side, so an unusual one isn't refused. */
    val SHOP_CODE_LENGTHS = 3..10

    /** A meter has 11 digits, and newer ones may have 13. */
    val METER_LENGTHS = 11..13

    /**
     * How many digits the other numbers for bills may have. Irembo's have 12; nobody publishes how many the others
     * have, so there is room: MTN shows whose it is before you type your PIN.
     */
    val BILL_LENGTHS = 4..20

    /** How much can be filled in for [route], the least first. With airtime the amount goes before the number, so there is no code with only the number in it. */
    fun levels(route: PayRoute): List<FilledIn> = FilledIn.entries.filter { it <= route.most && (route != PayRoute.AIRTIME || it != FilledIn.PAYEE) }

    /**
     * The code to dial for [amount] RWF [to] a number, an account, a shop's code or a bill, with as much in it as
     * [filledIn] says, which has to be one of its [levels].
     */
    fun code(route: PayRoute, to: String, amount: Long, filledIn: FilledIn): String {
        require(fits(route, to)) { "Not something $route can pay" }
        require(if (route.asksHowMuch) amount in 1..MOST else amount == AMOUNT_AT_MTN) { "Not an amount to pay" }
        require(filledIn in levels(route)) { "No code for $route holds $filledIn" }
        val start = start(route)
        return when (filledIn) {
            FilledIn.NOTHING -> "*182#"
            FilledIn.KIND -> "$start#"
            FilledIn.PAYEE -> "$start*$to#"
            FilledIn.ALL -> when {
                route != PayRoute.AIRTIME -> "$start*$to*$amount#"
                to == OWN_LINE -> "$start*1*1*$amount#"
                else -> "$start*1*2*$amount*$to#"
            }
        }
    }

    /** Whether [to] is written the way [route] needs it: digits only, and as many as there should be. */
    fun fits(route: PayRoute, to: String): Boolean = when (route) {
        PayRoute.MOMO_NUMBER, PayRoute.EKASH_NUMBER -> PhoneNumbers.local(to) == to
        PayRoute.EKASH_ACCOUNT -> BankAccounts.clean(to) == to
        PayRoute.MOMO_PAY -> isNumber(to) && to.length in SHOP_CODE_LENGTHS
        PayRoute.AIRTIME -> to == OWN_LINE || PhoneNumbers.local(to) == to
        PayRoute.ELECTRICITY -> isNumber(to) && to.length in METER_LENGTHS
        PayRoute.WATER, PayRoute.IREMBO, PayRoute.TAXES -> isNumber(to) && to.length in BILL_LENGTHS
        PayRoute.BUNDLES -> to == OWN_LINE
        // These go in no code: they are there to paste in MTN's window, and CanalBox's can have letters in it.
        PayRoute.TV -> to.isEmpty() || isNumber(to) && to.length in BILL_LENGTHS
        PayRoute.CANALBOX -> to.isEmpty() || to.all { it in '0'..'9' || it in 'A'..'Z' } && to.length in BILL_LENGTHS
    }

    private fun isNumber(text: String) = text.isNotEmpty() && text.all { it in '0'..'9' }

    private fun start(route: PayRoute) = when (route) {
        PayRoute.MOMO_NUMBER -> "*182*1*1"
        PayRoute.EKASH_NUMBER, PayRoute.EKASH_ACCOUNT -> "*182*1*2"
        PayRoute.MOMO_PAY -> "*182*8*1"
        PayRoute.AIRTIME -> "*182*2*1"
        PayRoute.ELECTRICITY -> "*720*1"
        PayRoute.WATER -> "*182*3*5"
        PayRoute.IREMBO -> "*182*3*7"
        PayRoute.TV -> "*182*3*1"
        PayRoute.BUNDLES -> "*345"
        PayRoute.CANALBOX -> "*182*2*4"
        PayRoute.TAXES -> "*182*3*6"
    }
}
