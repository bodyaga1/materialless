package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;

import java.text.NumberFormat;

import app.exteraless.features.BuiltInFeatures;

public final class AvatarPhotoCropPicker {
    private AvatarPhotoCropPicker() {}

    public static String title() {
        return LocaleController.getString(R.string.AvatarPhotoCropTitle);
    }

    public static String summary() { return summary(AvatarPhotoCrop.read()); }

    public static String summary(AvatarPhotoCropValues value) {
        if (AvatarPhotoCropValues.DEFAULT.equals(value)) {
            return LocaleController.getString(R.string.AvatarPhotoCropDefault);
        }
        NumberFormat percent = percentFormat();
        return LocaleController.formatString(R.string.AvatarPhotoCropSummary,
                percent.format(value.zoomPercent() / 100f),
                panText(percent, value.horizontalPercent(), R.string.AvatarPhotoCropLeft, R.string.AvatarPhotoCropRight),
                panText(percent, value.verticalPercent(), R.string.AvatarPhotoCropUp, R.string.AvatarPhotoCropDown));
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, int account, TLRPC.User user,
                                     Runnable onApplied) {
        final long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        Editor editor = new Editor(context, account, user, colors,
                Theme.getColor(Theme.key_featuredStickers_addButton, provider));
        AlertDialog.Builder builder = new AlertDialog.Builder(context, provider)
                .setTitle(title())
                .setTopView(editor.hero)
                .setView(editor.content)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    if (owner <= 0 || org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() != owner
                            || editor.original.equals(editor.value)) return;
                    AvatarPhotoCrop.save(editor.value);
                    app.exteraless.premium.ProfileDesignSync.editOwn(account, owner, design -> design.withCrop(editor.value));
                    if (onApplied != null) onApplied.run();
                });
        builder.setTopViewAspectRatio(editor.heroRatio);
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            editor.apply = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            editor.refreshButtons();
        });
        return dialog;
    }

    private static NumberFormat percentFormat() {
        NumberFormat format = NumberFormat.getPercentInstance(LocaleController.getInstance().getCurrentLocale());
        format.setMaximumFractionDigits(0);
        return format;
    }

    private static String panText(NumberFormat format, int value, int negative, int positive) {
        return value == 0 ? LocaleController.getString(R.string.AvatarPhotoCropCentered)
                : LocaleController.formatString(value < 0 ? negative : positive, format.format(Math.abs(value) / 100f));
    }

    private static final class Editor {
        final AvatarPhotoCropValues original;
        AvatarPhotoCropValues value;
        final FrameLayout hero;
        final float heroRatio;
        final LinearLayout content;
        final Preview preview;
        final SeekBar zoom, horizontal, vertical;
        final TextView zoomValue, horizontalValue, verticalValue, reset;
        View apply;
        final boolean hasPhoto;
        final NumberFormat percent = percentFormat();

        Editor(Context context, int account, TLRPC.User user, ExpressiveStyle colors, int themeAccent) {
            PublicProfileDesign own = app.exteraless.premium.ProfileDesignSync.own(account);
            original = AvatarPhotoCropValues.decode(own.crop());
            ImageLocation small = user == null ? null : ImageLocation.getForUserOrChat(account, user, ImageLocation.TYPE_SMALL);
            ImageLocation large = user == null ? null : ImageLocation.getForUserOrChat(account, user, ImageLocation.TYPE_BIG);
            hasPhoto = small != null || large != null;
            boolean compact = context.getResources().getConfiguration().screenHeightDp < 420;
            int avatarSize = dp(compact ? 84 : 136);
            heroRatio = compact ? .29f : .45f;

            hero = new FrameLayout(context) {
                @Override
                protected void onMeasure(int widthSpec, int heightSpec) {
                    int edge = Math.max(0, Math.min(avatarSize, Math.min(
                            MeasureSpec.getSize(widthSpec) - dp(40), MeasureSpec.getSize(heightSpec) - dp(24))));
                    getChildAt(0).getLayoutParams().height = edge;
                    getChildAt(1).getLayoutParams().width = edge;
                    getChildAt(1).getLayoutParams().height = edge;
                    super.onMeasure(widthSpec, heightSpec);
                }
            };
            View backplate = new View(context);
            backplate.setBackground(ExpressiveStyle.shape(colors.hero, 24, 24));
            FrameLayout.LayoutParams plate = new FrameLayout.LayoutParams(-1, avatarSize);
            plate.setMargins(dp(20), dp(12), dp(20), dp(12));
            hero.addView(backplate, plate);
            preview = new Preview(context, this, themeAccent, own.shape(), own.frame());
            AvatarDrawable placeholder = new AvatarDrawable();
            placeholder.setBackgroundClippedByParent(true);
            if (user != null) placeholder.setInfo(account, user);
            preview.getImageReceiver().setCurrentAccount(account);
            if (large == null) {
                preview.setImage(small, "160_160", placeholder, user);
            } else {
                preview.setImage(large, "160_160", small, "80_80", placeholder, null, 0, 0, user);
            }
            hero.addView(preview, new FrameLayout.LayoutParams(avatarSize, avatarSize, Gravity.CENTER));

            content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            content.setPadding(dp(20), dp(8), dp(20), dp(12));
            TextView hint = ExpressiveStyle.label(context, LocaleController.getString(hasPhoto
                    ? R.string.AvatarPhotoCropHint : R.string.AvatarPhotoCropEmpty), 14, colors.secondary, false);
            hint.setLineSpacing(dp(2), 1f);
            content.addView(hint, ExpressiveStyle.row(-1, -2, 0, 0));
            zoomValue = addValue(context, colors);
            zoom = addSlider(context, colors, AvatarPhotoCropValues.MAX_ZOOM - AvatarPhotoCropValues.MIN_ZOOM);
            horizontalValue = addValue(context, colors);
            horizontal = addSlider(context, colors, AvatarPhotoCropValues.PAN_LIMIT * 2);
            verticalValue = addValue(context, colors);
            vertical = addSlider(context, colors, AvatarPhotoCropValues.PAN_LIMIT * 2);

            reset = ExpressiveStyle.label(context, LocaleController.getString(R.string.AvatarPhotoCropReset), 14,
                    colors.text, true);
            reset.setGravity(Gravity.CENTER);
            reset.setPadding(dp(18), 0, dp(18), 0);
            reset.setMinimumHeight(dp(48));
            reset.setBackground(ExpressiveStyle.button(colors.hero, 24, 0));
            reset.setOnClickListener(v -> update(AvatarPhotoCropValues.DEFAULT));
            content.addView(reset, ExpressiveStyle.row(-2, -2, 0, 4));
            update(original);
            SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (fromUser) {
                        update(new AvatarPhotoCropValues(zoom.getProgress() + AvatarPhotoCropValues.MIN_ZOOM,
                                horizontal.getProgress() - AvatarPhotoCropValues.PAN_LIMIT,
                                vertical.getProgress() - AvatarPhotoCropValues.PAN_LIMIT));
                    }
                }

                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            };
            zoom.setOnSeekBarChangeListener(listener);
            horizontal.setOnSeekBarChangeListener(listener);
            vertical.setOnSeekBarChangeListener(listener);
        }

        private TextView addValue(Context context, ExpressiveStyle colors) {
            TextView label = ExpressiveStyle.label(context, "", 14, colors.text, true);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            content.addView(label, ExpressiveStyle.row(-1, -2, 0, 10));
            return label;
        }

        private SeekBar addSlider(Context context, ExpressiveStyle colors, int max) {
            SeekBar slider = new SeekBar(context);
            slider.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            slider.setPadding(dp(8), 0, dp(8), 0);
            slider.setMax(max);
            slider.setKeyProgressIncrement(5);
            slider.setProgressTintList(ColorStateList.valueOf(colors.primary));
            slider.setProgressBackgroundTintList(ColorStateList.valueOf(colors.outline));
            slider.setThumbTintList(ColorStateList.valueOf(colors.primary));
            content.addView(slider, ExpressiveStyle.row(-1, dp(48), 0, 0));
            return slider;
        }

        void update(AvatarPhotoCropValues newValue) {
            AvatarPhotoCropValues previous = value;
            if (newValue.equals(previous)) return;
            value = newValue;
            if (previous == null || previous.zoomPercent() != value.zoomPercent()) {
                boolean canPan = hasPhoto && value.zoomPercent() > AvatarPhotoCropValues.MIN_ZOOM;
                zoom.setEnabled(hasPhoto);
                horizontal.setEnabled(canPan);
                vertical.setEnabled(canPan);
                zoom.setProgress(value.zoomPercent() - AvatarPhotoCropValues.MIN_ZOOM);
                describe(zoom, zoomValue, R.string.AvatarPhotoCropZoom, percent.format(value.zoomPercent() / 100f));
            }
            if (previous == null || previous.horizontalPercent() != value.horizontalPercent()) {
                horizontal.setProgress(value.horizontalPercent() + AvatarPhotoCropValues.PAN_LIMIT);
                describe(horizontal, horizontalValue, R.string.AvatarPhotoCropHorizontal,
                        panText(percent, value.horizontalPercent(), R.string.AvatarPhotoCropLeft, R.string.AvatarPhotoCropRight));
            }
            if (previous == null || previous.verticalPercent() != value.verticalPercent()) {
                vertical.setProgress(value.verticalPercent() + AvatarPhotoCropValues.PAN_LIMIT);
                describe(vertical, verticalValue, R.string.AvatarPhotoCropVertical,
                        panText(percent, value.verticalPercent(), R.string.AvatarPhotoCropUp, R.string.AvatarPhotoCropDown));
            }
            refreshButtons();
            preview.invalidate();
        }

        void refreshButtons() {
            reset.setEnabled(!AvatarPhotoCropValues.DEFAULT.equals(value));
            reset.setAlpha(reset.isEnabled() ? 1f : .45f);
            if (apply != null) apply.setEnabled(!original.equals(value));
        }

        private void describe(SeekBar bar, TextView label, int name, String value) {
            String description = LocaleController.formatString(R.string.AvatarPhotoCropControl,
                    LocaleController.getString(name), value);
            label.setText(description);
            bar.setContentDescription(description);
        }
    }

    private static final class Preview extends BackupImageView {
        final Editor editor;
        final int shapeId;
        final Path mask = new Path();
        final int frameStyle;
        final int themeAccent;
        final ScaleGestureDetector pinch;
        AvatarPhotoCropValues dragStart, pinchStart;
        float startX, startY, pinchX, pinchY, pinchZoom;
        boolean multiTouch;

        Preview(Context context, Editor editor, int themeAccent, int shapeId, int frameStyle) {
            super(context);
            this.editor = editor;
            this.shapeId = shapeId;
            this.frameStyle = frameStyle;
            this.themeAccent = themeAccent;
            setRoundRadius(0);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScaleBegin(ScaleGestureDetector detector) {
                    pinchStart = editor.value;
                    pinchZoom = pinchStart.zoomPercent();
                    pinchX = detector.getFocusX();
                    pinchY = detector.getFocusY();
                    return true;
                }

                @Override
                public boolean onScale(ScaleGestureDetector detector) {
                    pinchZoom = Math.max(AvatarPhotoCropValues.MIN_ZOOM, Math.min(AvatarPhotoCropValues.MAX_ZOOM,
                            pinchZoom * detector.getScaleFactor()));
                    editor.update(pinchStart.gesture(Math.round(pinchZoom), getWidth(), getHeight(),
                            pinchX, pinchY, detector.getFocusX(), detector.getFocusY()));
                    return true;
                }
            });
            pinch.setQuickScaleEnabled(false);
            pinch.setStylusScaleEnabled(false);
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            ProfileAvatarShape.write(mask, shapeId, 0f, 0f, width, height, 0f, 0f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int frame = canvas.save();
            canvas.clipPath(mask);
            // BackupImageView assigns receiver coordinates on each draw; this framing matches its full bounds.
            int crop = AvatarPhotoCrop.canCrop(getImageReceiver())
                    ? AvatarPhotoCrop.apply(canvas, editor.value, 0, 0, getWidth(), getHeight(), 1f) : 0;
            super.onDraw(canvas);
            if (crop != 0) canvas.restoreToCount(crop);
            AvatarFrameStyle.draw(canvas, mask, getWidth(), getHeight(), 1f, themeAccent, frameStyle);
            canvas.restoreToCount(frame);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!editor.hasPhoto) return false;
            pinch.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragStart = editor.value;
                    multiTouch = false;
                    startX = event.getX();
                    startY = event.getY();
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    multiTouch = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!multiTouch && dragStart != null) {
                        editor.update(dragStart.gesture(dragStart.zoomPercent(), getWidth(), getHeight(),
                                startX, startY, event.getX(), event.getY()));
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragStart = null;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    break;
            }
            return true;
        }
    }
}
