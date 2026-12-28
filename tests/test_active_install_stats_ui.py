from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


def test_release_endpoint_disabled_by_default_and_not_a_secret():
    gradle = (ROOT / "TMessagesProj/build.gradle").read_text()
    assert "System.getenv('MATERIALLESS_ACTIVE_INSTALLS_URL')" in gradle
    assert "findProperty('MATERIALLESS_ACTIVE_INSTALLS_URL') ?: ''" in gradle
    assert "uri.scheme != 'https'" in gradle and "uri.userInfo" in gradle
    assert "groovy.json.JsonOutput.toJson(activeInstallsUrl)" in gradle
    workflow = (ROOT / ".github/workflows/release.yml").read_text()
    assert "MATERIALLESS_ACTIVE_INSTALLS_URL: ${{ (github.repository == 'bodyaga1/materialless' && steps.release.outputs.publish == 'true') && (vars.MATERIALLESS_ACTIVE_INSTALLS_URL || 'https://materialless-active-installs.bonanalama.workers.dev') || '' }}" in workflow


def test_prompt_only_on_unlocked_settled_chat_list_once():
    launch = (JAVA / "org/telegram/ui/LaunchActivity.java").read_text()
    resume = java_block(launch, "protected void onResume()")
    pause = java_block(launch, "protected void onPause()")
    assert "ActiveInstallStats.onForeground()" in resume
    assert "ActiveInstallStats.onBackground()" in pause
    prompt = java_block(launch, "private void maybeShowActiveInstallsConsent()")
    for guard in ("!isResumed", "!hasWindowFocus()", "appLocked", "isWaitingForPasscodeEnter",
                  "hasVisibleOverlayPasscode()", "getVisibleDialog() != null",
                  "isClientActivated()", "ClientAccess.isDenied(currentAccount)",
                  "owner instanceof MainTabsActivity || owner instanceof DialogsActivity",
                  "allowsOnboardingPickerResult(owner)"):
        assert guard in prompt
    assert prompt.index("claimPrompt()") < prompt.index("MateriallessStatsActivity.showConsent(owner, null)")
    ui = (JAVA / "app/exteraless/settings/MateriallessStatsActivity.java").read_text()
    consent = java_block(ui, "public static void showConsent(BaseFragment owner, Runnable changed)")
    assert "addConfirmationButtons" in consent
    assert "ActiveInstallStats.setConsent(true)" in consent
    assert "owner.showDialog(sheet, d ->" in consent
    assert "if (ActiveInstallStats.consentState() == -1) ActiveInstallStats.setConsent(false)" in consent
    assert "Без Telegram ID, номера телефона, контактов и переписок" in consent
    assert "BuildConfig.ACTIVE_INSTALLS_URL" in consent


def test_counts_card_and_voluntary_privacy_controls():
    about = (JAVA / "app/exteraless/settings/MateriallessAboutActivity.java").read_text()
    card = java_block(about, "private void refreshStatsCard()")
    assert "!ActiveInstallStats.isAvailable() || ActiveInstallStats.consentState() != 1" in card
    assert card.index("return;") < card.index("ActiveInstallStats.fetchCounts")
    assert 'value == null ? "—"' in card
    ui = (JAVA / "app/exteraless/settings/MateriallessStatsActivity.java").read_text()
    refresh = java_block(ui, "private void refreshCounts()")
    assert "ActiveInstallStats.fetchCounts" in refresh and "value.active30d" in refresh
    assert "value.active24h" in refresh and "value.active7d" in refresh
    assert 'count.setText("—")' in refresh
    assert "Ожидается удаление данных" in ui and "Отключить и удалить данные" in ui
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert 'link("activeInstallStats"' in settings and "presentFragment(new MateriallessStatsActivity())" in settings
