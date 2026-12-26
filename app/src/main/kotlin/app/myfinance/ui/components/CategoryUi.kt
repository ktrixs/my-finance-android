package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.Hue
import app.myfinance.parser.Wallet
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme

/** The icon each category shows. */
fun categoryIcon(category: Category): ImageVector = when (category.key) {
    Categories.GROCERIES.key -> AppIcons.ShoppingCart
    Categories.EATING_OUT.key -> AppIcons.Restaurant
    Categories.TRANSPORT.key -> AppIcons.DirectionsCar
    Categories.AIRTIME_DATA.key -> AppIcons.Smartphone
    Categories.UTILITIES.key -> AppIcons.Bolt
    Categories.TV_SUBSCRIPTIONS.key -> AppIcons.Tv
    Categories.HOME_RENT.key -> AppIcons.Home
    Categories.SHOPPING.key -> AppIcons.ShoppingBag
    Categories.CARD_PAYMENTS.key -> AppIcons.CreditCard
    Categories.ONLINE_PAYMENTS.key -> AppIcons.Language
    Categories.HEALTH.key -> AppIcons.MedicalServices
    Categories.PERSONAL_CARE.key -> AppIcons.Spa
    Categories.EDUCATION.key -> AppIcons.School
    Categories.ENTERTAINMENT.key -> AppIcons.Celebration
    Categories.BETTING.key -> AppIcons.Casino
    Categories.SENT_PEOPLE.key -> AppIcons.People
    Categories.GIFTS.key -> AppIcons.VolunteerActivism
    Categories.INSURANCE.key -> AppIcons.Shield
    Categories.TAXES_GOV.key -> AppIcons.AccountBalance
    Categories.CASH.key -> AppIcons.Payments
    Categories.FEES.key -> AppIcons.Percent
    Categories.SALARY.key -> AppIcons.Work
    Categories.FROM_PEOPLE.key -> AppIcons.PeopleAlt
    Categories.REFUNDS.key -> AppIcons.Undo
    Categories.OTHER_INCOME.key -> AppIcons.AttachMoney
    Categories.TRANSFERS.key -> AppIcons.SwapHoriz
    Categories.SAVINGS.key -> AppIcons.Savings
    Categories.LOANS.key -> AppIcons.Handshake
    else -> AppIcons.MoreHoriz
}

/** A category's icon on a soft circle of its colour. */
@Composable
fun CategoryAvatar(category: Category, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    HueAvatar(categoryIcon(category), category.hue, modifier, size)
}

@Composable
fun HueAvatar(icon: ImageVector, hue: Hue, modifier: Modifier = Modifier, size: Dp = 40.dp, shape: Shape = CircleShape) {
    val colors = AppTheme.colors.hue(hue)
    Box(
        modifier.size(size).clip(shape).background(colors.container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = colors.content, modifier = Modifier.size(size * 0.5f))
    }
}

/** A person's initials on a soft circle. Their name is written beside it, so these aren't read out. */
@Composable
fun Initials(name: String, hue: Hue, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val colors = AppTheme.colors.hue(hue)
    val letters = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    val style = MaterialTheme.typography.labelLarge
    Box(modifier.size(size).clip(CircleShape).background(colors.container).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(letters, style = style, fontSize = style.fontSize * (size / 40.dp), color = colors.content)
    }
}

/** Each account's colour family; the same hues as the share bar on Home, so a row and its slice match. */
fun walletHue(type: Wallet): Hue = when (type) {
    Wallet.MOMO -> Hue.AQUA
    Wallet.MOMO_ADVANCE -> Hue.RED
    Wallet.IM_BANK -> Hue.BLUE
    Wallet.MOKASH -> Hue.MAGENTA
    Wallet.BINANCE -> Hue.ORANGE
}

fun walletIcon(type: Wallet): ImageVector = when (type) {
    Wallet.MOMO -> AppIcons.Smartphone
    Wallet.MOMO_ADVANCE -> AppIcons.CreditCard
    Wallet.IM_BANK -> AppIcons.AccountBalance
    Wallet.MOKASH -> AppIcons.Savings
    Wallet.BINANCE -> AppIcons.CurrencyExchange
}

/** How a transaction got its category, in words. */
fun sourceText(source: CategorySource, payee: String?): String = when (source) {
    CategorySource.YOU -> "You picked this"
    CategorySource.RULE -> if (payee != null) "Your rule for $payee" else "Your rule"
    CategorySource.AUTO -> "Set automatically"
    CategorySource.UNSORTED -> "Not sorted yet"
    CategorySource.LOAN -> "Matched to an open loan"
    CategorySource.GUESS -> "A guess: small payments to people are usually moto fares"
}
