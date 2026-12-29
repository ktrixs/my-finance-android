package app.myfinance.ui.pay

import androidx.compose.runtime.Immutable
import app.myfinance.data.AnalyticsRepository.Companion.byAge
import app.myfinance.data.BinanceState
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.data.WalletSummary
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.data.db.StartedPaymentEntity
import app.myfinance.insights.Budget
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorizer
import app.myfinance.insights.CategorizerSettings
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.LeftToday
import app.myfinance.insights.LoanAccount
import app.myfinance.insights.Loans
import app.myfinance.insights.MatchKeys
import app.myfinance.insights.PersonNames
import app.myfinance.insights.PlannedPayments
import app.myfinance.insights.Txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Wallet
import app.myfinance.pay.AMOUNT_AT_MTN
import app.myfinance.pay.AfterPayment
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.CodeWay
import app.myfinance.pay.DraftMessage
import app.myfinance.pay.FilledIn
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.KnownPayees
import app.myfinance.pay.MoMoFees
import app.myfinance.pay.MomoSim
import app.myfinance.pay.MtnCodes
import app.myfinance.pay.Network
import app.myfinance.pay.NewPayment
import app.myfinance.pay.OWN_LINE
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PaymentMatch
import app.myfinance.pay.PhoneNumbers
import app.myfinance.pay.PowerToken
import app.myfinance.pay.SavedPayee
import app.myfinance.ui.home.LeftNow
import app.myfinance.ui.home.PlanSettings
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/** The two pages on which a payment is filled in, one thing at a time. */
enum class PayStep { WHO, HOW_MUCH }

/** What you filled in so far, the way you typed it. */
@Immutable
data class PayForm(
    val kind: PayeeKind = PayeeKind.NUMBER,
    /** For the page with one field that takes anyone: what is typed or picked there says the [kind], and there is no choice of a network. */
    val anyone: Boolean = false,
    /** Typed to find someone, or to give their number or code: "aline", "0780000001", "05234". */
    val query: String = "",
    /** Picked from the list or from your contacts. */
    val picked: KnownPayee? = null,
    /** The number or code of a [picked] one whose messages hide it, or the number of your own account, your meter or a bill. */
    val digits: String = "",
    /** Adding an account or a meter of yours, instead of paying to one the app has. */
    val adding: Boolean = false,
    /** What to call the new one: the bank an account is at, or "Home" for a meter. */
    val label: String = if (kind == PayeeKind.BANK) MY_BANK else "",
    /** The network you chose on top. A number that is known to be on the other one, or starts like it, goes there. */
    val network: Network? = null,
    /** Who you chose [network] for, when there was someone by then: it holds for them, whatever their number says. */
    val networkFor: String? = null,
    val amountText: String = "",
    /** The amount was put there as a whole, as last time's is, or one you tapped: the next digit typed begins another. */
    val amountWhole: Boolean = false,
    /** The category you chose; null lets the app sort the payment, as it sorts any other. */
    val categoryKey: String? = null,
    val note: String = "",
    /** Who a loan is with, when this pays one back. */
    val loanWith: String? = null,
    /** How many of those you paid before are listed. */
    val showing: Int = PayUi.FEW,
    /** The page you went to. Null as long as you haven't gone to either: the one with something left to say. */
    val step: PayStep? = null,
    /** The page for [anyone] as it was when a bill was picked there, to go back to. */
    val cameFrom: PayForm? = null,
) {
    val amountMinor: Long? get() = amountText.toLongOrNull()?.takeIf { it > 0 }

    /** The number of who gets it, as far as it is known or typed. */
    val number: String get() = picked?.digits ?: if (picked != null) digits else query

    /** Who gets it, for [networkFor]: by how the number starts, so that you can still correct the rest of it, or by name. */
    private val payeeSoFar: String? get() = PhoneNumbers.start(number) ?: picked?.key

    /** Whether you chose [network] for this very payee, instead of before there was one. */
    val networkSaid: Boolean get() = networkFor != null && networkFor == payeeSoFar

    /**
     * Another way to pay. Between MTN and Airtel who gets it stays, and you say where their number is. Otherwise who
     * it was going to no longer fits, how much still may.
     */
    fun to(route: PayRoute): PayForm = when {
        // A bill found by its name has a page of its own, which knows itself where to begin.
        anyone && route.to.isBill -> billPage(route.to)
        route.to != kind ->
            PayForm(route.to, network = route.network, amountText = amountText, amountWhole = amountWhole, note = note, step = PayStep.WHO)
        route.network == null -> this
        else -> copy(network = route.network, networkFor = payeeSoFar)
    }

    private fun billPage(kind: PayeeKind) = PayForm(kind, amountText = amountText, amountWhole = amountWhole, note = note, cameFrom = this)

    /** With the amount that [text] is, all of it at once. */
    fun withAmount(text: String): PayForm =
        text.filter { it in '0'..'9' }.trimStart('0').take(MAX_DIGITS).let { copy(amountText = it, amountWhole = it.isNotEmpty()) }

    /**
     * With [digits] typed on to the amount. Those that would make it longer than any amount can be are left out, all of
     * them. One that was there as a whole makes way for the new one; only noughts go on to it, so 5,000 and 0 is 50,000.
     */
    fun typing(digits: String): PayForm {
        val before = if (amountWhole && digits.any { it != '0' }) "" else amountText
        return (before + digits).trimStart('0').let { if (it.length > MAX_DIGITS) this else copy(amountText = it, amountWhole = false) }
    }

    /** With the last digit of the amount taken back. */
    fun takingBack(): PayForm = copy(amountText = amountText.dropLast(1), amountWhole = false)

    /** With who gets it picked. If their number is known too, how much is all that is left to say. */
    fun withPayee(payee: KnownPayee): PayForm = when {
        // How much such a bill comes to is said in MTN's window, so its own page is all there is to it.
        anyone && !PayRoute.of(payee.kind).asksHowMuch -> billPage(payee.kind).copy(picked = payee)
        else -> copy(
            kind = payee.kind, query = "", picked = payee, digits = "", networkFor = null, adding = false,
            step = if (payee.digits != null) PayStep.HOW_MUCH else PayStep.WHO,
        )
    }

    /** Back to choosing who gets it, [on] the same network. A loan was with the one before. */
    fun withoutPayee(on: Network? = network): PayForm = copy(
        kind = if (anyone) PayeeKind.NUMBER else kind,
        query = "", picked = null, digits = "", network = on.takeUnless { anyone }, networkFor = null, loanWith = null,
        categoryKey = categoryKey.takeIf { loanWith == null }, step = PayStep.WHO,
    )

    /** Looking for someone by [text], instead of the one picked before. */
    fun looking(text: String): PayForm = (if (picked == null) this else withoutPayee())
        .let { it.copy(kind = if (anyone) PayUi.kindTyped(text) else it.kind, query = text, step = PayStep.WHO) }

    companion object {
        const val MY_BANK = "I&M Bank"
        const val MAX_NOTE = 300

        /** "10000000", the most MoMo sends at a time. */
        private const val MAX_DIGITS = 8
    }
}

