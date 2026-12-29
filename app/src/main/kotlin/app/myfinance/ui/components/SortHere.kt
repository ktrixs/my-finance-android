package app.myfinance.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.myfinance.data.Ledger
import app.myfinance.data.LedgerRow
import app.myfinance.insights.Categories
import app.myfinance.insights.Categorizer
import app.myfinance.insights.Category
import app.myfinance.ui.Format
import app.myfinance.ui.TxText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.theme.AppTheme
import java.time.LocalDate

// A payment the app can't tell the category of asks what it was for right where it is listed. One tap on what it most
// likely was files it with all others to the same payee, and the line that says so takes it back.

/** What is asked about a payment that has no category yet. */
@Immutable
data class Ask(
    /** What it was most likely for, the likeliest first. */
    val likely: List<Category>,
    /** Who got it, by name. Null when its message names no one: then the answer goes for this payment alone. */
    val payee: String?,
    /** "Today 21:55". */
    val paidAt: String = "",
)

/** What to ask about [row]; null when it has a category. */
fun Ledger.ask(row: LedgerRow, today: LocalDate): Ask? {
    if (!row.unsorted) return null
    val e = row.entity
    return Ask(
        likely = likely.of(row.inRwf),
        payee = if (row.categorized.matchKey == null) null else TxText.title(row),
        paidAt = Format.shortDayTime(e.occurredAt, e.utcOffsetSeconds, today),
    )
}

/** Where a list of [rows], newest first, asks: at the newest payment to each payee, since one answer files them all. */
fun Ledger.asks(rows: List<LedgerRow>, today: LocalDate): Map<Long, Ask> {
    val asked = HashSet<String>()
    return buildMap {
        for (row in rows) {
            if (!row.unsorted) continue
            val key = row.categorized.matchKey
            if (key == null || asked.add(key)) ask(row, today)?.let { put(row.id, it) }
        }
    }
}

/** A payment that was just filed, and what went along with it. */
@Immutable
data class JustFiled(
    val id: Long,
    val category: Category,
    /** Everything to and from its payee goes there from now on, not only this one. */
    val everyTime: Boolean,
    /** Where it was until then, */
    val from: Category = Categories.OTHER,
    /** and whether that was only because the app couldn't tell. */
    val unsorted: Boolean = true,
    /** How many others that was so far, */
    val others: Int = 0,
    /** and whether all of those were before this one. */
    val before: Boolean = true,
    /** You took it back, so it is about to be asked again. */
    val takenBack: Boolean = false,
) {
    /** What the line under the payment says. */
    val says: String
        get() = when {
            !everyTime -> "Filed, only this one"
            others == 0 -> "Filed, and the next ones too"
            others == 1 -> if (before) "Filed, and the one before too" else "Filed, and the other one too"
            else -> if (before) "Filed, and the $others before too" else "Filed, and the $others others too"
        }

    companion object {
        /**
         * What filing [row] under [category] does. Where it names no one it goes for this one alone, whatever was asked for,
         * and the ones you picked a category for yourself keep that.
         */
        fun of(ledger: Ledger, row: LedgerRow, category: Category, everyTime: Boolean): JustFiled {
            val filed = JustFiled(row.id, category, everyTime = false, from = row.categorized.category, unsorted = row.unsorted)
            val payee = row.categorized.matchKey.takeIf { everyTime }?.let(ledger.people::of) ?: return filed
            val others = ledger.rows.filter {
                it.id != row.id && it.entity.categoryKey == null && it.categorized.matchKey?.let(ledger.people::of) == payee &&
                    Categorizer.fits(category, it.categorized.txn)
            }
            return filed.copy(everyTime = true, others = others.size, before = others.all { it.entity.occurredAt <= row.entity.occurredAt })
        }
    }
}

/** Files payments wherever they are listed. */
@Stable
class Sorting(
    /** Those that were just now, by their ids, for as long as they can be taken back where they are listed. */
    private val filed: State<Map<Long, JustFiled>> = mutableStateOf(emptyMap()),
    val onFile: (TxItem, Category) -> Unit = { _, _ -> },
    /** None of the likely ones: all categories, please. */
    val onMore: (TxItem) -> Unit = {},
    val onUndo: (Long) -> Unit = {},
) {
    /** What became of the payment of [id], if it was just filed. */
    fun filed(id: Long): JustFiled? = filed.value[id]
}

val LocalSorting = staticCompositionLocalOf { Sorting() }

/** A payment in a list, with what is asked about it under it, or what came of that. */
@Composable
fun PaymentRow(item: TxItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val filed = justFiled(item)
    // Its icon changes with the tap, before the list has been read again.
    val category = when {
        filed == null -> item.category
        filed.takenBack -> filed.from
        else -> filed.category
    }
    Column(modifier) {
        TransactionRow(if (category == item.category) item else item.copy(category = category), onClick)
        SortHere(item)
    }
}

@Composable
private fun justFiled(item: TxItem): JustFiled? {
    val sorting = LocalSorting.current
    return remember(sorting, item.id) { derivedStateOf { sorting.filed(item.id) } }.value
}

private enum class Below { NOTHING, ASKED, FILED }

/** Asks what [item] was for, if that is to be asked, and says that it was filed. In a list that starts where its words do. */
@Composable
private fun SortHere(item: TxItem) {
    val sorting = LocalSorting.current
    // Its room changes at once: the list moves what is below it by itself.
    SortHere(item, onMore = { sorting.onMore(item) }, change = snap(), side = ScreenPadding, filedFrom = PageEdge + 58.dp)
}

