import java.lang.reflect.Method;

import com.radolyn.ayugram.utils.AyuGhostUtils;
import com.radolyn.ayugram.utils.AyuState;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import tw.nekomimi.nekogram.NekoConfig;

public class GhostAccountTest {
    static Object call(Class<?> type, String name, int account, Object... arguments) throws Exception {
        for (Method candidate : type.getDeclaredMethods()) {
            if (candidate.getName().equals(name) && candidate.getParameterCount() == arguments.length + 1
                    && candidate.getParameterTypes()[0] == int.class) {
                Object[] parameters = new Object[arguments.length + 1];
                parameters[0] = account;
                System.arraycopy(arguments, 0, parameters, 1, arguments.length);
                return candidate.invoke(null, parameters);
            }
        }
        for (Method candidate : type.getDeclaredMethods()) {
            if (!candidate.getName().equals(name) || candidate.getParameterCount() != arguments.length) continue;
            boolean matches = true;
            for (int i = 0; i < arguments.length; i++) {
                Class<?> parameter = candidate.getParameterTypes()[i];
                if (!parameter.isPrimitive() && arguments[i] != null && !parameter.isInstance(arguments[i])) matches = false;
            }
            if (matches) return candidate.invoke(null, arguments);
        }
        throw new AssertionError("Missing API: " + name);
    }

    static AyuGhostUtils.InterceptResult intercept(int account, TLObject request, RequestDelegate callback) throws Exception {
        return (AyuGhostUtils.InterceptResult) call(AyuGhostUtils.class, "interceptRequest", account, request, callback);
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void flag(String suffix) throws Exception {
        UserConfig.selectedAccount = 0;
        call(AyuState.class, "set" + suffix, 0, true, 2);
        UserConfig.selectedAccount = 1;
        check(!(boolean) call(AyuState.class, "get" + suffix, 1), "Temporary " + suffix + " crossed accounts");
        UserConfig.selectedAccount = 0;
        check((boolean) call(AyuState.class, "get" + suffix, 0), "Another account consumed the first allowance");
        check((boolean) call(AyuState.class, "get" + suffix, 0), "Second allowance was lost");
        check(!(boolean) call(AyuState.class, "get" + suffix, 0), "Allowance did not expire");
        call(AyuState.class, "set" + suffix, 0, true, -1);
        UserConfig.users[0] = 300;
        check(!(boolean) call(AyuState.class, "get" + suffix, 0), "Temporary " + suffix + " crossed owners");
    }

    public static void main(String[] args) throws Exception {
        String scenario = args[0];
        if (scenario.equals("read-flag") || scenario.equals("selection-flag")) {
            flag(scenario.equals("read-flag") ? "AllowReadPacket" : "HideSelection");
            return;
        }
        NekoConfig.sendOnlinePackets.value = true;
        TLRPC.InputPeer peer = new TLRPC.InputPeer();
        peer.user_id = 42;
        UserConfig.selectedAccount = 1;
        if (scenario.equals("schedule")) {
            NekoConfig.sendOnlinePackets.value=false;
            NekoConfig.markReadAfterSend.value=true;
            xyz.nextalone.nagram.NaConfig.INSTANCE.getGhostScheduledSend().value=true;
            TLRPC.TL_messages_sendMessage request=new TLRPC.TL_messages_sendMessage();
            request.peer=peer;request.schedule_date=999;
            intercept(0,request,null);
            check(request.schedule_date==1012,"refresh a delayed send using the source account clock");
            MessagesStorage.getInstance(0).queue.drain();
            check(MessagesStorage.getInstance(0).lookups==0,"queued sends must not mark the source dialog read");
            request.schedule_date=2200;intercept(0,request,null);
            check(request.schedule_date==2200,"preserve future scheduled time");
            request.schedule_date=0;intercept(0,request,null);
            check(request.schedule_date==0,"do not schedule ordinary requests in transit");
            NekoConfig.sendOnlinePackets.value=true;
            request.schedule_date=999;intercept(0,request,null);
            check(request.schedule_date==999,"do not retime ordinary scheduled sends");
            return;
        }
        if (scenario.startsWith("manual-read") || scenario.startsWith("message-read")) {
            if (scenario.startsWith("message-read")) {
                MessageObject message = new MessageObject();
                message.currentAccount = 0;
                message.messageOwner.peer_id = peer;
                AyuGhostUtils.markReadOnServer(message, false);
            } else {
                call(AyuGhostUtils.class, "markReadOnServer", 0, 77, peer, false);
            }
            ConnectionsManager original = ConnectionsManager.getInstance(0);
            check(original.requests.size() == 1 && ConnectionsManager.getInstance(1).requests.isEmpty(),
                    "Manual read used the selected account instead of the source account");
            TLRPC.TL_messages_readHistory unrelated = new TLRPC.TL_messages_readHistory();
            unrelated.peer = peer;
            check(intercept(0, unrelated, null).blockRequest(), "Manual read allowed an unrelated receipt");
            check(!intercept(0, original.requests.get(0), null).blockRequest(), "Manual read was blocked");
            if (scenario.endsWith("-owner")) UserConfig.users[0] = 300;
            original.callbacks.get(0).run(new TLRPC.TL_messages_affectedMessages(), null);
            check(MessagesController.getInstance(1).differences == 0, "Read completion updated another account");
            check(MessagesController.getInstance(0).differences == (scenario.endsWith("-owner") ? 0 : 1),
                    "Read completion crossed owners or lost the original account");
            return;
        }
        TLRPC.TL_messages_sendMessage request = new TLRPC.TL_messages_sendMessage();
        request.peer = peer;
        if (scenario.startsWith("read-after-send")) {
            NekoConfig.markReadAfterSend.value = true;
            intercept(0, request, null);
            if (scenario.endsWith("-owner")) UserConfig.users[0] = 300;
            MessagesStorage.getInstance(0).queue.drain();
            MessagesStorage.getInstance(1).queue.drain();
            check(MessagesStorage.getInstance(1).lookups == 0 && ConnectionsManager.getInstance(1).requests.isEmpty(),
                    "Queued read-after-send queried or sent through another account");
            check(ConnectionsManager.getInstance(0).requests.size() == (scenario.endsWith("-owner") ? 0 : 1),
                    "Queued read-after-send crossed owners or lost the original account");
            return;
        }
        NekoConfig.sendOfflinePacketAfterOnline.value = true;
        int[] completed = {0};
        AyuGhostUtils.InterceptResult result = intercept(0, request, (response, error) -> completed[0]++);
        result.effectiveOnComplete().run(new TLObject(), null);
        if (scenario.endsWith("-owner")) UserConfig.users[0] = 300;
        Utilities.stageQueue.drain();
        Utilities.globalQueue.drain();
        check(completed[0] == 1, "Original completion was lost or duplicated");
        check(ConnectionsManager.getInstance(1).requests.isEmpty(), "Delayed offline status reached another account");
        ConnectionsManager original = ConnectionsManager.getInstance(0);
        check(original.requests.size() == (scenario.endsWith("-owner") ? 0 : 1),
                "Delayed offline status crossed owners or lost the original account");
        if (!original.requests.isEmpty()) check(((TL_account.updateStatus) original.requests.get(0)).offline,
                "Delayed status did not request offline");
    }
}
