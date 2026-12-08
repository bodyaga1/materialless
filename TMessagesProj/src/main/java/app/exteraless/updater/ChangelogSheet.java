package app.exteraless.updater;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import app.exteraless.appearance.FloatingDockConfig;

/**
 * Окно «Что нового» по центру экрана. Всё, что за ним, размыто:
 * снимок экрана уменьшается, размывается и ложится под карточку.
 */
public class ChangelogSheet extends Dialog {

    private final Theme.ResourcesProvider resourcesProvider;
    private final String title;
    private String subtitle;
    private String notes;
    /** Режим листания по версиям: одна версия на страницу, новые слева, старые справа. */
    private java.util.List<String> pageVersions;
    private java.util.List<String> pageNotes;
    private int page;
    private TextView subtitleView, notesView, counterView, newerView, olderView;
    private ScrollView notesScroll;
    private final Bitmap blurred;
    private final boolean systemBlur;
    private FrameLayout root;
    private View card;
    private boolean closing;

    public ChangelogSheet(Activity activity, Theme.ResourcesProvider resourcesProvider,
                          String title, String subtitle, String notes) {
        super(activity, R.style.TransparentDialog);
        this.resourcesProvider = resourcesProvider;
        this.title = title;
        this.subtitle = subtitle;
        this.notes = notes;
        this.systemBlur = systemBlurAvailable(activity);
        this.blurred = systemBlur ? null : snapshotBlurred(activity);
    }

    /**
     * Лог изменений со страницами: versions и bodies идут от новой версии к старой.
     * Листается стрелками «Новее / Старее» и свайпом влево-вправо.
     */
    public ChangelogSheet(Activity activity, Theme.ResourcesProvider resourcesProvider, String title,
                          java.util.List<String> versions, java.util.List<String> bodies, int startPage) {
        this(activity, resourcesProvider, title, "", "");
        if (versions != null && bodies != null && !versions.isEmpty() && versions.size() == bodies.size()) {
            this.pageVersions = versions;
            this.pageNotes = bodies;
            this.page = Math.max(0, Math.min(startPage, versions.size() - 1));
            this.subtitle = versionLabel(page);
            this.notes = bodies.get(page);
        }
    }

    private boolean paged() {
        return pageVersions != null && pageVersions.size() > 0;
    }

    private String versionLabel(int i) {
        return FloatingDockConfig.tr("Версия ", "Version ") + pageVersions.get(i);
    }

    private void setNotesText(String text) {
        notesView.setText(Emoji.replaceEmoji(UpdateSheet.format(text), notesView.getPaint().getFontMetricsInt(), false));
    }

    private void showPage(int target, boolean animated) {
        if (!paged() || target < 0 || target >= pageVersions.size()) {
            return;
        }
        final int direction = Integer.compare(target, page); // 1 = к старым
        page = target;
        final Runnable bind = () -> {
            subtitleView.setText(versionLabel(page));
            setNotesText(pageNotes.get(page));
            notesScroll.scrollTo(0, 0);
            updatePager();
        };
        if (!animated || direction == 0) {
            bind.run();
            return;
        }
        final float shift = dp(24) * direction;
        notesScroll.animate().cancel();
        notesScroll.animate().alpha(0f).translationX(-shift).setDuration(120).withEndAction(() -> {
            bind.run();
            notesScroll.setTranslationX(shift);
            notesScroll.animate().alpha(1f).translationX(0f).setDuration(180)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
        }).start();
    }

    private void updatePager() {
        if (counterView == null) {
            return;
        }
        final int n = pageVersions.size();
        counterView.setText((page + 1) + " / " + n);
        newerView.setEnabled(page > 0);
        newerView.setAlpha(page > 0 ? 1f : 0.35f);
        olderView.setEnabled(page < n - 1);
        olderView.setAlpha(page < n - 1 ? 1f : 0.35f);
    }

