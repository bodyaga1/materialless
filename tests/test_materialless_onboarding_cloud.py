"""Cloud handoff binds only the requested first authenticated account."""
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main/java"

def test_cloud_identity_decisions(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    state = (MAIN / "app/exteraless/onboarding/OnboardingState.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(state, marker) for marker in ("static boolean canBindCloud(", "static boolean isBoundCloud("))
    harness = """
public class CloudIdentityTest {
    static void expect(boolean v) { if (!v) throw new AssertionError(); }
""" + methods + """
    public static void main(String[] args) {
        expect(canBindCloud("token", "token", 0, 0, 0, 41));
        expect(!canBindCloud("token", "other", 0, 0, 0, 41));
        expect(!canBindCloud("token", "token", 0, 1, 0, 41));
        expect(!canBindCloud("token", "token", 0, 0, 41, 52));
        expect(!canBindCloud(null, null, 0, 0, 0, 41));
        expect(isBoundCloud("token", 0, 41, 0, 41));
        expect(!isBoundCloud("token", 0, 41, 0, 52));
        expect(!isBoundCloud("token", 0, 41, 1, 41));
        expect(!isBoundCloud("token", 0, 0, 0, 0));
    }
}
"""
    java = tmp_path / "CloudIdentityTest.java"
    java.write_text(harness, encoding="utf-8")
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "CloudIdentityTest"], check=True)

def test_cloud_handoff_is_optional_and_guarded():
    host = (MAIN / "app/exteraless/onboarding/MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    launch = (MAIN / "org/telegram/ui/LaunchActivity.java").read_text(encoding="utf-8")
    login = (MAIN / "org/telegram/ui/LoginActivity.java").read_text(encoding="utf-8")
    request = java_block(host, "private void requestCloudSettings()")
    assert "complete(true, false, true)" in request and "OBYourAppearanceChangesWonT" in request
    complete = java_block(host, "private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin)")
    assert complete.index("if (accepted)") < complete.index("completeToCloudLogin")
    auth = java_block(login, "private void onAuthSuccess(TLRPC.TL_auth_authorization res, boolean afterSignup)")
    assert auth.index("saveConfig(true)") < auth.index("bindCloudLogin")
    attempt = java_block(launch, "public void maybeOpenOnboardingCloud(")
    assert "unacceptedTermsOfService" in attempt and "ClientAccess.isDenied" in attempt and "cloudOrdinaryIntent" in attempt
    assert "actionBarLayout.getLastFragment() != main" in attempt and "currentAccount != UserConfig.selectedAccount" in attempt
    assert attempt.index("claimCloud") < attempt.index("presentFragment") < attempt.index("finishCloudClaim")
    cloud = (MAIN / "app/exteraless/settings/OpenExteraCloudActivity.java").read_text(encoding="utf-8")
    assert "validCloudAccount()" in java_block(cloud, "protected void onItemClick(")
    assert "confirmRestore()" in cloud
    helper = (MAIN / "tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java").read_text(encoding="utf-8")
    assert "operation.storage" in java_block(helper, "private void syncChunk(")
    assert "operation::valid" in java_block(helper, "private void restoreFromCloud(")
    assert "operation.valid()" in java_block(helper, "private void restoreIfCurrent(")


def test_tablet_redirect_and_settings_draft_and_storage_identity():
    launch = (MAIN / "org/telegram/ui/LaunchActivity.java").read_text(encoding="utf-8")
    main_attempt = java_block(launch, "public void maybeOpenOnboardingCloud(")
    assert "destination.getFragmentStack().contains(cloud)" in main_attempt
    assert "hasWindowFocus()" in main_attempt and "hasVisibleOverlayPasscode()" in main_attempt
    setup_attempt = java_block(launch, "public boolean openCloudSettingsFromSetup(")
    assert "owner.presentFragment(cloud)" in setup_attempt and "setRemoveLast" not in setup_attempt
    assert "destination.getFragmentStack().contains(cloud)" in setup_attempt
    helper = (MAIN / "tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java").read_text(encoding="utf-8")
    assert "isClientActivated()" in java_block(helper, "boolean valid()")
    transport = (MAIN / "tw/nekomimi/nekogram/helpers/CloudStorageHelper.java").read_text(encoding="utf-8")
    invoke = java_block(transport, "private void invokeWebViewCustomMethod(String method, String data, boolean searchUser, BooleanSupplier isCurrent")
    assert "false, isCurrent, callback" in invoke
    assert invoke.count("isCurrent.getAsBoolean()") >= 2
