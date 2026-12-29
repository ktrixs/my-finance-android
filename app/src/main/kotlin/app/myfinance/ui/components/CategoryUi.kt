package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.Hue
import app.myfinance.parser.Wallet
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.theme.AppTheme

/** The icon each category shows. */
fun categoryIcon(category: Category): ImageVector = when (category.key) {
    Categories.GROCERIES.key -> AppIcons.ShoppingCart
    Categories.EATING_OUT.key -> AppIcons.ForkKnife
    Categories.TRANSPORT.key -> AppIcons.Motorcycle
    Categories.AIRTIME_DATA.key -> AppIcons.Phone
    Categories.UTILITIES.key -> AppIcons.Lightning
    Categories.TV_SUBSCRIPTIONS.key -> AppIcons.Television
    Categories.HOME_RENT.key -> AppIcons.House
    Categories.SHOPPING.key -> AppIcons.Bag
    Categories.CARD_PAYMENTS.key -> AppIcons.CreditCard
    Categories.ONLINE_PAYMENTS.key -> AppIcons.Globe
    Categories.HEALTH.key -> AppIcons.FirstAid
    Categories.PERSONAL_CARE.key -> AppIcons.Flower
    Categories.EDUCATION.key -> AppIcons.GraduationCap
    Categories.ENTERTAINMENT.key -> AppIcons.Confetti
    Categories.BETTING.key -> AppIcons.Dice
    Categories.SENT_PEOPLE.key -> AppIcons.People
    Categories.GIFTS.key -> AppIcons.HandHeart
    Categories.INSURANCE.key -> AppIcons.Shield
    Categories.TAXES_GOV.key -> AppIcons.Bank
    Categories.CASH.key -> AppIcons.Banknote
    Categories.FEES.key -> AppIcons.Percent
    Categories.SALARY.key -> AppIcons.Briefcase
    Categories.FROM_PEOPLE.key -> AppIcons.PeopleThree
    Categories.REFUNDS.key -> AppIcons.Undo
    Categories.OTHER_INCOME.key -> AppIcons.Coins
    Categories.TRANSFERS.key -> AppIcons.Swap
    Categories.SAVINGS.key -> AppIcons.PiggyBank
    Categories.LOANS.key -> AppIcons.Handshake
    else -> AppIcons.Dots
}

/** What a category is called on a button with little room. */
fun shortName(category: Category): String = when (category.key) {
    Categories.AIRTIME_DATA.key -> "Airtime"
    Categories.UTILITIES.key -> "Power & water"
    Categories.TV_SUBSCRIPTIONS.key -> "TV & apps"
    Categories.HOME_RENT.key -> "Home"
    Categories.ONLINE_PAYMENTS.key -> "Online"
    Categories.PERSONAL_CARE.key -> "Care"
    Categories.ENTERTAINMENT.key -> "Fun"
    Categories.SENT_PEOPLE.key -> "People"
    Categories.GIFTS.key -> "Gifts"
    Categories.TAXES_GOV.key -> "Taxes"
    Categories.CASH.key -> "Cash"
    else -> category.name
}

/** A category's icon on a tile of its colour. */
@Composable
fun CategoryAvatar(category: Category, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    HueAvatar(categoryIcon(category), category.hue, modifier, size)
}

/** How round the corners of a tile are, in percent of its size. */
private const val TILE_CORNER = 32
val TileShape = RoundedCornerShape(percent = TILE_CORNER)

/** An icon on a tile of one of the colours. A round one is for people, or for what is paid again. */
@Composable
fun HueAvatar(icon: ImageVector, hue: Hue, modifier: Modifier = Modifier, size: Dp = 44.dp, shape: Shape = TileShape) {
    val colors = AppTheme.colors.hue(hue)
    Box(
        modifier.size(size).clip(shape).background(colors.field),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = colors.icon, modifier = Modifier.size(size * 0.52f))
    }
}

/** A person's initials on a circle. Their name is written beside it, so these aren't read out. */
@Composable
fun Initials(name: String, hue: Hue, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val colors = AppTheme.colors.hue(hue)
    val letters = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    val style = MaterialTheme.typography.titleMedium
    Box(modifier.size(size).clip(CircleShape).background(colors.field).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(letters, style = style, fontWeight = FontWeight.Bold, fontSize = with(LocalDensity.current) { (size * 0.35f).toSp() }, color = colors.ink)
    }
}

/** A [picture] to tap, with its [name] under it. */
@Composable
fun PictureButton(
    onClick: () -> Unit,
    picture: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    name: @Composable ColumnScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier.clickable(press, indication = null, role = Role.Button, onClick = onClick).indication(press, Sinks).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        picture()
        Spacer(Modifier.height(8.dp))
        name()
    }
}

/** The colour of each account's note, for the app's own icon where there is no logo. */
fun walletHue(type: Wallet): Hue = when (type) {
    Wallet.MOMO -> Hue.YELLOW
    Wallet.MOMO_ADVANCE -> Hue.RED
    Wallet.IM_BANK -> Hue.BLUE
    Wallet.MOKASH -> Hue.MAGENTA
    Wallet.BINANCE -> Hue.GRAY
}

fun walletIcon(type: Wallet): ImageVector = when (type) {
    Wallet.MOMO -> AppIcons.Phone
    Wallet.MOMO_ADVANCE -> AppIcons.CreditCard
    Wallet.IM_BANK -> AppIcons.Bank
    Wallet.MOKASH -> AppIcons.PiggyBank
    Wallet.BINANCE -> AppIcons.DollarCircle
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
