package app.myfinance.lock

import app.myfinance.data.settings.SettingsRepository
import app.myfinance.di.ApplicationScope
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The PIN that opens the app. What is kept is only its hash and how many digits it has: hashing takes a moment, on purpose. */
class AppPin internal constructor(
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val hash: (pin: String) -> String,
    private val verify: (pin: String, stored: String) -> Boolean,
) {
    @Inject constructor(settings: SettingsRepository, @ApplicationScope scope: CoroutineScope) :
        this(settings, scope, { PinHasher.hash(it) }, PinHasher::verify)

    /** Whether [pin] is the one that opens the app now. */
    suspend fun isRight(pin: String): Boolean {
        val stored = settings.current().pinHash ?: return false
        return withContext(Dispatchers.Default) { verify(pin, stored) }
    }

    /**
     * Makes [new] the PIN, and is over once that opens the app. Whoever leaves the page meanwhile has chosen it all the
     * same, so it goes on without the page.
     */
    suspend fun change(new: String) {
        if (!PinHasher.isValid(new)) return
        scope.launch { settings.setPinHash(withContext(Dispatchers.Default) { hash(new) }, new.length) }.join()
    }
}
