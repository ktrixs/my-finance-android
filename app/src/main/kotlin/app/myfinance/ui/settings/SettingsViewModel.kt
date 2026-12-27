package app.myfinance.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.LedgerRepository
import app.myfinance.data.db.ReviewItemDao
import app.myfinance.data.db.TransactionDao
import app.myfinance.data.db.WalletEntity
import app.myfinance.data.settings.AppSettings
import app.myfinance.data.settings.Appearance
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.binance.BinanceConnection
import app.myfinance.ingest.imap.GmailConnection
import app.myfinance.ingest.imap.GmailState
import app.myfinance.lock.AppLock
import app.myfinance.lock.PinHasher
import app.myfinance.parser.Wallet
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.components.GmailStatus
import app.myfinance.ui.components.SmsImportStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** What is being typed on the Settings screen, before it is saved. */
data class SettingsForm(
    val name: String? = null,
    val gmailEmail: String? = null,
    val gmail: GmailStatus = GmailStatus.Idle,
    val smsImport: SmsImportStatus = SmsImportStatus.Idle,
    val pinMessage: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val ledger: LedgerRepository,
    private val gmail: GmailConnection,
    private val binance: BinanceConnection,
    private val appLock: AppLock,
    reviewItems: ReviewItemDao,
    transactions: TransactionDao,
    analytics: AnalyticsRepository,
    val sms: SmsFeature,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val wallets: StateFlow<List<WalletEntity>> =
        ledger.wallets.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** What the app is doing about new I&M alerts right now. */
    val gmailState: StateFlow<GmailState> = gmail.state

    /** I&M alerts still saved without their details, waiting for Gmail to be read again. */
    val alertsMissingDetails: StateFlow<Int> =
        transactions.observeAlertsMissingDetails().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val reviewCount: StateFlow<Int> = reviewItems.observeCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val ruleCount: StateFlow<Int> = analytics.rules.map { it.size }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _form = MutableStateFlow(SettingsForm())
    val form: StateFlow<SettingsForm> = _form.asStateFlow()

    fun setName(value: String) = _form.update { it.copy(name = value) }

    fun saveName() {
        val name = _form.value.name ?: return
        viewModelScope.launch {
            settingsRepository.setOwnerName(name)
            _form.update { it.copy(name = null) }
        }
    }

    fun setFareGuess(on: Boolean) {
        viewModelScope.launch { settingsRepository.setFareGuess(on) }
    }

    fun setFareRange(minMinor: Long, maxMinor: Long) {
        viewModelScope.launch { settingsRepository.setFareRange(minMinor, maxMinor) }
    }

    fun setWalletShown(type: Wallet, shown: Boolean) {
        viewModelScope.launch { ledger.setWalletShown(type, shown) }
    }

    fun setGmailEmail(value: String) = _form.update { it.copy(gmailEmail = value, gmail = GmailStatus.Idle) }

    fun connectGmail(currentEmail: String?, password: String) {
        val email = _form.value.gmailEmail ?: currentEmail.orEmpty()
        _form.update { it.copy(gmail = GmailStatus.Checking) }
        viewModelScope.launch {
            val error = gmail.connect(email, password)
            _form.update {
                if (error == null) {
                    it.copy(gmail = GmailStatus.Connected(email.trim()), gmailEmail = null)
                } else {
                    it.copy(gmail = GmailStatus.Failed(error))
                }
            }
        }
    }

    fun disconnectGmail() {
        viewModelScope.launch {
            gmail.disconnect()
            _form.update { it.copy(gmail = GmailStatus.Idle, gmailEmail = null) }
        }
    }

    fun syncGmailNow() = gmail.lookNow()

    fun syncBinanceNow() = binance.syncNow()

    fun disconnectBinance() {
        viewModelScope.launch { binance.disconnect() }
    }

    /** Reads every alert again, as far back as the app reads: fills in any saved without their details. */
    fun rereadGmail() {
        viewModelScope.launch { gmail.readAllAgain() }
    }

    fun importSms() {
        _form.update { it.copy(smsImport = SmsImportStatus.Running) }
        viewModelScope.launch {
            val status = runCatching { sms.importInbox() }.fold(
                onSuccess = { SmsImportStatus.Done(it) },
                onFailure = { SmsImportStatus.Failed(it.message ?: "Could not read the SMS inbox.") },
            )
            _form.update { it.copy(smsImport = status) }
        }
    }

    fun setBudgetAlerts(on: Boolean) {
        viewModelScope.launch { settingsRepository.setBudgetAlerts(on) }
    }

    fun setBillReminders(on: Boolean) {
        viewModelScope.launch { settingsRepository.setBillReminders(on) }
    }

    fun setMonthReview(on: Boolean) {
        viewModelScope.launch { settingsRepository.setMonthReview(on) }
    }

    fun setHideAmounts(on: Boolean) {
        viewModelScope.launch { settingsRepository.setHideAmounts(on) }
    }

    fun setAppearance(appearance: Appearance) {
        viewModelScope.launch { settingsRepository.setAppearance(appearance) }
    }

    fun setBiometric(on: Boolean) {
        viewModelScope.launch { settingsRepository.setBiometricEnabled(on) }
    }

    /** Changes the PIN after checking the current one. */
    fun changePin(current: String, new: String, confirm: String, onDone: () -> Unit) {
        viewModelScope.launch {
            val stored = settingsRepository.current().pinHash
            val message = when {
                stored == null || !withContext(Dispatchers.Default) { PinHasher.verify(current, stored) } -> "The current PIN is wrong."
                !PinHasher.isValid(new) -> "Use 4 to 8 digits."
                new != confirm -> "The two new PINs are different."
                else -> null
            }
            if (message != null) {
                _form.update { it.copy(pinMessage = message) }
                return@launch
            }
            settingsRepository.setPinHash(withContext(Dispatchers.Default) { PinHasher.hash(new) })
            _form.update { it.copy(pinMessage = null) }
            onDone()
        }
    }

    fun clearPinMessage() = _form.update { it.copy(pinMessage = null) }

    fun lockNow() = appLock.lock()
}
