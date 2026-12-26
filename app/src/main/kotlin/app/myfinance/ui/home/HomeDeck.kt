package app.myfinance.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import app.myfinance.parser.Wallet
import app.myfinance.ui.components.Company
import app.myfinance.ui.components.LogoTile
import app.myfinance.ui.components.RollingAmount
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.Sparkline
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.moneyWords
import app.myfinance.ui.components.walletIcon
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.motion.shines
import app.myfinance.ui.theme.AppColors
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.CardColors
import app.myfinance.ui.theme.TabularNumbers
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * The cards along the top of Home: everything you have on the first one, then a card for each account. A swipe turns
 * to the next, whose edge already shows, and what is under the deck belongs to the card in front. In a wide window the
 * cards are as wide as on a phone, with the one in front at the left.
 */
@Composable
internal fun HomeDeck(state: HomeUiState, deck: PagerState, onOpen: (WalletCardUi) -> Unit, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val spare = (window - ScreenPadding * 2 - WIDEST).coerceAtLeast(0.dp)
    Column(modifier) {
        HorizontalPager(
            deck,
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding + spare),
            pageSpacing = 12.dp,
            // The pager counts accounts that have just been read while this still has the state from before them.
            key = { page -> if (page == 0) TOTAL else state.accounts.getOrNull(page - 1)?.card?.id ?: "card $page" },
        ) { page ->
            // How far this card is turned away: 0 in front, 1 a card further to the left, -1 to the right.
            val turned = { deck.currentPage - page + deck.currentPageOffsetFraction }
            val account = state.accounts.getOrNull(page - 1)
            if (account == null) {
                Face(colors.hero, turned, Modifier.shines(once = !state.loading)) { TotalFace(state) }
            } else {
                Face(cardColors(account.card.type, colors), turned, onClick = { onOpen(account.card) }, opens = account.card.action != CardAction.NONE) {
                    AccountFace(account)
                }
            }
        }
        Dots(state.accounts.size + 1, at = { deck.currentPage + deck.currentPageOffsetFraction }, state.accounts.getOrNull(deck.currentPage - 1)?.card?.name ?: "Total")
    }
}

private fun cardColors(type: Wallet, colors: AppColors): CardColors = when (type) {
    Wallet.IM_BANK -> colors.bankCard
    Wallet.BINANCE -> colors.binanceCard
    Wallet.MOKASH -> colors.mokashCard
    Wallet.MOMO, Wallet.MOMO_ADVANCE -> colors.momoCard
}

/**
 * A card with its colours and its light. While it is swiped it turns away a little, as a card in a hand does, and
 * light runs over it. All of that happens in its layer: nothing on it is laid out again.
 */
@Composable
private fun Face(
    colors: CardColors,
    turned: () -> Float,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    opens: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            .height(deckHeight())
            .graphicsLayer {
                val away = turned().coerceIn(-1f, 1f)
                rotationY = -TURN * away
                // Seen from as far away as the card is wide, on every screen (the camera counts in 72 pixels).
                cameraDistance = size.width / 72f
                val scale = 1f - SHRINK * abs(away)
                scaleX = scale
                scaleY = scale
            }
            .then(if (onClick != null) Modifier.indication(press, Sinks) else Modifier)
            .then(if (opens) Modifier.opensNext(CORNER) else Modifier)
            .clip(RoundedCornerShape(CORNER))
            .drawWithCache {
                val fill = Brush.linearGradient(listOf(colors.start, colors.end), end = Offset(size.width, size.height))
                val line = 1.dp.toPx()
                val rim = Size(size.width - line, size.height - line)
                onDrawWithContent {
                    drawRect(fill)
                    // Two large soft discs, so that the cards are more than a plain colour.
                    drawCircle(Color.White, size.height * 0.62f, Offset(size.width * 0.94f, size.height * 0.04f), alpha = 0.045f)
                    drawCircle(Color.White, size.height * 0.40f, Offset(size.width * 0.99f, size.height * 0.10f), alpha = 0.05f)
                    drawContent()
                    val away = turned()
                    val light = if (abs(away) < 1f) sin(PI * abs(away)).toFloat() else 0f
                    if (light > 0f) {
                        val middle = size.width * (0.5f - 1.1f * away)
                        val half = size.width * 0.26f
                        drawRect(
                            Brush.linearGradient(
                                0f to Color.Transparent,
                                0.5f to Color.White.copy(alpha = 0.2f * light),
                                1f to Color.Transparent,
                                start = Offset(middle - half, 0f),
                                end = Offset(middle + half, half * 0.7f),
                            ),
                        )
                    }
                    drawRoundRect(Color.White, Offset(line / 2, line / 2), rim, CornerRadius(CORNER.toPx() - line / 2), Stroke(line), alpha = 0.07f)
                }
            }
            .then(modifier)
            .then(if (onClick != null) Modifier.clickable(press, indication = null, onClick = onClick) else Modifier)
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        content = content,
    )
}

