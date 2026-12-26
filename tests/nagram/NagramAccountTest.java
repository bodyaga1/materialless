import java.util.*;
import java.util.function.Consumer;
import org.telegram.messenger.*;
import org.telegram.tgnet.*;
import org.telegram.ui.Components.BulletinFactory;
import tw.nekomimi.nekogram.NekoConfig;
import xyz.nextalone.nagram.NaConfig;
import xyz.nextalone.nagram.helper.*;

public class NagramAccountTest {
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    int currentAccount;
    Object resourcesProvider;
    static class Container {Object getContext(){return this;}}
    final Container containerView = new Container();
    final TLRPC.TL_messages_stickerSet stickerSet = new TLRPC.TL_messages_stickerSet();
    static class Page {int selectedColor=3;long selectedEmoji=77;}
    final Page namePage = new Page(), profilePage = new Page();
    boolean applying, isChannel, isFinished;
    long localColorOwnerId;
    UserConfig getUserConfig(){return UserConfig.getInstance(currentAccount);}
    void finishFragment(){}
    TLRPC.EmojiStatus new_emoji_status;
    void dismiss() {}
    void copyPrompt() {
        // STICKER_CALL
    }
    // COLOR_CALL
    void initializeColorScreen() {
        // INIT_COLOR_OWNER
    }
    void applyStatus() {
        // STATUS_CALL
    }
    static class StickersDialogs {
        interface Done {void run(boolean success);}
        interface Name {void run(CharSequence title, Done done);}
        static Consumer<CharSequence> shortName;
        static Name name;
        static void showShortNameEditorDialog(Object provider,Object context,Consumer<CharSequence> callback){shortName=callback;}
        static void showNameEditorDialog(Object set,Object provider,Object context,Name callback){name=callback;}
    }
    static void sticker(String scenario) {
        if (scenario.equals("sticker-logout")) UserConfig.getInstance(0).owner = 0;
        StickerSetHelper.INSTANCE.copyStickerSet("new_pack", "New pack", new TLRPC.TL_messages_stickerSet(), 0);
        ConnectionsManager original = ConnectionsManager.getInstance(0);
        if (scenario.equals("sticker-logout")) {
            check(original.requests.isEmpty(), "Logged-out helper sent a sticker creation request");
            return;
        }
        check(original.requests.size() == 1 && ConnectionsManager.getInstance(1).requests.isEmpty(), "Sticker request used another account");
        if (!scenario.equals("sticker-active")) UserConfig.selectedAccount = 1;
        boolean error = scenario.startsWith("sticker-error");
        boolean oldBeforeUI = scenario.equals("sticker-owner-response") || scenario.equals("sticker-owner-ui") || scenario.equals("sticker-error-owner");
        if (scenario.equals("sticker-owner-response")) UserConfig.getInstance(0).owner = 300;
        original.callback.run(error ? null : new TLRPC.TL_messages_stickerSet(), error ? new TLRPC.TL_error() : null);
        if (scenario.equals("sticker-owner-ui") || scenario.equals("sticker-error-owner")) UserConfig.getInstance(0).owner = 300;
        AndroidUtilities.drainUI();
        check(MediaDataController.getInstance(0).toggles == (!error && !oldBeforeUI ? 1 : 0), "Sticker result crossed owners or lost the source account");
        if (scenario.equals("sticker-owner-delayed")) UserConfig.getInstance(0).owner = 300;
        AndroidUtilities.drainDelayed();
        boolean notify = !error && !oldBeforeUI && !scenario.equals("sticker-owner-delayed");
        check(NotificationCenter.getInstance(0).events == (notify ? 1 : 0) && NotificationCenter.getInstance(1).events == 0,
                "Sticker-created event reached another account or replacement owner");
        check(BulletinFactory.errors == (error && !oldBeforeUI ? 1 : 0), "A stale error appeared for another owner");
    }
    static void prompt(String scenario) {
        NagramAccountTest screen = new NagramAccountTest();
        screen.copyPrompt();
        UserConfig.selectedAccount = 1;
        if (scenario.equals("prompt-owner-title")) UserConfig.getInstance(0).owner = 300;
        StickersDialogs.shortName.accept("new_pack");
        if (scenario.equals("prompt-owner-title")) {
            check(StickersDialogs.name == null, "Old copy prompt opened a title dialog for another owner");
            return;
        }
        if (scenario.equals("prompt-owner-submit")) UserConfig.getInstance(0).owner = 300;
        ArrayList<Boolean> completed = new ArrayList<>();
        StickersDialogs.name.run("New pack", completed::add);
        boolean active = scenario.equals("prompt-switched");
        check(ConnectionsManager.getInstance(0).requests.size() == (active ? 1 : 0)
                        && ConnectionsManager.getInstance(1).requests.isEmpty(), "Copy prompt sent through another account or owner");
        check(completed.equals(Arrays.asList(active)), "Copy prompt reported the wrong completion");
    }
    static void local(String scenario) {
        NagramAccountTest screen = new NagramAccountTest();
        screen.initializeColorScreen();
        TLRPC.User source = new TLRPC.User(100), other = new TLRPC.User(200);
        UserConfig.selectedAccount = 1;
        if (scenario.startsWith("status-stored-")) {
            String sourceKey = LocalPremiumStatusHelper.KEY_PREFIX + 100;
            String otherKey = LocalPremiumStatusHelper.KEY_PREFIX + 200;
            if (scenario.equals("status-stored-after-toggle")) {
                TLRPC.TL_emojiStatus status = new TLRPC.TL_emojiStatus();
                status.document_id = 77;
                screen.new_emoji_status = status;
                screen.applyStatus();
                check(Objects.equals(LocalPremiumStatusHelper.getDocumentId(source), 77L),
                        "Local choice not saved before disabling");
                NekoConfig.localPremium.enabled = false;
            } else if (scenario.equals("status-stored-disabled")) {
                NaConfig.getPreferences().values.put(sourceKey, "{\"documentId\":77,\"until\":0}");
                NaConfig.useLocalEmojiStatusData.value = "{\"documentId\":99,\"until\":0}";
                NekoConfig.localPremium.enabled = false;
            } else {
                NaConfig.getPreferences().values.put(sourceKey, "{\"documentId\":77,\"until\":1}");
            }
            int[] changesBefore = app.exteraless.premium.SharedLocalPremium.changes.clone();
            check(LocalPremiumStatusHelper.getDocumentId(source) == null,
                    "Disabled or expired ornament still rendered");
            check(Objects.equals(LocalPremiumStatusHelper.getStoredDocumentId(source), 77L),
                    "Stored local ornament not recognized independently of visibility");
            check(LocalPremiumStatusHelper.getStoredDocumentId(other) == null
                            && !NaConfig.getPreferences().contains(otherKey),
                    "Stored lookup migrated an unscoped legacy ornament to another account");
            UserConfig.getInstance(0).owner = 300;
            check(LocalPremiumStatusHelper.getStoredDocumentId(source) == null
                            && LocalPremiumStatusHelper.getStoredDocumentId(new TLRPC.User(300)) == null,
                    "Stored lookup crossed logout or replacement owner");
            check(Arrays.equals(changesBefore, app.exteraless.premium.SharedLocalPremium.changes),
                    "A read triggered appearance publication");
            return;
        }
        if (scenario.equals("color-owner") || scenario.equals("color-finished")) {
            if (scenario.equals("color-owner")) UserConfig.getInstance(0).owner = 300;
            else screen.isFinished = true;
            screen.applyColor();
            check(NaConfig.getPreferences().values.isEmpty(), "A closed color screen or old owner saved local colors");
            return;
        }
        if (scenario.equals("color-legacy-api")) {
            LocalPeerColorHelper.apply(3, 77, 4, 88);
            check(Objects.equals(LocalPeerColorHelper.getColorId(other), 3) && LocalPeerColorHelper.getColorId(source) == null,
                    "Legacy color API did not use the selected account");
            return;
        }
        if (Arrays.asList("status-legacy-api", "status-expired", "status-collectible", "local-disabled", "local-logout").contains(scenario)) {
            TLRPC.TL_emojiStatus status = new TLRPC.TL_emojiStatus();
            status.document_id = 77;
            if (scenario.equals("status-expired")) {status.flags = 1;status.until = 1;}
            if (scenario.equals("local-disabled")) NekoConfig.localPremium.enabled = false;
            if (scenario.equals("local-logout")) UserConfig.getInstance(0).owner = 0;
            screen.new_emoji_status = status;
            if (scenario.equals("status-collectible")) {
                TLRPC.TL_emojiStatusCollectible collectible = new TLRPC.TL_emojiStatusCollectible();
                collectible.document_id = 88;
                screen.new_emoji_status = collectible;
            }
            if (scenario.equals("status-legacy-api")) {
                LocalPremiumStatusHelper.apply(status);
                check(Objects.equals(LocalPremiumStatusHelper.getDocumentId(other), 77L)
                        && LocalPremiumStatusHelper.getDocumentId(source) == null, "Legacy status API did not use the selected account");
            } else {
                screen.applyStatus();
                screen.applyColor();
                check(Objects.equals(LocalPremiumStatusHelper.getDocumentId(source), scenario.equals("status-collectible") ? 88L : null),
                        "Expired status, collectible status, disabled local premium or logout was handled incorrectly");
                if (scenario.startsWith("local-")) check(NaConfig.getPreferences().values.isEmpty(), "Disabled or logged-out helper saved local data");
            }
            return;
        }
        if (scenario.equals("color-switched")) {
            screen.applyColor();
            check(Objects.equals(LocalPeerColorHelper.getColorId(source), 3) && LocalPeerColorHelper.getColorId(other) == null,
                    "Color selected on the old screen was saved for the selected account");
            return;
        }
        if (scenario.equals("status-switched")) {
            TLRPC.TL_emojiStatus status = new TLRPC.TL_emojiStatus();
            status.document_id = 77;
            screen.new_emoji_status = status;
            screen.applyStatus();
            check(Objects.equals(LocalPremiumStatusHelper.getDocumentId(source), 77L) && LocalPremiumStatusHelper.getDocumentId(other) == null,
                    "Source controller saved local status for the selected account");
            return;
        }
        UserConfig.selectedAccount = 0;
        NaConfig.useLocalEmojiStatusData.value = "{\"documentId\":77,\"until\":0}";
        if (scenario.equals("status-empty-persisted")) NaConfig.getPreferences().values.put(LocalPremiumStatusHelper.KEY_PREFIX + 100, "");
        else if (!scenario.equals("status-legacy-migration"))
            LocalPremiumStatusHelper.apply(scenario.equals("status-empty-legacy") ? new TLRPC.TL_emojiStatusEmpty() : null);
        check(Objects.equals(LocalPremiumStatusHelper.getDocumentId(source), scenario.equals("status-legacy-migration") ? 77L : null),
                "Clearing status restored the legacy value, or missing data did not migrate");
    }
    public static void main(String[] args) {
        if (args[0].startsWith("sticker-")) sticker(args[0]);
        else if (args[0].startsWith("prompt-")) prompt(args[0]);
        else local(args[0]);
    }
}
