package app.myfinance.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.myfinance.BuildConfig
import app.myfinance.R
import app.myfinance.parser.Wallet
import app.myfinance.pay.Network

/**
 * A company whose own logo stands for an account or a network. The logos belong to those companies: they only say
 * whose account or number something is, always beside its name, and never stand for the app itself. A build with
 * -PnoLogos has none of them (see the README), and shows the app's own icons in their place.
 */
enum class Company(@param:DrawableRes internal val logo: Int, internal val ground: Color, internal val rim: Color, internal val share: Float) {
    MOMO(unlessLeftOut { R.drawable.logo_momo }, Color(0xFF004F71), ON_DARK, 1f),
    IM_BANK(unlessLeftOut { R.drawable.logo_im }, Color.White, ON_WHITE, 0.8f),
    MOKASH(unlessLeftOut { R.drawable.logo_mokash }, Color.White, ON_WHITE, 0.8f),
    BINANCE(unlessLeftOut { R.drawable.logo_binance }, Color(0xFF181A20), ON_DARK, 0.6f),
    AIRTEL(unlessLeftOut { R.drawable.logo_airtel }, Color(0xFFE40000), ON_DARK, 0.64f),
    ;

    companion object {
        /** Whose logo stands for [wallet]; none for the overdraft, which is part of MoMo, nor in a build without logos. */
        fun of(wallet: Wallet): Company? = if (!BuildConfig.COMPANY_LOGOS) null else when (wallet) {
            Wallet.MOMO -> MOMO
            Wallet.IM_BANK -> IM_BANK
            Wallet.MOKASH -> MOKASH
            Wallet.BINANCE -> BINANCE
            Wallet.MOMO_ADVANCE -> null
        }

        /** Whose logo stands for numbers on [network]. */
        fun of(network: Network): Company? = if (!BuildConfig.COMPANY_LOGOS) null else when (network) {
            Network.MTN -> MOMO
            Network.AIRTEL -> AIRTEL
        }
    }
}

/** Nothing refers to the logos in a build without them, so that R8 leaves them out of it altogether. */
private inline fun unlessLeftOut(logo: () -> Int): Int = if (BuildConfig.COMPANY_LOGOS) logo() else 0

/** How round the corners of a logo's tile are, in percent of its size, like an app's icon. */
private const val CORNER = 28
val LogoShape = RoundedCornerShape(percent = CORNER)

/** The same, for a tile of [size]. */
fun logoCorner(size: Dp): Dp = size * (CORNER / 100f)

/** A company's logo on its own colour. What it stands for is written beside it, so it isn't read out. */
@Composable
fun LogoTile(company: Company, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size).clip(LogoShape).background(company.ground), contentAlignment = Alignment.Center) {
        Image(painterResource(company.logo), contentDescription = null, modifier = Modifier.size(size * company.share))
        // Over the logo, so that a tile of the card's own colour still has an edge.
        Box(Modifier.fillMaxSize().border(1.dp, company.rim, LogoShape))
    }
}

/** What stands for an account: its company's logo, or the app's icon for it where there is none. */
@Composable
fun WalletMark(type: Wallet, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val company = Company.of(type)
    if (company != null) LogoTile(company, modifier, size) else HueAvatar(walletIcon(type), walletHue(type), modifier, size)
}

/** The line around a logo's tile, on white and on the companies' dark colours. */
private val ON_WHITE = Color.Black.copy(alpha = 0.10f)
private val ON_DARK = Color.White.copy(alpha = 0.16f)
