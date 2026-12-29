package app.myfinance.ui.lock

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.lock.AppLock
import app.myfinance.lock.AppPin
import app.myfinance.lock.PinHasher
import app.myfinance.ui.components.FoldedNote
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.PinDots
import app.myfinance.ui.components.PinPad
import app.myfinance.ui.components.Shrinking
import app.myfinance.ui.components.SlidesOn
import app.myfinance.ui.land.AppNameComes
import app.myfinance.ui.land.LandScape
import app.myfinance.ui.land.SUN_REACH
import app.myfinance.ui.land.Season
import app.myfinance.ui.land.Stand
import app.myfinance.ui.land.hurries
import app.myfinance.ui.land.lerp
import app.myfinance.ui.land.rememberComing
import app.myfinance.ui.land.rememberSeason
import app.myfinance.ui.land.standsWithName
import app.myfinance.ui.land.topOfSky
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.system.findFragmentActivity
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

data class LockUiState(
    val pin: String = "",
    /** How many digits the PIN has, once that is known: the app opens with the last of them. */
    val length: Int? = null,
    val checking: Boolean = false,
    val error: String? = null,
    /** How many wrong PINs there were since the last right one. */
    val wrong: Int = 0,
    val biometricEnabled: Boolean = false,
    /** After five wrong PINs, typing is paused for 30 seconds. */
    val pausedSeconds: Int = 0,
)

