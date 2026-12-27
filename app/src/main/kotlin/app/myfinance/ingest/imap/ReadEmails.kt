package app.myfinance.ingest.imap

/**
 * The emails of the last days that were read, by their numbers in the mailbox. Checks look back over a few days, for
 * emails that came late, and don't download these again. The numbers hold as long as the mailbox's [validity] is the same.
 */
data class ReadEmails(val validity: Long, val uids: Set<Long>) {
    /** The ones in a mailbox of this validity. */
    fun within(validity: Long): Set<Long> = if (validity == this.validity) uids else emptySet()

    /** As the settings keep it: "1:501,502". */
    fun asText(): String = "$validity:" + uids.joinToString(",")

    companion object {
        val NONE = ReadEmails(0, emptySet())

        /** More than arrive in the days that are looked back over; what is older doesn't come up again. */
        private const val KEPT = 300

        /** After a check that [found] these, the oldest first. Those [toReadAgain] had nothing in them, as when a connection breaks. */
        fun after(validity: Long, found: List<Long>, toReadAgain: Set<Long> = emptySet()) =
            ReadEmails(validity, found.takeLast(KEPT).filterTo(LinkedHashSet()) { it !in toReadAgain })

        fun of(text: String?): ReadEmails {
            val validity = text?.substringBefore(':')?.toLongOrNull() ?: return NONE
            return ReadEmails(validity, text.substringAfter(':').split(',').mapNotNullTo(LinkedHashSet()) { it.toLongOrNull() })
        }
    }
}
