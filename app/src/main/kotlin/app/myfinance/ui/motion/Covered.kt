package app.myfinance.ui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow

/** Whether a screen lies over what is around this, all of it or the part it still has on its way in or out. */
val LocalCovered = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/**
 * The newest value, except while a screen covers what shows it: what happened meanwhile comes in once that screen is
 * out of the way. So you see the balance go down and the payment land in the list, instead of finding it done, and
 * nothing is put together again out of sight. An [empty] value never waits: whatever comes next is the first.
 */
@Composable
fun <T> StateFlow<T>.collectWhenSeen(empty: (T) -> Boolean): State<T> {
    val latest = collectAsStateWithLifecycle()
    val covered = LocalCovered.current
    return remember(latest, covered) {
        var shown = latest.value
        derivedStateOf {
            if (!covered.value || empty(shown)) shown = latest.value
            shown
        }
    }
}
