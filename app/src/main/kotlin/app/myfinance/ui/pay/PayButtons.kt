package app.myfinance.ui.pay

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.insights.Hue
import app.myfinance.pay.Network
import app.myfinance.pay.PayRoute
import app.myfinance.ui.components.CARD_CORNER
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.LogoShape
import app.myfinance.ui.components.LogoTile
import app.myfinance.ui.components.PictureButton
import app.myfinance.ui.components.linesOf
import app.myfinance.ui.components.logoCorner
import app.myfinance.ui.components.nameLines
import app.myfinance.ui.components.rememberFitting
import app.myfinance.ui.components.roomBeside
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.HueColors

/** One way to pay someone. Its [company]'s logo stands for it, or [icon] where there is none. */
@Immutable
private class Way(val route: PayRoute, val name: String, val label: String, val company: Company?, val icon: ImageVector, val hue: Hue)

/** The four ways to pay someone from MoMo, each with the logo of whose number or account it goes to. [bank] is your own one's. */
@Composable
private fun rememberWays(bank: Company?): List<Way> = remember(bank) {
    listOf(
        Way(PayRoute.MOMO_NUMBER, "MTN", "To MTN", Company.of(Network.MTN), AppIcons.PaperPlane, Hue.YELLOW),
        Way(PayRoute.EKASH_NUMBER, "Airtel", "To Airtel", Company.of(Network.AIRTEL), AppIcons.PaperPlane, Hue.RED),
        Way(PayRoute.MOMO_PAY, "A shop", "To a shop", null, AppIcons.Storefront, Hue.GRAY),
        Way(PayRoute.EKASH_ACCOUNT, "My bank", "To my bank", bank, AppIcons.Bank, Hue.BLUE),
    )
}

/** The ways to pay side by side, for a page that is about something else first. */
@Composable
fun PayButtons(bank: Company?, onPay: (PayRoute) -> Unit, modifier: Modifier = Modifier) {
    val ways = rememberWays(bank)
    val style = rememberFitting(linesOf(ways.map { it.label }), MaterialTheme.typography.labelLarge, roomBeside(ways.size))
    Row(modifier.fillMaxWidth().arrives()) {
        ways.forEach { way ->
            PictureButton(
                onClick = { onPay(way.route) },
                picture = { PayTile(way.company, way.icon, way.hue, size = 56.dp) },
                modifier = Modifier.weight(1f),
            ) { Text(way.label, style = style, textAlign = TextAlign.Center, maxLines = nameLines()) }
        }
    }
}

/** The ways to pay as large tiles, two beside each other, or all in a row where there is room for that. */
@Composable
fun PayTiles(bank: Company?, onPay: (PayRoute) -> Unit, modifier: Modifier = Modifier) {
    val ways = rememberWays(bank)
    BoxWithConstraints(modifier.fillMaxWidth().arrives()) {
        val inOneRow = if (maxWidth < WIDE) 2 else ways.size
        val style = rememberFitting(ways.map { it.name }, MaterialTheme.typography.titleLarge, (maxWidth + TILE_GAP) / inOneRow - TILE_GAP - TILE_EDGE * 2)
        Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
            ways.chunked(inOneRow).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                    row.forEach { way -> WayTile(way, style, onClick = { onPay(way.route) }, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun WayTile(way: Way, style: TextStyle, onClick: () -> Unit, modifier: Modifier) {
    val colors = AppTheme.colors
    val paint = when (way.route) {
        PayRoute.MOMO_NUMBER -> HueColors(colors.momo.paper, colors.momo.ink)
        PayRoute.EKASH_ACCOUNT -> HueColors(colors.bank.paper, colors.bank.ink)
        PayRoute.EKASH_NUMBER -> colors.hue(way.hue)
        else -> HueColors(colors.box, colors.ink)
    }
    val press = remember { MutableInteractionSource() }
    Column(
        modifier
            .indication(press, Sinks)
            .opensNext(CARD_CORNER)
            .clip(WayShape)
            .background(paint.field)
            .clickable(press, indication = null, role = Role.Button, onClickLabel = "Pay", onClick = onClick)
            .heightIn(min = 104.dp)
            .padding(start = TILE_EDGE, end = TILE_EDGE, top = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth()) {
            if (way.company != null) {
                LogoTile(way.company, size = 38.dp)
            } else {
                Box(Modifier.size(38.dp).clip(LogoShape).background(paint.ink), contentAlignment = Alignment.Center) {
                    Icon(way.icon, contentDescription = null, tint = paint.field, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            Icon(AppIcons.ArrowOut, contentDescription = null, tint = paint.ink, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(way.name, style = style, color = paint.ink, maxLines = 1)
    }
}

/** A logo, or an icon of the app's own on a tile of the same shape. What opens grows out of it. */
@Composable
internal fun PayTile(company: Company?, icon: ImageVector, hue: Hue, size: Dp) {
    val modifier = Modifier.opensNext(logoCorner(size))
    if (company != null) LogoTile(company, modifier, size) else HueAvatar(icon, hue, modifier, size, LogoShape)
}

private val TILE_GAP = 8.dp
private val TILE_EDGE = 14.dp
private val WayShape = RoundedCornerShape(CARD_CORNER)

/** From here on there is room for everything of a kind in one row: a phone on its side, or a tablet. */
internal val WIDE = 560.dp
