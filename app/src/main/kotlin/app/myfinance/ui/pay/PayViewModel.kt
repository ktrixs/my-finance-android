package app.myfinance.ui.pay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.db.PaymentStatus
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.pay.BankAccounts
import app.myfinance.pay.CodeOpener
import app.myfinance.pay.CodeWay
import app.myfinance.pay.FilledIn
import app.myfinance.pay.KnownPayee
import app.myfinance.pay.MomoSim
import app.myfinance.pay.NewPayment
import app.myfinance.pay.Opened
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.pay.PaymentsRepository
import app.myfinance.pay.PhoneNumbers
import app.myfinance.pay.Sim
import app.myfinance.pay.SimCard
import app.myfinance.sms.SmsFeature
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fills in a payment, opens MTN's code for it and follows what becomes of it. The payment itself is made in MTN's
 * window, with your PIN; this side only learns of it from MoMo's message.
 */
@HiltViewModel
class PayViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    book: PayBook,
    analytics: AnalyticsRepository,
    private val payments: PaymentsRepository,
    private val settings: SettingsRepository,
    private val opener: CodeOpener,
    val sms: SmsFeature,
) : ViewModel() {
    /** What you typed is kept here as it is, so no letter gets lost on its way round through [state]. */
    var form by mutableStateOf(if (anyoneAsked()) PayForm(anyone = true) else routeAsked().let { PayForm(it.to, network = it.network) })
        private set

    /** Filled in, with something to read before MTN's window opens and covers it; null otherwise. */
    var ready by mutableStateOf<ReadyUi?>(null)
        private set

    /** Where the last code went, for what to do next. Not known after Android closed the app meanwhile. */
    var opened by mutableStateOf<Opened?>(null)
        private set

    /** Something that went wrong with a contact, in words; null once you go on. */
    var contactProblem by mutableStateOf<String?>(null)
        private set

    /** On its way to MTN's window: a second tap must not start a second payment. */
    private var opening = false

    private val data: StateFlow<PayData?> = book.data

    /** Which SIM card your MoMo is on, as far as the app can tell; null until it has looked. */
    private val sims = MutableStateFlow<MomoSim?>(null)

    val state: StateFlow<PayUiState> = combine(snapshotFlow { form }, data.filterNotNull(), sims.filterNotNull(), ::Triple)
        .conflate()
        .map { (form, data, sim) -> build(form, data, sim) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PayUiState(step = stepAsked(), kind = form.kind, anyone = form.anyone, network = form.network),
        )

    /** The SIM card the code went out on; null on a phone where there is nothing to choose. */
    val simUsed: StateFlow<SimUsed?> = combine(sims.filterNotNull(), savedState.getStateFlow(OTHER_SIM_TRIED, false)) { sim, tried ->
        sim.card?.takeIf { sim.cards.size > 1 }?.let { SimUsed(it, sim.other.takeUnless { tried }, sim.sure) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How much of the started payment its last code told MTN, kept by name for when Android closes the app meanwhile. */
    private val filledIn: Flow<FilledIn?> = savedState.getStateFlow<String?>(FILLED_IN, null).map { name -> FilledIn.entries.firstOrNull { it.name == name } }

    /** The payment whose code was opened, until you are done with it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val started: StateFlow<StartedUi?> = savedState.getStateFlow(STARTED, NONE)
        .flatMapLatest { id ->
            if (id == NONE) flowOf(null) else combine(payments.observe(id), analytics.ledger, filledIn, settings.settings) { payment, book, filledIn, s ->
                payment?.takeIf { it.status != PaymentStatus.DROPPED }
                    ?.let { StartedUi.of(it, book, filledIn ?: CodeWay.sure(it.route), s.codeWay(it.route)) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val sim: Sim get() = opener.sim
    val severalSims: Boolean get() = opener.severalSims

    /** Your contacts are what this page was opened for, and they haven't been yet. */
    val opensContacts: Boolean get() = contactsAsked && savedState.get<Boolean>(CONTACTS_OPENED) != true

    /** The keyboard is there from the start: this page was opened to type in it, and nothing has been typed or picked yet. */
    val typesAtOnce: Boolean get() = !contactsAsked && form == PayForm(anyone = true)

    private val contactsAsked: Boolean get() = savedState.get<Boolean>("contacts") == true

    init {
        viewModelScope.launch { settleTrials() }
        lookAtSims()
        // Paying someone again, or paying a loan back: filled in from it, unless you were quicker.
        val again = savedState.get<Long>("tx")?.takeIf { it > 0 }
        val loan = savedState.get<String>("loan")
        val to = savedState.get<String>("to")
        if (again != null || loan != null || to != null) {
            val empty = form
            viewModelScope.launch {
                // The first that is there can be from before what this page was opened for.
                val filled = data.filterNotNull().mapNotNull { known ->
                    when {
                        again != null -> known.ledger.rows.firstOrNull { it.id == again }?.let { PayUi.again(it, known) }
                        loan != null -> known.ledger.loans.accounts.firstOrNull { it.key == loan && it.currency == "RWF" }?.let { PayUi.payBack(it, known) }
                        else -> PayUi.to(to!!, routeAsked(), known)
                    }
                }.first()
                if (form == empty) form = filled
            }
        }
    }

    /** Whether this page was opened for its one field that takes anyone, instead of for one way to pay. */
    private fun anyoneAsked(): Boolean = savedState.get<String>("kind") == ANYONE

    /** The way to pay this page was opened for. In a page that an older version left open, only the kind of payee is there. */
    private fun routeAsked(): PayRoute {
        val name = savedState.get<String>("kind")
        return PayRoute.entries.firstOrNull { it.name == name }
            ?: PayRoute.of(PayeeKind.entries.firstOrNull { it.name == name } ?: PayeeKind.NUMBER)
    }

    /** Which page that most likely starts with, for the moment until everything saved is read. */
    private fun stepAsked(): PayStep {
        val someone = (savedState.get<Long>("tx") ?: 0) > 0 || savedState.get<String>("loan") != null || savedState.get<String>("to") != null
        return if (someone || form.kind == PayeeKind.BANK || form.kind == PayeeKind.LINE) PayStep.HOW_MUCH else PayStep.WHO
    }

    fun setRoute(route: PayRoute) = change { it.to(route) }

    /** On to how much, once it is clear who gets it. */
    fun next() = change { it.copy(step = PayStep.HOW_MUCH) }

    /** Back to who gets it. What is filled in stays. */
    fun backToWho() = change { it.copy(step = PayStep.WHO) }

    /** Back from the page of a bill to where it was found. */
    fun backToAnyone() = change { it.cameFrom ?: it }

    fun setQuery(text: String) = change { it.looking(text.take(MAX_QUERY)) }

    fun setDigits(text: String) = change { it.copy(digits = text.take(MAX_QUERY)) }

    fun setLabel(text: String) = change { it.copy(label = text.take(MAX_QUERY)) }

    fun pick(payee: KnownPayee) = change { it.withPayee(payee) }

    /** Another account, meter or the like of yours, or not after all. */
    fun addYours(on: Boolean) = change { it.copy(adding = on, digits = "", step = PayStep.WHO) }

    fun showMore() = change { it.copy(showing = it.showing + PayUi.MORE) }

    /** Back to choosing, among those on the network the page shows. */
    fun clearPayee() = change { it.withoutPayee(state.value.network) }

    fun setAmount(text: String) = change { it.withAmount(text) }

    /** The number keys: each works on the amount as it is by then, however fast they follow each other. */
    fun typeAmount(digits: String) = change { it.typing(digits) }

    fun takeBackDigit() = change { it.takingBack() }

    fun setCategory(key: String) = change { it.copy(categoryKey = key) }

    fun setNote(text: String) = change { it.copy(note = text.take(PayForm.MAX_NOTE)) }

    private fun change(to: (PayForm) -> PayForm) {
        contactProblem = null
        form = to(form)
    }

    /** Someone picked from your contacts, or null when the contacts app gave no number. */
    fun pickContact(contact: PickedContact?) {
        val number = PhoneNumbers.local(contact?.number)
        if (number == null) {
            contactProblem = when {
                contact == null -> "Your contacts app didn't give a number."
                else -> "${contact.number} isn't a mobile number in Rwanda."
            }
            return
        }
        if (form.picked?.let { it.kind == PayeeKind.NUMBER && it.digits == null } == true) {
            // The number that was missing for the one already picked.
            setDigits(number)
            return
        }
        val kind = if (form.kind == PayeeKind.LINE) PayeeKind.LINE else PayeeKind.NUMBER
        val known = data.value?.known(kind)?.firstOrNull { it.digits == number }
        pick((known ?: KnownPayee(kind, number)).copy(given = contact?.name ?: known?.given))
    }

    /** They open by themselves only once: not again when you come back from them, or turn the phone. */
    fun contactsOpened() {
        savedState[CONTACTS_OPENED] = true
    }

    fun noContactsApp() {
        contactProblem = "This phone has no contacts app to pick from."
    }

    /** Keeps the number of your own account and picks it. */
    fun saveAccount() {
        val digits = BankAccounts.clean(form.digits) ?: return
        val name = form.label.trim().ifEmpty { PayForm.MY_BANK }
        viewModelScope.launch {
            payments.saveYours(PayeeKind.BANK, digits, name)
            pick(KnownPayee(PayeeKind.BANK, digits, given = name))
        }
    }

    /** Forgets [payee]'s number, or your account. What you paid stays in your lists. */
    fun forget(payee: KnownPayee) {
        val id = payee.savedId ?: return
        viewModelScope.launch {
            payments.forget(id)
            clearPayee()
        }
    }

    /** Looks which SIM cards are in the phone: they can be switched off or swapped while this page is open. */
    fun lookAtSims() {
        viewModelScope.launch { momoSim() }
    }

    private suspend fun momoSim(): MomoSim {
        val cards = withContext(Dispatchers.Default) { opener.cards }
        val messages = if (cards.size > 1) sms.momoSim(cards.map { it.id }) else null
        return MomoSim.among(cards, settings.current().momoSim, messages).also { sims.value = it }
    }

    /** You said which SIM card your MoMo is on. */
    fun chooseSim(card: SimCard) {
        viewModelScope.launch {
            settings.setMomoSim(card.id)
            momoSim()
        }
    }

    /** What to ask Android for before the next code, once the reason was given; empty when there is nothing to ask. */
    val missingPermissions: List<String> get() = opener.missingPermissions

    fun setPhoneExplained() {
        viewModelScope.launch { settings.setPhoneExplained() }
    }

    /** Pay was tapped. The first time there is something to paste, or Android has to be asked, that is explained first. */
    fun payOrExplain() = openOnce {
        val payment = newPayment() ?: return@openOnce
        settleTrials()
        val s = settings.current()
        val filledIn = s.codeWay(payment.route).filledIn
        val asksForCalls = missingPermissions.isNotEmpty() && !s.phoneExplained
        if (asksForCalls || (filledIn <= FilledIn.KIND && !s.menuExplained)) {
            ready = ReadyUi(StartedUi.of(payment, filledIn), asksForCalls, severalSims)
        } else {
            start(payment)
        }
    }

    /** Opens MTN's window, with everything read that there was to read. */
    fun pay() = openOnce {
        val payment = newPayment()
        // Allowed to look at the SIM cards by now, the app may have to ask which one it is. The form does.
        if (payment == null) ready = null else start(payment)
    }

    /** Back to the form from what there was to read. */
    fun notYet() {
        ready = null
    }

    /** The payment as filled in; null while something is missing, or when it was started a moment ago. */
    private suspend fun newPayment(): NewPayment? {
        val known = data.value?.takeIf { (savedState[STARTED] ?: NONE) == NONE } ?: return null
        // From the form itself, and the phone as it is now: the screen's state can be a letter or a SIM card behind.
        val typed = form
        val sim = momoSim()
        sim.card?.let { settings.dialOn(it.id) }
        return withContext(Dispatchers.Default) { build(typed, known, sim) }.payment
    }

    /** Saves [payment] as started and opens its code. */
    private suspend fun start(payment: NewPayment) {
        val id = payments.start(payment)
        settings.changeCodeWay(payment.route) { it.usedFor(id) }
        val filledIn = settings.current().codeWay(payment.route).filledIn
        if (filledIn <= FilledIn.KIND) settings.setMenuExplained()
        savedState[OTHER_SIM_TRIED] = false
        dial(StartedUi.of(payment, filledIn))
        savedState[STARTED] = id
    }

    /** Opens the same code again: MTN's window was closed too soon, or MoMo said the payment failed. */
    fun openAgain() = openOnce { started.value?.let { reopen(it) } }

    /** MTN refused the code: opens one with less filled in, and starts with that from now on. */
    fun openSurer() = openOnce {
        val payment = started.value ?: return@openOnce
        val surer = payment.surer ?: return@openOnce
        settings.changeCodeWay(payment.route) { it.refused(payment.route, payment.filledIn, surer) }
        reopen(payment.copy(filledIn = surer))
    }

    /** MTN refused the code, and that may be for want of MoMo on the SIM card: opens it on the other one, and stays with that. */
    fun openOnOtherSim() = openOnce {
        val payment = started.value ?: return@openOnce
        val other = simUsed.value?.other ?: return@openOnce
        settings.setMomoSim(other.id)
        settings.dialOn(other.id)
        momoSim()
        savedState[OTHER_SIM_TRIED] = true
        reopen(payment.copy(filledIn = settings.current().codeWay(payment.route).filledIn))
    }

    private suspend fun reopen(payment: StartedUi) {
        payments.startAgain(payment.id)
        dial(payment)
    }

    private fun dial(payment: StartedUi) {
        // Each time: something else may have been copied since.
        if (payment.filledIn <= FilledIn.KIND && payment.digits.isNotEmpty()) opener.copy(payment.digits, hidden = payment.kind == PayeeKind.BANK)
        opened = opener.open(payment.code, sims.value?.card)
        savedState[FILLED_IN] = payment.filledIn.name
    }

    /** Whether there should be one thing less to type in MTN's window from the next payment on, if MTN takes that. */
    fun typeLess(yes: Boolean) {
        val payment = started.value?.takeIf { it.paid?.less?.chosen == false } ?: return
        viewModelScope.launch { settings.changeCodeWay(payment.route) { if (yes) it.trying() else it.enough() } }
    }

    /**
     * What was tried out stays if MoMo said that its payment went through. If not, for whatever reason, the next one
     * goes the way that worked before. The payment on screen is left alone: it may still go through.
     */
    private suspend fun settleTrials() {
        for ((route, way) in settings.current().codeWays) {
            val trial = way.trial?.takeIf { it != CodeWay.NOT_USED && it != savedState[STARTED] } ?: continue
            val wentThrough = payments.wentThrough(trial)
            settings.changeCodeWay(route) { if (it == way) it.tried(wentThrough) else it }
        }
    }

    private fun openOnce(open: suspend () -> Unit) {
        if (opening) return
        opening = true
        viewModelScope.launch {
            try {
                open()
            } finally {
                opening = false
            }
        }
    }

    /** You didn't pay: back to the form, as you left it. */
    fun notPaid() {
        val payment = started.value ?: return
        viewModelScope.launch {
            payments.drop(payment.id)
            ready = null
            savedState[STARTED] = NONE
            settleTrials()
        }
    }

    /** One at a time: what sorts the payment keeps notes as it goes. */
    private fun build(form: PayForm, data: PayData, sim: MomoSim): PayUiState =
        synchronized(data) { PayUi.build(form, data, PayUi.inKigali(System.currentTimeMillis()), sim) }

    companion object {
        /** What this page is opened with, in the place of a way to pay, for the one field that takes anyone. */
        const val ANYONE = "ANYONE"

        private const val STARTED = "started"
        private const val FILLED_IN = "filledIn"
        private const val OTHER_SIM_TRIED = "otherSimTried"
        private const val CONTACTS_OPENED = "contactsOpened"
        private const val NONE = 0L
        private const val MAX_QUERY = 40
    }
}
