package app.myfinance.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.settings.Appearance
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.lock.AppLock
import app.myfinance.ui.components.StartLogoLeaves
import app.myfinance.ui.components.StartScreen
import app.myfinance.ui.lock.LockScreen
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.LocalOnScreen
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.comesAroundLogo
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

    /** Leaves [RootState.LOADING] once the [appearance] is known too, so that nothing shows in the wrong colours first. */
    val state: StateFlow<RootState> = combine(settings.settings, appLock.locked, appearance.filterNotNull()) { s, locked, _ ->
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
        LaunchedEffect(start) { start?.run() }
        AnimatedContent(
            targetState = state != RootState.ONBOARDING,
            transitionSpec = { fadeIn(Motion.settle()) + scaleIn(Motion.settle(), initialScale = 0.94f) togetherWith fadeOut() + scaleOut(targetScale = 1.04f) },
            label = "root",
        ) { setUp ->
            if (setUp) Lockable(locked = state == RootState.LOCKED) { MainNavigation() } else OnboardingScreen()
        }
        // The app was left less than a minute ago, so it opens where the lock would otherwise be.
        if (state == RootState.UNLOCKED) StartLogoLeaves()
    }
}

/**
 * The lock screen covers the app instead of replacing it, so after unlocking you are back on the screen you left,
 * and the lock lifts away from it. While locked, nothing behind it is drawn, touched or read out by a screen reader.
 */
@Composable
private fun Lockable(locked: Boolean, app: @Composable () -> Unit) {
    val lifted = remember { Animatable(if (locked) 0f else 1f) }
    LaunchedEffect(locked) { if (locked) lifted.snapTo(0f) else lifted.animateTo(1f, Motion.settle()) }
    val currentlyLocked by rememberUpdatedState(locked)
    val covered by remember { derivedStateOf { currentlyLocked || lifted.value < 1f } }
    // Numbers and charts wait to be seen before they play.
    val open = remember { derivedStateOf { !currentlyLocked } }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .drawWithContent { if (!currentlyLocked) drawContent() }
                .then(if (locked) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            CompositionLocalProvider(LocalOnScreen provides open) { Box(Modifier.comesAroundLogo()) { app() } }
        }
        if (covered) {
            // An opaque surface that takes every touch. It is solid from its first frame and only fades on the way out.
            Surface(
                Modifier.fillMaxSize().graphicsLayer {
                    val away = if (currentlyLocked) 0f else lifted.value
                    alpha = 1f - away
                    scaleX = 1f + 0.08f * away
                    scaleY = 1f + 0.08f * away
                },
                color = MaterialTheme.colorScheme.background,
            ) { LockScreen() }
        }
    }
}
