import java.util.ArrayDeque;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

@interface Keep {}
class TLObject {}
interface RequestDelegate {}
interface RequestDelegateInternal {}
interface QuickAckDelegate {}
interface WriteToSocketDelegate {}

class Utilities {
    static final StageQueue stageQueue = new StageQueue();
    static final class StageQueue {
        final ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        void postRunnable(Runnable task) { jobs.add(task); }
        void drain() { while (!jobs.isEmpty()) jobs.removeFirst().run(); }
    }
}

class UserConfig {
    static final class AccountSession { final long userId = 41; }
    AccountSession session = new AccountSession();
    boolean matchesAccountSession(AccountSession expected) { return session == expected; }
}

class ConnectionsManager {
    static final ConnectionsManager self = new ConnectionsManager();
    static final int DEFAULT_DATACENTER_ID = Integer.MAX_VALUE;
    static final int ConnectionTypeGeneric = 1;
    final UserConfig config = new UserConfig();
    final AtomicInteger lastRequestToken = new AtomicInteger(1);
    int admitted;
    static ConnectionsManager getInstance(int num) { return self; }
    UserConfig getUserConfig() { return config; }

    // ACTUAL_ENTRYPOINT
    // ACTUAL_REGISTRY
    // ACTUAL_JNI_CALLBACKS

    void sendRequestInternal(TLObject object, RequestDelegate completion, Object timestamp, Object ack, Object socket,
                             int flags, int dc, int type, boolean immediate, int requestToken,
                             UserConfig.AccountSession expected, BooleanSupplier stillAllowed, Runnable definitelyUnsent) {
        admitted++;
        listen(requestToken, null, null, null, expected, stillAllowed, definitelyUnsent);
    }
}

class CloudStageSessionFixture {
    static void expect(boolean good) { if (!good) throw new AssertionError(); }
    public static void main(String[] args) {
        var cm = ConnectionsManager.self;
        var config = cm.config;
        var rejected = new AtomicInteger();
        int first = cm.sendRequestForAccountSession(new TLObject(), config.session, null, rejected::incrementAndGet);
        expect(cm.admitted == 0 && rejected.get() == 0);
        config.session = new UserConfig.AccountSession();
        Utilities.stageQueue.drain();
        expect(rejected.get() == 1 && cm.admitted == 0);
        expect(!ConnectionsManager.isRequestAccountSessionCurrent(0, first, true));

        boolean[] consent = {true};
        int second = cm.sendRequestForAccountSession(new TLObject(), config.session, () -> consent[0], null, rejected::incrementAndGet);
        Utilities.stageQueue.drain();
        expect(cm.admitted == 1 && ConnectionsManager.isRequestAccountSessionCurrent(0, second, true));
        consent[0] = false;
        expect(!ConnectionsManager.isRequestAccountSessionCurrent(0, second, true));
        expect(ConnectionsManager.isRequestAccountSessionCurrent(0, second, false));
        config.session = new UserConfig.AccountSession();
        expect(!ConnectionsManager.isRequestAccountSessionCurrent(0, second, false));
        ConnectionsManager.onRequestDefinitelyUnsent(0, second);
        ConnectionsManager.onRequestDefinitelyUnsent(0, second);
        expect(rejected.get() == 2 && !ConnectionsManager.isRequestAccountSessionCurrent(0, second, false));

        cm.sendRequestForAccountSession(new TLObject(), config.session, () -> { throw new IllegalStateException(); }, null, rejected::incrementAndGet);
        Utilities.stageQueue.drain();
        expect(cm.admitted == 1 && rejected.get() == 3);
    }
}
