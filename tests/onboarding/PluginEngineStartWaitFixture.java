import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Exact controller wait extracted without Android or Python; only the clock/startup are fake. */
public class PluginEngineStartWaitFixture {
    static final class android {
        static final class os {
            static final class SystemClock {
                static volatile long now;
                static long elapsedRealtime() { return now; }
            }
        }
    }

    static final class PythonPluginsEngine {
        static final PythonPluginsEngine instance = new PythonPluginsEngine();
        boolean started;
        int calls;
        Consumer<Boolean> lastCallback;
        Consumer<Consumer<Boolean>> onStart;
        static PythonPluginsEngine getInstance() { return instance; }
        boolean isStarted() { return started; }
        void ensureStarted(Object context, Consumer<Boolean> callback) {
            calls++;
            lastCallback = callback;
            if (onStart != null) onStart.accept(callback);
        }
    }

    private final Object appContext = new Object();
    private boolean recoveryUnavailable;
    private boolean isReplacementRecoveryUnavailable() { return recoveryUnavailable; }
    // PRODUCTION_WAIT

    static final long START = 100L, DEADLINE = START + 30_000L;
    static final PythonPluginsEngine engine = PythonPluginsEngine.instance;
    static final PluginEngineStartWaitFixture host = new PluginEngineStartWaitFixture();
    static void clock(long value) { android.os.SystemClock.now = value; }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static void reset() {
        check(!Thread.currentThread().isInterrupted(), "Previous test leaked interruption");
        clock(START);
        host.recoveryUnavailable = false;
        engine.started = false;
        engine.calls = 0;
        engine.lastCallback = null;
        engine.onStart = null;
    }
    static void testFastPath() {
        reset();
        engine.started = true;
        check(host.awaitEngineStarted() && engine.calls == 0, "Already ready engine should not enqueue startup");
        Thread.currentThread().interrupt();
        check(!host.awaitEngineStarted() && Thread.interrupted(), "Pre-interrupted caller stops even with ready engine");
    }
    static void testRecoveryUnavailable() {
        reset();
        host.recoveryUnavailable = true;
        engine.started = true;
        check(!host.awaitEngineStarted() && engine.calls == 0, "Recovery guard overrides already-ready engine");
        engine.started = false;
        check(!host.awaitEngineStarted() && engine.calls == 0, "Recovery guard prevents startup submission");
    }
    static void testTimelyAndLate() {
        reset();
        engine.onStart = callback -> {
            clock(DEADLINE - 1);
            callback.accept(true);
            // The caller was delayed recovering from the synchronous startup submission.
            clock(DEADLINE + 500);
            callback.accept(false);
        };
        check(host.awaitEngineStarted() && engine.calls == 1, "Timely first receipt survives late waiter");
        reset();
        engine.onStart = callback -> { clock(DEADLINE); callback.accept(true); };
        check(!host.awaitEngineStarted(), "Receipt at deadline is too late");
        reset();
        engine.onStart = callback -> { clock(DEADLINE + 1); callback.accept(true); };
        check(!host.awaitEngineStarted(), "Budget starts before ensureStarted submission");
    }
    static void testFirstReceipt() {
        reset();
        engine.onStart = callback -> { callback.accept(false); callback.accept(true); };
        check(!host.awaitEngineStarted(), "Late duplicate true must not revive first failure");
        reset();
        engine.onStart = callback -> { callback.accept(true); callback.accept(false); };
        check(host.awaitEngineStarted(), "Late duplicate false must not replace first success");
    }
    static void testTimeout() {
        reset();
        // Five milliseconds of budget remain after the startup submission.
        engine.onStart = callback -> clock(DEADLINE - 5);
        long start = System.nanoTime();
        check(!host.awaitEngineStarted(), "No startup callback must timeout");
        check(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(2), "Wait restarted its budget after submission");
        Consumer<Boolean> expired = engine.lastCallback;
        clock(DEADLINE + 1);
        expired.accept(true);
        reset();
        engine.onStart = callback -> { expired.accept(true); callback.accept(false); };
        check(!host.awaitEngineStarted(), "Expired callback cannot satisfy a later wait");
    }
    static void testAsyncAndInterrupt() throws Exception {
        reset();
        final Thread[] callbackThread = new Thread[1];
        engine.onStart = callback -> {
            callbackThread[0] = new Thread(() -> callback.accept(true));
            callbackThread[0].start();
        };
        check(host.awaitEngineStarted(), "Actual asynchronous timely callback accepted");
        callbackThread[0].join();
        reset();
        Thread main = Thread.currentThread();
        engine.onStart = callback -> {
            callbackThread[0] = new Thread(() -> {
                try { Thread.sleep(10); } catch (InterruptedException ignored) {}
                main.interrupt();
            });
            callbackThread[0].start();
        };
        check(!host.awaitEngineStarted() && Thread.interrupted(), "Interrupted wait must fail and preserve flag");
        callbackThread[0].join();
        reset();
        Thread.currentThread().interrupt();
        check(!host.awaitEngineStarted() && Thread.interrupted() && engine.calls == 0, "Pre-interrupted wait must not queue startup");
    }
    static void testSchedulingFailure() {
        reset();
        engine.onStart = callback -> { throw new java.util.concurrent.RejectedExecutionException("synthetic"); };
        try {
            host.awaitEngineStarted();
            throw new AssertionError("Startup submission failure must reach migration controller classification");
        } catch (java.util.concurrent.RejectedExecutionException expected) {}
    }
    public static void main(String[] args) throws Exception {
        testFastPath();
        testRecoveryUnavailable();
        testTimelyAndLate();
        testFirstReceipt();
        testTimeout();
        testAsyncAndInterrupt();
        testSchedulingFailure();
        System.out.println("PASS first receipt, monotonic deadline, timely callback/late waiter, timeout, interruption, startup scheduling failure");
    }
}
