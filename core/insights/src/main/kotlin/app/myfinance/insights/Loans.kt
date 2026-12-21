package app.myfinance.insights

import app.myfinance.parser.Direction
import app.myfinance.parser.TxKind
import java.time.LocalDate
import java.time.LocalDateTime

/** What one step did to a loan. */
enum class LoanStep { LENT, BORROWED, PAID_YOU_BACK, YOU_PAID_BACK, SETTLED }

/** One step of a loan with a person, and where it left the balance. */
data class LoanEntry(
    /** The transaction, or null for a settlement you recorded. */
    val txnId: Long?,
    val settlementId: Long?,
    val at: LocalDateTime,
    val step: LoanStep,
    val amountMinor: Long,
    /** Positive: they owe you. Negative: you owe them. */
    val balanceAfterMinor: Long,
    /** The app matched it as a repayment; you didn't mark it. */
    val matched: Boolean,
)

/** Everything lent and borrowed between you and one person, in one currency. */
data class LoanAccount(
    /** The same key the person's payments carry ("n:PATRICK NSHUTI"). */
    val key: String,
    val name: String,
    val currency: String,
    /** Positive: they owe you. Negative: you owe them. Zero: settled. */
    val balanceMinor: Long,
    /** Oldest first. */
    val entries: List<LoanEntry>,
) {
    val isOpen: Boolean get() = balanceMinor != 0L
    val lastAt: LocalDateTime get() = entries.last().at

    /** When the open stretch began: the first step after the balance was last at zero. */
    val since: LocalDate?
        get() {
            if (!isOpen) return null
            val lastZero = entries.indexOfLast { it.balanceAfterMinor == 0L }
            return entries.getOrNull(lastZero + 1)?.at?.toLocalDate()
        }
}

/** A loan cleared outside the tracked accounts: paid back in cash, or forgiven. */
data class LoanSettlement(
    val id: Long,
    val personKey: String,
    val name: String,
    val currency: String,
    /** Always positive: it moves the balance toward zero by this much. */
    val amountMinor: Long,
    val at: LocalDateTime,
)

/** Every loan, and the transactions with repayments the app recognised re-filed under Loans. */
data class LoanBook(val categorized: List<Categorized>, val accounts: List<LoanAccount>) {
    private val byTxn: Map<Long, LoanAccount> by lazy {
        accounts.flatMap { account -> account.entries.mapNotNull { e -> e.txnId?.let { it to account } } }.toMap()
    }

    val open: List<LoanAccount> get() = accounts.filter { it.isOpen }.sortedByDescending { kotlin.math.abs(it.balanceMinor) }
    val settled: List<LoanAccount> get() = accounts.filter { !it.isOpen }.sortedByDescending { it.lastAt }

    fun owedToYou(currency: String): Long = accounts.filter { it.currency == currency && it.balanceMinor > 0 }.sumOf { it.balanceMinor }

    fun youOwe(currency: String): Long = accounts.filter { it.currency == currency && it.balanceMinor < 0 }.sumOf { -it.balanceMinor }

    fun accountFor(txnId: Long): LoanAccount? = byTxn[txnId]

    fun entryFor(txnId: Long): LoanEntry? = byTxn[txnId]?.entries?.firstOrNull { it.txnId == txnId }

    companion object {
        val EMPTY = LoanBook(emptyList(), emptyList())
    }
}

/**
 * Keeps count of money lent and borrowed, person by person. You mark a payment as a loan; when that
 * person later sends money back (or you send money to someone you owe), the app files it under Loans
 * by itself, as long as it is no more than what is still open. Loans count as neither spending nor
 * income, so lending a friend 20,000 doesn't look like spending and getting it back doesn't look
 * like income.
 */
object Loans {
    /** Up to this much more than the open amount still counts as paying back (a friend adding the fee). */
    const val RWF_ALLOWANCE = 500L

    /** Where loans whose message names no one are counted. */
    const val UNNAMED = "?"

    /** Who a transaction's loan is with: the person you named, else the payee. */
    fun personKey(txn: Txn): String? =
        txn.loanWith?.let(MatchKeys::normalize)?.takeIf { it.isNotEmpty() }?.let { "n:$it" } ?: MatchKeys.of(txn)

    fun personName(txn: Txn): String =
        Names.display(txn.loanWith?.takeIf { it.isNotBlank() } ?: txn.counterparty?.takeIf { it.isNotBlank() } ?: txn.description)
            .ifEmpty { "Someone" }

