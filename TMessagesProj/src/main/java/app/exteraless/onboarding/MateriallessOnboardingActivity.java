package app.exteraless.onboarding;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.IntroActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.LoginActivity;

import java.util.ArrayList;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;
import tw.nekomimi.nekogram.helpers.AppRestartHelper;

/**
 * A first-run entry with optional appearance editing and migration; account authentication
 * remains entirely in Telegram's login fragment. The classic intro is still available.
 * Appearance preferences stay staged until the explicit Save action.
 * Plugin imports are explicit file-picker operations and remain disabled for later review.
 */
public final class MateriallessOnboardingActivity extends BaseFragment {
    private static final int WELCOME = 0, APPEARANCE = 1, MIGRATE = 2, READY = 3;
    private static final int PAGE_COUNT = 4;
    private static final String STATE_PAGE = "materialless_onboarding_page";
    private static final String STATE_DRAFT = "materialless_onboarding_draft";
    private static final String STATE_IMPORTED = "materialless_onboarding_imported";
    private static final String STATE_SKIPPED = "materialless_onboarding_skipped";
    private static final String STATE_FAILED = "materialless_onboarding_failed";
    private static final String STATE_IMPORT_ID = "materialless_onboarding_import_id";
    private static final String STATE_IMPORT_SEEN = "materialless_onboarding_import_seen";
    private static final String STATE_IMPORT_ACTIVE = "materialless_onboarding_import_active";
    private static final String STATE_IMPORT_INTERRUPTED = "materialless_onboarding_import_interrupted";
    private static final String STATE_PICKER_PENDING = "materialless_onboarding_picker_pending";
    private static final String STATE_PICKER_RETRY = "materialless_onboarding_picker_retry";
    private static final String STATE_DIRECT_MIGRATION = "materialless_onboarding_direct_migration";
    private static final String STATE_MIGRATION_HELP = "materialless_onboarding_migration_help";
    private static final String STATE_REVIEW_EDIT = "materialless_onboarding_review_edit";
    private static final String STATE_REVIEW_ORIGIN = "materialless_onboarding_review_origin";
    private static final String STATE_APPLY_ATTEMPTED = "materialless_onboarding_apply_attempted";
    private static final String STATE_APPLY_PARTIAL = "materialless_onboarding_apply_partial";
    private static final String STATE_APPLY_RESTART = "materialless_onboarding_apply_restart";
    private static final String STATE_READING = "materialless_onboarding_reading";
    private static final int MAX_READING_DP = 100000;
    private static final int MAX_READING_ANCHOR = 255;
    private static final int MAX_READING_RESTORE_WAITS = 12;

    private final boolean fromSettings;
    private int cloudSetupAccount = -1;
    private UserConfig.AccountSession cloudSetupSession;
    private boolean directMigration, migrationHelpExpanded;
    private int reviewEditPage = -1;
    private int reviewOrigin = MIGRATE;
    // Once an explicit save has run, a rejected navigation or view rebuild must
    // not apply the same draft twice or pretend the user's changes are unsaved.
    private boolean appearanceCommitAttempted, appearanceCommitPartial, appearanceCommitRestart;
    private OnboardingImportSession.State importPhase;
    private int page = WELCOME;
    private int imported, skipped, failed;
    private boolean pickerOpen, pickerAwaiting, importBusy, completing;
    private OnboardingPickerOrigin pickerOrigin;
    private boolean pickerNeedsRetry;
    private String importId;
    private int seenImported, seenSkipped, seenFailed;
    private int latestNotAttempted;
    private boolean importStopping, importInterrupted, importCanceled;
    private boolean displayedChoosePlugins;
    private String displayedStopImportId;
    private Activity displayedPickerActivity;
    private int displayedPickerAccount = -1;
    private UserConfig.AccountSession displayedPickerSession;
    private ImportTransitionConsent activeTransitionConsent;
    private final Runnable importPoll = new Runnable() {
        @Override public void run() {
            if (isFinished || isPaused) return;
            syncImport();
            updateChrome();
            if (importBusy) AndroidUtilities.runOnUIThread(this, importPollDelay());
        }
    };

    private ExpressiveStyle colors;
    private LinearLayout screen, header, body, scrollContent, footer, welcomeArt, appearancePreviewSlot;
    private ScrollView scroll;
    private TextView jumpToActions;
    private boolean previewPinned, adaptiveQueued, welcomeIntroduced;
    private int renderedPage = -1;
    private int renderedContentGeneration;
    private int renderedReviewEditPage = -1;
    private boolean renderedDirectMigration, renderedAppearanceCommitAttempted;
    private ReadingPosition pendingReadingPosition;
    private ViewTreeObserver readingRestoreObserver;
    private ViewTreeObserver.OnPreDrawListener readingRestoreListener;
    private int readingRestoreGeneration;
    private boolean readingTouchActive;
    private ShortcutReveal pendingShortcutReveal;
    private ViewTreeObserver shortcutRevealObserver;
    private ViewTreeObserver.OnPreDrawListener shortcutRevealListener;
    private int shortcutRevealGeneration;
    private boolean shortcutRevealExecuting;
    private Runnable adaptLayout;
    private View adaptiveOwner;
    private int adaptiveGeneration;
    private ImageView back;
    private TextView skip, stepLabel, primary, picker, importStatus, classicIntro, exitHint, bringPlugins, cloudSettings;
    private LinearLayout rail, entryUtilities;
    private TextView appearanceImport;
    private final View[] progress = new View[PAGE_COUNT];
    private OnboardingPersonalization personalization;
    private OnboardingPersonalization.Draft draft;

    public MateriallessOnboardingActivity() {
        this(false);
    }

    public MateriallessOnboardingActivity(boolean fromSettings) {
        this.fromSettings = fromSettings;
    }

    @Override
    public boolean onFragmentCreate() {
        if (!fromSettings) {
            // The original IntroActivity also prepares the data centers and locale catalog.
            // Do this before the fast auth handoff without waiting for either request.
            OnboardingState.prepareLogin(currentAccount);
        } else if (cloudSetupAccount == -1) {
            cloudSetupAccount = currentAccount;
            cloudSetupSession = UserConfig.getInstance(currentAccount).getAccountSession();
        }
        return super.onFragmentCreate();
    }

    @Override
    public void onResume() {
        super.onResume();
        // Returning to the wizard unlocks its controls, but a delayed
        // result from this exact live ticket can still be accepted. A new
        // selection or leaving the page explicitly retires that ticket.
        pickerOpen = false;
        if (pickerAwaiting && (pickerOrigin == null || pickerOrigin.currentActivity() == null
                || page != MIGRATE || completing || !canChoosePluginsForSession())) {
            retirePicker(page == MIGRATE && !completing);
        }
        refreshImport();
        queueAdaptiveLayout();
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (isOpen && !backward && page == WELCOME && !welcomeIntroduced
                && !isFinished && !isPaused && welcomeArt != null && welcomeArt.isAttachedToWindow()) {
            welcomeIntroduced = true;
            if (MaterialMotion.enabled()
                    && (android.os.Build.VERSION.SDK_INT >= 26 || AndroidUtilities.getAnimatorDurationScale() > 0f)
                    && (personalization == null || personalization.allowsMotion())) {
                MaterialMotion.changed(welcomeArt, 10);
            }
        }
    }

    @Override
    public void onPause() {
        activeTransitionConsent = null;
        readingTouchActive = false;
        abandonShortcutReveal();
        cancelReadingRestore();
        AndroidUtilities.cancelRunOnUIThread(importPoll);
        cancelAdaptiveLayout();
        cancelPageMotion();
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        activeTransitionConsent = null;
        readingTouchActive = false;
        onExplicitReadingInteraction();
        retirePicker(pickerNeedsRetry || pickerAwaiting);
        AndroidUtilities.cancelRunOnUIThread(importPoll);
        cancelAdaptiveLayout();
        cancelPageMotion();
        if (personalization != null) clearPersonalizationCallbacks();
        super.onFragmentDestroy();
    }

    private void refreshImport() {
        AndroidUtilities.cancelRunOnUIThread(importPoll);
        syncImport();
        updateChrome();
        if (importBusy && !isPaused && !isFinished) AndroidUtilities.runOnUIThread(importPoll, importPollDelay());
    }

    private long importPollDelay() {
        return importPhase == OnboardingImportSession.State.WAITING_INSTALLER ? 1500L : 400L;
    }

    private void syncImport() {
        Activity activity = getParentActivity();
        if (activity == null) return;
        OnboardingImportSession.Snapshot value = OnboardingPluginImport.latest(activity);
        // Reopening setup is a new wizard, not a replay of a historic successful import.
        // Active or incomplete work (including an unavailable engine) and a
        // restored matching ID are still recoverable.
        if (value != null && fromSettings && importId == null && !value.busy()
                && value.state != OnboardingImportSession.State.INTERRUPTED
                && value.state != OnboardingImportSession.State.ENGINE_UNAVAILABLE) return;
        if (value == null || ((importBusy || importInterrupted) && importId != null && !importId.equals(value.id) && !value.busy())) {
            if (importBusy) importInterrupted = true;
            importBusy = importStopping = false;
            importPhase = null;
            latestNotAttempted = 0;
            return;
        }
        if (!value.id.equals(importId)) {
            importId = value.id;
            seenImported = seenSkipped = seenFailed = 0;
        }
        imported += Math.max(0, value.imported - seenImported);
        skipped += Math.max(0, value.skipped - seenSkipped);
        failed += Math.max(0, value.failed - seenFailed);
        seenImported = Math.max(seenImported, value.imported);
        seenSkipped = Math.max(seenSkipped, value.skipped);
        seenFailed = Math.max(seenFailed, value.failed);
        // Unlike the confirmed totals, this is a count for the latest transfer
        // only; a later retry can attempt exactly those same files.
        latestNotAttempted = Math.max(0, value.notAttempted);
        importPhase = value.state;
        importBusy = value.busy();
        importStopping = value.state == OnboardingImportSession.State.STOPPING
                || value.state == OnboardingImportSession.State.WAITING_INSTALLER
                || value.state == OnboardingImportSession.State.FINALIZING;
        importInterrupted = value.state == OnboardingImportSession.State.INTERRUPTED;
        importCanceled = value.state == OnboardingImportSession.State.CANCELED;
    }

    private void stopImport(String expectedId) {
        Activity activity = getParentActivity();
        if (activity != null && expectedId != null) OnboardingPluginImport.stopRemaining(activity, expectedId);
        refreshImport();
    }

