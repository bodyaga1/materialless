"""Exercise the AI settings against real Gson preferences and a delayed transport."""
import os
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
AI = JAVA / "app/exteraless/ai"


@pytest.fixture(scope="module")
def settings_classes(tmp_path_factory):
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    jars = sorted(cache.glob("caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-[0-9]*.jar"))
    if not shutil.which("javac") or not jars:
        pytest.skip("JDK and Gson from the project Gradle cache required")
    output = tmp_path_factory.mktemp("ai-settings")
    settings = (AI / "ui/AiSettingsActivity.java").read_text(encoding="utf-8")
    compat = (JAVA / "com/exteragram/messenger/ai/AiController.java").read_text(encoding="utf-8")
    client = (AI / "network/Client.java").read_text(encoding="utf-8")
    harness = (ROOT / "tests/ai/AiSettingsTest.java").read_text(encoding="utf-8")
    methods = ["private String roleTitle(", "private Service service()", "private void store(", "private void testConnection()",
               "public void onFragmentDestroy()", "private void showPresets()", "private void savePresetAs()"]
    if "private void resetTest()" in settings:
        methods.append("private void resetTest()")
    start = settings.index('        } else if (position == modelRow) {')
    picker = settings[start + len('        } else '):settings.index('        } else if (position == keyRow)', start)] + '}'
    files = {
        "AiSettingsTest.java": harness.replace("// SETTINGS", "\n".join(java_block(settings, m) for m in methods))
            .replace("// PICK_MODEL", picker)
            .replace("// BIND", java_block(settings, "case TYPE_SETTINGS:", "public void onBindViewHolder"))
            .replace("// COMPAT_UPDATE", java_block(compat, "public boolean updateRole("))
            .replace("// CLIENT_ROLE", java_block(client, "private Role role()")),
        "android/text/TextUtils.java": """
package android.text;
public class TextUtils {
    public static boolean isEmpty(CharSequence value) {return value == null || value.length() == 0;}
    public static boolean equals(CharSequence a, CharSequence b) {return java.util.Objects.equals(a, b);}
}
""",
        "android/content/SharedPreferences.java": """
package android.content;
import java.util.*;
public class SharedPreferences {
    private final Map<String,Object> values = new HashMap<>();
    public boolean getBoolean(String key, boolean fallback) {return (Boolean)values.getOrDefault(key, fallback);}
    public String getString(String key, String fallback) {return (String)values.getOrDefault(key, fallback);}
    public int getInt(String key, int fallback) {return (Integer)values.getOrDefault(key, fallback);}
    public Editor edit() {return new Editor();}
    public class Editor {
        private final Map<String,Object> changes = new HashMap<>();
        public Editor putBoolean(String key, boolean value) {changes.put(key, value); return this;}
        public Editor putString(String key, String value) {changes.put(key, value); return this;}
        public Editor putInt(String key, int value) {changes.put(key, value); return this;}
        public Editor remove(String key) {return putString(key, null);}
        public void apply() {
            changes.forEach((key, value) -> {if (value == null) values.remove(key); else values.put(key, value);});
        }
    }
}
""",
        "android/content/Context.java": """
package android.content;
public class Context {
    public static final int MODE_PRIVATE = 0;
    private final SharedPreferences prefs = new SharedPreferences();
    public SharedPreferences getSharedPreferences(String name, int mode) {return prefs;}
}
""",
        "org/telegram/messenger/ApplicationLoader.java": """
package org.telegram.messenger;
public class ApplicationLoader {public static final android.content.Context applicationContext = new android.content.Context();}
""",
        "org/telegram/messenger/UserConfig.java": """
package org.telegram.messenger;
public class UserConfig {
    public static int selectedAccount = 0;
    private static final UserConfig[] users = {new UserConfig(101), new UserConfig(202)};
    public static final class AccountSession { public final long userId; AccountSession(long id){userId=id;} }
    private AccountSession session;
    private UserConfig(long id){session=new AccountSession(id);}
    public static UserConfig getInstance(int account) {return users[account];}
    public AccountSession getAccountSession(){return session;}
    public boolean matchesAccountSession(AccountSession expected){return expected==session;}
    public void renew(){session=new AccountSession(session.userId);}
    public boolean isPremium() {return false;}
}
""",
        "org/telegram/messenger/FileLog.java": """
package org.telegram.messenger;
public class FileLog {public static void e(String message, Exception e) {throw new AssertionError(message, e);}}
""",
    }
    for name, contents in files.items():
        path = output / name
        path.parent.mkdir(exist_ok=True, parents=True)
        path.write_text(contents, encoding="utf-8")
    sources = [AI / "AiConfig.java", AI / "AiController.java", AI / "network/GenerationCallback.java"]
    sources.extend(AI / f"data/{name}.java" for name in ("Service", "Role", "Message", "Provider", "Suggestions"))
    classpath = os.pathsep.join(map(str, [output, jars[-1]]))
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", classpath, "-d", output,
                    *output.rglob("*.java"), *sources], check=True)
    return classpath


@pytest.mark.parametrize("scenario", [
    "remove-inactive", "remove-active", "remove-missing", "legacy-selection", "default-edit",
    "null-entries", "history-privacy", "endpoint-privacy", "model", "message", "reserved-name", "legacy-role", "rename-conflict",
    "rename-selected", "rename-suggested", "edit-same-name", "missing-role", "store", "switch", "duplicate",
    "destroy", "recycle", "finish", "cancel-duplicate",
    "pick-model", "pick-switch", "pick-edit", "pick-destroy", "pick-removed",
])
def test_ai_settings(settings_classes, scenario):
    subprocess.run(["java", "-ea", "-cp", settings_classes, "AiSettingsTest", scenario], check=True)
