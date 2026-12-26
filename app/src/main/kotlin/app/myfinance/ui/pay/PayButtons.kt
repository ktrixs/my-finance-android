package app.myfinance.ui.pay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Hue
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.LogoShape
import app.myfinance.ui.components.LogoTile
import app.myfinance.ui.components.logoCorner
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.components.roomBeside
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext

/** One way to pay someone. Its [company]'s logo stands for it, or [icon] where there is none. */
private class Way(val route: PayRoute, val label: String, val company: Company?, val icon: ImageVector, val hue: Hue)

/** The four ways to pay someone from MoMo, each with the logo of whose number or account it goes to. [bank] is your own one's. */
@Composable
fun PayButtons(bank: Company?, onPay: (PayRoute) -> Unit, modifier: Modifier = Modifier) {
    val ways = remember(bank) {
        listOf(
            Way(PayRoute.MOMO_NUMBER, "To MTN", Company.of(Network.MTN), AppIcons.Send, Hue.YELLOW),
            Way(PayRoute.EKASH_NUMBER, "To Airtel", Company.of(Network.AIRTEL), AppIcons.Send, Hue.RED),
            Way(PayRoute.MOMO_PAY, "To a shop", null, AppIcons.Storefront, Hue.GREEN),
            Way(PayRoute.EKASH_ACCOUNT, "To my bank", bank, AppIcons.AccountBalance, Hue.BLUE),
        )
    }
    val style = rememberFitting(ways.map { it.label }, MaterialTheme.typography.labelLarge, roomBeside(ways.size))
    Row(modifier.fillMaxWidth().arrives()) {
        ways.forEach { way ->
            PictureButton(
                onClick = { onPay(way.route) },
                picture = { PayTile(way.company, way.icon, way.hue, size = 56.dp) },
                modifier = Modifier.weight(1f),
            ) { Text(way.label, style = style, maxLines = 1) }
        }
    }
}

/** A logo, or an icon of the app's own on a tile of the same shape. What opens grows out of it. */
@Composable
internal fun PayTile(company: Company?, icon: ImageVector, hue: Hue, size: Dp) {
    val modifier = Modifier.opensNext(logoCorner(size))
    if (company != null) LogoTile(company, modifier, size) else HueAvatar(icon, hue, modifier, size, LogoShape)
}

/** A [picture] to tap, with its [name] under it. */
@Composable
internal fun PictureButton(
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
