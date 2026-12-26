package tw.nekomimi.nekogram.helpers;

import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/**
 * Bounded worker for local, side-effect-free backup input/payload preparation.
 * Each instance has one running task and one queued task, permitting immediate
 * continuations without building a backlog if a previous operation timed out.
 */
final class CloudPayloadWorker {
    private final ThreadPoolExecutor executor;

    CloudPayloadWorker() {
        this("cloud-payload");
    }

    CloudPayloadWorker(String threadName) {
        Objects.requireNonNull(threadName, "threadName");
        executor = new ThreadPoolExecutor(
                1, 1, 30L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1), runnable -> {
                    Thread thread = new Thread(runnable, threadName);
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
    }

    /**
     * Submit pure work. A result (or its failure cause) arrives on the worker;
     * callers must marshal it to their owner thread. Rejection is synchronous,
     * and the returned cancellation action is safe to invoke repeatedly.
     */
    <T> Runnable submit(Callable<T> work, BiConsumer<T, Throwable> completion) {
        Objects.requireNonNull(work, "work");
        Objects.requireNonNull(completion, "completion");
        FutureTask<T> task = new FutureTask<T>(work) {
            @Override
            protected void done() {
                // cancel(false) may invoke done on the caller's thread, and
                // deliberately does not interrupt work that has already started.
                if (isCancelled()) return;
                T value = null;
                Throwable failure = null;
                try {
                    value = get();
                } catch (ExecutionException error) {
                    failure = error.getCause();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    failure = error;
                }
                completion.accept(value, failure);
            }
        };
        try {
            executor.execute(task);
        } catch (RuntimeException | Error rejected) {
            // If enqueue failed after a partial handoff, the task is still
            // pure; suppress its result and remove it if it remains queued.
            task.cancel(false);
            executor.remove(task);
            throw rejected;
        }
        return () -> {
            task.cancel(false);
            executor.remove(task);
        };
    }
}
