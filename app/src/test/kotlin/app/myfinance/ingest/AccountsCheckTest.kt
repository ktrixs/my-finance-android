package app.myfinance.ingest

import android.app.Application
import app.myfinance.ingest.AccountsCheck.Account
import app.myfinance.ingest.AccountsCheck.Pace
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Asking every account for what is new. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AccountsCheckTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val entries = AtomicInteger(40)
    private val asked = CopyOnWriteArrayList<String>()
    private val quick = Pace(atLeast = 10.milliseconds, atMost = 5.seconds, told = 200.milliseconds)

    @After
    fun stop() = scope.cancel()

    /** One that has so many [new] entries for the app, and that [answers] or doesn't. */
    private fun account(name: String, new: Int = 0, there: Boolean = true, answers: suspend () -> Boolean = { true }) = Account(name, { there }) {
        asked += name
        entries.addAndGet(new)
        answers()
    }

    private fun check(vararg accounts: Account, pace: Pace = quick) = AccountsCheck(accounts.toList(), { entries.get() }, scope, pace)

    private suspend fun AccountsCheck.asks() = withTimeout(5.seconds) { news.filterIsInstance<AccountsNews.Asking>().first() }

    private suspend fun AccountsCheck.tells() = withTimeout(5.seconds) { news.filterIsInstance<AccountsNews.Told>().first() }

    @Test
    fun `everyone who can be asked is asked at the same time, and what came in is counted`() = runBlocking {
        // Neither says anything before the other was asked as well.
        val momo = CompletableDeferred<Unit>()
        val bank = CompletableDeferred<Unit>()
        val check = check(
            account("MoMo", new = 2) { momo.complete(Unit); bank.await(); true },
            account("I&M", new = 1) { bank.complete(Unit); momo.await(); true },
            account("Binance", there = false),
        )
        assertNull(check.news.value)
        check.ask()
        assertEquals(AccountsNews.Told(listOf("MoMo", "I&M"), new = 3, silent = emptyList()), check.tells())
        assertEquals(setOf("MoMo", "I&M"), asked.toSet())
        withTimeout(5.seconds) { check.news.first { it == null } }
        Unit
    }

    @Test
    fun `whoever is asked is named meanwhile, and asking again changes nothing`() = runBlocking {
        val answer = CompletableDeferred<Boolean>()
        val check = check(account("MoMo") { answer.await() }, account("Binance"))
        check.ask()
        assertEquals(listOf("MoMo", "Binance"), check.asks().accounts)
        check.ask()
        delay(50)
        assertEquals(2, asked.size)
        answer.complete(true)
        check.tells()
        Unit
    }

    @Test
    fun `one that fails, says no or never answers is told apart, and the others count`() = runBlocking {
        val check = check(
            account("MoMo", new = 1),
            account("I&M") { error("no connection") },
            account("Binance") { false },
            account("Other") { awaitCancellation() },
            pace = quick.copy(atMost = 100.milliseconds),
        )
        check.ask()
        assertEquals(AccountsNews.Told(listOf("MoMo", "I&M", "Binance", "Other"), new = 1, silent = listOf("I&M", "Binance", "Other")), check.tells())
    }

    @Test
    fun `with nobody to ask that is said at once`() = runBlocking {
        val check = check(account("MoMo", there = false))
        check.ask()
        assertEquals(AccountsNews.Told(emptyList(), new = 0, silent = emptyList()), check.tells())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `while the last answer still stands they can be asked again`() = runBlocking {
        val check = check(account("MoMo", new = 1), pace = quick.copy(told = 60.seconds))
        check.ask()
        assertEquals(1, check.tells().new)
        check.ask()
        withTimeout(5.seconds) { while (asked.size < 2) delay(5) }
        assertEquals(1, check.tells().new)
    }
}
