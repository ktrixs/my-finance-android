package app.myfinance.ui.lock

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.lock.AppLock
import app.myfinance.lock.PinHasher
import app.myfinance.ui.components.AppLogo
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.PinDots
import app.myfinance.ui.components.PinPad
import app.myfinance.ui.components.diamondsAround
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.comesAroundLogo
import app.myfinance.ui.motion.comesOutOfLogo
import app.myfinance.ui.motion.logoLands
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.system.findFragmentActivity
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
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
    LockContent(state, viewModel::onDigit, viewModel::onDelete, viewModel::submit, askBiometric.takeIf { canUseBiometric })
}

/** The page before the app, with its logo on top. On a phone on its side, the keys stand beside the dots. */
@Composable
fun LockContent(
    state: LockUiState,
    onDigit: (Char) -> Unit = {},
    onDelete: () -> Unit = {},
    onSubmit: () -> Unit = {},
    onFingerprint: (() -> Unit)? = null,
) {
    val start = LocalAppStart.current
    // The pattern on the page goes out from the logo, wherever that has its place.
    var logo by remember { mutableStateOf(Offset.Zero) }
    val typed: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppLogo(
                72.dp,
                Modifier.onPlaced { logo = it.positionInRoot() + it.size.toSize().center }.logoLands(),
                behind = { band -> start?.behind(band) ?: 0f },
            )
            Column(Modifier.comesAroundLogo(away = 0.88f), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(18.dp))
                Text("Enter your PIN", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(18.dp))
                PinDots(state.pin.length, wrong = state.wrong)
                Spacer(Modifier.height(10.dp))
                Text(state.error ?: " ", color = AppTheme.colors.bad, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            }
        }
    }
    val keys: @Composable (Dp) -> Unit = { height ->
        Column(Modifier.widthIn(max = 360.dp).comesAroundLogo(), horizontalAlignment = Alignment.CenterHorizontally) {
            PinPad(onDigit, onDelete, enabled = state.pausedSeconds == 0, keyHeight = height, onFingerprint = onFingerprint)
            Spacer(Modifier.height(14.dp))
            MainButton("Unlock", onSubmit, enabled = state.pin.length >= 4 && !state.checking)
        }
    }
    Spacer(Modifier.fillMaxSize().comesOutOfLogo({ logo }).diamondsAround({ logo }, AppTheme.colors.print))
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
        val room = maxHeight
        if (maxWidth > room && room < ON_ITS_SIDE) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { typed() }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { keys(((room - 106.dp) / 4).coerceIn(44.dp, 64.dp)) }
            }
        } else {
            // What isn't keys needs this much; whatever is left goes to the keys, up to where they are large enough.
            val rest = 340.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val high = ((room - rest) / 4).coerceIn(44.dp, 66.dp)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(1f).heightIn(min = 8.dp, max = 72.dp))
                typed()
                Spacer(Modifier.weight(1.4f))
                keys(high)
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

/** Below this height the page has no room for the keys under the dots. */
private val ON_ITS_SIDE = 480.dp
