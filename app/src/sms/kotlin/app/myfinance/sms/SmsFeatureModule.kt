package app.myfinance.sms

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class SmsFeatureModule {
    @Binds
    abstract fun smsFeature(impl: SmsInbox): SmsFeature
}
