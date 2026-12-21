package app.myfinance

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import app.myfinance.ui.AppRoot
import app.myfinance.ui.theme.MyFinanceTheme
import dagger.hilt.android.AndroidEntryPoint

/** A FragmentActivity because the fingerprint prompt needs one. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MyFinanceTheme { AppRoot() }
        }
    }
}
