package app.myfinance.pay

import app.myfinance.insights.Categories
import app.myfinance.insights.Categorized
import app.myfinance.insights.MatchKeys
import app.myfinance.insights.Names
import app.myfinance.insights.Txn
import app.myfinance.parser.Direction
import app.myfinance.parser.Template
import java.time.LocalDateTime

enum class PayeeKind {
    /** A person's mobile number. */
    NUMBER,

    /** A shop's MoMoPay code. */
    SHOP,

    /** Your own account at a bank. */
    BANK,
}

/** Someone you paid from the app, as it remembers them. */
data class SavedPayee(
    val id: Long,
    val kind: PayeeKind,
    /** The phone number, shop's code or account number. */
    val digits: String,
    /** What you call them: the name in your contacts, say. */
    val name: String? = null,
    /** Their name as MoMo writes it, learned from the message about a payment. */
    val momoName: String? = null,
    /** Set when you said which network a number is on, instead of leaving it to how the number starts. */
    val network: Network? = null,
    val lastUsedAt: LocalDateTime? = null,
)

/** Someone to pay, from what the app remembers, your MoMo messages, or both. */
data class KnownPayee(
    val kind: PayeeKind,
    /** Null when MoMo's messages hide the number, or leave out the shop's code, and you haven't given it yet. */
    val digits: String?,
    /** The name you gave them. */
    val given: String? = null,
    /** Their name as MoMo writes it. */
    val momoName: String? = null,
    /** The network their number is on, when you said so or a payment showed it; otherwise its start tells. */
    val network: Network? = null,
    val savedId: Long? = null,
    /** How many times you paid them. */
    val times: Int = 0,
    val lastAt: LocalDateTime? = null,
    /** What you paid them last, newest first, each amount once. */
    val lastAmounts: List<Long> = emptyList(),
    /** Where [digits] is missing: how their number ends, which MoMo's messages still show. */
    val numberEnd: String? = null,
) {
    /** What to call them: your name for them, else MoMo's, else the number or code itself. */
    val name: String get() = given ?: momoName?.let(::display) ?: unnamed()

    /** MoMo's name for them, where it adds to yours: what MTN's window should show before you type your PIN. */
    val nameAtMtn: String? get() = momoName?.let(::display)?.takeIf { given != null && !it.equals(given, ignoreCase = true) }

    /** Tells payees apart in a list. */
    val key: String get() = "$kind:" + (digits ?: momoName)

    private fun display(momoName: String): String = Names.display(if (kind == PayeeKind.SHOP) ShopNames.withoutCode(momoName) else momoName)

    private fun unnamed(): String = when {
        digits == null -> "Someone"
        kind == PayeeKind.NUMBER -> PhoneNumbers.spaced(digits)
        kind == PayeeKind.SHOP -> "Shop $digits"
        else -> "Account ${BankAccounts.masked(digits)}"
    }
}

/** The name and the MoMoPay code in a shop's name as MoMo writes it, "KAMALIZA TRADING 05234". */
object ShopNames {
    /** Fewer digits than four are taken as part of the name ("STUDIO 54"). */
    private val WITH_CODE = Regex("""^(.*\p{L}.*?)\s+(\d{4,8})$""")

    fun codeIn(momoName: String): String? = WITH_CODE.find(momoName.trim())?.groupValues?.get(2)

    fun withoutCode(momoName: String): String = WITH_CODE.find(momoName.trim())?.groupValues?.get(1) ?: momoName.trim()
}

/** The people and shops to offer when paying: those you paid before, the regular ones first. */
object KnownPayees {
    /** Paying someone this often makes them a regular rather than, say, one moto ride. */
    private const val REGULAR = 2
    private const val AMOUNTS = 2

    /** People you sent money to by MoMo, or to an Airtel number by eKash. */
    fun people(all: List<Categorized>, saved: List<SavedPayee>): List<KnownPayee> = build(
        PayeeKind.NUMBER,
        all.filter { networkOf(it.txn) != null },
        saved,
        digitsIn = { PhoneNumbers.local(it.counterpartyPhone) },
    )

    /**
     * Shops you paid with MoMoPay. The digits after a shop's name are taken for its code until a payment from the
     * app shows otherwise: a code that worked, for a shop whose name ends in other digits.
     */
    fun shops(all: List<Categorized>, saved: List<SavedPayee>): List<KnownPayee> {
        val codesInNames = saved.none { shop -> shop.kind == PayeeKind.SHOP && shop.momoName?.let(ShopNames::codeIn)?.let { it != shop.digits } == true }
        return build(
            PayeeKind.SHOP,
            all.filter { it.txn.template == Template.MOMO_MERCHANT_PAYMENT && it.txn.direction == Direction.DEBIT },
            saved,
            digitsIn = { t -> t.counterparty?.let(ShopNames::codeIn)?.takeIf { codesInNames } },
        )
    }

