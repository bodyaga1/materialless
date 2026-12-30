package app.exteraless.badges;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveProfile;
import org.telegram.ui.ActionBar.Theme;

import java.util.Collections;
import java.util.List;

import static org.telegram.messenger.AndroidUtilities.dpf2;

/** Passive, account-bound profile decoration. Never intercepts the portrait, stories or gifts. */
public final class ProfileSealOrbitView extends View {
    private final long peer;
    private final View avatar;
    private final Theme.ResourcesProvider resourcesProvider;
    private final SealOrbitGeometry geometry = new SealOrbitGeometry();
    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint accent = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bitmapBounds = new RectF();
    private final Path glint = new Path();
    private final Bitmap[] art = new Bitmap[SealOrbitGeometry.MAX_SEALS];
    private List<SupporterBadge> seals = Collections.emptyList();
    private final BadgesRepository.Listener listener = this::refresh;
    private boolean active;
    private float headerTop, contentBottom, titleTop, reveal;
    private int position;
    private long frame;
    private double seconds;

    public ProfileSealOrbitView(Context context, long peer, View avatar, Theme.ResourcesProvider provider) {
        super(context);
        this.peer = peer;
        this.avatar = avatar;
        resourcesProvider = provider;
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setActive(boolean value) {
        if (active == value) return;
        active = value;
        frame = 0;
        if (value) refresh();
        invalidate();
    }

    public void setGeometry(float headerTop, float contentBottom, float titleTop, int position, float reveal) {
        this.headerTop = headerTop;
        this.contentBottom = contentBottom;
        this.titleTop = titleTop;
        this.position = position;
        this.reveal = reveal;
        if (reveal <= 0) frame = 0;
        invalidate();
    }

    private void refresh() {
        List<SupporterBadge> next = BadgesRepository.INSTANCE.orbitSealsOf(peer);
        if (!seals.equals(next)) {
            seals = next;
            for (int i = 0; i < art.length; i++) {
                art[i] = i < seals.size() ? SupporterSealDrawable.artwork(getContext(), seals.get(i).kind) : null;
            }
        }
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        BadgesRepository.INSTANCE.addListener(listener);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        BadgesRepository.INSTANCE.removeListener(listener);
        frame = 0;
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        frame = 0;
        if (visibility == VISIBLE) invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!active || reveal <= 0 || seals.isEmpty() || !isAttachedToWindow() || !isShown()
                || getWindowVisibility() != VISIBLE || !avatar.isShown() || avatar.getAlpha() <= 0
                || !BadgesRepository.INSTANCE.transferOwnershipReady()) {
            frame = 0;
            return;
        }
        float width = avatar.getWidth() * avatar.getScaleX();
        float height = avatar.getHeight() * avatar.getScaleY();
        // Stay inside the cover card and out of the side title column. The bottom
        // of a centered orbit is the top of the actual title, not a fixed screen point.
        float left = dpf2(12), right = getWidth() - dpf2(12);
        float top = headerTop + dpf2(12), bottom = Math.min(contentBottom, getHeight());
        if (position == BuiltInFeatures.AVATAR_CENTER) {
            bottom = Math.min(bottom, titleTop - dpf2(3));
        } else if (position == BuiltInFeatures.AVATAR_LEFT) {
            right = Math.min(right, ExpressiveProfile.titleStart(getWidth()) - dpf2(3));
        } else {
            left = Math.max(left, getWidth() - ExpressiveProfile.titleStart(getWidth()) + dpf2(3));
        }
        if (Math.min(width, height) < dpf2(56) || !geometry.fit(avatar.getX(), avatar.getY(), width, height,
                left, top, right, bottom, dpf2(14), dpf2(2))) {
            frame = 0;
            return;
        }
        final boolean motion = MaterialMotion.enabled();
        long now = SystemClock.uptimeMillis();
        if (motion && frame != 0) seconds = (seconds + Math.min(.05, Math.max(0, now - frame) / 1000.0)) % SealOrbitGeometry.PERIOD_SECONDS;
        frame = motion ? now : 0;
        int count = Math.min(seals.size(), art.length);
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        for (int i = 0; i < count; i++) {
            if (art[i] == null) continue;
            double p = geometry.phase(motion ? seconds : 0, i, count);
            float cx = geometry.x(p), cy = geometry.y(p);
            float radius = geometry.halfSize * geometry.depth(p);
            float alpha = reveal * avatar.getAlpha() * geometry.depth(p);
            // Fade only small decorative glows. The artwork keeps its original material palette.
            accent.setColor(Theme.getColor(Theme.key_profile_verifiedBackground, resourcesProvider));
            accent.setAlpha(Math.round(alpha * 35));
            canvas.drawCircle(cx, cy, radius * 1.08f, accent);
            image.setAlpha(Math.round(alpha * 255));
            bitmapBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
            canvas.save();
            canvas.rotate((float) Math.sin(p) * 13f, cx, cy);
            canvas.drawBitmap(art[i], null, bitmapBounds, image);
            canvas.restore();
            if (motion) {
                float shine = .3f + .7f * (.5f + .5f * (float) Math.sin(p * 2 + i));
                float x = cx + radius * .62f, y = cy - radius * .65f;
                float s = radius * .24f * shine;
                accent.setColor(0xfffaf7ed);
                accent.setAlpha(Math.round(alpha * 165 * shine));
                glint.rewind();
                glint.moveTo(x, y - s);
                glint.lineTo(x + s * .27f, y - s * .27f);
                glint.lineTo(x + s, y);
                glint.lineTo(x + s * .27f, y + s * .27f);
                glint.lineTo(x, y + s);
                glint.lineTo(x - s * .27f, y + s * .27f);
                glint.lineTo(x - s, y);
                glint.lineTo(x - s * .27f, y - s * .27f);
                glint.close();
                canvas.drawPath(glint, accent);
            }
        }
        canvas.restore();
        if (motion) postInvalidateOnAnimation();
    }
}
