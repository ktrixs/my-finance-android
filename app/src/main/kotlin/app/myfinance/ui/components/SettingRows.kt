package app.myfinance.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.myfinance.parser.Wallet
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme

/** A line of settings that leads somewhere, from one side of the screen to the other: what it is, and how it stands. */
@Composable
fun LinkRow(title: String, subtitle: String?, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) =
    SettingLine(title, subtitle, modifier.opensNext(0.dp).clickable(onClick = onClick), { LineIcon(icon) }) { Onwards() }

/** The same for an account, with its logo in front. */
@Composable
fun AccountLinkRow(account: Wallet, title: String, subtitle: String?, onClick: () -> Unit, modifier: Modifier = Modifier) =
    SettingLine(title, subtitle, modifier.opensNext(0.dp).clickable(onClick = onClick), { WalletMark(account) }) { Onwards() }

/** Something to turn on and off. The whole line does it, so it needn't be hit exactly. */
@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) =
    SettingLine(title, subtitle, modifier.switches(checked, onChange), icon?.let { { LineIcon(it) } }) { AppSwitch(checked, onCheckedChange = null) }

/** Whether an account is kept track of, with its logo in front. */
@Composable
fun WalletSwitchRow(account: Wallet, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    SettingLine(title, subtitle, modifier.switches(checked, onChange), { WalletMark(account) }) { AppSwitch(checked, onCheckedChange = null) }

private fun Modifier.switches(checked: Boolean, onChange: (Boolean) -> Unit) = toggleable(checked, role = Role.Switch, onValueChange = onChange)

@Composable
private fun SettingLine(title: String, subtitle: String?, modifier: Modifier, mark: (@Composable () -> Unit)?, end: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = PageEdge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mark != null) {
            mark()
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.muted) }
        }
        Spacer(Modifier.width(14.dp))
        end()
    }
}

/** As wide as [LINE_ICON], so that the words after every one of them start on one line. */
@Composable
private fun LineIcon(icon: ImageVector) = Box(Modifier.width(LINE_ICON), contentAlignment = Alignment.Center) {
    Icon(icon, contentDescription = null, tint = AppTheme.colors.ink, modifier = Modifier.size(24.dp))
}

@Composable
private fun Onwards() = Icon(AppIcons.CaretRight, contentDescription = null, tint = AppTheme.colors.muted, modifier = Modifier.size(20.dp))

/** How far the words of a line with an icon stand in, besides [PageEdge]. */
val LINE_WORDS = 42.dp
private val LINE_ICON = LINE_WORDS - 16.dp