/** What paying needs from everything saved, put together once for each change instead of for each letter typed. */
class PayData(
    val summaries: List<WalletSummary>,
    val ledger: Ledger,
    rules: List<CategoryRuleEntity> = emptyList(),
    settings: CategorizerSettings = CategorizerSettings(),
    saved: List<SavedPayee> = emptyList(),
    /** Payments opened from the app that MoMo has said nothing about yet, the last one first. */
    val waiting: List<StartedPaymentEntity> = emptyList(),
    val plan: PlanSettings = PlanSettings(),
    val binance: BinanceState? = null,
    val codeWay: (PayRoute) -> CodeWay = CodeWay::start,
    val budgets: List<Budget> = emptyList(),
) {
    val txns: List<Txn> = ledger.rows.filter { it.wallet.type == Wallet.MOMO }.map { it.categorized.txn }
    val categorizer = Categorizer(rules.byAge(), settings, ledger.rows.map { it.categorized.txn })
    val people: List<KnownPayee> = KnownPayees.people(ledger.categorized, saved)
    val shops: List<KnownPayee> = KnownPayees.shops(ledger.categorized, saved)

    /** What was paid for each meter and for the line of each other person, newest first, by the number in the message. */
    private val amountsByNumber: Map<String, List<Long>> by lazy {
        ledger.rows.filter { it.wallet.type == Wallet.MOMO }.sortedByDescending { it.entity.occurredAt }
            .mapNotNull { row -> numberOnBill(row)?.let { it to row.entity.amountMinor } }
            .groupBy({ it.first }, { it.second })
    }

    private val yours: Map<PayeeKind, List<KnownPayee>> =
        PayeeKind.entries.filter { it.isYours }.associateWith { KnownPayees.yours(it, saved).map(::withLastAmounts) }
    val accounts: List<KnownPayee> get() = known(PayeeKind.BANK)
    private val lines: List<KnownPayee> by lazy { listOf(PayUi.MY_LINE) + KnownPayees.lines(people, saved).map(::withLastAmounts) }

    /** Whoever and whatever has a number to pay by, those you pay again and again first. Airtime has a page of its own: a line is somebody's number too. */
    val everyone: List<KnownPayee> by lazy { (people + shops + yours.values.flatten()).sortedWith(KnownPayees.LIKELIEST) }

    /** Your accounts at the bank as MoMo names them when money comes in from there, whole or only their end. */
    val accountsSeen: List<String> = ledger.categorized
        .filter { it.category == Categories.TRANSFERS && it.txn.direction == Direction.CREDIT }
        .mapNotNull { BankAccounts.inMessage(it.txn.description) }
        .distinct()

    private val momo: WalletSummary? = summaries.firstOrNull { it.wallet.type == Wallet.MOMO && it.balanceMinor != null }
    val momoMinor: Long? = momo?.balanceMinor
    val momoAt: Long? = momo?.balanceAt

    /** Everyone or everything the app knows a number of, the likeliest first. */
    fun known(kind: PayeeKind): List<KnownPayee> = when (kind) {
        PayeeKind.NUMBER -> people
        PayeeKind.SHOP -> shops
        PayeeKind.LINE -> lines
        else -> yours[kind].orEmpty()
    }

    private val billAmounts: Map<PayRoute, List<Long>> by lazy {
        txns.sortedByDescending { it.at }
            .flatMap { t -> PaymentMatch.routesOf(t).filter { it.to.isBill }.map { it to t.amountMinor } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, amounts) -> amounts.distinct() }
    }

    /** What the last bills paid by [route] came to, newest first, each amount once. */
    fun lastAmounts(route: PayRoute): List<Long> = billAmounts[route].orEmpty()

    private fun numberOnBill(row: LedgerRow): String? {
        val t = row.categorized.txn
        PowerToken.of(row.entity.token, t.description)?.meter?.let { return "${PayeeKind.METER}:$it" }
        return t.counterpartyPhone?.takeIf { PayRoute.AIRTIME in PaymentMatch.routesOf(t) }?.let(PhoneNumbers::local)?.let { "${PayeeKind.LINE}:$it" }
    }

    private fun withLastAmounts(bill: KnownPayee): KnownPayee = when (bill.kind) {
        PayeeKind.METER, PayeeKind.LINE -> amountsByNumber[bill.key]?.let { bill.copy(lastAmounts = it.distinct().take(PayUi.LAST_AMOUNTS)) } ?: bill
        else -> bill
    }
}