/** Everything you have, with its last 30 days, and what came in and went out this month. */
@Composable
private fun ColumnScope.TotalFace(state: HomeUiState) {
    FaceTop("Total balance") { FaceIcon(AppIcons.AccountBalanceWallet) }
    FaceAmount(state.totalMinor, "RWF", waiting = state.loading)
    FaceNote(state.totalNote)
    // While the figures are being read the card already has its size, so nothing below it jumps.
    FaceTrend(if (state.loading) emptyList() else state.trend)
    val nothing = if (state.loading) null else 0L
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowPill("In this month", state.summary?.incomeMinor ?: nothing, AppIcons.ArrowDownward, Modifier.weight(1f))
        FlowPill("Out this month", state.summary?.spentMinor?.unaryMinus() ?: nothing, AppIcons.ArrowUpward, Modifier.weight(1f))
    }
}

/** One account: what it holds, how fresh that is, its share of your money and its own last 30 days. */
@Composable
private fun ColumnScope.AccountFace(account: AccountUi) {
    val card = account.card
    FaceTop(card.name, card.sharePercent?.let { "${shareText(it)} of your money" }) {
        val company = Company.of(card.type)
        if (company != null) LogoTile(company, size = TOP) else FaceIcon(walletIcon(card.type))
    }
    if (card.headline != null) FaceWords(card.headline) else FaceAmount(card.amountMinor, card.currency, counts = false)
    FaceNote(card.freshness ?: card.note)
    FaceTrend(account.trend)
    val overdraft = account.overdraft
    when {
        overdraft != null -> FaceFooter("Overdraft", overdraftText(overdraft))
        card.type == Wallet.BINANCE -> FaceFooter(card.rwfMinor?.let { "About " + moneyText(it, "RWF") } ?: "No USDT rate yet", "Open", opens = true)
        card.action == CardAction.CONNECT_BANK -> FaceFooter("Settings", "Open", opens = true)
    }
}

/** "Nothing owed", or "5,000 RWF owed". */
@Composable
private fun overdraftText(card: WalletCardUi): String =
    card.headline ?: card.amountMinor?.let { moneyText(abs(it), card.currency) + " owed" } ?: ""

/** What the card is about, with its [mark] in front: the account's logo, or an icon. */
@Composable
private fun FaceTop(title: String, share: String? = null, mark: @Composable () -> Unit) {
    val colors = AppTheme.colors
    Row(Modifier.heightIn(min = TOP), verticalAlignment = Alignment.CenterVertically) {
        mark()
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onHero, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (share != null) {
            Text(
                share,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onHeroMuted,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 10.dp),
            )
        }
    }
}

@Composable
private fun FaceIcon(icon: ImageVector) {
    Box(Modifier.size(TOP).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = AppTheme.colors.onHero, modifier = Modifier.size(18.dp))
    }
}