    private void reviewChangedImport() {
        refreshImport();
        Activity activity = getParentActivity();
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && !isFinished && !isPaused() && isLastFragment()) {
            Toast.makeText(activity, getString(R.string.OBImportChangedReviewAgain), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * A warning describes one exact transfer (or no active transfer). Its
     * authorization is local to this wizard, view, page and account session.
     */
    private final class ImportTransitionConsent {
        final Activity activity;
        final INavigationLayout nav = getParentLayout();
        final View view = fragmentView;
        final int warnedPage = page;
        final int warnedReviewPage = reviewEditPage;
        final boolean warnedDirectMigration = directMigration;
        final boolean warnedCommitAttempted = appearanceCommitAttempted;
        final boolean warnedDraftChanges = hasDraftChanges();
        final OnboardingPickerOrigin warnedPicker = pickerOrigin;
        final boolean warnedPickerAwaiting = pickerAwaiting;
        final int account = currentAccount;
        final int selectedAccount = UserConfig.selectedAccount;
        final UserConfig.AccountSession session;
        final String warnedImportId = importBusy ? importId : null;
        final boolean cloudRoute;
        AlertDialog dialog;
        boolean used, accepted;

        ImportTransitionConsent(Activity activity, boolean cloudRoute) {
            this.activity = activity;
            this.cloudRoute = cloudRoute;
            session = account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT
                    ? UserConfig.getInstance(account).getAccountSession() : null;
        }

        boolean matchesOwner() {
            if (activity == null || activity != getParentActivity() || activity.isFinishing() || activity.isDestroyed()
                    || isFinished || isRemovingFromStack() || isPaused() || !isLastFragment() || completing
                    || nav == null || nav != getParentLayout() || view != fragmentView
                    || warnedPage != page || warnedReviewPage != reviewEditPage
                    || warnedDirectMigration != directMigration || warnedCommitAttempted != appearanceCommitAttempted
                    || warnedDraftChanges != hasDraftChanges() || warnedPicker != pickerOrigin
                    || warnedPickerAwaiting != pickerAwaiting || account != currentAccount
                    || account != selectedAccount || selectedAccount != UserConfig.selectedAccount
                    || session == null || !canChoosePluginsForSession()) return false;
            if (cloudRoute && (!(activity instanceof LaunchActivity)
                    || !fromSettings && !((LaunchActivity) activity).allowsOnboardingCloudLogin())) return false;
            UserConfig config = UserConfig.getInstance(account);
            return session.userId == 0L
                    ? config.getAccountSession() == session && config.getClientUserId() == 0L
                    : config.matchesAccountSession(session);
        }

        boolean matchesActiveImport() {
            return warnedImportId != null && warnedImportId.equals(importId);
        }
    }

    private ImportTransitionConsent beginImportConsent(Activity activity, boolean cloudRoute) {
        activeTransitionConsent = null;
        ImportTransitionConsent consent = new ImportTransitionConsent(activity, cloudRoute);
        if (!consent.matchesOwner()) return null;
        activeTransitionConsent = consent;
        return consent;
    }

    private void retireImportConsent(ImportTransitionConsent consent) {
        if (activeTransitionConsent == consent) activeTransitionConsent = null;
    }

    private void showImportConsent(ImportTransitionConsent consent, AlertDialog dialog) {
        consent.dialog = dialog;
        if (showDialog(dialog, d -> {
            // Positive callbacks post before AlertDialog dismisses itself.
            // Retire an ordinary dismissal, but not its accepted pending action.
            if (!consent.used) retireImportConsent(consent);
        }) == null) retireImportConsent(consent);
    }

    private boolean isCurrentImportConsent(ImportTransitionConsent consent, boolean uncovered) {
        if (activeTransitionConsent != consent || !consent.matchesOwner()) return false;
        if (!uncovered) return true;
        try {
            // Once our own dialog is dismissed, use the exact host's
            // navigation/passcode/overlay checks from the picker route.
            if (!(consent.activity instanceof OnboardingPickerOrigin.Host)
                    || !((OnboardingPickerOrigin.Host) consent.activity).allowsOnboardingPickerResult(this)) return false;
            // Settings-origin cloud navigation has stricter requirements than
            // picker delivery (e.g. resumed host, no sheets, visible account).
            // Verify them after dismissal and before any authorized stop.
            if (consent.cloudRoute && fromSettings
                    && !((LaunchActivity) consent.activity).canOpenCloudSettingsFromSetup(this)) {
                Toast.makeText(consent.activity, getString(R.string.OBCloudOpenLater), Toast.LENGTH_LONG).show();
                return false;
            }
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void rejectChangedImport(ImportTransitionConsent consent) {
        retireImportConsent(consent);
        reviewChangedImport();
    }

    private void acceptImportConsent(ImportTransitionConsent consent, AlertDialog dialog, Runnable action) {
        if (consent.used || consent.dialog != dialog || !dialog.isShowing()
                || getVisibleDialog() != null && getVisibleDialog() != dialog
                || !isCurrentImportConsent(consent, false)) return;
        consent.used = true;

        // A positive listener runs before the dialog dismisses. Defer the
        // actual stop/navigation until the original wizard is uncovered.
        AndroidUtilities.runOnUIThread(() -> {
            try {
                if (!isCurrentImportConsent(consent, true)) return;
                syncImport();
                if (!isCurrentImportConsent(consent, true)) return;
                if (importBusy && !consent.matchesActiveImport()) {
                    rejectChangedImport(consent);
                    return;
                }
                if (importBusy && !importStopping) {
                    // stopRemaining itself checks this exact ID under its lock.
                    stopImport(consent.warnedImportId);
                } else {
                    refreshImport();
                }
                if (!isCurrentImportConsent(consent, true)) return;
                if (importBusy && (!consent.matchesActiveImport() || !importStopping)) {
                    rejectChangedImport(consent);
                    return;
                }
                consent.accepted = true;
                action.run();
            } finally {
                retireImportConsent(consent);
            }
        });
    }

    /** Recheck after the transition's own final sync, with no second stop. */
    private boolean validateImportTransition(ImportTransitionConsent consent) {
        if (consent == null) return true;
        if (!consent.accepted || !isCurrentImportConsent(consent, true)) {
            retireImportConsent(consent);
            return false;
        }
        if (importBusy && (!consent.matchesActiveImport() || !importStopping)) {
            rejectChangedImport(consent);
            return false;
        }
        return true;
    }

    private boolean isDirectPickerOwner(View clicked, Activity activity, int account,
            UserConfig.AccountSession session) {
        if (clicked == null || clicked != picker || page != MIGRATE || completing || isFinished
                || isRemovingFromStack() || isPaused() || !isLastFragment()
                || activity == null || activity != getParentActivity() || activity.isFinishing() || activity.isDestroyed()
                || account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || account != currentAccount
                || account != UserConfig.selectedAccount || session == null
                || !canChoosePluginsForSession() || !(activity instanceof OnboardingPickerOrigin.Host)) return false;
        UserConfig config = UserConfig.getInstance(account);
        boolean sameSession = session.userId == 0L
                ? config.getAccountSession() == session && config.getClientUserId() == 0L
                : config.matchesAccountSession(session);
        if (!sameSession) return false;
        try {
            return ((OnboardingPickerOrigin.Host) activity).allowsOnboardingPickerResult(this);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void onPickerAction(View clicked) {
        // Pin the action the user actually saw, not a possibly newer batch
        // adopted by syncImport() while its label is still on screen.
        final boolean choose = displayedChoosePlugins;
        final String stopId = displayedStopImportId;
        final Activity activity = displayedPickerActivity;
        final int account = displayedPickerAccount;
        final UserConfig.AccountSession session = displayedPickerSession;
        if ((!choose && stopId == null) || !isDirectPickerOwner(clicked, activity, account, session)) return;
        syncImport();
        if (!isDirectPickerOwner(clicked, activity, account, session)) return;
        if (choose) {
            if (importBusy || pickerOpen) {
                reviewChangedImport();
                return;
            }
            pickPlugins();
        } else {
            if (!importBusy || importStopping || !stopId.equals(importId)) {
                reviewChangedImport();
                return;
            }
            stopImport(stopId);
            if (importBusy && (!stopId.equals(importId) || !importStopping)) reviewChangedImport();
        }
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }
    @Override protected boolean drawSimpleGlassNavigationBar() { return false; }
    @Override public boolean isSwipeBackEnabled(MotionEvent event) { return false; }

    @Override
    public int getNavigationBarColor() {
        return new ExpressiveStyle(getResourceProvider()).canvas;
    }

    @Override
    public boolean isLightStatusBar() {
        return !new ExpressiveStyle(getResourceProvider()).dark;
    }

    @Override
    public View createView(Context context) {
        activeTransitionConsent = null;
        // The previous measured tree can already be detached during a view
        // rebuild. Capture its logical location before replacing any fields.
        abandonShortcutReveal();
        ReadingPosition reading = readingForReplacement();
        cancelReadingRestore();
        pendingReadingPosition = reading;
        readingTouchActive = false;
        cancelAdaptiveLayout();
        cancelPageMotion();
        renderedPage = -1;
        if (personalization != null) {
            draft = personalization.snapshot();
            clearPersonalizationCallbacks();
            personalization = null;
        }
        actionBar.setAddToContainer(false);
        colors = new ExpressiveStyle(getResourceProvider());
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(colors.canvas);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        // A narrow reading column on wide screens without restricting the system orientation.
        screen = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int width = Math.min(MeasureSpec.getSize(widthMeasureSpec), dp(520));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec);
            }

            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                int action = event.getActionMasked();
                if (this == screen) {
                    if (action == MotionEvent.ACTION_DOWN) readingTouchActive = true;
                    if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE
                            && (pendingReadingPosition != null || pendingShortcutReveal != null)) {
                        onExplicitReadingInteraction();
                    }
                }
                boolean handled = super.dispatchTouchEvent(event);
                if (this == screen && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                    readingTouchActive = false;
                }
                return handled;
            }

            @Override
            public boolean dispatchGenericMotionEvent(MotionEvent event) {
                if (this == screen && event.getActionMasked() == MotionEvent.ACTION_SCROLL) onExplicitReadingInteraction();
                return super.dispatchGenericMotionEvent(event);
            }

            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (this == screen && event.getAction() == KeyEvent.ACTION_DOWN) onExplicitReadingInteraction();
                return super.dispatchKeyEvent(event);
            }

            @Override
            public boolean onRequestSendAccessibilityEvent(View child, AccessibilityEvent event) {
                // A new TalkBack focus may be already visible, so it need
                // not involve any scrolling, key or touch event at all.
                ShortcutReveal pending = this == screen && !shortcutRevealExecuting
                        && event.getEventType() == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED
                        ? pendingShortcutReveal : null;
                boolean accepted = super.onRequestSendAccessibilityEvent(child, event);
                if (accepted && this == screen && pending != null && pending == pendingShortcutReveal) {
                    abandonShortcutReveal();
                }
                return accepted;
            }
        };
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setLayoutDirection(root.getLayoutDirection());
        root.addView(screen, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER));

