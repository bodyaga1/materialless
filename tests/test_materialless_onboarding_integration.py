"""Check LaunchActivity's real unauthenticated routing without Android runtime."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
LAUNCH = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java"

HARNESS = r"""
public class WelcomeLaunchRoutingTest {
    private int currentAccount = 2;
    private boolean cloudOrdinaryIntent = true;
    private static int loginPage, loadAccount, onboardingChecks;
    private static boolean offer, resumeDirect, loginAccountCorrect;
    private final Object intent = new Object();
    private Object getIntent() { return intent; }

    private static class BaseFragment {}
    private static class LoginActivity extends BaseFragment {
        LoginActivity setOnboardingCloudToken(String token) { return this; }
        static LoginActivity loadCurrentState(boolean alt, int account) {
            loginAccountCorrect = !alt;
            loadAccount = account;
            return new LoginActivity();
        }
        int getInt(String key, int fallback) {
            if (!"currentViewNum".equals(key) || fallback != 0) {
                throw new AssertionError("Wrong saved login key/default");
            }
            return loginPage;
        }
    }
    private static class IntroActivity extends BaseFragment {}
    private static class MateriallessOnboardingActivity extends BaseFragment {}
    private static class OnboardingState {
        static String resumeCloudLoginToken(WelcomeLaunchRoutingTest host, boolean ordinary, int account) {
            if (account != 2 || !ordinary) throw new AssertionError("Wrong cloud resume scope");
            return null;
        }
        static boolean tryResumeLogin(WelcomeLaunchRoutingTest host, Object launchIntent) {
            if (launchIntent != host.intent) {
                throw new AssertionError("Resume must use the actual launch intent");
            }
            return resumeDirect;
        }
        static void prepareLogin(int account) {
            if (account != 2) throw new AssertionError("Wrong account");
        }
        static boolean tryStart(WelcomeLaunchRoutingTest host, Object launchIntent) {
            if (launchIntent != host.intent) {
                throw new AssertionError("Eligibility must use the actual launch intent");
            }
            onboardingChecks++;
            return offer;
        }
    }

    // PRODUCTION_ROUTE

    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        WelcomeLaunchRoutingTest host = new WelcomeLaunchRoutingTest();
        // Pending phone verification/2FA must bypass even a supposedly eligible wizard.
        for (int page = 1; page < 8; page++) {
            loginPage = page;
            offer = true;
            check(host.getClientNotActivatedFragment() instanceof LoginActivity, "Saved login must resume");
            check(onboardingChecks == 0, "Must not ask onboarding gate for a saved login");
        }
        check(loginAccountCorrect && loadAccount == 2, "Login state must use the selected account");
        loginPage = 0;
        offer = true;
        check(host.getClientNotActivatedFragment() instanceof MateriallessOnboardingActivity,
                "Eligible fresh launcher must show setup");
        check(onboardingChecks == 1, "Gate must run exactly once for fresh login");
        offer = false;
        check(host.getClientNotActivatedFragment() instanceof IntroActivity,
                "Ineligible launcher must retain original intro");
        check(onboardingChecks == 2, "Gate must run for fallback too");
        resumeDirect = true;
        check(host.getClientNotActivatedFragment() instanceof LoginActivity,
                "Phone entry must resume directly after a completed welcome");
        check(onboardingChecks == 2, "No repeat wizard or intro after an explicit fast entry");
    }
}
"""


def test_unauthenticated_route_runs_real_method(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = LAUNCH.read_text(encoding="utf-8")
    route = java_block(source, "private BaseFragment getClientNotActivatedFragment()")
    # Match the production method exactly, replacing class qualification only.
    route = route.replace("app.exteraless.onboarding.", "")
    harness = tmp_path / "WelcomeLaunchRoutingTest.java"
    harness.write_text(HARNESS.replace("// PRODUCTION_ROUTE", route), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(harness)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "WelcomeLaunchRoutingTest"], check=True)


def test_logout_does_not_route_back_through_welcome():
    source = LAUNCH.read_text(encoding="utf-8")
    logout = java_block(source, "private void switchToAvailableAccountOrLogout()")
    assert "new IntroActivity().setOnLogout()" in logout
    assert "getClientNotActivatedFragment(" not in logout
    assert "MateriallessOnboardingActivity" not in logout
    assert "OnboardingState.complete(" in logout


def test_all_unauthenticated_root_creation_paths_share_the_same_gate():
    source = LAUNCH.read_text(encoding="utf-8")
    # Cold phone/tablet startup and the empty-stack fallback in handleIntent.
    assert "BaseFragment initialFragment = getClientNotActivatedFragment();" in source
    restore = source.index("initialFragment.restoreSelfArgs(savedInstanceState);")
    attach = source.index("actionBarLayout.addFragmentToStack(initialFragment);", restore)
    assert restore < attach
    assert "lastFragment.saveSelfArgs(outState);" in source
    assert "layersActionBarLayout.addFragmentToStack(getClientNotActivatedFragment()," in source
    assert "actionBarLayout.addFragmentToStack(getClientNotActivatedFragment()," in source
    # The existing active-account fallback must still construct the main tabs.
    assert "MainTabsActivity mainTabsActivity = new MainTabsActivity();" in source

def test_document_picker_results_still_reach_active_fragment():
    source = LAUNCH.read_text(encoding="utf-8")
    result = java_block(source, "protected void onActivityResult(int requestCode, int resultCode, Intent data)")
    assert result.count("fragment.onActivityResultFragment(requestCode, resultCode, data);") >= 3