/** The card's figure, as large on every card. A dash stands for one that no message has stated yet. */
@Composable
private fun FaceAmount(minor: Long?, currency: String, waiting: Boolean = false, counts: Boolean = true) {
    val style = MaterialTheme.typography.displayMedium
    val at = Modifier.padding(top = 6.dp)
    if (minor != null || waiting) {
        RollingAmount(minor, currency, at, style = style, color = AppTheme.colors.onHero, currencyScale = 0.42f, counts = counts)
    } else {
        Text("—", at, style = style, color = AppTheme.colors.onHero)
    }
}

/** What an account says where its figure would be: "Not connected". */
@Composable
private fun FaceWords(text: String) {
    val line = with(LocalDensity.current) { MaterialTheme.typography.displayMedium.lineHeight.toDp() }
    Box(Modifier.padding(top = 6.dp).height(line), contentAlignment = Alignment.CenterStart) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = AppTheme.colors.onHero, maxLines = 1)
    }
}

@Composable
private fun FaceNote(text: String) =
    Text(moneyWords(text), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.onHeroMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The last 30 days take what room the rest of the card leaves. */
@Composable
private fun ColumnScope.FaceTrend(trend: List<Long?>) {
    val place = Modifier.weight(1f).padding(top = 6.dp, bottom = 8.dp)
    if (trend.count { it != null } >= 2) Sparkline(trend, Color.White, place) else Spacer(place)
}

/** One more fact along the bottom of the card, or what a tap on the card opens. */
@Composable
private fun FaceFooter(text: String, value: String, opens: Boolean = false) {
    val colors = AppTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PILL).padding(start = 14.dp, end = if (opens) 8.dp else 14.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = colors.onHeroMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall.merge(TabularNumbers), color = colors.onHero, maxLines = 1)
        if (opens) Icon(AppIcons.ChevronRight, contentDescription = null, tint = colors.onHero, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun FlowPill(label: String, minor: Long?, icon: ImageVector, modifier: Modifier) {
    val colors = AppTheme.colors
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(PILL).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onHero, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onHeroMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(8.sp, 11.sp, 0.5.sp),
            )
            RollingAmount(minor, "RWF", style = MaterialTheme.typography.titleSmall.merge(TabularNumbers), color = colors.onHero, signed = true, currencyScale = 0.7f)
        }
    }
}

/** A dot for each card. The one in front is drawn out, and hands that over to the next while you swipe. */
@Composable
private fun Dots(count: Int, at: () -> Float, front: String) {
    if (count < 2) return
    val scheme = MaterialTheme.colorScheme
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(DOTS)
            .semantics { contentDescription = "$front in front. Swipe for the other accounts." }
            .drawBehind {
                val dot = 6.dp.toPx()
                val gap = 7.dp.toPx()
                val more = 14.dp.toPx()
                var left = (size.width - (dot * count + gap * (count - 1) + more)) / 2
                for (i in 0 until count) {
                    val front = (1f - abs(i - at())).coerceIn(0f, 1f)
                    val width = dot + more * front
                    drawRoundRect(lerp(scheme.outline, scheme.onSurface, front), Offset(left, (size.height - dot) / 2), Size(width, dot), CornerRadius(dot / 2), alpha = lerp(0.55f, 1f, front))
                    left += width + gap
                }
            },
    )
}

/** Room for all that stands on a card at the text size set on the phone. The same for every card, so none of them jumps. */
@Composable
private fun deckHeight(): Dp {
    val type = MaterialTheme.typography
    return with(LocalDensity.current) {
        val words = type.displayMedium.lineHeight.toDp() + type.bodySmall.lineHeight.toDp() + type.titleSmall.lineHeight.toDp() + type.labelSmall.lineHeight.toDp()
        maxOf(TOP, type.titleSmall.lineHeight.toDp()) + words + 104.dp
    }
}

internal fun shareText(percent: Int) = if (percent < 1) "under 1%" else "$percent%"

private const val TOTAL = "total"
private const val TURN = 11f
private const val SHRINK = 0.04f
private val CORNER = 28.dp
private val WIDEST = 420.dp
private val TOP = 30.dp
private val DOTS = 22.dp

/** A little darker than the card, so that small words on it are as easy to read as the large ones. */
private val PILL = Color.Black.copy(alpha = 0.17f)
