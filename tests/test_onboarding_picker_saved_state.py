"""Exercise actual onboarding saved-state and receipt compatibility after picker recreation."""
import json
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
ONBOARDING = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
FIXTURE = Path(__file__).parent / "onboarding/OnboardingPickerSavedStateFixture.java"


@pytest.fixture(scope="module", params=["values", "values-ru-rRU"])
def wizard_state_jvm(tmp_path_factory, request):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    host = (ONBOARDING / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    draft = (ONBOARDING / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    importer = (ONBOARDING / "OnboardingPluginImport.java").read_text(encoding="utf-8")
    constants = host[host.index("    private static final int WELCOME"):host.index("    private final boolean fromSettings;")]
    methods = "\n".join(java_block(host, name) for name in (
        "private static final class ReadingPosition", "private boolean readingContextMatches(", "private ReadingPosition readingForReplacement()", "private void abandonReadingPosition()", "private void onExplicitReadingInteraction()", "public void saveSelfArgs(Bundle args)", "public void restoreSelfArgs(Bundle args)", "private static int validReviewOrigin(",
        "private void syncImport()", "private void retirePicker(", "private boolean hasImportReceipt()", "private int latestFailed()", "private String migrationStatus()", "private String knownImportCounts()"))
    draft_methods = "\n".join(java_block(draft, name) for name in (
        "private Draft(OnboardingPreferenceDraft value", "public Bundle toBundle()", "public static Draft fromBundle(Bundle b)"))
    preview_constants = next(line for line in draft.splitlines() if "private static final int PREVIEW_CHATS" in line)
    font = preview_constants + "\n" + java_block(draft, "private static int validFont(")
    intent = java_block(importer, "public static Intent createPickerIntent()")
    source = FIXTURE.read_text(encoding="utf-8").replace("// PRODUCTION_STATE_CONSTANTS", constants).replace(
        "// PRODUCTION_METHODS", methods).replace("// PRODUCTION_DRAFT", draft_methods).replace(
        "// PRODUCTION_FONT_VALIDATOR", font).replace("// PRODUCTION_PICKER_INTENT", intent)
    resources = ET.parse(ROOT / "TMessagesProj/src/main/res" / request.param / "strings_oe_onboarding.xml")
    values = {e.attrib["name"]: e.text.replace(r"\n", "\n").replace(r"\'", "'").replace(r'\"', '"') for e in resources.getroot()}
    keys = sorted(set(re.findall(r"R\.string\.(\w+)", source)))
    source = source.replace("// RESOURCE_STUBS", "\n".join(f"static final String {key} = {json.dumps(values[key], ensure_ascii=False)};" for key in keys))
    out = tmp_path_factory.mktemp("onboarding-picker-saved-state")
    file = out / FIXTURE.name
    file.write_text(source, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(file),
                    str(ONBOARDING / "OnboardingPreferenceDraft.java"), str(ONBOARDING / "OnboardingImportSession.java"), str(ONBOARDING.parent / "features/AvatarShapeIds.java")], check=True, timeout=30)
    return java, out


@pytest.mark.parametrize("scenario", ["legacy-pending", "live-save-cancel", "receipt", "review-bounds", "history-draft", "appearance-outcome", "reading-state", "intent"])
def test_onboarding_picker_saved_state(wizard_state_jvm, scenario):
    java, out = wizard_state_jvm
    subprocess.run([java, "-ea", "-cp", str(out), "app.exteraless.onboarding.OnboardingPickerSavedStateFixture", scenario], check=True, timeout=15)


def test_reserved_onboarding_result_dispatch_preserves_existing_hosts_and_wizard_state_routes():
    hosts = ["LaunchActivity", "BubbleActivity", "ExternalActionActivity"]
    android_ui = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
    for name in hosts:
        source = (android_ui / f"{name}.java").read_text(encoding="utf-8")
        result = java_block(source, "protected void onActivityResult(int requestCode, int resultCode, Intent data)")
        dispatch = "OnboardingPickerOrigin.dispatchActivityResult(this, requestCode, resultCode, data)"
        old_dispatch = "SettingsBackupPickerOrigin.dispatchActivityResult(this, requestCode, resultCode, data)"
        assert dispatch in result, f"{name}: reserved onboarding results must be intercepted before generic routing"
        assert old_dispatch in result, f"{name}: ordinary settings picker dispatch remains supported"
        assert result.index("super.onActivityResult(requestCode, resultCode, data)") < result.index(dispatch)
        assert "if (" + dispatch + ") return;" in result, f"{name}: reserved result must be consumed, not re-routed"
        if "fragment.onActivityResultFragment(requestCode, resultCode, data)" in result:
            assert result.index(dispatch) < result.index("fragment.onActivityResultFragment(requestCode, resultCode, data)")
        if "NotificationCenter.onActivityResultReceived" in result:
            assert result.index(dispatch) < result.index("NotificationCenter.onActivityResultReceived")
        destroyed = java_block(source, "protected void onDestroy()")
        assert "OnboardingPickerOrigin.onActivityDestroyed(this)" in destroyed
        assert "SettingsBackupPickerOrigin.onActivityDestroyed(this)" in destroyed
        if "super.onDestroy()" in destroyed:
            assert destroyed.index("OnboardingPickerOrigin.onActivityDestroyed(this)") < destroyed.index("super.onDestroy()")

    launch = (android_ui / "LaunchActivity.java").read_text(encoding="utf-8")
    saved = java_block(launch, "protected void onSaveInstanceState(Bundle outState)")
    assert "lastFragment.saveSelfArgs(outState)" in saved
    start = launch.index("BaseFragment initialFragment = getClientNotActivatedFragment();")
    restore = launch.index("initialFragment.restoreSelfArgs(savedInstanceState);", start)
    attach = launch.index("actionBarLayout.addFragmentToStack(initialFragment);", restore)
    assert restore < attach, "first-run wizard durable draft restored before fragment attachment"
