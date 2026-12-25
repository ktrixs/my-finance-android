package app.myfinance.pay

/** How a payment travels, which decides the code MTN wants for it. */
enum class PayRoute(
    val to: PayeeKind,
    /** The network of the number it goes to; null where it goes to no number. */
    val network: Network? = null,
) {
    /** MoMo to another MTN number. */
    MOMO_NUMBER(PayeeKind.NUMBER, Network.MTN),

    /** eKash, the national switch, to an Airtel Money number. */
    EKASH_NUMBER(PayeeKind.NUMBER, Network.AIRTEL),

    /** eKash to a bank account. */
    EKASH_ACCOUNT(PayeeKind.BANK),

    /** MoMoPay, to a shop's code. */
    MOMO_PAY(PayeeKind.SHOP);

    companion object {
        /** The way to pay [kind]; a number on [network] goes by MoMo within MTN and by eKash to Airtel. */
        fun of(kind: PayeeKind, network: Network = Network.MTN): PayRoute = when (kind) {
            PayeeKind.NUMBER -> if (network == Network.MTN) MOMO_NUMBER else EKASH_NUMBER
            PayeeKind.SHOP -> MOMO_PAY
            PayeeKind.BANK -> EKASH_ACCOUNT
        }
    }
}

/**
 * The *182# codes that open MTN's own window for a payment, with as much of it filled in as MTN takes ([FilledIn]).
 * MTN asks for the rest, shows the name and asks for the PIN: nothing is paid until you type it there, and the app
 * never sees it.
 *
 * MTN doesn't publish these in one place. They are the ones people dial, and the ones other payment apps in Rwanda
 * open (December 2026). All of them are here, so that a change of MTN's menus is one place to follow.
 */
object MtnCodes {
    /** The most eKash takes at a time, and the end of MoMo's own list of fees, in RWF. */
    const val MOST = 10_000_000L

    /** The MoMoPay codes seen so far have 4 to 6 digits; some room on either side, so an unusual one isn't refused. */
    val SHOP_CODE_LENGTHS = 3..10

    /** The code to dial for [amount] RWF [to] a number, an account or a shop's code, with as much in it as [filledIn] says. */
    fun code(route: PayRoute, to: String, amount: Long, filledIn: FilledIn): String {
        require(fits(route, to)) { "Not something $route can pay" }
        require(amount in 1..MOST) { "Not an amount to pay" }
        val start = start(route)
        return when (filledIn) {
            FilledIn.NOTHING -> "*182#"
            FilledIn.KIND -> "$start#"
            FilledIn.PAYEE -> "$start*$to#"
            FilledIn.ALL -> "$start*$to*$amount#"
        }
    }

    /** Whether [to] is written the way [route] needs it: digits only, and as many as there should be. */
    fun fits(route: PayRoute, to: String): Boolean = to.all { it in '0'..'9' } && when (route) {
        PayRoute.MOMO_NUMBER, PayRoute.EKASH_NUMBER -> PhoneNumbers.local(to) == to
        PayRoute.EKASH_ACCOUNT -> BankAccounts.clean(to) == to
        PayRoute.MOMO_PAY -> to.length in SHOP_CODE_LENGTHS
    }

    private fun start(route: PayRoute) = when (route) {
        PayRoute.MOMO_NUMBER -> "*182*1*1"
        PayRoute.EKASH_NUMBER, PayRoute.EKASH_ACCOUNT -> "*182*1*2"
        PayRoute.MOMO_PAY -> "*182*8*1"
    }
}
