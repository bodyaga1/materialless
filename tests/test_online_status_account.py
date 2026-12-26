"""Execute the production online-color methods for different account owners on the JVM."""

import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block


ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_online_colors_use_the_cell_account(tmp_path):
    source = (JAVA / "tw/nekomimi/nekogram/utils/AndroidUtil.java").read_text()
    methods = "\n".join(java_block(source, method) for method in (
        "public static int getOnlineColor(TLRPC.User user,",
        "public static int getOnlineColor(int account,",
    ))
    program = """
class PresenceOwnerTest {
    static class NaConfig {
        static final NaConfig INSTANCE = new NaConfig();
        boolean enabled = true;
        class Pref { boolean Bool() { return enabled; } }
        Pref getShowOnlineStatus() { return new Pref(); }
    }
    static class TLRPC {
        static class Status { int expires; }
        static class User {
            long id;
            boolean bot, self;
            Status status;
            User(long id, int expires) {
                this.id = id;
                this.status = new Status();
                this.status.expires = expires;
            }
        }
    }
    static class Theme {
        interface ResourcesProvider {}
        static final int key_chats_onlineCircle = 1;
        static int getColor(int key, ResourcesProvider provider) { return 0xff00cc00; }
    }
    static class Color {
        static int argb(int a, int r, int g, int b) {
            return a << 24 | r << 16 | g << 8 | b;
        }
    }
    static class UserConfig { static int selectedAccount = 0; }
    static class MessagesController {
        static final MessagesController[] accounts = {new MessagesController(), new MessagesController()};
        java.util.Map<Long, Boolean> onlinePrivacy = new java.util.HashMap<>();
        static MessagesController getInstance(int a) { return accounts[a]; }
    }
    static class ConnectionsManager {
        static final ConnectionsManager[] accounts = {new ConnectionsManager(), new ConnectionsManager()};
        int time = 100_000;
        static ConnectionsManager getInstance(int a) { return accounts[a]; }
        int getCurrentTime() { return time; }
    }

    PRODUCTION_METHODS

    static void same(int expect, int actual) {
        if (expect != actual) {
            throw new AssertionError("Expected " + Integer.toHexString(expect) + " got " + Integer.toHexString(actual));
        }
    }
    public static void main(String[] args) {
        final int green = 0xff00cc00, yellow = Color.argb(255, 234, 234, 30);
        final int orange = Color.argb(255, 234, 132, 30), red = Color.argb(255, 234, 30, 30);
        TLRPC.User user = new TLRPC.User(42, -100);
        MessagesController.getInstance(0).onlinePrivacy.put(42L, true);
        same(green, getOnlineColor(0, user, null));
        same(0, getOnlineColor(1, user, null));
        same(green, getOnlineColor(user, null)); // legacy callers still use selected account
        UserConfig.selectedAccount = 1;
        same(0, getOnlineColor(user, null));
        same(green, getOnlineColor(0, user, null)); // an existing cell retains account 0

        user.status.expires = 99_999;
        ConnectionsManager.getInstance(0).time = 99_998;
        ConnectionsManager.getInstance(1).time = 100_000;
        same(green, getOnlineColor(0, user, null));
        same(yellow, getOnlineColor(1, user, null));
        ConnectionsManager.getInstance(1).time = 101_000;
        same(orange, getOnlineColor(1, user, null));
        ConnectionsManager.getInstance(1).time = 102_000;
        same(red, getOnlineColor(1, user, null));
        ConnectionsManager.getInstance(1).time = 104_000;
        same(0, getOnlineColor(1, user, null));

        same(0, getOnlineColor(0, null, null));
        user.status = null;
        same(0, getOnlineColor(0, user, null));
        user.status = new TLRPC.Status();
        user.status.expires = 200_000;
        user.bot = true;
        same(0, getOnlineColor(0, user, null));
        user.bot = false;
        user.self = true;
        same(0, getOnlineColor(0, user, null));
        user.self = false;
        NaConfig.INSTANCE.enabled = false;
        same(0, getOnlineColor(0, user, null));
    }
}
""".replace("PRODUCTION_METHODS", methods)
    harness = tmp_path / "PresenceOwnerTest.java"
    harness.write_text(program, encoding="utf-8")
    subprocess.run(["java", str(harness)], check=True, timeout=30)


def test_dialog_and_message_cells_use_their_own_accounts():
    for filename, user, calls in (("DialogCell.java", "user", 3), ("ChatMessageCell.java", "currentUser", 1)):
        source = (JAVA / "org/telegram/ui/Cells" / filename).read_text()
        assert source.count(f"AndroidUtil.getOnlineColor(currentAccount, {user}, resourcesProvider)") == calls
        assert f"AndroidUtil.getOnlineColor({user}, resourcesProvider)" not in source
