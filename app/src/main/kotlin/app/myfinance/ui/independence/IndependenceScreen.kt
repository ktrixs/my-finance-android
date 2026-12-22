package app.myfinance.ui.independence

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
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
import app.myfinance.insights.Independence
import app.myfinance.insights.IndependenceEstimate
import app.myfinance.ui.components.AmountText
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.DeltaChip
import app.myfinance.ui.components.LegendRow
import app.myfinance.ui.components.LocalHideAmounts
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.RankBar
import app.myfinance.ui.components.SavingsPathChart
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SectionHeader
import app.myfinance.ui.components.moneyText
import app.myfinance.ui.components.roughMoneyText
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.plan.unsortedWorthSorting
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToInt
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
    Scaffold(
        topBar = { AppTopBar("Live off your savings", onBack = actions.onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            val inputs = state.inputs
            val estimate = state.estimate
            if (inputs != null && estimate != null) {
                YearsCard(state, inputs, estimate)
                SlidersCard(state, inputs, estimate, actions)
                SharesCard(state, estimate, actions.onShare)
                NumbersCard(state, inputs, estimate, actions.onOpenSort)
            } else if (!state.loading) {
                NoticeCard(
                    "What comes in each month?",
                    "This is worked out from the share of your income you keep, and the app hasn't seen any income yet. " +
                        "Put your take-home pay in the plan, or wait for the alert when your salary arrives.",
                    "Make a plan",
                    actions.onOpenPlan,
                    icon = AppIcons.Savings,
                )
            }
            if (!state.loading) HowCard()
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The answer, and how the savings get there. */
@Composable
private fun YearsCard(state: IndependenceUiState, inputs: IndependenceInputs, estimate: IndependenceEstimate) {
    val colors = AppTheme.colors
    val hide = LocalHideAmounts.current
    val money = { minor: Long -> if (hide) "•••" else Money.format(minor, CURRENCY) }
    AppCard(Modifier.fillMaxWidth()) {
        IndependenceText.notKeeping(inputs.basis)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(14.dp))
        }
        Text(
            IndependenceText.label(estimate.percent, inputs.basis),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(IndependenceText.headline(estimate.years), style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(4.dp))
        // Room for three lines whatever it says, so the sliders below don't move while you drag them.
        Text(
            IndependenceText.meaning(estimate, state.atNow, state.today, money),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = 3,
        )
        state.now?.let { now ->
            Spacer(Modifier.height(10.dp))
            val compared = if (state.atNow) state.more else estimate
            val later = compared?.let { IndependenceText.yearsLater(it, now) } ?: 0
            DeltaChip(
                // Only the direction counts here: down is fewer years, which is the good way.
                percent = later.coerceIn(-1, 1) * 10,
                text = if (state.atNow) IndependenceText.savingMore(state.more, now) else IndependenceText.versusNow(estimate, now),
                upIsGood = false,
            )
        }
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
            LegendRow(listOfNotNull(colors.chart to "Your savings", (colors.chartMuted to "What you put in").takeIf { estimate.growthPercent > 0 }))
        }
    }
}

@Composable
private fun SlidersCard(state: IndependenceUiState, inputs: IndependenceInputs, estimate: IndependenceEstimate, actions: IndependenceActions) {
    val basis = inputs.basis
    AppCard(Modifier.fillMaxWidth()) {
        SliderTitle("You save", "${estimate.percent}%")
        Slider(
            value = estimate.percent.toFloat(),
            onValueChange = { actions.onShare(it.roundToInt()) },
            valueRange = 1f..basis.maxPercent.toFloat(),
            modifier = Modifier.semantics {
                contentDescription = "Share of what comes in that you save"
                stateDescription = "${estimate.percent}%"
            },
        )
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
            TextButton(onClick = { actions.onShare(null) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text("Back to the $kept% you keep now")
            }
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
        HorizontalDivider(color = AppTheme.colors.grid)
        Spacer(Modifier.height(16.dp))
        SliderTitle("They grow by", "${estimate.growthPercent}% a year")
        Slider(
            value = estimate.growthPercent.toFloat(),
            onValueChange = { actions.onGrowth(it.roundToInt()) },
            onValueChangeFinished = actions.onGrowthDone,
            valueRange = 0f..Independence.MAX_GROWTH_PERCENT.toFloat(),
            modifier = Modifier.semantics {
                contentDescription = "Growth of your savings a year, after inflation"
                stateDescription = "${estimate.growthPercent}%"
            },
        )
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
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

/** How long other shares take: a shorter bar is sooner. */
@Composable
private fun SharesCard(state: IndependenceUiState, estimate: IndependenceEstimate, onShare: (Int?) -> Unit) {
    if (state.shares.isEmpty()) return
    val colors = AppTheme.colors
    AppCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 16.dp)) {
        SectionHeader(
            "If you saved",
            Modifier.padding(horizontal = 20.dp),
            subtitle = "At ${estimate.growthPercent}% growth. Tap one to see it above",
        )
        Spacer(Modifier.height(6.dp))
        val cap = Independence.MAX_YEARS.toDouble()
        val longest = state.shares.maxOf { (it.years ?: cap).coerceAtMost(cap) }.coerceAtLeast(1.0)
        state.shares.forEach { share ->
            val chosen = share.percent == estimate.percent
            val weight = if (chosen) FontWeight.SemiBold else FontWeight.Normal
            Row(
                Modifier.fillMaxWidth()
                    .clickable(onClickLabel = "Show ${share.percent}%") { onShare(share.percent) }
                    .padding(horizontal = 20.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${share.percent}%" + if (share.isNow) " now" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = weight,
                    modifier = Modifier.width(72.dp),
                )
                RankBar(
                    ((share.years ?: cap).coerceAtMost(cap) / longest).toFloat(),
                    Modifier.weight(1f),
                    color = if (chosen) colors.chart else colors.chartMuted,
                    height = 8.dp,
                )
                Text(
                    IndependenceText.short(share.years),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = weight,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(88.dp),
                )
            }
        }
    }
}

/** Your real numbers, and what they can't know. */
@Composable
private fun NumbersCard(state: IndependenceUiState, inputs: IndependenceInputs, estimate: IndependenceEstimate, onOpenSort: () -> Unit) {
    val basis = inputs.basis
    val usual = basis.usual
    val hide = LocalHideAmounts.current
    val money = { minor: Long -> if (hide) "•••" else Money.format(minor, CURRENCY) }
    AppCard(Modifier.fillMaxWidth()) {
        SectionHeader(
            "Your numbers",
            subtitle = if (usual != null) "A usual month, from ${IndependenceText.months(usual.months)}" else "From your plan, until there is a full month to go on",
        )
        Spacer(Modifier.height(10.dp))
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
                note = usual.savedMinor.takeIf { it > 0 }?.let { "${roughMoneyText(it, CURRENCY)} went to Savings & crypto" },
                strong = true,
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = AppTheme.colors.grid)
        NumberLine("You have now", basis.haveMinor, note = "Everything in your total on Home")
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("The goal", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "25 years of ${roughMoneyText(estimate.livingMinor, CURRENCY)} a month",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(if (hide) "•••" else Money.about(estimate.goalMinor, CURRENCY), style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(6.dp))
        RankBar((estimate.haveMinor.toDouble() / estimate.goalMinor.coerceAtLeast(1)).toFloat(), height = 8.dp, track = true)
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
            TextButton(onClick = onOpenSort, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Sort spending") }
        }
    }
}

@Composable
private fun NumberLine(label: String, minor: Long, note: String? = null, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(label, style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        AmountText(minor, CURRENCY, style = MaterialTheme.typography.titleSmall, tabular = true, currencyScale = 0.72f)
    }
}

/** Where the numbers come from, and how far to trust them. */
@Composable
private fun HowCard() {
    AppCard(Modifier.fillMaxWidth()) {
        SectionHeader("How it works")
        Spacer(Modifier.height(8.dp))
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
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 12.dp),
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
