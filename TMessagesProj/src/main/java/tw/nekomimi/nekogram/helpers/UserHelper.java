package tw.nekomimi.nekogram.helpers;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BaseController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

public class UserHelper extends BaseController {

    private static final UserHelper[] Instance = new UserHelper[UserConfig.MAX_ACCOUNT_COUNT];

    public UserHelper(int num) {
        super(num);
    }

    public static UserHelper getInstance(int num) {
        UserHelper localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (UserHelper.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new UserHelper(num);
                }
            }
        }
        return localInstance;
    }

    void resolveUser(String userName, long userId, UserConfig.AccountSession session,
                     Utilities.Callback<TLRPC.User> callback) {
        if (!getUserConfig().matchesAccountSession(session)) {
            callback.run(null);
            return;
        }
        TLRPC.TL_contacts_resolveUsername req = new TLRPC.TL_contacts_resolveUsername();
        req.username = userName;
        getConnectionsManager().sendRequestForAccountSession(req, session, (response, error) ->
                AndroidUtilities.runOnUIThread(() -> {
                    // A prior login's bot lookup must not populate a replacement session's caches.
                    if (error != null || !getUserConfig().matchesAccountSession(session)
                            || !(response instanceof TLRPC.TL_contacts_resolvedPeer resolved)
                            || !(resolved.peer instanceof TLRPC.TL_peerUser)
                            || resolved.peer.user_id != userId) {
                        callback.run(null);
                        return;
                    }
                    getMessagesController().putUsers(resolved.users, false);
                    getMessagesController().putChats(resolved.chats, false);
                    getMessagesStorage().putUsersAndChats(resolved.users, resolved.chats, true, true);
                    callback.run(getMessagesController().getUser(userId));
                }), () -> AndroidUtilities.runOnUIThread(() -> callback.run(null)));
    }
}
