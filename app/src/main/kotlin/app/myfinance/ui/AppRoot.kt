package app.myfinance.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.settings.Appearance
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.lock.AppLock
import app.myfinance.ui.land.LandAhead
import app.myfinance.ui.land.LocalLandAhead
import app.myfinance.ui.land.OpeningLand
import app.myfinance.ui.land.StartScreen
import app.myfinance.ui.lock.LockScreen
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.LocalOnScreen
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.onboarding.OnboardingScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class RootState { LOADING, ONBOARDING, LOCKED, UNLOCKED }

@HiltViewModel
class RootViewModel @Inject constructor(settings: SettingsRepository, appLock: AppLock) : ViewModel() {
    /** Light, dark or as the phone is; null until the settings have been read. */
    val appearance: StateFlow<Appearance?> = settings.settings.map { it.appearance }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Whether the app opens with its land; null until the settings have been read. */
    val openingScene: StateFlow<Boolean?> = settings.settings.map { it.openingScene }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Leaves [RootState.LOADING] once the other two are known too, so that nothing shows first that isn't to be seen, or in the wrong colours. */
    val state: StateFlow<RootState> = combine(settings.settings, appLock.locked, appearance.filterNotNull(), openingScene.filterNotNull()) { s, locked, _, _ ->
        when {
            !s.onboarded -> RootState.ONBOARDING
            s.pinHash != null && locked -> RootState.LOCKED
            else -> RootState.UNLOCKED
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RootState.LOADING)
}

/** Setup first, then the app. */
@Composable
fun AppRoot(viewModel: RootViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (state == RootState.LOADING) {
            StartScreen()
            return@Surface
        }
        val start = LocalAppStart.current
        LaunchedEffect(start) {
            if (viewModel.openingScene.value == false) start?.hurry()
            start?.run()
        }
        AnimatedContent(
            targetState = state != RootState.ONBOARDING,
            transitionSpec = { fadeIn(Motion.settle()) + scaleIn(Motion.settle(), initialScale = 0.94f) togetherWith fadeOut() + scaleOut(targetScale = 1.04f) },
            label = "root",
        ) { setUp ->
            if (setUp) Lockable(locked = state == RootState.LOCKED) { MainNavigation() } else OnboardingScreen()
        }
    }
}

/**
 * The lock screen covers the app instead of replacing it, so after unlocking you are back on the screen you left,
 * and the lock lifts away from it. While locked, nothing behind it is drawn, touched or read out by a screen reader.
 * What the app opens with covers it in the same way when there is nothing to unlock.
 */
@Composable
internal fun Lockable(locked: Boolean, lock: @Composable (leaves: () -> Float) -> Unit = { LockScreen(it) }, app: @Composable () -> Unit) {
    val start = LocalAppStart.current
    val closed = locked || start?.over == false
    val lifted = remember { Animatable(if (closed) 0f else 1f) }
    LaunchedEffect(closed) { if (closed) lifted.snapTo(0f) else lifted.animateTo(1f, Motion.unlock()) }
    val currentlyClosed by rememberUpdatedState(closed)
    val covered by remember { derivedStateOf { currentlyClosed || lifted.value < 1f } }
    // Numbers and charts wait to be seen before they play.
    val open = remember { derivedStateOf { !currentlyClosed } }
    // Putting the app together takes a phone a moment. It isn't to be felt while what is over it still moves.
    val built = rememberSaveable { mutableStateOf(false) }
    if (!closed || start?.settled != false) built.value = true
    val ahead = remember { LandAhead(covers = { currentlyClosed }) }
    CompositionLocalProvider(LocalLandAhead provides ahead) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .drawWithContent { if (!currentlyClosed) drawContent() }
                    .then(if (closed) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                if (built.value) CompositionLocalProvider(LocalOnScreen provides open, content = app)
            }
            if (covered) {
                val leaves = { if (currentlyClosed) 0f else lifted.value }
                // An opaque surface that takes every touch while the app is closed. It only fades on the way out.
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            alpha = ahead.left(leaves())
                            // For the page to show through its closest hill.
                            if (ahead.at(leaves()) != null) compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .background(MaterialTheme.colorScheme.background)
                        .then(if (closed) Modifier.pointerInput(Unit) {} else Modifier),
                ) {
                    // Which of the two it was stays the same on its way out.
                    val hadLock = remember { mutableStateOf(locked) }
                    if (locked) hadLock.value = true
                    if (hadLock.value) lock(leaves) else OpeningLand(leaves)
                }
            }
        }
    }
}