    /** Your own accounts at banks, as you typed them, the one you used last first. */
    fun accounts(saved: List<SavedPayee>): List<KnownPayee> =
        saved.filter { it.kind == PayeeKind.BANK }.map { payee(PayeeKind.BANK, Group(it.digits, it)) { null } }.sortedByDescending { it.lastAt }

    /**
     * Who of [known] got [t], to pay them again. By the number or code the message shows, and otherwise by the name
     * when only one of them has it.
     */
    fun whoGot(t: Txn, known: List<KnownPayee>): KnownPayee? {
        val kind = PaymentMatch.routesOf(t).firstOrNull()?.to ?: return null
        val alike = known.filter { it.kind == kind }
        val digits = if (kind == PayeeKind.NUMBER) PhoneNumbers.local(t.counterpartyPhone) else t.counterparty?.let(ShopNames::codeIn)
        alike.firstOrNull { digits != null && it.digits == digits }?.let { return it }
        val name = t.counterparty?.let(MatchKeys::normalize)?.takeIf { it.isNotEmpty() } ?: return null
        return alike.filter { it.momoName?.let(MatchKeys::normalize) == name }.singleOrNull()
    }

    /** The network a payment to a person went to; null for a payment to anything but a person's number. */
    private fun networkOf(t: Txn): Network? = PaymentMatch.routesOf(t).singleOrNull()?.network

    private class Group(val digits: String?, val saved: SavedPayee? = null) {
        val payments = ArrayList<Txn>()
    }

    /**
     * Groups [past] payments by payee. A number or a code says who it is. A message without one joins a known payee
     * only when exactly one of them has the very same name in MoMo's messages: "Silas S." could be more than one
     * Silas, so he stays apart until you give his number, rather than getting someone else's.
     */
    private fun build(
        kind: PayeeKind,
        past: List<Categorized>,
        saved: List<SavedPayee>,
        digitsIn: (Txn) -> String?,
    ): List<KnownPayee> {
        val payments = past.filter { it.category != Categories.TRANSFERS && !it.txn.counterparty.isNullOrBlank() }.map { it.txn }
        val byDigits = LinkedHashMap<String, Group>()
        val byName = HashMap<String, MutableSet<Group>>()
        for (payee in saved) {
            if (payee.kind != kind) continue
            val group = Group(payee.digits, payee).also { byDigits[payee.digits] = it }
            payee.momoName?.let { byName.getOrPut(MatchKeys.normalize(it)) { LinkedHashSet() } += group }
        }
        val (numbered, others) = payments.partition { digitsIn(it) != null }
        for (t in numbered) {
            val digits = digitsIn(t)!!
            val group = byDigits.getOrPut(digits) { Group(digits) }
            group.payments += t
            byName.getOrPut(MatchKeys.normalize(t.counterparty!!)) { LinkedHashSet() } += group
        }
        val unnumbered = LinkedHashMap<String, Group>()
        for (t in others) {
            val name = MatchKeys.normalize(t.counterparty!!)
            val known = byName[name]?.singleOrNull()?.takeIf { PhoneNumbers.matches(t.counterpartyPhone, it.digits!!) != false }
            (known ?: unnumbered.getOrPut(name) { Group(null) }).payments += t
        }
        return (byDigits.values + unnumbered.values).map { payee(kind, it, digitsIn) }.sortedWith(
            // Of the regular ones, those with nothing left to type first.
            compareByDescending<KnownPayee> { it.savedId != null || it.times >= REGULAR }.thenByDescending { it.digits != null }.thenByDescending { it.lastAt },
        )
    }

    private fun payee(kind: PayeeKind, group: Group, digitsIn: (Txn) -> String?): KnownPayee {
        val payments = group.payments.sortedByDescending { it.at }
        // A payment that joined by the name alone may have gone to another number of theirs, on the other network.
        val aboutTheNumber = payments.firstOrNull { group.digits == null || digitsIn(it) == group.digits }
        return KnownPayee(
            kind = kind,
            digits = group.digits,
            given = group.saved?.name,
            momoName = payments.firstOrNull()?.counterparty ?: group.saved?.momoName,
            network = group.saved?.network ?: aboutTheNumber?.let(::networkOf),
            savedId = group.saved?.id,
            times = payments.size,
            lastAt = listOfNotNull(payments.firstOrNull()?.at, group.saved?.lastUsedAt).maxOrNull(),
            lastAmounts = payments.map { it.amountMinor }.distinct().take(AMOUNTS),
            numberEnd = if (group.digits != null) null else payments.firstNotNullOfOrNull { PhoneNumbers.visibleEnd(it.counterpartyPhone) },
        )
    }
}
