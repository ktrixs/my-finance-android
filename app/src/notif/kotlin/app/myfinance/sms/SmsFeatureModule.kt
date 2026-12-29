package app.myfinance.sms

import app.myfinance.ingest.IngestSummary
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The notification-only build: no SMS permission, so no SMS reading. */
private object NoSms : SmsFeature {
    override val available = false
    override val permissions = emptyList<String>()
    override val allowed = false

    override suspend fun importInbox() = IngestSummary()

    override suspend fun readLatest() = false

    override suspend fun catchUp() = Unit

    override suspend fun momoSim(cards: List<Int>): Int? = null
}

@Module
@InstallIn(SingletonComponent::class)
object SmsFeatureModule {
    @Provides
    fun smsFeature(): SmsFeature = NoSms
}
