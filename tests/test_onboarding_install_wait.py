"""Run the real one-shot installer result handoff against synthetic callbacks."""
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
MAILBOX = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding/OnboardingInstallWait.java"

HARNESS = r"""
package app.exteraless.onboarding;

import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

public class InstallWaitHarness {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    static void early() throws Exception {
        OnboardingInstallWait wait = new OnboardingInstallWait();
        check(wait.complete(true, false), "First callback stored");
        check(!wait.complete(false, true), "Duplicate callback rejected");
        OnboardingInstallWait.Result result = wait.await(0);
        check(result != null && result.ok && !result.duplicate, "First receipt delivered");
        check(result == wait.await(0), "Receipt remains immutable");
    }

    static void betweenTimeoutAndHandoff() throws Exception {
        OnboardingInstallWait wait = new OnboardingInstallWait();
        check(wait.await(10) == null, "A timeout is not a failure receipt");
        check(wait.complete(false, true), "Callback during pending journal write");
        AtomicInteger late = new AtomicInteger();
        OnboardingInstallWait.Result result = wait.handoff(value -> late.incrementAndGet());
        check(result != null && !result.ok && result.duplicate, "Worker retains actual receipt");
        check(late.get() == 0, "No late work armed if receipt already available");
        check(!wait.complete(true, false), "Duplicate after handoff ignored");
        try {
            wait.handoff(value -> late.incrementAndGet());
            throw new AssertionError("A second handoff must be rejected");
        } catch (IllegalStateException expected) {}
    }

    static void late() throws Exception {
        OnboardingInstallWait wait = new OnboardingInstallWait();
        AtomicInteger settled = new AtomicInteger();
        AtomicReference<Thread> invoker = new AtomicReference<>();
        check(wait.await(0) == null, "No premature outcome");
        check(wait.handoff(result -> {
            check(!Thread.holdsLock(wait), "Late continuation must not run under mailbox lock");
            check(!result.ok && !result.duplicate, "Actual late failure preserved");
            invoker.set(Thread.currentThread());
            settled.incrementAndGet();
        }) == null, "Ownership transferred to callback");
        check(settled.get() == 0, "No callback invoked before real result");
        Thread t = new Thread(() -> check(wait.complete(false, false), "First late receipt"));
        t.start(); t.join(3000);
        check(!t.isAlive(), "Late callback did not block");
        check(invoker.get() == t && settled.get() == 1, "Consumer invoked once on completing thread");
        check(!wait.complete(true, false) && settled.get() == 1, "Duplicate late result ignored");
    }

    static void interrupted() throws Exception {
        OnboardingInstallWait wait = new OnboardingInstallWait();
        AtomicBoolean interruption = new AtomicBoolean();
        Thread t = new Thread(() -> {
            Thread.currentThread().interrupt();
            try {
                wait.await(1000);
            } catch (InterruptedException expected) {
                interruption.set(true);
            }
        });
        t.start(); t.join(3000);
        check(interruption.get(), "Interrupt remains observable to worker");
        AtomicInteger late = new AtomicInteger();
        check(wait.handoff(result -> {
            check(result.ok, "Interrupt did not turn install into failure");
            late.incrementAndGet();
        }) == null, "Handoff proceeds after interrupt");
        check(wait.complete(true, false) && late.get() == 1, "Real post-interrupt callback settles");
    }

    static void race() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(3);
        try {
            for (int i = 0; i < 1000; i++) {
                OnboardingInstallWait wait = new OnboardingInstallWait();
                check(wait.await(0) == null, "Mailbox empty at handoff boundary");
                CyclicBarrier start = new CyclicBarrier(3);
                AtomicInteger owners = new AtomicInteger(), firstCallbacks = new AtomicInteger();
                AtomicReference<OnboardingInstallWait.Result> settled = new AtomicReference<>();
                Consumer<OnboardingInstallWait.Result> settle = result -> {
                    check(!Thread.holdsLock(wait), "No continuation under monitor");
                    check(result != null, "Never invent result");
                    settled.set(result);
                    owners.incrementAndGet();
                };
                Future<?> handoff = workers.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    OnboardingInstallWait.Result result = wait.handoff(settle);
                    if (result != null) settle.accept(result);
                    return null;
                });
                Future<?> callback1 = workers.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    if (wait.complete(true, false)) firstCallbacks.incrementAndGet();
                    return null;
                });
                Future<?> callback2 = workers.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    if (wait.complete(false, true)) firstCallbacks.incrementAndGet();
                    return null;
                });
                handoff.get(5, TimeUnit.SECONDS);
                callback1.get(5, TimeUnit.SECONDS);
                callback2.get(5, TimeUnit.SECONDS);
                check(owners.get() == 1 && firstCallbacks.get() == 1, "Exactly one settlement and first receipt");
                OnboardingInstallWait.Result actual = settled.get();
                check(actual != null && actual.ok != actual.duplicate, "First callback identity preserved");
            }
        } finally {
            workers.shutdownNow();
        }
    }

    static void engineReceipt() throws Exception {
        OnboardingInstallWait wait = new OnboardingInstallWait();
        check(wait.complete(false, false, true), "Engine unavailable is an actual receipt");
        check(!wait.complete(false, false), "Later ordinary failure cannot replace the cause");
        OnboardingInstallWait.Result result = wait.await(0);
        check(result != null && !result.ok && !result.duplicate && result.engineUnavailable,
                "Distinct engine-unavailable cause delivered");

        OnboardingInstallWait success = new OnboardingInstallWait();
        success.complete(true, false, true);
        check(success.await(0).ok && !success.await(0).engineUnavailable, "Success retains precedence");
        OnboardingInstallWait duplicate = new OnboardingInstallWait();
        duplicate.complete(false, true, true);
        check(duplicate.await(0).duplicate && !duplicate.await(0).engineUnavailable, "Duplicate retains precedence");
        OnboardingInstallWait ordinary = new OnboardingInstallWait();
        ordinary.complete(false, false);
        check(!ordinary.await(0).engineUnavailable, "Legacy ordinary receipt has no global cause");
    }

    static void engineAfterTimeout() throws Exception {
        OnboardingInstallWait before = new OnboardingInstallWait();
        check(before.await(0) == null, "Unknown timeout is not engine unavailable");
        check(before.complete(false, false, true), "Actual engine failure during journal write");
        AtomicInteger late = new AtomicInteger();
        OnboardingInstallWait.Result actual = before.handoff(value -> late.incrementAndGet());
        check(actual != null && actual.engineUnavailable && late.get()==0, "Original worker retains actual global cause");

        OnboardingInstallWait after = new OnboardingInstallWait();
        check(after.await(0) == null, "No receipt before handoff");
        AtomicReference<OnboardingInstallWait.Result> settled = new AtomicReference<>();
        check(after.handoff(value -> {
            check(!Thread.holdsLock(after), "Late engine result delivered outside monitor");
            late.incrementAndGet();
            settled.set(value);
        }) == null, "Late callback owns settlement");
        Thread t = new Thread(() -> check(after.complete(false, false, true), "First actual late engine failure"));
        t.start(); t.join(3000);
        check(!t.isAlive() && late.get()==1 && settled.get().engineUnavailable, "Late global cause preserved");
        check(!after.complete(false, true) && late.get()==1, "Late duplicate cannot change reason or settle twice");
    }

    static void engineRace() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(3);
        try {
            for(int i=0;i<1000;i++){
                OnboardingInstallWait wait = new OnboardingInstallWait();
                check(wait.await(0)==null, "No synthetic result at handoff");
                CyclicBarrier start = new CyclicBarrier(3);
                AtomicInteger owners = new AtomicInteger();
                AtomicReference<String> winning = new AtomicReference<>(), actual = new AtomicReference<>();
                Consumer<OnboardingInstallWait.Result> settle = result -> {
                    check(!Thread.holdsLock(wait), "Outside monitor");
                    actual.set(result.engineUnavailable ? "engine" : result.duplicate ? "duplicate" : "ordinary");
                    owners.incrementAndGet();
                };
                Future<?> handoff=workers.submit(()->{
                    start.await(5,TimeUnit.SECONDS);
                    OnboardingInstallWait.Result value=wait.handoff(settle);
                    if(value!=null)settle.accept(value);
                    return null;
                });
                Future<?> engine=workers.submit(()->{
                    start.await(5,TimeUnit.SECONDS);
                    if(wait.complete(false,false,true))winning.set("engine");
                    return null;
                });
                Future<?> ordinary=workers.submit(()->{
                    start.await(5,TimeUnit.SECONDS);
                    if(wait.complete(false,false))winning.set("ordinary");
                    return null;
                });
                handoff.get(5,TimeUnit.SECONDS);engine.get(5,TimeUnit.SECONDS);ordinary.get(5,TimeUnit.SECONDS);
                check(owners.get()==1 && winning.get()!=null && winning.get().equals(actual.get()),
                        "First engine/ordinary callback cause delivered exactly once");
            }
        }finally{workers.shutdownNow();}
    }

    public static void main(String[] args) throws Exception {
        switch(args[0]) {
            case "early": early(); break;
            case "between": betweenTimeoutAndHandoff(); break;
            case "late": late(); break;
            case "interrupted": interrupted(); break;
            case "race": race(); break;
            case "engine": engineReceipt(); break;
            case "engine-timeout": engineAfterTimeout(); break;
            case "engine-race": engineRace(); break;
            default: throw new AssertionError(args[0]);
        }
    }
}
"""


@pytest.fixture(scope="module")
def mailbox_jvm(tmp_path_factory):
    java, javac = shutil.which("java"), shutil.which("javac")
    if not java or not javac:
        pytest.skip("JDK required")
    out = tmp_path_factory.mktemp("onboarding-install-wait")
    harness = out / "InstallWaitHarness.java"
    harness.write_text(HARNESS, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(MAILBOX), str(harness)], check=True)
    return java, out


@pytest.mark.parametrize("scenario", ["early", "between", "late", "interrupted", "race", "engine", "engine-timeout", "engine-race"])
def test_install_wait(mailbox_jvm, scenario):
    java, out = mailbox_jvm
    subprocess.run([java, "-ea", "-cp", str(out), "app.exteraless.onboarding.InstallWaitHarness", scenario], check=True, timeout=30)
