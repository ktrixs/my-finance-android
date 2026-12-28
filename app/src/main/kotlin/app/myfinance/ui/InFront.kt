package app.myfinance.ui

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the app is on screen. What it has to say or to ask is on its pages then, and not in a notification. */
@Singleton
class InFront @Inject constructor() {
    val now = MutableStateFlow(false)
}
