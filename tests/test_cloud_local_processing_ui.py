"""Exercise actual modern and legacy UI handling of local cloud processing."""
import json
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
MODERN = JAVA / "app/exteraless/settings/OpenExteraCloudActivity.java"
LEGACY = JAVA / "tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java"
FIXTURE = ROOT / "tests/cloud/CloudLocalUiFixture.java"
KEYS = {"CloudConfigProcessingTimeout", "CloudConfigProcessingBusy", "CloudConfigProcessingFailed", "CloudConfigApiKeysChanged"}


@pytest.mark.parametrize("language", ["values", "values-ru-rRU"])
def test_cloud_local_processing_ui(tmp_path, language):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    modern = MODERN.read_text(encoding="utf-8")
    legacy = LEGACY.read_text(encoding="utf-8")
    modern_methods = "\n".join(java_block(modern, name) for name in (
        "public OpenExteraCloudActivity()", "public OpenExteraCloudActivity(int account, long user)",
        "public OpenExteraCloudActivity(int account, UserConfig.AccountSession session)",
        "private boolean matchesCloudSession()", "private boolean validCloudAccount()", "public boolean onFragmentCreate()",
        "public void onResume()", "public void onBecomeFullyVisible()", "public void onFragmentDestroy()",
        "private boolean isCloudScreenVisible()", "private boolean canStartOperation()", "private boolean finishOperationUi()",
        "private void maybeRestartAfterRestore()", "private void showError(", "private boolean hasCloudCopy()", "private boolean canClearCloud()",
        "private void refreshMissingCloudDate()", "private void refreshCloudDate()", "protected void onItemClick(", "private void confirmUpload()", "private void confirmRestore()",
        "private void confirmClear()", "private void upload()", "private void restore()", "private void clear()",
    )).replace("public OpenExteraCloudActivity(", "public Modern(")
    start = modern.index("    private final Runnable cloudStatusObserver =")
    end = modern.index("\n    };", start) + len("\n    };")
    modern_methods += "\n" + modern[start:end]
    legacy_methods = "\n".join(java_block(legacy, name) for name in (
        "public void showDialog(", "private static boolean matchesLegacyDialogAccount(", "private static void confirmLegacyCloudAction(",
        "private static void showLegacyCloudError(", "private String formatSyncedDate()",
    ))
    combined = FIXTURE.read_text(encoding="utf-8").replace("// MODERN PRODUCTION", modern_methods).replace("// LEGACY PRODUCTION", legacy_methods)
    names = sorted(set(re.findall(r"R\.string\.(\w+)", modern_methods + legacy_methods)))
    values = {}
    for fname in ("strings_neko.xml", "strings_oe_general.xml", "strings.xml"):
        path = ROOT / "TMessagesProj/src/main/res" / language / fname
        if path.exists():
            for element in ET.parse(path).getroot().findall("string"):
                if element.get("name") in names:
                    values[element.get("name")] = "".join(element.itertext()).replace(r"\n", "\n").replace(r"\'", "'").replace(r'\"', '"')
    stubs = []
    for i, name in enumerate(names, 1):
        stubs.append(f"static final int {name} = {i};")
        # Other Telegram resource keys can be supplied by a language pack at runtime.
        # The four new local-processing messages must be authored for both locales.
        if name in KEYS:
            assert name in values and values[name].strip(), (language, name)
        stubs.append(f"static {{text.put({name},{json.dumps(values.get(name, name), ensure_ascii=False)});}}")
    combined = combined.replace("// RESOURCE_STUBS", "\n".join(stubs))
    path = tmp_path / "CloudLocalUiFixture.java"
    path.write_text(combined, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", tmp_path, path], check=True)
    subprocess.run([java, "-ea", "-cp", tmp_path, "CloudLocalUiFixture"], check=True)


def test_local_processing_messages_unique_and_standalone():
    translations=[]
    for language in ("values", "values-ru-rRU"):
        elements=ET.parse(ROOT / "TMessagesProj/src/main/res" / language / "strings_neko.xml").getroot().findall("string")
        values={}
        for key in KEYS:
            matches=[e for e in elements if e.get("name")==key]
            assert len(matches)==1 and matches[0].text.strip(),(language,key)
            values[key]=matches[0].text
        translations.append(values)
    assert all(translations[0][key]!=translations[1][key] for key in KEYS)
    source=LEGACY.read_text(encoding="utf-8")
    auto=source[source.index("private final Runnable cloudSyncRunnable"):source.index("public static CloudSettingsHelper getInstance()")]
    for key in KEYS:
        assert f"getString(R.string.{key}).equals(error)" in auto
