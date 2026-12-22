package app.myfinance

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import app.myfinance.reminders.OpenRequests
import app.myfinance.reminders.Opens
import app.myfinance.ui.AppRoot
import app.myfinance.ui.theme.MyFinanceTheme
import dagger.hilt.android.AndroidEntryPoint

/** A FragmentActivity because the fingerprint prompt needs one. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) OpenRequests.ask(opensFrom(intent))
        setContent {
            MyFinanceTheme { AppRoot() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        OpenRequests.ask(opensFrom(intent))
    }

    companion object {
        private const val EXTRA_OPEN = "app.myfinance.OPEN"

        /** Opens the app (behind its lock, if set) on [opens]: what a reminder or the widget does when tapped. */
        fun open(context: Context, opens: Opens = Opens.HOME): Intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, opens.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        private fun opensFrom(intent: Intent?): Opens? =
            intent?.getStringExtra(EXTRA_OPEN)?.let { name -> Opens.entries.firstOrNull { it.name == name } }
    }
}
