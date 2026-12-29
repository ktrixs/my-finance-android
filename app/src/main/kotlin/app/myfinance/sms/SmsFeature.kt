package app.myfinance.sms

import app.myfinance.ingest.IngestSummary

/**
 * Reading SMS from MoMo and MoKash directly. Only the "sms" build has it: Google Play allows the SMS permission only
 * after a declaration, so the first release reads MoMo from notifications instead.
 */
interface SmsFeature {
    /** False in the build without the SMS permission. */
    val available: Boolean

    /** The runtime permissions to ask for before [importInbox] and live SMS reading work. */
    val permissions: List<String>

    /** Whether you have let the app read SMS. */
    val allowed: Boolean

    /**
     * Reads every SMS from MoMo and MoKash already in the inbox, oldest first, and saves the new ones. That goes on when
     * whoever asked for it has gone. If the app is closed before the end, [catchUp] does the rest.
     */
    suspend fun importInbox(): IngestSummary

    /**
     * Reads those of the last few days once more, and saves what is missing. They come in by themselves, but a phone that has
     * stopped the app to save its battery doesn't hand them over. False when the inbox can't be read.
     */
    suspend fun readLatest(): Boolean

    /**
     * Reads what no reading of the whole inbox got to: the rest of one that was cut short, or all of it once more after an
     * update that reads SMS earlier versions left out. Does nothing when there is no such thing, or it isn't allowed to.
     */
    suspend fun catchUp()

    /** Which of the SIM [cards] MoMo's messages come in on, by Android's numbers for them; null when that can't be seen. */
    suspend fun momoSim(cards: List<Int>): Int?
}
