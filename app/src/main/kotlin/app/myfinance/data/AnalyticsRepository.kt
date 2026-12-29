package app.myfinance.data

import app.myfinance.data.db.BudgetDao
import app.myfinance.data.db.BudgetEntity
import app.myfinance.data.db.CategoryRuleDao
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.LoanSettlementDao
import app.myfinance.data.db.LoanSettlementEntity
import app.myfinance.data.db.PlannedPaymentDao
import app.myfinance.data.db.PlannedPaymentEntity
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.TransactionEntity
import app.myfinance.data.db.WalletDao
import app.myfinance.data.db.WalletEntity
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import app.myfinance.example.Example
import app.myfinance.insights.Analytics
import app.myfinance.insights.BalancePoint
import app.myfinance.insights.Betting
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.Categorizer
import app.myfinance.insights.CategorizerSettings
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.CategoryType
import app.myfinance.insights.Likely
import app.myfinance.insights.LoanBook
import app.myfinance.insights.LoanSettlement
import app.myfinance.insights.Loans
import app.myfinance.insights.MatchKeys
import app.myfinance.insights.MoneyBack
import app.myfinance.insights.MonthSummary
import app.myfinance.insights.Names
import app.myfinance.insights.OverdraftState
import app.myfinance.insights.OverdraftTracker
import app.myfinance.insights.PersonNames
import app.myfinance.insights.PlannedBook
import app.myfinance.insights.PlannedPayment
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.SalaryPlan
import app.myfinance.insights.SalaryPlanner
import app.myfinance.insights.SamePeople
import app.myfinance.insights.Txn
import app.myfinance.insights.UnnamedCharges
import app.myfinance.insights.Untold
import app.myfinance.insights.UntoldMoney
import app.myfinance.insights.UsdtRate
import app.myfinance.insights.UsdtRates
import app.myfinance.parser.Direction
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Template
import app.myfinance.parser.Wallet
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** A saved transaction with its wallet, the category it ends up in, and the payment to make it pays, if any. */
data class LedgerRow(
    val entity: TransactionEntity,
    val wallet: WalletEntity,
    val categorized: Categorized,
    val planned: PlannedPayment? = null,
    /** The same with its amounts in RWF: what is on Binance at the rate of its day, once a rate is known. */
    val inRwf: Categorized = categorized,
) {
    val id: Long get() = entity.id

    /** What it cost on top, also where no message says so. */
    val feeMinor: Long get() = categorized.txn.feeMinor

    /** The app can't tell what this was for and asks you: a payment to someone it knows nothing about, unless it came back. */
    val unsorted: Boolean get() = categorized.source == CategorySource.UNSORTED && entity.direction == Direction.DEBIT && categorized.countsMinor > 0

    /** You had it counted from I&M's balances, because no alert told of it. */
    val countedByYou: Boolean get() = entity.source == SourceChannel.MANUAL && wallet.type == Wallet.IM_BANK

    /** Its amounts as they add up in [currency]: everything counts in RWF, and Binance on its own in USDT. */
    fun countedIn(currency: String): Categorized = if (currency == RWF) inRwf else categorized

    companion object {
        const val RWF = "RWF"
    }
}

