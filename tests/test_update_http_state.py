"""Network boundary regressions for optional notes and bounded metadata checks."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
UPDATER = ROOT / "TMessagesProj/src/main/java/app/exteraless/updater/GitHubUpdater.java"


def run_probe(tmp_path, method, main):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = UPDATER.read_text(encoding="utf-8")
    probe = tmp_path / "UpdateHttpProbe.java"
    harness = r"""
import java.util.concurrent.TimeUnit;
public class UpdateHttpProbe {
    // PRODUCTION_METHOD
    static class Release {
        String revisionNotesRu, revisionNotesEn, revisionNotes, revisionNotesLanguage;
    }
    static class TextUtils { static boolean isEmpty(String s) { return s==null||s.isEmpty(); } }
    static int failures, requests;
    static long timeout;
    static class Request {
        static class Builder {
            Builder url(String url) {
                if(url==null||!url.startsWith("https://")) throw new IllegalArgumentException("Invalid note URL");
                return this;
            }
            Builder header(String key,String value) {return this;}
            Request build() {return new Request();}
        }
    }
    static class Client {
        Client newBuilder() {return new Client();}
        Client callTimeout(long time,TimeUnit unit) {timeout=unit.toSeconds(time);return this;}
        Client build() {return this;}
        Call newCall(Request request) {requests++;return new Call();}
    }
    static Client client() {return new Client();}
    static class Call {Response execute() {return new Response();}}
    static class ResponseBody {String string() {return "ok";}}
    static class Response implements AutoCloseable {
        ResponseBody body() {return new ResponseBody();}
        boolean isSuccessful() {return true;}
        int code() {return 200;}
        public void close() {}
    }
    static class FileLog {static void e(String message,Exception error){failures++;}}
    static class JSONArray {JSONArray(String text) {}}
    static class JSONObject {
        JSONObject(){}
        JSONObject(String text){}
        JSONObject put(String key,JSONArray value){return this;}
    }
    public static void main(String[] args) throws Exception {
        // PROBE
    }
}
"""
    probe.write_text(harness.replace("// PRODUCTION_METHOD", java_block(source, method))
                     .replace("// PROBE", main), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "UpdateHttpProbe"], check=True)


def test_malformed_optional_revision_url_is_nonfatal(tmp_path):
    run_probe(tmp_path, "private static void loadRevisionNotes(", """
        Release release=new Release();
        release.revisionNotesRu="not-a-url";
        loadRevisionNotes(release,"ru");
        if(failures!=1||requests!=0||release.revisionNotes!=null) {
            throw new AssertionError("Optional invalid revision notes were not isolated");
        }
        release.revisionNotesRu="https://example.test/revisions-ru.md";
        loadRevisionNotes(release,"ru");
        if(!"ok".equals(release.revisionNotes)||!"ru".equals(release.revisionNotesLanguage)||requests!=1) {
            throw new AssertionError("Valid localized revision notes stopped working");
        }
    """)


def test_metadata_request_has_finite_deadline(tmp_path):
    run_probe(tmp_path, "private static JSONObject getJson(", """
        getJson("https://example.test/releases");
        if(requests!=1||timeout<=0||timeout>60) {
            throw new AssertionError("Metadata check has no bounded whole-call timeout");
        }
    """)