/** What is still missing before the payment can be opened. */
enum class Missing { SIM, PAYEE, DIGITS, NETWORK, AMOUNT }

/** The category a payment will get. */
@Immutable
data class Filed(val category: Category, val source: CategorySource)

/** The same amount to the same payee moments ago. */
@Immutable
data class SamePayment(
    val at: LocalDateTime,
    /** MoMo said it went through; otherwise its code was opened and nothing has come since. */
    val confirmed: Boolean,
)

@Immutable
data class PayUiState(
    val loading: Boolean = true,
    val step: PayStep = PayStep.WHO,
    val kind: PayeeKind = PayeeKind.NUMBER,
    /** Whether anyone can be typed or picked, as in [PayForm.anyone]. */
    val anyone: Boolean = false,
    /** MoMo's balance as its last message stated it, and when. */
    val momoMinor: Long? = null,
    val momoAt: Long? = null,
    /** The SIM card it goes out on, where there is more than one. */
    val sim: MomoSim = MomoSim(),
    /** Who gets it: picked, or typed in full. */
    val payee: KnownPayee? = null,
    /** Where a number is paid: the one chosen on top, until the number says otherwise. Null for a shop or a bank, and where nothing says it yet. */
    val network: Network? = null,
    /** The network the number starts like, where that isn't the one you chose. */
    val startsLike: Network? = null,
    /** Only how the number starts says that it is on [network], where you chose none. */
    val networkByStart: Boolean = false,
    /** Neither the number nor a payment says which network it is on, so that is for you to say. */
    val asksNetwork: Boolean = false,
    /** How much of it the code will tell MTN; its window asks for the rest. */
    val filledIn: FilledIn = FilledIn.ALL,
    /** Who to choose from, while no one is chosen. */
    val choices: List<KnownPayee> = emptyList(),
    /** How many more there are to show. */
    val moreChoices: Int = 0,
    /** Bills that go by the name typed, each with a page of its own. */
    val bills: List<Bill> = emptyList(),
    /** The shop's code that the digits typed are as well, while they look like the beginning of a mobile number. */
    val orShop: KnownPayee? = null,
    /** The digits typed can't be the payee's: how the messages say their number, or your account, ends. */
    val shouldEndWith: String? = null,
    /** An account of yours that MoMo's messages give in full, to save typing it. */
    val accountOffered: String? = null,
    /** Someone with a number who may be the one picked: MoMo has shortened the names it writes. For you to say. */
    val maybeSame: KnownPayee? = null,
    /** Never paid before, as far as the app knows. */
    val first: Boolean = false,
    val quickAmounts: List<Long> = emptyList(),
    val cost: AfterPayment? = null,
    /** What MoMo charges for a bill that only MTN's window says the amount of, where that doesn't depend on it. */
    val billFee: Long? = null,
    val filed: Filed? = null,
    /** What it is most likely for, when the app knows nothing about who gets it. */
    val likely: List<Category> = emptyList(),
    /** The payment to make ("Tuition") that this pays. */
    val planned: String? = null,
    /** What is left to spend today once this is paid, or now while there is no amount. Null for your own money moving. */
    val left: LeftToday? = null,
    val same: SamePayment? = null,
    val tooLarge: Boolean = false,
    val missing: Missing? = Missing.PAYEE,
    /** The payment as filled in; null while something is [missing]. */
    val payment: NewPayment? = null,
)

