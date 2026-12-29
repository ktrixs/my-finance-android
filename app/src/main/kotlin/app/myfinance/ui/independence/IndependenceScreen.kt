package app.myfinance.ui.independence

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.IndependenceInputs
import app.myfinance.data.IndependenceRepository
import app.myfinance.data.Money
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.insights.Hue
import app.myfinance.insights.Independence
import app.myfinance.insights.IndependenceEstimate
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingColumn
import app.myfinance.ui.components.Key
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.PercentRuler
import app.myfinance.ui.components.RankBar
import app.myfinance.ui.components.SavingsPathChart
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.WordsAndEnd
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.rememberWidest
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.plan.unsortedWorthSorting
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.unbroken
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val CURRENCY = "RWF"

@HiltViewModel
class IndependenceViewModel @Inject constructor(
    saved: SavedStateHandle,
    repository: IndependenceRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    /** What the sliders were moved to; null until they are, so your real numbers show first. */
    private val share = MutableStateFlow(saved.get<Int>("share")?.takeIf { it > 0 })
    private val growth = MutableStateFlow<Int?>(null)

    val state: StateFlow<IndependenceUiState> =
        combine(repository.inputs, share, growth) { inputs, s, g -> IndependenceStateBuilder.build(inputs, s, g, LocalDate.now()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IndependenceUiState())

    /** Tries another share; null goes back to what you keep now. */
    fun setShare(percent: Int?) {
        share.value = percent
    }

    fun setGrowth(percent: Int) {
        growth.value = percent
    }

    /** Remembers the growth once the slider is let go, so Insights uses it too. */
    fun keepGrowth() {
        val percent = growth.value ?: return
        viewModelScope.launch { settings.setGrowthPercent(percent) }
    }
}

/** What the screen can do. */
data class IndependenceActions(
    val onBack: () -> Unit = {},
    val onShare: (Int?) -> Unit = {},
    val onGrowth: (Int) -> Unit = {},
    val onGrowthDone: () -> Unit = {},
    val onOpenPlan: () -> Unit = {},
    val onOpenSort: () -> Unit = {},
)

@Composable
fun IndependenceScreen(
    onBack: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenSort: () -> Unit,
    viewModel: IndependenceViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    IndependenceContent(
        state,
        IndependenceActions(onBack, viewModel::setShare, viewModel::setGrowth, viewModel::keepGrowth, onOpenPlan, onOpenSort),
    )
}

@Composable
fun IndependenceContent(state: IndependenceUiState, actions: IndependenceActions = IndependenceActions()) {
    val scroll = rememberScrollState()
    Scaffold(
        topBar = { AppTopBar("Live off your savings", onBack = actions.onBack, over = scroll) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ArrivingColumn(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(vertical = 4.dp),
            ready = !state.loading,
        ) {
            val inputs = state.inputs
            val estimate = state.estimate
            if (inputs != null && estimate != null) {
                YearsPart(state, inputs, estimate)
                SlidersCard(state, inputs, estimate, actions, Modifier.padding(horizontal = ScreenPadding).padding(top = 12.dp))
                SharesPart(state, estimate, actions.onShare)
                NumbersPart(state, inputs, estimate, actions.onOpenSort)
            } else if (!state.loading) {
                NoticeCard(
                    "What comes in each month?",
                    "This is worked out from the share of your income you keep, and the app hasn't seen any income yet. " +
                        "Put your take-home pay in the plan, or wait for the alert when your salary arrives.",
                    "Make a plan",
                    actions.onOpenPlan,
                    Modifier.padding(horizontal = ScreenPadding),
                    icon = AppIcons.PiggyBank,
                    hue = Hue.AQUA,
                )
            }
            if (!state.loading) HowPart()
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The answer, and how the savings get there. */
@Composable
private fun YearsPart(state: IndependenceUiState, inputs: IndependenceInputs, estimate: IndependenceEstimate) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val money = { minor: Long -> if (hide) "•••" else Money.format(minor, CURRENCY).unbroken() }
    Column(Modifier.fillMaxWidth().arrives().padding(horizontal = PageEdge)) {
        IndependenceText.notKeeping(inputs.basis)?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
        }
        Text(IndependenceText.label(estimate.percent, inputs.basis), style = MaterialTheme.typography.titleMedium)
        Text(IndependenceText.headline(estimate.years), style = MaterialTheme.typography.displayMedium)
        state.now?.let { now ->
            val compared = if (state.atNow) state.more else estimate
            val later = compared?.let { IndependenceText.yearsLater(it, now) } ?: 0
            Text(
                if (state.atNow) IndependenceText.savingMore(state.more, now) else IndependenceText.versusNow(estimate, now),
                style = MaterialTheme.typography.titleMedium,
                color = if (later < 0) colors.moneyIn else if (later > 0) colors.bad else colors.muted,
            )
        }
        Spacer(Modifier.height(6.dp))
        // Room for three lines whatever it says, so the sliders below don't move while you drag them.
        Text(
            IndependenceText.meaning(estimate, state.atNow, state.today, money),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
            minLines = 3,
        )
        if (estimate.path.size > 1) {
            Spacer(Modifier.height(16.dp))
            SavingsPathChart(
                path = estimate.path,
                goalMinor = estimate.goalMinor,
                reached = estimate.reached,
                currency = CURRENCY,
                yearIn = { IndependenceText.yearIn(state.today, it) },
            )
            Spacer(Modifier.height(10.dp))
            LegendRow(
                listOfNotNull(Key(colors.ink, "Your savings"), Key(colors.faint, "What you put in", dots = true).takeIf { estimate.growthPercent > 0 }),
            )
        }
    }
}

@Composable
private fun SlidersCard(
    state: IndependenceUiState,
    inputs: IndependenceInputs,
    estimate: IndependenceEstimate,
    actions: IndependenceActions,
    modifier: Modifier = Modifier,
) {
    val basis = inputs.basis
    AppCard(modifier.fillMaxWidth()) {
        SliderTitle("You save", "${estimate.percent}%")
        Spacer(Modifier.height(10.dp))
        PercentRuler(estimate.percent, actions.onShare, 1..basis.maxPercent, "Share of what comes in that you save", labelEvery = 5)
        Spacer(Modifier.height(6.dp))
        // Taken from the rounded figures shown, so the two add up to what comes in.
        val living = Money.rough(estimate.livingMinor, CURRENCY)
        val saving = Money.rough(basis.incomeMinor, CURRENCY) - living
        Row {
            Text(
                "Save ${moneyText(saving, CURRENCY)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Live on ${moneyText(living, CURRENCY)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        val kept = basis.keptPercent
        if (kept != null && !state.atNow) {
            Spacer(Modifier.height(6.dp))
            SmallButton("Back to the $kept% you keep now", { actions.onShare(null) })
        }
        if (state.paymentsInTheWay) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Your payments to make take ${moneyText(inputs.paymentsMinor, CURRENCY)} a month, so this share has to wait until one of them ends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = AppTheme.colors.line)
        Spacer(Modifier.height(16.dp))
        SliderTitle("They grow by", "${estimate.growthPercent}% a year")
        Spacer(Modifier.height(10.dp))
        PercentRuler(
            estimate.growthPercent,
            actions.onGrowth,
            0..Independence.MAX_GROWTH_PERCENT,
            "Growth of your savings a year, after inflation",
            labelEvery = 1,
            gap = 30.dp,
            onDone = actions.onGrowthDone,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "After inflation. 5% is a common guess for money invested for decades. Money left on MoMo, in a bank account or in USDT " +
                "hardly grows once prices rise: 0% shows that.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SliderTitle(title: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.headlineSmall)
    }
}

/** How long other shares take: a shorter bar is sooner. */
@Composable
private fun SharesPart(state: IndependenceUiState, estimate: IndependenceEstimate, onShare: (Int?) -> Unit) {
    if (state.shares.isEmpty()) return
    val colors = AppTheme.colors
    PagePart("If you saved", subtitle = "At ${estimate.growthPercent}% growth. Tap one to see it above") {
        val cap = Independence.MAX_YEARS.toDouble()
        val longest = state.shares.maxOf { (it.years ?: cap).coerceAtMost(cap) }.coerceAtLeast(1.0)
        // The bars start and end under each other, whatever is written beside them.
        val names = maxOf(76.dp, rememberWidest(state.shares.map(::shareName), MaterialTheme.typography.titleSmall) + 10.dp)
        val times = maxOf(92.dp, rememberWidest(state.shares.map { IndependenceText.short(it.years) }, MaterialTheme.typography.titleSmall) + 10.dp)
        state.shares.forEach { share ->
            val chosen = share.percent == estimate.percent
            val style = if (chosen) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
            Row(
                Modifier.fillMaxWidth()
                    .clickable(onClickLabel = "Show ${share.percent}%") { onShare(share.percent) }
                    .padding(horizontal = PageEdge, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(shareName(share), style = style, modifier = Modifier.width(names))
                RankBar(
                    ((share.years ?: cap).coerceAtMost(cap) / longest).toFloat(),
                    Modifier.weight(1f),
                    color = if (chosen) colors.ink else colors.chartMuted,
                    height = 10.dp,
                )
                Text(IndependenceText.short(share.years), style = style, textAlign = TextAlign.End, modifier = Modifier.width(times))
            }
        }
    }
}

private fun shareName(share: ShareYears) = "${share.percent}%" + if (share.isNow) " now" else ""

/** Your real numbers, and what they can't know. */
@Composable
private fun NumbersPart(state: IndependenceUiState, inputs: IndependenceInputs, estimate: IndependenceEstimate, onOpenSort: () -> Unit) {
    val basis = inputs.basis
    val usual = basis.usual
    val hide = LocalHideAmounts.current
    val money = { minor: Long -> if (hide) "•••" else Money.format(minor, CURRENCY).unbroken() }
    PartOnPage(
        "Your numbers",
        subtitle = when {
            usual == null -> "From your plan, until there is a full month to go on"
            usual.months.size == 1 -> "From ${IndependenceText.months(usual.months)}, the only full month so far"
            else -> "An average month, from ${IndependenceText.months(usual.months)}"
        },
    ) {
        val comesIn = Money.rough(basis.incomeMinor, CURRENCY)
        NumberLine("Comes in", comesIn, note = if (basis.incomeFromPlan && usual != null) "The salary in your plan: your alerts show less" else null)
        if (usual != null) {
            val goesOut = Money.rough(usual.spentMinor, CURRENCY)
            NumberLine(
                "Goes out",
                goesOut,
                note = usual.binanceSpentMinor.takeIf { it > 0 }?.let { "${roughMoneyText(it, CURRENCY)} of it from Binance" },
            )
            // From the rounded figures above, so the lines add up.
            val stays = comesIn - goesOut
            NumberLine(
                if (stays < 0) "Short by" else "You keep" + (basis.keptPercent?.let { " ($it%)" } ?: ""),
                if (stays < 0) -stays else stays,
                note = usual.savedMinor.takeIf { it > 0 }?.let { "Your savings grew by ${roughMoneyText(it, CURRENCY)}" },
                strong = true,
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = AppTheme.colors.line)
        NumberLine("You have now", basis.haveMinor, note = "Everything in your total on Home")
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
            WordsAndEnd(end = { Text(if (hide) "•••" else Money.about(estimate.goalMinor, CURRENCY), style = MaterialTheme.typography.titleSmall) }) {
                Text("The goal", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "25 years of ${roughMoneyText(estimate.livingMinor, CURRENCY)} a month",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        RankBar((estimate.haveMinor.toDouble() / estimate.goalMinor.coerceAtLeast(1)).toFloat(), height = 12.dp, track = true)
        Spacer(Modifier.height(6.dp))
        Text(
            "You have ${IndependenceText.progress(estimate.haveMinor, estimate.goalMinor)} of it",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IndependenceText.payments(inputs, money)?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (usual != null && unsortedWorthSorting(usual.unsortedMinor, usual.spentMinor)) {
            Spacer(Modifier.height(12.dp))
            Text(
                "About ${roughMoneyText(usual.unsortedMinor, CURRENCY)} a month of what goes out was never sorted. If some of it was money moved to your own " +
                    "accounts or Binance, more is left than this says.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            SmallButton("Sort spending", onOpenSort)
        }
    }
}

@Composable
private fun NumberLine(label: String, minor: Long, note: String? = null, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        WordsAndEnd(end = { AmountText(minor, CURRENCY, style = MaterialTheme.typography.titleSmall, tabular = true, currencyScale = 0.72f) }) {
            Text(label, style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Where the numbers come from, and how far to trust them. */
@Composable
private fun HowPart() {
    PartOnPage("How it works") {
        val style = MaterialTheme.typography.bodyMedium
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text(
            "This is the 4% rule. In 1994 William Bengen tested every 30-year stretch of US market history since 1926: taking 4% of your savings " +
                "in the first year, and the same again each year with inflation, never ran out. So the goal is 25 times what you spend in a year.",
            style = style,
            color = color,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "n = ln(1 + r(1 − s) ÷ (4% × s)) ÷ ln(1 + r)",
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(AppTheme.colors.box).padding(horizontal = 12.dp, vertical = 14.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "n is the years, s the share you save and r the growth. That is from nothing: the app also counts what you already have.",
            style = style,
            color = color,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Take it as a rough guide, not a promise or advice. The growth is a guess, and your pay and spending will change. " +
                "4% can be too much if you stop working young, or invest outside the US.",
            style = style,
            color = color,
        )
    }
}

/** A part of the page that is all words and figures, with none that goes from side to side. */
@Composable
private fun PartOnPage(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) =
    PagePart(title, subtitle = subtitle) { Column(Modifier.padding(horizontal = PageEdge), content = content) }
