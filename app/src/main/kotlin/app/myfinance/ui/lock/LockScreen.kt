package app.myfinance.ui.lock

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.lock.AppLock
import app.myfinance.lock.PinHasher
import app.myfinance.ui.components.PinDots
import app.myfinance.ui.components.PinPad
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.system.findFragmentActivity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class LockUiState(
    val pin: String = "",
    val checking: Boolean = false,
    val error: String? = null,
    /** How many wrong PINs there were since the last right one. */
    val wrong: Int = 0,
    val biometricEnabled: Boolean = false,
    /** After five wrong PINs, typing is paused for 30 seconds. */
    val pausedSeconds: Int = 0,
)

@HiltViewModel
class LockViewModel internal constructor(
    private val settings: SettingsRepository,
    private val appLock: AppLock,
    private val verify: (pin: String, stored: String) -> Boolean,
) : ViewModel() {
    @Inject constructor(settings: SettingsRepository, appLock: AppLock) : this(settings, appLock, PinHasher::verify)

    private val _state = MutableStateFlow(LockUiState())
    val state: StateFlow<LockUiState> = _state.asStateFlow()

    /** Whether what is typed now is the PIN. Only for as long as it is typed: you can change your PIN. */
    private var right: Deferred<Boolean>? = null

    init {
        // Follows the Settings switch, since this screen comes back each time the app locks.
        viewModelScope.launch {
            settings.settings.collect { s -> _state.update { it.copy(biometricEnabled = s.biometricEnabled) } }
        }
    }

    /**
     * Checking a PIN is slow on purpose, for whoever would try them all on a copy of the app's data. It begins with each
     * digit that can be the last, so that it is over by the time you tap Unlock. Nothing is told before that.
     */
    fun onDigit(digit: Char) {
        val now = _state.value
        if (now.pin.length < 8 && now.pausedSeconds == 0) type(now.pin + digit)
    }

    fun onDelete() = type(_state.value.pin.dropLast(1))

    private fun type(pin: String) {
        // What was typed when you tapped Unlock is what counts.
        if (_state.value.checking) return
        _state.update { it.copy(pin = pin, error = null) }
        right?.cancel()
        right = if (pin.length >= 4) check(pin) else null
    }

    private fun check(pin: String): Deferred<Boolean> = viewModelScope.async {
        val stored = settings.current().pinHash
        stored != null && withContext(Dispatchers.Default) { verify(pin, stored) }
    }

    fun submit() {
        val pin = _state.value.pin
        if (pin.length < 4 || _state.value.checking) return
        _state.update { it.copy(checking = true) }
        viewModelScope.launch {
            if ((right ?: check(pin)).await()) {
                unlock()
            } else {
                right = null
                val wrong = _state.updateAndGet { it.copy(pin = "", checking = false, error = "Wrong PIN", wrong = it.wrong + 1) }.wrong
                if (wrong % 5 == 0) pause()
            }
        }
    }

    fun onBiometricSuccess() = unlock()

    private fun unlock() {
        right = null
        _state.update { LockUiState(biometricEnabled = it.biometricEnabled) }
        appLock.unlock()
    }

    private suspend fun pause() {
        val until = SystemClock.elapsedRealtime() + 30_000
        while (true) {
            val left = ((until - SystemClock.elapsedRealtime()) / 1000).toInt()
            if (left <= 0) break
            _state.update { it.copy(pausedSeconds = left, error = "Too many tries. Wait $left s.") }
            delay(1000)
        }
        _state.update { it.copy(pausedSeconds = 0, error = null) }
    }
}

@Composable
fun LockScreen(viewModel: LockViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val canUseBiometric = state.biometricEnabled && SystemSettings.biometricAvailable(context)
    val askBiometric: () -> Unit = {
        val activity = context.findFragmentActivity()
        if (activity != null) {
            showBiometricPrompt(activity, "Unlock My Finance", "Use your fingerprint", viewModel::onBiometricSuccess)
        }
    }
    LaunchedEffect(canUseBiometric) { if (canUseBiometric) askBiometric() }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text("Enter your PIN", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(20.dp))
        PinDots(state.pin.length, wrong = state.wrong)
        Spacer(Modifier.height(12.dp))
        Text(
            state.error ?: " ",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        PinPad(
            onDigit = viewModel::onDigit,
            onDelete = viewModel::onDelete,
            onSubmit = viewModel::submit,
            submitEnabled = state.pin.length >= 4 && !state.checking,
            enabled = state.pausedSeconds == 0,
        )
        if (canUseBiometric) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = { askBiometric() }) { Text("Use fingerprint") }
        }
    }
}
