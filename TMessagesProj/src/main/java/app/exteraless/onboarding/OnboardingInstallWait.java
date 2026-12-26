package app.exteraless.onboarding;

import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * One-shot installer receipt and waiter-to-late-worker ownership handoff.
 * This class does not settle a session, mutate a journal, or release a source.
 */
final class OnboardingInstallWait {
    static final class Result {
        final boolean ok;
        final boolean duplicate;
        final boolean engineUnavailable;

        Result(boolean ok, boolean duplicate) {
            this(ok, duplicate, false);
        }

        Result(boolean ok, boolean duplicate, boolean engineUnavailable) {
            this.ok = ok;
            this.duplicate = duplicate;
            // Keep the established success/duplicate precedence even if an
            // inconsistent callback supplies more than one outcome.
            this.engineUnavailable = !ok && !duplicate && engineUnavailable;
        }
    }

    private final CountDownLatch delivered = new CountDownLatch(1);
    private Result result;
    private Consumer<Result> lateConsumer;
    private boolean handedOff;

    /** Store only the first callback. A late consumer, if armed, runs outside this monitor. */
    boolean complete(boolean ok, boolean duplicate) {
        return complete(ok, duplicate, false);
    }

    boolean complete(boolean ok, boolean duplicate, boolean engineUnavailable) {
        final Result value;
        final Consumer<Result> consumer;
        synchronized (this) {
            if (result != null) return false;
            result = value = new Result(ok, duplicate, engineUnavailable);
            consumer = lateConsumer;
            lateConsumer = null;
            delivered.countDown();
        }
        if (consumer != null) consumer.accept(value);
        return true;
    }

    /** Return a receipt only if delivered within the wait; null does not imply failure. */
    Result await(long timeoutMillis) throws InterruptedException {
        if (!delivered.await(timeoutMillis, TimeUnit.MILLISECONDS)) return null;
        synchronized (this) {
            return result;
        }
    }

    /**
     * After a timeout/interruption and any pending journal write, either let
     * the caller settle an already-received result or transfer settlement to
     * the first future callback. A non-null return means the consumer was
     * NOT armed. A null return means the caller must perform no further
     * settlement; the consumer owns it, even if it runs before return.
     *
     * Call once, only when await did not return a result. The consumer must
     * arrange background work and handle its own scheduling failures; it may
     * run on the installer callback's UI thread.
     */
    synchronized Result handoff(Consumer<Result> late) {
        Objects.requireNonNull(late, "late consumer");
        if (handedOff) throw new IllegalStateException("Installer wait already handed off");
        handedOff = true;
        if (result != null) return result;
        lateConsumer = late;
        return null;
    }
}