/** Everything the app knows, categorized: what the insights, budgets and lists are built from. */
data class Ledger(
    val rows: List<LedgerRow>,
    val balances: List<BalancePoint>,
    /** Money lent and borrowed, person by person. */
    val loans: LoanBook = LoanBook.EMPTY,
    /** What is owed on MoMo's overdraft. */
    val overdraft: OverdraftState = OverdraftState.NEVER_USED,
    /** Payments to make (school fees, a loan), and the transactions that paid them. */
    val planned: PlannedBook = PlannedBook.EMPTY,
    /** Set while none of this is yours: it shows someone new what a month looks like. */
    val example: Example? = null,
    private val knownPeople: SamePeople? = null,
) {
    val categorized: List<Categorized> by lazy { rows.map { it.categorized } }

    /**
     * Everything in RWF, with what is on Binance at the rate of each day. What the month's spending, income, budgets
     * and savings are added up from. What has no rate yet stays in USDT, and is left out of sums in RWF.
     */
    val inRwf: List<Categorized> by lazy { rows.map { it.inRwf } }

    /** What the app can't tell the category of, by who got it and newest first; what names no one is under null. */
    val unsorted: Map<String?, List<LedgerRow>> by lazy { rows.filter { it.unsorted }.groupBy { it.categorized.matchKey } }

    private val untold = HashMap<LocalDate, List<Untold>>()

    /** What moved on your I&M account without an alert, as far as that can be said on [today]. None of it is in any figure. */
    fun untold(today: LocalDate): List<Untold> = synchronized(untold) { untold.getOrPut(today) { if (example != null) emptyList() else UntoldMoney.find(categorized, today) } }

    /** What such a payment was most likely for. */
    val likely: Likely by lazy { Likely(inRwf) }

    /** Which spellings of a name are one and the same person. */
    val people: SamePeople by lazy { knownPeople ?: SamePeople.among(categorized.map { it.txn }) }

    /**
     * The shop or person [row] is with, by the key that all of its payments share: for a loan who that is with, and for
     * someone whose name comes in more than one spelling the fullest. Null for what is with no one to look back at: your
     * own money moving, cash and charges.
     */
    fun payeeOf(row: LedgerRow): String? {
        val c = row.categorized
        loans.accountFor(row.id)?.let { return people.of(it.key) }
        if (c.category.type == CategoryType.TRANSFER || c.category == Categories.FEES || c.txn.template == Template.MOMO_CASH_OUT) return null
        return c.matchKey?.let(people::of)
    }

    /** Everything to and from each of them, newest first. */
    val byPayee: Map<String, List<LedgerRow>> by lazy {
        val all = LinkedHashMap<String, MutableList<LedgerRow>>()
        rows.forEach { row -> payeeOf(row)?.let { all.getOrPut(it) { ArrayList(2) } += row } }
        all
    }

    /** What [payee], one of [byPayee], is called: as on the page of loans, or by the fullest spelling there is of the name. */
    fun nameOf(payee: String): String {
        loans.accounts.firstOrNull { people.of(it.key) == payee }?.let { return it.name }
        val rows = byPayee[payee].orEmpty()
        val own = rows.firstOrNull { it.categorized.matchKey == payee } ?: rows.firstOrNull()
        return own?.let { Names.payee(it.categorized.txn) }.orEmpty()
    }

    /** What budgets count: everything but the payments to make, which the salary plan sets aside. In RWF. */
    val budgetable: List<Categorized> by lazy { budgetableIn(LedgerRow.RWF) }

    /** Everything as it adds up in [currency]; see [LedgerRow.countedIn]. */
    fun countedIn(currency: String): List<Categorized> = if (currency == LedgerRow.RWF) inRwf else categorized

    private fun budgetableIn(currency: String): List<Categorized> =
        if (planned.links.isEmpty()) countedIn(currency) else rows.filter { it.planned == null }.map { it.countedIn(currency) }

    /**
     * What a usual month is worked out from, for the plan and for a budget to start from: everything but what pays a
     * payment to make, earlier payments included, since the plan sets those aside on their own. In RWF.
     */
    val everyday: List<Categorized> by lazy { if (planned.payments.isEmpty()) inRwf else rows.filterNot(::paysPlanned).map { it.inRwf } }

    /**
     * What the plan works a usual month out from: [everyday], and of what pays a payment to make the fee. The amount
     * of the payment to make doesn't hold that, so the plan would lose it, and its line for fees would say less than
     * the page it opens.
     */
    val usualForPlan: List<Categorized> by lazy {
        if (planned.payments.isEmpty()) inRwf else rows.mapNotNull { row -> if (paysPlanned(row)) feeAlone(row.inRwf) else row.inRwf }
    }

    /** Of a payment whose amount is counted elsewhere, what is left to count: its fee. Null when it had none. */
    private fun feeAlone(c: Categorized): Categorized? =
        if (c.txn.feeMinor == 0L) null else c.copy(txn = c.txn.copy(amountMinor = 0), category = Categories.FEES, wonMinor = 0, back = emptyList())

    /** The first payment to make of each amount, and the one that names each category. */
    private val plannedByAmount: Map<Long, PlannedPayment> by lazy {
        planned.payments.filter { it.amountMinor >= SAME_PAYMENT_FROM }.asReversed().associateBy { it.amountMinor }
    }
    private val plannedByCategory: Map<Category, List<PlannedPayment>> by lazy {
        planned.payments.mapNotNull { p -> p.category?.let { it to p } }.groupBy({ it.first }, { it.second })
    }

    /**
     * The payment to make that a transaction pays: the one it is linked to, or for an earlier payment, from before you
     * added it, the one it would be linked to today (last term's school fees): one of exactly its amount, or the one
     * that names its category. None where you said that it pays none, nor for your own money moving between accounts.
     * What is filed under the category of a one-off after that is paid is spending like any other.
     */
    fun plannedFor(row: LedgerRow): PlannedPayment? {
        row.planned?.let { return it }
        if (!PlannedPayments.couldPay(row.categorized)) return null
        val e = row.entity
        if (e.currency == LedgerRow.RWF) plannedByAmount[e.amountMinor]?.let { return it }
        val at = row.categorized.txn.at
        return plannedByCategory[row.categorized.category]?.firstOrNull { it.monthly || at.isBefore(it.addedAt) }
    }

    /** Whether a transaction pays a payment to make; see [plannedFor]. */
    fun paysPlanned(row: LedgerRow): Boolean = plannedFor(row) != null

    /** [month] as your budgets see it. [everything], the month with nothing left out, is reused when it can be. */
    fun budgetMonth(month: YearMonth, currency: String, today: LocalDate, everything: MonthSummary? = null): MonthSummary =
        if (planned.links.isEmpty() && everything != null) everything else Analytics.month(if (currency == LedgerRow.RWF) budgetable else budgetableIn(currency), month, currency, today)

    private companion object {
        /** From this amount up, a payment of exactly a planned amount is taken to be the same payment. */
        const val SAME_PAYMENT_FROM = 10_000L
    }
}

