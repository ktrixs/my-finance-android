package app.myfinance.ui.land

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.myfinance.ui.components.FoldedNote
import app.myfinance.ui.components.logoColors
import app.myfinance.ui.motion.AppStart
import app.myfinance.ui.motion.LocalAppStart
import app.myfinance.ui.motion.Motion
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.Sans
import app.myfinance.ui.theme.SansName
import java.time.LocalDate

/** How far a page is that has the land behind it: the app opens with it, or it comes back to it. */
@Stable
internal class Coming(
    private val start: AppStart?,
    /** Whether the app opens with this page. */
    val opens: Boolean,
    private val own: Animatable<Float, AnimationVector1D>,
    private val way: Animatable<Float, AnimationVector1D>,
) {
    /** For how many milliseconds the land has been coming up. */
    fun came(): Float = if (opens) start?.came ?: AppStart.STANDS_MS else own.value

    /** From the land with the app's name (0) to the page itself (1). */
    fun there(): Float = way.value

    /** Whether the app's name is still to be seen. */
    val named: Boolean by derivedStateOf { opens && way.value < 0.6f }

    suspend fun comesBack() {
        own.animateTo(AppStart.STANDS_MS, tween(AppStart.STANDS_MS.toInt(), easing = LinearEasing))
    }

    suspend fun goesOn() {
        way.animateTo(1f, Motion.start())
    }
}

/** For a page that the app can open with. In pictures it is there already. */
@Composable
internal fun rememberComing(): Coming {
    val start = LocalAppStart.current
    val still = LocalInspectionMode.current || start == null
    val coming = remember(start) {
        val opens = start != null && !start.over
        Coming(start, opens, Animatable(if (still || opens) AppStart.STANDS_MS else 0f), Animatable(if (opens) 0f else 1f))
    }
    LaunchedEffect(coming) { if (!still && !coming.opens) coming.comesBack() }
    val over = start == null || start.over
    LaunchedEffect(coming, over) { if (over) coming.goesOn() }
    return coming
}

/** What the land is dressed for today. */
@Composable
internal fun rememberSeason(): Season = remember { Season.on(LocalDate.now()) }

/** What the app shows until it knows its first page: still what Android showed while it started. */
@Composable
fun StartScreen() {
    val land = AppTheme.colors.land
    val dark = AppTheme.colors.dark
    val point = remember { sunPoint() }
    val note = remember(dark) { FoldedNote(logoColors(dark)) }
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            val stand = standsAtStart(size)
            drawRect(land.sky)
            drawSun(stand.sun, stand.radius, point, land, shine = 0f)
            note.run { draw(stand.sun, stand.radius) }
        },
    )
}

/** What the app opens with when nothing is asked for first: the land with its name, until that [leaves]. */
@Composable
internal fun OpeningLand(leaves: () -> Float, season: Season = rememberSeason()) {
    val start = LocalAppStart.current
    val came = { start?.came ?: AppStart.STANDS_MS }
    val stands: Density.(Size) -> Stand = { standsWithName(it, season) }
    Box(Modifier.fillMaxSize().hurries(start)) {
        LandScape(season, came, stands, leaves = leaves, top = topOfSky())
        AppNameComes(season, came, stands, name = { 1f - 2.6f * leaves() })
    }
}

/** A finger anywhere ends what the app opens with. */
internal fun Modifier.hurries(start: AppStart?): Modifier =
    if (start == null) this else pointerInput(start) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); start.hurry() } }

/** From where things may hang in the sky: just under the clock. */
@Composable
internal fun topOfSky(): Float = WindowInsets.statusBars.getTop(LocalDensity.current) * 0.6f

/**
 * The app's name under the logo, letter after letter, and a line of what it has to say. Both go where the logo goes and are as
 * large as it is. [name] and [line] are how much there is left to see of each of them.
 */
@Composable
internal fun AppNameComes(
    season: Season,
    came: () -> Float,
    stands: Density.(Size) -> Stand,
    name: () -> Float,
    modifier: Modifier = Modifier,
    line: () -> Float = name,
) {
    val land = AppTheme.colors.land
    val measurer = rememberTextMeasurer()
    Spacer(
        modifier
            .fillMaxSize()
            .semantics { contentDescription = "$NAME. ${season.greeting}" }
            .drawWithCache {
                val first = standsWithName(size, season)
                val small = nameScale(size)
                // Drawn like the logo it belongs to: as large as the screen has room for, whatever size text is set to.
                val word = measurer.measure(NAME, TextStyle(land.ink, (NAME_SIZE * small).toSp(), FontWeight.Black, fontFamily = SansName, letterSpacing = (-0.03).em))
                val words = measurer.measure(season.greeting, TextStyle(land.muted, (19.dp * small).toSp(), FontWeight.SemiBold, fontFamily = Sans))
                // Each by itself, where it is in the word: so they stand as close as they are meant to once all are there.
                val letters = NAME.mapIndexed { i, letter -> measurer.measure(letter.toString(), word.layoutInput.style) to word.getHorizontalPosition(i, usePrimaryDirection = true) }
                val rise = 46.dp.toPx() * small
                onDrawBehind {
                    val time = came()
                    val nameLeft = name().coerceIn(0f, 1f)
                    val lineLeft = line().coerceIn(0f, 1f)
                    if (nameLeft == 0f && lineLeft == 0f) return@onDrawBehind
                    val now = stands(size)
                    val large = now.radius / first.radius
                    val top = now.sun.y + now.radius * FoldedNote.DOWN + 6.dp.toPx() * small * large
                    withTransform({
                        translate(now.sun.x, top)
                        scale(large, large, Offset.Zero)
                    }) {
                        letters.forEachIndexed { i, (letter, left) ->
                            val here = sprung(time - 170f - 26f * i, damping = 0.62f, stiffness = 260f)
                            if (here <= 0f || nameLeft == 0f) return@forEachIndexed
                            drawText(letter, topLeft = Offset(left - word.size.width / 2f, (1f - here) * rise), alpha = (here * 1.6f).coerceIn(0f, 1f) * nameLeft)
                        }
                        val said = ((time - 520f) / 260f).coerceIn(0f, 1f)
                        if (said * lineLeft > 0f) {
                            drawText(words, topLeft = Offset(-words.size.width / 2f, word.size.height + (1f + (1f - said) * 12f).dp.toPx()), alpha = said * lineLeft)
                        }
                    }
                }
            },
    )
}

/** How high the logo, the app's name and the line under it are together, for a sun that goes 1 out. */
internal const val LOGO_AND_NAME = SUN_REACH + FoldedNote.DOWN + 1.7f
private const val NAME = "My Finance"
private val NAME_SIZE = 60.dp