    fun build(categorized: List<Categorized>, settlements: List<LoanSettlement> = emptyList()): LoanBook {
        if (categorized.none { it.category == Categories.LOANS } && settlements.isEmpty()) {
            return LoanBook(categorized, emptyList())
        }
        val balances = HashMap<Pair<String, String>, Long>()
        val entries = LinkedHashMap<Pair<String, String>, MutableList<LoanEntry>>()
        val names = HashMap<Pair<String, String>, String>()
        val result = categorized.toMutableList()
        val indexOf = categorized.withIndex().associate { (i, c) -> c.txn.id to i }

        val events: List<Any> = (categorized + settlements).sortedWith(
            compareBy<Any>({ at(it) }, { (it as? Categorized)?.txn?.id ?: Long.MAX_VALUE }),
        )
        val people = People()
        for (event in events) {
            if (event is LoanSettlement) {
                val slot = people.resolve(event.personKey) to event.currency
                val before = balances[slot] ?: 0L
                if (before == 0L) continue
                val after = if (before > 0) maxOf(0L, before - event.amountMinor) else minOf(0L, before + event.amountMinor)
                balances[slot] = after
                entries.getOrPut(slot) { mutableListOf() } +=
                    LoanEntry(null, event.id, event.at, LoanStep.SETTLED, kotlin.math.abs(before - after), after, matched = false)
                continue
            }
            val c = event as Categorized
            val isLoan = c.category == Categories.LOANS
            if (!isLoan && !mayRepay(c)) continue
            // A loan whose message names no one still counts, until you say who it was with.
            val key = people.resolve(personKey(c.txn) ?: if (isLoan) UNNAMED else continue)
            val slot = key to c.txn.currency
            val before = balances[slot] ?: 0L
            val amount = c.txn.amountMinor
            val matched = !isLoan && repays(c, before)
            if (!isLoan && !matched) continue

            val credit = c.txn.direction == Direction.CREDIT
            var after = if (credit) before - amount else before + amount
            // A repayment a little over what was open closes the loan rather than flipping it.
            if (matched && (before > 0) != (after > 0) && after != 0L) after = 0L
            val step = when {
                credit && before > 0 -> LoanStep.PAID_YOU_BACK
                credit -> LoanStep.BORROWED
                before < 0 -> LoanStep.YOU_PAID_BACK
                else -> LoanStep.LENT
            }
            balances[slot] = after
            people.register(key)
            // The fullest spelling names the person: "Sandrine Uwera" rather than "Uwera S.".
            val name = personName(c.txn)
            if (name.length > (names[slot]?.length ?: 0)) names[slot] = name
            entries.getOrPut(slot) { mutableListOf() } += LoanEntry(c.txn.id, null, c.txn.at, step, amount, after, matched)
            if (matched) {
                result[indexOf.getValue(c.txn.id)] = c.copy(category = Categories.LOANS, source = CategorySource.LOAN)
            }
        }

        val settlementNames = settlements.associate { (it.personKey to it.currency) to it.name }
        val accounts = entries.map { (slot, list) ->
            LoanAccount(
                key = slot.first,
                name = names[slot] ?: settlementNames[slot] ?: "Someone",
                currency = slot.second,
                balanceMinor = balances[slot] ?: 0L,
                entries = list,
            )
        }
        return LoanBook(result, accounts)
    }

    /** Money to or from a person that the app filed on its own: it may be someone paying a loan back. */
    private fun mayRepay(c: Categorized): Boolean =
        (c.source == CategorySource.AUTO || c.source == CategorySource.UNSORTED) &&
            (c.category == Categories.FROM_PEOPLE || c.category == Categories.SENT_PEOPLE) &&
            c.txn.kind != TxKind.REFUND && c.txn.kind != TxKind.INTERNAL_TRANSFER

    /**
     * Whether a payment the app filed on its own is someone paying back: money from a person who
     * owes you, or money to a person you owe, no more than what is open.
     */
    private fun repays(c: Categorized, before: Long): Boolean {
        if (!mayRepay(c)) return false
        val allowance = if (c.txn.currency == "RWF") RWF_ALLOWANCE else 0L
        val amount = c.txn.amountMinor
        return when (c.txn.direction) {
            Direction.CREDIT -> c.category == Categories.FROM_PEOPLE && before > 0 && amount <= before + allowance
            Direction.DEBIT -> c.category == Categories.SENT_PEOPLE && before < 0 && amount <= -before + allowance
        }
    }

    /**
     * One key per person, however MoMo and I&M spell the name ("SANDRINE UWERA", "UWERA S."): a spelling
     * that names someone you already have a loan with uses that loan's key.
     */
    private class People {
        private val withLoans = LinkedHashSet<String>()

        fun resolve(key: String): String {
            if (key in withLoans || !key.startsWith(NAME_KEY)) return key
            val name = key.removePrefix(NAME_KEY)
            return withLoans.firstOrNull { it.startsWith(NAME_KEY) && PersonNames.same(it.removePrefix(NAME_KEY), name) } ?: key
        }

        fun register(key: String) {
            withLoans += key
        }
    }

    private const val NAME_KEY = "n:"

    private fun at(event: Any): LocalDateTime = when (event) {
        is Categorized -> event.txn.at
        is LoanSettlement -> event.at
        else -> error("unexpected $event")
    }
}
