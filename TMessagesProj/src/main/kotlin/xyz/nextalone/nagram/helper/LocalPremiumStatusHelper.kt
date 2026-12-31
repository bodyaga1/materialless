package xyz.nextalone.nagram.helper

import androidx.core.content.edit
import com.google.gson.Gson
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import java.util.concurrent.ConcurrentHashMap
import tw.nekomimi.nekogram.NekoConfig
import xyz.nextalone.nagram.NaConfig

data class LocalEmojiStatusData(
    var documentId: Long?, var until: Int?
)

object LocalPremiumStatusHelper {
    const val KEY_PREFIX = "useLocalEmojiStatusData_"

    private val GSON = Gson()
    private val dataMap = ConcurrentHashMap<Long, LocalEmojiStatusData>()
    private val loadedUsers: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    @JvmStatic
    fun getDocumentId(user: TLRPC.User?): Long? = getStatus(user)?.documentId

    /** Identifies an ornament cached in User independently of whether it is still visible. */
    @JvmStatic
    fun getStoredDocumentId(user: TLRPC.User?): Long? {
        if (user == null || !isLocalUser(user.id)) return null
        // A disabled feature must not migrate an unscoped legacy value to another account.
        if (!loadedUsers.contains(user.id) && NaConfig.getPreferences().contains(KEY_PREFIX + user.id)) {
            initForUser(user.id)
        }
        return dataMap[user.id]?.documentId
    }

    @JvmStatic
    fun getStatus(user: TLRPC.User?): LocalEmojiStatusData? {
        if (!NekoConfig.localPremium.Bool()) return null
        if (user == null || !isLocalUser(user.id)) return null

        val data = getDataForUser(user.id) ?: return null
        val until = data.until ?: 0
        if (until != 0 && until <= (System.currentTimeMillis() / 1000).toInt()) {
            return null
        }
        return data
    }

    private fun getDataForUser(userId: Long): LocalEmojiStatusData? {
        if (userId == 0L) return null
        initForUser(userId)
        return dataMap[userId]
    }

    @JvmStatic
    fun isLocalUser(userId: Long): Boolean {
        for (i in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            if (UserConfig.getInstance(i).isClientActivated &&
                UserConfig.getInstance(i).getClientUserId() == userId
            ) {
                return true
            }
        }
        return false
    }

    @JvmStatic
    fun initForUser(userId: Long, force: Boolean = false) {
        if (!loadedUsers.add(userId) && !force) return

        try {
            val userKey = KEY_PREFIX + userId

            var jsonStr = NaConfig.getPreferences().getString(userKey, null)

            if (jsonStr == null) {
                val legacyJson = NaConfig.useLocalEmojiStatusData.String()
                if (legacyJson.isNotEmpty()) {
                    jsonStr = legacyJson
                    NaConfig.getPreferences().edit { putString(userKey, jsonStr) }
                }
            }

            val parsed = if (!jsonStr.isNullOrEmpty()) {
                GSON.fromJson(jsonStr, LocalEmojiStatusData::class.java)
            } else {
                null
            }
            if (parsed != null) {
                dataMap[userId] = parsed
            } else {
                dataMap.remove(userId)
            }
        } catch (_: Exception) {
            dataMap.remove(userId)
        }
    }

    @JvmStatic
    fun apply(status: TLRPC.EmojiStatus?) {
        apply(UserConfig.selectedAccount, status)
    }

    @JvmStatic
    fun apply(currentAccount: Int, status: TLRPC.EmojiStatus?) {
        if (!NekoConfig.localPremium.Bool()) return

        val userId = UserConfig.getInstance(currentAccount).getClientUserId()
        if (userId == 0L) return

        val userKey = KEY_PREFIX + userId

        if (status == null || status is TLRPC.TL_emojiStatusEmpty) {
            dataMap.remove(userId)
            NaConfig.getPreferences().edit { putString(userKey, "") }
            app.exteraless.premium.SharedLocalPremium.appearanceChanged(currentAccount)
            return
        }

        var documentId: Long? = null
        var until: Int? = null
        when (status) {
            is TLRPC.TL_emojiStatus -> {
                documentId = status.document_id
                until = if ((status.flags and 1) != 0) status.until else null
            }

            is TLRPC.TL_emojiStatusCollectible -> {
                documentId = status.document_id
                until = if ((status.flags and 1) != 0) status.until else null
            }
        }

        val localData = LocalEmojiStatusData(documentId, until)
        dataMap[userId] = localData
        NaConfig.getPreferences().edit { putString(userKey, GSON.toJson(localData)) }
        app.exteraless.premium.SharedLocalPremium.appearanceChanged(currentAccount)
    }
}
