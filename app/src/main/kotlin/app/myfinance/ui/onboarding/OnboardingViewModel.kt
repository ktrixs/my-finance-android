package app.myfinance.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.myfinance.data.LedgerRepository
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ingest.imap.GmailConnection
import app.myfinance.lock.AppLock
import app.myfinance.lock.PinHasher
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.components.GmailStatus
import app.myfinance.ui.components.SmsImportStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Step { WELCOME, NAME, WALLETS, MOMO, GMAIL, PIN }

data class OnboardingUiState(
    val step: Step = Step.WELCOME,
    val name: String = "",
    /** Nearly everyone here has MoMo. The other two are for whoever has them to turn on. */
    val momo: Boolean = true,
    val imBank: Boolean = false,
    val binance: Boolean = false,
    val gmailEmail: String = "",
    val gmail: GmailStatus = GmailStatus.Idle,
    val smsImport: SmsImportStatus = SmsImportStatus.Idle,
    val biometric: Boolean = false,
    val pinError: String? = null,
    val finishing: Boolean = false,
) {
    /** The steps that apply: no MoMo step without MoMo, no Gmail step without I&M. */
    val steps: List<Step>
        get() = Step.entries.filter { (it != Step.MOMO || momo) && (it != Step.GMAIL || imBank) }
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val ledger: LedgerRepository,
    private val gmail: GmailConnection,
    private val appLock: AppLock,
    val sms: SmsFeature,
) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    fun next() = move(+1)

    fun back() = move(-1)

    private fun move(delta: Int) = _state.update { s ->
        val steps = s.steps
        val index = (steps.indexOf(s.step) + delta).coerceIn(0, steps.lastIndex)
        s.copy(step = steps[index])
    }

    fun setName(value: String) = _state.update { it.copy(name = value) }

    fun setMomo(on: Boolean) = _state.update { it.copy(momo = on) }

    fun setImBank(on: Boolean) = _state.update { it.copy(imBank = on) }

    fun setBinance(on: Boolean) = _state.update { it.copy(binance = on) }

    fun setGmailEmail(value: String) = _state.update { it.copy(gmailEmail = value, gmail = GmailStatus.Idle) }

    fun connectGmail(appPassword: String) {
        val s = _state.value
        _state.update { it.copy(gmail = GmailStatus.Checking) }
        viewModelScope.launch {
            val error = gmail.connect(s.gmailEmail, appPassword)
            _state.update {
                it.copy(gmail = if (error == null) GmailStatus.Connected(s.gmailEmail.trim()) else GmailStatus.Failed(error))
            }
        }
    }

    fun importSms() {
        _state.update { it.copy(smsImport = SmsImportStatus.Running) }
        viewModelScope.launch {
            val status = runCatching { sms.importInbox() }.fold(
                onSuccess = { SmsImportStatus.Done(it) },
                onFailure = { SmsImportStatus.Failed(it.message ?: "Could not read the SMS inbox.") },
            )
            _state.update { it.copy(smsImport = status) }
        }
    }

    fun clearPinError() = _state.update { it.copy(pinError = null) }

    fun setBiometric(on: Boolean) = _state.update { it.copy(biometric = on) }

    fun finish(pin: String, pinConfirm: String) {
        val s = _state.value
        when {
            !PinHasher.isValid(pin) -> return _state.update { it.copy(pinError = "Use 4 to 8 digits.") }
            pin != pinConfirm -> return _state.update { it.copy(pinError = "The two PINs are different.") }
        }
        _state.update { it.copy(finishing = true) }
        viewModelScope.launch {
            val hash = withContext(Dispatchers.Default) { PinHasher.hash(pin) }
            ledger.setUpWallets(momo = s.momo, imBank = s.imBank, binance = s.binance)
            settings.setOwnerName(s.name)
            settings.setPinHash(hash, pin.length)
            settings.setBiometricEnabled(s.biometric)
            appLock.unlock()
            settings.setOnboarded()
        }
    }
}
