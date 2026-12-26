// Direct method extraction: the actual production UserConfig identity fields,
// getters, replacement, loadConfig, clearConfig, and setCurrentUser execute here.
// Only persistence, Telegram user data, and unrelated controller callbacks are faked.
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public class UserConfigAccountSessionFixture {
    static TLRPC.User user(long id) { return new TLRPC.User(id); }
    static void expect(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
    static void active(UserConfig config, UserConfig.AccountSession token, long uid) {
        expect(token.userId == uid && config.getClientUserId() == uid && config.clientUserId == uid,
                "UID and session snapshot agree");
        expect(config.isClientActivated() && config.matchesAccountSession(token),
                "active session matches");
        expect(config.getAccountSession() == token, "stable session object");
    }
    static void inactive(UserConfig config, UserConfig.AccountSession token) {
        expect(token.userId == 0L && config.getClientUserId() == 0L && config.clientUserId == 0L,
                "inactive token and UID agree");
        expect(!config.isClientActivated() && !config.matchesAccountSession(token)
                && !config.matchesAccountSession(null), "inactive token is never authorized");
    }
    static void refresh() {
        UserConfig c = UserConfig.getInstance(0);
        inactive(c, c.getAccountSession());
        c.setCurrentUser(user(101));
        var admitted = c.getAccountSession();
        active(c, admitted, 101L);
        TLRPC.User profile = user(101);
        profile.premium = true;
        c.setCurrentUser(profile);
        active(c, admitted, 101L);
        expect(c.premiumCalls == 2, "normal profile callback preserved");
    }
    static void clearRelogin() {
        UserConfig c = UserConfig.getInstance(0);
        c.setCurrentUser(user(101));
        var old = c.getAccountSession();
        c.prefs.onClear = () -> {
            expect(!c.matchesAccountSession(old), "old authorization already invalid before preference callbacks");
            inactive(c, c.getAccountSession());
        };
        c.clearConfig();
        inactive(c, c.getAccountSession());
        var cleared = c.getAccountSession();
        expect(cleared != old, "clear rotates token");
        c.clearConfig();
        expect(c.getAccountSession() != cleared, "explicit clear always rotates, even inactive");
        c.setCurrentUser(user(101));
        var next = c.getAccountSession();
        active(c, next, 101L);
        expect(next != old && !c.matchesAccountSession(old), "same UID relog cannot revive old token");
        expect(c.savedConfigs == 2, "normal clear saves still run");
    }
    static void differentUid() {
        UserConfig c = UserConfig.getInstance(0);
        c.setCurrentUser(user(101));
        var a = c.getAccountSession();
        c.setCurrentUser(user(202));
        var b = c.getAccountSession();
        active(c, b, 202L);
        expect(!c.matchesAccountSession(a), "different UID retires token");
        c.setCurrentUser(user(101));
        active(c, c.getAccountSession(), 101L);
        expect(!c.matchesAccountSession(a) && !c.matchesAccountSession(b), "A-B-A cannot revive old token");
    }
    static void crossSlot() {
        UserConfig a = UserConfig.getInstance(0), b = UserConfig.getInstance(1);
        a.setCurrentUser(user(101));
        b.setCurrentUser(user(101));
        var sa = a.getAccountSession();
        var sb = b.getAccountSession();
        active(a, sa, 101);
        active(b, sb, 101);
        expect(sa != sb && !a.matchesAccountSession(sb) && !b.matchesAccountSession(sa),
                "same UID in different slots cannot authorize another slot");
        a.clearConfig();
        active(b, sb, 101);
    }
    static void load() {
        UserConfig c = UserConfig.getInstance(0);
        var empty = c.getAccountSession();
        c.prefs.values.put("user", "101");
        c.loadConfig();
        var loaded = c.getAccountSession();
        active(c, loaded, 101);
        expect(loaded != empty, "first persistent identity creates process-local session");
        c.prefs.values.put("user", "202");
        c.loadConfig();
        active(c, loaded, 101);
        expect(c.premiumCalls == 1, "idempotent load keeps existing session");
        c.clearConfig();
        c.setCurrentUser(user(101));
        expect(!c.matchesAccountSession(loaded), "persisted UID relog invalidates original load");
    }
    static void preload() {
        UserConfig a = UserConfig.getInstance(0), b = UserConfig.getInstance(1);
        a.setCurrentUser(user(101));
        var before = a.getAccountSession();
        a.prefs.values.put("user", "202");
        a.loadConfig();
        active(a, a.getAccountSession(), 202);
        expect(!a.matchesAccountSession(before), "load with replacement identity rotates token");
        b.setCurrentUser(user(101));
        var preexisting = b.getAccountSession();
        b.loadConfig();
        active(b, preexisting, 101);
    }
    static void atomicCapture() throws Exception {
        UserConfig c = UserConfig.getInstance(0);
        c.setCurrentUser(user(101));
        var first = c.getAccountSession();
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread writer = new Thread(() -> {
            try {
                for (int i = 0; i < 2000; i++) {
                    c.clearConfig();
                    c.setCurrentUser(user(i % 2 == 0 ? 101 : 202));
                }
            } catch (Throwable ex) { error.set(ex); }
        });
        writer.start();
        while (writer.isAlive()) c.verifyAtomicCapture();
        writer.join();
        c.verifyAtomicCapture();
        if (error.get() != null) throw new AssertionError(error.get());
        expect(!c.matchesAccountSession(first), "concurrent clear/relogin never revives first token");
    }
    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "refresh": refresh(); break;
            case "clear-relogin": clearRelogin(); break;
            case "different-uid": differentUid(); break;
            case "cross-slot": crossSlot(); break;
            case "load": load(); break;
            case "preload": preload(); break;
            case "atomic-capture": atomicCapture(); break;
            default: throw new AssertionError("unknown scenario");
        }
        System.out.println("PASS: actual UserConfig account session lifecycle (" + args[0] + ")");
    }
}

