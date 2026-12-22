package app.myfinance.ui.binance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.ingest.binance.BinanceConnection
import app.myfinance.insights.Hue
import app.myfinance.ui.components.AppCard
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.HueAvatar
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.icons.AppIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where connecting a Binance key stands. */
data class ConnectUiState(
    val checking: Boolean = false,
    val error: String? = null,
    val connected: Boolean = false,
)

@HiltViewModel
class BinanceConnectViewModel @Inject constructor(private val connection: BinanceConnection) : ViewModel() {
    private val _state = MutableStateFlow(ConnectUiState())
    val state: StateFlow<ConnectUiState> = _state.asStateFlow()

    fun connect(apiKey: String, secretKey: String) {
        _state.value = ConnectUiState(checking = true)
        viewModelScope.launch {
            val error = connection.connect(apiKey, secretKey)
            _state.value = ConnectUiState(error = error, connected = error == null)
        }
    }
}

@Composable
fun BinanceConnectScreen(onBack: () -> Unit, onConnected: () -> Unit, viewModel: BinanceConnectViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val apiKey = rememberTextFieldState()
    val secret = rememberTextFieldState()
    LaunchedEffect(state.connected) {
        if (state.connected) {
            // The key is kept encrypted by the app now: nothing of it stays on the screen.
            apiKey.clearText()
            secret.clearText()
            onConnected()
        }
    }
    BinanceConnectContent(
        state,
        apiKey,
        secret,
        onBack = onBack,
        onConnect = { viewModel.connect(apiKey.text.toString(), secret.text.toString()) },
    )
}

@Composable
fun BinanceConnectContent(
    state: ConnectUiState,
    apiKey: TextFieldState,
    secret: TextFieldState,
    onBack: () -> Unit,
    onConnect: () -> Unit,
) {
    val uri = LocalUriHandler.current
    var showSecret by remember { mutableStateOf(false) }
    Scaffold(
        topBar = { AppTopBar("Connect Binance", subtitle = "With a read-only key", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            item("what") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HueAvatar(AppIcons.Autorenew, Hue.ORANGE, size = 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Text("Let Binance update itself", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Every few hours the app reads what is in each of your Binance wallets, and your P2P orders. " +
                            "Each P2P buy is matched to the MoMo or I&M payment that paid for it, so that payment counts " +
                            "as saved, not spent. Your rate follows your latest order.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            item("steps") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Text("Make a read-only key", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    STEPS.forEachIndexed { i, step -> Step(i + 1, step) }
                    OutlinedButton(onClick = { uri.openUri(BinanceConnection.API_MANAGEMENT_URL) }) { Text("Open API Management") }
                }
            }
            item("key") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            state = apiKey,
                            label = { Text("API key") },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedSecureTextField(
                            state = secret,
                            label = { Text("Secret key") },
                            textObfuscationMode = if (showSecret) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = { TextButton(onClick = { showSecret = !showSecret }) { Text(if (showSecret) "Hide" else "Show") } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        when {
                            state.checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(12.dp))
                                Text("Asking Binance what this key may do…", style = MaterialTheme.typography.bodyMedium)
                            }
                            state.error != null -> StatusLine(false, state.error)
                            state.connected -> StatusLine(true, "Connected. Reading your Binance…")
                        }
                        Button(
                            onClick = onConnect,
                            enabled = !state.checking && apiKey.text.isNotBlank() && secret.text.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Check and connect") }
                    }
                }
            }
            item("safety") {
                AppCard(Modifier.padding(horizontal = ScreenPadding)) {
                    Row(verticalAlignment = Alignment.Top) {
                        HueAvatar(AppIcons.Shield, Hue.GREEN, size = 36.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(
                            "Before keeping a key, the app asks Binance what it may do, and refuses one that can trade, " +
                                "withdraw or move money. The key stays on this phone, encrypted, and never goes into a " +
                                "backup. Delete it in Binance at any time and the app simply stops syncing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

private val STEPS = listOf(
    "In the Binance app or on binance.com, go to Profile, then Account, then API Management.",
    "Tap Create API, choose System generated, and name it My Finance.",
    "Keep IP access on Unrestricted, and tick only Enable Reading. Binance lets an unrestricted key do nothing but read.",
    "Copy the API key and the Secret key into the boxes below. Binance shows the secret only once.",
)

@Composable
private fun Step(number: Int, text: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.Top) {
        Text(
            "$number.",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(24.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
