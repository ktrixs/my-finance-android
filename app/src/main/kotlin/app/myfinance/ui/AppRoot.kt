package app.myfinance.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.lock.AppLock
import app.myfinance.ui.lock.LockScreen
import app.myfinance.ui.onboarding.OnboardingScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

enum class RootState { LOADING, ONBOARDING, LOCKED, UNLOCKED }

@HiltViewModel
class RootViewModel @Inject constructor(settings: SettingsRepository, appLock: AppLock) : ViewModel() {
    val state: StateFlow<RootState> = combine(settings.settings, appLock.locked) { s, locked ->
        when {
            !s.onboarded -> RootState.ONBOARDING
            s.pinHash != null && locked -> RootState.LOCKED
            else -> RootState.UNLOCKED
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RootState.LOADING)
}

/**
 * Setup first, then the app. The lock screen covers the app instead of replacing it, so after
 * unlocking you are back on the screen you left. While locked, nothing behind it can be seen,
 * touched or read out by a screen reader.
 */
@Composable
fun AppRoot(viewModel: RootViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val screen = when (state) {
        RootState.LOADING -> RootState.LOADING
        RootState.ONBOARDING -> RootState.ONBOARDING
        RootState.LOCKED, RootState.UNLOCKED -> RootState.UNLOCKED
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(targetState = screen, label = "root") { current ->
            when (current) {
                RootState.LOADING -> Box(Modifier.fillMaxSize())
                RootState.ONBOARDING -> OnboardingScreen()
                else -> Box(Modifier.fillMaxSize()) {
                    val locked = state == RootState.LOCKED
                    Box(if (locked) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
                        MainNavigation()
                    }
                    if (locked) {
                        // An opaque surface that takes every touch, over the app.
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { LockScreen() }
                    }
                }
            }
        }
    }
}
