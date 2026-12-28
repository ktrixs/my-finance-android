package app.myfinance.example

import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.BinanceRepository
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRepository
import app.myfinance.data.db.WalletEntity
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.parser.Wallet
import java.time.Duration
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * What the pages go by: your own ledger or, while nothing is in it, an example of one. Only pages do. The widget, whatever
 * works in the background, paying and backups go by your own, so nothing made up gets into any of them.
 */
@Singleton
class FirstDay @Inject constructor(
    analytics: AnalyticsRepository,
    accounts: LedgerRepository,
    binance: BinanceRepository,
    settings: SettingsRepository,
) {
    /**
     * The account an example would be on: MoMo's, for whoever keeps track of it. None once something is known of Binance,
     * whose balance can be there without a payment, or when you took the example away.
     */
    private val account: Flow<WalletEntity?> = combine(
        accounts.wallets,
        binance.state.filterNotNull().map { it.entries.isEmpty() && it.allChecks.isEmpty() },
        settings.settings.map { it.exampleGone },
    ) { wallets, nothingOnBinance, gone ->
        wallets.firstOrNull { it.type == Wallet.MOMO && it.enabled }?.takeIf { nothingOnBinance && !gone }
    }.distinctUntilChanged()

    /** The first payment of your own takes the place of the example. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val ledger: Flow<Ledger> = analytics.ledger.filterNotNull().flatMapLatest { own ->
        if (own.rows.isNotEmpty()) flowOf(own) else account.map { momo -> if (momo == null) own else example(momo) }
    }

    private class Made(val on: WalletEntity, val at: ZonedDateTime, val ledger: Ledger)

    private var made: Made? = null

    /** Every page asks for it by itself, and all of them have to show the same payments. */
    @Synchronized
    private fun example(momo: WalletEntity): Ledger {
        val now = ZonedDateTime.now()
        made?.takeIf { it.on == momo && it.at.toLocalDate() == now.toLocalDate() && Duration.between(it.at, now) < SAME }?.let { return it.ledger }
        return ExampleMonths.ledger(momo, now).also { made = Made(momo, now, it) }
    }

    private companion object {
        /** For how long it is the same one, before what the day brought since is added. */
        val SAME: Duration = Duration.ofMinutes(30)
    }
}
