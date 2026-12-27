package org.telegram.ui.Stars;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.ui.Stars.StarsController.findAttribute;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.ButtonBounce;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.ProfileActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public class ProfileGiftsView extends View implements NotificationCenter.NotificationCenterDelegate {

    private final int currentAccount;
    private final long dialogId;
    private final View avatarContainer;
    private final ProfileActivity.AvatarImageView avatarImage;
    private final Theme.ResourcesProvider resourcesProvider;

    private boolean active = true;
    private app.exteraless.settingslist.ExpressiveProfile material;
    private final Paint shelfPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float rowBottom;
    private int headerBottom;
    private boolean photo;
    private boolean orbitEnabled;
    private long orbitFrame;
    private float orbitTime;
    private boolean dragging;
    private int orbitPointer = -1;
    private float touchX, touchY, giftOffsetX, giftOffsetY;
    private VelocityTracker orbitVelocity;

    private boolean materialPortraitOnRight;

    public void setMaterialProfile(app.exteraless.settingslist.ExpressiveProfile profile, int position) {
        boolean orbit = position == app.exteraless.features.BuiltInFeatures.AVATAR_CENTER;
        boolean right = position == app.exteraless.features.BuiltInFeatures.AVATAR_RIGHT;
        if (material == profile && orbitEnabled == orbit && materialPortraitOnRight == right) return;
        if (orbitEnabled && !orbit) {
            finishOrbitTouch(false, false);
            orbitFrame = 0;
        }
        material = profile;
        orbitEnabled = orbit;
        materialPortraitOnRight = right;
        // Orbiting gifts stay tappable over the portrait; the side shelf remains below the header controls.
        setTranslationZ(orbit ? dp(1) : 0f);
        invalidate();
    }

    public void setMaterialRow(int bar, float bottom, boolean onPhoto) {
        if (headerBottom == bar && rowBottom == bottom && photo == onPhoto) return;
        headerBottom = bar;
        rowBottom = bottom;
        photo = onPhoto;
        invalidate();
    }
    public void setActive(boolean f) {
        this.active = f;
        if (!f && orbitEnabled) finishOrbitTouch(false, false);
        invalidate();
    }

    public ProfileGiftsView(Context context, int currentAccount, long dialogId, @NonNull View avatarContainer, ProfileActivity.AvatarImageView avatarImage, Theme.ResourcesProvider resourcesProvider) {
        super(context);

        this.currentAccount = currentAccount;
        this.dialogId = dialogId;

        this.avatarContainer = avatarContainer;
        this.avatarImage = avatarImage;

        this.resourcesProvider = resourcesProvider;
    }

    public float expandProgress, collapseProgress;
    public boolean isOpening;

    public void setExpandProgress(float progress) {
        if (this.expandProgress != progress) {
            this.expandProgress = progress;
            invalidate();
        }
    }

    public void setCollapseProgress(float progress, boolean isOpening) {
        this.isOpening = isOpening;
        float newProgress = Utilities.clamp01((progress - 0.3f) / 0.7f);
        if (this.collapseProgress != newProgress) {
            this.collapseProgress = newProgress;
            invalidate();
        }
    }

    private float actionBarProgress;

    public void setActionBarActionMode(float progress) {
//        if (Theme.isCurrentThemeDark()) {
//            return;
//        }
        actionBarProgress = progress;
        invalidate();
    }


    private float left, right, cy;
    private float expandY, maxExpandY;
    private final AnimatedFloat rightAnimated = new AnimatedFloat(this, 0, 350, CubicBezierInterpolator.EASE_OUT_QUINT);

    public void setBounds(float left, float right, float cy, boolean animated, int maxExpandY) {
        boolean changed = Math.abs(left - this.left) > 0.1f || Math.abs(right - this.right) > 0.1f || Math.abs(cy - this.cy) > 0.1f;
        this.left = left;
        this.right = right;
        if (!animated) {
            this.rightAnimated.set(this.right, true);
        }
        this.cy = cy;
        this.maxExpandY = maxExpandY + cy;
        if (changed) {
            invalidate();
        }
    }

    public void setExpandCoords(float y) {
        this.expandY = y;
        invalidate();
    }

    private float progressToInsets = 1f;

    public void setProgressToStoriesInsets(float progressToInsets) {
        if (this.progressToInsets == progressToInsets) {
            return;
        }
        this.progressToInsets = progressToInsets;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();

        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.starUserGiftsLoaded);

        for (Gift gift : gifts) {
            gift.emojiDrawable.addView(this);
        }

        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        finishOrbitTouch(false, false);
        orbitFrame = 0;

        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.starUserGiftsLoaded);

        for (Gift gift : gifts) {
            gift.emojiDrawable.removeView(this);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.starUserGiftsLoaded) {
            if ((long) args[0] == dialogId) {
                update();
            }
        }
    }

    public final class Gift {

        public final long id;
        public final TLRPC.Document document;
        public final long documentId;
        public final int color;
        public final String slug;
        private StarsReactionsSheet.Particles particles;

        public int position = -1;
        private ProfileGiftOrbit.Body orbit = new ProfileGiftOrbit.Body();

        public Gift(TL_stars.TL_starGiftUnique gift) {
            id = gift.id;
            document = gift.getDocument();
            documentId = document == null ? 0 : document.id;
            final TL_stars.starGiftAttributeBackdrop backdrop = findAttribute(gift.attributes, TL_stars.starGiftAttributeBackdrop.class);
            color = backdrop != null ? backdrop.center_color | 0xFF000000 : 0xff9d8ac7;
            slug = gift.slug;
            initParticles();
        }

        public Gift(TLRPC.TL_emojiStatusCollectible status) {
            id = status.collectible_id;
            document = null;
            documentId = status.document_id;
            color = status.center_color | 0xFF000000;
            slug = status.slug;
            initParticles();
        }

        private void initParticles() {
            particles = new StarsReactionsSheet.Particles(StarsReactionsSheet.Particles.TYPE_RADIAL, 6);
            final float gsz = dp(36);
            particles.bounds.set(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f);
        }

        public boolean equals(Gift b) {
            return b != null && b.id == id;
        }

        public RadialGradient gradient;
        public final Matrix gradientMatrix = new Matrix();
        public Paint gradientPaint;
        public AnimatedEmojiDrawable emojiDrawable;
        public AnimatedFloat animatedFloat;

        public final RectF bounds = new RectF();
        public ButtonBounce bounce = new ButtonBounce(ProfileGiftsView.this);

        public void copy(Gift b) {
            gradient = b.gradient;
            emojiDrawable = b.emojiDrawable;
            gradientPaint = b.gradientPaint;
            animatedFloat = b.animatedFloat;
            particles = b.particles;
            position = b.position;
            orbit = b.orbit;
            bounce = b.bounce;
        }

        public void draw(
                Canvas canvas,
                float cx, float cy,
                float ascale, float rotate,
                float alpha,
                float gradientAlpha
        ) {
            if (alpha <= 0.0f) return;
            final float gsz = dp(45);
            bounds.set(cx - gsz / 2, cy - gsz / 2, cx + gsz / 2, cy + gsz / 2);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(rotate);
            final float scale = ascale * giftPressScale(this);
            canvas.scale(scale, scale);
            particles.process();
            particles.draw(canvas, color, alpha);
            if (gradientPaint != null) {
                gradientPaint.setAlpha((int) (0xFF * alpha * gradientAlpha * .54f));
                canvas.drawRect(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f, gradientPaint);
            }
            if (emojiDrawable != null) {
                final int sz = dp(24);
                emojiDrawable.setBounds(-sz / 2, -sz / 2, sz / 2, sz / 2);
                emojiDrawable.setAlpha((int) (0xFF * alpha));
                emojiDrawable.draw(canvas);
            }
            canvas.restore();
        }
    }

    private StarsController.GiftsList list;

    public final ArrayList<Gift> oldGifts = new ArrayList<>();
    public final ArrayList<Gift> gifts = new ArrayList<>();
    public final HashSet<Long> giftIds = new HashSet<>();
    public int maxCount;

    public void update() {
        if (!MessagesController.getInstance(currentAccount).enableGiftsInProfile) {
            return;
        }

        maxCount = MessagesController.getInstance(currentAccount).stargiftsPinnedToTopLimit;
        oldGifts.clear();
        oldGifts.addAll(gifts);
        gifts.clear();
        giftIds.clear();

        final TLRPC.EmojiStatus emojiStatus;
        if (dialogId >= 0) {
            final TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(dialogId);
            emojiStatus = user == null ? null : user.emoji_status;
        } else {
            final TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-dialogId);
            emojiStatus = chat == null ? null : chat.emoji_status;
        }
        if (emojiStatus instanceof TLRPC.TL_emojiStatusCollectible) {
            giftIds.add(((TLRPC.TL_emojiStatusCollectible) emojiStatus).collectible_id);
        }
        list = StarsController.getInstance(currentAccount).getProfileGiftsList(dialogId);
        if (list != null) {
            for (int i = 0; i < list.gifts.size(); i++) {
                final TL_stars.SavedStarGift savedGift = list.gifts.get(i);
                if (!savedGift.unsaved && savedGift.pinned_to_top && savedGift.gift instanceof TL_stars.TL_starGiftUnique) {
                    final Gift gift = new Gift((TL_stars.TL_starGiftUnique) savedGift.gift);
                    if (!giftIds.contains(gift.id)) {
                        gifts.add(gift);
                        giftIds.add(gift.id);
                    }
                }
            }
        }

        boolean changed = false;
        if (gifts.size() != oldGifts.size()) {
            changed = true;
        } else for (int i = 0; i < gifts.size(); i++) {
            if (!gifts.get(i).equals(oldGifts.get(i))) {
                changed = true;
                break;
            }
        }

        for (int i = 0; i < gifts.size(); i++) {
            final Gift g = gifts.get(i);
            Gift oldGift = null;
            for (int j = 0; j < oldGifts.size(); ++j) {
                if (oldGifts.get(j).id == g.id) {
                    oldGift = oldGifts.get(j);
                    break;
                }
            }

            if (oldGift != null) {
                g.copy(oldGift);
                if (pressedGift == oldGift) pressedGift = g;
            } else {
                g.gradient = new RadialGradient(0, 0, dp(22.5f), new int[]{g.color, Theme.multAlpha(g.color, 0.0f)}, new float[]{0, 1}, Shader.TileMode.CLAMP);
                g.gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.gradientPaint.setShader(g.gradient);
                if (g.document != null) {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, g.document);
                } else {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, g.documentId);
                }
                g.animatedFloat = new AnimatedFloat(this, 0, 320, null);
                g.animatedFloat.force(0.0f);
                if (isAttachedToWindow()) {
                    g.emojiDrawable.addView(this);
                }
            }
        }

        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < maxCount; i++) {
            positions.add(i);
        }

        for (int i = 0; i < oldGifts.size(); i++) {
            final Gift g = oldGifts.get(i);
            Gift newGift = null;
            for (int j = 0; j < gifts.size(); ++j) {
                if (gifts.get(j).id == g.id) {
                    newGift = gifts.get(j);
                    break;
                }
            }
            if (newGift == null) {
                if (orbitEnabled && pressedGift == g) finishOrbitTouch(false, false);
                g.emojiDrawable.removeView(this);
                g.emojiDrawable = null;
                g.gradient = null;
            } else {
                positions.remove((Object) g.position);
            }
        }

        if (!positions.isEmpty()) {
            BagRandomizer<Integer> bagRandomizer = new BagRandomizer<>(positions);
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift g = gifts.get(i);
                if (g.position == -1) {
                    g.position = bagRandomizer.next();
                }
            }
        }

        if (changed && material != null) requestLayout();
        if (changed)
            invalidate();
    }

    private boolean rowVisible() {
        return !photo && expandProgress < 1 && actionBarProgress < 1 && collapseProgress > 0
                && rowBottom - headerBottom >= dp(112);
    }

    private void drawMaterialRow(Canvas canvas) {
        if (!rowVisible()) return;
        final int width = getWidth();
        final int count = gifts.size();
        final float available = app.exteraless.settingslist.ExpressiveProfile.titleWidth(width);
        final float step = Math.min(dp(40), available / count);
        final float start = app.exteraless.settingslist.ExpressiveProfile.titleStart(width);
        final float cy = rowBottom - dp(22);
        final float visibility = Utilities.clamp01((rowBottom - headerBottom - dp(112)) / dp(22))
                * (1f - expandProgress) * (1f - actionBarProgress);
        final boolean animate = app.exteraless.appearance.MaterialMotion.enabled();
        final float radius = Math.min(dp(18), (step - dp(2)) / 2f);
        if (radius <= 0) return;
        for (int i = 0; i < count; i++) {
            Gift gift = gifts.get(i);
            float cx = start + (i + .5f) * step;
            if (materialPortraitOnRight) cx = width - cx;
            float alpha = visibility * gift.animatedFloat.set(1f, !animate);
            shelfPaint.setColor(Theme.multAlpha(material.colors.surface, .52f * alpha));
            canvas.drawCircle(cx, cy, radius * giftPressScale(gift), shelfPaint);
            gift.draw(canvas, cx, cy, Math.min(1f, radius / dp(15)), 0, alpha, .35f);
            gift.bounds.set(cx - step / 2f, cy - dp(20), cx + step / 2f, cy + dp(20));
        }
    }

    private final TimeInterpolator giftCollapseXInterpolator = new DecelerateInterpolator();
    private final TimeInterpolator giftCollapseYInterpolator = new LinearInterpolator();

    private void drawMaterialOrbit(Canvas canvas) {
        if (!active || !rowVisible() || avatarContainer.getWidth() == 0) {
            orbitFrame = 0;
            return;
        }
        long now = SystemClock.uptimeMillis();
        float elapsed = orbitFrame == 0 ? 0f : Math.min(.032f, (now - orbitFrame) / 1000f);
        orbitFrame = now;
        boolean motion = app.exteraless.appearance.MaterialMotion.enabled();
        if (motion) orbitTime += elapsed;
        float size = avatarContainer.getWidth() * avatarContainer.getScaleX();
        float cx = avatarContainer.getX() + size / 2f;
        float cy = avatarContainer.getY() + size / 2f;
        float rx = Math.min(size * 1.15f, getWidth() * .42f);
        float ry = size * .62f;
        float top = headerBottom + dp(3);
        float bottom = Math.min(getHeight(), rowBottom + dp(70));
        ProfileGiftOrbit.Body held = pressedGift == null ? null : pressedGift.orbit;
        int count = gifts.size();
        for (int i = 0; i < count; i++) {
            ProfileGiftOrbit.Body body = gifts.get(i).orbit;
            body.radius = dp(18 + i % 3 * 2);
            if (body != held) {
                double phase = orbitTime * .68 + (i + .5) * 2 * Math.PI / count;
                body.advance(cx + rx * (float) Math.cos(phase), cy + ry * (float) Math.sin(phase), elapsed);
            }
        }
        for (int i = 0; i < count; i++) {
            ProfileGiftOrbit.Body first = gifts.get(i).orbit;
            for (int j = i + 1; j < count; j++) {
                ProfileGiftOrbit.collide(first, gifts.get(j).orbit, held);
            }
        }
        final float alpha = collapseProgress * (1f - expandProgress) * (1f - actionBarProgress);
        canvas.save();
        canvas.clipRect(0, top, getWidth(), bottom);
        boolean moving = motion || dragging;
        for (Gift gift : gifts) {
            gift.orbit.contain(getWidth(), top, bottom);
            moving |= Math.abs(gift.orbit.vx) + Math.abs(gift.orbit.vy) > dp(2);
            if (gift != pressedGift) drawOrbitGift(canvas, gift, alpha, motion);
        }
        if (pressedGift != null) drawOrbitGift(canvas, pressedGift, alpha, motion);
        canvas.restore();
        if (moving) postInvalidateOnAnimation();
    }

    private void drawOrbitGift(Canvas canvas, Gift gift, float alpha, boolean animate) {
        ProfileGiftOrbit.Body body = gift.orbit;
        float visibility = alpha * gift.animatedFloat.set(1f, !animate);
        float colorMix = gift == pressedGift && dragging ? .72f : .52f;
        int surface = app.exteraless.settingslist.ExpressiveStyle.mix(material.colors.hero, gift.color, colorMix);
        shelfPaint.setColor(Theme.multAlpha(surface, .52f * visibility));
        canvas.drawCircle(body.x, body.y, body.radius * giftPressScale(gift), shelfPaint);
        gift.draw(canvas, body.x, body.y, body.radius / dpf2(18), 0, visibility, .35f);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (gifts.isEmpty() || expandProgress >= 1.0f || collapseProgress <= 0f) return;
        if (material != null) {
            if (orbitEnabled) drawMaterialOrbit(canvas);
            else drawMaterialRow(canvas);
            return;
        }

        final float realX = avatarContainer.getX();
        final float realY = avatarContainer.getY();
        final float realW = (avatarContainer.getWidth()) * avatarContainer.getScaleX();
        final float realH = (avatarContainer.getHeight()) * avatarContainer.getScaleY();

        final float sz = dpf2(96);
        final float ax = Math.min(realX, (getWidth() - sz) / 2f);
        final float ay = Math.max(realY, (maxExpandY - sz) / 2f);
        final float aw = Math.max(realW, sz);
        final float ah = Math.max(realH, sz);


        canvas.save();
        canvas.clipRect(0, 0, getWidth(), expandY);

        final float acx = ax + aw / 2.0f;
        final float acy = ay + ah / 2.0f;

        final float realCX = realX + realW / 2.0f;
        final float realCY = realY + realH / 2.0f;

        float expandScale = expandY / maxExpandY;
        float closedAlpha = Utilities.clamp01((expandY - (AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight())) / dp(50));

        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            final float enter = gift.animatedFloat.set(1.0f);
            float scale = lerp(0.5f, 1.0f, enter);
            final float alpha = enter * (1.0f - expandProgress) * (1.0f - actionBarProgress) * (closedAlpha);

            float gx, gy;
            float delayValue;

            switch (gift.position) {
                case 0: // left
                    gx = acx / 2f - (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 1: // top left
                    gx = acx * 2f / 3f - (dp(6) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0;
                    break;
                case 2: // bottom left
                    gx = acx * 2f / 3f - (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0.9f;
                    break;
                case 3: // right
                    gx = acx * 1.5f + (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 4: // top right
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0.9f;
                    break;
                default: // bottom right
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0;
                    break;
            }

            final float collapseProgressWithEnter;
            if (isOpening || enter >= 1f) {
                collapseProgressWithEnter = collapseProgress;
            } else {
                collapseProgressWithEnter = Math.min(enter, collapseProgress);
            }

            final float delayFraction = 0.2f;
            final float maxDelayFraction = 1.6f * delayFraction;
            final float intervalFraction = 1f - maxDelayFraction;

            float delay = delayValue * delayFraction;
            float collapse = collapseProgressWithEnter >= 1f - delay ? 1f
                    : Utilities.clamp01((collapseProgressWithEnter - maxDelayFraction + delay) / intervalFraction);
            if (collapse < 1f) {
                gx = AndroidUtilities.lerp(realCX, gx, giftCollapseXInterpolator.getInterpolation(collapse));
                gy = AndroidUtilities.lerp(realCY, gy, giftCollapseYInterpolator.getInterpolation(collapse));
                scale = AndroidUtilities.lerp(scale / 2f, scale, collapse);
            }

            gift.draw(canvas, gx, gy, scale, 0, alpha, 1f);
        }

        canvas.restore();
    }

    public Gift getGiftUnder(float x, float y) {
        if (material != null && (!rowVisible() || getAlpha() <= 0 || rowBottom - headerBottom <= dp(112))) return null;
        for (int i = 0; i < gifts.size(); ++i) {
            if (gifts.get(i).bounds.contains(x, y))
                return gifts.get(i);
        }
        return null;
    }

    private Gift pressedGift;

    public boolean hasActiveGiftTouch() {
        return pressedGift != null;
    }

    private float giftPressScale(Gift gift) {
        return 1f + .30f * gift.bounce.isPressedProgress();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (orbitEnabled) return onOrbitTouch(event);
        if (!active) return false;
        final Gift hit = getGiftUnder(event.getX(), event.getY());
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            pressedGift = hit;
            if (pressedGift != null) {
                pressedGift.bounce.setPressed(true);
            }
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (pressedGift != hit && pressedGift != null) {
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        } else if (event.getAction() == MotionEvent.ACTION_UP) {
            if (pressedGift != null) {
                if (pressedGift == hit) onGiftClick(pressedGift);
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        } else if (event.getAction() == MotionEvent.ACTION_CANCEL) {
            if (pressedGift != null) {
                pressedGift.bounce.setPressed(false);
                pressedGift = null;
            }
        }
        return pressedGift != null;
    }

    private boolean onOrbitTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!active || !rowVisible() || orbitFrame == 0 || getAlpha() <= .5f) return false;
            touchX = event.getX();
            touchY = event.getY();
            for (int i = gifts.size() - 1; i >= 0; i--) {
                Gift gift = gifts.get(i);
                ProfileGiftOrbit.Body body = gift.orbit;
                float dx = touchX - body.x, dy = touchY - body.y;
                if (body.placed && dx * dx + dy * dy <= body.radius * body.radius) {
                    pressedGift = gift;
                    gift.bounce.setPressed(true);
                    orbitPointer = event.getPointerId(0);
                    giftOffsetX = body.x - touchX;
                    giftOffsetY = body.y - touchY;
                    body.vx = body.vy = 0;
                    orbitVelocity = VelocityTracker.obtain();
                    orbitVelocity.addMovement(event);
                    getParent().requestDisallowInterceptTouchEvent(true);
                    invalidate();
                    return true;
                }
            }
            return false;
        }
        if (pressedGift == null || orbitPointer < 0) return false;
        if (action == MotionEvent.ACTION_CANCEL) {
            finishOrbitTouch(false, false);
            return true;
        }
        orbitVelocity.addMovement(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
                && event.getPointerId(event.getActionIndex()) == orbitPointer) {
            finishOrbitTouch(true, true);
        } else if (action == MotionEvent.ACTION_MOVE) {
            int pointer = event.findPointerIndex(orbitPointer);
            if (pointer < 0) return true;
            float x = event.getX(pointer), y = event.getY(pointer);
            float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            dragging |= Math.abs(x - touchX) > slop || Math.abs(y - touchY) > slop;
            if (dragging) {
                orbitVelocity.computeCurrentVelocity(1000, dp(1150));
                ProfileGiftOrbit.Body body = pressedGift.orbit;
                body.x = x + giftOffsetX;
                body.y = y + giftOffsetY;
                body.vx = orbitVelocity.getXVelocity(orbitPointer);
                body.vy = orbitVelocity.getYVelocity(orbitPointer);
                invalidate();
            }
        }
        return true;
    }

    private void finishOrbitTouch(boolean release, boolean click) {
        if (orbitVelocity != null) {
            if (release && dragging && pressedGift != null) {
                orbitVelocity.computeCurrentVelocity(1000, dp(1150));
                pressedGift.orbit.vx = orbitVelocity.getXVelocity(orbitPointer);
                pressedGift.orbit.vy = orbitVelocity.getYVelocity(orbitPointer);
            }
            orbitVelocity.recycle();
            orbitVelocity = null;
        }
        if (pressedGift != null) {
            Gift gift = pressedGift;
            pressedGift = null;
            gift.bounce.setPressed(false);
            if (click && !dragging) onGiftClick(gift);
        }
        if (orbitPointer >= 0 && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        orbitPointer = -1;
        dragging = false;
        invalidate();
    }

    public void onGiftClick(Gift gift) {
        Browser.openUrl(getContext(), "https://t.me/nft/" + gift.slug);
    }
}
