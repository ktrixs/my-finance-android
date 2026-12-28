package app.myfinance

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.reminders.Opens
import app.myfinance.ui.AppRoot
import app.myfinance.ui.OpenRequests
import app.myfinance.ui.RootState
import app.myfinance.ui.RootViewModel
import app.myfinance.ui.motion.AppStart
import app.myfinance.ui.motion.ColourChange
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.system.paintAround
import app.myfinance.ui.system.paintBars
import app.myfinance.ui.system.tellAndroid
import app.myfinance.ui.theme.MyFinanceTheme
import app.myfinance.ui.theme.isDark
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A FragmentActivity because the fingerprint prompt needs one. The manifest has it stay when the phone goes dark or
 * light, so that [ColourChange] can take what is open over into the other colours.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject lateinit var analytics: Lazy<AnalyticsRepository>

    private val root: RootViewModel by viewModels()
    private val requests: OpenRequests by viewModels()
    private val start: AppStart by viewModels()

    /** Paints what is around the app in its present colours, once they are known. */
    private var paint: () -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        // In the colours that Android starts the app in, until the app's own are known.
        paintBars(dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES, opens = true)
        super.onCreate(savedInstanceState)
        val opens = opensFrom(intent)
        if (savedInstanceState == null) requests.ask(opens)
        // Whoever comes for something, or comes back to an app that Android had put away, goes on to it.
        if (opens != null || savedInstanceState != null) start.hurry()
        // For whoever comes back Android shows the page as it was, and has no start screen to hand over.
        if (savedInstanceState != null) start.seen()
        // The database is opened and read while the first screen is being put together, not after it.
        lifecycleScope.launch(Dispatchers.Default) { analytics.get().ledger.first { it != null } }
        lifecycleScope.launch(Dispatchers.Default) { root.appearance.filterNotNull().collect { it.tellAndroid(this@MainActivity) } }
        holdStartScreen()
        takeOverStartScreen()
        setContent {
            // Until this is known the logo shows that is behind the app, or it would open in one of the two and change to the other.
            val appearance = root.appearance.collectAsStateWithLifecycle().value ?: return@setContent
            ColourChange(appearance.isDark()) { dark ->
                MyFinanceTheme(dark) {
                    val background = MaterialTheme.colorScheme.background
                    LaunchedEffect(dark, start.over) {
                        paint = { paintAround(dark, background, opens = !start.over) }
                        paint()
                    }
                    CompositionLocalProvider(LocalAppStart provides start) { AppRoot(root) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val opens = opensFrom(intent)
        requests.ask(opens)
        if (opens != null) start.hurry()
    }

    /** Leaves Android's start screen up for the moment it takes to know whether to show setup, the lock or Home. */
    private fun holdStartScreen() {
        val content = findViewById<View>(android.R.id.content)
        val until = SystemClock.uptimeMillis() + HOLD_AT_MOST_MS
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (root.state.value == RootState.LOADING && SystemClock.uptimeMillis() < until) return false
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            },
        )
    }

    /**
     * By itself Android 12 and later let their start screen fade once the app has drawn something, logo and all. Here the
     * app's own logo is under it by then, and goes on from there ([AppStart]).
     */
    private fun takeOverStartScreen() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        splashScreen.setOnExitAnimationListener { screen ->
            screen.remove()
            // It takes the colours of the clock and the buttons with it that were there before the app's own.
            paint()
            start.seen()
        }
    }

    companion object {
        private const val EXTRA_OPEN = "app.myfinance.OPEN"
        private const val HOLD_AT_MOST_MS = 1_000L

        /**
         * Opens the app (behind its lock, if set) on [opens]: what a reminder or the widget does when tapped, and the
         * shortcuts in shortcuts.xml. Any app can send this, so it never carries more than which screen to show.
         */
        fun open(context: Context, opens: Opens = Opens.HOME): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, opens.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        private fun opensFrom(intent: Intent?): Opens? =
            intent?.getStringExtra(EXTRA_OPEN)?.let { name -> Opens.entries.firstOrNull { it.name == name } }
    }
}
