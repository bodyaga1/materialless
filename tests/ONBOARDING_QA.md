# Onboarding release QA

Run the pure-Java and source integrations before any APK build.

```bash
git submodule update --init --depth 1 -- TMessagesProj_Modules/media
python3 -m pip install pytest PyYAML
python3 -m pytest -q tests/
```

PR CI additionally checks Android compilation and packaging. It requires JDK 21, Python 3.11 for Chaquopy, recursive Git submodules, Android SDK platform android-37.0, Build Tools 36.0.0, NDK 27.2.12479018 and the repository's normal build configuration. Use the existing PR job rather than publishing an untested release. Device and accessibility checks are separate from CI.

## Install / navigation lifecycle

Use disposable emulator installs, isolated app data, and no existing user's account. Test API 24 (minimum), API 31 (Android 12 dynamic palette), and API 37 if available.

1. Clean ordinary launcher start, no accounts: the first primary action goes directly to the existing phone login; the secondary action opens optional setup. Every setup page offers an explicit exit without applying the draft. Unchanged optional appearance goes straight to login (or closes re-entered settings); changed appearance goes directly to review, never a mandatory plugin page. Plugin transfer is available from the welcome, appearance, or review. Save takes the user to login exactly once. The welcome's optional classic Telegram route retains the original language suggestion, theme and authentication entry. Check system-language and unofficial-pack cases in that route.
2. Open each step, choose Back then Next. Revisited steps show correct draft, with no applied appearance settings until explicit Finish. Back from review returns to the page that led to it (appearance or migration), even after editing either section or recreating the view. Skip leaves current settings and engine untouched.
3. Rotate while entering draft, background/resume while a document picker is open, kill and relaunch before finish, and rotate immediately after finish. No duplicate wizard/activity, no corrupted drafts, no accidentally applied defaults, no completion until the explicit decision. Process death mid-wizard may restart safely on the welcome screen if there is no persisted draft.
4. Force stop and launch after Save or direct sign-in, even before typing a phone number. The same phone login should display without repeat onboarding or another introductory screen. Force stop after choosing the classic Telegram route: the original intro should display. Add another account, switch accounts, then log out of last account; do not reopen onboarding.
5. Upgrade an already logged-in device and an older unactivated installation in a separate disposable fixture. No unexpected wizard, theme reset or plugin change. In-progress Phone, Code and 2FA pages resume their saved LoginActivity directly.
6. Fresh unactivated launch via proxy link, ACTION_VIEW, ACTION_SEND_MULTIPLE, plugin file open, or another deep-link; no new wizard steals the special intent, no new data sent, no login state overwritten. Return to launcher later and check intended eligibility.
7. Double-tap Finish/Skip and exercise Android Back/system predictive back while the transition is active. No second fragment and no permanent blank screen.
8. Test phone, tablet, portrait and landscape, split-screen and a small 320dp-height window, hardware Back and gesture navigation, with a large software keyboard on the input pages. Primary controls and scrollable content stay reachable and clear of system bars. On a regular portrait screen the welcome vignette appears before the two main actions; on short or very large-text windows decoration follows the actions instead. File, cloud and classic-entry utility controls remain reachable, with no implicit cloud action.

## Personalization

- No changes on first opening, previews, Back, cancel or Skip. Finish with no changes should not restart or rewrite settings.
- Change style, theme, dock, cards/motion and font separately then revert. Verify unchanged choice produces no commit. On Finish, re-open ordinary settings to confirm effective values using the same real feature APIs.
- Compare Classic and Material/Expressive. Disabling redesigns should retain hidden subordinate preferences; switching them on later should restore prior choices. Android 7–11 must not promise a wallpaper palette unsupported by the device.
- Dock reconstruction, if needed, happens at most once and after durable onboarding completion. Process recreation does not clear unrelated appearance/privacy/settings.
- Verify dark/light/system appearance, Cyrillic and English, an RTL locale, 200% font scaling, TalkBack focus/labels and selected-state announcement. Verify animated transitions become static under reduced motion/animator disabled and power saver. Ensure minimum touch targets of 48dp, readable text, no text overlap or clipped switch labels. Use actual screenshots; do not infer quality from Java/pytest pass.

## Plugin migration

- Only user-selected documents through Android's file picker. No arbitrary cross-app sandbox storage reads, root handling, or broad filesystem permission. If the other client exports plugins, choose only its exported plugin data; never request app-private auth/session/profile files.
- Cancel picker, return null/empty URI, inaccessible URI and provider error; remain on setup, provide understandable status, preserve file, and do not enable engine.
- Valid plugin files and any supported archive: import only compatible formats with explicit consent or install disabled, no auto-executed plugin code, no external permission/unsafe-grant restoration. Imported plugin count is accurate.
- Existing plugin ID and duplicates in a batch: skip or deliberate overwrite confirmation, retain existing settings/data/grants, no silent replacement. Invalid ID, extension spoof, unsupported archive manifest, ID mismatch, zip traversal, oversize/zip bomb, too many entries and partial read/copy failure: reject or skip safely.
- For staged imports: use distinct temporary files, bounded reads, unique filenames, cleanup on success/rejection/cancel/destroy. Never delete or modify source document. Double-tapping import or sending concurrent picker results must not race over cache paths or continue after cancellation.
- For actual import: don't automatically load code based on an export's enabled flag; preserve disabled status through app restart; require ordinary consent to activate or grant requested capabilities. Test a benign plugin whose top-level code logs a marker: no marker from mere selection/metadata preview/migration.
- Run a mixed batch valid/invalid/duplicate: report imported/failed/skipped separately where supported, no claim of success on unreadable/rejected entries. User can continue onboarding after any nonfatal import failure.
- Fresh engine disabled and already-enabled plugin engine: migration must not turn engine on unexpectedly or alter existing active plugins. Confirm imported plugin persistence after restart with benign fixtures, not unknown plugins from a live account/client.

## Release gate

- All pure logic and integration tests passed; full compile uses repository's existing build workflow.
- On-device screenshot/interaction smoke tests reported separately with API/device and uncovered paths.
- No push to main, live APK release, or plugin code execution merely to test setup. Record exact commit used and result for each check; label untested UI and Android API behavior explicitly.
