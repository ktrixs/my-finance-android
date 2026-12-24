package app.myfinance.sms

import app.myfinance.ingest.IngestSummary

/**
 * Reading MoMo SMS directly. Only the "sms" build has it: Google Play allows the SMS permission only
 * after a declaration, so the first release reads MoMo from notifications instead.
 */
interface SmsFeature {
    /** False in the build without the SMS permission. */
    val available: Boolean

    /** The runtime permissions to ask for before [importInbox] and live SMS reading work. */
    val permissions: List<String>

    /** Reads every MoMo SMS already in the inbox, oldest first, and saves the new ones. */
    suspend fun importInbox(): IngestSummary

    /** Which of the SIM [cards] MoMo's messages come in on, by Android's numbers for them; null when that can't be seen. */
    suspend fun momoSim(cards: List<Int>): Int?
}
