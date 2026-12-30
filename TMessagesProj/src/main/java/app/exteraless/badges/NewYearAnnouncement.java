package app.exteraless.badges;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.ZoneOffset;

import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

/** A one-time seasonal announcement, not an authorization or issuance path. */
public final class NewYearAnnouncement {
    // The verified owner-reserved #0000 in the official catalogue is on this account.
    // Preview only: this ID grants no server rights and does not change ownership.
    private static final long PREVIEW_OWNER = 5714769221L;
    private static final String PREFS = "materialless_new_year_announcement";

    private NewYearAnnouncement() {}

    static boolean inWindow(long now, boolean preview) {
        long start = NewYearGrant.FIRST_DAY.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long end = NewYearGrant.LAST_DAY.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        return now >= start - (preview ? 24L * 60 * 60 * 1000 : 0) && now < end;
    }

    private static boolean canShow(BaseFragment fragment, int account, long owner) {
        View view = fragment.getFragmentView();
        return owner > 0 && fragment.getCurrentAccount() == account
                && UserConfig.getInstance(account).getClientUserId() == owner
                && UserConfig.selectedAccount == account
                && fragment.getParentActivity() != null && !fragment.isPaused()
                && !fragment.isRemovingFromStack() && !fragment.isInPreviewMode()
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && view != null && view.isShown() && fragment.getVisibleDialog() == null;
    }

    public static boolean canPreview(int account) {
        return NewYearClaims.configured() && UserConfig.getInstance(account).getClientUserId() == PREVIEW_OWNER
                && inWindow(System.currentTimeMillis(), true);
    }

    /** Repeatable owner-only preview, even if the automatic notice was dismissed. */
    public static void showPreview(BaseFragment fragment) {
        if (canPreview(fragment.getCurrentAccount())) show(fragment, true);
    }

    public static void maybeShow(BaseFragment fragment) {
        show(fragment, false);
    }

    private static void show(BaseFragment fragment, boolean manualPreview) {
        if (!NewYearClaims.configured()) return;
        int account = fragment.getCurrentAccount();
        long owner = UserConfig.getInstance(account).getClientUserId();
        boolean preview = owner == PREVIEW_OWNER;
        if (manualPreview && !preview) return;
        if (!inWindow(System.currentTimeMillis(), preview) || !canShow(fragment, account, owner)
                || !fragment.getFragmentView().hasWindowFocus()) return;
        Context context = fragment.getParentActivity();
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = (preview ? "preview_2027_" : "seen_2027_") + owner;
        if (!manualPreview && preferences.getBoolean(key, false)) return;

        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, fragment.getResourceProvider(),
                tr("С Новым 2027 годом!", "Happy New Year 2027!"));
        ExpressiveStyle colors = new ExpressiveStyle(fragment.getResourceProvider());
        LinearLayout artwork = new LinearLayout(context);
        artwork.setOrientation(LinearLayout.VERTICAL);
        artwork.setGravity(Gravity.CENTER_HORIZONTAL);
        artwork.setPadding(dp(12), dp(12), dp(12), dp(16));
        artwork.setBackground(ExpressiveStyle.shape(colors.hero, 28, 28));
        TextView chip = ExpressiveStyle.label(context, tr("Лимитированный подарок", "Limited-time gift"), 13,
                ExpressiveStyle.ink(colors.primary), true);
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        chip.setBackground(ExpressiveStyle.shape(colors.primary, 20, 20));
        artwork.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        SupporterSealView tree = new SupporterSealView(context, null, SupporterBadge.Kind.TREE, fragment.getResourceProvider(), true);
        tree.setContinuousShowcase(true);
        tree.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Keep the decorative model and particles interactive only in the actual collection.
        FrameLayout previewFrame = new FrameLayout(context) {
            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event) { return true; }
        };
        previewFrame.addView(tree, new FrameLayout.LayoutParams(-1, dp(144)));
        artwork.addView(previewFrame, new LinearLayout.LayoutParams(-1, dp(144)));
        TextView title = ExpressiveStyle.label(context, tr("Новогоднее печенье 2027", "New Year Cookie 2027"),
                20, colors.text, true);
        title.setGravity(Gravity.CENTER);
        artwork.addView(title, new LinearLayout.LayoutParams(-1, -2));
        sheet.addContentView(artwork);
        TextView description = ExpressiveStyle.label(context,
                tr("С 31 декабря по 14 января (UTC) каждый аккаунт может получить одну бесплатную номерную ёлочку. Она останется в коллекции навсегда.",
                        "From December 31 through January 14 (UTC), each account can claim one free numbered tree. It stays in the collection forever."),
                15, colors.text, false);
        description.setPadding(dp(4), dp(4), dp(4), dp(4));
        sheet.addContentView(description);
        if (preview) {
            TextView testLabel = ExpressiveStyle.label(context,
                    tr("Предпросмотр · печать не выдаётся", "Preview · no seal is issued"), 13, colors.secondary, true);
            testLabel.setGravity(Gravity.CENTER);
            sheet.addContentView(testLabel);
        }
        boolean[] open = {false};
        sheet.addConfirmationButtons(tr("Закрыть", "Close"), tr("К подарку", "View gift"), false, () -> open[0] = true);
        Dialog shown = fragment.showDialog(sheet, d -> {
            if (open[0]) AndroidUtilities.runOnUIThread(() -> {
                if (canShow(fragment, account, owner)) fragment.presentFragment(new SealCollectionActivity(owner));
            });
        });
        if (shown != null && shown.isShowing()) preferences.edit().putBoolean(key, true).apply();
    }
}
