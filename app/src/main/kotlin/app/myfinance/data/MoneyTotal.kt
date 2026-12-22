package app.myfinance.data

import app.myfinance.insights.OverdraftState
import app.myfinance.parser.Wallet

/** One account's part of the total, in RWF, for the bar on Home. */
data class MoneyShare(val type: Wallet, val rwfMinor: Long)

/** Everything you have, in RWF: the figure at the top of Home. */
data class MoneyTotal(
    /** MoMo and I&M as their latest alerts state, and Binance at your USDT rate. */
    val shares: List<MoneyShare>,
    /** What the overdraft owes. MoMo shows a balance of 0 while it is in use, so this comes off. */
    val owedMinor: Long,
) {
    /** Null before any account has a balance. */
    val totalMinor: Long? = if (shares.isEmpty()) null else shares.sumOf { it.rwfMinor } - owedMinor

    companion object {
        private const val CURRENCY = "RWF"

        /** Accounts whose alerts state a balance in RWF. */
        val RWF_WALLETS = setOf(Wallet.MOMO, Wallet.IM_BANK)

        /** The accounts whose own alerts say what is on them. */
        fun stated(summaries: List<WalletSummary>): List<WalletSummary> =
            summaries.filter { it.wallet.currency == CURRENCY && it.wallet.type in RWF_WALLETS && it.balanceMinor != null }

        fun of(summaries: List<WalletSummary>, overdraft: OverdraftState, binance: BinanceState?): MoneyTotal {
            val binanceRwf = binance?.rwfMinor?.takeIf { summaries.any { it.wallet.type == Wallet.BINANCE } }
            return MoneyTotal(
                shares = stated(summaries).map { MoneyShare(it.wallet.type, it.balanceMinor!!) } +
                    listOfNotNull(binanceRwf?.let { MoneyShare(Wallet.BINANCE, it) }),
                owedMinor = overdraft.owedMinor.takeIf { summaries.any { it.wallet.type == Wallet.MOMO_ADVANCE } } ?: 0L,
            )
        }
    }
}
