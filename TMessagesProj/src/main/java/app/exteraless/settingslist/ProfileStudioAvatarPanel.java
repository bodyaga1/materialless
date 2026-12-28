package app.exteraless.settingslist;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import java.text.NumberFormat;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.ShapePreview;
import app.exteraless.features.AvatarShapeIds;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ColorPicker;

/** Avatar controls for the Studio draft. Saving belongs to its host. */
public final class ProfileStudioAvatarPanel {
    private static final int INHERIT = -1;
    private static final int[] FRAME_MODES = {R.string.AvatarFrameSingle, R.string.AvatarFrameDouble, R.string.AvatarFrameNone};
    private static final int[] FRAME_COLORS = {R.string.AvatarFrameWhite, R.string.AvatarFrameTheme, R.string.AvatarFrameCustom};
    private static final int CUSTOM = 2;

    private final Context context;
    private final Theme.ResourcesProvider provider;
    private final ExpressiveStyle colors;
    private final boolean self, compact;
    private final int inheritedShape, inheritedFrame, themeAccent;
    private final IntConsumer onShape, onFrame;
    private final Consumer<AvatarPhotoCropValues> onCrop;
    private final LinearLayout panel;
    private final ShapePreview[] shapeChoices = new ShapePreview[AvatarShapeIds.SLOTS + 1];
    private final RadioButton[] modeChoices = new RadioButton[FRAME_MODES.length + 1];
    private final RadioButton[] colorChoices = new RadioButton[FRAME_COLORS.length];
    private final NumberFormat decimal = NumberFormat.getNumberInstance(LocaleController.getInstance().getCurrentLocale());
    private final NumberFormat percent = NumberFormat.getPercentInstance(LocaleController.getInstance().getCurrentLocale());

    private int shape, frame, lastCustom;
    private AvatarPhotoCropValues crop;
    private HorizontalScrollView gallery;
    private TextView shapeName, shapeReset, thicknessValue, frameReset, cropReset;
    private LinearLayout strokeControls;
    private Slider zoom, horizontal, vertical;
    private SeekBar thickness;

    private ProfileStudioAvatarPanel(Context context, Theme.ResourcesProvider provider, boolean self,
                                     int inheritedShape, int inheritedFrame, int shape, int frame, AvatarPhotoCropValues crop,
                                     IntConsumer onShape, IntConsumer onFrame, Consumer<AvatarPhotoCropValues> onCrop) {
        this.context = context;
        this.provider = provider;
        this.self = self;
        this.inheritedShape = AvatarShapeIds.resolve(inheritedShape);
        this.inheritedFrame = AvatarFrameValues.resolve(inheritedFrame);
        this.shape = !self && shape == INHERIT ? INHERIT : AvatarShapeIds.resolve(shape);
        this.frame = !self && frame == INHERIT ? INHERIT : AvatarFrameValues.resolve(frame);
        this.crop = crop != null ? crop : AvatarPhotoCropValues.DEFAULT;
        this.onShape = onShape;
        this.onFrame = onFrame;
        this.onCrop = onCrop;
        colors = new ExpressiveStyle(provider);
        themeAccent = Theme.getColor(Theme.key_featuredStickers_addButton, provider);
        lastCustom = themeAccent;
        compact = context.getResources().getConfiguration().screenWidthDp < 360
                || context.getResources().getConfiguration().fontScale > 1.15f;
        percent.setMaximumFractionDigits(0);

        panel = column();
        panel.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        addShapes();
        addFrames();
        if (self) addCropControls();
    }

    public static View create(Context context, Theme.ResourcesProvider provider, boolean self, int inheritedShape,
                              int inheritedFrame, int shape, int frame, AvatarPhotoCropValues crop,
                              IntConsumer onShape, IntConsumer onFrame, Consumer<AvatarPhotoCropValues> onCrop) {
        return new ProfileStudioAvatarPanel(context, provider, self, inheritedShape, inheritedFrame, shape, frame,
                crop, onShape, onFrame, onCrop).panel;
    }

