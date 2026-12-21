package app.myfinance.ui.rules

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import app.myfinance.insights.PersonNames
import app.myfinance.parser.Direction
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.CategoryAvatar
import app.myfinance.ui.components.CategoryPickerSheet
import app.myfinance.ui.components.EmptyState
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** "Everything to this payee is that category", with how many transactions it covers. */
/** A rule and how many transactions it files. [person] rules cover every spelling of someone's name. */
data class RuleUi(val rule: CategoryRuleEntity, val category: Category, val count: Int, val person: Boolean = false)

data class RulesUiState(val loading: Boolean = true, val rules: List<RuleUi> = emptyList())

object RulesStateBuilder {
    fun build(rules: List<CategoryRuleEntity>, ledger: Ledger): RulesUiState {
        val counts = ledger.rows.groupingBy { it.categorized.matchKey }.eachCount()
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
                    counts[rule.matchKey] ?: 0
                }
                RuleUi(rule, category, count, person = person != null)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesContent(
    state: RulesUiState,
    onBack: () -> Unit = {},
    onChange: (CategoryRuleEntity, Category) -> Unit = { _, _ -> },
    onRemove: (CategoryRuleEntity) -> Unit = {},
    onRestore: (CategoryRuleEntity) -> Unit = {},
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<RuleUi?>(null) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { AppTopBar("Category rules", onBack = onBack, scrollBehavior = scroll) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            item("intro") {
                Text(
                    "When you change a transaction's category and keep \"Every payment\" on, the app remembers it here. " +
                        "Tap a rule to change it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = ScreenPadding + 4.dp),
                )
            }
            if (!state.loading && state.rules.isEmpty()) {
                item("empty") { EmptyState(AppIcons.Label, "No rules yet", "Change a transaction's category and the app makes one.") }
            }
            if (state.rules.isNotEmpty()) {
                item("list") {
                    AppCard(Modifier.padding(horizontal = ScreenPadding), contentPadding = PaddingValues(vertical = 6.dp)) {
                        state.rules.forEachIndexed { i, rule ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp, end = 20.dp), color = AppTheme.colors.grid)
                            Row(
                                Modifier.fillMaxWidth().clickable { editing = rule }.padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CategoryAvatar(rule.category, size = 40.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(rule.rule.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${rule.category.name}${if (rule.person) " · to and from them" else ""} · " +
                                            if (rule.count == 1) "1 transaction" else "${rule.count} transactions",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = {
                                    onRemove(rule.rule)
                                    scope.launch {
                                        val result = snackbar.showSnackbar("Rule for ${rule.rule.label} removed", actionLabel = "Undo", withDismissAction = true)
                                        if (result == SnackbarResult.ActionPerformed) onRestore(rule.rule)
                                    }
                                }) {
                                    Icon(
                                        AppIcons.Delete,
                                        contentDescription = "Remove rule for ${rule.rule.label}",
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { rule ->
        CategoryPickerSheet(
            current = rule.category,
            direction = if (rule.category.type == CategoryType.INCOME) Direction.CREDIT else Direction.DEBIT,
            payee = rule.rule.label,
            forceEveryTime = true,
            onPick = { category, _ ->
                editing = null
                onChange(rule.rule, category)
            },
            onDismiss = { editing = null },
        )
    }
}
