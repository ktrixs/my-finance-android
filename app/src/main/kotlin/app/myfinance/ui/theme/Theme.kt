package app.myfinance.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myfinance.R
import app.myfinance.data.settings.Appearance
import app.myfinance.insights.Hue

// Inter (SIL Open Font License, see assets/licenses), cut down to the weights and letters the app uses.
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** Inter drawn for large sizes, for the big figures. */
val InterDisplay = FontFamily(Font(R.font.inter_display_semibold, FontWeight.SemiBold))

private fun style(family: FontFamily, weight: FontWeight, size: Int, line: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

val AppTypography = Typography(
    displayLarge = style(InterDisplay, FontWeight.SemiBold, 44, 50, -1.2),
    displayMedium = style(InterDisplay, FontWeight.SemiBold, 36, 42, -1.0),
    displaySmall = style(InterDisplay, FontWeight.SemiBold, 30, 36, -0.6),
    headlineLarge = style(Inter, FontWeight.SemiBold, 28, 34, -0.4),
    headlineMedium = style(Inter, FontWeight.SemiBold, 24, 30, -0.3),
    headlineSmall = style(Inter, FontWeight.SemiBold, 20, 26, -0.2),
    titleLarge = style(Inter, FontWeight.SemiBold, 20, 26, -0.2),
    titleMedium = style(Inter, FontWeight.SemiBold, 16, 22, -0.1),
    titleSmall = style(Inter, FontWeight.SemiBold, 14, 20),
    bodyLarge = style(Inter, FontWeight.Normal, 16, 24),
    bodyMedium = style(Inter, FontWeight.Normal, 14, 20),
    bodySmall = style(Inter, FontWeight.Normal, 12, 16, 0.1),
    labelLarge = style(Inter, FontWeight.Medium, 14, 20),
    labelMedium = style(Inter, FontWeight.Medium, 12, 16, 0.1),
    labelSmall = style(Inter, FontWeight.Medium, 11, 14, 0.2),
)

/** Digits of equal width, for amounts that line up in lists and on chart axes. */
val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val Emerald = Color(0xFF0B6E4F)

private val LightColors = lightColorScheme(
    primary = Emerald,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFF1E3),
    onPrimaryContainer = Color(0xFF00382A),
    secondary = Color(0xFF4D635A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1ECE6),
    onSecondaryContainer = Color(0xFF0B1F17),
    tertiary = Color(0xFF8C5E00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE8B3),
    onTertiaryContainer = Color(0xFF2E1F00),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF3F6F4),
    onBackground = Color(0xFF111714),
    surface = Color(0xFFF3F6F4),
    onSurface = Color(0xFF111714),
    surfaceVariant = Color(0xFFE2E8E5),
    onSurfaceVariant = Color(0xFF56625C),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAF9),
    surfaceContainer = Color(0xFFECF0EE),
    surfaceContainerHigh = Color(0xFFE6ECE9),
    surfaceContainerHighest = Color(0xFFE0E7E3),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD9E0DC),
    outline = Color(0xFF85908B),
    outlineVariant = Color(0xFFDCE3DF),
    inverseSurface = Color(0xFF26302B),
    inverseOnSurface = Color(0xFFEAF0ED),
    inversePrimary = Color(0xFF5FD3A6),
    scrim = Color.Black,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5FD3A6),
    onPrimary = Color(0xFF003826),
    primaryContainer = Color(0xFF0B5A41),
    onPrimaryContainer = Color(0xFFBFF3DC),
    secondary = Color(0xFFB4CCC1),
    onSecondary = Color(0xFF1F352A),
    secondaryContainer = Color(0xFF26342E),
    onSecondaryContainer = Color(0xFFD3E8DD),
    tertiary = Color(0xFFF2C25C),
    onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF4A3500),
    onTertiaryContainer = Color(0xFFFFE8B3),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0A0E0C),
    onBackground = Color(0xFFE5EBE8),
    surface = Color(0xFF0A0E0C),
    onSurface = Color(0xFFE5EBE8),
    surfaceVariant = Color(0xFF26302B),
    onSurfaceVariant = Color(0xFFA2AEA8),
    surfaceContainerLowest = Color(0xFF060908),
    surfaceContainerLow = Color(0xFF121815),
    surfaceContainer = Color(0xFF171E1A),
    surfaceContainerHigh = Color(0xFF1D2521),
    surfaceContainerHighest = Color(0xFF242D28),
    surfaceBright = Color(0xFF2B3530),
    surfaceDim = Color(0xFF0A0E0C),
    outline = Color(0xFF6E7A74),
    outlineVariant = Color(0xFF29322E),
    inverseSurface = Color(0xFFE5EBE8),
    inverseOnSurface = Color(0xFF26302B),
    inversePrimary = Emerald,
    scrim = Color.Black,
)