    private void addShapes() {
        LinearLayout card = section(R.string.ProfileAvatarShape, 0);
        shapeName = label("", 13, colors.secondary, false);
        card.addView(shapeName, ExpressiveStyle.row(-1, -2, 0, 4));
        gallery = new HorizontalScrollView(context);
        gallery.setFillViewport(false);
        gallery.setHorizontalScrollBarEnabled(true);
        gallery.setScrollbarFadingEnabled(false);
        gallery.setClipToPadding(false);
        gallery.setClipChildren(false);
        // Focusing a tile using a keyboard or a screen reader should also scroll it into view.
        LinearLayout columns = new LinearLayout(context);
        columns.setClipChildren(false);
        columns.setClipToPadding(false);
        gallery.addView(columns, new FrameLayout.LayoutParams(-2, -2));
        card.addView(gallery, ExpressiveStyle.row(-1, -2, 0, 10));

        int[] ids = AvatarShapeIds.selectable();
        int count = ids.length + (self ? 0 : 1);
        int width = dp(compact ? 126 : 108);
        // Two rows keep the outline editor close even with 40 choices.
        for (int i = 0; i < count; i += 2) {
            LinearLayout column = column();
            column.setClipChildren(false);
            LinearLayout.LayoutParams columnParams = new LinearLayout.LayoutParams(width, -2);
            if (i > 0) columnParams.setMarginStart(dp(6));
            columns.addView(column, columnParams);
            for (int j = i; j < Math.min(i + 2, count); j++) {
                int id = self ? ids[j] : j == 0 ? INHERIT : ids[j - 1];
                final int shownShape = id == INHERIT ? inheritedShape : id;
                final String caption = id == INHERIT ? defaultLabel() : AvatarShapePicker.name(id);
                ShapePreview tile = new ShapePreview(context, caption, 16) {
                    private final Path mask = new Path();
                    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

                    @Override
                    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
                        super.onSizeChanged(width, height, oldWidth, oldHeight);
                        float size = Math.min(dp(29), width * .4f);
                        ProfileAvatarShape.write(mask, shownShape, (width - size) / 2f, dp(9), size, size, 0f, 0f);
                    }

                    @Override
                    protected void drawSample(Canvas canvas, int width, int height, float selection) {
                        paint.setColor(ExpressiveStyle.mix(colors.secondary, colors.primary, selection));
                        canvas.drawPath(mask, paint);
                    }
                };
                TextView label = label(caption, 12, colors.text, false);
                label.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
                label.setMinLines(2);
                label.setMaxLines(2);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setPadding(dp(6), dp(43), dp(6), dp(7));
                label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                tile.addView(label, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
                tile.setChecked(id == shape, false);
                tile.setOnClickListener(v -> chooseShape(id, false));
                shapeChoices[id + 1] = tile;
                column.addView(tile, ExpressiveStyle.row(-1, -2, 0, j == i ? 2 : 6));
            }
        }
        columns.setPadding(0, 0, 0, dp(6));
        if (self) shapeReset = reset(card, tr("Сбросить форму", "Reset shape"),
                () -> chooseShape(AvatarShapeIds.DEFAULT, true));
        updateShapeLabel();

        // Start near the selection even when returning to the tab with a far-right shape.
        gallery.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft, int oldTop,
                                       int oldRight, int oldBottom) {
                if (right <= left) return;
                v.removeOnLayoutChangeListener(this);
                gallery.post(() -> revealShape(false));
            }
        });
    }

    private void chooseShape(int id, boolean reveal) {
        if (shape == id) return;
        shapeChoices[shape + 1].setChecked(false, true);
        shape = id;
        shapeChoices[shape + 1].setChecked(true, true);
        updateShapeLabel();
        if (reveal) revealShape(true);
        onShape.accept(shape);
    }

    private void revealShape(boolean animate) {
        View tile = shapeChoices[shape + 1];
        Rect bounds = new Rect(0, 0, tile.getWidth(), tile.getHeight());
        gallery.offsetDescendantRectToMyCoords(tile, bounds);
        if (gallery.getScrollX() > bounds.left || gallery.getScrollX() + gallery.getWidth() < bounds.right) {
            int target = bounds.centerX() - gallery.getWidth() / 2;
            if (animate && MaterialMotion.enabled()) {
                gallery.smoothScrollTo(target, 0);
            } else {
                gallery.scrollTo(target, 0);
            }
        }
    }

    private void updateShapeLabel() {
        String name = shape == INHERIT ? defaultLabel() + " · " + AvatarShapePicker.name(inheritedShape)
                : AvatarShapePicker.name(shape);
        shapeName.setText(name + "   ·   " + tr("Листайте формы", "Swipe for more shapes"));
        if (shapeReset != null) enable(shapeReset, shape != AvatarShapeIds.DEFAULT);
    }

    private int effectiveFrame() {
        return frame == INHERIT ? inheritedFrame : frame;
    }

    private void addFrames() {
        LinearLayout card = section(R.string.AvatarFrameTitle, 12);
        smallHeading(card, R.string.AvatarFrameStyleLabel, 12);
        int n = FRAME_MODES.length + (self ? 0 : 1);
        int columns = compact || !self ? 2 : FRAME_MODES.length;
        LinearLayout row = null;
        for (int i = 0; i < n; i++) {
            if (i % columns == 0) row = optionsRow(card);
            int mode = i;
            RadioButton button = option(i == FRAME_MODES.length ? defaultLabel() : getString(FRAME_MODES[i]));
            modeChoices[i] = button;
            button.setOnClickListener(v -> chooseFrame(mode == FRAME_MODES.length ? INHERIT
                    : AvatarFrameValues.withMode(effectiveFrame(), mode)));
            addOption(row, button);
        }
        if (n % columns != 0) addOption(row, new View(context));

        strokeControls = column();
        card.addView(strokeControls, ExpressiveStyle.row(-1, -2, 0, 12));
        thicknessValue = label("", 14, colors.text, true);
        thicknessValue.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        strokeControls.addView(thicknessValue, ExpressiveStyle.row(-1, -2, 0, 0));
        thickness = seekBar(AvatarFrameValues.MAX_HALF_DP - AvatarFrameValues.MIN_HALF_DP, 1, R.string.AvatarFrameThickness);
        strokeControls.addView(thickness, ExpressiveStyle.row(-1, dp(48), 0, 0));
        listen(thickness, progress -> {
            boolean wasInherited = frame == INHERIT;
            int value = AvatarFrameValues.withHalfDp(effectiveFrame(), progress + AvatarFrameValues.MIN_HALF_DP);
            if (value == frame) return;
            frame = value;
            if (wasInherited) refreshFrame();
            else refreshThickness();
            onFrame.accept(value);
        });

        smallHeading(strokeControls, R.string.AvatarFrameColorLabel, 2);
        row = optionsRow(strokeControls);
        for (int i = 0; i < FRAME_COLORS.length; i++) {
            final int choice = i;
            RadioButton button = option(getString(FRAME_COLORS[i]));
            colorChoices[i] = button;
            button.setOnClickListener(v -> {
                if (choice == CUSTOM) openColorPicker();
                else chooseFrame(AvatarFrameValues.withColorSpec(effectiveFrame(), choice));
            });
            addOption(row, button);
        }
        if (self) {
            frameReset = reset(card, getString(R.string.AvatarFrameReset), () -> {
                lastCustom = themeAccent;
                chooseFrame(AvatarFrameValues.DEFAULT);
            });
        }
        refreshFrame();
    }

    private void chooseFrame(int value) {
        if (value == frame) {
            // A RadioButton changes its own checked state when tapped. Keep the group in sync.
            refreshFrame();
            return;
        }
        frame = value;
        refreshFrame();
        onFrame.accept(value);
    }

    private void refreshFrame() {
        int value = effectiveFrame();
        int mode = AvatarFrameValues.mode(value);
        int selectedMode = frame == INHERIT ? FRAME_MODES.length : mode;
        for (int i = 0; i < modeChoices.length; i++) {
            if (modeChoices[i] != null) check(modeChoices[i], i == selectedMode);
        }
        refreshThickness();
        strokeControls.setVisibility(mode != AvatarFrameValues.NONE ? View.VISIBLE : View.GONE);
        int colorSpec = AvatarFrameValues.colorSpec(value);
        boolean custom = AvatarFrameValues.isCustomColor(colorSpec);
        if (custom) lastCustom = AvatarFrameValues.color(value, themeAccent);
        int chosen = custom ? CUSTOM : colorSpec;
        for (int i = 0; i < colorChoices.length; i++) {
            RadioButton button = colorChoices[i];
            check(button, i == chosen);
            GradientDrawable swatch = new GradientDrawable();
            swatch.setShape(GradientDrawable.OVAL);
            swatch.setColor(i == 0 ? 0xffffffff : i == 1 ? themeAccent : lastCustom);
            swatch.setStroke(dp(1), colors.outline);
            swatch.setBounds(0, 0, dp(16), dp(16));
            button.setCompoundDrawables(null, swatch, null, null);
        }
    }

    private void refreshThickness() {
        int width = AvatarFrameValues.halfDp(effectiveFrame());
        thickness.setProgress(width - AvatarFrameValues.MIN_HALF_DP);
        String widthValue = LocaleController.formatString(R.string.AvatarFrameThicknessValue, decimal.format(width * .5));
        thicknessValue.setText(LocaleController.formatString(R.string.AvatarFrameThicknessLabel, widthValue));
        ViewCompat.setStateDescription(thickness, widthValue);
        if (frameReset != null) enable(frameReset, frame != AvatarFrameValues.DEFAULT);
    }

    private void openColorPicker() {
        refreshFrame(); // Do not select Custom until the picker is confirmed.
        LinearLayout body = column();
        body.setPadding(dp(16), 0, dp(16), 0);
        body.setFocusableInTouchMode(true);
        ColorPicker picker = new ColorPicker(context, false, (color, index, applyNow) -> {});
        picker.setResourcesProvider(provider);
        picker.setType(-1, false, 1, 1, false, 0, false);
        picker.setColor(lastCustom, 0);
        body.addView(picker, ExpressiveStyle.row(-1, dp(278), 0, 6));
        AlertDialog dialog = new AlertDialog.Builder(context, provider)
                .setTitle(getString(R.string.AvatarFrameCustom))
                .setView(body)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.ApplyTheme), (d, which) -> {
                    lastCustom = picker.getColor();
                    chooseFrame(AvatarFrameValues.withColorSpec(effectiveFrame(), AvatarFrameValues.customColor(lastCustom)));
                })
                .create();
        dialog.show();
        body.requestFocus();
    }

    private void addCropControls() {
        LinearLayout card = section(R.string.AvatarPhotoCropTitle, 12);
        TextView hint = label(tr("Подгоните фото под выбранную форму. Само фото не меняется.",
                "Fit the photo inside your chosen shape without changing the original."), 13, colors.secondary, false);
        card.addView(hint, ExpressiveStyle.row(-1, -2, 0, 4));
        zoom = slider(card, R.string.AvatarPhotoCropZoom, AvatarPhotoCropValues.MAX_ZOOM - AvatarPhotoCropValues.MIN_ZOOM);
        horizontal = slider(card, R.string.AvatarPhotoCropHorizontal, AvatarPhotoCropValues.PAN_LIMIT * 2);
        vertical = slider(card, R.string.AvatarPhotoCropVertical, AvatarPhotoCropValues.PAN_LIMIT * 2);
        cropReset = reset(card, getString(R.string.AvatarPhotoCropReset), () -> chooseCrop(AvatarPhotoCropValues.DEFAULT));
        refreshCrop();
        IntConsumer changed = ignored -> chooseCrop(new AvatarPhotoCropValues(
                zoom.bar.getProgress() + AvatarPhotoCropValues.MIN_ZOOM,
                horizontal.bar.getProgress() - AvatarPhotoCropValues.PAN_LIMIT,
                vertical.bar.getProgress() - AvatarPhotoCropValues.PAN_LIMIT));
        listen(zoom.bar, changed);
        listen(horizontal.bar, changed);
        listen(vertical.bar, changed);
    }

    private void chooseCrop(AvatarPhotoCropValues value) {
        if (crop.equals(value)) return;
        crop = value;
        refreshCrop();
        onCrop.accept(value);
    }

    private void refreshCrop() {
        zoom.update(crop.zoomPercent() - AvatarPhotoCropValues.MIN_ZOOM, percent.format(crop.zoomPercent() / 100f));
        horizontal.update(crop.horizontalPercent() + AvatarPhotoCropValues.PAN_LIMIT,
                panText(crop.horizontalPercent(), R.string.AvatarPhotoCropLeft, R.string.AvatarPhotoCropRight));
        vertical.update(crop.verticalPercent() + AvatarPhotoCropValues.PAN_LIMIT,
                panText(crop.verticalPercent(), R.string.AvatarPhotoCropUp, R.string.AvatarPhotoCropDown));
        boolean canPan = crop.zoomPercent() > AvatarPhotoCropValues.MIN_ZOOM;
        enable(horizontal.bar, canPan);
        enable(vertical.bar, canPan);
        enable(cropReset, !crop.equals(AvatarPhotoCropValues.DEFAULT));
    }

    private String panText(int value, int negative, int positive) {
        return value == 0 ? getString(R.string.AvatarPhotoCropCentered)
                : LocaleController.formatString(value < 0 ? negative : positive, percent.format(Math.abs(value) / 100f));
    }

    private Slider slider(LinearLayout card, int title, int max) {
        Slider slider = new Slider(title, label("", 14, colors.text, true), seekBar(max, 5, title));
        slider.label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(slider.label, ExpressiveStyle.row(-1, -2, 0, 9));
        card.addView(slider.bar, ExpressiveStyle.row(-1, dp(48), 0, 0));
        return slider;
    }

    private record Slider(int title, TextView label, SeekBar bar) {
        void update(int progress, String value) {
            bar.setProgress(progress);
            label.setText(LocaleController.formatString(R.string.AvatarPhotoCropControl, getString(title), value));
            ViewCompat.setStateDescription(bar, value);
        }
    }

    private SeekBar seekBar(int max, int increment, int description) {
        SeekBar bar = new SeekBar(context);
        // Pan directions are physical, independent of the language.
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setPadding(dp(8), 0, dp(8), 0);
        bar.setMax(max);
        bar.setKeyProgressIncrement(increment);
        bar.setContentDescription(getString(description));
        bar.setThumbTintList(ColorStateList.valueOf(colors.primary));
        bar.setProgressTintList(ColorStateList.valueOf(colors.primary));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(colors.outline));
        return bar;
    }

    private static void listen(SeekBar bar, IntConsumer change) {
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                if (fromUser) change.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar b) {}
            @Override public void onStopTrackingTouch(SeekBar b) {}
        });
    }

    private LinearLayout section(int title, int top) {
        LinearLayout card = column();
        card.setBackground(ExpressiveStyle.shape(colors.surface, 24, 24));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        TextView heading = label(getString(title), 18, colors.text, true);
        ViewCompat.setAccessibilityHeading(heading, true);
        card.addView(heading, ExpressiveStyle.row(-1, -2, 0, 0));
        panel.addView(card, ExpressiveStyle.row(-1, -2, 0, top));
        return card;
    }

    private void smallHeading(LinearLayout card, int title, int top) {
        TextView heading = label(getString(title), 13, colors.secondary, true);
        ViewCompat.setAccessibilityHeading(heading, true);
        card.addView(heading, ExpressiveStyle.row(-1, -2, 0, top));
    }

    private LinearLayout optionsRow(LinearLayout card) {
        LinearLayout row = new LinearLayout(context);
        row.setBaselineAligned(false);
        card.addView(row, ExpressiveStyle.row(-1, -2, 0, 6));
        return row;
    }

    private void addOption(LinearLayout row, View option) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        if (row.getChildCount() != 0) lp.setMarginStart(dp(6));
        row.addView(option, lp);
    }

    private RadioButton option(String title) {
        RadioButton button = new RadioButton(context);
        button.setText(title);
        button.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
        button.setGravity(Gravity.CENTER);
        button.setTextSize(13);
        button.setButtonDrawable((Drawable) null);
        button.setCompoundDrawablePadding(dp(4));
        button.setMinHeight(dp(48));
        button.setPadding(dp(5), dp(8), dp(5), dp(8));
        return button;
    }

    private void check(RadioButton button, boolean selected) {
        button.setChecked(selected);
        // A persistent outline joins the checked semantics as a non-colour-only cue.
        int fill = selected ? colors.hero : colors.canvas;
        button.setBackground(ExpressiveStyle.button(fill, 15, selected ? colors.primary : 0));
        button.setTextColor(colors.text);
    }

    private TextView reset(LinearLayout card, String title, Runnable action) {
        TextView button = label(title, 14, colors.primary, true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setFocusable(true);
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackground(ExpressiveStyle.button(colors.canvas, 15, 0));
        button.setOnClickListener(v -> action.run());
        card.addView(button, ExpressiveStyle.row(-1, -2, 0, 8));
        return button;
    }

    private static void enable(View control, boolean enabled) {
        control.setEnabled(enabled);
        control.setAlpha(enabled ? 1f : .52f);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private TextView label(CharSequence text, int size, int color, boolean bold) {
        return ExpressiveStyle.label(context, text, size, color, bold);
    }

    private static String defaultLabel() {
        return tr("Как в настройках", "Use app default");
    }
}