@Singleton
class AnalyticsRepository @Inject constructor(
    private val transactionDao: TransactionDao,
    private val walletDao: WalletDao,
    private val ruleDao: CategoryRuleDao,
    private val budgetDao: BudgetDao,
    private val settlementDao: LoanSettlementDao,
    private val plannedDao: PlannedPaymentDao,
    private val settingsRepository: SettingsRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Everything [ledger] is worked out from, as last read. */
    private class Read(
        val transactions: List<TransactionEntity>,
        val wallets: List<WalletEntity>,
        val rules: List<CategoryRuleEntity>,
        val settlements: List<LoanSettlementEntity>,
        val planned: List<PlannedPaymentEntity>,
        val settings: CategorizerSettings,
        val usdtRate: UsdtRate?,
    )

    /**
     * Newest first. Null until the first read finishes. Wallets you hid are left out. While an import saves
     * one batch after another, the rows in between are skipped and only the latest are worked through.
     */
    val ledger: StateFlow<Ledger?> = combine(
        transactionDao.observeAll().distinctUntilChanged(),
        walletDao.observeAll().distinctUntilChanged(),
        ruleDao.observeAll().distinctUntilChanged(),
        combine(settlementDao.observeAll().distinctUntilChanged(), plannedDao.observeAll().distinctUntilChanged(), ::Pair),
        settingsRepository.settings.map { it.categorizerSettings() to it.savedUsdtRate() }.distinctUntilChanged(),
    ) { transactions, wallets, rules, (settlements, planned), (settings, usdtRate) ->
        Read(transactions, wallets, rules, settlements, planned, settings, usdtRate)
    }
        .conflate()
        .map { build(it.transactions, it.wallets, it.rules, it.settlements, it.settings, it.planned, usdtRate = it.usdtRate) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(30_000), null)

    val budgets: Flow<List<Budget>> = budgetDao.observeAll().map { list -> list.map(::toBudget) }

    val rules: Flow<List<CategoryRuleEntity>> = ruleDao.observeAll()

    /** A one-off read, for work done outside the screens (budget alerts). */
    suspend fun snapshot(): Ledger {
        val settings = settingsRepository.current()
        return build(
            transactionDao.allActive(),
            walletDao.all(),
            ruleDao.all(),
            settlementDao.all(),
            settings.categorizerSettings(),
            plannedDao.all(),
            usdtRate = settings.savedUsdtRate(),
        )
    }

    suspend fun budgetsNow(): List<Budget> = budgetDao.all().map(::toBudget)

    /** The ids of your own money moving between your accounts, as the screens show it. */
    suspend fun ownTransfersNow(): Set<Long> =
        snapshot().rows.filter { it.categorized.category == Categories.TRANSFERS }.map { it.id }.toSet()

    /** How a transaction was filed before you filed it anew, for [takeBack]. [rules] are what its payee, [ruleFor], had. */
    class Before internal constructor(val id: Long, val pick: String?, val ruleFor: String?, val rules: List<CategoryRuleEntity>)

    /**
     * Puts a transaction in [categoryKey]. With [everyTime], every transaction to or from the same payee
     * goes there too, now and in future; otherwise only this one. Says what was there before.
     */
    suspend fun setCategory(row: LedgerRow, categoryKey: String, everyTime: Boolean, nowMs: Long = System.currentTimeMillis()): Before {
        val payee = row.categorized.matchKey.takeIf { everyTime }
        val person = row.entity.counterparty?.takeIf { payee != null && PersonNames.isPerson(row.categorized.txn) }
        // Someone you always lend to is on the page of Loans by name, as if you had added them there.
        val key = if (person != null && categoryKey == Categories.LOANS.key) PersonNames.ruleKey(person) else payee
        // As it is saved now: the row may have been read before the last tap was.
        val before = Before(row.id, transactionDao.byId(row.id)?.categoryKey, key, payee?.let { rulesFor(it, person) }.orEmpty())
        if (key != null) {
            val label = Names.payee(row.entity.counterparty, row.entity.template)
                ?: Names.display(row.entity.description?.takeIf { it.isNotBlank() } ?: key.substringAfter(':'))
            before.rules.forEach { ruleDao.delete(it.matchKey) }
            ruleDao.upsert(CategoryRuleEntity(key, categoryKey, label, nowMs))
            transactionDao.setCategory(row.id, null)
        } else {
            transactionDao.setCategory(row.id, categoryKey)
        }
        return before
    }

    /** Files a transaction and its payee the way they were before [setCategory]. */
    suspend fun takeBack(before: Before) {
        if (before.ruleFor != null) {
            ruleDao.delete(before.ruleFor)
            before.rules.forEach { ruleDao.upsert(it) }
        }
        transactionDao.setCategory(before.id, before.pick)
    }

    /** Files every payment to one payee under [categoryKey] (from "Sort your spending"). */
    suspend fun addRule(matchKey: String, label: String, categoryKey: String, nowMs: Long = System.currentTimeMillis()) {
        rulesFor(MatchKeys.withoutCode(matchKey)).forEach { ruleDao.delete(it.matchKey) }
        ruleDao.upsert(CategoryRuleEntity(matchKey, categoryKey, label, nowMs))
    }

    suspend fun removeRule(matchKey: String) = rulesFor(MatchKeys.withoutCode(matchKey)).forEach { ruleDao.delete(it.matchKey) }

    /**
     * The rules for one payee: its own, and those from when every till of a shop had one. For a [person] also those for
     * other spellings of their name, and that everything with them is a loan.
     */
    private suspend fun rulesFor(payee: String, person: String? = null): List<CategoryRuleEntity> {
        val people = ledger.value?.people.takeIf { person != null } ?: SamePeople.NONE
        return ruleDao.all().filter { rule ->
            val lendTo = PersonNames.nameOfRule(rule.matchKey)
            when {
                rule.matchKey == payee -> true
                lendTo != null -> PersonNames.same(lendTo, person)
                else -> people.of(MatchKeys.withoutCode(rule.matchKey)) == people.of(payee)
            }
        }
    }

    /**
     * Makes everything to and from [name] a loan, however MoMo or I&M spells the name. Rules for one
     * spelling of the same person are dropped, so they don't keep some payments out of Loans.
     */
    suspend fun addLendPerson(name: String, nowMs: Long = System.currentTimeMillis()) {
        val clean = name.trim().ifEmpty { return }
        ruleDao.all()
            .filter { rule -> rule.matchKey.startsWith("n:") && PersonNames.same(rule.matchKey.removePrefix("n:"), clean) }
            .forEach { ruleDao.delete(it.matchKey) }
        ruleDao.upsert(CategoryRuleEntity(PersonNames.ruleKey(clean), Categories.LOANS.key, Names.display(clean), nowMs))
    }

    /** Stops treating everything to and from [name] as a loan (every rule for that person goes). */
    suspend fun removeLendPerson(name: String) {
        ruleDao.all()
            .filter { rule -> PersonNames.nameOfRule(rule.matchKey)?.let { PersonNames.same(it, name) } == true }
            .forEach { ruleDao.delete(it.matchKey) }
    }

    suspend fun setNote(id: Long, note: String?) = transactionDao.setNote(id, note?.trim()?.ifEmpty { null })

    /** Says who a loan is with, when it isn't the payee; null goes back to the payee. */
    suspend fun setLoanWith(id: Long, name: String?) = transactionDao.setLoanWith(id, name?.trim()?.ifEmpty { null })

    /** Records [amountMinor] of a loan with [personKey] as paid back in cash or forgiven. */
    suspend fun settleLoan(personKey: String, name: String, currency: String, amountMinor: Long, at: OffsetDateTime = OffsetDateTime.now()): Long =
        settlementDao.insert(
            LoanSettlementEntity(
                personKey = personKey,
                personName = name,
                currency = currency,
                amountMinor = amountMinor,
                settledAt = at.toInstant().toEpochMilli(),
                utcOffsetSeconds = at.offset.totalSeconds,
                createdAt = System.currentTimeMillis(),
            ),
        )

    suspend fun removeSettlement(id: Long) = settlementDao.delete(id)

    /**
     * Adds a payment to make, such as school fees; returns its id. [categoryKey] is the category whose payments pay it:
     * null when that wasn't said, [PlannedPayments.NO_CATEGORY] for none.
     */
    suspend fun addPlannedPayment(
        name: String,
        amountMinor: Long,
        monthly: Boolean,
        at: OffsetDateTime = OffsetDateTime.now(),
        categoryKey: String? = null,
    ): Long = plannedDao.insert(
        PlannedPaymentEntity(
            name = name.trim(),
            amountMinor = amountMinor,
            currency = "RWF",
            monthly = monthly,
            createdAt = at.toInstant().toEpochMilli(),
            utcOffsetSeconds = at.offset.totalSeconds,
            categoryKey = categoryKey,
        ),
    )

    suspend fun updatePlannedPayment(id: Long, name: String, amountMinor: Long, monthly: Boolean, categoryKey: String?) {
        val current = plannedDao.all().firstOrNull { it.id == id } ?: return
        plannedDao.update(current.copy(name = name.trim(), amountMinor = amountMinor, monthly = monthly, categoryKey = categoryKey))
    }

    /** Says which category's payments pay a payment to make, or with [PlannedPayments.NO_CATEGORY] that none does. */
    suspend fun setPlannedCategory(id: Long, categoryKey: String) {
        val current = plannedDao.all().firstOrNull { it.id == id } ?: return
        plannedDao.update(current.copy(categoryKey = categoryKey))
    }

    /** Removes a payment to make. Transactions you linked to it go back to being matched by amount. */
    suspend fun removePlannedPayment(id: Long) {
        transactionDao.forgetPlannedPayment(id)
        plannedDao.delete(id)
    }

    /**
     * Says which payment to make a transaction pays: a payment's id, [PlannedPayments.NONE] for none of
     * them, or null to let the app match it by amount.
     */
    suspend fun setPlannedPayment(txId: Long, choice: Long?) = transactionDao.setPlannedPayment(txId, choice)

    /** Whether a transaction that looked like the payment to make [paymentId] was it; if not, it isn't asked about again. */
    suspend fun answer(txId: Long, paymentId: Long, yes: Boolean) = setPlannedPayment(txId, if (yes) paymentId else PlannedPayments.NONE)

    suspend fun setBudget(categoryKey: String?, limitMinor: Long, nowMs: Long = System.currentTimeMillis()) =
        budgetDao.upsert(BudgetEntity(categoryKey ?: BudgetEntity.ALL, "RWF", limitMinor, nowMs))

    suspend fun removeBudget(categoryKey: String?) = budgetDao.delete(categoryKey ?: BudgetEntity.ALL)

    /**
     * Makes [plan] your budgets: the monthly budget is what the salary leaves after payments to make and
     * saving, and each category in the plan gets its amount. A category the plan gives nothing loses
     * its budget, so no old budget says otherwise. Budgets for categories outside the plan stay.
     */
    suspend fun applyPlan(plan: SalaryPlan, nowMs: Long = System.currentTimeMillis()) {
        plan.budgets().forEach { (key, limit) -> if (limit != null) setBudget(key, limit, nowMs) else removeBudget(key) }
    }

    /**
     * Until v0.5.4 a plan could leave a category next to nothing for a month, "500 RWF for Eating out", and the app then told
     * you that you were over it. Those go. One you typed yourself stays, however small: it was saved on its own, while a plan
     * saves all of its budgets in the same moment.
     */
    suspend fun dropPlansTinyBudgets() {
        val all = budgetDao.all()
        all.filter { b -> b.categoryKey != BudgetEntity.ALL && b.limitMinor < SalaryPlanner.MIN_LINE_MINOR && all.count { it.createdAt == b.createdAt } > 1 }
            .forEach { budgetDao.delete(it.categoryKey) }
    }

    private fun toBudget(entity: BudgetEntity) = Budget(
        categoryKey = entity.categoryKey.takeIf { it != BudgetEntity.ALL },
        limitMinor = entity.limitMinor,
        currency = entity.currency,
        since = YearMonth.from(Instant.ofEpochMilli(entity.createdAt).atZone(ZoneId.systemDefault())),
    )

    companion object {
        /** What payees and people are filed under, as [Categorizer] wants it: the oldest rule first. */
        fun List<CategoryRuleEntity>.byAge(): Map<String, String> = sortedBy { it.createdAt }.associate { it.matchKey to it.categoryKey }

        fun build(
            txs: List<TransactionEntity>,
            wallets: List<WalletEntity>,
            rules: List<CategoryRuleEntity>,
            settlements: List<LoanSettlementEntity> = emptyList(),
            settings: CategorizerSettings = CategorizerSettings(),
            planned: List<PlannedPaymentEntity> = emptyList(),
            today: LocalDate = LocalDate.now(),
            /** The rate you typed, or your newest P2P order's: what values Binance besides your own buys. */
            usdtRate: UsdtRate? = null,
        ): Ledger {
            val walletById = wallets.associateBy { it.id }
            val read = txs.mapNotNull { e ->
                val wallet = walletById[e.walletId]?.takeIf { it.enabled } ?: return@mapNotNull null
                Triple(e, wallet, toTxn(e, wallet.type))
            }
            val overdraft = OverdraftTracker.state(read.map { it.third }, today)
            val charges = UnnamedCharges.of(read.map { it.third }, overdraft)
            val shown = read.map { (e, wallet, txn) ->
                Triple(e, wallet, charges[txn.id]?.let { txn.copy(feeMinor = txn.feeMinor + it, feeWorkedOut = true) } ?: txn)
            }
            val categorizer = Categorizer(rules.byAge(), settings, shown.map { it.third })
            val first = shown.map { (e, wallet, txn) -> LedgerRow(e, wallet, categorizer.categorize(txn)) }
            // What you had counted because no alert told of it goes once one does.
            val twice = if (first.any { it.countedByYou }) UntoldMoney.toldAfterAll(first.map { it.categorized }) else emptySet()
            if (twice.isNotEmpty()) return build(txs.filter { it.id !in twice }, wallets, rules, settlements, settings, planned, today, usdtRate)
            // Loans may re-file repayments, so they are worked out before anything is added up.
            val loans = Loans.build(first.map { it.categorized }, settlements.map(::toSettlement))
            val withLoans = first.mapIndexed { i, row -> row.copy(categorized = loans.categorized[i]) }
            val rates = UsdtRates.of(read.map { it.third }, usdtRate)
            val people = SamePeople.among(withLoans.map { it.categorized.txn })
            val settled = MoneyBack.settle(withLoans.map { it.categorized }, people)
            // What was won at betting depends on what it is counted with: one account's currency, or everything in RWF.
            val own = Betting.settle(settled)
            val valued = Betting.settle(settled.map(rates::inRwf))
            // Payments to make are matched last, so an own transfer or a loan is already known as one.
            val book = PlannedPayments.match(planned.map(::toPlanned), valued)
            val rows = withLoans.mapIndexed { i, row -> row.copy(categorized = own[i], planned = book.paymentFor(row.id), inRwf = valued[i]) }
            val balances = rows.mapNotNull { row ->
                val balance = row.entity.balanceAfterMinor ?: return@mapNotNull null
                if (row.entity.currency != "RWF") return@mapNotNull null
                val change = if (row.entity.direction == Direction.CREDIT) row.entity.amountMinor else -(row.entity.amountMinor + row.feeMinor)
                BalancePoint(row.wallet.id, row.categorized.txn.at, balance, change, row.id)
            }
            return Ledger(rows, balances, loans, overdraft, book, knownPeople = people)
        }

        private fun toPlanned(e: PlannedPaymentEntity) = PlannedPayment(
            id = e.id,
            name = e.name,
            amountMinor = e.amountMinor,
            currency = e.currency,
            monthly = e.monthly,
            addedAt = Instant.ofEpochMilli(e.createdAt).atOffset(ZoneOffset.ofTotalSeconds(e.utcOffsetSeconds)).toLocalDateTime(),
            categoryKey = e.categoryKey,
        )

        private fun toSettlement(e: LoanSettlementEntity) = LoanSettlement(
            id = e.id,
            personKey = e.personKey,
            name = e.personName,
            currency = e.currency,
            amountMinor = e.amountMinor,
            at = Instant.ofEpochMilli(e.settledAt).atOffset(ZoneOffset.ofTotalSeconds(e.utcOffsetSeconds)).toLocalDateTime(),
        )

        fun toTxn(e: TransactionEntity, wallet: Wallet) = Txn(
            id = e.id,
            wallet = wallet,
            direction = e.direction,
            kind = e.kind,
            template = e.template,
            source = e.source,
            amountMinor = e.amountMinor,
            feeMinor = e.feeMinor,
            currency = e.currency,
            at = Instant.ofEpochMilli(e.occurredAt).atOffset(ZoneOffset.ofTotalSeconds(e.utcOffsetSeconds)).toLocalDateTime(),
            counterparty = e.counterparty,
            counterpartyPhone = e.counterpartyPhone,
            counterpartyBank = e.counterpartyBank,
            description = e.description,
            categoryOverride = e.categoryKey,
            note = e.note,
            balanceAfterMinor = e.balanceAfterMinor,
            overdraftAvailableMinor = e.overdraftAvailableMinor,
            loanWith = e.loanWith,
            plannedChoice = e.plannedPaymentId,
            conversionId = e.conversionId,
            reference = e.externalId,
            linkedReference = e.linkedExternalId,
        )
    }
}
