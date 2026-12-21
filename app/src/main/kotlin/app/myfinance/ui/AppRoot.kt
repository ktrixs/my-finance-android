package app.myfinance.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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

/** Setup first, then the lock, then the app. */
@Composable
fun AppRoot(viewModel: RootViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(targetState = state, label = "root") { current ->
            when (current) {
                RootState.LOADING -> Box(Modifier.fillMaxSize())
                RootState.ONBOARDING -> OnboardingScreen()
                RootState.LOCKED -> LockScreen()
                RootState.UNLOCKED -> MainNavigation()
            }
        }
    }
}