/** Works out the screen from what is filled in and what the app knows. */
object PayUi {
    /** How many people or shops are listed before you ask for more, or while you type to find one. */
    const val FEW = 8
    private const val MATCHES = 8

    /** How many "Show more" adds. Never everyone at once: that can be hundreds, and would hold up the screen. */
    const val MORE = 20
    private const val QUICK_AMOUNTS = 4
    const val LAST_AMOUNTS = 2
    private val ROUND_AMOUNTS = listOf(1_000L, 2_000L, 5_000L, 10_000L)
    private val AMOUNTS_TO_BANK = listOf(20_000L, 50_000L, 100_000L)
    private val AMOUNTS_OF_AIRTIME = listOf(500L, 1_000L, 2_000L, 5_000L)
    private val AMOUNTS_OF_POWER = listOf(2_000L, 5_000L, 10_000L, 20_000L)

    /** Bills whose fee MTN publishes as one amount. */
    private val ONE_FEE = setOf(PayRoute.WATER, PayRoute.IREMBO)

    /** How many digits a shop's code has that begins with 07. With fewer or more it is a mobile number that isn't whole yet. */
    private val SHOPS_LIKE_NUMBERS = 5..7

    /** The line your MoMo is on: the one airtime goes to unless you say otherwise. */
    val MY_LINE = KnownPayee(PayeeKind.LINE, OWN_LINE)

    /** What is known of the network a number is on, as [PayUiState] has it. */
    private class OnNetwork(val network: Network?, val startsLike: Network? = null, val byStart: Boolean = false, val asked: Boolean = false)

    /** For a shop, a bank or a bill. */
    private val NEITHER = OnNetwork(null)

    /** Paying the same again this soon is more likely a mistake than a second payment. */
    private val SOON: Duration = Duration.ofMinutes(10)

    /** MoMo's messages are in Kigali time, which never changes for summer. */
    private val KIGALI: ZoneOffset = ZoneOffset.ofHours(2)

