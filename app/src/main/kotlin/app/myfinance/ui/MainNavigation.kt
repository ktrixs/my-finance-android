package app.myfinance.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.myfinance.ui.binance.AddBinanceScreen
import app.myfinance.ui.detail.TransactionScreen
import app.myfinance.ui.home.HomeScreen
import app.myfinance.ui.review.ReviewScreen
import app.myfinance.ui.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val TRANSACTION = "tx/{id}"
    const val ADD_BINANCE = "add-binance"
    const val SETTINGS = "settings"
    const val REVIEW = "review"

    fun transaction(id: Long) = "tx/$id"
}

@Composable
fun MainNavigation() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenTransaction = { nav.navigate(Routes.transaction(it)) },
                onAddBinance = { nav.navigate(Routes.ADD_BINANCE) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenReview = { nav.navigate(Routes.REVIEW) },
            )
        }
        composable(Routes.TRANSACTION, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            TransactionScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.ADD_BINANCE) {
            AddBinanceScreen(onDone = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { nav.popBackStack() }, onOpenReview = { nav.navigate(Routes.REVIEW) })
        }
        composable(Routes.REVIEW) {
            ReviewScreen(onBack = { nav.popBackStack() })
        }
    }
}