        header = vertical(context);
        header.setPaddingRelative(dp(20), dp(2), dp(20), dp(8));
        // Header, body and optional artwork can all scroll: a landscape/large-text
        // window must never lose its usable reading area to a fixed header.
        scrollContent = vertical(context);
        scrollContent.addView(header, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(topRow, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        back = new ImageView(context);
        back.setImageResource(R.drawable.ic_ab_back);
        back.setColorFilter(colors.text);
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setBackground(ExpressiveStyle.button(colors.surface, 24, 0));
        back.setContentDescription(getString(R.string.OBBack));
        back.setFocusable(true);
        back.setScaleX(LocaleController.isRTL ? -1f : 1f);
        back.setOnClickListener(v -> {
            if (v != back) return;
            onExplicitReadingInteraction();
            previousPage();
        });
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        backParams.setMarginEnd(dp(10));
        topRow.addView(back, backParams);

        TextView wordmark = ExpressiveStyle.label(context, "materialless", 22, colors.text, true);
        wordmark.setGravity(Gravity.CENTER);
        wordmark.setMinHeight(dp(48));
        wordmark.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
        wordmark.setBackground(ExpressiveStyle.shape(colors.surface, 28, 28));
        topRow.addView(wordmark, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));

        stepLabel = ExpressiveStyle.label(context, "", 13, colors.secondary, true);
        stepLabel.setGravity(Gravity.CENTER);
        stepLabel.setPaddingRelative(dp(12), dp(6), dp(12), dp(6));
        stepLabel.setBackground(ExpressiveStyle.shape(colors.surface, 18, 18));
        header.addView(stepLabel, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 9));
        rail = new LinearLayout(context);
        rail.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(rail, ExpressiveStyle.row(MATCH_PARENT, dp(5), 0, 8));
        for (int i = 0; i < progress.length; i++) {
            View bar = progress[i] = new View(context);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, MATCH_PARENT, 1);
            if (i > 1) p.setMarginStart(dp(5));
            rail.addView(bar, p);
        }

        jumpToActions = button(context, getString(R.string.OBGoToFinishOrExit), false);
        jumpToActions.setVisibility(View.GONE);
        jumpToActions.setOnClickListener(v -> {
            if (v != jumpToActions) return;
            requestShortcutReveal(v, currentActionShortcutTarget(), null);
        });
        header.addView(jumpToActions, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
        scroll = new ScrollView(context) {
            @Override
            public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
                boolean revealed = super.requestChildRectangleOnScreen(child, rectangle, immediate);
                if (this == scroll && revealed) {
                    abandonReadingPosition();
                    if (!shortcutRevealExecuting) abandonShortcutReveal();
                }
                return revealed;
            }

            @Override
            public boolean performAccessibilityAction(int action, Bundle arguments) {
                if (this == scroll && isReadingScrollAction(action)) onExplicitReadingInteraction();
                return super.performAccessibilityAction(action, arguments);
            }
        };
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        body = vertical(context);
        body.setPaddingRelative(dp(20), dp(8), dp(20), dp(12));
        scrollContent.addView(body, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        // Bloom: the brand vignette belongs between the welcome's title and its actions.
        // On very short or big-text windows adaptToWindow moves the actions ahead of art.
        welcomeArt = vertical(context);
        welcomeArt.setPaddingRelative(dp(20), 0, dp(20), dp(12));
        scrollContent.addView(welcomeArt, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        scroll.addView(scrollContent, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        screen.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        appearancePreviewSlot = vertical(context);
        appearancePreviewSlot.setPaddingRelative(dp(20), dp(4), dp(20), dp(4));
        appearancePreviewSlot.setVisibility(View.GONE);
        screen.addView(appearancePreviewSlot, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        // Start fail-safe in a single scroll stream. Only promote the footer
        // after we know the actual measured viewport and its own wrapped height.
        footer = vertical(context);
        footer.setPaddingRelative(dp(20), dp(10), dp(20), dp(12));
        scrollContent.addView(footer, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        primary = button(context, "", true);
        primary.setMinHeight(dp(60));
        primary.setOnClickListener(v -> {
            if (v != primary) return;
            onExplicitReadingInteraction();
            if (page == WELCOME && !fromSettings) requestExit(false);
            else nextPage();
        });
        footer.addView(primary, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        skip = button(context, "", false);
        skip.setMinHeight(dp(48));
        skip.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
        skip.setOnClickListener(v -> {
            if (v != skip) return;
            onExplicitReadingInteraction();
            if (page == WELCOME && !fromSettings) nextPage();
            else requestExit(false);
        });
        // One prominent sign-in path and one tonal appearance path. File migration and
        // cloud restore are optional utility actions, not competing setup steps.
        footer.addView(skip, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 8));
        entryUtilities = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                boolean two = getChildCount() == 2 && getChildAt(1).getVisibility() == VISIBLE;
                boolean stack = two && (MeasureSpec.getSize(widthSpec) < dp(310)
                        || getResources().getConfiguration().fontScale > 1.3f);
                int orientation = stack ? VERTICAL : HORIZONTAL;
                if (getOrientation() != orientation) {
                    setOrientation(orientation);
                    for (int i = 0; i < getChildCount(); i++) {
                        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) getChildAt(i).getLayoutParams();
                        p.width = stack ? MATCH_PARENT : 0;
                        p.weight = stack ? 0f : 1f;
                        p.setMarginStart(i == 1 && !stack ? dp(8) : 0);
                        p.topMargin = i == 1 && stack ? dp(8) : 0;
                    }
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        entryUtilities.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(entryUtilities, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 10));
        bringPlugins = utilityButton(context, getString(R.string.OBImportPlugins));
        utilityIcon(bringPlugins, R.drawable.msg_plugins);
        bringPlugins.setOnClickListener(v -> {
            if (v != bringPlugins) return;
            if (page != WELCOME || !v.isShown() || !v.isEnabled()) return;
            onExplicitReadingInteraction();
            openMigrationFromWelcome();
        });
        entryUtilities.addView(bringPlugins, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        cloudSettings = utilityButton(context, getString(fromSettings ? R.string.OBFlowCloudTools : R.string.OBFlowCloudAfterLogin));
        cloudSettings.setContentDescription(getString(fromSettings ? R.string.OBCloudTools : R.string.OBCloudRestoreAfterLogin));
        utilityIcon(cloudSettings, R.drawable.cloud_sync);
        cloudSettings.setOnClickListener(v -> {
            if (v != cloudSettings) return;
            if (page != WELCOME || !v.isShown() || !v.isEnabled()) return;
            onExplicitReadingInteraction();
            requestCloudSettings();
        });
        LinearLayout.LayoutParams cloudButtonParams = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        cloudButtonParams.setMarginStart(dp(8));
        entryUtilities.addView(cloudSettings, cloudButtonParams);
        classicIntro = utilityButton(context, getString(R.string.OBLanguageIntro));
        classicIntro.setContentDescription(getString(R.string.OBUseTelegramSClassicWelcome));
        utilityIcon(classicIntro, R.drawable.msg_language);
        classicIntro.setOnClickListener(v -> {
            if (v != classicIntro) return;
            if (page != WELCOME || fromSettings || !v.isShown() || !v.isEnabled()) return;
            onExplicitReadingInteraction();
            requestExit(true);
        });
        footer.addView(classicIntro, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 4));
        exitHint = ExpressiveStyle.label(context, "", 12, colors.secondary, false);
        exitHint.setGravity(Gravity.CENTER);
        footer.addView(exitHint, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 4));

        screen.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v == screen && (r-l != or-ol || b-t != ob-ot)) queueAdaptiveLayout();
        });
        footer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v == footer && (r-l != or-ol || b-t != ob-ot)) queueAdaptiveLayout();
        });
        appearancePreviewSlot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v == appearancePreviewSlot && (r-l != or-ol || b-t != ob-ot)) queueAdaptiveLayout();
        });
        body.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v == body && (r-l != or-ol || b-t != ob-ot)) queueAdaptiveLayout();
        });
        previewPinned = false;
        onInsets(mSystemInsets.left,
                mSystemInsets.top == 0 && !AndroidUtilities.isTablet() ? AndroidUtilities.statusBarHeight : mSystemInsets.top,
                mSystemInsets.right, mSystemInsets.bottom);
        fragmentView = root;
        syncImport();
        renderPage(false);
        return fragmentView;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        if (screen != null) {
            // VERTICAL edge-to-edge dispatch has already consumed parent horizontal insets.
            // Use the remaining insets, including cutouts, exactly once.
            screen.setPadding(left, top, right, bottom);
            queueAdaptiveLayout();
        }
    }

    private void queueAdaptiveLayout() {
        if (screen == null || isPaused || isFinished || (adaptiveQueued && adaptiveOwner == screen)) return;
        cancelAdaptiveLayout();
        final View owner = screen;
        final int generation = ++adaptiveGeneration;
        adaptiveOwner = owner;
        adaptiveQueued = true;
        adaptLayout = () -> {
            if (generation != adaptiveGeneration) return;
            adaptiveQueued = false;
            adaptiveOwner = null;
            adaptLayout = null;
            if (owner == screen && owner.isAttachedToWindow() && !isFinished && !isPaused) adaptToWindow();
        };
        if (!owner.post(adaptLayout)) cancelAdaptiveLayout();
    }

    private void cancelAdaptiveLayout() {
        adaptiveGeneration++;
        if (adaptiveOwner != null && adaptLayout != null) adaptiveOwner.removeCallbacks(adaptLayout);
        adaptiveOwner = null;
        adaptLayout = null;
        adaptiveQueued = false;
    }

    private void cancelPageMotion() {
        if (body == null) return;
        body.animate().cancel();
        if (body.getTranslationY() != 0f) body.setTranslationY(0f);
        if (body.getAlpha() != 1f) body.setAlpha(1f);
        if (welcomeArt != null) {
            welcomeArt.animate().cancel();
            welcomeArt.setTranslationY(0f);
            welcomeArt.setAlpha(1f);
        }
    }

    /** Saved reading position is passive UI state, never an action or picker authorization. */
    private static final class ReadingPosition {
        final int page, reviewEditPage, anchorIndex, anchorOffsetDp, scrollDp;
        final boolean directMigration, appearanceCommitAttempted;

        ReadingPosition(int page, int reviewEditPage, boolean directMigration, boolean appearanceCommitAttempted,
                int anchorIndex, int anchorOffsetDp, int scrollDp) {
            this.page = page;
            this.reviewEditPage = reviewEditPage;
            this.directMigration = directMigration;
            this.appearanceCommitAttempted = appearanceCommitAttempted;
            this.scrollDp = Math.max(0, Math.min(MAX_READING_DP, scrollDp));
            this.anchorIndex = this.scrollDp == 0 || anchorIndex < 0 || anchorIndex > MAX_READING_ANCHOR
                    ? -1 : anchorIndex;
            this.anchorOffsetDp = this.anchorIndex < 0 ? 0
                    : Math.max(-MAX_READING_DP, Math.min(MAX_READING_DP, anchorOffsetDp));
        }

        boolean matches(int page, int reviewEditPage, boolean directMigration, boolean appearanceCommitAttempted) {
            return this.page == page && this.reviewEditPage == reviewEditPage
                    && this.directMigration == directMigration
                    && this.appearanceCommitAttempted == appearanceCommitAttempted;
        }

        Bundle toBundle() {
            Bundle state = new Bundle();
            state.putInt("page", page);
            state.putInt("review", reviewEditPage);
            state.putBoolean("direct", directMigration);
            state.putBoolean("applied", appearanceCommitAttempted);
            state.putInt("anchor", anchorIndex);
            state.putInt("offset", anchorOffsetDp);
            state.putInt("scroll", scrollDp);
            return state;
        }

        static ReadingPosition fromBundle(Bundle state) {
            if (state == null || !state.containsKey("page") || !state.containsKey("scroll")) return null;
            try {
                int page = state.getInt("page", -1);
                int review = state.getInt("review", -1);
                boolean applied = state.getBoolean("applied", false);
                if (page < WELCOME || page > READY || review != -1
                        && (review != page || page != APPEARANCE && page != MIGRATE)
                        || applied && page != READY) return null;
                return new ReadingPosition(page, review, state.getBoolean("direct", false), applied,
                        state.getInt("anchor", -1), state.getInt("offset", 0), state.getInt("scroll", 0));
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }

    private boolean renderedReadingContextMatches() {
        return renderedPage == page && renderedReviewEditPage == reviewEditPage
                && renderedDirectMigration == directMigration
                && renderedAppearanceCommitAttempted == appearanceCommitAttempted;
    }

    private boolean readingContextMatches(ReadingPosition position) {
        return position != null && position.matches(page, reviewEditPage, directMigration, appearanceCommitAttempted);
    }

    private boolean readingHierarchyMeasured() {
        return screen != null && header != null && scroll != null && scrollContent != null && body != null
                && scroll.getParent() == screen && scrollContent.getParent() == scroll
                && body.getParent() == scrollContent && scroll.getWidth() > 0 && scroll.getHeight() > 0
                && scrollContent.getHeight() > 0;
    }

    private ArrayList<View> readingAnchors() {
        ArrayList<View> anchors = new ArrayList<>();
        anchors.add(header);
        for (int i = 0; i < body.getChildCount(); i++) {
            View row = body.getChildAt(i);
            if (personalization != null && row == personalization.getView()) {
                anchors.addAll(personalization.getReadingAnchors());
            } else {
                anchors.add(row);
            }
        }
        // Keep ordinal identity independent of where the adaptive footer lives.
        anchors.add(footer);
        anchors.add(welcomeArt);
        return anchors;
    }

    private Rect readingBounds(View anchor) {
        if (anchor == null || anchor.getWidth() <= 0 || anchor.getHeight() <= 0) return null;
        View child = anchor;
        while (child != scrollContent) {
            if (child.getVisibility() != View.VISIBLE || !(child.getParent() instanceof View)) return null;
            child = (View) child.getParent();
        }
        if (scrollContent.getVisibility() != View.VISIBLE) return null;
        Rect bounds = new Rect(0, 0, anchor.getWidth(), anchor.getHeight());
        scrollContent.offsetDescendantRectToMyCoords(anchor, bounds);
        return bounds;
    }

    private int readingPxToDp(int pixels) {
        return Math.round(pixels / Math.max(0.01f, scroll.getResources().getDisplayMetrics().density));
    }

    private int readingDpToPx(int value) {
        return Math.round(value * Math.max(0.01f, scroll.getResources().getDisplayMetrics().density));
    }

    private ReadingPosition captureReadingPosition() {
        if (!renderedReadingContextMatches() || !readingHierarchyMeasured()) return null;
        int y = Math.max(0, scroll.getScrollY());
        int anchorIndex = -1, offset = 0;
        if (y > 0) {
            ArrayList<View> anchors = readingAnchors();
            long bestDistance = Long.MAX_VALUE;
            for (int i = 0; i < anchors.size() && i <= MAX_READING_ANCHOR; i++) {
                Rect bounds = readingBounds(anchors.get(i));
                if (bounds == null || bounds.height() <= 0) continue;
                long distance = y < bounds.top ? (long) bounds.top - y
                        : y >= bounds.bottom ? (long) y - bounds.bottom + 1 : 0;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    anchorIndex = i;
                    offset = readingPxToDp(y - bounds.top);
                }
            }
        }
        return new ReadingPosition(page, reviewEditPage, directMigration, appearanceCommitAttempted,
                anchorIndex, offset, readingPxToDp(y));
    }

    private ReadingPosition readingForReplacement() {
        return readingContextMatches(pendingReadingPosition) ? pendingReadingPosition : captureReadingPosition();
    }

    private void cancelReadingRestore() {
        readingRestoreGeneration++;
        if (readingRestoreObserver != null && readingRestoreObserver.isAlive() && readingRestoreListener != null) {
            readingRestoreObserver.removeOnPreDrawListener(readingRestoreListener);
        }
        readingRestoreObserver = null;
        readingRestoreListener = null;
    }

    private void abandonReadingPosition() {
        pendingReadingPosition = null;
        cancelReadingRestore();
    }

    /** A revealed destination is authorized only by a current explicit shortcut click. */
    private static final class ShortcutReveal {
        final Activity activity;
        final View owner, ownerContent, source, target, preferredArea;
        final ScrollView ownerScroll;
        final int renderGeneration, actionGeneration;

        ShortcutReveal(Activity activity, View owner, ScrollView ownerScroll, View ownerContent, View source,
                View target, View preferredArea, int renderGeneration, int actionGeneration) {
            this.activity = activity;
            this.owner = owner;
            this.ownerScroll = ownerScroll;
            this.ownerContent = ownerContent;
            this.source = source;
            this.target = target;
            this.preferredArea = preferredArea;
            this.renderGeneration = renderGeneration;
            this.actionGeneration = actionGeneration;
        }
    }

    private View currentActionShortcutTarget() {
        if (footer == null) return null;
        if (primary != null && primary.isShown() && primary.isEnabled() && isReadingDescendant(primary, footer)) {
            return primary;
        }
        if (skip != null && skip.isShown() && skip.isEnabled() && isReadingDescendant(skip, footer)) {
            return skip;
        }
        return null;
    }

    private void updateJumpToActionsEnabled() {
        if (jumpToActions == null) return;
        // The layout decides whether the shortcut is needed; current actions
        // decide whether it can do anything, without another layout change.
        boolean enabled = page != WELCOME && currentActionShortcutTarget() != null;
        jumpToActions.setEnabled(enabled);
        jumpToActions.setAlpha(enabled ? 1f : .45f);
    }

    private boolean isShortcutView(View view, View ancestor) {
        return view != null && ancestor != null && view.isAttachedToWindow()
                && view.isShown() && view.isEnabled() && isReadingDescendant(view, ancestor);
    }

    private boolean isShortcutDestinationCurrent(View source, View target, View preferredArea) {
        Activity activity = getParentActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || isFinished || isPaused
                || isRemovingFromStack() || !isLastFragment() || !renderedReadingContextMatches()
                || screen == null || scroll == null || scrollContent == null
                || !isShortcutView(source, scrollContent) || !isShortcutView(target, scrollContent)) return false;
        try {
            // The currently managed, unobscured navigation owner matters
            // even though the shortcut itself has no picker authorization.
            if (activity instanceof OnboardingPickerOrigin.Host) {
                if (!((OnboardingPickerOrigin.Host) activity).allowsOnboardingPickerResult(this)) return false;
            } else if (BaseFragment.hasSheets(this) || getVisibleDialog() != null && getVisibleDialog().isShowing()) {
                return false;
            }
        } catch (RuntimeException ignored) {
            return false;
        }
        if (source == jumpToActions) {
            return page != WELCOME && preferredArea == null && footer != null && footer.getParent() == scrollContent
                    && isReadingDescendant(source, header) && target == currentActionShortcutTarget();
        }
        return page == APPEARANCE && personalization != null && personalization.getView().getParent() == body
                && personalization.isPreviewReturnSource(source) && target == personalization.getPreviewLabel()
                && preferredArea == personalization.getPreviewPanel() && isShortcutView(preferredArea, scrollContent);
    }

    private boolean isShortcutRevealCurrent(ShortcutReveal reveal) {
        return reveal == pendingShortcutReveal && reveal.actionGeneration == shortcutRevealGeneration
                && reveal.activity == getParentActivity()
                && reveal.renderGeneration == renderedContentGeneration && reveal.owner == screen
                && reveal.ownerScroll == scroll && reveal.ownerContent == scrollContent
                && reveal.owner.isAttachedToWindow()
                && isShortcutDestinationCurrent(reveal.source, reveal.target, reveal.preferredArea);
    }

    private void removeShortcutRevealListener() {
        if (shortcutRevealObserver != null && shortcutRevealObserver.isAlive() && shortcutRevealListener != null) {
            shortcutRevealObserver.removeOnPreDrawListener(shortcutRevealListener);
        }
        shortcutRevealObserver = null;
        shortcutRevealListener = null;
    }

    private void abandonShortcutReveal() {
        shortcutRevealGeneration++;
        pendingShortcutReveal = null;
        removeShortcutRevealListener();
    }

    private void onExplicitReadingInteraction() {
        abandonReadingPosition();
        abandonShortcutReveal();
    }

    private void requestShortcutReveal(View source, View target, View preferredArea) {
        if (!isShortcutDestinationCurrent(source, target, preferredArea)) return;
        onExplicitReadingInteraction();
        final ShortcutReveal reveal = new ShortcutReveal(getParentActivity(), screen, scroll, scrollContent,
                source, target, preferredArea, renderedContentGeneration, shortcutRevealGeneration);
        final ViewTreeObserver observer = reveal.owner.getViewTreeObserver();
        if (!observer.isAlive()) return;
        pendingShortcutReveal = reveal;
        shortcutRevealObserver = observer;
        shortcutRevealListener = new ViewTreeObserver.OnPreDrawListener() {
            private int waits;

            @Override
            public boolean onPreDraw() {
                if (shortcutRevealListener != this || !isShortcutRevealCurrent(reveal) || readingTouchActive) {
                    if (shortcutRevealListener == this) abandonShortcutReveal();
                    else if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                    return true;
                }
                // Follow real reflow and current destination geometry, not an
                // interim inline layout or its transient scroll range.
                if (adaptiveQueued || reveal.owner.isLayoutRequested() || reveal.ownerScroll.isLayoutRequested()
                        || reveal.ownerContent.isLayoutRequested() || reveal.target.isLayoutRequested()
                        || !readingHierarchyMeasured() || reveal.target.getWidth() <= 0
                        || reveal.target.getHeight() <= 0 || reveal.preferredArea != null
                            && (reveal.preferredArea.isLayoutRequested() || reveal.preferredArea.getWidth() <= 0
                                || reveal.preferredArea.getHeight() <= 0)) {
                    if (++waits >= MAX_READING_RESTORE_WAITS) abandonShortcutReveal();
                    else reveal.owner.postInvalidateOnAnimation();
                    return true;
                }
                removeShortcutRevealListener();
                shortcutRevealExecuting = true;
                try {
                    performShortcutReveal(reveal);
                } finally {
                    shortcutRevealExecuting = false;
                    if (pendingShortcutReveal == reveal) abandonShortcutReveal();
                }
                return true;
            }
        };
        observer.addOnPreDrawListener(shortcutRevealListener);
        reveal.owner.invalidate();
    }

    private boolean shortcutRectVisible(View view, Rect rectangle) {
        Rect visible = new Rect();
        return view.getLocalVisibleRect(visible) && visible.width() > 0
                && visible.top <= rectangle.top && visible.bottom >= rectangle.bottom;
    }

    private boolean shortcutLeadingVisible(View view, Rect rectangle) {
        if (view.getHeight() <= rectangle.height()) return shortcutRectVisible(view, rectangle);
        // An oversized target cannot be fully shown; allow accessibility
        // focus once a useful leading portion is actually visible, even
        // when an inset/fading edge clips the last pixels of the request.
        Rect visible = new Rect();
        return view.getLocalVisibleRect(visible) && visible.width() > 0
                && visible.top <= rectangle.top
                && visible.bottom >= rectangle.top + Math.min(rectangle.height(), dp(48));
    }

    private void performShortcutReveal(ShortcutReveal reveal) {
        if (!isShortcutRevealCurrent(reveal)) return;
        int viewport = reveal.ownerScroll.getHeight() - reveal.ownerScroll.getPaddingTop()
                - reveal.ownerScroll.getPaddingBottom();
        if (viewport <= 0) return;
        AccessibilityManager manager = (AccessibilityManager) reveal.target.getContext()
                .getSystemService(Context.ACCESSIBILITY_SERVICE);
        boolean exploration = manager != null && manager.isTouchExplorationEnabled();
        boolean keyboard = !exploration && !reveal.target.isInTouchMode();
        // Keyboard focus may itself request a large rectangle. Do that
        // before the final bounded reveal, not after it.
        if (keyboard) {
            if (!reveal.target.isFocusable()) {
                reveal.target.setFocusable(true);
                if (!isShortcutRevealCurrent(reveal)) return;
            }
            reveal.target.requestFocus();
            if (!isShortcutRevealCurrent(reveal)) return;
            viewport = reveal.ownerScroll.getHeight() - reveal.ownerScroll.getPaddingTop()
                    - reveal.ownerScroll.getPaddingBottom();
            if (viewport <= 0) return;
        }
        View preferred = reveal.preferredArea;
        if (preferred != null && preferred.getHeight() <= viewport) {
            Rect whole = new Rect(0, 0, preferred.getWidth(), preferred.getHeight());
            if (!shortcutRectVisible(preferred, whole)) preferred.requestRectangleOnScreen(new Rect(whole), true);
            if (!isShortcutRevealCurrent(reveal)) return;
        }
        // On touch, visually return to the sample. For keyboard/TalkBack the
        // meaningful summary label is the destination even in a short window.
        View destination = !keyboard && !exploration && preferred != null ? preferred : reveal.target;
        Rect leading = new Rect(0, 0, destination.getWidth(), Math.min(viewport, destination.getHeight()));
        if (!shortcutRectVisible(destination, leading)) destination.requestRectangleOnScreen(new Rect(leading), true);
        if (!isShortcutRevealCurrent(reveal) || !shortcutLeadingVisible(destination, leading)) return;
        if (exploration && manager.isTouchExplorationEnabled()) {
            reveal.target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }
    }

    private boolean isReadingScrollAction(int action) {
        return action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                || android.os.Build.VERSION.SDK_INT >= 23
                && (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId()
                    || action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId()
                    || action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
    }

    private void rememberReadingBeforeAdaptive() {
        if (!readingTouchActive && pendingShortcutReveal == null && pendingReadingPosition == null) {
            ReadingPosition reading = captureReadingPosition();
            if (reading != null && reading.scrollDp > 0) pendingReadingPosition = reading;
        }
    }

    private void restoreReadingPosition(ReadingPosition position) {
        long target = readingDpToPx(position.scrollDp);
        if (position.anchorIndex >= 0) {
            ArrayList<View> anchors = readingAnchors();
            if (position.anchorIndex < anchors.size()) {
                Rect bounds = readingBounds(anchors.get(position.anchorIndex));
                if (bounds != null && bounds.height() > 0) {
                    int offset = readingDpToPx(position.anchorOffsetDp);
                    target = (long) bounds.top + Math.min(offset, bounds.height() - 1);
                }
            }
        }
        // ScrollView clamps against the actual measured viewport/content range.
        scroll.scrollTo(0, (int) Math.max(0, Math.min(Integer.MAX_VALUE, target)));
    }

    private void queueReadingRestore() {
        if (!readingContextMatches(pendingReadingPosition) || screen == null || scroll == null
                || isFinished || isPaused) return;
        if (readingRestoreListener != null) {
            screen.invalidate();
            return;
        }
        final View owner = screen;
        final ScrollView ownerScroll = scroll;
        final View ownerContent = scrollContent;
        final ReadingPosition position = pendingReadingPosition;
        final int generation = ++readingRestoreGeneration;
        final ViewTreeObserver observer = owner.getViewTreeObserver();
        if (!observer.isAlive()) return;
        readingRestoreObserver = observer;
        readingRestoreListener = new ViewTreeObserver.OnPreDrawListener() {
            private int waits;

            @Override
            public boolean onPreDraw() {
                if (readingRestoreListener != this || generation != readingRestoreGeneration
                        || owner != screen || ownerScroll != scroll || ownerContent != scrollContent
                        || position != pendingReadingPosition || !readingContextMatches(position)
                        || !renderedReadingContextMatches()) {
                    if (readingRestoreListener == this) cancelReadingRestore();
                    else if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                    return true;
                }
                if (!owner.isAttachedToWindow() || isFinished || isPaused) {
                    cancelReadingRestore();
                    return true;
                }
                if (readingTouchActive) {
                    abandonReadingPosition();
                    return true;
                }
                // Follow the measured adaptive layout, not the provisional
                // inline arrangement or a layout-triggered ScrollView clamp.
                if (adaptiveQueued || owner.isLayoutRequested() || ownerScroll.isLayoutRequested()
                        || ownerContent.isLayoutRequested() || !readingHierarchyMeasured()) {
                    if (++waits >= MAX_READING_RESTORE_WAITS) abandonReadingPosition();
                    return true;
                }
                abandonReadingPosition();
                restoreReadingPosition(position);
                return true;
            }
        };
        observer.addOnPreDrawListener(readingRestoreListener);
        owner.invalidate();
    }

    private View visibleInputFocus(View container) {
        View focus = container.findFocus();
        Rect visible = new Rect();
        return focus != null && focus.isFocused() && focus.isShown() && focus.getGlobalVisibleRect(visible)
                && visible.width() > 0 && visible.height() > 0 ? focus : null;
    }

    private static boolean isReadingDescendant(View view, View ancestor) {
        for (View child = view; child != null;
                child = child.getParent() instanceof View ? (View) child.getParent() : null) {
            if (child == ancestor) return true;
        }
        return false;
    }

    private void restoreMovedInputFocus(View focus, View movedContainer, View owner, int generation, boolean pinned) {
        if (focus == null || owner != screen || generation != renderedContentGeneration
                || !renderedReadingContextMatches() || !focus.isShown() || !focus.isEnabled() || !focus.isFocusable()
                || !isReadingDescendant(focus, movedContainer) || !isReadingDescendant(movedContainer, owner)) return;
        // Android may assign a fallback input focus synchronously during
        // removal. The original, visible focused control is still the target.
        if (focus.requestFocus() && !pinned && owner == screen && generation == renderedContentGeneration
                && renderedReadingContextMatches()) {
            // Revealing the user's actual focused control takes precedence
            // over passive reading restoration. Never synthesize TalkBack focus.
            abandonReadingPosition();
        }
    }

    private void adaptToWindow() {
        if (screen == null || footer == null || screen.getWidth() <= 0 || screen.getHeight() <= 0 || isFinished) return;
        final View focusOwner = screen;
        final int focusGeneration = renderedContentGeneration;
        int availableWidth = screen.getWidth() - screen.getPaddingLeft() - screen.getPaddingRight();
        int availableHeight = screen.getHeight() - screen.getPaddingTop() - screen.getPaddingBottom();
        float fontScale = screen.getResources().getConfiguration().fontScale;
        // Measure the natural footer independently of a shrinking sticky viewport.
        footer.measure(View.MeasureSpec.makeMeasureSpec(Math.max(0, availableWidth), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int footerHeight = footer.getMeasuredHeight();
        // Leave at least a useful reading/interaction viewport; the entire footer
        // belongs to the scroll stream when native wrapping or a small window makes it tall.
        boolean pinFooter = canPinFooter(availableWidth, availableHeight, footerHeight, fontScale);
        int jumpVisibility = !pinFooter && page != WELCOME ? View.VISIBLE : View.GONE;
        ViewGroup target = pinFooter ? screen : scrollContent;
        boolean artFirst = page == WELCOME && shouldPutWelcomeArtBeforeActions(availableHeight, fontScale);
        boolean reorderInlineFooter = !pinFooter && footer.getParent() == scrollContent
                && artFirst != (scrollContent.indexOfChild(welcomeArt) < scrollContent.indexOfChild(footer));
        // Preview pinning is stricter than footer pinning. Never trade away
        // access to choices for a decorative sample; use the actual inset viewport.
        boolean pinPreview = pinFooter && page == APPEARANCE && personalization != null
                && canPinPreview(availableWidth, availableHeight, footerHeight)
                && availableHeight - footerHeight - personalization.measurePinnedPreview(
                        Math.max(0, availableWidth - dp(40))) - dp(8) >= dp(360);
        boolean movePreview = page == APPEARANCE && personalization != null && pinPreview != previewPinned;
        if (focusOwner != screen || focusGeneration != renderedContentGeneration || !renderedReadingContextMatches()) return;
        boolean resizeInlinePreview = page == APPEARANCE && personalization != null && !pinPreview
                && personalization.needsInlinePreviewViewport(availableHeight, fontScale);
        if (jumpToActions.getVisibility() != jumpVisibility || footer.getParent() != target || reorderInlineFooter
                || movePreview || resizeInlinePreview) {
            rememberReadingBeforeAdaptive();
        }
        jumpToActions.setVisibility(jumpVisibility);
        updateJumpToActionsEnabled();
        if (footer.getParent() != target || reorderInlineFooter) {
            View movedFooter = footer;
            View focused = visibleInputFocus(movedFooter);
            ((ViewGroup) footer.getParent()).removeView(footer);
            if (pinFooter) screen.addView(footer, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            else scrollContent.addView(footer, scrollContent.indexOfChild(welcomeArt) + (artFirst ? 1 : 0),
                    new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            restoreMovedInputFocus(focused, movedFooter, focusOwner, focusGeneration, pinFooter);
        }
        // A real focus listener can synchronously render a newer page/tree.
        // Never continue with the old adaptive decisions after such a change.
        if (focusOwner != screen || focusGeneration != renderedContentGeneration || !renderedReadingContextMatches()) return;
        if (movePreview) {
            View movedPreview = personalization.getPreviewPanel();
            View focused = visibleInputFocus(movedPreview);
            previewPinned = pinPreview;
            View previewPanel = personalization.placePreview(pinPreview);
            if (pinPreview) {
                appearancePreviewSlot.addView(previewPanel, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
                appearancePreviewSlot.setVisibility(View.VISIBLE);
            } else appearancePreviewSlot.setVisibility(View.GONE);
            restoreMovedInputFocus(focused, movedPreview, focusOwner, focusGeneration, pinPreview);
        }
        if (focusOwner != screen || focusGeneration != renderedContentGeneration || !renderedReadingContextMatches()) return;
        if (page == APPEARANCE && personalization != null && !pinPreview) {
            personalization.setInlinePreviewViewport(availableHeight, fontScale);
        }
        if (focusOwner != screen || focusGeneration != renderedContentGeneration || !renderedReadingContextMatches()) return;
        queueReadingRestore();
    }

    private static boolean canPinFooter(int width, int height, int footerHeight, float fontScale) {
        return width >= dp(340) && height >= dp(570) && fontScale <= 1.25f
                && height - footerHeight >= dp(360);
    }

    private static boolean shouldPutWelcomeArtBeforeActions(int height, float fontScale) {
        return height >= dp(520) && fontScale <= 1.3f;
    }

    private static boolean canPinPreview(int width, int height, int footerHeight) {
        return width >= dp(360) && height >= dp(760) && height - footerHeight >= dp(580);
    }

    private static LinearLayout vertical(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView button(Context context, String title, boolean prominent) {
        int background = prominent ? colors.primary : colors.surface;
        TextView view = ExpressiveStyle.label(context, title, 16, ExpressiveStyle.ink(background), true);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(52));
        view.setPaddingRelative(dp(18), dp(12), dp(18), dp(12));
        view.setBackground(ExpressiveStyle.button(background, 28, 0));
        view.setFocusable(true);
        view.setClickable(true);
        MaterialMotion.pressCard(view, false);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
        return view;
    }

    private TextView utilityButton(Context context, String title) {
        TextView view = button(context, title, false);
        view.setTextSize(14);
        view.setMinHeight(dp(48));
        view.setPaddingRelative(dp(10), dp(8), dp(10), dp(8));
        view.setTextColor(colors.text);
        view.setBackground(ExpressiveStyle.button(
                ExpressiveStyle.actionSurface(colors.surface, colors.primary, colors.text), 22, 0));
        return view;
    }

    private void utilityIcon(TextView view, int resource) {
        // Use the active icon-pack resources, and keep the text readable at large font sizes.
        android.content.res.Resources resources = view.getContext().getResources();
        tw.nekomimi.nekogram.ui.icons.IconsResources icons =
                resources instanceof tw.nekomimi.nekogram.ui.icons.IconsResources
                        ? (tw.nekomimi.nekogram.ui.icons.IconsResources) resources
                        : new tw.nekomimi.nekogram.ui.icons.IconsResources(resources);
        try {
            android.graphics.drawable.Drawable icon = icons.getDrawable(resource);
            if (icon == null) return;
            icon = icon.mutate();
            icon.setTint(view.getCurrentTextColor());
            icon.setBounds(0, 0, dp(18), dp(18));
            view.setCompoundDrawablesRelative(icon, null, null, null);
            view.setCompoundDrawablePadding(dp(6));
        } catch (RuntimeException error) {
            // A broken external icon pack must not make first-run navigation inaccessible.
            FileLog.e(error);
        }
    }

    private TextView heading(Context context, String title) {
        TextView view = ExpressiveStyle.label(context, title, 32, colors.text, true);
        view.setLineSpacing(dp(2), 1f);
        if (android.os.Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        body.addView(view, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
        return view;
    }

    private TextView paragraph(Context context, String value, int top) {
        TextView view = ExpressiveStyle.label(context, value, 16, colors.secondary, false);
        view.setLineSpacing(dp(3), 1f);
        body.addView(view, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, top));
        return view;
    }

    private void hero(Context context, int scene) {
        hero(context, scene, scene == OnboardingHeroView.WELCOME ? WRAP_CONTENT : 208);
    }

    private void hero(Context context, int scene, int height) {
        OnboardingHeroView art = new OnboardingHeroView(context, getResourceProvider());
        art.setScene(scene);
        body.addView(art, ExpressiveStyle.row(MATCH_PARENT, height == WRAP_CONTENT ? WRAP_CONTENT : dp(height), 0, 14));
    }

    private void migrationHelp(Context context) {
        TextView disclosure = button(context, "", false);
        disclosure.setMinHeight(dp(48));
        body.addView(disclosure, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 12));

        LinearLayout details = vertical(context);
        details.setPaddingRelative(dp(16), dp(14), dp(16), dp(14));
        details.setBackground(ExpressiveStyle.shape(colors.surface, 24, 24));
        details.addView(ExpressiveStyle.label(context, getString(R.string.OB1ExportFiles), 15, colors.text, true));
        details.addView(ExpressiveStyle.label(context,
                getString(R.string.OBExportFromYourOtherClient),
                14, colors.secondary, false), ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 4));
        details.addView(ExpressiveStyle.label(context, getString(R.string.OB2ChooseCompatibleFiles), 15, colors.text, true),
                ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 12));
        details.addView(ExpressiveStyle.label(context,
                getString(R.string.OBPluginPyElyxEafIncluding),
                14, colors.secondary, false), ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 4));
        details.addView(ExpressiveStyle.label(context,
                getString(R.string.OBPluginsAreCodeReviewThem),
                14, colors.secondary, false), ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 12));
        body.addView(details, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 8));

        Runnable update = () -> {
            disclosure.setText(migrationHelpExpanded ? getString(R.string.OBHideInstructions)
                    : getString(R.string.OBHowToExportSupportedFormats));
            details.setVisibility(migrationHelpExpanded ? View.VISIBLE : View.GONE);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                disclosure.setStateDescription(migrationHelpExpanded ? getString(R.string.OBExpanded) : getString(R.string.OBCollapsed));
            }
        };
        disclosure.setOnClickListener(v -> {
            if (page != MIGRATE || disclosure.getParent() != body) return;
            onExplicitReadingInteraction();
            migrationHelpExpanded = !migrationHelpExpanded;
            update.run();
        });
        update.run();
    }

    private void informationCard(Context context, String title, String detail, int top) {
        LinearLayout card = vertical(context);
        card.setPaddingRelative(dp(18), dp(15), dp(18), dp(15));
        card.setBackground(ExpressiveStyle.shape(colors.surface, 24, 24));
        TextView cardTitle = ExpressiveStyle.label(context, title, 17, colors.text, true);
        utilityIcon(cardTitle, R.drawable.msg_info);
        card.addView(cardTitle, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        TextView description = ExpressiveStyle.label(context, detail, 14, colors.secondary, false);
        description.setLineSpacing(dp(2), 1f);
        card.addView(description, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 5));
        body.addView(card, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, top));
    }

    private void clearPersonalizationCallbacks() {
        personalization.setOnDraftChanged(null);
        personalization.setReadingInteractionCallback(null);
        personalization.setPreviewReturnCallback(null);
    }

    private void ensurePersonalization(Context context) {
        if (personalization == null) {
            personalization = new OnboardingPersonalization(context, getResourceProvider(), draft, this);
            final OnboardingPersonalization owner = personalization;
            owner.setOnDraftChanged(() -> {
                if (personalization == owner && page == APPEARANCE && owner.getView().getParent() == body) {
                    updateChrome();
                    queueAdaptiveLayout();
                }
            });
            owner.setReadingInteractionCallback(() -> {
                if (personalization == owner && page == APPEARANCE && owner.getView().getParent() == body) {
                    onExplicitReadingInteraction();
                }
            });
            owner.setPreviewReturnCallback(source -> {
                if (personalization == owner && page == APPEARANCE && owner.getView().getParent() == body) {
                    requestShortcutReveal(source, owner.getPreviewLabel(), owner.getPreviewPanel());
                }
            });
        }
    }

    private void renderPage(boolean animate) {
        activeTransitionConsent = null;
        abandonShortcutReveal();
        Context context = body.getContext();
        cancelPageMotion();
        ReadingPosition reading = readingForReplacement();
        cancelReadingRestore();
        pendingReadingPosition = reading;
        boolean pageChanged = renderedPage != page;
        renderedContentGeneration++;
        renderedPage = page;
        renderedReviewEditPage = reviewEditPage;
        renderedDirectMigration = directMigration;
        renderedAppearanceCommitAttempted = appearanceCommitAttempted;
        body.removeAllViews();
        appearancePreviewSlot.removeAllViews();
        appearancePreviewSlot.setVisibility(View.GONE);
        previewPinned = false;
        welcomeArt.removeAllViews();
        welcomeArt.setVisibility(page == WELCOME ? View.VISIBLE : View.GONE);
        picker = null;
        importStatus = null;
        appearanceImport = null;
        TextView pageTitle;

        switch (page) {
            case APPEARANCE:
                pageTitle = heading(context, getString(R.string.OBMakeItYours));
                paragraph(context, getString(R.string.OBChooseALayoutOrFine), 10);
                ensurePersonalization(context);
                // Start with the preview inline; adapt only after a real measured layout.
                personalization.placePreview(false);
                View choices = personalization.getView();
                if (choices.getParent() instanceof ViewGroup) {
                    ((ViewGroup) choices.getParent()).removeView(choices);
                }
                body.addView(choices, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 16));
                if (reviewEditPage != APPEARANCE) {
                    appearanceImport = utilityButton(context, getString(R.string.OBFlowOptionalImport));
                    appearanceImport.setOnClickListener(v -> {
                        if (v != appearanceImport || v.getParent() != body) return;
                        onExplicitReadingInteraction();
                        openMigrationFromAppearance();
                    });
                    body.addView(appearanceImport, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 16));
                }
                break;
            case MIGRATE:
                pageTitle = heading(context, getString(R.string.OBBringYourPlugins));
                paragraph(context, getString(R.string.OBChoosePluginFilesExportedFrom), 6);
                // Trust is explained before the chooser, not after a large illustration.
                informationCard(context, getString(R.string.OBAddedDisabled),
                        getString(R.string.OBImportTrust), 12);
                picker = button(context, getString(R.string.OBChoosePluginFiles), true);
                picker.setOnClickListener(v -> {
                    if (v != picker) return;
                    onExplicitReadingInteraction();
                    onPickerAction(v);
                });
                body.addView(picker, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 14));
                importStatus = ExpressiveStyle.label(context, "", 14, colors.text, true);
                importStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                body.addView(importStatus, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 10));
                migrationHelp(context);
                hero(context, OnboardingHeroView.PLUGINS, 128);
                break;
            case READY:
                pageTitle = heading(context, appearanceCommitAttempted
                        ? getString(R.string.OBContinue) : getString(R.string.OBReviewSetup));
                OnboardingPersonalization.Draft review = personalization != null ? personalization.snapshot() : draft;
                String appearance = appearanceCommitAttempted
                        ? appearanceCommitPartial
                            ? getString(R.string.OBSomeAppearanceSettingsMayHave)
                            : getString(R.string.OBAppearanceSaved)
                        : review == null ? getString(R.string.OBYourCurrentAppearanceWillStay)
                            : review.describeChanges();
                informationCard(context, appearanceCommitAttempted ? getString(R.string.OBAppearance)
                        : getString(R.string.OBAppearanceToSave), appearance, 12);
                if (!appearanceCommitAttempted) {
                    TextView editAppearance = button(context, getString(R.string.OBEditAppearance), false);
                    editAppearance.setOnClickListener(v -> {
                        if (v.getParent() != body || page != READY) return;
                        onExplicitReadingInteraction();
                        editReview(APPEARANCE);
                    });
                    body.addView(editAppearance, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
                }

                if (hasImportReceipt()) {
                    TextView importHeading = ExpressiveStyle.label(context, getString(R.string.OBPluginImport), 16, colors.text, true);
                    if (android.os.Build.VERSION.SDK_INT >= 28) importHeading.setAccessibilityHeading(true);
                    body.addView(importHeading, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 16));
                    // The operation may still settle while its owner is on the review page.
                    importStatus = ExpressiveStyle.label(context, "", 14, colors.secondary, false);
                    importStatus.setLineSpacing(dp(2), 1f);
                    importStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                    body.addView(importStatus, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
                    paragraph(context, getString(R.string.OBPluginImportsAreAddedDisabled), 12);
                }
                if (!appearanceCommitAttempted) {
                    TextView editPlugins = utilityButton(context, getString(hasImportReceipt() ?
                            R.string.OBReviewOrChoosePlugins : R.string.OBFlowOptionalImport));
                    editPlugins.setOnClickListener(v -> {
                        if (v.getParent() != body || page != READY) return;
                        onExplicitReadingInteraction();
                        editReview(MIGRATE);
                    });
                    body.addView(editPlugins, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 12));
                }
                break;
            default:
                pageTitle = heading(context, getString(fromSettings ? R.string.OBSettingsEntryTitle : R.string.OBWelcomeTitle));
                pageTitle.setTextSize(39);
                pageTitle.setLetterSpacing(-.024f);
                pageTitle.setLineSpacing(dp(2), 1f);
                pageTitle.setGravity(Gravity.CENTER);
                // The accent line is optional; never sacrifice heading contrast for color.
                if (androidx.core.graphics.ColorUtils.calculateContrast(colors.primary, colors.canvas) >= 4.5) {
                    android.text.SpannableString title = new android.text.SpannableString(pageTitle.getText());
                    int secondLine = title.toString().indexOf('\n') + 1;
                    if (secondLine > 0) {
                        title.setSpan(new android.text.style.ForegroundColorSpan(colors.primary), secondLine,
                                title.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        pageTitle.setText(title);
                    }
                }
                paragraph(context, fromSettings
                        ? getString(R.string.OBPersonalizeTheLookOrImport)
                        : getString(R.string.OBFlowWelcomeIntro), 10).setGravity(Gravity.CENTER);
                OnboardingHeroView entryArt = new OnboardingHeroView(context, getResourceProvider());
                entryArt.setScene(OnboardingHeroView.WELCOME);
                welcomeArt.addView(entryArt, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
                TextView artCaption = ExpressiveStyle.label(context,
                        getString(R.string.OBFlowArtCaption),
                        12, colors.secondary, false);
                artCaption.setGravity(Gravity.CENTER);
                artCaption.setPaddingRelative(dp(12), dp(6), dp(12), dp(6));
                artCaption.setBackground(ExpressiveStyle.shape(colors.surface, 18, 18));
                welcomeArt.addView(artCaption, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
                break;
        }

        updateChrome();
        if (reading == null || reading.scrollDp == 0) {
            pendingReadingPosition = null;
            scroll.scrollTo(0, 0);
        }
        if (android.os.Build.VERSION.SDK_INT >= 28 &&
                !android.text.TextUtils.equals(body.getAccessibilityPaneTitle(), pageTitle.getText())) {
            body.setAccessibilityPaneTitle(pageTitle.getText());
        }
        queueAdaptiveLayout();
        if (animate && pageChanged) {
            // The real MaterialMotion gate includes system animator settings, LiteMode, and app animations.
            // A staged motion-off choice may further suppress decoration, never override that gate.
            if (MaterialMotion.enabled() && !isPaused
                    && (android.os.Build.VERSION.SDK_INT >= 26 || AndroidUtilities.getAnimatorDurationScale() > 0f)
                    && (personalization == null || personalization.allowsMotion())) {
                MaterialMotion.changed(body, 12);
                if (page == WELCOME) MaterialMotion.changed(welcomeArt, 8);
            }
            if (android.os.Build.VERSION.SDK_INT < 28) {
                final int announcedPage = page;
                final View announcedBody = body;
                pageTitle.post(() -> {
                    if (!isFinished && !isPaused && page == announcedPage && body == announcedBody
                            && pageTitle.isAttachedToWindow()) {
                        pageTitle.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                    }
                });
            }
        }
    }

    private void setProminent(TextView view, boolean prominent) {
        if (Boolean.valueOf(prominent).equals(view.getTag())) return;
        view.setTag(prominent);
        int color = prominent ? colors.primary : colors.surface;
        view.setBackground(ExpressiveStyle.button(color, 28, 0));
        view.setTextColor(ExpressiveStyle.ink(color));
    }

    private boolean preferPicker() {
        return !importBusy && (pickerNeedsRetry || pickerAwaiting || importInterrupted || importPhase == OnboardingImportSession.State.ENGINE_UNAVAILABLE
                || latestFailed() > 0 || (importPhase == null ? imported + skipped : seenImported + seenSkipped) == 0);
    }

    private static void setTextIfChanged(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    private void updateChrome() {
        displayedChoosePlugins = false;
        displayedStopImportId = null;
        displayedPickerActivity = null;
        displayedPickerAccount = -1;
        displayedPickerSession = null;
        if (primary == null) return;
        boolean atEntry = page == WELCOME;
        boolean available = !importBusy && !pickerOpen && !completing;
        boolean canAdvance = !pickerOpen && !completing;
        boolean hasDraftChanges = hasDraftChanges();
        back.setVisibility(atEntry || appearanceCommitAttempted ? View.GONE : View.VISIBLE);
        back.setEnabled(!pickerOpen && !completing);
        classicIntro.setVisibility(atEntry && !fromSettings ? View.VISIBLE : View.GONE);
        classicIntro.setEnabled(!completing);
        stepLabel.setVisibility(atEntry ? View.GONE : View.VISIBLE);
        rail.setVisibility(atEntry || page == MIGRATE || directMigration || reviewEditPage != -1 ? View.GONE : View.VISIBLE);
        setTextIfChanged(stepLabel, reviewEditPage != -1
                ? page == APPEARANCE ? getString(R.string.OBEditingAppearance) : getString(R.string.OBEditingImport)
                : page == MIGRATE ? getString(R.string.OBImportOptional)
                : directMigration ? getString(R.string.OBReviewSetup2)
                : formatString(R.string.OBStepProgress, page == APPEARANCE ? 1 : 2, 2));
        progress[WELCOME].setVisibility(View.GONE);
        progress[MIGRATE].setVisibility(View.GONE);
        for (int i = 1; i < progress.length; i++) {
            int tint = i <= page ? colors.primary : colors.outline;
            if (!Integer.valueOf(tint).equals(progress[i].getTag())) {
                progress[i].setTag(tint);
                progress[i].setBackground(ExpressiveStyle.shape(tint, 4, 4));
            }
        }

        String label;
        if (atEntry) {
            label = fromSettings ? getString(R.string.OBPersonalizeAppearance)
                    : hasDraftChanges ? getString(R.string.OBSignInWithoutSaving) : getString(R.string.OBSignInToTelegram);
        } else if (page == APPEARANCE) {
            label = reviewEditPage == APPEARANCE ? getString(R.string.OBReturnToReview)
                    : shouldReview() ? getString(R.string.OBNextReview)
                    : getString(fromSettings ? R.string.OBClose : R.string.OBSignInToTelegram);
        } else if (page == MIGRATE) {
            label = importBusy
                    ? importStopping ? getString(R.string.OBContinueWithoutWaiting)
                            : getString(R.string.OBStopImportContinue)
                    : reviewEditPage == MIGRATE ? getString(R.string.OBReturnToReview)
                        : shouldReview() ? getString(R.string.OBNextReview)
                        : fromSettings ? getString(R.string.OBCloseWithoutImport)
                        : getString(R.string.OBSignInWithoutImport);
        } else {
            label = fromSettings ? hasDraftChanges ? getString(R.string.OBSaveSetup) : getString(R.string.OBClose)
                    : hasDraftChanges ? getString(R.string.OBSaveSetupSignIn) : getString(R.string.OBSignInToTelegram);
        }
        setTextIfChanged(primary, label);
        setProminent(primary, page != MIGRATE || !preferPicker());
        primary.setEnabled(canAdvance);
        primary.setAlpha(canAdvance ? 1f : .45f);
        entryUtilities.setVisibility(atEntry ? View.VISIBLE : View.GONE);
        bringPlugins.setVisibility(atEntry ? View.VISIBLE : View.GONE);
        if (appearanceImport != null) {
            setTextIfChanged(appearanceImport, getString(importBusy ? R.string.OBViewImport : R.string.OBFlowOptionalImport));
            appearanceImport.setEnabled(!pickerOpen && !completing);
        }
        cloudSettings.setVisibility(atEntry ? View.VISIBLE : View.GONE);
        cloudSettings.setEnabled(atEntry && !pickerOpen && !completing);
        bringPlugins.setEnabled(atEntry && !pickerOpen && !completing);
        setTextIfChanged(bringPlugins, importBusy ? getString(R.string.OBViewImport) : getString(R.string.OBImportPlugins));
        setTextIfChanged(skip, atEntry
                ? fromSettings ? hasDraftChanges ? getString(R.string.OBDiscardChanges) : getString(R.string.OBClose)
                    : getString(R.string.OBPersonalize)
                : fromSettings ? getString(R.string.OBCloseWithoutSaving)
                : getString(R.string.OBSignInWithoutSaving));
        // No duplicate escape action after an unchanged setup: the primary already exits.
        skip.setVisibility(appearanceCommitAttempted
                || page == READY && !hasDraftChanges && canAdvance
                || page == APPEARANCE && reviewEditPage == -1 && !shouldReview()
                ? View.GONE : View.VISIBLE);
        boolean canExit = !completing;
        skip.setEnabled(canExit);
        skip.setAlpha(canExit ? 1f : .45f);
        updateJumpToActionsEnabled();

        exitHint.setVisibility(imported > 0 || importBusy || importInterrupted
                || importPhase == OnboardingImportSession.State.ENGINE_UNAVAILABLE ? View.VISIBLE : View.GONE);
        // The detailed status is already a polite live region on migration and review.
        // On the other pages announce the exit hint instead, without two announcements.
        exitHint.setAccessibilityLiveRegion(importStatus == null
                ? View.ACCESSIBILITY_LIVE_REGION_POLITE : View.ACCESSIBILITY_LIVE_REGION_NONE);
        setTextIfChanged(exitHint, importBusy
                ? getString(importPhase == OnboardingImportSession.State.WAITING_INSTALLER
                    ? R.string.OBWaitingInstallerExitHint : R.string.OBYouCanLeaveWithoutWaiting)
                : importPhase == OnboardingImportSession.State.ENGINE_UNAVAILABLE
                    ? getString(R.string.OBImportEngineUnavailableHint)
                    : importInterrupted ? getString(R.string.OBImportWasInterruptedCheckPlugins)
                    : getString(R.string.OBAddedDisabledHint));

        if (picker != null) {
            setProminent(picker, preferPicker());
            boolean canPick = available || (importBusy && !importStopping && !completing);
            displayedChoosePlugins = page == MIGRATE && available;
            displayedStopImportId = page == MIGRATE && importBusy && !importStopping && !completing
                    ? importId : null;
            if (displayedChoosePlugins || displayedStopImportId != null) {
                displayedPickerActivity = getParentActivity();
                displayedPickerAccount = currentAccount;
                displayedPickerSession = currentAccount >= 0 && currentAccount < UserConfig.MAX_ACCOUNT_COUNT
                        ? UserConfig.getInstance(currentAccount).getAccountSession() : null;
            }
            picker.setEnabled(canPick);
            picker.setAlpha(canPick ? 1f : .45f);
            setTextIfChanged(picker, importBusy
                    ? importStopping
                        ? importPhase == OnboardingImportSession.State.FINALIZING ? getString(R.string.OBFinishing)
                            : importPhase == OnboardingImportSession.State.WAITING_INSTALLER ? getString(R.string.OBWaitingForInstaller)
                            : getString(R.string.OBStopping)
                        : getString(R.string.OBStopRemainingImport)
                    : pickerNeedsRetry || pickerAwaiting || latestFailed() > 0 || importInterrupted || importPhase == OnboardingImportSession.State.ENGINE_UNAVAILABLE
                        ? getString(R.string.OBChooseFilesAgain)
                    : imported > 0 || skipped > 0 ? getString(R.string.OBChooseMoreFiles) : getString(R.string.OBChoosePluginFiles));
        }
        if (importStatus != null) {
            String status = migrationStatus();
            if (page == READY && importId != null &&
                    (imported != seenImported || skipped != seenSkipped || failed != seenFailed)) {
                status += "\n\n" + formatString(R.string.OBLatestImportReceipt, seenImported, seenSkipped, seenFailed);
            }
            // The import poll runs while attached; avoid repeating an unchanged live-region announcement.
            if (!status.contentEquals(importStatus.getText())) importStatus.setText(status);
        }
    }

    private int latestFailed() {
        return importPhase == null ? failed : seenFailed;
    }

    private String migrationStatus() {
        String status;
        if (importBusy) {
            if (importPhase == OnboardingImportSession.State.WAITING_INSTALLER) {
                status = getString(R.string.OBWaitingForInstallerResult);
            } else if (importPhase == OnboardingImportSession.State.STOPPING) {
                status = getString(R.string.OBStoppingRemainingFilesAnAdmitted);
            } else if (importPhase == OnboardingImportSession.State.FINALIZING) {
                status = getString(R.string.OBFinishingAndReleasingTemporaryFiles);
            } else if (importPhase == OnboardingImportSession.State.INSTALLING) {
                status = getString(R.string.OBCheckingMetadataAndAddingDisabled);
            } else {
                status = getString(R.string.OBReadingAndCheckingSelectedFiles);
            }
        } else if (pickerOpen || pickerAwaiting) {
            status = getString(R.string.OBWaitingForFileSelection);
        } else if (importInterrupted) {
            status = getString(R.string.OBImportWasInterruptedTheResult);
        } else if (importCanceled) {
            status = getString(R.string.OBRemainingTransferStoppedAddedPlugins);
        } else if (importPhase == OnboardingImportSession.State.ENGINE_UNAVAILABLE) {
            status = getString(R.string.OBImportEngineUnavailable);
        } else if (latestFailed() > 0) {
            status = getString(R.string.OBSomeItemsCouldNotBe);
        } else if ((importPhase == null ? skipped : seenSkipped) > 0) {
            status = getString(R.string.OBConflictsWereSkippedExistingEntries);
        } else if ((importPhase == null ? imported : seenImported) > 0) {
            status = getString(R.string.OBImportAdded);
        } else {
            status = getString(R.string.OBImportIsOptionalYouCan);
        }
        if (imported + skipped + failed > 0 || importInterrupted || importCanceled
                || importPhase == OnboardingImportSession.State.WAITING_INSTALLER
                || importPhase == OnboardingImportSession.State.ENGINE_UNAVAILABLE || latestNotAttempted > 0) {
            status += "\n" + knownImportCounts();
        }
        if (importPhase == OnboardingImportSession.State.ENGINE_UNAVAILABLE || latestNotAttempted > 0) {
            status += "\n" + formatString(R.string.OBImportNotAttempted, latestNotAttempted);
        }
        if (!importBusy && pickerNeedsRetry && !pickerAwaiting) {
            // No plugin import was necessarily admitted. Keep an existing
            // receipt and explain only that a file selection must be repeated.
            String retry = getString(R.string.OBPickerSelectionInterrupted);
            status = hasImportReceipt() ? status + "\n\n" + retry : retry;
        }
        return status;
    }

    private String knownImportCounts() {
        return formatString(R.string.OBKnownImportReceipt, imported, skipped, failed);
    }

    /** A settings wizard belongs to its original login; first run has no active account. */
    private boolean canChoosePluginsForSession() {
        if (fromSettings) return getCloudSetupSession() != null;
        if (currentAccount < 0 || currentAccount >= UserConfig.MAX_ACCOUNT_COUNT
                || currentAccount != UserConfig.selectedAccount || UserConfig.getActivatedAccountsCount() != 0) {
            return false;
        }
        UserConfig.AccountSession session = UserConfig.getInstance(currentAccount).getAccountSession();
        return session != null && session.userId == 0L;
    }

    private void retirePicker(boolean needsRetry) {
        if (pickerOrigin != null) pickerOrigin.releaseRequest();
        pickerOrigin = null;
        pickerOpen = pickerAwaiting = false;
        pickerNeedsRetry = needsRetry;
    }

    private void pickPlugins() {
        syncImport();
        Activity activity = getParentActivity();
        if (page != MIGRATE || pickerOpen || completing || isFinished
                || activity == null || getParentLayout() == null) return;
        if (importBusy) {
            reviewChangedImport();
            return;
        }
        // If Android resumed the wizard before its result, an explicit
        // reselect supersedes the older ticket rather than reusing it.
        retirePicker(false);
        if (!canChoosePluginsForSession()) {
            pickerNeedsRetry = true;
            updateChrome();
            Toast.makeText(activity, getString(R.string.OBPickerSessionChanged), Toast.LENGTH_LONG).show();
            return;
        }
        OnboardingPickerOrigin origin = new OnboardingPickerOrigin(this);
        int requestCode = origin.registerRequest();
        if (requestCode < 0 || origin.currentActivity() != activity || !canChoosePluginsForSession()) {
            origin.releaseRequest();
            pickerNeedsRetry = true;
            updateChrome();
            Toast.makeText(activity, getString(R.string.OBPickerUnavailableRetry), Toast.LENGTH_LONG).show();
            return;
        }
        pickerOrigin = origin;
        pickerOpen = pickerAwaiting = true;
        try {
            updateChrome();
            if (origin.currentActivity() != activity || !canChoosePluginsForSession()) {
                throw new IllegalStateException("Picker owner changed");
            }
            activity.startActivityForResult(OnboardingPluginImport.createPickerIntent(), requestCode);
        } catch (RuntimeException ignored) {
            FileLog.e("Onboarding file picker could not be opened");
            retirePicker(true);
            updateChrome();
            Toast.makeText(activity, getString(R.string.OBPickerUnavailableRetry), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (!OnboardingPickerOrigin.isPickerRequest(requestCode)) {
            super.onActivityResultFragment(requestCode, resultCode, data);
            return;
        }
        OnboardingPickerOrigin origin = pickerOrigin;
        if (!pickerAwaiting || origin == null || !origin.matchesDispatchedResult(requestCode)) return;
        Activity activity = origin.currentActivity();
        boolean abandoned = origin.wasAbandoned() || resultCode == Activity.RESULT_OK && activity == null;
        retirePicker(abandoned && page == MIGRATE && !completing && !isFinished);
        syncImport();
        if (page != MIGRATE || isFinished || completing) {
            updateChrome();
            return;
        }
        if (resultCode != Activity.RESULT_OK) {
            // An ordinary cancellation in the live chooser is not a failed
            // import, unlike a ticket retired by host destruction.
            updateChrome();
            return;
        }
        if (activity == null || origin.currentActivity() != activity || !canChoosePluginsForSession()
                || data == null || importBusy) {
            pickerNeedsRetry = true;
            updateChrome();
            return;
        }
        try {
            OnboardingImportSession.Snapshot started = OnboardingPluginImport.importResult(activity, data);
            if (started == null) {
                pickerNeedsRetry = true;
            } else if (!started.id.equals(importId)) {
                importId = started.id;
                seenImported = seenSkipped = seenFailed = 0;
                latestNotAttempted = 0;
                importInterrupted = false;
            }
            refreshImport();
        } catch (RuntimeException ignored) {
            // Selection/admission can fail before a job has any per-file
            // receipts. Do not invent a failed plugin or expose provider data.
            FileLog.e("Onboarding plugin selection failed");
            pickerNeedsRetry = true;
            refreshImport();
        }
    }

    private void openMigrationFromWelcome() {
        syncImport();
        if (page != WELCOME || pickerOpen || completing || isFinished) return;
        retirePicker(false);
        directMigration = true;
        page = MIGRATE;
        renderPage(true);
    }

    private void openMigrationFromAppearance() {
        syncImport();
        if (page != APPEARANCE || reviewEditPage != -1 || pickerOpen || completing || isFinished) return;
        retirePicker(false);
        directMigration = false;
        page = MIGRATE;
        renderPage(true);
    }

    private void editReview(int target) {
        if (page != READY || completing || appearanceCommitAttempted || pickerOpen || isFinished) return;
        if (target != APPEARANCE && target != MIGRATE) return;
        reviewEditPage = target;
        retirePicker(false);
        page = target;
        renderPage(true);
    }

    private boolean hasImportReceipt() {
        return importBusy || importInterrupted || importCanceled || importPhase != null
                || imported + skipped + failed > 0;
    }

    private boolean shouldReview() {
        return hasDraftChanges() || hasImportReceipt();
    }

    private void advanceFromMigration() {
        advanceFromMigration(null);
    }

    private void advanceFromMigration(ImportTransitionConsent consent) {
        if (consent != null) {
            syncImport();
            if (!validateImportTransition(consent)) return;
        }
        boolean returning = reviewEditPage == MIGRATE;
        if (!returning && !shouldReview()) {
            complete(false, false, false, consent);
            return;
        }
        retirePicker(false);
        reviewEditPage = -1;
        if (!returning) reviewOrigin = MIGRATE;
        page = READY;
        renderPage(true);
    }

    private void advanceFromAppearance() {
        retirePicker(false);
        if (reviewEditPage == APPEARANCE) {
            reviewEditPage = -1;
        } else {
            if (!shouldReview()) {
                complete(false);
                return;
            }
            reviewOrigin = APPEARANCE;
        }
        page = READY;
        renderPage(true);
    }

    private void nextPage() {
        syncImport();
        if (pickerOpen || completing || isFinished) return;
        if (page == WELCOME) directMigration = false;
        if (page == APPEARANCE) {
            advanceFromAppearance();
            return;
        }
        if (page == MIGRATE && pickerAwaiting) retirePicker(false);
        if ((page == MIGRATE || page == READY) && importBusy && !importStopping) {
            Activity activity = getParentActivity();
            if (activity == null) return;
            final boolean finish = page == READY;
            ImportTransitionConsent consent = beginImportConsent(activity, false);
            if (consent == null) return;
            AlertDialog dialog = new AlertDialog.Builder(activity, getResourceProvider())
                    .setTitle(getString(R.string.OBStopRemainingImport2))
                    .setMessage(getString(R.string.OBTheCurrentFileMayFinish))
                    .setNegativeButton(getString(R.string.OBStay), null)
                    .setPositiveButton(getString(R.string.OBContinue), (d, which) ->
                        acceptImportConsent(consent, d, () -> {
                            if (finish) complete(false, false, false, consent);
                            else advanceFromMigration(consent);
                        })).create();
            showImportConsent(consent, dialog);
            return;
        }
        if (page == READY) complete(false);
        else if (page == MIGRATE) advanceFromMigration();
        else {
            page++;
            renderPage(true);
        }
    }

    private void previousPage() {
        if (pickerOpen || completing || appearanceCommitAttempted || page <= WELCOME) return;
        retirePicker(false);
        if (reviewEditPage == page) {
            reviewEditPage = -1;
            page = READY;
        } else {
            page = page == READY ? reviewOrigin : page == MIGRATE && directMigration ? WELCOME : page - 1;
            if (page == WELCOME) directMigration = false;
        }
        renderPage(true);
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (invoked) onExplicitReadingInteraction();
        if (completing) return false;
        if (appearanceCommitAttempted) {
            // Save was explicit; never return to stale editable pre-save controls.
            if (invoked) nextPage();
            return false;
        }
        if (pickerOpen || (page == WELCOME && importBusy)) {
            if (invoked) requestExit(false);
            return false;
        }
        if (page > WELCOME) {
            if (invoked) previousPage();
            return false;
        }
        // On the first screen a normal system Back may close the root; it does not mark onboarding complete.
        return super.onBackPressed(invoked);
    }

    private boolean hasDraftChanges() {
        return !appearanceCommitAttempted && (personalization != null ? personalization.hasChanges()
                : draft != null && draft.hasChanges());
    }

    private void requestExit(boolean classic) {
        if (completing || isFinished) return;
        Activity activity = getParentActivity();
        if (activity == null) return;
        syncImport();
        if (!hasDraftChanges() && !importBusy) {
            // Even the no-dialog departure is consent to the current
            // no-transfer state, not to a newly admitted active transfer.
            ImportTransitionConsent consent = beginImportConsent(activity, false);
            if (consent == null) return;
            consent.used = consent.accepted = true;
            try {
                complete(true, classic, false, consent);
            } finally {
                retireImportConsent(consent);
            }
            return;
        }
        String message = hasDraftChanges()
                ? getString(R.string.OBYourAppearanceChangesWonT) : "";
        if (importBusy) {
            if (!message.isEmpty()) message += "\n\n";
            message += getString(importPhase == OnboardingImportSession.State.WAITING_INSTALLER
                    ? R.string.OBWaitingForInstallerResult : R.string.OBWeLlStopRemainingImports);
        }
        if (imported > 0 || importBusy) {
            if (!message.isEmpty()) message += "\n\n";
            message += getString(R.string.OBAlreadyImportedPluginsWillStay);
        }
        ImportTransitionConsent consent = beginImportConsent(activity, false);
        if (consent == null) return;
        AlertDialog dialog = new AlertDialog.Builder(activity, getResourceProvider())
                .setTitle(getString(R.string.OBLeaveWithoutSaving))
                .setMessage(message)
                .setNegativeButton(getString(R.string.OBStay), null)
                .setPositiveButton(fromSettings ? getString(R.string.OBLeave)
                                : classic ? getString(R.string.OBOpenIntro) : getString(R.string.OBSignIn),
                        (d, which) -> acceptImportConsent(consent, d,
                                () -> complete(true, classic, false, consent)))
                .create();
        showImportConsent(consent, dialog);
    }

    /** Settings-origin cloud handoff is tied to the session that opened this wizard. */
    public UserConfig.AccountSession getCloudSetupSession() {
        if (!fromSettings || cloudSetupAccount < 0 || currentAccount != cloudSetupAccount
                || UserConfig.selectedAccount != cloudSetupAccount) return null;
        return UserConfig.getInstance(cloudSetupAccount).matchesAccountSession(cloudSetupSession)
                ? cloudSetupSession : null;
    }

    private void requestCloudSettings() {
        Activity activity = getParentActivity();
        if (activity == null || page != WELCOME || completing || pickerOpen || isFinished
                || fromSettings && getCloudSetupSession() == null) return;
        // Only LaunchActivity can perform either actual cloud handoff.
        // Never stop an import for a route this host cannot open.
        if (!(activity instanceof LaunchActivity)
                || !fromSettings && !((LaunchActivity) activity).allowsOnboardingCloudLogin()) {
            Toast.makeText(activity, getString(R.string.OBCloudOpenLater), Toast.LENGTH_LONG).show();
            return;
        }
        syncImport();
        if (fromSettings && !((LaunchActivity) activity).canOpenCloudSettingsFromSetup(this)) {
            Toast.makeText(activity, getString(R.string.OBCloudOpenLater), Toast.LENGTH_LONG).show();
            return;
        }
        String message = getString(fromSettings ? R.string.OBCloudToolsDescription : R.string.OBCloudRestoreDescription);
        if (hasDraftChanges()) message += "\n\n" + getString(fromSettings
                ? R.string.OBCloudDraftRestart : R.string.OBYourAppearanceChangesWonT);
        if (importBusy) {
            message += "\n\n" + getString(importPhase == OnboardingImportSession.State.WAITING_INSTALLER
                    ? R.string.OBWaitingForInstallerResult : R.string.OBWeLlStopRemainingImports);
            message += "\n\n" + getString(R.string.OBCloudPendingImportWarning);
        }
        if (imported > 0 || importBusy) message += "\n\n" + getString(R.string.OBAlreadyImportedPluginsWillStay);
        ImportTransitionConsent consent = beginImportConsent(activity, true);
        if (consent == null) return;
        AlertDialog dialog = new AlertDialog.Builder(activity, getResourceProvider())
                .setTitle(getString(R.string.OBCloudTools))
                .setMessage(message)
                .setNegativeButton(getString(R.string.OBStay), null)
                .setPositiveButton(getString(fromSettings ? R.string.OBCloudOpen : R.string.OBCloudSignIn),
                        (d, which) -> acceptImportConsent(consent, d, () -> {
                            if (!fromSettings) {
                                complete(true, false, true, consent);
                                return;
                            }
                            // The accepted action is already posted after
                            // dismissal; check again at the actual cloud open.
                            syncImport();
                            if (!validateImportTransition(consent)) return;
                            if (!((LaunchActivity) activity).openCloudSettingsFromSetup(this)) {
                                Toast.makeText(activity, getString(R.string.OBCloudOpenLater), Toast.LENGTH_LONG).show();
                            }
                        })).create();
        showImportConsent(consent, dialog);
    }

    private void complete(boolean skipSetup) {
        complete(skipSetup, false);
    }

    private void complete(boolean skipSetup, boolean useClassicIntro) {
        complete(skipSetup, useClassicIntro, false);
    }

    private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin) {
        complete(skipSetup, useClassicIntro, cloudAfterLogin, null);
    }

    private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin,
            ImportTransitionConsent consent) {
        syncImport();
        if (!validateImportTransition(consent)) return;
        if (completing || isFinished || (!skipSetup && (pickerOpen || (importBusy && !importStopping)))) return;
        activeTransitionConsent = null;
        retirePicker(false);
        Activity activity = getParentActivity();
        if (activity == null) return;
        completing = true;
        updateChrome();
        if (!skipSetup && !appearanceCommitAttempted && draft != null) ensurePersonalization(activity);
        // Applying a theme may request a rebuild, which can recreate the fragment's view.
        // Keep the applying instance rather than reading a possibly rebuilt field afterward.
        OnboardingPersonalization current = personalization;
        if (!skipSetup && !appearanceCommitAttempted && current != null && current.hasChanges()) {
            appearanceCommitAttempted = true;
            appearanceCommitPartial = true; // until the apply call actually returns
            // The preview is only a prediction. Never offer a process restart
            // based on an unconfirmed or interrupted appearance save.
            appearanceCommitRestart = false;
            try {
                appearanceCommitRestart = current.apply();
                appearanceCommitPartial = current.didApplyFail();
                if (appearanceCommitPartial) {
                    Toast.makeText(activity, getString(current.didBooleanApplyFail() || current.didThemeApplyFail()
                            || current.didFontApplyUnconfirmed()
                            ? R.string.OBAppearanceSavePartial : R.string.OBCouldNotApplyTheSelected), Toast.LENGTH_LONG).show();
                }
            } catch (RuntimeException e) {
                appearanceCommitRestart = false;
                appearanceCommitPartial = true;
                FileLog.e(e);
                Toast.makeText(activity, getString(current.didBooleanApplyFail() || current.didThemeApplyFail()
                        || current.didFontApplyUnconfirmed()
                        ? R.string.OBAppearanceSavePartial : R.string.OBSomeSettingsCouldNotBe), Toast.LENGTH_LONG).show();
            }
        }
        boolean changed = appearanceCommitAttempted;
        boolean restart = appearanceCommitRestart;

        if (!fromSettings) {
            // First-launch UI ends here. Login/registration/proxy/terms remain the original flow.
            // The original intro is an explicit alternate route, never a second mandatory welcome.
            // Replace this fragment inside its existing phone/tablet container.
            final String cloudToken = cloudAfterLogin ? java.util.UUID.randomUUID().toString() : null;
            BaseFragment destination = useClassicIntro ? new IntroActivity()
                    : new LoginActivity().setOnboardingCloudToken(cloudToken);
            boolean accepted = false;
            try {
                accepted = presentFragment(new INavigationLayout.NavigationParams(destination)
                        .setRemoveLast(true).setCheckPresentFromDelegate(false));
            } catch (RuntimeException error) {
                FileLog.e(error);
            }
            if (accepted) {
                if (useClassicIntro) OnboardingState.complete(activity);
                else if (cloudToken != null) {
                    if (!OnboardingState.completeToCloudLogin(activity, currentAccount, cloudToken)) {
                        OnboardingState.completeToLogin(activity);
                        Toast.makeText(activity, getString(R.string.OBCloudOpenLater), Toast.LENGTH_LONG).show();
                    }
                } else OnboardingState.completeToLogin(activity);
            } else if (!isFinished) {
                completing = false;
                if (appearanceCommitAttempted) renderPage(false);
                else updateChrome();
            }
            return;
        }

        if (restart) {
            // The navigation dock is constructed by MainTabsActivity. When re-running setup
            // from Settings, a structural change needs the same normal restart as its settings toggle.
            // The restart kills the process. Warn before a user chooses to restart
            // while a migration result is still pending; Later remains available.
            syncImport();
            final boolean warnedImport = importBusy;
            final String warnedImportId = importId;
            String restartMessage = getString(R.string.OBSomeInterfaceChangesTakeEffect);
            if (warnedImport) restartMessage += "\n\n" + getString(R.string.OBRestartPendingImportWarning);
            boolean[] handled = {false};
            AlertDialog dialog = new AlertDialog.Builder(activity, getResourceProvider())
                     .setTitle(appearanceCommitPartial ? getString(R.string.OBSomeSettingsCouldNotBe2)
                            : getString(R.string.OBSettingsApplied))
                    .setMessage(restartMessage)
                    .setNegativeButton(getString(R.string.OBLater), (d, which) -> {
                        if (handled[0]) return;
                        handled[0] = true;
                        appearanceCommitRestart = false;
                        closeSettings(changed);
                    })
                    .setPositiveButton(getString(R.string.OBRestart), (d, which) -> {
                        if (handled[0]) return;
                        handled[0] = true;
                        // A newer pending session may have started while this dialog was open.
                        // Do not restart it without the warning the user actually saw.
                        syncImport();
                        if (importBusy && (!warnedImport || !java.util.Objects.equals(warnedImportId, importId))) {
                            appearanceCommitRestart = false;
                            Toast.makeText(activity, getString(R.string.OBRestartDeferredImport), Toast.LENGTH_LONG).show();
                            closeSettings(changed);
                            return;
                        }
                        try {
                            AppRestartHelper.triggerRebirth(activity, new Intent(activity, LaunchActivity.class));
                        } catch (RuntimeException error) {
                            FileLog.e(error);
                            recoverCompletion();
                        }
                    })
                    .create();
            dialog.setCanCancel(false);
            dialog.setCancelable(false);
            dialog.setCanceledOnTouchOutside(false);
            if (showDialog(dialog, d -> {
                if (!handled[0] && !isFinished) recoverCompletion();
            }) == null) recoverCompletion();
        } else {
            closeSettings(changed);
        }
    }

    private void recoverCompletion() {
        completing = false;
        if (appearanceCommitAttempted && body != null) {
            reviewEditPage = -1;
            page = READY;
            renderPage(false);
        } else {
            updateChrome();
        }
    }

    private void closeSettings(boolean changed) {
        INavigationLayout layout = getParentLayout();
        boolean accepted = false;
        try {
            accepted = finishFragment(true);
        } catch (RuntimeException error) {
            FileLog.e(error);
        }
        if (accepted) {
            if (changed && layout != null) layout.rebuildAllFragmentViews(true, true);
        } else if (!isFinished) {
            completing = false;
            if (appearanceCommitAttempted) renderPage(false);
            else updateChrome();
        }
    }

    @Override
    public void saveSelfArgs(Bundle args) {
        super.saveSelfArgs(args);
        syncImport();
        args.putString(STATE_IMPORT_ID, importId);
        args.putIntArray(STATE_IMPORT_SEEN, new int[]{seenImported, seenSkipped, seenFailed});
        args.putBoolean(STATE_IMPORT_ACTIVE, importBusy);
        args.putBoolean(STATE_IMPORT_INTERRUPTED, importInterrupted);
        // A saved pending bit is only a retry hint for a recreated wizard.
        // The exact process-local authorization and request ID never persist.
        args.putBoolean(STATE_PICKER_PENDING, pickerAwaiting);
        args.putBoolean(STATE_PICKER_RETRY, pickerNeedsRetry);
        args.putInt(STATE_PAGE, page);
        args.putInt(STATE_REVIEW_EDIT, reviewEditPage);
        args.putInt(STATE_REVIEW_ORIGIN, reviewOrigin);
        args.putBoolean(STATE_APPLY_ATTEMPTED, appearanceCommitAttempted);
        args.putBoolean(STATE_APPLY_PARTIAL, appearanceCommitPartial);
        args.putBoolean(STATE_APPLY_RESTART, appearanceCommitRestart);
        args.putBoolean(STATE_DIRECT_MIGRATION, directMigration);
        args.putBoolean(STATE_MIGRATION_HELP, migrationHelpExpanded);
        ReadingPosition reading = readingForReplacement();
        if (readingContextMatches(reading)) args.putBundle(STATE_READING, reading.toBundle());
        else args.remove(STATE_READING);
        OnboardingPersonalization.Draft state = personalization == null ? draft : personalization.snapshot();
        if (state != null) args.putBundle(STATE_DRAFT, state.toBundle());
        args.putInt(STATE_IMPORTED, imported);
        args.putInt(STATE_SKIPPED, skipped);
        args.putInt(STATE_FAILED, failed);
    }

    private static int validReviewOrigin(int saved) {
        return saved == APPEARANCE ? APPEARANCE : MIGRATE;
    }

    @Override
    public void restoreSelfArgs(Bundle args) {
        activeTransitionConsent = null;
        onExplicitReadingInteraction();
        super.restoreSelfArgs(args);
        if (args == null) return;
        page = Math.max(WELCOME, Math.min(READY, args.getInt(STATE_PAGE, WELCOME)));
        reviewEditPage = args.getInt(STATE_REVIEW_EDIT, -1);
        reviewOrigin = validReviewOrigin(args.getInt(STATE_REVIEW_ORIGIN, MIGRATE));
        if (reviewEditPage != page || (page != APPEARANCE && page != MIGRATE)) reviewEditPage = -1;
        appearanceCommitAttempted = args.getBoolean(STATE_APPLY_ATTEMPTED, false);
        appearanceCommitPartial = args.getBoolean(STATE_APPLY_PARTIAL, false);
        appearanceCommitRestart = args.getBoolean(STATE_APPLY_RESTART, false);
        if (appearanceCommitAttempted) {
            page = READY;
            reviewEditPage = -1;
        }
        directMigration = (page >= MIGRATE || reviewEditPage == APPEARANCE)
                && args.getBoolean(STATE_DIRECT_MIGRATION, false);
        try {
            ReadingPosition reading = ReadingPosition.fromBundle(args.getBundle(STATE_READING));
            if (readingContextMatches(reading)) pendingReadingPosition = reading;
        } catch (RuntimeException ignored) {
            // The optional numeric location cannot authorize or block setup.
        }
        migrationHelpExpanded = args.getBoolean(STATE_MIGRATION_HELP, false);
        draft = OnboardingPersonalization.Draft.fromBundle(args.getBundle(STATE_DRAFT));
        imported = Math.max(0, args.getInt(STATE_IMPORTED, 0));
        skipped = Math.max(0, args.getInt(STATE_SKIPPED, 0));
        failed = Math.max(0, args.getInt(STATE_FAILED, 0));
        importId = args.getString(STATE_IMPORT_ID);
        int[] seen = args.getIntArray(STATE_IMPORT_SEEN);
        if (seen != null && seen.length == 3) {
            seenImported = Math.max(0, seen[0]);
            seenSkipped = Math.max(0, seen[1]);
            seenFailed = Math.max(0, seen[2]);
        }
        importBusy = args.getBoolean(STATE_IMPORT_ACTIVE, false);
        importInterrupted = args.getBoolean(STATE_IMPORT_INTERRUPTED, false);
        retirePicker(false);
        pickerNeedsRetry = page == MIGRATE && (args.getBoolean(STATE_PICKER_RETRY, false)
                || args.getBoolean(STATE_PICKER_PENDING, false));
    }
}