    /** [now] is the time in Kigali. */
    fun build(form: PayForm, data: PayData, now: LocalDateTime, sim: MomoSim = MomoSim()): PayUiState {
        val today = now.toLocalDate()
        val payee = payee(form, data)
        val digits = payee?.digits
        val on = if (form.kind == PayeeKind.NUMBER) networkOf(form, payee) else NEITHER
        val network = on.network
        val route = PayRoute.of(form.kind, network ?: Network.MTN)
        val amount = form.amountMinor
        val tooLarge = amount != null && amount > MtnCodes.MOST
        val fee = amount?.let { MoMoFees.estimate(route, it, data.txns, today) }
        val whole = digits != null && MtnCodes.fits(route, digits)
        val networkToSay = form.kind == PayeeKind.NUMBER && network == null
        val missing = when {
            sim.unknown -> Missing.SIM
            payee == null -> Missing.PAYEE
            !whole -> Missing.DIGITS
            networkToSay -> Missing.NETWORK
            route.asksHowMuch && (amount == null || tooLarge) -> Missing.AMOUNT
            else -> null
        }

        val due = if (route.asksHowMuch) amount else AMOUNT_AT_MTN
        val draft = payee?.takeIf { form.kind != PayeeKind.BANK && route.asksHowMuch }?.let { DraftMessage.of(route, it, amount ?: 0, fee ?: 0, now) }
        val categorized = draft?.let(data.categorizer::categorize)
        val filed = when {
            categorized == null -> null
            form.categoryKey != null -> Categories.byKey(form.categoryKey)?.let { Filed(it, CategorySource.YOU) }
            amount != null && paysLoan(categorized.category, payee, amount, data) -> Filed(Categories.LOANS, CategorySource.LOAN)
            else -> Filed(categorized.category, categorized.source)
        }
        val paid = if (categorized != null && filed != null && amount != null && !tooLarge) categorized.copy(category = filed.category, source = filed.source) else null
        val listsYours = form.kind.isYours && !form.anyone
        val choices = when {
            listsYours -> data.known(form.kind)
            // All that is missing is their number.
            form.picked != null && form.picked.digits == null -> emptyList()
            else -> choices(form, network, data).filter { it.key != payee?.key }
        }
        val most = when {
            listsYours -> choices.size
            form.query.isBlank() -> form.showing
            else -> maxOf(form.showing, MATCHES)
        }

        return PayUiState(
            loading = false,
            step = step(form, clear = route.asksHowMuch && whole && !networkToSay),
            kind = form.kind,
            anyone = form.anyone,
            momoMinor = data.momoMinor,
            momoAt = data.momoAt,
            sim = sim,
            payee = if (network == null) payee else payee?.copy(network = network),
            network = network,
            startsLike = on.startsLike,
            networkByStart = on.byStart,
            asksNetwork = on.asked && whole,
            filledIn = data.codeWay(route).filledIn,
            choices = choices.take(most),
            moreChoices = (choices.size - most).coerceAtLeast(0),
            bills = if (form.anyone) billsCalled(form.query) else emptyList(),
            orShop = if (form.anyone && payee == null) orShop(form.query, data) else null,
            shouldEndWith = shouldEndWith(form, payee, data),
            accountOffered = data.accountsSeen.mapNotNull(BankAccounts::clean).firstOrNull { seen -> data.accounts.none { it.digits == seen } }
                ?.takeIf { form.kind == PayeeKind.BANK && form.digits.isEmpty() },
            maybeSame = maybeSame(form, data),
            first = digits != null && payee.times == 0 && payee.lastAt == null,
            quickAmounts = quickAmounts(route, payee, data),
            cost = if (amount == null || fee == null) null else AfterPayment(amount, fee, data.momoMinor, data.ledger.overdraft.availableMinor),
            billFee = if (route in ONE_FEE) MoMoFees.estimate(route, AMOUNT_AT_MTN, data.txns, today) else null,
            filed = filed,
            likely = categorized?.takeIf { it.source == CategorySource.UNSORTED }?.let(data.ledger.likely::of).orEmpty(),
            planned = paid?.let { PlannedPayments.match(data.ledger.planned.payments, data.ledger.inRwf + it).paymentFor(DraftMessage.ID)?.name },
            left = when {
                form.kind == PayeeKind.BANK || !route.asksHowMuch -> null
                amount == null -> LeftNow.of(data.summaries, data.ledger, LeftNow.monthly(data.budgets, data.ledger, today), data.plan, today, data.binance)
                else -> paid?.let { LeftNow.after(it, data.summaries, data.ledger, data.budgets, data.plan, today, data.binance) }
            },
            same = if (digits == null || amount == null || !route.asksHowMuch) null else same(route, payee, digits, amount, data, now),
            tooLarge = tooLarge,
            missing = missing,
            payment = if (missing != null || payee == null || due == null) null else {
                NewPayment(route, payee, due, form.categoryKey, form.note, form.loanWith)
            },
        )
    }

