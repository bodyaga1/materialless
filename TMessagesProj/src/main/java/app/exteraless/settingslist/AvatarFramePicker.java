package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Path;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ColorPicker;

import java.text.NumberFormat;

import app.exteraless.features.BuiltInFeatures;

/** Avatar frame changes stay local to the preview until Apply. */
public final class AvatarFramePicker {
    private static final int[] MODE_LABELS = {
            R.string.AvatarFrameSingle, R.string.AvatarFrameDouble, R.string.AvatarFrameNone
    };
    private static final int[] COLOR_LABELS = {
            R.string.AvatarFrameWhite, R.string.AvatarFrameTheme, R.string.AvatarFrameCustom
    };
    private static final int CUSTOM_CHOICE = 2;

    private AvatarFramePicker() {}

    public static String title() {
        return getString(R.string.AvatarFrameTitle);
    }

    public static String summary() { return summary(AvatarFrameStyle.current()); }

    public static String summary(int value) {
        int mode = AvatarFrameValues.mode(value);
        String style = getString(MODE_LABELS[mode]);
        return mode == AvatarFrameValues.NONE ? style
                : LocaleController.formatString(R.string.AvatarFrameSummary, style, thickness(value));
    }

    private static String thickness(int value) {
        String number = NumberFormat.getNumberInstance(LocaleController.getInstance().getCurrentLocale())
                .format(AvatarFrameValues.halfDp(value) * .5);
        return LocaleController.formatString(R.string.AvatarFrameThicknessValue, number);
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, int account, TLRPC.User user,
                                     Runnable onApplied) {
        final long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        Editor editor = new Editor(context, provider, account, user);
        AlertDialog dialog = new AlertDialog.Builder(context, provider)
                .setTitle(title())
                .setTopView(editor.hero)
                .setView(editor.content)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.ApplyTheme), (d, which) -> {
                    if (owner <= 0 || org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() != owner
                            || app.exteraless.premium.ProfileDesignSync.own(account).frame() == editor.draft) return;
                    AvatarFrameStyle.apply(editor.draft);
                    app.exteraless.premium.ProfileDesignSync.editOwn(account, owner, design -> design.withFrame(editor.draft));
                    if (onApplied != null) onApplied.run();
                })
                .create();
        dialog.setTopHeight(editor.heroHeight);
        return dialog;
    }

    private static final class Editor {
        final FrameLayout hero;
        final LinearLayout content;
        final int heroHeight;
        final BackupImageView preview;
        final RadioGroup modes, colors;
        final SeekBar thickness;
        final TextView thicknessLabel;
        final ColorPicker colorPicker;
        final LinearLayout strokeControls;
        final ExpressiveStyle style;
        final boolean horizontal;
        final int themeAccent;
        int draft;
        int customColor;
        boolean syncing;

        Editor(Context context, Theme.ResourcesProvider provider, int account, TLRPC.User user) {
            PublicProfileDesign own = app.exteraless.premium.ProfileDesignSync.own(account);
            draft = own.frame();
            style = new ExpressiveStyle(provider);
            themeAccent = Theme.getColor(Theme.key_featuredStickers_addButton, provider);
            Configuration config = context.getResources().getConfiguration();
            heroHeight = config.screenHeightDp < 420 ? 76 : 108;
            horizontal = config.screenWidthDp >= 400 && config.fontScale <= 1.15f;
            int avatarSize = dp(heroHeight - 22);

            hero = new FrameLayout(context);
            View plate = new View(context);
            plate.setBackground(ExpressiveStyle.shape(style.hero, 24, 24));
            FrameLayout.LayoutParams plateParams = new FrameLayout.LayoutParams(-1, dp(heroHeight - 16), Gravity.TOP);
            plateParams.setMargins(dp(20), dp(8), dp(20), 0);
            hero.addView(plate, plateParams);
            int shapeId = own.shape();
            AvatarPhotoCropValues photoCrop = AvatarPhotoCropValues.decode(own.crop());
            preview = new BackupImageView(context) {
                private final Path mask = new Path();

                @Override
                protected void onSizeChanged(int w, int h, int oldW, int oldH) {
                    super.onSizeChanged(w, h, oldW, oldH);
                    ProfileAvatarShape.write(mask, shapeId, 0f, 0f, w, h, 0f, 0f);
                }

                @Override
                protected void onDraw(Canvas canvas) {
                    int save = AvatarPhotoCrop.canCrop(getImageReceiver())
                            ? AvatarPhotoCrop.apply(canvas, photoCrop, 0, 0, getWidth(), getHeight(), 1f) : 0;
                    try {
                        super.onDraw(canvas);
                    } finally {
                        if (save != 0) canvas.restoreToCount(save);
                    }
                }

                @Override
                public void draw(Canvas canvas) {
                    int save = canvas.save();
                    canvas.clipPath(mask);
                    super.draw(canvas);
                    AvatarFrameStyle.draw(canvas, mask, getWidth(), getHeight(), 1f, themeAccent, draft);
                    canvas.restoreToCount(save);
                }
            };
            preview.setRoundRadius(0);
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            AvatarDrawable placeholder = new AvatarDrawable();
            placeholder.setBackgroundClippedByParent(true);
            if (user != null) placeholder.setInfo(account, user);
            preview.getImageReceiver().setCurrentAccount(account);
            preview.setImage(user == null ? null : ImageLocation.getForUserOrChat(account, user, ImageLocation.TYPE_SMALL),
                    "100_100", placeholder, user);
            FrameLayout.LayoutParams avatarParams = new FrameLayout.LayoutParams(avatarSize, avatarSize,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            avatarParams.topMargin = dp(11);
            hero.addView(preview, avatarParams);

            content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(dp(20), dp(8), dp(20), dp(12));
            content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            // Do not open the keyboard merely because an existing custom colour is selected.
            content.setFocusableInTouchMode(true);

            modes = options(context, MODE_LABELS);
            addHeading(content, R.string.AvatarFrameStyleLabel, modes, 2);
            content.addView(modes, ExpressiveStyle.row(-1, -2, 0, 4));

            strokeControls = new LinearLayout(context);
            strokeControls.setOrientation(LinearLayout.VERTICAL);
            content.addView(strokeControls, ExpressiveStyle.row(-1, -2, 0, 10));

            thicknessLabel = ExpressiveStyle.label(context, "", 14, style.text, true);
            ViewCompat.setAccessibilityHeading(thicknessLabel, true);
            strokeControls.addView(thicknessLabel, ExpressiveStyle.row(-1, -2, 0, 0));
            thickness = new SeekBar(context);
            thickness.setMax(AvatarFrameValues.MAX_HALF_DP - AvatarFrameValues.MIN_HALF_DP);
            thickness.setKeyProgressIncrement(1);
            thickness.setContentDescription(getString(R.string.AvatarFrameThickness));
            thickness.setId(View.generateViewId());
            thicknessLabel.setLabelFor(thickness.getId());
            thickness.setThumbTintList(ColorStateList.valueOf(style.primary));
            thickness.setProgressTintList(ColorStateList.valueOf(style.primary));
            thickness.setProgressBackgroundTintList(ColorStateList.valueOf(style.outline));
            thickness.setPadding(dp(8), 0, dp(8), 0);
            strokeControls.addView(thickness, ExpressiveStyle.row(-1, dp(48), 0, 0));

            colors = options(context, COLOR_LABELS);
            addHeading(strokeControls, R.string.AvatarFrameColorLabel, colors, 4);
            strokeControls.addView(colors, ExpressiveStyle.row(-1, -2, 0, 4));

            customColor = AvatarFrameValues.colorSpec(draft);
            if (!AvatarFrameValues.isCustomColor(customColor)) {
                customColor = AvatarFrameValues.customColor(themeAccent);
            }
            colorPicker = new ColorPicker(context, false, (color, index, applyNow) -> {
                if (syncing || colorChoice() != CUSTOM_CHOICE) return;
                customColor = AvatarFrameValues.customColor(color);
                draft = AvatarFrameValues.withColorSpec(draft, customColor);
                preview.invalidate();
            });
            colorPicker.setResourcesProvider(provider);
            colorPicker.setType(-1, false, 1, 1, false, 0, false);
            strokeControls.addView(colorPicker, ExpressiveStyle.row(-1, dp(278), 0, 12));

            TextView reset = ExpressiveStyle.label(context, getString(R.string.AvatarFrameReset), 14, style.text, true);
            reset.setGravity(Gravity.CENTER);
            reset.setMinHeight(dp(48));
            reset.setPadding(dp(14), dp(8), dp(14), dp(8));
            reset.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(style.surface, 18, 18), style.text));
            reset.setOnClickListener(v -> {
                draft = AvatarFrameValues.DEFAULT;
                customColor = AvatarFrameValues.customColor(themeAccent);
                refresh();
            });
            content.addView(reset, ExpressiveStyle.row(-1, -2, 0, 12));

            modes.setOnCheckedChangeListener((group, checked) -> {
                if (syncing) return;
                int index = indexOfChecked(group, checked);
                if (index >= 0) {
                    draft = AvatarFrameValues.withMode(draft, index);
                    refresh();
                }
            });
            colors.setOnCheckedChangeListener((group, checked) -> {
                if (syncing) return;
                int index = indexOfChecked(group, checked);
                if (index >= 0) {
                    draft = AvatarFrameValues.withColorSpec(draft, index == CUSTOM_CHOICE ? customColor : index);
                    refresh();
                }
            });
            thickness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (syncing) return;
                    draft = AvatarFrameValues.withHalfDp(draft, progress + AvatarFrameValues.MIN_HALF_DP);
                    refreshThickness();
                    preview.invalidate();
                }

                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            });
            refresh();
            content.requestFocus();
        }

        private RadioGroup options(Context context, int[] labels) {
            RadioGroup group = new RadioGroup(context);
            group.setId(View.generateViewId());
            group.setOrientation(horizontal ? RadioGroup.HORIZONTAL : RadioGroup.VERTICAL);
            group.setBackground(ExpressiveStyle.shape(style.surface, 18, 18));
            group.setPadding(dp(5), 0, dp(5), 0);
            ColorStateList tint = new ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, {}}, new int[]{style.primary, style.secondary});
            for (int label : labels) {
                RadioButton button = new RadioButton(context);
                button.setId(View.generateViewId());
                button.setText(getString(label));
                button.setTextColor(style.text);
                button.setTextSize(13);
                button.setMinHeight(dp(48));
                button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                button.setPaddingRelative(dp(3), dp(4), dp(2), dp(4));
                button.setButtonTintList(tint);
                button.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(style.surface, 14, 14), style.text));
                group.addView(button, new RadioGroup.LayoutParams(horizontal ? 0 : -1, -2, horizontal ? 1f : 0f));
            }
            return group;
        }

        private void addHeading(LinearLayout parent, int label, View target, int topMargin) {
            TextView header = ExpressiveStyle.label(parent.getContext(), getString(label), 14, style.text, true);
            ViewCompat.setAccessibilityHeading(header, true);
            header.setLabelFor(target.getId());
            parent.addView(header, ExpressiveStyle.row(-1, -2, 0, topMargin));
        }

        private static int indexOfChecked(RadioGroup group, int checked) {
            return group.indexOfChild(group.findViewById(checked));
        }

        private int colorChoice() {
            int color = AvatarFrameValues.colorSpec(draft);
            return AvatarFrameValues.isCustomColor(color) ? CUSTOM_CHOICE : color;
        }

        private void refreshThickness() {
            String description = LocaleController.formatString(R.string.AvatarFrameThicknessLabel, thickness(draft));
            thicknessLabel.setText(description);
            // Report the useful units in addition to the native SeekBar's adjustable role.
            ViewCompat.setStateDescription(thickness, thickness(draft));
        }

        private void refresh() {
            syncing = true;
            int mode = AvatarFrameValues.mode(draft);
            modes.check(modes.getChildAt(mode).getId());
            int choice = colorChoice();
            colors.check(colors.getChildAt(choice).getId());
            thickness.setProgress(AvatarFrameValues.halfDp(draft) - AvatarFrameValues.MIN_HALF_DP);
            refreshThickness();
            boolean hasStroke = mode != AvatarFrameValues.NONE;
            boolean custom = hasStroke && choice == CUSTOM_CHOICE;
            if (!custom && colorPicker.hasFocus()) {
                AndroidUtilities.hideKeyboard(colorPicker);
                content.requestFocus();
            }
            strokeControls.setVisibility(hasStroke ? View.VISIBLE : View.GONE);
            colorPicker.setVisibility(custom ? View.VISIBLE : View.GONE);
            if (custom) colorPicker.setColor(AvatarFrameValues.color(draft, themeAccent), 0);
            preview.invalidate();
            syncing = false;
        }
    }
}
