package app.myfinance.pay

/** A SIM card in the phone. */
data class SimCard(
    /** Android's own number for it, which it also keeps with every message that came in on it. */
    val id: Int,
    /** Where it sits: 1 or 2. */
    val slot: Int,
    /** What the phone's settings call it: whose it is, or a name you gave it. */
    val name: String,
    /** Whether it is MTN Rwanda's; null when the card doesn't say. */
    val mtn: Boolean?,
)

/**
 * Which SIM card your MoMo is on, in a phone with more than one.
 *
 * MTN's codes open on any of its lines. On a line without MoMo it refuses every payment at once, whoever gets it and
 * whatever the code, in the same words as for any other reason. So the app never just takes the first card.
 */
data class MomoSim(
    /** The cards it can be. With one there is nothing to choose. */
    val cards: List<SimCard> = emptyList(),
    /** The one to dial on; null leaves it to Android. */
    val card: SimCard? = null,
    /** The one that MoMo's messages come in on, when the app can see that. */
    val messagesOn: SimCard? = null,
) {
    /** It can be on either card, and only you know which. */
    val unknown: Boolean get() = cards.size > 1 && card == null

    /** MoMo's own messages say that it is on [card]. */
    val sure: Boolean get() = card != null && card == messagesOn

    /** The card it is on if it isn't on [card]. */
    val other: SimCard? get() = if (card == null) null else cards.firstOrNull { it != card }

    companion object {
        /**
         * Among all [cards] in the phone: the one you have [chosen]; or the one MoMo's messages come in on, by its
         * [messages] number; or the only one that is MTN's.
         */
        fun among(cards: List<SimCard>, chosen: Int?, messages: Int?): MomoSim {
            val possible = cards.filter { it.mtn != false }
            val messagesOn = possible.firstOrNull { it.id == messages }
            return MomoSim(possible, possible.firstOrNull { it.id == chosen } ?: messagesOn ?: possible.singleOrNull(), messagesOn)
        }

        /** The card most of MoMo's last messages came in on. [cards] has the number Android kept with each, the newest first. */
        fun ofMessages(cards: List<Int>): Int? = cards.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }
}
