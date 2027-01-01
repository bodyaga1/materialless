package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.ActionBar.Theme.multAlpha;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

import xyz.nextalone.nagram.NaConfig;

public class ProfileMusicView extends View {

    private final Theme.ResourcesProvider resourcesProvider;
    private final PorterDuffColorFilter filterColorWhite = new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
    private final PorterDuffColorFilter filterColorBlack = new PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN);

    private Text author, title;
    private boolean hasTitle;
    private ProfileMusicView trailingView;
    private ProfileMusicView leadingView;
    private app.exteraless.settingslist.ExpressiveStyle material;

    public void setMaterialStyle(app.exteraless.settingslist.ExpressiveStyle colors) {
        material = colors;
        if (trailingView != null) trailingView.setMaterialStyle(colors);
        checkTextColor();
        requestLayout();
    }

    protected boolean isMaterial() { return material != null; }

    private boolean reserveLevel;

    public void setLevelVisible(boolean visible) {
        if (reserveLevel == visible) return;
        reserveLevel = visible;
        if (trailingView != null) trailingView.setLevelVisible(visible);
        invalidate();
    }

    /** The rating has its own touch target after the last visible pill. */
    public float levelLeft(int width) {
        float space = Math.max(0, width - dp(64) - dp(48));
        ProfileMusicView first = firstVisiblePill(), last = lastVisiblePill();
        if (last == null) return (width - dp(44)) / 2f;
        boolean both = first != last;
        float gap = Math.min(dp(6), space);
        float total = last.getPillWidth(both ? Math.max(0, (space - gap) / 2f) : space);
        if (both) total += gap + first.getPillWidth(Math.max(0, space - total - gap));
        float left = (width - dp(48) + total) / 2f + dp(4);
        return LocaleController.isRTL ? width - left - dp(44) : left;
    }

    // All possible pills share the same profile/blur animation state; at most two are visible.
    public void setTrailingView(ProfileMusicView view) {
        trailingView = view;
        view.leadingView = this;
        invalidate();
        view.invalidate();
    }

    private final Paint iconPaint = new Paint();
    private final Paint arrowPaint = new Paint();
    private final Path arrowPath = new Path();
    private final Drawable icon;

    private final RectF rect = new RectF();

    public void getButtonBoundsOnScreen(RectF bounds) {
        int[] location = new int[2];
        getLocationOnScreen(location);
        bounds.set(rect);
        bounds.offset(location[0], location[1]);
    }

    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();

    private final ButtonBounce bounce = new ButtonBounce(this);
    private final app.exteraless.appearance.PressMorph.Progress pressMorph =
            new app.exteraless.appearance.PressMorph.Progress(this, this::invalidate);

    private void setPillPressed(boolean pressed) {
        setPillPressed(pressed, true);
    }

    private void setPillPressed(boolean pressed, boolean pulseShortRelease) {
        bounce.setPressed(pressed);
        if (isMaterial()) pressMorph.setPressed(pressed, pulseShortRelease);
        else pressMorph.reset();
    }

    public ProfileMusicView(Context context, Theme.ResourcesProvider resourcesProvider) {
        this(context, resourcesProvider, R.drawable.files_music);
    }

    public ProfileMusicView(Context context, Theme.ResourcesProvider resourcesProvider, int iconRes) {
        super(context);
        this.resourcesProvider = resourcesProvider;

        icon = context.getResources().getDrawable(iconRes).mutate();

        arrowPaint.setStyle(Paint.Style.STROKE);
        arrowPaint.setStrokeCap(Paint.Cap.ROUND);
        arrowPaint.setStrokeJoin(Paint.Join.ROUND);
        arrowPath.moveTo(0, -dpf2(3.33f));
        arrowPath.lineTo(dpf2(3.16f), 0);
        arrowPath.lineTo(0, dpf2(3.33f));

        setColor(null);
        setText("Author", " - Title");
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(
                MeasureSpec.getSize(widthMeasureSpec),
                MeasureSpec.EXACTLY
            ),
            MeasureSpec.makeMeasureSpec(
                dp(isMaterial() ? 48 : 37),
                MeasureSpec.EXACTLY
            )
        );
    }

    protected int textColor = Color.WHITE;
    protected boolean hasProfileColor;
    private float parentExpanded;
    private int buttonColor;
    private boolean hasColorById;
    private RadialGradient radialGradient;
    private float radialGradientWidth;
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();

    public void setColor(MessagesController.PeerColor peerColor) {
        hasProfileColor = peerColor != null;
        if (trailingView != null) trailingView.setColor(peerColor);
        invalidate();
    }

    // Same color as ProfileActionsView buttons.
    public void setButtonColor(int color, boolean hasColorById) {
        if (trailingView != null) trailingView.setButtonColor(color, hasColorById);
        if (buttonColor == color && this.hasColorById == hasColorById) return;
        buttonColor = color;
        this.hasColorById = hasColorById;
        radialGradient = null;
        backgroundPaint.setColor(color);
        checkTextColor();
    }

    private boolean isButtonColorLight() {
        return AndroidUtilities.computePerceivedBrightness(buttonColor) > 0.72f;
    }

    private void checkTextColor() {
        if (isMaterial()) {
            textColor = material.text;
            icon.setColorFilter(textColor, PorterDuff.Mode.SRC_IN);
            arrowPaint.setColor(material.secondary);
            invalidate();
            return;
        }
        final boolean useBlackText = parentExpanded < 0.8f && isButtonColorLight();
        textColor = useBlackText ? Color.BLACK : Color.WHITE;
        icon.setColorFilter(useBlackText ? filterColorBlack : filterColorWhite);
        iconPaint.setColor(textColor);
        arrowPaint.setColor(Theme.multAlpha(textColor, 0.85f));
        invalidate();
    }

    public void setParentExpanded(float expanded) {
        if (trailingView != null) trailingView.setParentExpanded(expanded);
        if (parentExpanded != expanded) {
            parentExpanded = expanded;
            checkTextColor();
            invalidate();
        }
    }



    public void setMusicDocument(TLRPC.Document document) {
        CharSequence author = getAuthor(document);
        CharSequence title = getTitle(document);
        if (TextUtils.isEmpty(author)) {
            if (TextUtils.isEmpty(title)) {
                author = getString(R.string.AudioUnknownArtist);
                title = " - " + getString(R.string.AudioUnknownTitle);
            } else {
                author = "";
            }
        } else if (!TextUtils.isEmpty(title)) {
            title = " - " + title;
        } else {
            title = "";
        }
        setText(author, title);
    }

    public static CharSequence getTitle(TLRPC.Document document) {
        if (document == null) {
            return null;
        }
        for (int a = 0; a < document.attributes.size(); a++) {
            TLRPC.DocumentAttribute attribute = document.attributes.get(a);
            if (attribute instanceof TLRPC.TL_documentAttributeAudio) {
                String title = attribute.title;
                if (title == null || title.length() == 0) {
                    title = FileLoader.getDocumentFileName(document);
                }
                return title;
            }
        }
        String fileName = FileLoader.getDocumentFileName(document);
        if (!TextUtils.isEmpty(fileName)) {
            return fileName;
        }
//        return getString(R.string.AudioUnknownTitle);
        return null;
    }

    public static CharSequence getAuthor(TLRPC.Document document) {
        if (document == null) {
            return null;
        }
        for (int a = 0; a < document.attributes.size(); a++) {
            TLRPC.DocumentAttribute attribute = document.attributes.get(a);
            if (attribute instanceof TLRPC.TL_documentAttributeAudio) {
                if (!attribute.voice) {
                    return attribute.performer;
                }
            }
        }
        return null;
    }

    public void setText(CharSequence author, CharSequence title) {
        this.author = new Text(author, isMaterial() ? 13 : 11, AndroidUtilities.bold());
        this.title = new Text(title, isMaterial() ? 13 : 11);
        hasTitle = !TextUtils.isEmpty(title);

        setContentDescription(getString(R.string.AccDescrProfileMusic) + " " + author + " — " + title);
    }

    /** The pill's glass, like the action buttons'; without it the pill is filled with their color. */
    @Nullable
    private BlurredBackgroundDrawable glass;
    private float glassRadius;

    /** The pill on glass, see {@link ProfileButtonsGlass#actionsFactory}. */
    public void setGlassFactory(@Nullable BlurredBackgroundDrawableViewFactory factory) {
        if (trailingView != null) trailingView.setGlassFactory(factory);
        glass = factory != null ? factory.create(this, ProfileButtonsGlass.NO_COLORS) : null;
        glassRadius = 0;
        invalidate();
    }

    private float currentHeight;

    @Override
    public void setAlpha(float alpha) {
        super.setAlpha(alpha);
        if (trailingView != null) trailingView.setAlpha(alpha);
    }

    protected boolean isOnProfilePhoto() {
        return parentExpanded >= 0.8f;
    }

    public void updatePosition(float y, float newHeight) {
        if (trailingView != null) trailingView.updatePosition(y, newHeight);
        currentHeight = newHeight;
        setTranslationY(y - dp(isMaterial() ? 4 : 12));
        invalidate();
    }

    private boolean longPressed, ownsTouch;
    private float downX, downY;
    private final Runnable longPressRunnable = () -> {
        if (bounce.isPressed()) {
            longPressed = true;
            bounce.setPressed(false);
            performLongClick();
        }
    };

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        final float alpha = Utilities.clamp01(currentHeight / dp(21));
        if (alpha <= 0 || getAlpha() <= 0 || getVisibility() != VISIBLE) {
            bounce.setPressed(false);
            pressMorph.reset();
            removeCallbacks(longPressRunnable);
            ownsTouch = false;
            return false;
        }
        boolean inside = isMaterial() ? event.getX() >= rect.left && event.getX() <= rect.right
                && event.getY() >= 0 && event.getY() <= getHeight() : rect.contains(event.getX(), event.getY());
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            longPressed = false;
            ownsTouch = inside;
            downX = event.getX();
            downY = event.getY();
            setPillPressed(inside);
            if (inside && isLongClickable()) {
                postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
            }
            return ownsTouch;
        }
        if (!ownsTouch) return false;
        if (action == MotionEvent.ACTION_MOVE && (bounce.isPressed() || longPressed)) {
            int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (!inside || Math.hypot(event.getX() - downX, event.getY() - downY) > slop) {
                setPillPressed(false, false);
                removeCallbacks(longPressRunnable);
            }
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            setPillPressed(false, false);
            removeCallbacks(longPressRunnable);
        } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            removeCallbacks(longPressRunnable);
            final boolean click = action == MotionEvent.ACTION_UP && inside && bounce.isPressed() && !longPressed;
            if (click) performClick();
            setPillPressed(false, click);
            ownsTouch = false;
        }
        return true;
    }

    protected float getContentWidth(float maxWidth) {
        final float textWidth = Math.max(0, maxWidth - dp(16) - dp(16.6f) - dp(8));
        this.author.ellipsize(hasTitle ? textWidth / 2f : textWidth);
        this.title.ellipsize(Math.max(0, textWidth - this.author.getWidth()));
        return dp(16.6f) + this.author.getWidth() + this.title.getWidth() + dp(8);
    }

    protected void drawContent(Canvas canvas, float alpha) {
        final float cy = getHeight() / 2f;

        final int iconSz = dp(13);
        icon.setBounds(0, (int) cy - iconSz / 2, iconSz, (int) cy + iconSz / 2);
        icon.draw(canvas);

        canvas.translate(dp(16.6f), 0);
        this.author.draw(canvas, 0, cy, textColor, alpha);
        canvas.translate(this.author.getWidth(), 0);
        this.title.draw(canvas, 0, cy, textColor, 0.85f * alpha);
        canvas.translate(this.title.getWidth(), 0);

        arrowPaint.setStrokeWidth(dpf2(1.16f));
        canvas.translate(dpf2(4.8f), cy);
        canvas.drawPath(arrowPath, arrowPaint);
    }

    private ProfileMusicView firstVisiblePill() {
        ProfileMusicView root = this;
        while (root.leadingView != null) root = root.leadingView;
        for (ProfileMusicView v = root; v != null; v = v.trailingView) {
            if (v.getVisibility() == VISIBLE) return v;
        }
        return null;
    }

    private ProfileMusicView lastVisiblePill() {
        ProfileMusicView root = this;
        while (root.trailingView != null) root = root.trailingView;
        for (ProfileMusicView v = root; v != null; v = v.leadingView) {
            if (v.getVisibility() == VISIBLE) return v;
        }
        return null;
    }

    private float getPillWidth(float maxWidth) {
        return Math.min(Math.max(0, maxWidth), dp(16) + getContentWidth(maxWidth));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (this.author == null || this.title == null) return;

        final float alpha = Utilities.clamp01((currentHeight) / dp(21));
        final float scale = isMaterial() ? 1f : bounce.getScale(0.02f);
        if (alpha <= 0) {
            if (glass != null) {
                glass.setAlpha(0);
            }
            return;
        }

        final int padding = dp(isMaterial() ? 32 : 12);
        final int rowWidth = getWidth() - (isMaterial() && reserveLevel ? dp(48) : 0);
        final int maxWidth = Math.max(0, rowWidth - padding * 2);

        float containerWidth;
        float left;
        ProfileMusicView leading = firstVisiblePill(), trailing = lastVisiblePill();
        final boolean both = leading != null && trailing != null && leading != trailing;
        // The resolver enforces two visible slots. During a transient rebind, never
        // let a third retained child paint or hit-test on top of either slot.
        if (both && this != leading && this != trailing) {
            rect.setEmpty();
            if (glass != null) glass.setAlpha(0);
            return;
        }
        if (both) {
            // Reserve the trailing wallet or showcase before allocating room to the song.
            float gap = Math.min(dp(6), maxWidth);
            float trailingWidth = trailing.getPillWidth(Math.max(0, (maxWidth - gap) / 2f));
            float leadingWidth = leading.getPillWidth(Math.max(0, maxWidth - trailingWidth - gap));
            left = (rowWidth - leadingWidth - gap - trailingWidth) / 2f;
            containerWidth = this == trailing ? trailingWidth : leadingWidth;
            if (this == trailing) left += leadingWidth + gap;
        } else {
            containerWidth = getPillWidth(maxWidth);
            left = (rowWidth - containerWidth) / 2f;
        }

        if (isMaterial()) {
            if (LocaleController.isRTL) left = getWidth() - left - containerWidth;
            float extra = Math.max(0f, Math.min(dp(16), maxWidth - containerWidth));
            if (both || reserveLevel) extra = 0;
            rect.set(left - extra / 2f, dp(6), left + containerWidth + extra / 2f, getHeight() - dp(6));
        } else {
            rect.set(left, dp(10), left + containerWidth, dp(10) + dp(17) * alpha);
        }
        canvas.save();
        canvas.scale(scale, scale, rect.centerX(), getHeight() / 2f);

        final float corner = isMaterial() ? app.exteraless.appearance.PressMorph.radius(rect.height() / 2f, dp(9), pressMorph.value())
                : rect.height() / 2f;
        if (isMaterial()) {
            backgroundPaint.setColor(app.exteraless.settingslist.ExpressiveStyle.mix(material.surface, material.primary, .075f));
            backgroundPaint.setAlpha(Math.round(255 * alpha));
            canvas.drawRoundRect(rect, corner, corner, backgroundPaint);
        } else if (glass != null) {
            final float radius = rect.height() / 2f;
            if (glassRadius != radius) {
                glassRadius = radius;
                glass.setRadius(radius);
            }
            glass.setBounds((int) rect.left, (int) rect.top, (int) Math.ceil(rect.right), (int) Math.ceil(rect.bottom));
            glass.setAlpha((int) (0xFF * alpha));
            glass.draw(canvas);
        } else {
            final float bgAlpha = hasColorById ? 0.1f : 1f;
            backgroundPaint.setShadowLayer(0, 0, 0, 0);
            int wasAlpha = backgroundPaint.getAlpha();
            backgroundPaint.setAlpha((int) (wasAlpha * alpha * bgAlpha));
            canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, backgroundPaint);
            backgroundPaint.setAlpha(wasAlpha);
            if (hasColorById && buttonColor != 0) {
                if (radialGradient == null || radialGradientWidth != rect.width()) {
                    radialGradientWidth = rect.width();
                    radialGradient = new RadialGradient(
                        rect.width() / 2f, dp(17) / 2f, rect.width() * 0.65f,
                        Theme.multAlpha(buttonColor, 0.8f), buttonColor,
                        Shader.TileMode.CLAMP
                    );
                    shaderPaint.setShader(radialGradient);
                }
                matrix.setTranslate(rect.left, rect.top);
                radialGradient.setLocalMatrix(matrix);
                shaderPaint.setAlpha((int) (0xFF * alpha));
                canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, shaderPaint);
            }
        }

        clipPath.rewind();
        clipPath.addRoundRect(rect, corner, corner, Path.Direction.CW);

        canvas.save();
        canvas.clipPath(clipPath);
        canvas.translate(left + dp(8), 0);
        drawContent(canvas, alpha);

        canvas.restore();

        canvas.restore();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(longPressRunnable);
        ownsTouch = false;
        bounce.setPressed(false);
        pressMorph.reset();
        super.onDetachedFromWindow();
    }
}
