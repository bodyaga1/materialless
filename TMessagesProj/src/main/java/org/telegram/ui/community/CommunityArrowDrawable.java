package org.telegram.ui.community;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.view.Gravity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.messenger.utils.DrawableUtils;
import org.telegram.ui.ActionBar.Theme;
import android.content.res.Resources;

import app.exteraless.appearance.ChatCardStyle;
import app.exteraless.icons.BaseIconPacks;
import app.exteraless.icons.IconPackManager;
import app.exteraless.settingslist.ExpressiveSettings;
import tw.nekomimi.nekogram.ui.icons.IconsResources;

public class CommunityArrowDrawable extends Drawable {
    private Drawable arrowDrawable;
    private int lastColor;
    private boolean lastColorSet;
    private long iconGeneration = -1;
    private int iconPack = -1;
    private boolean drawCircle;
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Path badgeShape;
    private Drawable muteDrawable;
    private int badgeInk;
    private boolean badgeInkSet;

    public CommunityArrowDrawable() {
        refreshIcons(false);
    }

    private void refreshIcons(boolean muted) {
        final long generation = IconPackManager.getInstance().getCacheGeneration();
        final int pack = BaseIconPacks.getSelected();
        if (arrowDrawable != null && generation == iconGeneration && pack == iconPack && (!muted || muteDrawable != null)) return;
        final Resources resources = ApplicationLoader.applicationContext.getResources();
        final IconsResources icons = resources instanceof IconsResources ? (IconsResources) resources : new IconsResources(resources);
        arrowDrawable = icons.getDrawable(R.drawable.settings_arrow).mutate();
        muteDrawable = muted ? icons.getDrawable(R.drawable.list_mute).mutate() : null;
        iconGeneration = generation;
        iconPack = pack;
        lastColorSet = false;
        badgeInkSet = false;
        arrowDrawable.setAlpha(alpha);
        if (muteDrawable != null) muteDrawable.setAlpha(alpha);
    }

    private void tintArrow(int color) {
        if (!lastColorSet || lastColor != color) {
            lastColorSet = true;
            lastColor = color;
            arrowDrawable.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        }
    }

    public CommunityArrowDrawable withCircle() {
        drawCircle = true;
        return this;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final float cx = getBounds().exactCenterX();
        final float cy = getBounds().exactCenterY();

        final int bgColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        final int iconColor = Theme.getColor(Theme.key_windowBackgroundWhite);

        refreshIcons(false);
        tintArrow(iconColor);


        canvas.drawCircle(cx, cy, dp(46 / 6f), Theme.fillingPaint(ColorUtils.setAlphaComponent(iconColor, alpha)));

        canvas.drawCircle(cx, cy, dp(40 / 6f), Theme.fillingPaint(ColorUtils.setAlphaComponent(bgColor, alpha)));
        DrawableUtils.setBounds(arrowDrawable, cx, cy, Gravity.CENTER);
        canvas.save();
        canvas.translate(0, dp(0.66f));
        canvas.rotate(90, cx, cy);
        DrawableUtils.drawWithScale(canvas, arrowDrawable, 0.8f);
        canvas.restore();
    }

    /** The dialog-list affordance, using a cookie silhouette and a single optional mute glyph. */
    public void drawDialogBadge(Canvas canvas, float x, float y, boolean onLeft, boolean muted,
                                int surface, Theme.ResourcesProvider provider) {
        final int fill = ColorUtils.setAlphaComponent(Theme.getColor(muted
                ? Theme.key_chats_unreadCounterMuted : Theme.key_chats_unreadCounter, provider), 255);
        final int ink = ChatCardStyle.pinnedBadgeInk(fill, provider);
        if (badgeShape == null) {
            badgeShape = new Path();
            ExpressiveSettings.cookie(badgeShape, 0, 0, dpf2(9.5f), 6, .091f);
        }
        refreshIcons(muted);
        tintArrow(ink);
        if (muteDrawable != null && (!badgeInkSet || badgeInk != ink)) {
            badgeInkSet = true;
            badgeInk = ink;
            muteDrawable.setColorFilter(ink, PorterDuff.Mode.SRC_IN);
        }
        // Extend the badge toward the middle of the avatar, never toward the dialog text.
        final float direction = onLeft ? 1f : -1f;
        canvas.save();
        canvas.translate(x + (muted ? direction * dp(6) : 0), y);
        badgePaint.setColor(ColorUtils.setAlphaComponent(surface, alpha));
        if (muted) {
            canvas.drawRoundRect(-dpf2(15.5f), -dpf2(9.5f), dpf2(15.5f), dpf2(9.5f), dp(6), dp(6), badgePaint);
            badgePaint.setColor(ColorUtils.setAlphaComponent(fill, alpha));
            canvas.drawRoundRect(-dp(14), -dp(8), dp(14), dp(8), dp(5), dp(5), badgePaint);
        } else {
            canvas.drawPath(badgeShape, badgePaint);
            canvas.scale(.84f, .84f);
            badgePaint.setColor(ColorUtils.setAlphaComponent(fill, alpha));
            canvas.drawPath(badgeShape, badgePaint);
        }
        canvas.restore();
        // Preserve the resource-pack arrow and mute glyph; this is still the avatar's existing hit target.
        final int radius = dp(6);
        arrowDrawable.setBounds(Math.round(x - radius), Math.round(y - radius),
                Math.round(x + radius), Math.round(y + radius));
        canvas.save();
        canvas.rotate(90, x, y);
        arrowDrawable.draw(canvas);
        canvas.restore();
        if (muted && muteDrawable != null) {
            final float muteX = x + direction * dp(12);
            muteDrawable.setBounds(Math.round(muteX - radius), Math.round(y - radius),
                    Math.round(muteX + radius), Math.round(y + radius));
            muteDrawable.draw(canvas);
        }
    }

    @Override
    public int getIntrinsicWidth() {
        return dp(40 / 3f);
    }

    @Override
    public int getIntrinsicHeight() {
        return dp(40 / 3f);
    }

    private int alpha = 255;

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        arrowDrawable.setAlpha(alpha);
        if (muteDrawable != null) muteDrawable.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {

    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