    private TextView pagerButton(android.content.Context context, String text, int gravity) {
        final TextView tv = new TextView(context);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(color(Theme.key_featuredStickers_addButton));
        tv.setGravity(gravity | Gravity.CENTER_VERTICAL);
        tv.setPadding(dp(12), 0, dp(12), 0);
        tv.setBackground(Theme.createSelectorDrawable(Theme.multAlpha(color(Theme.key_featuredStickers_addButton), 0.12f), Theme.RIPPLE_MASK_ROUNDRECT_6DP));
        tv.setText(text);
        return tv;
    }

    /** Размытие всего, что за окном, средствами системы (Android 12+), если оно включено. */
    private static boolean systemBlurAvailable(Activity activity) {
        if (android.os.Build.VERSION.SDK_INT < 31) {
            return false;
        }
        try {
            return activity.getWindowManager().isCrossWindowBlurEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    private int color(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    /** Снимок окна в 1/8 размера и размытие; при любой ошибке остаётся просто затемнение. */
    private static Bitmap snapshotBlurred(Activity activity) {
        try {
            final View decor = activity.getWindow().getDecorView();
            final int w = decor.getWidth(), h = decor.getHeight();
            if (w <= 0 || h <= 0) {
                return null;
            }
            final float scale = 1f / 8f;
            final Bitmap bitmap = Bitmap.createBitmap(
                    Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), Bitmap.Config.ARGB_8888);
            final Canvas canvas = new Canvas(bitmap);
            canvas.scale(bitmap.getWidth() / (float) w, bitmap.getHeight() / (float) h);
            decor.draw(canvas);
            Utilities.stackBlurBitmap(bitmap, 7);
            return bitmap;
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.getDecorView().setPadding(0, 0, 0, 0);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
            }
            final WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.FILL;
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            if (systemBlur && android.os.Build.VERSION.SDK_INT >= 31) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                lp.setBlurBehindRadius(dp(24));
            }
            window.setAttributes(lp);
        }
        setCancelable(false);
        setCanceledOnTouchOutside(false);

        root = new FrameLayout(getContext());
        // закрыть можно только кнопкой «Понятно»: ни тап снаружи, ни «назад» не работают
        root.setClickable(true);

        if (blurred != null) {
            final ImageView blur = new ImageView(getContext());
            blur.setScaleType(ImageView.ScaleType.FIT_XY);
            blur.setImageBitmap(blurred);
            root.addView(blur, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        }
        final View dim = new View(getContext());
        dim.setBackgroundColor(blurred != null || systemBlur ? 0x59000000 : 0x99000000);
        root.addView(dim, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        card = buildCard();
        // LayoutHelper принимает dp, а не пиксели
        final int width = Math.min(380, Math.round(AndroidUtilities.displaySize.x / AndroidUtilities.density) - 40);
        root.addView(card, LayoutHelper.createFrame(width, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private View buildCard() {
        final android.content.Context context = getContext();
        final LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(24), dp(24), dp(24), dp(20));
        container.setBackground(Theme.createRoundRectDrawable(dp(36), color(Theme.key_dialogBackground)));
        container.setClickable(true); // нажатия по карточке не закрывают окно

        final TextView titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(color(Theme.key_dialogTextBlack));
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setText(title);
        container.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        subtitleView = new TextView(context);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitleView.setTextColor(color(Theme.key_dialogTextGray2));
        subtitleView.setText(subtitle);
        container.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        notesView = new TextView(context);
        notesView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        notesView.setLineSpacing(dp(2), 1f);
        notesView.setTextColor(color(Theme.key_dialogTextBlack));
        notesView.setLinkTextColor(color(Theme.key_dialogTextLink));
        setNotesText(notes);
        notesView.setMovementMethod(LinkMovementMethod.getInstance());

        // свайп влево = старая версия, вправо = новее
        final android.view.GestureDetector swipe = new android.view.GestureDetector(context, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(android.view.MotionEvent e1, android.view.MotionEvent e2, float vx, float vy) {
                if (!paged() || e1 == null || e2 == null) {
                    return false;
                }
                final float dx = e2.getX() - e1.getX();
                final float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) < dp(56) || Math.abs(dx) < Math.abs(dy) * 1.5f) {
                    return false;
                }
                showPage(dx < 0 ? page + 1 : page - 1, true);
                return true;
            }
        });
        final ScrollView scrollView = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(
                        (int) (AndroidUtilities.displaySize.y * 0.45f), MeasureSpec.AT_MOST));
            }

            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                swipe.onTouchEvent(ev);
                return super.dispatchTouchEvent(ev);
            }
        };
        notesScroll = scrollView;
        scrollView.setVerticalScrollBarEnabled(false);
        // тёмная подложка под текстом: фон карточки, затемнённый к чёрному
        final int cardColor = color(Theme.key_dialogBackground);
        final int plateColor = android.graphics.Color.rgb(
                Math.round(android.graphics.Color.red(cardColor) * 0.6f),
                Math.round(android.graphics.Color.green(cardColor) * 0.6f),
                Math.round(android.graphics.Color.blue(cardColor) * 0.6f));
        scrollView.setBackground(Theme.createRoundRectDrawable(dp(22), plateColor));
        scrollView.setClipToOutline(true);
        scrollView.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
            }
        });
        // границы подложки: текст уходит под линию в 10dp от верхнего и нижнего края (клип по отступу)
        scrollView.setPadding(0, dp(10), 0, dp(10));
        scrollView.setClipToPadding(true);
        notesView.setPadding(dp(16), dp(4), dp(16), dp(4));
        scrollView.addView(notesView, new FrameLayout.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        container.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 14, 0, 14));

        if (paged() && pageVersions.size() > 1) {
            final LinearLayout pager = new LinearLayout(context);
            pager.setOrientation(LinearLayout.HORIZONTAL);
            pager.setGravity(Gravity.CENTER_VERTICAL);
            newerView = pagerButton(context, FloatingDockConfig.tr("‹ Новее", "‹ Newer"), Gravity.START);
            newerView.setOnClickListener(v -> showPage(page - 1, true));
            pager.addView(newerView, LayoutHelper.createLinear(0, 36, 1f));
            counterView = new TextView(context);
            counterView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            counterView.setTextColor(color(Theme.key_dialogTextGray2));
            counterView.setGravity(Gravity.CENTER);
            pager.addView(counterView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            olderView = pagerButton(context, FloatingDockConfig.tr("Старее ›", "Older ›"), Gravity.END);
            olderView.setOnClickListener(v -> showPage(page + 1, true));
            pager.addView(olderView, LayoutHelper.createLinear(0, 36, 1f));
            container.addView(pager, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));
            updatePager();
        }

        final TextView button = new TextView(context);
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        button.setTypeface(AndroidUtilities.bold());
        button.setTextColor(color(Theme.key_featuredStickers_buttonText));
        button.setBackground(Theme.AdaptiveRipple.filledRect(color(Theme.key_featuredStickers_addButton), 23));
        button.setGravity(Gravity.CENTER);
        button.setText(FloatingDockConfig.tr("Понятно", "Got it"));
        button.setOnClickListener(v -> dismiss());
        container.addView(button, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46));
        return container;
    }

    @Override
    public void show() {
        super.show();
        if (root == null) {
            return;
        }
        root.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        root.animate().alpha(1f).setDuration(260).start();
        card.animate().scaleX(1f).scaleY(1f).setDuration(320)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
    }

    @Override
    public void dismiss() {
        if (closing || root == null || !isShowing()) {
            super.dismiss();
            return;
        }
        closing = true;
        card.animate().scaleX(0.95f).scaleY(0.95f).setDuration(180).start();
        root.animate().alpha(0f).setDuration(180).withEndAction(() -> {
            try {
                super.dismiss();
            } catch (Throwable ignore) {
            }
        }).start();
    }
}
