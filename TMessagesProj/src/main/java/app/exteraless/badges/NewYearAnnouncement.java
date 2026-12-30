package app.exteraless.badges;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.time.ZoneOffset;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.FireworksOverlay;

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
        String key = (preview ? "preview_fullscreen_2027_" : "seen_2027_") + owner;
        if (!manualPreview && preferences.getBoolean(key, false)) return;

        IntroDialog intro = new IntroDialog(fragment, preview);
        Dialog shown = fragment.showDialog(intro, d -> {
            if (intro.openGift) AndroidUtilities.runOnUIThread(() -> {
                if (canShow(fragment, account, owner)) fragment.presentFragment(new SealCollectionActivity(owner));
            });
        });
        if (shown != null && shown.isShowing()) preferences.edit().putBoolean(key, true).apply();
    }

    /** The normal and owner-preview routes share the same full-screen presentation. */
    private static final class IntroDialog extends Dialog {
        private final BaseFragment fragment;
        private final ExpressiveStyle colors;
        private final boolean preview;
        private final boolean motion = MaterialMotion.enabled();
        private FrameLayout root, hero;
        private SupporterSealView tree;
        private TextView star, gift, close;
        private FireworksOverlay confetti;
        private ViewTreeObserver.OnPreDrawListener entrance;
        private boolean closing, stopped, openGift;

        IntroDialog(BaseFragment fragment, boolean preview) {
            super(fragment.getParentActivity(), android.R.style.Theme_Black_NoTitleBar);
            this.fragment = fragment;
            this.preview = preview;
            colors = new ExpressiveStyle(fragment.getResourceProvider());
        }

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            Window window = getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setFormat(PixelFormat.TRANSLUCENT);
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                window.setWindowAnimations(0);
                window.setStatusBarColor(Color.TRANSPARENT);
                window.setNavigationBarColor(Color.TRANSPARENT);
                WindowCompat.setDecorFitsSystemWindows(window, false);
                WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(window, window.getDecorView());
                bars.setAppearanceLightStatusBars(!colors.dark);
                bars.setAppearanceLightNavigationBars(!colors.dark);
            }
            setCancelable(true);
            setCanceledOnTouchOutside(false);

            Context context = getContext();
            root = new FrameLayout(context);
            root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{colors.canvas, ExpressiveStyle.mix(colors.canvas, colors.hero, .58f), colors.canvas}));
            root.addView(new SnowView(context, colors), new FrameLayout.LayoutParams(-1, -1));

            LinearLayout page = new LinearLayout(context);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setGravity(Gravity.CENTER_HORIZONTAL);
            root.addView(page, new FrameLayout.LayoutParams(-1, -1));
            ViewCompat.setOnApplyWindowInsetsListener(page, (v, insets) -> {
                Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });

            ScrollView scroll = new ScrollView(context);
            scroll.setFillViewport(true);
            scroll.setVerticalScrollBarEnabled(false);
            page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
            LinearLayout content = column(context);
            content.setPadding(dp(24), dp(24), dp(24), dp(12));
            scroll.addView(content, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL));

            TextView chip = label(context, tr("Лимитированный подарок", "Limited-time gift"), 13,
                    ExpressiveStyle.ink(colors.primary), true);
            chip.setPadding(dp(16), dp(8), dp(16), dp(8));
            chip.setBackground(ExpressiveStyle.shape(colors.primary, 20, 20));
            content.addView(chip, new LinearLayout.LayoutParams(-2, -2));
            TextView heading = label(context, tr("С Новым\n2027 годом!", "Happy New\nYear 2027!"), 34, colors.text, true);
            content.addView(heading, ExpressiveStyle.row(-1, -2, 0, 14));

            hero = new FrameLayout(context);
            GradientDrawable halo = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{colors.hero, colors.surface});
            halo.setCornerRadius(dp(56));
            hero.setBackground(halo);
            int heroDp = Math.max(164, Math.min(264, Math.round(context.getResources().getConfiguration().screenHeightDp * .34f)));
            content.addView(hero, ExpressiveStyle.row(-1, dp(heroDp), 0, 18));
            tree = new SupporterSealView(context, null, SupporterBadge.Kind.TREE, fragment.getResourceProvider(), true);
            tree.setContinuousShowcase(true);
            tree.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            // The welcome art is decorative; dragging remains available in the actual collection.
            FrameLayout previewFrame = new FrameLayout(context) {
                @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event) { return true; }
            };
            previewFrame.addView(tree, new FrameLayout.LayoutParams(-1, -1));
            hero.addView(previewFrame, new FrameLayout.LayoutParams(-1, -1));
            star = label(context, "✦", 52, colors.primary, true);
            star.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            hero.addView(star, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            star.setVisibility(motion ? View.VISIBLE : View.GONE);
            if (motion) {
                tree.setAlpha(0f);
                tree.setScaleX(.12f);
                tree.setScaleY(.12f);
                root.setAlpha(0f);
            }

            content.addView(label(context, tr("Новогоднее печенье 2027", "New Year Cookie 2027"), 22, colors.text, true),
                    ExpressiveStyle.row(-1, -2, 0, 18));
            content.addView(label(context,
                    tr("С 31 декабря по 14 января (UTC) забери бесплатную номерную ёлочку. Она останется в коллекции навсегда.",
                            "From December 31 through January 14 (UTC), claim a free numbered tree. It stays in your collection forever."),
                    16, colors.secondary, false), ExpressiveStyle.row(-1, -2, 0, 8));
            if (preview) {
                content.addView(label(context, tr("Предпросмотр · печать не выдаётся", "Preview · no seal is issued"),
                        13, colors.secondary, true), ExpressiveStyle.row(-1, -2, 0, 10));
            }

            // Keep the gift action and dismissal reachable even with large text or a short viewport.
            LinearLayout footer = column(context);
            footer.setPadding(dp(24), dp(8), dp(24), dp(20));
            page.addView(footer, new LinearLayout.LayoutParams(-1, -2));
            gift = button(context, tr("Забрать подарок", "Claim gift"), colors.primary, 56);
            gift.setOnClickListener(v -> finish(true));
            footer.addView(gift, ExpressiveStyle.row(-1, -2, 0, 0));
            close = button(context, tr("Закрыть", "Close"), colors.surface, 48);
            close.setOnClickListener(v -> finish(false));
            footer.addView(close, ExpressiveStyle.row(-1, -2, 0, 8));

            // Existing Telegram burst sends confetti from both sides, then showers it from above.
            confetti = new FireworksOverlay(context) {
                @Override protected void onStop() { setVisibility(View.INVISIBLE); }
            };
            confetti.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            confetti.setVisibility(View.INVISIBLE);
            confetti.setClickable(false);
            root.addView(confetti, new FrameLayout.LayoutParams(-1, -1));
            setContentView(root);
        }

        private LinearLayout column(Context context) {
            LinearLayout column = new LinearLayout(context) {
                @Override protected void onMeasure(int width, int height) {
                    int available = MeasureSpec.getSize(width);
                    super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(available, dp(520)), MeasureSpec.EXACTLY), height);
                }
            };
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER);
            return column;
        }

        private TextView label(Context context, String text, int size, int color, boolean bold) {
            TextView view = ExpressiveStyle.label(context, text, size, color, bold);
            view.setGravity(Gravity.CENTER);
            return view;
        }

        private TextView button(Context context, String text, int color, int minHeight) {
            Button view = new Button(context);
            view.setText(text);
            view.setAllCaps(false);
            view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17);
            view.setTypeface(AndroidUtilities.bold());
            view.setTextColor(ExpressiveStyle.ink(color));
            view.setGravity(Gravity.CENTER);
            view.setIncludeFontPadding(false);
            view.setStateListAnimator(null);
            view.setMinHeight(dp(minHeight));
            view.setPadding(dp(14), dp(12), dp(14), dp(12));
            view.setBackground(ExpressiveStyle.button(color, 32, 0));
            view.setFocusable(true);
            MaterialMotion.applyPress(view, .045f, .8f);
            return view;
        }

        @Override protected void onStart() {
            super.onStart();
            stopped = false;
            Window window = getWindow();
            if (window != null) window.setLayout(-1, -1);
            ViewCompat.requestApplyInsets(root);
            if (!motion) return;
            entrance = () -> {
                if (root.getWidth() == 0 || root.getHeight() == 0) return true;
                removeEntrance();
                if (closing || !isShowing()) return true;
                root.animate().alpha(1f).setDuration(MaterialMotion.duration(320))
                        .setInterpolator(MaterialMotion.ROUTE_EASING).start();
                star.animate().alpha(0f).scaleX(1.7f).scaleY(1.7f)
                        .setDuration(MaterialMotion.duration(320)).start();
                tree.animate().alpha(1f).scaleX(1f).scaleY(1f)
                        .setDuration(MaterialMotion.duration(620))
                        .setInterpolator(MaterialMotion.ROUTE_EASING).start();
                confetti.setVisibility(View.VISIBLE);
                confetti.start(false);
                return true;
            };
            root.getViewTreeObserver().addOnPreDrawListener(entrance);
        }

        private void removeEntrance() {
            if (entrance != null) {
                if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnPreDrawListener(entrance);
                entrance = null;
            }
        }

        private void finish(boolean giftSelected) {
            if (closing || !isShowing()) return;
            closing = true;
            removeEntrance();
            gift.setEnabled(false);
            close.setEnabled(false);
            if (!motion || !MaterialMotion.enabled()) {
                openGift = giftSelected;
                dismiss();
                return;
            }
            tree.animate().cancel();
            tree.animate().scaleX(.12f).scaleY(.12f).alpha(0f)
                    .setDuration(MaterialMotion.duration(230)).setInterpolator(MaterialMotion.ROUTE_EASING).start();
            root.animate().cancel();
            root.animate().alpha(0f).setDuration(MaterialMotion.duration(280))
                    .setInterpolator(MaterialMotion.ROUTE_EASING).withEndAction(() -> {
                        if (isShowing() && !stopped) {
                            openGift = giftSelected;
                            dismiss();
                        }
                    }).start();
        }

        @Override public void onBackPressed() {
            finish(false);
        }

        @Override protected void onStop() {
            stopped = true;
            removeEntrance();
            root.animate().cancel();
            tree.animate().cancel();
            star.animate().cancel();
            confetti.setVisibility(View.INVISIBLE);
            super.onStop();
        }
    }

    /** A small independent snowfall: does not change the user's chat particle preset. */
    private static final class SnowView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean motion = MaterialMotion.enabled();
        private final long start = SystemClock.uptimeMillis();
        private final int color;

        SnowView(Context context, ExpressiveStyle colors) {
            super(context);
            color = colors.text;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            boolean running = motion && MaterialMotion.enabled() && hasWindowFocus() && getWindowVisibility() == VISIBLE;
            float seconds = motion ? (SystemClock.uptimeMillis() - start) / 1000f : 0f;
            for (int i = 0; i < 36; i++) {
                float x = getWidth() * ((i * 73 % 101) / 101f) + dp(5) * (float) Math.sin(seconds + i);
                float y = ((i * 47 % 103) / 103f * getHeight() + dp(14 + i % 15) * seconds)
                        % Math.max(1, getHeight() + dp(12)) - dp(6);
                float r = dp(1 + i % 3);
                paint.setColor(color);
                paint.setAlpha(28 + i % 4 * 13);
                canvas.drawCircle(x, y, r, paint);
                if (i % 5 == 0) {
                    paint.setStrokeWidth(dp(1));
                    canvas.drawLine(x - r * 2, y, x + r * 2, y, paint);
                    canvas.drawLine(x, y - r * 2, x, y + r * 2, paint);
                }
            }
            if (running) postInvalidateOnAnimation();
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (focused && motion) invalidate();
        }
    }
}