/** The two shades of a category colour: a soft background and the icon on it. */
@Immutable
data class HueColors(val container: Color, val content: Color)

/** The colours a card in the deck on Home goes through, from its top left to its bottom right. */
@Immutable
data class CardColors(val start: Color, val end: Color)

/** Colours Material's scheme has no slot for: the cards on Home, charts, money in, status. */
@Immutable
data class AppColors(
    val dark: Boolean,
    /** Cards sit on the background in this colour. */
    val card: Color,
    /** The card with everything you have, and one for each account, in that account's hue. White words stay readable all over them. */
    val hero: CardColors,
    val momoCard: CardColors,
    val bankCard: CardColors,
    val mokashCard: CardColors,
    val binanceCard: CardColors,
    val onHero: Color,
    val onHeroMuted: Color,
    val moneyIn: Color,
    /** The one hue for magnitudes: spending bars, this month's line. */
    val chart: Color,
    /** The context series (last month) and future days. */
    val chartMuted: Color,
    val chartIncome: Color,
    val chartSpending: Color,
    /**
     * Each account's colour where accounts are compared (the share bar on Home): they stay apart in every
     * pairing, for colour-blind eyes too.
     */
    val walletMomo: Color,
    val walletBank: Color,
    val walletMokash: Color,
    val walletBinance: Color,
    val grid: Color,
    val axis: Color,
    val good: Color,
    val warning: Color,
    val critical: Color,
    private val hues: Map<Hue, HueColors>,
) {
    fun hue(hue: Hue): HueColors = hues.getValue(hue)
}

private val LightAppColors = AppColors(
    dark = false,
    card = Color.White,
    hero = CardColors(Color(0xFF0A5E44), Color(0xFF108060)),
    momoCard = CardColors(Color(0xFF0B4F63), Color(0xFF117A89)),
    bankCard = CardColors(Color(0xFF173F86), Color(0xFF2B6FCB)),
    mokashCard = CardColors(Color(0xFF631B5C), Color(0xFFA0357F)),
    binanceCard = CardColors(Color(0xFF7A3208), Color(0xFFB54F12)),
    onHero = Color.White,
    onHeroMuted = Color.White.copy(alpha = 0.82f),
    moneyIn = Color(0xFF0E7A44),
    chart = Emerald,
    chartMuted = Color(0xFFC3CCC7),
    // Validated as a pair (light surface): CVD ΔE 12.6, needs visible labels, which the chart has.
    chartIncome = Color(0xFF00B894),
    chartSpending = Color(0xFFF47230),
    // Validated as a set on the white card, every pair: CVD ΔE ≥ 12.6, normal ≥ 23; below 3:1, so the rows name each.
    walletMomo = Color(0xFF00B894),
    walletBank = Color(0xFF257DE0),
    walletMokash = Color(0xFFB32676),
    walletBinance = Color(0xFFF47230),
    grid = Color(0xFFE7ECE9),
    axis = Color(0xFFC2CAC6),
    good = Color(0xFF0AAC23),
    warning = Color(0xFFFBB315),
    critical = Color(0xFFDC3C3D),
    hues = mapOf(
        Hue.BLUE to HueColors(Color(0xFFE3EEFC), Color(0xFF2370CD)),
        Hue.ORANGE to HueColors(Color(0xFFFDEBE0), Color(0xFFD25A1B)),
        Hue.AQUA to HueColors(Color(0xFFDDF4EE), Color(0xFF00876E)),
        Hue.YELLOW to HueColors(Color(0xFFFCF0D2), Color(0xFFA86F00)),
        Hue.MAGENTA to HueColors(Color(0xFFFCE6EF), Color(0xFFC93D77)),
        Hue.GREEN to HueColors(Color(0xFFE0F2E3), Color(0xFF0A8128)),
        Hue.VIOLET to HueColors(Color(0xFFECE8FC), Color(0xFF5B3FD1)),
        Hue.RED to HueColors(Color(0xFFFCE4E4), Color(0xFFCC3334)),
        Hue.GRAY to HueColors(Color(0xFFE8EDEA), Color(0xFF5A6661)),
    ),
)

