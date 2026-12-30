"""Run real extracted Java public-count methods against deterministic transport/UI queues."""
import pathlib
import subprocess
import shutil
import tempfile

import pytest
from java_source import java_block

ROOT = pathlib.Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TMessagesProj/src/main/java/app/exteraless/stats/ActiveInstallStats.java"

@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
def test_shared_public_counts_cache_and_coalescing():
    source = SOURCE.read_text()
    methods = "\n".join(java_block(source, method) for method in (
        "public static final class Counts",
        "public static Counts cachedCounts()",
        "public static void fetchCounts(Consumer<Counts> callback)",
        "public static void fetchCounts(boolean force, Consumer<Counts> callback)",
        "private static long integer(JSONObject json, String key)",
    ))
    java = """
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
public class Harness {
    static Object LOCK = new Object();
    static boolean countsQueued;
    static final long COUNTS_TTL_MS = TimeUnit.MINUTES.toMillis(5);
    static ArrayList<Consumer<Counts>> countsCallbacks = new ArrayList<>();
    static Counts cachedCounts;
    static long countsFetchedAt;
    static boolean available = true;
    static boolean isAvailable() { return available; }
    static class SystemClock { static long now = 100; static long elapsedRealtime() { return now; } }
    static Queue<Runnable> jobs = new ArrayDeque<>();
    static Queue<Runnable> callbacks = new ArrayDeque<>();
    static class Worker { void execute(Runnable r) { jobs.add(r); } }
    static Worker WORKER = new Worker();
    static class AndroidUtilities { static void runOnUIThread(Runnable r) { callbacks.add(r); } }
    static class JSONObject {
        Object get(String s) { return s.equals("asOf") ? 100L : count; }
    }
    static String createRequest(String path, Object body) {
        check(path.equals("/v1/counts") && body == null, "public GET");
        return path;
    }
    static long count = 12;
    static boolean fail;
    static int network;
    static JSONObject request(String unused) { network++; return fail ? null : new JSONObject(); }
    static void check(boolean value, String name) { if (!value) throw new AssertionError(name); }
    static void drain() { while (!jobs.isEmpty()) jobs.remove().run(); while (!callbacks.isEmpty()) callbacks.remove().run(); }
""" + methods + """
    public static void main(String[] args) {
        List<Counts> out = new ArrayList<>();
        fetchCounts(out::add); fetchCounts(out::add);
        check(jobs.size() == 1 && out.isEmpty(), "coalesced outstanding");
        drain();
        check(network == 1 && out.size() == 2 && out.get(0) == out.get(1), "same shared result");
        check(cachedCounts().active30d == 12, "immediate cached number");
        fetchCounts(out::add); drain();
        check(network == 1 && out.get(2).active30d == 12, "fresh cache no duplicate request");
        count = 15; fetchCounts(true, out::add); fetchCounts(out::add); drain();
        check(network == 2 && cachedCounts().active30d == 15 && out.get(3) == out.get(4),
                "manual refresh updates cache and concurrent readers");
        fail = true; SystemClock.now += COUNTS_TTL_MS; fetchCounts(out::add); drain();
        check(network == 3 && out.get(5) == null && cachedCounts().active30d == 15, "failure preserves last known number");
        fail = false; count = 17; fetchCounts(out::add); drain();
        check(network == 4 && cachedCounts().active30d == 17, "failure does not mark cache fresh");
        available = false; fetchCounts(true, out::add); drain();
        check(network == 4 && out.get(7) == null, "unconfigured service makes no requests");
    }
}
"""
    with tempfile.TemporaryDirectory() as temp:
        path = pathlib.Path(temp) / "Harness.java"
        path.write_text(java)
        subprocess.run(["javac", "-d", temp, str(path)], check=True)
        subprocess.run(["java", "-cp", temp, "Harness"], check=True)