/** The same where a payment stands by itself. [onMore] shows all categories; without it, what this stands in does. */
@Composable
fun SortHere(
    item: TxItem,
    modifier: Modifier = Modifier,
    onMore: (() -> Unit)? = null,
    change: FiniteAnimationSpec<IntSize> = spring(dampingRatio = 0.9f, stiffness = 500f, visibilityThreshold = IntSize.VisibilityThreshold),
    side: Dp = 0.dp,
    filedFrom: Dp = 0.dp,
) {
    val sorting = LocalSorting.current
    val filed = justFiled(item)
    // What was there stays as it was while it leaves. And the likely ones stay in the order they came in: filing another
    // payment can change what is the likeliest here, just as you are about to tap.
    val last = remember(item.id) { Last() }
    if (last.ask == null) last.ask = item.ask
    filed?.let { last.filed = it }
    if (last.ask == null && last.filed == null) return

    val below = when {
        filed != null && !filed.takenBack -> Below.FILED
        item.ask != null || filed != null -> Below.ASKED
        else -> Below.NOTHING
    }
    AnimatedContent(
        below,
        modifier,
        transitionSpec = { (fadeIn(tween(170, delayMillis = 50)) togetherWith fadeOut(tween(90))).using(SizeTransform(clip = false) { _, _ -> change }) },
        label = "below",
    ) { shown ->
        val ask = last.ask
        val said = last.filed
        when {
            shown == Below.ASKED && ask != null -> SortPills(ask.likely, onPick = { sorting.onFile(item, it) }, onMore = onMore, side = side)
            shown == Below.FILED && said != null -> FiledLine(said, onUndo = { sorting.onUndo(said.id) }, Modifier.padding(start = filedFrom, end = side))
            else -> Spacer(Modifier.fillMaxWidth())
        }
    }
}

private class Last {
    var ask: Ask? = null
    var filed: JustFiled? = null
}

/** The [likely] categories, and behind a button all the others. Always on one line: what has no room there is behind the button too. */
@Composable
fun SortPills(likely: List<Category>, onPick: (Category) -> Unit, onMore: (() -> Unit)?, modifier: Modifier = Modifier, side: Dp = ScreenPadding) {
    Layout(
        content = {
            likely.forEach { category -> LikelyPill(category, onClick = { onPick(category) }) }
            onMore?.let { MorePill(it) }
        },
        modifier = modifier.fillMaxWidth().padding(start = side, end = side, bottom = 6.dp),
    ) { parts, room ->
        val apart = 6.dp.roundToPx()
        val pills = parts.take(likely.size)
        val more = parts.drop(likely.size).map { it.measure(Constraints()) }
        val left = room.maxWidth - more.sumOf { it.width + apart }
        val widths = pills.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        // The likeliest is always there, with its name cut short if need be.
        val fit = pills.indices.lastOrNull { i -> widths.take(i + 1).sum() + apart * i <= left }?.plus(1) ?: 1
        // Where they have to stand close together they do, and else they are a little wider.
        val wider = ((left - apart * (fit - 1) - widths.take(fit).sum()) / fit).coerceIn(0, 6.dp.roundToPx())
        val shown = pills.take(fit).mapIndexed { i, pill -> pill.measure(Constraints.fixedWidth((widths[i] + wider).coerceIn(0, left.coerceAtLeast(0)))) } + more
        layout(room.maxWidth, shown.maxOf { it.height }) {
            var x = 0
            shown.forEach { pill ->
                pill.placeRelative(x, 0)
                x += pill.width + apart
            }
        }
    }
}

/** One tap files it there. In the colour the category has everywhere else. */
@Composable
private fun LikelyPill(category: Category, onClick: () -> Unit) {
    val hue = AppTheme.colors.hue(category.hue)
    Row(
        Modifier
            .pressed("File under ${category.name}", onClick)
            .clip(CircleShape)
            .background(hue.field)
            .padding(start = 8.dp, end = 9.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(categoryIcon(category), contentDescription = null, tint = hue.icon, modifier = Modifier.size(16.dp))
        Text(shortName(category), style = pillText(), color = hue.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Small enough for three of them to stand side by side on most phones. */
@Composable
@ReadOnlyComposable
private fun pillText(): TextStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)

@Composable
private fun MorePill(onClick: () -> Unit) = Box(
    Modifier.pressed("Another category", onClick).clip(CircleShape).background(softColor()).padding(horizontal = 10.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
) {
    // As high as the words beside it, however large those are.
    Text("", style = pillText())
    Icon(AppIcons.Dots, contentDescription = null, modifier = Modifier.size(18.dp))
}

/** A button that [does] something, in words for those who can't see it. A finger has more room than the pill is high. */
@Composable
private fun Modifier.pressed(does: String, onClick: () -> Unit): Modifier {
    val press = remember { MutableInteractionSource() }
    return this
        .semantics { contentDescription = does }
        .clickable(press, indication = null, role = Role.Button, onClick = onClick)
        .padding(vertical = 5.dp)
        .indication(press, Sinks)
}

/** Says what was just filed, and takes it back. */
@Composable
private fun FiledLine(filed: JustFiled, onUndo: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().padding(bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(AppIcons.CheckCircle, contentDescription = null, modifier = Modifier.size(17.dp))
    Text(
        filed.says,
        Modifier.padding(start = 6.dp).weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        "Undo",
        // As high as the pills that were there.
        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onUndo).padding(horizontal = 12.dp, vertical = 15.dp),
        style = pillText(),
    )
}

/** The icon of a payment's category. It gives way to the next one when the payment is filed. */
@Composable
internal fun ChangingAvatar(category: Category) = AnimatedContent(
    category,
    transitionSpec = { (scaleIn(Motion.lively(), initialScale = 0.6f) + fadeIn(tween(120))) togetherWith fadeOut(tween(120)) },
    label = "category",
) { CategoryAvatar(it) }
