package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;

import app.exteraless.appearance.ShapePreview;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.features.AvatarShapeIds;

public final class AvatarShapePicker {
    // Indexed by persisted ID; zero entries are permanently retired.
    private static final int[] LABELS = {
            R.string.ProfileAvatarShapeCircle, R.string.ProfileAvatarShapeSquare, R.string.ProfileAvatarShapeSquircle,
            R.string.ProfileAvatarShapeDiamond, 0, R.string.ProfileAvatarShapePentagon,
            R.string.ProfileAvatarShapeHexagon, R.string.ProfileAvatarShapeOctagon, 0,
            R.string.ProfileAvatarShapeHeart, R.string.ProfileAvatarShapeClover, 0,
            R.string.ProfileAvatarShapeSixPetals, R.string.ProfileAvatarShapeCookie, R.string.ProfileAvatarShapeSoftStar,
            0, 0, 0,
            0, 0, 0,
            0, 0, 0,
            R.string.ProfileAvatarShapeThreePetals, R.string.ProfileAvatarShapeFivePetals, R.string.ProfileAvatarShapeEightPetals,
            0, R.string.ProfileAvatarShapeSixPointStar, 0,
            R.string.ProfileAvatarShapeSlanted, R.string.ProfileAvatarShapeTiltedOval, R.string.ProfileAvatarShapeTiltedPill,
            R.string.ProfileAvatarShapeMaterialTriangle, R.string.ProfileAvatarShapeArrow, R.string.ProfileAvatarShapeFan,
            R.string.ProfileAvatarShapeSemicircle, R.string.ProfileAvatarShapeClamshell, R.string.ProfileAvatarShapeGem,
            R.string.ProfileAvatarShapeSunny, R.string.ProfileAvatarShapeVerySunny, R.string.ProfileAvatarShapeCookie6,
            R.string.ProfileAvatarShapeCookie7, R.string.ProfileAvatarShapeCookie9, R.string.ProfileAvatarShapeCookie12,
            R.string.ProfileAvatarShapeClover4, R.string.ProfileAvatarShapeClover8, R.string.ProfileAvatarShapeBurst,
            R.string.ProfileAvatarShapeSoftBurst, R.string.ProfileAvatarShapeBoom, R.string.ProfileAvatarShapeSoftBoom,
            R.string.ProfileAvatarShapeMaterialFlower, R.string.ProfileAvatarShapeGhostish, R.string.ProfileAvatarShapeBun
    };

    private AvatarShapePicker() {}

    public static String title() {
        return LocaleController.getString(R.string.ProfileAvatarShape);
    }

    public static String name(int shape) {
        return LocaleController.getString(LABELS[AvatarShapeIds.resolve(shape)]);
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, int account, TLRPC.User user,
                                     Runnable onApplied) {
        final long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        return createStaged(context, provider, account, user, app.exteraless.premium.ProfileDesignSync.own(account).shape(), shape -> {
            if (owner <= 0 || org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() != owner
                    || app.exteraless.premium.ProfileDesignSync.own(account).shape() == shape) return;
            BuiltInFeatures.setProfileAvatarShape(shape);
            app.exteraless.premium.ProfileDesignSync.editOwn(account, owner, design -> design.withShape(shape));
            onApplied.run();
        });
    }