    /**
     * The page to show: how much, once it is [clear] who gets it and you went on. Someone filled in for you, to pay
     * them again or because you have one account, needs no going on; a number you typed does, for only you know when
     * it is right.
     */
    private fun step(form: PayForm, clear: Boolean): PayStep = when {
        !clear || form.step == PayStep.WHO -> PayStep.WHO
        form.step == PayStep.HOW_MUCH || (form.query.isBlank() && form.digits.isBlank()) -> PayStep.HOW_MUCH
        else -> PayStep.WHO
    }

    /** Filled in to pay the same payee the same amount as [row] did. */
    fun again(row: LedgerRow, data: PayData): PayForm {
        val t = row.categorized.txn
        val route = PaymentMatch.routesOf(t).firstOrNull() ?: PayRoute.MOMO_NUMBER
        val kind = route.to
        val form = starting(route).withAmount(t.amountMinor.toString())
        if (kind == PayeeKind.BANK) return form
        if (kind.isBill) {
            // MoMo names only the company. Whose bill it was is there when it was paid from the app.
            val digits = if (kind == PayeeKind.LINE) PhoneNumbers.local(t.counterpartyPhone) else PowerToken.of(row.entity.token, t.description)?.meter
            val known = data.known(kind).firstOrNull { it.digits == digits }
            return form.copy(picked = known ?: digits?.let { KnownPayee(kind, it) }, categoryKey = t.categoryOverride)
        }
        val payee = KnownPayees.whoGot(t, data.known(kind))
            ?: KnownPayee(kind, digits = null, momoName = t.counterparty, network = route.network, numberEnd = PhoneNumbers.visibleEnd(t.counterpartyPhone))
        // A category you gave that payment by hand most likely fits this one too.
        return form.copy(picked = payee, categoryKey = t.categoryOverride, loanWith = t.loanWith)
    }

    /**
     * Filled in to pay the one the app knows by [digits], by [route], as much as the last time. That is where the page
     * opens, so back from there is out of it. Null for a number that is new to the app: no one but you may fill in a
     * stranger's.
     */
    fun to(digits: String, route: PayRoute, data: PayData): PayForm? =
        data.known(route.to).firstOrNull { it.digits == digits }?.let { payee ->
            // Mostly it is as much as the last time, and one digit is enough to make it another amount.
            starting(route).withPayee(payee).withAmount(payee.lastAmounts.firstOrNull()?.takeIf { route.asksHowMuch }?.toString().orEmpty()).copy(step = null)
        }

    /** The form for [route], where that is already said. Someone else than the one filled in can be anyone, on either network. */
    private fun starting(route: PayRoute): PayForm = when (route.to) {
        PayeeKind.NUMBER, PayeeKind.SHOP -> PayForm(route.to, anyone = true)
        else -> PayForm(route.to, network = route.network)
    }

    /** Filled in to pay back all that is owed to [account]'s person. */
    fun payBack(account: LoanAccount, data: PayData): PayForm {
        val them = data.people.filter { PersonNames.same(it.momoName, account.name) || PersonNames.same(it.given, account.name) }
        val payee = them.filter { it.digits != null }.singleOrNull() ?: them.singleOrNull()
            ?: KnownPayee(PayeeKind.NUMBER, digits = null, given = account.name)
        return PayForm(PayeeKind.NUMBER, anyone = true, picked = payee, categoryKey = Categories.LOANS.key, loanWith = account.name)
            .withAmount((-account.balanceMinor).coerceAtLeast(0).toString())
    }

    /**
     * The one picked, with the number typed for them if it was missing; or whoever has the number or code typed. Of
     * your own accounts and meters, the one you used last unless you pick another, and airtime is for your own line.
     */
    private fun payee(form: PayForm, data: PayData): KnownPayee? {
        val known = data.known(form.kind)
        form.picked?.takeUnless { form.adding }?.let { return if (it.digits != null) it else it.copy(digits = digitsIn(form.digits, it.kind)) }
        if (form.kind.isYours && !form.adding && known.isNotEmpty()) return known.first()
        val typed = when {
            // An account is saved first, and is there to pick then.
            form.kind == PayeeKind.BANK -> null
            form.kind == PayeeKind.LINE && form.query.isBlank() -> OWN_LINE
            form.kind == PayeeKind.NUMBER || form.kind == PayeeKind.SHOP || form.kind == PayeeKind.LINE -> digitsIn(form.query, form.kind)
            else -> digitsIn(form.digits, form.kind)
        } ?: return null
        // A meter that is there already can get its name now.
        val label = form.label.trim().ifEmpty { null }
        return known.firstOrNull { it.digits == typed }?.let { if (label == null) it else it.copy(given = label) } ?: KnownPayee(form.kind, typed, given = label)
    }

