package app.myfinance.ui.settings

import app.myfinance.data.settings.AppSettings
import app.myfinance.ingest.imap.GmailState
import app.myfinance.parser.Wallet
import app.myfinance.ui.components.MomoAccess
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the line of an account in Settings says about how its messages reach the app. */
class AccountStatusTest {
    private val zone = ZoneId.of("Africa/Kigali")
    private val nineSharp = LocalDateTime.of(2026, 12, 14, 9, 0).atZone(zone).toInstant().toEpochMilli()

    private fun status(
        type: Wallet,
        settings: AppSettings = AppSettings(),
        shown: Boolean = true,
        momo: MomoAccess = MomoAccess(sms = false, notifications = false),
        gmail: GmailState = GmailState.OFF,
    ) = AccountStatus.of(type, shown, momo, settings, gmail, zone)

    @Test
    fun `an account you turned off says so, whatever else is known of it`() {
        for (type in listOf(Wallet.MOMO, Wallet.IM_BANK, Wallet.MOKASH, Wallet.BINANCE)) {
            assertEquals("Not shown in the app", status(type, AppSettings(imapEmail = "someone@example.com"), shown = false, momo = MomoAccess(true, true)))
        }
    }

    @Test
    fun `MoMo and MoKash are read from the phone's messages`() {
        for (type in listOf(Wallet.MOMO, Wallet.MOKASH)) {
            assertEquals("Reads MoMo's SMS as they arrive", status(type, momo = MomoAccess(sms = true, notifications = true)))
            assertEquals("Reads MoMo's notifications", status(type, momo = MomoAccess(sms = false, notifications = true)))
            assertEquals("Not connected", status(type))
        }
    }

    @Test
    fun `the bank is as fresh as the last look at Gmail`() {
        val connected = AppSettings(imapEmail = "someone@example.com", imapLastSyncMs = nineSharp)
        assertEquals("Not connected", status(Wallet.IM_BANK))
        assertEquals("Checking for I&M alerts…", status(Wallet.IM_BANK, AppSettings(imapEmail = "someone@example.com")))
        assertEquals("Checked just now", status(Wallet.IM_BANK, connected, gmail = GmailState.WATCHING))
        assertEquals("Last checked Mon 14 Dec 2026, 09:00", status(Wallet.IM_BANK, connected, gmail = GmailState.OFFLINE))
        assertEquals("The last check of Gmail didn't work", status(Wallet.IM_BANK, connected.copy(imapLastError = "Gmail refused the password.")))
    }

    @Test
    fun `Binance says whether you type its balance in or its key reads it`() {
        val connected = AppSettings(binanceKeyHint = "x4Td")
        assertEquals("Typed in by you", status(Wallet.BINANCE))
        assertEquals("Reading your Binance…", status(Wallet.BINANCE, connected))
        assertEquals("Synced Mon 14 Dec 2026, 09:00", status(Wallet.BINANCE, connected.copy(binanceLastSyncMs = nineSharp)))
        assertEquals("The last sync didn't work", status(Wallet.BINANCE, connected.copy(binanceLastSyncMs = nineSharp, binanceLastError = "No connection.")))
    }
}
