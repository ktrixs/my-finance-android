package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet

/** Charges that no message names, but that the balances in the messages show. Without them the accounts don't add up. */
object UnnamedCharges {
    /** The most an eKash transfer costs, since July 2026. */
    internal const val MOST_FOR_EKASH = 20L

    /** Alerts of the same minute can be saved in any order, so a few neighbours are looked at for the balance before. */
    private const val NEIGHBOURS = 4

    /** What each transaction cost beyond what its message says, by transaction id. */
    fun of(txns: List<Txn>, overdraft: OverdraftState): Map<Long, Long> = overdraft.interest + bankTransfers(txns)

    /**
     * I&M takes 20 RWF for an eKash transfer without an alert: the balance after it is just that much lower than the
     * one before it, less the amount. Where another payment is missing in between, nothing is taken for the charge.
     */
    private fun bankTransfers(txns: List<Txn>): Map<Long, Long> {
        val bank = txns
            .filter { it.wallet == Wallet.IM_BANK && it.currency == "RWF" && it.balanceAfterMinor != null }
            .sortedWith(compareBy({ it.at }, { it.id }))
        val charges = LinkedHashMap<Long, Long>()
        for ((i, t) in bank.withIndex()) {
            if (t.direction != Direction.DEBIT || t.feeMinor > 0 || !isEkash(t)) continue
            val withoutCharge = t.amountMinor + t.balanceAfterMinor!!
            val before = bank.subList(maxOf(0, i - NEIGHBOURS), i).asReversed() +
                bank.subList(i + 1, minOf(bank.size, i + 1 + NEIGHBOURS)).takeWhile { it.at == t.at }
            before.map { it.balanceAfterMinor!! - withoutCharge }.firstOrNull { it in 1..MOST_FOR_EKASH }?.let { charges[t.id] = it }
        }
        return charges
    }

    private fun isEkash(t: Txn): Boolean = t.description?.contains("EKASH", ignoreCase = true) == true
}
