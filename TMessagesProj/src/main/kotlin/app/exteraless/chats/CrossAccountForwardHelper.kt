package app.exteraless.chats

import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.R
import org.telegram.ui.Components.BulletinFactory

/** Temporarily unavailable: Telegram has no exact cross-account message-ID correlation here.
 * Do not relay, guess by message text/time, or delete anything from either account. */
object CrossAccountForwardHelper {
    @JvmStatic
    @Suppress("UNUSED_PARAMETER")
    fun forward(
        source: Int,
        relay: Int,
        messages: List<MessageObject>,
        targets: List<MessagesStorage.TopicKey>,
        prices: Map<Long, Long>?,
        comment: CharSequence?,
        hideAuthor: Boolean,
        hideCaption: Boolean,
        notify: Boolean,
        scheduleDate: Int,
        scheduleRepeatPeriod: Int,
    ) {
        AndroidUtilities.runOnUIThread {
            BulletinFactory.global().createErrorBulletin(
                LocaleController.getString(R.string.OECrossAccountForwardUnavailable)
            ).show()
        }
    }
}