private val DarkAppColors = AppColors(
    dark = true,
    card = Color(0xFF121815),
    hero = CardColors(Color(0xFF0A3F2F), Color(0xFF0E6B4D)),
    momoCard = CardColors(Color(0xFF083945), Color(0xFF0D6775)),
    bankCard = CardColors(Color(0xFF122E5E), Color(0xFF1F56A3)),
    mokashCard = CardColors(Color(0xFF45143F), Color(0xFF842C70)),
    binanceCard = CardColors(Color(0xFF552408), Color(0xFF99440F)),
    onHero = Color.White,
    onHeroMuted = Color.White.copy(alpha = 0.76f),
    moneyIn = Color(0xFF6FD69A),
    chart = Color(0xFF5FD3A6),
    chartMuted = Color(0xFF424D47),
    chartIncome = Color(0xFF00A888),
    chartSpending = Color(0xFFE76624),
    // Validated as a set on the dark card (#121815), every pair: CVD ΔE ≥ 11.4, normal ≥ 19.4, contrast ≥ 3:1.
    walletMomo = Color(0xFF00A888),
    walletBank = Color(0xFF338CED),
    walletMokash = Color(0xFFB5389B),
    walletBinance = Color(0xFFE76624),
    grid = Color(0xFF1F2824),
    axis = Color(0xFF3A4540),
    good = Color(0xFF0AAC23),
    warning = Color(0xFFFBB315),
    critical = Color(0xFFDC3C3D),
    hues = mapOf(
        Hue.BLUE to HueColors(Color(0xFF16304F), Color(0xFF7DB4F5)),
        Hue.ORANGE to HueColors(Color(0xFF3D2416), Color(0xFFF59A6A)),
        Hue.AQUA to HueColors(Color(0xFF0E3830), Color(0xFF4FD8BA)),
        Hue.YELLOW to HueColors(Color(0xFF3B2E0E), Color(0xFFF2C25C)),
        Hue.MAGENTA to HueColors(Color(0xFF411C2C), Color(0xFFF28DB6)),
        Hue.GREEN to HueColors(Color(0xFF12381B), Color(0xFF72D688)),
        Hue.VIOLET to HueColors(Color(0xFF29224F), Color(0xFFB0A2F5)),
        Hue.RED to HueColors(Color(0xFF431C1C), Color(0xFFF28B8B)),
        Hue.GRAY to HueColors(Color(0xFF242D29), Color(0xFFAAB6B0)),
    ),
)

private val LocalAppColors = staticCompositionLocalOf { LightAppColors }

object AppTheme {
    val colors: AppColors
        @Composable @ReadOnlyComposable
        get() = LocalAppColors.current
}

/** Whether the app is dark now: because that was chosen in Settings, or because the phone is. */
@Composable
@ReadOnlyComposable
fun Appearance.isDark(): Boolean = when (this) {
    Appearance.LIGHT -> false
    Appearance.DARK -> true
    Appearance.PHONE -> isSystemInDarkTheme()
}

@Composable
fun MyFinanceTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppColors provides if (dark) DarkAppColors else LightAppColors) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

/** Green for money coming in; money going out uses the normal text colour. */
@Composable
fun moneyInColor(): Color = AppTheme.colors.moneyIn
