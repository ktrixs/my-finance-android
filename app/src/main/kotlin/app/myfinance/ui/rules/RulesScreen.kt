package app.myfinance.ui.rules

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.data.AnalyticsRepository
import app.myfinance.data.Ledger
import app.myfinance.data.db.CategoryRuleEntity
import app.myfinance.insights.Categories
import app.myfinance.insights.Category
import app.myfinance.insights.CategorySource
import app.myfinance.insights.CategoryType
import app.myfinance.insights.MatchKeys
import app.myfinance.insights.PersonNames
import app.myfinance.insights.ShopNames
import app.myfinance.parser.Direction
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.CircleIconButton
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.RowName
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.unbroken
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A rule and how many transactions it files. */
data class RuleUi(
    val rule: CategoryRuleEntity,
    val category: Category,
    val count: Int,
    /** It is about everything with someone you lend to. */
    val person: Boolean = false,
    val name: String = rule.label,
    /** A shop's MoMoPay code, when there is a rule for another one of the same name. */
    val code: String? = null,
)

data class RulesUiState(val loading: Boolean = true, val rules: List<RuleUi> = emptyList())

object RulesStateBuilder {
    fun build(rules: List<CategoryRuleEntity>, ledger: Ledger): RulesUiState {
        val counts = ledger.rows.map { it.categorized }.filter { it.source == CategorySource.RULE && it.matchKey != null }
            .groupingBy { ledger.people.of(it.matchKey!!) to it.category }.eachCount()
        // Those from when each till of a shop had a rule of its own have its code in their label.
        val names = rules.associate { it.matchKey to if (it.matchKey.startsWith("n:")) ShopNames.withoutCode(it.label) else it.label }
        val codes = ShopNames.codesOfNamesakes(names)
        return RulesUiState(
            loading = false,
            rules = rules.mapNotNull { rule ->
                val category = Categories.byKey(rule.categoryKey) ?: return@mapNotNull null
                val person = PersonNames.nameOfRule(rule.matchKey)
                val count = if (person != null) {
                    ledger.rows.count {
                        it.categorized.source == CategorySource.RULE && it.categorized.category == category &&
                            PersonNames.same(person, it.entity.counterparty)
                    }
                } else {
                    counts[ledger.people.of(MatchKeys.withoutCode(rule.matchKey)) to category] ?: 0
                }
                RuleUi(rule, category, count, person = person != null, name = names.getValue(rule.matchKey), code = codes[rule.matchKey])
            },
        )
    }
}

@HiltViewModel
class RulesViewModel @Inject constructor(private val analytics: AnalyticsRepository) : ViewModel() {
    val state: StateFlow<RulesUiState> = combine(analytics.rules, analytics.ledger.filterNotNull(), RulesStateBuilder::build)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RulesUiState())

    fun change(rule: CategoryRuleEntity, category: Category) {
        viewModelScope.launch { analytics.addRule(rule.matchKey, rule.label, category.key, rule.createdAt) }
    }

    fun remove(rule: CategoryRuleEntity) {
        viewModelScope.launch { analytics.removeRule(rule.matchKey) }
    }

    fun restore(rule: CategoryRuleEntity) {
        viewModelScope.launch { analytics.addRule(rule.matchKey, rule.label, rule.categoryKey, rule.createdAt) }
    }
}

@Composable
fun RulesScreen(onBack: () -> Unit, viewModel: RulesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    RulesContent(state, onBack, viewModel::change, viewModel::remove, viewModel::restore)
}

@Composable
fun RulesContent(
    state: RulesUiState,
    onBack: () -> Unit = {},
    onChange: (CategoryRuleEntity, Category) -> Unit = { _, _ -> },
    onRemove: (CategoryRuleEntity) -> Unit = {},
    onRestore: (CategoryRuleEntity) -> Unit = {},
) {
    val list = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<RuleUi?>(null) }
    Scaffold(
        topBar = { AppTopBar("Category rules", onBack = onBack, over = list) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = !state.loading,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            gap = 0.dp,
        ) {
            item("intro") {
                Text(
                    "When you change a transaction's category and keep \"Every payment\" on, the app remembers it here. " +
                        "Tap a rule to change it.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppTheme.colors.muted,
                    modifier = Modifier.arrives().padding(horizontal = PageEdge).padding(bottom = 12.dp),
                )
            }
            if (!state.loading && state.rules.isEmpty()) {
                item("empty") { EmptyState(AppIcons.Tag, "No rules yet", "Change a transaction's category and the app makes one.") }
            }
            items(state.rules, key = { it.rule.matchKey }) { rule ->
                RuleRow(
                    rule,
                    onChange = { editing = rule },
                    onRemove = {
                        onRemove(rule.rule)
                        scope.launch {
                            val result = snackbar.showSnackbar("Rule for ${rule.name} removed", actionLabel = "Undo", withDismissAction = true)
                            if (result == SnackbarResult.ActionPerformed) onRestore(rule.rule)
                        }
                    },
                    Modifier.animateItem(),
                )
            }
        }
    }

    editing?.let { rule ->
        CategoryPickerSheet(
            current = rule.category,
            direction = if (rule.category.type == CategoryType.INCOME) Direction.CREDIT else Direction.DEBIT,
            payee = rule.name,
            forceEveryTime = true,
            onPick = { category, _ ->
                editing = null
                onChange(rule.rule, category)
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun RuleRow(rule: RuleUi, onChange: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().arrives()
            .clickable(onClickLabel = "Change the category", onClick = onChange)
            .padding(start = PageEdge, end = ScreenPadding, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(rule.category)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            RowName(rule.name)
            Text(
                listOfNotNull(
                    rule.code?.let { "Code $it" },
                    rule.category.name,
                    "to and from them".takeIf { rule.person },
                    (if (rule.count == 1) "1 transaction" else "${rule.count} transactions").unbroken(),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.muted,
            )
        }
        Spacer(Modifier.width(8.dp))
        CircleIconButton(AppIcons.Trash, "Remove rule for ${rule.name}", onRemove)
    }
}
