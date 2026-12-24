package app.myfinance

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.reminders.Opens
import app.myfinance.ui.AppRoot
import app.myfinance.ui.OpenRequests
import app.myfinance.ui.RootState
import app.myfinance.ui.RootViewModel
import app.myfinance.ui.theme.MyFinanceTheme
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A FragmentActivity because the fingerprint prompt needs one. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject lateinit var analytics: Lazy<AnalyticsRepository>

    private val root: RootViewModel by viewModels()
    private val requests: OpenRequests by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requests.ask(opensFrom(intent))
        // The database is opened and read while the first screen is being put together, not after it.
        lifecycleScope.launch(Dispatchers.Default) { analytics.get().ledger.first { it != null } }
        holdOpeningScreen()
        setContent {
            MyFinanceTheme { AppRoot(root) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requests.ask(opensFrom(intent))
    }

    /** Leaves Android's opening screen up for the moment it takes to know whether to show setup, the lock or Home. */
    private fun holdOpeningScreen() {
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