@HiltViewModel
class LockViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val appLock: AppLock,
    private val appPin: AppPin,
) : ViewModel() {
    private val _state = MutableStateFlow(LockUiState())
    val state: StateFlow<LockUiState> = _state.asStateFlow()

    /** Whether what is typed now is the PIN. Only for as long as it is typed: you can change your PIN. */
    private var right: Deferred<Boolean>? = null

    init {
        // Follows the Settings switch, since this screen comes back each time the app locks.
        viewModelScope.launch {
            settings.settings.collect { s -> _state.update { it.copy(biometricEnabled = s.biometricEnabled, length = s.pinLength) } }
        }
    }

    /**
     * The last digit of the PIN opens the app. As long as it isn't known which one that is, a tap on Unlock does: checking
     * a PIN is slow on purpose, for whoever would try them all on a copy of the app's data, so it begins with each digit that
     * can be the last, to be over by the time you tap. Nothing is told before that.
     */
    fun onDigit(digit: Char) {
        val now = _state.value
        if (now.pin.length < (now.length ?: PinHasher.LONGEST) && now.pausedSeconds == 0) type(now.pin + digit)
    }

    fun onDelete() = type(_state.value.pin.dropLast(1))

    private fun type(pin: String) {
        // What was typed when you tapped Unlock is what counts.
        if (_state.value.checking) return
        _state.update { it.copy(pin = pin, error = null) }
        right?.cancel()
        val length = _state.value.length
        right = if (length == null && pin.length >= 4) check(pin) else null
        if (pin.length == length) submit()
    }

    private fun check(pin: String): Deferred<Boolean> = viewModelScope.async { appPin.isRight(pin) }

    fun submit() {
        val pin = _state.value.pin
        if (pin.length < 4 || _state.value.checking) return
        _state.update { it.copy(checking = true) }
        viewModelScope.launch {
            if ((right ?: check(pin)).await()) {
                val known = _state.value.length != null
                unlock()
                if (!known) settings.setPinLength(pin.length)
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
        _state.update { LockUiState(length = it.length, biometricEnabled = it.biometricEnabled) }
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
fun LockScreen(leaves: () -> Float = { 0f }, viewModel: LockViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val canUseBiometric = state.biometricEnabled && SystemSettings.biometricAvailable(context)
    val askBiometric: () -> Unit = {
        val activity = context.findFragmentActivity()
        if (activity != null) {
            showBiometricPrompt(activity, "Unlock My Finance", "Use your fingerprint", viewModel::onBiometricSuccess)
        }
    }
    // Android's question comes with the keys: it would cover the land that the app opens on.
    val here = LocalAppStart.current?.over ?: true
    LaunchedEffect(canUseBiometric, here) { if (canUseBiometric && here) askBiometric() }
    LockContent(state, viewModel::onDigit, viewModel::onDelete, viewModel::submit, askBiometric.takeIf { canUseBiometric }, leaves = leaves)
}

/**
 * The page before the app: the land, with the keys on its closest hill. On a phone on its side that hill comes in from the
 * right, and the keys stand beside the dots. Once the app opens, all of it [leaves].
 */
@Composable
internal fun LockContent(
    state: LockUiState,
    onDigit: (Char) -> Unit = {},
    onDelete: () -> Unit = {},
    onSubmit: () -> Unit = {},
    onFingerprint: (() -> Unit)? = null,
    season: Season = rememberSeason(),
    leaves: () -> Float = { 0f },
) {
    val coming = rememberComing()
    // Where the page has the logo, where the dots under it end, and where its keys begin.
    var logo by remember { mutableStateOf(Rect.Zero) }
    var dotsTo by remember { mutableFloatStateOf(0f) }
    var keysFrom by remember { mutableFloatStateOf(0f) }
    val hop = remember { Animatable(0f) }
    LaunchedEffect(state.pin.length) {
        if (state.pin.isEmpty()) return@LaunchedEffect
        hop.animateTo(1f, tween(70))
        hop.animateTo(0f, Motion.lively(stiffness = 300f))
    }
    val said: @Composable (Dp) -> Unit = { high ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // The land draws the logo here.
            Spacer(Modifier.size(high * LOGO_ACROSS, high).onPlaced { logo = Rect(it.positionInRoot(), it.size.toSize()) })
            Column(
                // Once the sun has gone past.
                Modifier.onPlaced { dotsTo = it.positionInRoot().y + it.size.height }.graphicsLayer {
                    alpha = (coming.there() * 6f - 5f).coerceIn(0f, 1f) * (1f - 3f * leaves()).coerceAtLeast(0f)
                    translationY = (1f - coming.there()).coerceAtLeast(0f) * 90.dp.toPx()
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(14.dp))
                SlidesOn(state.error ?: "Enter your PIN", Alignment.Center) {
                    Shrinking(it, MaterialTheme.typography.headlineMedium, color = AppTheme.colors.land.ink)
                }
                Spacer(Modifier.height(16.dp))
                PinDots(state.pin.length, wrong = state.wrong, places = state.length ?: 4, checked = state.checking, ink = AppTheme.colors.land.ink)
            }
        }
    }
    val keys: @Composable (Dp) -> Unit = { height ->
        Column(Modifier.widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PinPad(onDigit, onDelete, enabled = state.pausedSeconds == 0, keyHeight = height, onFingerprint = onFingerprint)
            if (state.length == null) {
                Spacer(Modifier.height(14.dp))
                MainButton("Unlock", onSubmit, enabled = state.pin.length >= 4 && !state.checking)
            }
        }
    }
    val button = if (state.length == null) 70.dp else 0.dp
    val aboveWords = with(LocalDensity.current) { 6.dp.toPx() }
    BoxWithConstraints(Modifier.fillMaxSize().hurries(LocalAppStart.current)) {
        val high = maxHeight
        val onItsSide = maxWidth > maxHeight && maxHeight < ON_ITS_SIDE
        val stands: Density.(Size) -> Stand = { size ->
            val radius = logo.height / LOGO_HIGH
            // On a low phone the hills are lower and closer to each other, or the dots would stand on them.
            val room = ((keysFrom - dotsTo).toDp() / HILLS_UNDER_WORDS - 1f).coerceIn(0f, 0.45f) / 0.45f
            val steep = if (onItsSide) 0.4f else lerp(0.46f, 0.72f, room)
            // On its side the hills go down behind the keys, which have a hill of their own.
            val hills = if (onItsSide) size.height - 26.dp.toPx() else keysFrom - 26.dp.toPx() - 70.dp.toPx() * steep
            val sun = Offset(logo.center.x, logo.top + radius * SUN_REACH)
            val here = Stand(sun, radius, note = 1f, hills, apart = (if (onItsSide) 14f else lerp(21f, 38f, room)).dp.toPx(), steep = steep)
            lerp(standsWithName(size, season), here, coming.there())
        }
        LandScape(
            season,
            came = coming::came,
            stands = stands,
            there = coming::there,
            down = { logo.bottom + aboveWords },
            leaves = leaves,
            returns = !coming.opens,
            top = topOfSky(),
            hop = { hop.value },
        )
        if (coming.named) AppNameComes(season, coming::came, stands, name = { 1f - 2.6f * coming.there() })
        if (onItsSide) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding().padding(start = 24.dp, end = 12.dp), contentAlignment = Alignment.Center) { said(minOf(130.dp, high * 0.4f)) }
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .graphicsLayer { translationX = (1f - coming.there() + leaves()) * (size.width + 40.dp.toPx()) }
                        .sideOfHill(AppTheme.colors.page)
                        .safeDrawingPadding().padding(start = 24.dp, end = 24.dp),
                    contentAlignment = Alignment.Center,
                ) { keys(((high - 60.dp - button) / 4).coerceIn(44.dp, 64.dp)) }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
                val room = maxHeight
                // The words, the hills under them and the spaces between need this much; the keys come next, and the logo has the rest.
                val words = 188.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val high = ((room - words - button - 164.dp) / 4).coerceIn(44.dp, 66.dp)
                val large = (room - words - button - high * 4 - 44.dp).coerceIn(80.dp, 168.dp)
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.weight(1f))
                    said(large)
                    Spacer(Modifier.weight(0.7f))
                    Spacer(Modifier.height(HILLS_UNDER_WORDS))
                    Box(
                        Modifier.onPlaced { keysFrom = it.positionInRoot().y }.graphicsLayer {
                            translationY = (1f - coming.there()) * (size.height + 160.dp.toPx()) - leaves() * 90.dp.toPx()
                            alpha = (1f - 2.5f * leaves()).coerceAtLeast(0f)
                        },
                    ) { keys(high) }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

/** The ground under the keys on a phone on its side: a hill that lies on its side too. */
private fun Modifier.sideOfHill(ground: Color): Modifier = drawWithCache {
    val wave = 96.dp.toPx()
    val rise = 30.dp.toPx()
    val edge = Path().apply {
        moveTo(size.width * 2, -wave)
        var turn = -1
        while (turn * wave / 2 < size.height + wave) {
            lineTo(if (turn % 2 == 0) 0f else -rise, turn * wave / 2)
            turn++
        }
        lineTo(size.width * 2, size.height + wave)
        close()
    }
    onDrawBehind { drawPath(edge, ground) }
}

/** How high the logo is with the points of its sun, for a sun that goes 1 out, and how wide it is for its height. */
private const val LOGO_HIGH = SUN_REACH + FoldedNote.DOWN
private const val LOGO_ACROSS = 2 * FoldedNote.ASIDE / LOGO_HIGH

/** Below this height the page has no room for the keys under the dots. */
private val ON_ITS_SIDE = 480.dp
private val HILLS_UNDER_WORDS = 112.dp
