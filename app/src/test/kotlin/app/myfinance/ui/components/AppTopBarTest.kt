package app.myfinance.ui.components

import android.app.Application
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AppTopBarTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var scope: CoroutineScope
    private lateinit var list: LazyListState
    private lateinit var bar: TopAppBarScrollBehavior

    /** A tab tapped again, or an account tapped further down Home, goes to the top without a finger on the list. */
    @Test
    fun `the bar loses its tint when the list goes back to its top by itself`() {
        compose.setContent {
            scope = rememberCoroutineScope()
            list = rememberLazyListState()
            bar = rememberBarOver(list)
            LazyColumn(Modifier.nestedScroll(bar.nestedScrollConnection), list) { items(80) { Text("Row $it") } }
        }
        compose.onRoot().performTouchInput { swipeUp() }
        compose.runOnIdle { assertTrue("something is under the bar", bar.state.contentOffset < 0f) }
        compose.runOnIdle { scope.launch { list.animateScrollToItem(0) } }
        compose.runOnIdle { assertEquals(0f, bar.state.contentOffset, 0f) }
    }
}
