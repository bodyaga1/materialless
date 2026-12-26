package app.exteraless.onboarding;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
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
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.IntroActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.LoginActivity;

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
    private static final String STATE_PICKER_CODE = "materialless_onboarding_picker_code";
    private static final String STATE_DIRECT_MIGRATION = "materialless_onboarding_direct_migration";
    private static final String STATE_MIGRATION_HELP = "materialless_onboarding_migration_help";
    private static final String STATE_REVIEW_EDIT = "materialless_onboarding_review_edit";
    private static final String STATE_REVIEW_ORIGIN = "materialless_onboarding_review_origin";
    private static final String STATE_APPLY_ATTEMPTED = "materialless_onboarding_apply_attempted";
    private static final String STATE_APPLY_PARTIAL = "materialless_onboarding_apply_partial";
    private static final String STATE_APPLY_RESTART = "materialless_onboarding_apply_restart";

    private final boolean fromSettings;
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
    private int pickerRequestCode = -1;
    private String importId;
    private int seenImported, seenSkipped, seenFailed;
    private boolean importStopping, importInterrupted, importCanceled;
    private final Runnable importPoll = new Runnable() {
        @Override public void run() {
            if (isFinished || isPaused) return;
            syncImport();
            updateChrome();
            if (importBusy) AndroidUtilities.runOnUIThread(this, 400);
        }
    };

    private ExpressiveStyle colors;
    private LinearLayout screen, body, scrollContent, footer, welcomeArt, appearancePreviewSlot;
    private ScrollView scroll;
    private TextView jumpToActions;
    private boolean previewPinned, adaptiveQueued;
    private int renderedPage = -1;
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
        }
        return super.onFragmentCreate();
    }

    @Override
    public void onResume() {
        super.onResume();
        pickerOpen = false;
        refreshImport();
        queueAdaptiveLayout();
    }

    @Override
    public void onPause() {
        AndroidUtilities.cancelRunOnUIThread(importPoll);
        cancelAdaptiveLayout();
        cancelPageMotion();
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        AndroidUtilities.cancelRunOnUIThread(importPoll);
        cancelAdaptiveLayout();
        cancelPageMotion();
        if (personalization != null) personalization.setOnDraftChanged(null);
        super.onFragmentDestroy();
    }

    private void refreshImport() {
        AndroidUtilities.cancelRunOnUIThread(importPoll);
        syncImport();
        updateChrome();
        if (importBusy && !isPaused && !isFinished) AndroidUtilities.runOnUIThread(importPoll, 400);
    }

    private void syncImport() {
        Activity activity = getParentActivity();
        if (activity == null) return;
        OnboardingImportSession.Snapshot value = OnboardingPluginImport.latest(activity);
        // Reopening setup is a new wizard, not a replay of a historic successful import.
        // Active/interrupted work and a restored matching ID are still recoverable.
        if (value != null && fromSettings && importId == null && !value.busy()
                && value.state != OnboardingImportSession.State.INTERRUPTED) return;
        if (value == null || ((importBusy || importInterrupted) && importId != null && !importId.equals(value.id) && !value.busy())) {
            if (importBusy) importInterrupted = true;
            importBusy = importStopping = false;
            importPhase = null;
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
        importPhase = value.state;
        importBusy = value.busy();
        importStopping = value.state == OnboardingImportSession.State.STOPPING
                || value.state == OnboardingImportSession.State.FINALIZING;
        importInterrupted = value.state == OnboardingImportSession.State.INTERRUPTED;
        importCanceled = value.state == OnboardingImportSession.State.CANCELED;
    }

    private void stopImport() {
        Activity activity = getParentActivity();
        if (activity != null && importId != null) OnboardingPluginImport.stopRemaining(activity, importId);
        refreshImport();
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
        cancelAdaptiveLayout();
        cancelPageMotion();
        renderedPage = -1;
        if (personalization != null) {
            draft = personalization.snapshot();
            personalization.setOnDraftChanged(null);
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
        };
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setLayoutDirection(root.getLayoutDirection());
        root.addView(screen, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER));

        LinearLayout header = vertical(context);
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
        back.setOnClickListener(v -> previousPage());
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        backParams.setMarginEnd(dp(10));
        topRow.addView(back, backParams);

        TextView wordmark = ExpressiveStyle.label(context, "materialless", 22, colors.text, true);
        topRow.addView(wordmark, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));

        stepLabel = ExpressiveStyle.label(context, "", 12, colors.secondary, true);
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
            View action = primary.isEnabled() ? primary : skip;
            action.requestFocus();
            action.requestRectangleOnScreen(new android.graphics.Rect(0, 0, action.getWidth(), action.getHeight()), true);
        });
        header.addView(jumpToActions, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
        scroll = new ScrollView(context);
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
        primary.setMinHeight(dp(56));
        primary.setOnClickListener(v -> {
            if (page == WELCOME && !fromSettings) requestExit(false);
            else nextPage();
        });
        footer.addView(primary, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        skip = button(context, "", false);
        skip.setMinHeight(dp(48));
        skip.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
        skip.setOnClickListener(v -> {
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
        bringPlugins.setOnClickListener(v -> openMigrationFromWelcome());
        entryUtilities.addView(bringPlugins, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        cloudSettings = utilityButton(context, getString(fromSettings ? R.string.OBFlowCloudTools : R.string.OBFlowCloudAfterLogin));
        cloudSettings.setContentDescription(getString(fromSettings ? R.string.OBCloudTools : R.string.OBCloudRestoreAfterLogin));
        cloudSettings.setOnClickListener(v -> requestCloudSettings());
        LinearLayout.LayoutParams cloudButtonParams = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        cloudButtonParams.setMarginStart(dp(8));
        entryUtilities.addView(cloudSettings, cloudButtonParams);
        classicIntro = utilityButton(context, getString(R.string.OBLanguageIntro));
        classicIntro.setContentDescription(getString(R.string.OBUseTelegramSClassicWelcome));
        classicIntro.setOnClickListener(v -> requestExit(true));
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
    }

    private void adaptToWindow() {
        if (screen == null || footer == null || screen.getWidth() <= 0 || screen.getHeight() <= 0 || isFinished) return;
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
        jumpToActions.setVisibility(!pinFooter && page != WELCOME ? View.VISIBLE : View.GONE);
        ViewGroup target = pinFooter ? screen : scrollContent;
        boolean artFirst = page == WELCOME && shouldPutWelcomeArtBeforeActions(availableHeight, fontScale);
        boolean reorderInlineFooter = !pinFooter && footer.getParent() == scrollContent
                && artFirst != (scrollContent.indexOfChild(welcomeArt) < scrollContent.indexOfChild(footer));
        if (footer.getParent() != target || reorderInlineFooter) {
            View focused = footer.findFocus();
            ((ViewGroup) footer.getParent()).removeView(footer);
            if (pinFooter) screen.addView(footer, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            else scrollContent.addView(footer, scrollContent.indexOfChild(welcomeArt) + (artFirst ? 1 : 0),
                    new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            if (focused != null) focused.requestFocus();
        }
        // Preview pinning is stricter than footer pinning. Never trade away
        // access to choices for a decorative sample; use the actual inset viewport.
        boolean pinPreview = pinFooter && page == APPEARANCE && personalization != null
                && canPinPreview(availableWidth, availableHeight, footerHeight)
                && availableHeight - footerHeight - personalization.measurePinnedPreview(
                        Math.max(0, availableWidth - dp(40))) - dp(8) >= dp(360);
        if (page == APPEARANCE && personalization != null && pinPreview != previewPinned) {
            previewPinned = pinPreview;
            View previewPanel = personalization.placePreview(pinPreview);
            if (pinPreview) {
                appearancePreviewSlot.addView(previewPanel, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
                appearancePreviewSlot.setVisibility(View.VISIBLE);
            } else appearancePreviewSlot.setVisibility(View.GONE);
        }
        if (page == APPEARANCE && personalization != null && !pinPreview) {
            personalization.setInlinePreviewViewport(availableHeight, fontScale);
        }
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
        view.setBackground(ExpressiveStyle.button(colors.canvas, 20, colors.outline));
        return view;
    }

    private TextView heading(Context context, String title) {
        TextView view = ExpressiveStyle.label(context, title, 32, colors.text, true);
        view.setLineSpacing(dp(2), 1f);
        if (android.os.Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        body.addView(view, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
        return view;
    }

    private void paragraph(Context context, String value, int top) {
        TextView view = ExpressiveStyle.label(context, value, 16, colors.secondary, false);
        view.setLineSpacing(dp(3), 1f);
        body.addView(view, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, top));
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
            migrationHelpExpanded = !migrationHelpExpanded;
            update.run();
        });
        update.run();
    }

    private void informationCard(Context context, String title, String detail, int top) {
        LinearLayout card = vertical(context);
        card.setPaddingRelative(dp(18), dp(15), dp(18), dp(15));
        card.setBackground(ExpressiveStyle.shape(colors.surface, 24, 24));
        card.addView(ExpressiveStyle.label(context, title, 16, colors.text, true),
                ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        TextView description = ExpressiveStyle.label(context, detail, 14, colors.secondary, false);
        description.setLineSpacing(dp(2), 1f);
        card.addView(description, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 5));
        body.addView(card, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, top));
    }

    private void ensurePersonalization(Context context) {
        if (personalization == null) {
            personalization = new OnboardingPersonalization(context, getResourceProvider(), draft);
            personalization.setOnDraftChanged(this::updateChrome);
        }
    }

    private void renderPage(boolean animate) {
        Context context = body.getContext();
        cancelPageMotion();
        boolean pageChanged = renderedPage != page;
        renderedPage = page;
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
                    appearanceImport.setOnClickListener(v -> openMigrationFromAppearance());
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
                    syncImport();
                    if (importBusy) stopImport();
                    else pickPlugins();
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
                    editAppearance.setOnClickListener(v -> editReview(APPEARANCE));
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
                    editPlugins.setOnClickListener(v -> editReview(MIGRATE));
                    body.addView(editPlugins, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 12));
                }
                break;
            default:
                pageTitle = heading(context, getString(fromSettings ? R.string.OBSettingsEntryTitle : R.string.OBWelcomeTitle));
                pageTitle.setTextSize(37);
                pageTitle.setLetterSpacing(-.024f);
                pageTitle.setLineSpacing(dp(2), 1f);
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
                        : getString(R.string.OBFlowWelcomeIntro), 10);
                OnboardingHeroView entryArt = new OnboardingHeroView(context, getResourceProvider());
                entryArt.setScene(OnboardingHeroView.WELCOME);
                welcomeArt.addView(entryArt, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
                TextView artCaption = ExpressiveStyle.label(context,
                        getString(R.string.OBFlowArtCaption),
                        12, colors.secondary, false);
                artCaption.setGravity(Gravity.CENTER);
                welcomeArt.addView(artCaption, ExpressiveStyle.row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
                break;
        }

        updateChrome();
        scroll.scrollTo(0, 0);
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
        return !importBusy && (importInterrupted || latestFailed() > 0
                || (importPhase == null ? imported + skipped : seenImported + seenSkipped) == 0);
    }

    private static void setTextIfChanged(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    private void updateChrome() {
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

        exitHint.setVisibility(imported > 0 || importBusy || importInterrupted ? View.VISIBLE : View.GONE);
        setTextIfChanged(exitHint, importBusy
                ? getString(R.string.OBYouCanLeaveWithoutWaiting)
                : importInterrupted
                    ? getString(R.string.OBImportWasInterruptedCheckPlugins)
                    : getString(R.string.OBAddedDisabledHint));

        if (picker != null) {
            setProminent(picker, preferPicker());
            boolean canPick = available || (importBusy && !importStopping && !completing);
            picker.setEnabled(canPick);
            picker.setAlpha(canPick ? 1f : .45f);
            setTextIfChanged(picker, importBusy
                    ? importStopping
                        ? importPhase == OnboardingImportSession.State.FINALIZING ? getString(R.string.OBFinishing) : getString(R.string.OBStopping)
                        : getString(R.string.OBStopRemainingImport)
                    : latestFailed() > 0 || importInterrupted ? getString(R.string.OBChooseFilesAgain)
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
            if (importPhase == OnboardingImportSession.State.STOPPING) {
                status = getString(R.string.OBStoppingRemainingFilesAnAdmitted);
            } else if (importPhase == OnboardingImportSession.State.FINALIZING) {
                status = getString(R.string.OBFinishingAndReleasingTemporaryFiles);
            } else if (importPhase == OnboardingImportSession.State.INSTALLING) {
                status = getString(R.string.OBCheckingMetadataAndAddingDisabled);
            } else {
                status = getString(R.string.OBReadingAndCheckingSelectedFiles);
            }
        } else if (importInterrupted) {
            status = getString(R.string.OBImportWasInterruptedTheResult);
        } else if (importCanceled) {
            status = getString(R.string.OBRemainingTransferStoppedAddedPlugins);
        } else if (pickerOpen) {
            status = getString(R.string.OBWaitingForFileSelection);
        } else if (latestFailed() > 0) {
            status = getString(R.string.OBSomeItemsCouldNotBe);
        } else if ((importPhase == null ? skipped : seenSkipped) > 0) {
            status = getString(R.string.OBConflictsWereSkippedExistingEntries);
        } else if ((importPhase == null ? imported : seenImported) > 0) {
            status = getString(R.string.OBImportAdded);
        } else {
            status = getString(R.string.OBImportIsOptionalYouCan);
        }
        if (imported + skipped + failed > 0 || importInterrupted || importCanceled) {
            status += "\n" + knownImportCounts();
        }
        return status;
    }

    private String knownImportCounts() {
        return formatString(R.string.OBKnownImportReceipt, imported, skipped, failed);
    }

    private void pickPlugins() {
        syncImport();
        if (page != MIGRATE || importBusy || pickerOpen || completing || getParentActivity() == null || getParentLayout() == null) return;
        try {
            pickerOpen = true;
            pickerAwaiting = true;
            pickerRequestCode = OnboardingPluginImport.nextPickerRequest(getParentActivity(), pickerRequestCode);
            updateChrome();
            startActivityForResult(OnboardingPluginImport.createPickerIntent(), pickerRequestCode);
        } catch (RuntimeException e) {
            FileLog.e(e);
            pickerOpen = false;
            pickerAwaiting = false;
            updateChrome();
            Activity activity = getParentActivity();
            if (activity != null) Toast.makeText(activity, getString(R.string.OBCouldNotOpenTheFile), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (!OnboardingPluginImport.isPickerRequest(requestCode)) {
            super.onActivityResultFragment(requestCode, resultCode, data);
            return;
        }
        if (!pickerAwaiting || requestCode != pickerRequestCode) return;
        boolean expected = true;
        pickerOpen = pickerAwaiting = false;
        Activity activity = getParentActivity();
        syncImport();
        if (!expected || page != MIGRATE || isFinished || resultCode != Activity.RESULT_OK || data == null || activity == null || importBusy || completing) {
            updateChrome();
            return;
        }
        try {
            OnboardingImportSession.Snapshot started = OnboardingPluginImport.importResult(activity, data);
            if (started != null && !started.id.equals(importId)) {
                importId = started.id;
                seenImported = seenSkipped = seenFailed = 0;
                importInterrupted = false;
            }
            refreshImport();
        } catch (RuntimeException e) {
            FileLog.e(e);
            failed++;
            refreshImport();
        }
    }

    private void openMigrationFromWelcome() {
        syncImport();
        if (page != WELCOME || pickerOpen || completing || isFinished) return;
        pickerAwaiting = false;
        directMigration = true;
        page = MIGRATE;
        renderPage(true);
    }

    private void openMigrationFromAppearance() {
        syncImport();
        if (page != APPEARANCE || reviewEditPage != -1 || pickerOpen || completing || isFinished) return;
        pickerAwaiting = false;
        directMigration = false;
        page = MIGRATE;
        renderPage(true);
    }

    private void editReview(int target) {
        if (page != READY || completing || appearanceCommitAttempted || pickerOpen || isFinished) return;
        if (target != APPEARANCE && target != MIGRATE) return;
        reviewEditPage = target;
        pickerAwaiting = false;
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
        pickerAwaiting = false;
        boolean returning = reviewEditPage == MIGRATE;
        reviewEditPage = -1;
        if (!returning && !shouldReview()) {
            complete(false);
            return;
        }
        if (!returning) reviewOrigin = MIGRATE;
        page = READY;
        renderPage(true);
    }

    private void advanceFromAppearance() {
        pickerAwaiting = false;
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
        if (page == MIGRATE) pickerAwaiting = false;
        if ((page == MIGRATE || page == READY) && importBusy && !importStopping) {
            Activity activity = getParentActivity();
            if (activity == null) return;
            final boolean finish = page == READY;
            showDialog(new AlertDialog.Builder(activity, getResourceProvider())
                    .setTitle(getString(R.string.OBStopRemainingImport2))
                    .setMessage(getString(R.string.OBTheCurrentFileMayFinish))
                    .setNegativeButton(getString(R.string.OBStay), null)
                    .setPositiveButton(getString(R.string.OBContinue), (d, which) -> {
                        if (isFinished || completing || page != (finish ? READY : MIGRATE)) return;
                        stopImport();
                        if (finish) complete(false);
                        else advanceFromMigration();
                    }).create());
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
        pickerAwaiting = false;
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
            complete(true, classic);
            return;
        }
        String message = hasDraftChanges()
                ? getString(R.string.OBYourAppearanceChangesWonT) : "";
        if (importBusy) {
            if (!message.isEmpty()) message += "\n\n";
            message += getString(R.string.OBWeLlStopRemainingImports);
        }
        if (imported > 0 || importBusy) {
            if (!message.isEmpty()) message += "\n\n";
            message += getString(R.string.OBAlreadyImportedPluginsWillStay);
        }
        showDialog(new AlertDialog.Builder(activity, getResourceProvider())
                .setTitle(getString(R.string.OBLeaveWithoutSaving))
                .setMessage(message)
                .setNegativeButton(getString(R.string.OBStay), null)
                .setPositiveButton(fromSettings ? getString(R.string.OBLeave)
                                : classic ? getString(R.string.OBOpenIntro) : getString(R.string.OBSignIn),
                        (d, which) -> {
                            if (isFinished || completing) return;
                            stopImport();
                            complete(true, classic);
                        })
                .create());
    }

    private void requestCloudSettings() {
        Activity activity = getParentActivity();
        if (activity == null || page != WELCOME || completing || pickerOpen || isFinished) return;
        if (!fromSettings && (!(activity instanceof LaunchActivity)
                || !((LaunchActivity) activity).allowsOnboardingCloudLogin())) {
            Toast.makeText(activity, getString(R.string.OBCloudOpenLater), Toast.LENGTH_LONG).show();
            return;
        }
        syncImport();
        String message = getString(fromSettings ? R.string.OBCloudToolsDescription : R.string.OBCloudRestoreDescription);
        if (hasDraftChanges()) message += "\n\n" + getString(fromSettings
                ? R.string.OBCloudDraftRestart : R.string.OBYourAppearanceChangesWonT);
        if (importBusy) message += "\n\n" + getString(R.string.OBWeLlStopRemainingImports);
        if (imported > 0 || importBusy) message += "\n\n" + getString(R.string.OBAlreadyImportedPluginsWillStay);
        showDialog(new AlertDialog.Builder(activity, getResourceProvider())
                .setTitle(getString(R.string.OBCloudTools))
                .setMessage(message)
                .setNegativeButton(getString(R.string.OBStay), null)
                .setPositiveButton(getString(fromSettings ? R.string.OBCloudOpen : R.string.OBCloudSignIn),
                        (d, which) -> {
                            if (isFinished || completing || page != WELCOME || pickerOpen) return;
                            if (!fromSettings && (!(activity instanceof LaunchActivity)
                                    || !((LaunchActivity) activity).allowsOnboardingCloudLogin())) return;
                            stopImport();
                            if (!fromSettings) {
                                complete(true, false, true);
                                return;
                            }
                            if (!(activity instanceof LaunchActivity)) return;
                            AndroidUtilities.runOnUIThread(() -> {
                                if (isFinished || page != WELCOME) return;
                                if (!((LaunchActivity) activity).openCloudSettingsFromSetup(this)) {
                                    Toast.makeText(activity, getString(R.string.OBCloudOpenLater), Toast.LENGTH_LONG).show();
                                }
                            });
                        }).create());
    }

    private void complete(boolean skipSetup) {
        complete(skipSetup, false);
    }

    private void complete(boolean skipSetup, boolean useClassicIntro) {
        complete(skipSetup, useClassicIntro, false);
    }

    private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin) {
        syncImport();
        if (completing || isFinished || (!skipSetup && (pickerOpen || (importBusy && !importStopping)))) return;
        pickerOpen = pickerAwaiting = false;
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
            appearanceCommitRestart = current.snapshot().needsNavigationRestart();
            try {
                appearanceCommitRestart = current.apply();
                appearanceCommitPartial = current.didFontApplyFail();
                if (appearanceCommitPartial) {
                    Toast.makeText(activity, getString(R.string.OBCouldNotApplyTheSelected), Toast.LENGTH_LONG).show();
                }
            } catch (RuntimeException e) {
                FileLog.e(e);
                Toast.makeText(activity, getString(R.string.OBSomeSettingsCouldNotBe), Toast.LENGTH_LONG).show();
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
            boolean[] handled = {false};
            AlertDialog dialog = new AlertDialog.Builder(activity, getResourceProvider())
                     .setTitle(appearanceCommitPartial ? getString(R.string.OBSomeSettingsCouldNotBe2)
                            : getString(R.string.OBSettingsApplied))
                    .setMessage(getString(R.string.OBSomeInterfaceChangesTakeEffect))
                    .setNegativeButton(getString(R.string.OBLater), (d, which) -> {
                        if (handled[0]) return;
                        handled[0] = true;
                        appearanceCommitRestart = false;
                        closeSettings(changed);
                    })
                    .setPositiveButton(getString(R.string.OBRestart), (d, which) -> {
                        if (handled[0]) return;
                        handled[0] = true;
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
        args.putBoolean(STATE_PICKER_PENDING, pickerAwaiting);
        args.putInt(STATE_PICKER_CODE, pickerRequestCode);
        args.putInt(STATE_PAGE, page);
        args.putInt(STATE_REVIEW_EDIT, reviewEditPage);
        args.putInt(STATE_REVIEW_ORIGIN, reviewOrigin);
        args.putBoolean(STATE_APPLY_ATTEMPTED, appearanceCommitAttempted);
        args.putBoolean(STATE_APPLY_PARTIAL, appearanceCommitPartial);
        args.putBoolean(STATE_APPLY_RESTART, appearanceCommitRestart);
        args.putBoolean(STATE_DIRECT_MIGRATION, directMigration);
        args.putBoolean(STATE_MIGRATION_HELP, migrationHelpExpanded);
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
        pickerRequestCode = args.getInt(STATE_PICKER_CODE, -1);
        pickerAwaiting = args.getBoolean(STATE_PICKER_PENDING, false) && OnboardingPluginImport.isPickerRequest(pickerRequestCode);
    }
}
