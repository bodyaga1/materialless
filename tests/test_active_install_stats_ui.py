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
    assert "MATERIALLESS_ACTIVE_INSTALLS_URL: ${{ (github.repository == 'bodyaga1/materialless' && (steps.release.outputs.publish == 'true' || (((github.event_name == 'workflow_dispatch' && inputs.publish == false && inputs.beta == true && (github.ref == 'refs/heads/ci/exteragram-13.5.0-20261231' || github.ref == 'refs/heads/closed-beta/polish-20270101-17')) || (github.event_name == 'push' && github.ref == 'refs/heads/closed-beta/polish-20270101-17'))))) && (vars.MATERIALLESS_ACTIVE_INSTALLS_URL || 'https://materialless-active-installs.bonanalama.workers.dev') || '' }}" in workflow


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
    assert prompt.index("needsConsentPrompt()") < prompt.index("MateriallessStatsActivity.showConsent(owner, null)")
    assert "AndroidUtilities.runOnUIThread(activeInstallsConsentTask, 2500)" in prompt
    assert "AndroidUtilities.cancelRunOnUIThread(activeInstallsConsentTask)" in pause
    assert "owner.getVisibleDialog() != null" in prompt
    ui = (JAVA / "app/exteraless/settings/MateriallessStatsActivity.java").read_text()
    consent = java_block(ui, "public static void showConsent(BaseFragment owner, Runnable changed)")
    assert "sheet.setCanDismissWithSwipe(false)" in consent
    assert "sheet.setAllowNestedScroll(false)" in consent
    assert "sheet.setCanDismissWithTouchOutside(false)" in consent
    assert "sheet.setCancelable(false)" in consent
    assert "sheet.setCanceledOnTouchOutside(false)" in consent
    assert "ActiveInstallStats.setConsent(grant)" in consent
    assert "new LinearLayout.LayoutParams(0, -1, 1f)" in consent
    assert 'tr("Не сейчас", "Not now")' in consent
    assert "owner.showDialog(sheet, d ->" in consent
    assert "setConsent" not in consent[consent.index("owner.showDialog(sheet, d ->"):]
    assert "Без Telegram ID, номера телефона, контактов и переписок" in consent
    assert "BuildConfig.ACTIVE_INSTALLS_URL" not in ui
    assert 'tr("Сервер: ", "Server: ")' not in ui
    assert "Cloudflare обрабатывает сетевой адрес" in consent


def test_counts_card_and_voluntary_privacy_controls():
    about = (JAVA / "app/exteraless/settings/MateriallessAboutActivity.java").read_text()
    card = java_block(about, "private void refreshStatsCard()")
    assert "!ActiveInstallStats.isAvailable() || ActiveInstallStats.consentState() != 1" in card
    assert card.index("return;") < card.index("ActiveInstallStats.fetchCounts")
    assert "ActiveInstallStats.cachedCounts()" in card
    assert "if (value != null) label.setText" in card
    assert 'value == null ? "—"' not in card
    ui = (JAVA / "app/exteraless/settings/MateriallessStatsActivity.java").read_text()
    refresh = java_block(ui, "private void refreshCounts(boolean force)")
    show = java_block(ui, "private void showCounts(")
    assert "ActiveInstallStats.fetchCounts(force" in refresh
    assert "value.active30d" in show
    assert "value.active24h" in show and "value.active7d" in show
    assert 'count.setText("—")' not in refresh
    assert "refreshCounts(false)" in java_block(ui, "@Override public void onResume()")
    assert "showCounts(ActiveInstallStats.cachedCounts())" in ui
    assert "refreshCounts(true)" in ui
    assert "applyStandaloneSettingsHeader(scroll)" in ui
    assert "applyStandaloneSettingsHeader(listView)" in about
    assert "getSettingsHeaderGap() { return dp(8); }" in ui and "getSettingsHeaderGap() { return dp(8); }" in about
    assert "Ожидается удаление данных" in ui and "Отключить и удалить данные" in ui
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert 'link("activeInstallStats"' in settings and "presentFragment(new MateriallessStatsActivity())" in settings