class UserConfig {
    static final int MAX_ACCOUNT_COUNT = 2;
    static int selectedAccount;
    private static final UserConfig[] INSTANCES = {new UserConfig(0), new UserConfig(1)};
    static UserConfig getInstance(int slot) { return INSTANCES[slot]; }
    final int currentAccount;
    final SharedPreferences prefs = new SharedPreferences();
    int premiumCalls, savedConfigs;
    UserConfig(int slot) { currentAccount = slot; }
    SharedPreferences getPreferences() { return prefs; }
    void checkPremiumSelf(TLRPC.User previous, TLRPC.User next) {
        if (next == null) throw new AssertionError("unexpected null premium update");
        premiumCalls++;
    }
    void resetSavedPassword() {}
    void saveConfig(boolean withFile) { savedConfigs++; }

    // PRODUCTION_IDENTITY_FIELDS_AND_METHODS

    void verifyAtomicCapture() {
        // Acquire the actual production monitor, then verify the UID/token pair
        // and activation state cannot be changed by a concurrent clear or login.
        synchronized (sync) {
            AccountSession session = getAccountSession();
            long uid = getClientUserId();
            if (session.userId != uid || clientUserId != uid
                    || matchesAccountSession(session) != (uid > 0)
                    || isClientActivated() != (uid > 0)) {
                throw new AssertionError("non-atomic identity capture");
            }
        }
    }
}

class SharedPreferences {
    final Map<String, Object> values = new HashMap<>();
    Runnable onClear;
    int getInt(String k, int v) { return ((Number) values.getOrDefault(k, v)).intValue(); }
    long getLong(String k, long v) { return ((Number) values.getOrDefault(k, v)).longValue(); }
    boolean getBoolean(String k, boolean v) { return (Boolean) values.getOrDefault(k, v); }
    String getString(String k, String v) { return (String) values.getOrDefault(k, v); }
    boolean contains(String k) { return values.containsKey(k); }
    SharedPreferences edit() { return this; }
    SharedPreferences clear() { values.clear(); return this; }
    void apply() { if (onClear != null) onClear.run(); }
}
class AccountInstance {
    static AccountInstance getInstance(int slot) { return new AccountInstance(slot); }
    final int slot;
    AccountInstance(int slot) { this.slot = slot; }
    UserConfig getUserConfig() { return UserConfig.getInstance(slot); }
}
class SharedConfig { static void clearConfig() {} }
class FileLog { static void e(Exception ex) { throw new AssertionError(ex); } }
class AndroidUtilities {
    static long getPrefIntOrLong(SharedPreferences prefs, String key, long fallback) {
        return prefs.getLong(key, fallback);
    }
}
class Base64 {
    static final int DEFAULT = 0;
    static byte[] decode(String text, int flags) { return text.getBytes(StandardCharsets.UTF_8); }
}
class SerializedData {
    final byte[] bytes;
    SerializedData(byte[] bytes) { this.bytes = bytes; }
    int readInt32(boolean exception) { return 0; }
    void cleanup() {}
    String text() { return new String(bytes, StandardCharsets.UTF_8); }
}
class TLRPC {
    static class User {
        final long id;
        boolean premium;
        User(long id) { this.id = id; }
        static User TLdeserialize(SerializedData data, int constructor, boolean exception) {
            return "none".equals(data.text()) ? null : new User(Long.parseLong(data.text()));
        }
    }
    static class TL_help_termsOfService {
        static TL_help_termsOfService TLdeserialize(SerializedData data, int constructor, boolean exception) {
            return new TL_help_termsOfService();
        }
    }
}
class TL_account {
    static class tmpPassword {
        static tmpPassword TLdeserialize(SerializedData data, int constructor, boolean exception) {
            return new tmpPassword();
        }
    }
}
