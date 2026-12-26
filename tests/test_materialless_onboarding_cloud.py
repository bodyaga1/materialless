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
    assert "complete(true, false, true, consent)" in request and "OBYourAppearanceChangesWonT" in request
    assert request.index("canOpenCloudSettingsFromSetup(this)") < request.index("beginImportConsent(activity, true)")
    current_consent = java_block(host, "private boolean isCurrentImportConsent(")
    assert "consent.cloudRoute && fromSettings" in current_consent
    assert current_consent.index("if (!uncovered) return true;") < current_consent.index("canOpenCloudSettingsFromSetup(this)")
    accepted = java_block(host, "private void acceptImportConsent(")
    assert accepted.index("isCurrentImportConsent(consent, true)") < accepted.index("stopImport(consent.warnedImportId)")
    complete = java_block(host, "private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin,")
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
    assert "writeItem(operation," in java_block(helper, "private void syncChunk(")
    write = java_block(helper, "private void writeItem(")
    read = java_block(helper, "private void readItem(")
    dispatch = java_block(helper, "boolean dispatch()")
    restore = java_block(helper, "private void restoreIfCurrent(")
    assert "operation.storage.setItem(key, value, operation.session, dispatch, result)" in write
    assert "operation.storage.getItem(key, operation.session, dispatch, result)" in read
    ordinary_receipt = java_block(helper, "void receive(T value, String error, boolean positiveAck)")
    guarded_receipt = java_block(helper, "void receive(T value, String error, boolean positiveAck, boolean definitelyUnsent)")
    assert "receive(value, error, positiveAck, false)" in ordinary_receipt
    assert "operation.valid()" in dispatch and "operation.valid()" in guarded_receipt
    assert "definitelyUnsent ? gate.definitelyUnsent(step) : gate.reply(step, positiveAck)" in guarded_receipt
    assert guarded_receipt.index("gate.reply(step, positiveAck)") < guarded_receipt.index("!operation.valid()") < guarded_receipt.index("next.run(value")
    assert "!Objects.equals(pointer, current)" in restore and "readItem(operation, MANIFEST_KEY, checkedPointer)" in restore
    assert restore.index("!Objects.equals(pointer, current)") < restore.index("SettingsBackupHelper.applyCloudSettings(")


def test_tablet_redirect_and_settings_draft_and_storage_identity():
    launch = (MAIN / "org/telegram/ui/LaunchActivity.java").read_text(encoding="utf-8")
    main_attempt = java_block(launch, "public void maybeOpenOnboardingCloud(")
    assert "destination.getFragmentStack().contains(cloud)" in main_attempt
    assert "hasWindowFocus()" in main_attempt and "hasVisibleOverlayPasscode()" in main_attempt
    setup_attempt = java_block(launch, "public boolean openCloudSettingsFromSetup(")
    assert "owner.presentFragment(cloud)" in setup_attempt and "setRemoveLast" not in setup_attempt
    assert setup_attempt.index("canOpenCloudSettingsFromSetup(owner)") < setup_attempt.index("owner.presentFragment(cloud)")
    preflight = java_block(launch, "public boolean canOpenCloudSettingsFromSetup(")
    assert "presentFragment" not in preflight and "new app.exteraless.settings.OpenExteraCloudActivity" not in preflight
    assert "destination.getFragmentStack().contains(cloud)" in setup_attempt
    helper = (MAIN / "tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java").read_text(encoding="utf-8")
    valid = java_block(helper, "boolean valid()")
    assert "account == UserConfig.selectedAccount" in valid
    assert "matchesAccountSession(session)" in valid
    transport = (MAIN / "tw/nekomimi/nekogram/helpers/CloudStorageHelper.java").read_text(encoding="utf-8")
    invoke = java_block(transport, "private void invokeWebViewCustomMethod(String method, String data, boolean searchUser, UserConfig.AccountSession expectedSession")
    guard = java_block(transport, "private boolean matchesCloudSession(")
    assert "matchesAccountSession(expectedSession)" in guard
    assert "false, expectedSession, callback" in invoke
    assert "resolveUser(WEBVIEW_BOT, WEBVIEW_BOT_ID, expectedSession," in invoke
    resolver = java_block((MAIN / "tw/nekomimi/nekogram/helpers/UserHelper.java").read_text(encoding="utf-8"),
                          "void resolveUser(String userName, long userId, UserConfig.AccountSession session")
    assert "sendRequestForAccountSession(req, session," in resolver
    assert resolver.count("matchesAccountSession(session)") >= 2
    assert resolver.index("error != null || !getUserConfig().matchesAccountSession(session)") < resolver.index("putUsers(resolved.users")
    assert invoke.count("matchesCloudSession(expectedSession)") >= 2
    transport_handoff = invoke.index("sendRequestForAccountSession(req, expectedSession, callback::stillAllowed")
    consume = invoke.index("callback.consumed = true;", invoke.index("req.params.data = data;"))
    assert consume < invoke.index("matchesCloudSession(expectedSession)", consume) < invoke.index("callback.dispatch.getAsBoolean()") < transport_handoff
    assert "callback.definitelyUnsent(" in invoke
    # Keep the physical ACK available to the original gate even when the
    # authorization was replaced; no stale response value is delivered.
    assert 'callback.run(null, "ACCOUNT_CHANGED", positiveAck)' in invoke
