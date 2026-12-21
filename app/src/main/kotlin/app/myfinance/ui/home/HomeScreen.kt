package app.myfinance.ui.home

import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myfinance.data.Money
import app.myfinance.data.WalletSummary
import app.myfinance.parser.Wallet
import app.myfinance.ui.Format
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.system.SystemSettings
import app.myfinance.ui.theme.moneyInColor
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenTransaction: (Long) -> Unit,
    onAddBinance: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReview: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun momoReadable() = SystemSettings.notificationAccessGranted(context) ||
        (viewModel.sms.available && viewModel.sms.permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        })
    var momoAlertsOn by remember { mutableStateOf(momoReadable()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { momoAlertsOn = momoReadable() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Finance") },
                actions = {
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                },
            )
        },
        floatingActionButton = {
            if (state.binanceShown) {
                ExtendedFloatingActionButton(
                    onClick = onAddBinance,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Binance entry") },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 96.dp,
            ),
        ) {
            if (state.momoShown && !momoAlertsOn) {
                item("momo-off") {
                    NoticeCard(
                        title = "MoMo alerts are off",
                        text = "Turn on notification access so new MoMo SMS show up here within seconds.",
                        action = "Turn on",
                        onAction = { SystemSettings.openNotificationAccess(context) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
            if (state.reviewCount > 0) {
                item("review") {
                    NoticeCard(
                        title = "${state.reviewCount} alert${if (state.reviewCount == 1) "" else "s"} to look at",
                        text = "These came from MoMo or I&M but in a layout the app doesn't know yet.",
                        action = "Review",
                        onAction = onOpenReview,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
            item("wallets") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.wallets, key = { it.wallet.id }) { WalletCard(it) }
                }
            }
            if (state.filters.size > 2) {
                item("filters") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.filters) { f ->
                            FilterChip(
                                selected = f == state.filter,
                                onClick = { viewModel.setFilter(f) },
                                label = { Text(f.label) },
                            )
                        }
                    }
                }
            }
            if (!state.loading && state.days.isEmpty()) {
                item("empty") { EmptyState(state.momoShown) }
            }
            state.days.forEach { day ->
                item("day-${day.title}") {
                    Text(
                        day.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
                    )
                }
                items(day.rows, key = { it.id }) { row -> TransactionRow(row) { onOpenTransaction(row.id) } }
            }
        }
    }
}

@Composable
private fun WalletCard(summary: WalletSummary) {
    val wallet = summary.wallet
    val (figure, note) = when {
        wallet.type == Wallet.MOMO_ADVANCE -> {
            val available = summary.overdraftAvailableMinor
            (available?.let { Money.format(it, wallet.currency) } ?: "—") to
                (summary.overdraftAt?.let { "still available, as of ${shortAt(it)}" } ?: "No overdraft use seen yet")
        }
        wallet.type == Wallet.BINANCE -> Money.format(summary.trackedMinor ?: 0, wallet.currency) to "From your entries"
        summary.balanceMinor != null -> Money.format(summary.balanceMinor, wallet.currency) to
            "Balance as of ${shortAt(summary.balanceAt ?: 0)}"
        else -> "—" to "No alerts yet"
    }
    Card(
        Modifier.width(220.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (wallet.type == Wallet.MOMO_ADVANCE) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(wallet.displayName, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Text(figure, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun shortAt(epochMs: Long): String {
    val offset = ZoneId.systemDefault().rules.getOffset(java.time.Instant.ofEpochMilli(epochMs)).totalSeconds
    return Format.dateTime(epochMs, offset)
}

@Composable
private fun TransactionRow(row: TxRow, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                row.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            row.amount,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = if (row.moneyIn) moneyInColor() else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun EmptyState(momoShown: Boolean) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            if (momoShown) {
                "No transactions yet. Your next MoMo SMS will appear here within seconds."
            } else {
                "No transactions yet."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
