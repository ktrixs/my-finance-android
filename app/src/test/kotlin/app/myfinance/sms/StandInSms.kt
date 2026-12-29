package app.myfinance.sms

import android.Manifest
import app.myfinance.ingest.IngestSummary

/** Stands in for the build that reads SMS, or for the one that doesn't, on pages that only ask which of the two it is. */
class StandInSms(override val available: Boolean) : SmsFeature {
    override val permissions = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    override val allowed: Boolean get() = error("not asked here")

    override suspend fun importInbox(): IngestSummary = error("not read here")

    override suspend fun readLatest(): Boolean = error("not read here")

    override suspend fun catchUp() = error("not read here")

    override suspend fun momoSim(cards: List<Int>): Int? = error("not read here")
}
