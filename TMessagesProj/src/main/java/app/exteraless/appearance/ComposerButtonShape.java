package app.exteraless.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.features.AvatarShapeIds;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.AvatarShapePicker;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.ProfileAvatarShape;

/** One shape for send, voice and round video. Touch bounds and recording geometry stay native. */
public final class ComposerButtonShape {
    private ComposerButtonShape() {}

    public static int active() {
        return BuiltInFeatures.redesignsEnabled() ? BuiltInFeatures.composerButtonShape() : 0;
    }

    public static int active(Theme.ResourcesProvider provider) {
        return BuiltInFeatures.redesignsEnabled()
                ? Theme.getLocalChatAppearance(provider).composerShape(BuiltInFeatures.composerButtonShape()) : 0;
    }

    public static String title() {
        return LocaleController.getString(R.string.ComposerButtonShape);
    }

    public static String name(int id) {
        return id == 0 ? LocaleController.getString(R.string.ComposerButtonShapeDefault) : AvatarShapePicker.name(id);
    }

    /** Returns false for the default or a wide price/count surface. Reuse caller's path. */
    public static boolean write(Path path, int shape, RectF bounds, float collapse) {
        if (shape == 0 || !AvatarShapeIds.composerAvailable(shape)
                || bounds.width() <= 0 || Math.abs(bounds.width() - bounds.height()) > 1f) return false;
        // A little circle interpolation softens the deeper contours at 38–46dp.
        ProfileAvatarShape.write(path, shape, bounds.left, bounds.top, bounds.width(), bounds.height(),
                0f, .20f + .80f * collapse);
        return true;
    }

    public static void draw(Canvas canvas, Path path, int shape, RectF bounds, float radius, Paint paint) {
        if (write(path, shape, bounds, 0f)) canvas.drawPath(path, paint);
        else canvas.drawRoundRect(bounds, radius, radius, paint);
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, Runnable onApplied) {
        return createStaged(context, provider, BuiltInFeatures.composerButtonShape(), shape -> {
            if (BuiltInFeatures.composerButtonShape() == shape) return;
            BuiltInFeatures.setComposerButtonShape(shape);
            onApplied.run();
        });
    }

    public static AlertDialog createStaged(Context context, Theme.ResourcesProvider provider,
                                           int initial, java.util.function.IntConsumer onSelected) {
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        int[] selected = {AvatarShapeIds.composerAvailable(initial) ? initial : 0};
        int[] ids = AvatarShapeIds.composerSelectable();
        ShapePreview[] choices = new ShapePreview[AvatarShapeIds.SLOTS];
        LinearLayout grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        grid.setPadding(dp(16), dp(12), dp(16), dp(12));
        View preview = new View(context) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF bounds = new RectF();
            private final Path path = new Path();
            private final Drawable[] icons = {
                    context.getResources().getDrawable(R.drawable.send_plane_24).mutate(),
                    context.getResources().getDrawable(R.drawable.input_mic).mutate(),
                    context.getResources().getDrawable(R.drawable.input_video).mutate()
            };

            @Override
            protected void onDraw(Canvas canvas) {
                float size = Math.min(BuiltInFeatures.inputPlate() ? dp(46) : dp(38), getWidth() / 4f);
                float spacing = size + dp(12);
                int accent = Theme.getColor(Theme.key_chat_messagePanelSend, provider);
                paint.setColor(accent);
                for (int i = 0; i < icons.length; i++) {
                    float x = getWidth() / 2f + (i - 1) * spacing;
                    float y = getHeight() / 2f;
                    bounds.set(x - size / 2f, y - size / 2f, x + size / 2f, y + size / 2f);
                    ComposerButtonShape.draw(canvas, path, selected[0], bounds, size / 2f, paint);
                    Drawable icon = icons[i];
                    icon.setTint(BuiltInFeatures.inputPlate() ? InputPlate.onAccentColor(accent) : 0xffffffff);
                    int half = dp(12);
                    icon.setBounds(Math.round(x) - half, Math.round(y) - half, Math.round(x) + half, Math.round(y) + half);
                    icon.draw(canvas);
                }
            }
        };
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        preview.setBackground(ExpressiveStyle.shape(colors.surface, 22, 22));
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, dp(76));
        previewParams.bottomMargin = dp(12);
        grid.addView(preview, previewParams);
        int columns = context.getResources().getConfiguration().fontScale > 1.15f
                || context.getResources().getConfiguration().screenWidthDp < 360 ? 2 : 3;
        for (int first = 0; first < ids.length; first += columns) {
            LinearLayout row = new LinearLayout(context);
            row.setBaselineAligned(false);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = dp(6);
            grid.addView(row, rowParams);
            for (int column = 0; column < columns; column++) {
                int index = first + column;
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
                params.setMargins(dp(3), 0, dp(3), 0);
                if (index >= ids.length) {
                    row.addView(new View(context), params);
                    continue;
                }
                int id = ids[index];
                String label = name(id);
                ShapePreview choice = new ShapePreview(context, label, 16) {
                    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    private final Path path = new Path();
                    private final RectF bounds = new RectF();
                    private final Drawable icon = context.getResources().getDrawable(R.drawable.send_plane_24).mutate();

                    @Override
                    protected void drawSample(Canvas canvas, int width, int height, float selection) {
                        float size = Math.min(dp(46), width * .7f);
                        bounds.set((width - size) / 2f, dp(8), (width + size) / 2f, dp(8) + size);
                        int accent = Theme.getColor(Theme.key_chat_messagePanelSend, provider);
                        paint.setColor(accent);
                        ComposerButtonShape.draw(canvas, path, id, bounds, size / 2f, paint);
                        icon.setTint(BuiltInFeatures.inputPlate() ? InputPlate.onAccentColor(accent) : 0xffffffff);
                        int half = dp(11);
                        icon.setBounds(Math.round(bounds.centerX()) - half, Math.round(bounds.centerY()) - half,
                                Math.round(bounds.centerX()) + half, Math.round(bounds.centerY()) + half);
                        icon.draw(canvas);
                    }
                };
                TextView caption = ExpressiveStyle.label(context, label, 12, colors.text, false);
                caption.setGravity(Gravity.CENTER);
                caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                caption.setMinLines(2);
                caption.setPadding(dp(3), dp(56), dp(3), dp(7));
                choice.addView(caption, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
                choices[id] = choice;
                choice.setChecked(id == selected[0], false);
                choice.setOnClickListener(v -> {
                    if (id == selected[0]) return;
                    choices[selected[0]].setChecked(false, true);
                    selected[0] = id;
                    choice.setChecked(true, true);
                    preview.invalidate();
                });
                row.addView(choice, params);
            }
        }
        return new AlertDialog.Builder(context, provider)
                .setTitle(title())
                .setView(grid)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    onSelected.accept(selected[0]);
                }).create();
    }
}
