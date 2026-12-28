package app.myfinance.ui.lock

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.myfinance.lock.PinHasher
import app.myfinance.ui.components.PageEdge
import app.myfinance.ui.components.PinDots
import app.myfinance.ui.motion.nextPage
import app.myfinance.ui.theme.AppTheme

/** What the keys ask for when a PIN is chosen: the one there [NOW] is, a [NEW] one, and the new one [AGAIN]. */
enum class PinAsk { NOW, NEW, AGAIN }

/**
 * A PIN while it is chosen on the app's own keys: once, and then once more, so that a slip of the finger doesn't lock anyone
 * out. Whoever has one already types that first. It is only in memory, and no page keeps it.
 */
@Stable
class PinChoice(
    first: PinAsk = PinAsk.NEW,
    /** How many digits the PIN has that there is now, where that is known. */
    private val nowHas: Int? = null,
) {
    var asks by mutableStateOf(first)
        private set
    var typed by mutableStateOf("")
        private set

    /** What was wrong with the last one, until the next digit. */
    var error by mutableStateOf<String?>(null)
        private set

    /** How many were wrong, for the dots to shake their heads at. */
    var wrong by mutableIntStateOf(0)
        private set
    private var chosen = ""

    /** How many digits there are going to be, once that is known. */
    val length: Int?
        get() = when (asks) {
            PinAsk.NOW -> nowHas
            PinAsk.NEW -> null
            PinAsk.AGAIN -> chosen.length
        }

    /** Whether these can be all the digits of a PIN. */
    val isWhole: Boolean get() = PinHasher.isValid(typed)

    /** Whether it was the last digit, of a PIN that is known to have so many. */
    fun type(digit: Char): Boolean {
        if (typed.length >= (length ?: PinHasher.LONGEST)) return false
        error = null
        typed += digit
        return typed.length == length
    }

    fun delete() {
        error = null
        typed = typed.dropLast(1)
    }

    /** The one there is was right: on to a new one. */
    fun wasRight() = ask(PinAsk.NEW)

    /** On to typing the new one once more. */
    fun choose() {
        if (!isWhole) return
        chosen = typed
        ask(PinAsk.AGAIN)
    }

    /** Whether it is the same as the first time. If it isn't, it is to be typed again. */
    fun isSame(): Boolean = (typed == chosen).also { if (!it) refuse("That's not the same PIN. Type it again.") }

    fun refuse(why: String) {
        typed = ""
        error = why
        wrong++
    }

    /** Back to choosing another one. False where there is no going back. */
    fun chooseAnother(): Boolean = (asks == PinAsk.AGAIN).also { if (it) ask(PinAsk.NEW) }

    private fun ask(what: PinAsk) {
        asks = what
        typed = ""
        error = null
        if (what == PinAsk.NEW) chosen = ""
    }
}

/** What is asked for, in the [words] of the page, and the dots of what is typed. As one follows the other it comes in from the side. */
@Composable
internal fun PinAsked(pin: PinChoice, checked: Boolean, modifier: Modifier = Modifier, words: @Composable (PinAsk) -> Unit) = Column(modifier) {
    AnimatedContent(pin.asks, Modifier.fillMaxWidth(), transitionSpec = { nextPage() }, label = "asks") { words(it) }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PinDots(pin.typed.length, wrong = pin.wrong, places = pin.length ?: 4, checked = checked)
        // Its room is always there, so that nothing moves away from under a finger.
        Box(Modifier.heightIn(min = 44.dp).padding(horizontal = PageEdge).semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.Center) {
            Text(pin.error.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.bad, textAlign = TextAlign.Center)
        }
    }
}