    /** The number, code or account that [text] is, once it is whole. */
    fun digitsIn(text: String, kind: PayeeKind): String? = when (kind) {
        PayeeKind.NUMBER, PayeeKind.LINE -> PhoneNumbers.local(text)
        PayeeKind.SHOP -> text.filterNot(Char::isWhitespace).takeIf { MtnCodes.fits(PayRoute.MOMO_PAY, it) }
        PayeeKind.BANK -> BankAccounts.clean(text)
        else -> text.filter { it.isLetterOrDigit() }.uppercase().takeIf { MtnCodes.fits(PayRoute.of(kind), it) }
    }

    /** What [text], typed where anyone fits, gives: a mobile number from its first digits on, or else a shop's code. */
    fun kindTyped(text: String): PayeeKind = when {
        PhoneNumbers.local(text) != null || PhoneNumbers.begins(text) -> PayeeKind.NUMBER
        digitsIn(text, PayeeKind.SHOP) != null -> PayeeKind.SHOP
        else -> PayeeKind.NUMBER
    }

    /** The shop whose code [text] is, if it isn't the mobile number it begins like. Those the app knows are listed anyway. */
    private fun orShop(text: String, data: PayData): KnownPayee? = digitsIn(text, PayeeKind.SHOP)
        ?.takeIf { code -> code.length in SHOPS_LIKE_NUMBERS && data.shops.none { it.digits == code } }
        ?.let { KnownPayee(PayeeKind.SHOP, it) }

    /**
     * The network the money goes to: what you said of this very payee, what a payment to their number showed, how the
     * number starts, and until one of those tells, the network chosen on top. With it the network the number starts
     * like, where that made the difference or speaks against what you said. Where nothing is chosen on top, it can be
     * that nothing tells.
     */
    private fun networkOf(form: PayForm, payee: KnownPayee?): OnNetwork {
        val chosen = form.network ?: Network.MTN
        val starts = PhoneNumbers.start(form.number)?.let(PhoneNumbers::network)
        if (form.networkSaid) return OnNetwork(chosen, starts?.takeIf { it != chosen }, asked = form.anyone && starts == null)
        // The number just typed for someone can be another one than they were paid on.
        val typedForThem = form.picked != null && form.picked.digits == null
        if (!typedForThem) payee?.network?.let { return OnNetwork(it) }
        if (form.anyone) return OnNetwork(starts ?: payee?.network, byStart = starts != null, asked = starts == null && payee?.network == null)
        val otherwise = payee?.network ?: chosen
        return OnNetwork(starts ?: otherwise, starts?.takeIf { it != otherwise })
    }

    /**
     * Everyone who fits what is typed so far, the ones you pay again and again first. Before anything is typed, those
     * you can pay on [network], or simply all of them where anyone fits.
     */
    private fun choices(form: PayForm, network: Network?, data: PayData): List<KnownPayee> {
        val known = if (form.anyone) data.everyone else data.known(form.kind)
        val typed = form.query.trim()
        fun offered() = if (form.anyone) known else {
            known.filter { network == null || network == (it.network ?: it.digits?.let(PhoneNumbers::network) ?: Network.MTN) }
        }
        if (typed.isEmpty()) return offered()
        if (typed.none(Char::isLetter)) {
            val digits = typed.filter(Char::isDigit).removePrefix("250").ifEmpty { return offered() }
            // A whole number or code is its own answer, shown by itself.
            val whole = digitsIn(typed, form.kind)
            return known.filter { it.digits != null && digits in it.digits!! && (it.digits != whole || it.kind != form.kind) }
        }
        val words = wordsIn(typed)
        return known.filter { payee -> words.areIn("${payee.given.orEmpty()} ${payee.momoName.orEmpty()} ${Bills.of(payee.kind)?.called.orEmpty()}") }
    }

    /** The bills whose name [text] is, or begins to be. */
    private fun billsCalled(text: String): List<Bill> =
        if (text.none(Char::isLetter)) emptyList() else wordsIn(text).let { words -> Bills.ALL.filter { words.areIn(it.called) } }

