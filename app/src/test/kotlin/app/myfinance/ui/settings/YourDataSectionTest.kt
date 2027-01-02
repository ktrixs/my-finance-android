package app.myfinance.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import app.myfinance.data.backup.BackupRepository
import app.myfinance.data.db.AppDatabase
import app.myfinance.data.settings.SettingsRepository
import app.myfinance.ui.theme.MyFinanceTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A phone whose app for choosing files is turned off, where the system throws when it is asked for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h900dp-mdpi", application = Application::class)
class YourDataSectionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

    @Before
    fun show() {
        shadowOf(context).checkActivities(true)
        val settings = SettingsRepository(context)
        val backups = BackupRepository(context, db, settings)
        val viewModel = DataViewModel(backups, DataJobs(backups, CoroutineScope(Dispatchers.IO), context), settings)
        compose.setContent { MyFinanceTheme { YourDataSection(viewModel) } }
    }

    @After
    fun close() = db.close()

    private fun says() = compose.onNode(hasText("no app to choose files with", substring = true)).assertIsDisplayed()

    @Test
    fun `restoring says what is missing`() {
        compose.onNodeWithText("Restore").performClick()
        says()
    }

    @Test
    fun `exporting says what is missing`() {
        compose.onNodeWithText("Export to a spreadsheet").performClick()
        says()
    }
}
