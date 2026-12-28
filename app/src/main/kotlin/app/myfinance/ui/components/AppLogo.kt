package app.myfinance.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.START_LOGO
import app.myfinance.ui.theme.AppTheme

/** The app's logo as it is on its icon: an M of three zigzag bands, in the colours of three notes, on a tile of ink. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier, behind: (band: Int) -> Float = { 0f }) {
    Spacer(modifier.size(size).clip(TileShape).background(AppTheme.colors.app.paper).drawBehind { drawLogo(this.size.toRect(), behind) })
}

/** What the app shows until it knows its first page: still the screen it started with. */
@Composable
fun StartScreen() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppLogo(START_LOGO) }

/** For a first page that has no logo: from the middle it goes towards you, while the page comes in under it. */
@Composable
fun StartLogoLeaves() {
    val start = LocalAppStart.current ?: return
    if (start.over) return
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AppLogo(
            START_LOGO,
            Modifier.graphicsLayer {
                alpha = (1f - 1.6f * start.gone).coerceIn(0f, 1f)
                scaleX = 1f + 0.25f * start.gone
                scaleY = scaleX
            },
        )
    }
}

/** The M of the logo as it stands on this [tile]. [behind] is how far a band hangs below its place, in tiles. */
fun DrawScope.drawLogo(tile: Rect, behind: (band: Int) -> Float = { 0f }) = withTransform({
    translate(tile.left, tile.top)
    scale(tile.width, tile.height, pivot = Offset.Zero)
}) {
    LogoColors.forEachIndexed { i, color -> translate(top = i * BAND_STEP / TILE + behind(i)) { drawPath(Band, color) } }
}

private val LogoColors = listOf(Color(0xFFFFD233), Color(0xFFAFD6FF), Color(0xFFFFB8DA))

/** Of the icon's 108 units a phone shows the 72 in the middle, which are the tile. */
private const val TILE = 72f
private const val TILE_FROM = 18f
private const val BAND_STEP = 11.2f

/** The first band of the M on a tile of 1 by 1. The numbers are those of drawable/ic_launcher_foreground.xml. */
private val Band = Path().apply {
    listOf(30f to 45.3f, 42f to 31.8f, 54f to 45.3f, 66f to 31.8f, 78f to 45.3f, 78f to 53.8f, 66f to 40.3f, 54f to 53.8f, 42f to 40.3f, 30f to 53.8f)
        .map { (x, y) -> (x - TILE_FROM) / TILE to (y - TILE_FROM) / TILE }
        .forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
    close()
}
