package app.myfinance.pay

/** Rwanda's mobile money networks. */
enum class Network { MTN, AIRTEL }

/** Rwandan mobile numbers, however a contact or a message writes them. */
object PhoneNumbers {
    const val LENGTH = 10

    /**
     * [text] as it is dialled in Rwanda, "0780000001", from "+250 780 000 001", "250780000001" and the like.
     * Null for anything that isn't one whole Rwandan mobile number: a number from abroad, half a number, or one
     * MoMo has masked ("2507XXXXXXXX").
     */
    fun local(text: String?): String? {
        // A number copied from a contact can carry invisible marks that say which way it is written.
        val shown = text?.filter { it.category != CharCategory.FORMAT } ?: return null
        if (shown.any { it !in DIGITS && it !in BETWEEN && !it.isWhitespace() }) return null
        var digits = shown.filter { it in DIGITS }
        if (digits.startsWith("00$COUNTRY")) digits = digits.drop(2)
        // Some people write the country code and keep the zero: "+250 0780 000 001".
        if (digits.startsWith(COUNTRY) && digits.length > LENGTH) digits = digits.drop(COUNTRY.length)
        if (!digits.startsWith("0")) digits = "0$digits"
        return digits.takeIf { it.length == LENGTH && it.startsWith("07") }
    }

    /**
     * Whose number a [local] one is, by how it starts; null for a start neither network uses. A number that moved
     * to the other network keeps its start, so this is only where to begin.
     */
    fun network(local: String): Network? = when (local.take(START)) {
        "078", "079" -> Network.MTN
        "072", "073" -> Network.AIRTEL
        else -> null
    }

    /**
     * How the number in [text] starts, "078", as soon as enough of it is typed to tell; null before that, and for
     * anything that doesn't start like a mobile number or isn't one at all.
     */
    fun start(text: String): String? {
        if (text.any { it.isLetter() }) return null
        var digits = text.filter { it in DIGITS }.removePrefix("00")
        if (digits.startsWith(COUNTRY)) digits = digits.drop(COUNTRY.length)
        if (!digits.startsWith("0")) digits = "0$digits"
        return digits.take(START).takeIf { it.length == START && it.startsWith("07") }
    }

    /**
     * Whether [text] begins the way a mobile number is written: "07", "+", "250 7". What is typed so far is most likely
     * one in the making then, though a few shops have a code that begins with 07 too.
     */
    fun begins(text: String): Boolean {
        val digits = text.filter { it in DIGITS }.removePrefix("00")
        return text.trimStart().startsWith("+") || digits.startsWith("07") || digits.startsWith("${COUNTRY}7") || digits.startsWith("${COUNTRY}07")
    }

    /** A [local] number the way MoMo's messages write it: "250780000001". */
    fun abroad(local: String): String = COUNTRY + local.removePrefix("0")

    /** "0780 000 001", as much of it as there is. */
    fun spaced(local: String): String =
        listOf(local.take(4), local.drop(4).take(3), local.drop(7)).filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * Whether a number as MoMo shows it can be [local]. MoMo often masks all but the end ("*********996"), or
     * everything but the start ("2507XXXXXXXX"), which says nothing: null then.
     */
    fun matches(shown: String?, local: String): Boolean? = visibleEnd(shown)?.let(local::endsWith)

    /** The digits MoMo leaves at the end of a masked number: "*********996" gives "996". Null when they are too few to tell. */
    fun visibleEnd(shown: String?): String? =
        shown?.trimEnd()?.takeLastWhile { it in DIGITS }?.takeLast(LENGTH - 1)?.takeIf { it.length >= TELLING }

    private const val COUNTRY = "250"

    /** The digits that tell the networks apart, as in "078". */
    private const val START = 3

    /** Fewer digits than this at the end of a masked number fit too many numbers to mean anything. */
    private const val TELLING = 2
    private val DIGITS = '0'..'9'
    private const val BETWEEN = "+-().\u2010\u2011\u2013"
}
