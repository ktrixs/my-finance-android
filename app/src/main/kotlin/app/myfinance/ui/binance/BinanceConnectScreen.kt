package app.myfinance.ui.binance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.myfinance.ingest.binance.BinanceConnection
import app.myfinance.insights.Hue
import app.myfinance.parser.Wallet
import app.myfinance.ui.components.AppSecretField
import app.myfinance.ui.components.AppTextField
import app.myfinance.ui.components.AppTopBar
import app.myfinance.ui.components.ArrivingList
import app.myfinance.ui.components.CardGap
import app.myfinance.ui.components.LeadMark
import app.myfinance.ui.components.MainButton
import app.myfinance.ui.components.NoticeCard
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PagePart
import app.myfinance.ui.components.ScreenPadding
import app.myfinance.ui.components.SmallButton
import app.myfinance.ui.components.StatusLine
import app.myfinance.ui.components.WalletMark
import app.myfinance.ui.components.aboveKeyboard
import app.myfinance.ui.icons.AppIcons
import app.myfinance.ui.motion.arrives
import app.myfinance.ui.theme.AppTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    val list = rememberLazyListState()
    Scaffold(
        Modifier.aboveKeyboard(),
        topBar = { AppTopBar("Connect Binance", subtitle = "With a read-only key", onBack = onBack, over = list) },
        containerColor = AppTheme.colors.page,
    ) { padding ->
        ArrivingList(
            ready = true,
            list = list,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            gap = 0.dp,
        ) {
            item("what") {
                Column(Modifier.fillMaxWidth().arrives().padding(horizontal = PageEdge).padding(top = 6.dp)) {
                    WalletMark(Wallet.BINANCE, size = LeadMark)
                    Spacer(Modifier.height(16.dp))
                    Text("Let Binance update itself", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Every few hours the app reads what is in each of your Binance wallets, your P2P orders, what came " +
                            "from and went to other wallets, and Binance Pay. Each P2P buy is matched to the MoMo or I&M " +
                            "payment that paid for it, so that payment counts as saved, not spent. Your rate follows your " +
                            "latest order.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            item("steps") {
                PagePart("Make a read-only key") {
                    Column(Modifier.padding(horizontal = PageEdge), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        STEPS.forEachIndexed { i, step -> Step(i + 1, step) }
                    }
                    SmallButton(
                        "Open API Management",
                        onClick = { uri.openUri(BinanceConnection.API_MANAGEMENT_URL) },
                        Modifier.padding(horizontal = ScreenPadding).padding(top = 10.dp),
                        icon = AppIcons.ArrowOut,
                    )
                }
            }
            item("key") {
                PagePart("Paste the two keys") {
                    Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(CardGap)) {
                        AppTextField(
                            state = apiKey,
                            label = { Text("API key") },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AppSecretField(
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
                        MainButton("Check and connect", onConnect, enabled = !state.checking && apiKey.text.isNotBlank() && secret.text.isNotBlank())
                    }
                }
            }
            item("safety") {
                NoticeCard(
                    "It can only look",
                    "Before keeping a key, the app asks Binance what it may do, and refuses one that can trade, " +
                        "withdraw or move money. The key stays on this phone, encrypted, and never goes into a " +
                        "backup. Delete it in Binance at any time and the app simply stops syncing.",
                    Modifier.padding(horizontal = ScreenPadding).padding(top = 24.dp),
                    icon = AppIcons.Shield,
                    hue = Hue.GREEN,
                )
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(AppTheme.colors.ink), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.onInk)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(top = 2.dp))
    }
}
