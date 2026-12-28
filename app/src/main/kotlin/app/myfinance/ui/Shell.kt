package app.myfinance.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.myfinance.example.Example
import app.myfinance.ui.motion.LastTouched
import app.myfinance.ui.motion.LocalCovered
import app.myfinance.ui.motion.LocalLastTouched
import app.myfinance.ui.motion.OpeningScreen
import app.myfinance.ui.motion.Openings
import app.myfinance.ui.motion.howOpen
import app.myfinance.ui.motion.notesTouches
import app.myfinance.ui.motion.stepsBack
import kotlinx.coroutines.flow.MutableSharedFlow

/** Opens and closes the screens over the tabs, once for each tap. */
@Stable
internal class Screens(val nav: NavHostController, private val explainExample: () -> Unit) {
    private var last: String? = null
    private var lastAt = 0L

    fun open(route: String) {
        val now = SystemClock.uptimeMillis()
        if (route == last && now - lastAt < DOUBLE_TAP_MS) return
        last = route
        lastAt = now
        nav.navigate(route)
    }

    /** Opens all about the payment [id]. There is nothing about one of an example: then it is said what that is. */
    fun openPayment(id: Long) = if (Example.has(id)) explainExample() else open(Routes.transaction(id))

    /** Closes [screen] unless it is closing already, so a second tap on its arrow doesn't close the one under it too. */
    fun close(screen: NavBackStackEntry) {
        if (nav.currentBackStackEntry?.id == screen.id) nav.popBackStack()
    }

    fun closeAll() {
        nav.popBackStack(TABS, inclusive = false)
    }

    internal companion object {
        /** Nothing over the tabs. They are not a screen of their own here: they stay underneath whatever is opened. */
        const val TABS = "tabs"
        private const val DOUBLE_TAP_MS = 500L
    }
}

@Composable
internal fun rememberScreens(explainExample: () -> Unit = {}): Screens {
    val nav = rememberNavController()
    val explain by rememberUpdatedState(explainExample)
    return remember(nav) { Screens(nav) { explain() } }
}

/** Adds the screens that can open over the tabs. */
internal class OverTabs(private val graph: NavGraphBuilder, private val screens: Screens, private val openings: Openings) {
    /** Where a screen is, for one that has its [entry]'s arguments itself. The others leave them to their view models. */
    class Place(val entry: NavBackStackEntry)

    fun screen(route: String, arguments: List<NamedNavArgument> = emptyList(), content: @Composable Place.(onBack: () -> Unit) -> Unit) {
        graph.composable(route, arguments) { entry -> OpeningScreen(entry.id, openings) { Place(entry).content { screens.close(entry) } } }
    }
}

/** How much of the tabs shows while a screen opens or closes over them: 1 is all. Null when a screen covers them. */
@Stable
private class TabsShowing {
    var open by mutableStateOf<State<Float>?>(null)
    val covered: Float get() = 1f - (open?.value ?: 0f)
}

/**
 * The app's frame: the [tabs] with their bar, and the screens that open over them. It knows how these move, not
 * what is on them. [made] are the tabs already put together.
 */
@Composable
internal fun Shell(
    screens: Screens,
    tab: Tab,
    onTab: (Tab) -> Unit,
    made: Collection<Tab>,
    touched: LastTouched,
    tabs: List<Tab> = Tab.entries,
    page: @Composable (Tab) -> Unit,
    over: OverTabs.() -> Unit,
) {
    val openings = remember(touched) { Openings(touched) }
    val showing = remember { TabsShowing() }
    val covered = remember(showing) { derivedStateOf { showing.covered > 0f } }
    val again = remember { MutableSharedFlow<Tab>(extraBufferCapacity = 1) }
    val focus = LocalFocusManager.current
    CompositionLocalProvider(LocalLastTouched provides touched, LocalTabAgain provides again) {
        Box(Modifier.fillMaxSize().notesTouches(touched)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .placedWhile { showing.open != null }
                    .stepsBack { showing.covered }
                    .background(MaterialTheme.colorScheme.background),
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                    LocalCovered provides covered,
                    LocalBarRoom provides barRoom(),
                ) {
                    TabPages(tab, made, page = page)
                }
                TabBar(
                    tab,
                    onSelect = {
                        // A tab you leave stays put together, so its search box must let go of the keyboard.
                        focus.clearFocus()
                        if (it == tab) again.tryEmit(it) else onTab(it)
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    tabs = tabs,
                )
            }
            // Back from another tab goes Home first. A screen over the tabs has its own back, which comes before this.
            BackHandler(enabled = tab != Tab.HOME) { onTab(Tab.HOME) }
            NavHost(
                navController = screens.nav,
                startDestination = Screens.TABS,
                modifier = Modifier.fillMaxSize(),
                // The screens move themselves (see OpeningScreen); these only say which of the two is on top.
                enterTransition = {
                    openings.opening(targetState.id)
                    EnterTransition.None
                },
                exitTransition = { ExitTransition.None },
                popEnterTransition = {
                    openings.closing(initialState.id)
                    EnterTransition.None
                },
                popExitTransition = { ExitTransition.None },
            ) {
                composable(Screens.TABS) {
                    val open = howOpen(openings)
                    DisposableEffect(open) {
                        showing.open = open
                        onDispose { if (showing.open === open) showing.open = null }
                    }
                }
                OverTabs(this, screens, openings).over()
            }
        }
    }
}

/** Leaves the layout alone while [shows] is false: not drawn, and out of reach of fingers and screen readers. */
private fun Modifier.placedWhile(shows: () -> Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (shows()) placeable.place(0, 0) }
}
