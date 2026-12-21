package app.myfinance.ingest

import java.util.Locale

/**
 * Decides which notifications can carry a MoMo alert and pulls their text out. Kept free of
 * Android types so it can be tested on the JVM; [MomoNotificationListener] feeds it.
 */
object NotificationText {
    /** SMS apps whose notifications show the MoMo SMS. The phone's default SMS app is always accepted too. */
    val SMS_APP_PACKAGES = setOf(
        "com.google.android.apps.messaging", // Google Messages
        "com.samsung.android.messaging", // Samsung Messages
        "com.android.mms", // AOSP-based messaging (Xiaomi, Huawei, many others)
        "com.android.messaging", // AOSP Messaging
        "com.oneplus.mms",
        "com.motorola.messaging",
        "com.transsion.message", // Tecno, Infinix, itel
        "com.sonyericsson.conversations",
    )

    /** Names MTN Mobile Money sends SMS under, as an SMS app shows them. */
    private val MOMO_SENDER = Regex("""^\s*(m-?money|momo|mtn\s*momo|mtn\s*mobile\s*money|mobile\s*money)\s*$""", RegexOption.IGNORE_CASE)

    fun isSmsApp(packageName: String, defaultSmsPackage: String?): Boolean =
        packageName == defaultSmsPackage || packageName in SMS_APP_PACKAGES

    /** True for the conversation MoMo writes in ("M-Money"), not for MTN's promotions or people. */
    fun isMomoSender(name: String?): Boolean = name != null && MOMO_SENDER.matches(name.trim())

    /** One message as an SMS app's notification lists it. */
    data class Line(val sender: String?, val text: String, val timeMs: Long?)

    /**
     * The MoMo messages a notification carries. Messaging-style notifications list each message with its
     * sender; others carry one text, where the big text is the untruncated one. Only messages from the
     * MoMo sender are returned, so chats with people never reach the parser.
     */
    fun momoMessages(
        title: String?,
        conversationTitle: String?,
        lines: List<Line>,
        bigText: String?,
        text: String?,
    ): List<Line> {
        if (lines.isNotEmpty()) {
            // In a one-to-one SMS thread the sender of each message is the conversation's name.
            val conversation = conversationTitle ?: title
            return lines.filter { line ->
                val sender = line.sender ?: conversation
                isMomoSender(sender) && line.text.isNotBlank()
            }.map { it.copy(sender = it.sender ?: conversation) }
        }
        if (!isMomoSender(title)) return emptyList()
        val body = bigText?.takeIf { it.isNotBlank() } ?: text?.takeIf { it.isNotBlank() } ?: return emptyList()
        return listOf(Line(title, body, null))
    }

    /** A notification is about several messages at once when its text reads like "3 new messages". */
    fun isSummaryText(text: String?): Boolean =
        text != null && Regex("""^\d+\s+(new\s+)?messages?$""").matches(text.trim().lowercase(Locale.ROOT))
}