    private fun wordsIn(text: String): List<String> = MatchKeys.normalize(text).split(' ').filter { it.isNotEmpty() }

    /** Whether each of these words is one in [name], or the beginning of one. */
    private fun List<String>.areIn(name: String): Boolean {
        val parts = MatchKeys.normalize(name).split(' ')
        return all { word -> parts.any { it.startsWith(word) } }
    }

    /** What you paid them last, or for such a bill, then round amounts. */
    private fun quickAmounts(route: PayRoute, payee: KnownPayee?, data: PayData): List<Long> {
        val (last, round) = when (route) {
            PayRoute.EKASH_ACCOUNT -> return AMOUNTS_TO_BANK
            PayRoute.AIRTIME -> data.lastAmounts(route).take(LAST_AMOUNTS) to AMOUNTS_OF_AIRTIME
            // What this meter got last, or any, where the message doesn't say which it was for.
            PayRoute.ELECTRICITY -> (payee?.lastAmounts?.ifEmpty { null } ?: data.lastAmounts(route).take(LAST_AMOUNTS)) to AMOUNTS_OF_POWER
            else -> payee?.lastAmounts.orEmpty() to ROUND_AMOUNTS
        }
        return (last + round).distinct().take(QUICK_AMOUNTS)
    }

    /** The digits a number or account should end with, by MoMo's messages, when the ones given end otherwise. */
    private fun shouldEndWith(form: PayForm, payee: KnownPayee?, data: PayData): String? {
        if (form.kind == PayeeKind.BANK) {
            val account = BankAccounts.clean(form.digits)?.takeIf { form.label.trim() == PayForm.MY_BANK } ?: return null
            val ends = data.accountsSeen.mapNotNull(BankAccounts::visibleEnd)
            return ends.firstOrNull()?.takeIf { ends.none(account::endsWith) }
        }
        val end = form.picked?.numberEnd ?: return null
        return end.takeIf { payee?.digits?.endsWith(it) == false }
    }

    /**
     * The one person with a number whose name can be the one picked: "Silas S." is what MoMo now calls "SILAS
     * SIBOMANA", but also any other Silas S., so the number is only offered.
     */
    private fun maybeSame(form: PayForm, data: PayData): KnownPayee? {
        val picked = form.picked?.takeIf { it.kind == PayeeKind.NUMBER && it.digits == null && form.digits.isBlank() } ?: return null
        return data.people.filter { other ->
            other.digits != null && PersonNames.same(other.momoName, picked.momoName) && picked.numberEnd?.let(other.digits!!::endsWith) != false
        }.singleOrNull()
    }

    /** Whether the app will take the payment for paying back what you owe them, as [Loans] does once it is made. */
    private fun paysLoan(category: Category, payee: KnownPayee, amount: Long, data: PayData): Boolean {
        if (category != Categories.SENT_PEOPLE) return false
        val name = payee.momoName ?: payee.given ?: return false
        val owed = data.ledger.loans.accounts.firstOrNull { it.currency == "RWF" && it.balanceMinor < 0 && PersonNames.same(it.name, name) } ?: return false
        return amount <= -owed.balanceMinor + Loans.RWF_ALLOWANCE
    }

    private fun same(route: PayRoute, payee: KnownPayee, digits: String, amount: Long, data: PayData, now: LocalDateTime): SamePayment? {
        val soon = { at: LocalDateTime -> !at.isAfter(now.plus(PaymentMatch.EARLY)) && Duration.between(at, now) <= SOON }
        val opened = data.waiting.firstOrNull { it.route == route && it.digits == digits && it.amountMinor == amount && soon(inKigali(it.startedAt)) }
        val paid = data.txns.filter { t ->
            t.amountMinor == amount && soon(t.at) && route in PaymentMatch.routesOf(t) &&
                (route.to == PayeeKind.BANK || route.to.isBill || KnownPayees.whoGot(t, listOf(payee)) != null)
        }.maxByOrNull { it.at }
        return paid?.let { SamePayment(it.at, confirmed = true) } ?: opened?.let { SamePayment(inKigali(it.startedAt), confirmed = false) }
    }

    fun inKigali(epochMs: Long): LocalDateTime = Instant.ofEpochMilli(epochMs).atOffset(KIGALI).toLocalDateTime()
}
