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
    private final String subtitle;
    private final String notes;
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

        final TextView subtitleView = new TextView(context);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitleView.setTextColor(color(Theme.key_dialogTextGray2));
        subtitleView.setText(subtitle);
        container.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        final TextView notesView = new TextView(context);
        notesView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        notesView.setLineSpacing(dp(2), 1f);
        notesView.setTextColor(color(Theme.key_dialogTextBlack));
        notesView.setLinkTextColor(color(Theme.key_dialogTextLink));
        notesView.setText(Emoji.replaceEmoji(UpdateSheet.format(notes), notesView.getPaint().getFontMetricsInt(), false));
        notesView.setMovementMethod(LinkMovementMethod.getInstance());

        final ScrollView scrollView = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(
                        (int) (AndroidUtilities.displaySize.y * 0.45f), MeasureSpec.AT_MOST));
            }
        };
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.addView(notesView, new FrameLayout.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        container.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 14, 0, 14));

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