    public static AlertDialog createStaged(Context context, Theme.ResourcesProvider provider, int account,
                                           TLRPC.User user, int initial, java.util.function.IntConsumer onSelected) {
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        final int[] selected = {AvatarShapeIds.resolve(initial)};
        boolean shortScreen = context.getResources().getConfiguration().screenHeightDp < 420;
        int heroHeight = shortScreen ? 78 : 110;
        int avatarSize = dp(heroHeight - 24);
        FrameLayout hero = new FrameLayout(context);
        View backdrop = new View(context);
        backdrop.setBackground(ExpressiveStyle.shape(colors.hero, 22, 22));
        // AlertDialog measures the pinned header against the window, not its LayoutParams height.
        FrameLayout.LayoutParams plate = new FrameLayout.LayoutParams(-1, avatarSize);
        plate.setMargins(dp(20), dp(12), dp(20), dp(12));
        hero.addView(backdrop, plate);
        ProfileShapeAvatarView preview = new ProfileShapeAvatarView(context, selected[0], Theme.getColor(Theme.key_featuredStickers_addButton, provider));
        if (user != null && user.id == org.telegram.messenger.UserConfig.getInstance(account).getClientUserId()) {
            PublicProfileDesign own = app.exteraless.premium.ProfileDesignSync.ownSnapshot(user.id);
            if (own != null) preview.setDraftAppearance(selected[0], own.frame(), AvatarPhotoCropValues.decode(own.crop()));
        }
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        AvatarDrawable placeholder = new AvatarDrawable();
        placeholder.setBackgroundClippedByParent(true);
        if (user != null) placeholder.setInfo(account, user);
        preview.getImageReceiver().setCurrentAccount(account);
        preview.setImage(user == null ? null : ImageLocation.getForUserOrChat(account, user, ImageLocation.TYPE_SMALL),
                "100_100", placeholder, user);
        hero.addView(preview, new FrameLayout.LayoutParams(avatarSize, avatarSize, Gravity.CENTER));

        LinearLayout grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        grid.setPadding(dp(16), dp(12), dp(16), dp(12));
        int columns = context.getResources().getConfiguration().fontScale > 1.15f
                || context.getResources().getConfiguration().screenWidthDp < 360 ? 2 : 3;
        int[] ids = AvatarShapeIds.selectable();
        ShapePreview[] choices = new ShapePreview[AvatarShapeIds.SLOTS];
        for (int first = 0; first < ids.length; first += columns) {
            LinearLayout row = new LinearLayout(context);
            row.setBaselineAligned(false);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = dp(6);
            grid.addView(row, rowParams);
            for (int column = 0; column < columns; column++) {
                final int index = first + column;
                LinearLayout.LayoutParams choiceParams = new LinearLayout.LayoutParams(0, -1, 1f);
                choiceParams.setMargins(dp(3), 0, dp(3), 0);
                if (index >= ids.length) {
                    row.addView(new View(context), choiceParams);
                    continue;
                }
                final int id = ids[index];
                String label = name(id);
                ShapePreview choice = new ShapePreview(context, label, 16) {
                    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    private final Path path = new Path();

                    @Override
                    protected void drawSample(Canvas canvas, int width, int height, float selection) {
                        float size = Math.min(dp(34), width * .50f);
                        ProfileAvatarShape.write(path, id, (width - size) / 2f, dp(10), size, size, 0f, 0f);
                        paint.setColor(ExpressiveStyle.mix(colors.secondary, colors.primary, selection));
                        canvas.drawPath(path, paint);
                    }
                };
                TextView caption = ExpressiveStyle.label(context, label, 12, colors.text, false);
                caption.setGravity(Gravity.CENTER);
                caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                caption.setMinLines(2);
                caption.setPadding(dp(3), dp(48), dp(3), dp(7));
                choice.addView(caption, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
                choices[id] = choice;
                choice.setChecked(id == selected[0], false);
                choice.setOnClickListener(v -> {
                    if (id == selected[0]) return;
                    choices[selected[0]].setChecked(false, true);
                    selected[0] = id;
                    choice.setChecked(true, true);
                    preview.selectShape(id);
                });
                row.addView(choice, choiceParams);
            }
        }

        AlertDialog dialog = new AlertDialog.Builder(context, provider)
                .setTitle(title())
                .setTopView(hero)
                .setView(grid)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    onSelected.accept(selected[0]);
                })
                .create();
        dialog.setTopHeight(heroHeight);
        return dialog;
    }
}
