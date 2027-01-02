package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.camera.InstantCameraZoomSlider;

import static org.telegram.messenger.AndroidUtilities.dp;

/** A recording-only surface. The original host owns recording, gestures and sending. */
final class RoundRecorderPanel extends FrameLayout {
    static final int HEIGHT = 140;
    private static final int OVERHANG = 76;
    static final int CAMERA_ROW = 48;
    private final Theme.ResourcesProvider colors;
    private final boolean iosStyle;
    private ZentibaRoundControls zentiba;
    private boolean resumeZentiba;
    private org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory glassFactory;
    private org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider glassColors;
    private final java.util.HashMap<View, org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable> glassViews = new java.util.HashMap<>();
    private final ChatActivityEnterView host;
    private final LinearLayout cameraRow, lockedRow, holdRow;
    private final View panelSurface;
    private final FrameLayout zoomSlot, actions, send;
    private final TextView holdTimer, lockedTimer, hint;
    private final FrameLayout pause;
    private final ImageView cameraGlyph, sendGlyph, trashGlyph, pauseGlyph, onceGlyph;
    private final LinearLayout lockHint;
    private final ImageView lockGlyph;
    private final org.telegram.ui.Stories.recorder.CaptionContainerView.PeriodDrawable onceDrawable;
    private final int surface, tonal, accent, onAccent, onSurface, strongTonal;
    private final int cameraTint;
    private ImageView switchCamera, flash, shape;
    private LinearLayout oldButtons;
    private ViewGroup.LayoutParams switchParams, flashParams, shapeParams, zoomParams;
    private Drawable switchBackground, flashBackground, shapeBackground;
    private ColorFilter switchFilter, flashFilter, shapeFilter;
    private InstantCameraZoomSlider zoom;
    private ViewGroup oldZoomParent;
    private int oldZoomIndex;
    private boolean bound;
    private int oldButtonsVisibility;
    private int bottomInset = -1;
    private int lastPauseRadius = -1;
    private int lastHintRadius = -1;
    private boolean hasState;
    private boolean lastLocked, lastOnce;
    private int lastCamera2Maximum = -1;
    private final LinearLayout camera2ZoomRow;
    private final java.util.ArrayList<TextView> camera2Stops = new java.util.ArrayList<>();
    private java.util.function.DoubleConsumer camera2ZoomAction;

    RoundRecorderPanel(Context context, Theme.ResourcesProvider colors, ChatActivityEnterView host) {
        this(context, colors, host, false);
    }

    RoundRecorderPanel(Context context, Theme.ResourcesProvider colors, ChatActivityEnterView host, boolean iosStyle) {
        super(context);
        this.iosStyle = iosStyle;
        this.colors = colors;
        this.host = host;
        setClipChildren(false);
        setClipToPadding(false);
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        // Empty areas of the recording surface cannot accidentally hit the old send button underneath.
        setClickable(true);
        onSurface = color(Theme.key_dialogTextBlack) | 0xff000000;
        surface = color(Theme.key_chat_messagePanelBackground) | 0xff000000;
        accent = color(Theme.key_chat_messagePanelSend) | 0xff000000;
        onAccent = AndroidUtilities.computePerceivedBrightness(accent) > .5f ? 0xff181820 : Color.WHITE;
        tonal = ColorUtils.blendARGB(surface, onSurface, .07f);
        strongTonal = ColorUtils.blendARGB(surface, accent, .27f);
        cameraTint = ColorUtils.calculateContrast(accent, tonal) >= 3 ? accent : onSurface;
        GradientDrawable sheet = rounded(surface, 28);
        float r = dp(28);
        sheet.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        // The lock and view-once controls previously drew outside this view's
        // real touch bounds. Give them space inside the parent; only the body
        // has an opaque background, so the visual geometry is unchanged.
        panelSurface = new View(context);
        // The iOS camera has floating controls over the blurred conversation,
        // not an opaque two-row bottom sheet.
        panelSurface.setBackground(iosStyle ? null : sheet);
        addView(panelSurface, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, HEIGHT, Gravity.BOTTOM));
        setVisibility(GONE);

        cameraRow = new LinearLayout(context);
        cameraRow.setGravity(Gravity.CENTER_VERTICAL);
        cameraRow.setClipChildren(false);
        cameraRow.setClipToPadding(false);
        addView(cameraRow, LayoutHelper.createFrame(iosStyle ? 96 : LayoutHelper.MATCH_PARENT,
                CAMERA_ROW, Gravity.TOP | Gravity.LEFT, 16, OVERHANG + 12, 16, 0));
        zoomSlot = new FrameLayout(context);
        zoomSlot.setClipChildren(false);
        zoomSlot.setClipToPadding(false);
        camera2ZoomRow = new LinearLayout(context);
        camera2ZoomRow.setGravity(Gravity.CENTER);
        camera2ZoomRow.setBackground(rounded(ColorUtils.blendARGB(surface, onSurface, .045f), 24));
        zoomSlot.addView(camera2ZoomRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 44, Gravity.CENTER));
        camera2ZoomRow.setVisibility(GONE);

        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        addView(row, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 56, Gravity.TOP, 16, OVERHANG + 72, 16, 0));
        actions = new FrameLayout(context);
        row.addView(actions, new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1));
        holdRow = new LinearLayout(context);
        holdRow.setGravity(Gravity.CENTER_VERTICAL);
        holdRow.setPadding(dp(12),0,dp(8),0);
        holdRow.setBackground(iosStyle ? glass(tonal, 26) : rounded(tonal, 24));
        actions.addView(holdRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        holdTimer = text(14, onSurface);
        holdRow.addView(holdTimer, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
        hint = text(13, cameraTint);
        hint.setText(LocaleController.getString(R.string.SlideToCancel2));
        hint.setSingleLine(true);
        hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        holdRow.addView(hint, new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1));

        lockedRow = new LinearLayout(context);
        lockedRow.setGravity(Gravity.CENTER_VERTICAL);
        actions.addView(lockedRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        trashGlyph = icon(R.drawable.msg_delete, onSurface);
        trashGlyph.setBackground(iosStyle ? glass(tonal, 28) : rounded(tonal, 21));
        trashGlyph.setContentDescription(LocaleController.getString(R.string.Cancel));
        trashGlyph.setOnClickListener(v -> host.cancelRoundRecorderPanel());
        lockedRow.addView(trashGlyph, LayoutHelper.createLinear(56, LayoutHelper.MATCH_PARENT));
        pause = new FrameLayout(context);
        pause.setBackground(iosStyle ? glass(tonal, 20) : rounded(strongTonal, 22));
        LinearLayout.LayoutParams pauseLp = new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1f);
        pauseLp.leftMargin = dp(4);
        if (iosStyle) {
            // The chat's lock becomes the floating pause button, beneath view-once.
            addView(pause, LayoutHelper.createFrame(40, 40, Gravity.TOP | Gravity.RIGHT, 0, OVERHANG + 12, 16, 0));
        } else {
            lockedRow.addView(pause, pauseLp);
        }
        LinearLayout pauseContent = new LinearLayout(context);
        pauseContent.setGravity(Gravity.CENTER);
        pauseContent.setPadding(dp(5), 0, dp(5), 0);
        pause.addView(pauseContent, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        pauseGlyph = icon(R.drawable.baseline_pause_24, onSurface);
        pauseContent.addView(pauseGlyph, LayoutHelper.createLinear(30, 30));
        lockedTimer = text(14, onSurface);
        lockedTimer.setSingleLine(true);
        lockedTimer.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (iosStyle) {
            lockedTimer.setBackground(glass(tonal, 28));
            LinearLayout.LayoutParams timerLp = new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1f);
            timerLp.leftMargin = dp(8);
            lockedRow.addView(lockedTimer, timerLp);
        } else {
            pauseContent.addView(lockedTimer, new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1));
        }
        pause.setContentDescription(LocaleController.getString(R.string.Stop));
        pause.setOnClickListener(v -> host.pauseRoundRecorderPanel());

        send = new FrameLayout(context);
        send.setBackground(rounded(accent, iosStyle ? 28 : 24));
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(dp(iosStyle ? 56 : 64), LayoutHelper.MATCH_PARENT);
        sendLp.leftMargin = dp(4);
        row.addView(send, sendLp);
        cameraGlyph = icon(R.drawable.input_video, onAccent);
        sendGlyph = icon(R.drawable.send_plane_24, onAccent);
        send.addView(cameraGlyph, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
        send.addView(sendGlyph, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
        send.setOnClickListener(v -> host.sendRoundRecorderPanel());
        send.setContentDescription(LocaleController.getString(R.string.Send));

        lockHint = new LinearLayout(context);
        lockHint.setOrientation(LinearLayout.VERTICAL);
        lockHint.setGravity(Gravity.CENTER);
        lockHint.setBackground(iosStyle ? glass(tonal, 20) : rounded(accent, 22));
        lockGlyph = icon(R.drawable.menu_unlock, iosStyle ? onSurface : onAccent);
        lockHint.addView(lockGlyph, LayoutHelper.createLinear(24, 24));
        ImageView arrow = icon(R.drawable.baseline_keyboard_arrow_up_24, iosStyle ? onSurface : onAccent);
        lockHint.addView(arrow, LayoutHelper.createLinear(24, 24));
        addView(lockHint, LayoutHelper.createFrame(40, 58, Gravity.TOP | Gravity.RIGHT, 0, OVERHANG, 16, 0));
        lockHint.setTranslationY(-dp(64));
        lockHint.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        lockHint.setOnClickListener(v -> host.lockRoundRecorderPanel());
        androidx.core.view.ViewCompat.addAccessibilityAction(holdRow,
                app.exteraless.appearance.FloatingDockConfig.tr("Зафиксировать запись", "Lock recording"),
                (v, args) -> { host.lockRoundRecorderPanel(); return true; });
        onceGlyph = new ImageView(context);
        onceGlyph.setScaleType(ImageView.ScaleType.CENTER);
        onceDrawable = new org.telegram.ui.Stories.recorder.CaptionContainerView.PeriodDrawable();
        onceDrawable.setValue(1, false, false);
        onceDrawable.updateColors(onSurface, accent, onAccent);
        onceGlyph.setImageDrawable(onceDrawable);
        onceGlyph.setBackground(iosStyle ? glass(tonal, 20) : rounded(tonal, 22));
        onceGlyph.setContentDescription(app.exteraless.appearance.FloatingDockConfig.tr("Одноразовый просмотр", "View once"));
        onceGlyph.setOnClickListener(v -> host.toggleRoundRecorderOnce());
        addView(onceGlyph, iosStyle
                ? LayoutHelper.createFrame(40, 40, Gravity.RIGHT | Gravity.TOP, 0, OVERHANG, 16, 0)
                : LayoutHelper.createFrame(40, 40, Gravity.LEFT | Gravity.TOP, 16, OVERHANG, 0, 0));
        onceGlyph.setTranslationY(-dp(40 + (iosStyle ? 0 : 8)));
        onceGlyph.setVisibility(GONE);
        MaterialMotion.applyPress(trashGlyph, .95f, 1f);
        MaterialMotion.applyPress(pause, .97f, 1f);
        MaterialMotion.applyPress(send, .95f, 1f);
        lockedRow.setAlpha(0f);
        if (iosStyle) {
            pause.setVisibility(INVISIBLE);
            pause.setAlpha(0f);
        }
        sendGlyph.setAlpha(0f);
    }

    private int color(int key) { return Theme.getColor(key, colors); }

    private GradientDrawable rounded(int fill, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        return d;
    }

    /** Translucent bordered control on Android's existing blurred camera background.
     * This is a themed approximation of UIKit glass, not a native Apple material. */
    private GradientDrawable glass(int fill, int radius) {
        GradientDrawable d = rounded(ColorUtils.setAlphaComponent(fill, 205), radius);
        d.setStroke(dp(1), ColorUtils.setAlphaComponent(onSurface, 44));
        return d;
    }

    void setGlassFactory(org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory factory,
            org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider provider) {
        if (!iosStyle || factory == null || provider == null) return;
        releaseGlassSubscriptions();
        glassFactory = factory;
        glassColors = provider;
        if (bound && zentiba == null) {
            refreshIosGlass();
            if (switchCamera != null) switchCamera.setBackground(glassFor(switchCamera, tonal, 20));
            if (flash != null) flash.setBackground(glassFor(flash, tonal, 20));
        }
    }

    private void refreshIosGlass() {
        holdRow.setBackground(glassFor(holdRow, tonal, 26));
        lockedTimer.setBackground(glassFor(lockedTimer, tonal, 28));
        trashGlyph.setBackground(glassFor(trashGlyph, tonal, 28));
        lockHint.setBackground(glassFor(lockHint, tonal, 20));
        pause.setBackground(glassFor(pause, tonal, 20));
        if (!lastOnce) onceGlyph.setBackground(glassFor(onceGlyph, tonal, 20));
    }

    private void releaseGlassSubscription(View view) {
        org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable drawable = glassViews.remove(view);
        if (glassFactory != null && drawable != null) glassFactory.unsubscribe(view, drawable);
    }

    private void releaseGlassSubscriptions() {
        if (glassFactory != null) {
            for (java.util.Map.Entry<View, org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable> entry : glassViews.entrySet()) {
                glassFactory.unsubscribe(entry.getKey(), entry.getValue());
            }
        }
        glassViews.clear();
    }

    private Drawable glassFor(View view, int fill, int radius) {
        if (glassFactory == null || glassColors == null) return glass(fill, radius);
        // Use the host's real blurred/liquid glass renderer when available;
        // on a device with blur disabled it provides its own static fallback.
        releaseGlassSubscription(view);
        org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable drawable =
                glassFactory.create(view, glassColors);
        glassViews.put(view, drawable);
        drawable.setPadding(0);
        drawable.setRadius(dp(radius));
        return drawable;
    }

    void configureZentiba(app.exteraless.camera.ZentibaRoundVisual visual, java.util.function.IntConsumer shapeAction, boolean resume) {
        if (!iosStyle) return;
        resumeZentiba = resume;
        if (zentiba == null) {
            zentiba = new ZentibaRoundControls(getContext(), colors, host, visual, shapeAction);
            addView(zentiba, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        }
    }

    private void hideLegacyIosControls() {
        cameraRow.setVisibility(GONE);
        ((View)actions.getParent()).setVisibility(GONE);
        pause.setVisibility(GONE);
        lockHint.setVisibility(GONE);
        onceGlyph.setVisibility(GONE);
        if (shape != null) shape.setVisibility(GONE);
    }

    boolean isIosStyle() { return iosStyle; }

    private ImageView icon(int resource, int tint) {
        ImageView v = new ImageView(getContext());
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setImageDrawable(new tw.nekomimi.nekogram.ui.icons.IconsResources(getResources()).getDrawable(resource));
        v.setColorFilter(tint);
        v.setPadding(dp(3), dp(3), dp(3), dp(3));
        return v;
    }

    private TextView text(int size, int tint) {
        TextView v = new TextView(getContext());
        v.setTextSize(size);
        v.setTextColor(tint);
        v.setTypeface(AndroidUtilities.bold());
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        return v;
    }

    void updateInsets(int inset, int parentPadding) {
        if (bottomInset == inset && getLayoutParams() instanceof FrameLayout.LayoutParams
                && ((FrameLayout.LayoutParams)getLayoutParams()).bottomMargin == -parentPadding) return;
        bottomInset = inset;
        if (zentiba != null) zentiba.inset(inset);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(LayoutHelper.MATCH_PARENT, dp(HEIGHT + OVERHANG) + inset, Gravity.BOTTOM);
        lp.bottomMargin = -parentPadding;
        setLayoutParams(lp);
        FrameLayout.LayoutParams surfaceLp = (FrameLayout.LayoutParams) panelSurface.getLayoutParams();
        surfaceLp.height = dp(HEIGHT) + inset;
        panelSurface.setLayoutParams(surfaceLp);
    }

    float zentibaZoomBottomLimit() {
        return zentiba == null ? 0f : zentiba.zoomBottomLimit();
    }

    /** Only the actual visible panel surface or floating controls own a new gesture. */
    boolean hitRecorderControl(float x, float y) {
        if (!bound || getVisibility() != VISIBLE) return false;
        if (zentiba != null) return zentiba.hit(x, y);
        if (iosStyle) {
            return hitVisibleControl(cameraRow, x, y)
                    || hitVisibleControl((View) actions.getParent(), x, y)
                    || hitVisibleControl(pause, x, y)
                    || hitVisibleControl(onceGlyph, x, y)
                    || hitVisibleControl(lockHint, x, y);
        }
        if (x >= 0 && x < getWidth() && y >= dp(OVERHANG) && y < getHeight()) return true;
        return hitVisibleControl(onceGlyph, x, y) || hitVisibleControl(lockHint, x, y)
                || shape != null && hitVisibleControl(shape, x, y);
    }

    private static boolean hitVisibleControl(View view, float x, float y) {
        return view.getVisibility() == VISIBLE && view.getAlpha() > .02f
                && x >= view.getX() && x < view.getX() + view.getWidth()
                && y >= view.getY() && y < view.getY() + view.getHeight();
    }

    void resumeZentibaIfFrozen() {
        if (zentiba != null) zentiba.resumeIfFrozen();
    }

    void freezeInteractions() {
        // Never allow a late tap on the outgoing recording UI to send/cancel a preview.
        if (zentiba != null) zentiba.freeze();
        trashGlyph.setEnabled(false);
        pause.setEnabled(false);
        send.setEnabled(false);
        onceGlyph.setEnabled(false);
        if (shape != null) shape.setEnabled(false);
        lockHint.setEnabled(false);
        camera2ZoomRow.setEnabled(false);
        for (TextView stop : camera2Stops) stop.setEnabled(false);
    }

    void setZoomControlsVisible(boolean visible) {
        zoomSlot.setVisibility(iosStyle ? GONE : visible ? VISIBLE : INVISIBLE);
    }

    boolean isBound() { return bound; }

    void bind(LinearLayout controls, ImageView camera, ImageView flash, ImageView shape, InstantCameraZoomSlider slider) {
        if (bound) return;
        bound = true;
        hasState = false;
        if (iosStyle) {
            lastOnce = false;
            refreshIosGlass();
        }
        oldButtons = controls;
        oldButtonsVisibility = controls.getVisibility();
        switchCamera = camera;
        this.flash = flash;
        this.shape = shape;
        shapeParams = shape.getLayoutParams();
        shapeBackground = shape.getBackground();
        shapeFilter = shape.getColorFilter();
        controls.removeView(shape);
        // Keep the zoom row full width. The shape occupies the spare floating slot beside view-once.
        addView(shape, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.TOP, 64, OVERHANG - 52, 0, 0));
        shape.setBackground(rounded(tonal, 24));
        shape.setColorFilter(cameraTint);
        if (iosStyle) shape.setVisibility(GONE);
        switchParams = camera.getLayoutParams();
        flashParams = flash.getLayoutParams();
        switchBackground = camera.getBackground();
        flashBackground = flash.getBackground();
        switchFilter = camera.getColorFilter();
        flashFilter = flash.getColorFilter();
        controls.removeView(camera);
        controls.removeView(flash);
        cameraRow.addView(camera, LayoutHelper.createLinear(iosStyle ? 40 : 48, iosStyle ? 40 : 48));
        LinearLayout.LayoutParams zoomLp = new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1);
        zoomLp.setMargins(dp(8),0,dp(8),0);
        cameraRow.addView(zoomSlot, zoomLp);
        if (iosStyle) {
            zoomSlot.setVisibility(GONE);
            LinearLayout.LayoutParams flashLp = new LinearLayout.LayoutParams(dp(40), dp(40));
            flashLp.leftMargin = dp(8);
            cameraRow.addView(flash, flashLp);
            camera.setBackground(glassFor(camera, tonal, 20));
            flash.setBackground(glassFor(flash, tonal, 20));
        } else {
            cameraRow.addView(flash, LayoutHelper.createLinear(48, 48));
            camera.setBackground(rounded(tonal, 18));
            flash.setBackground(rounded(tonal, 18));
        }
        camera.setColorFilter(cameraTint);
        flash.setColorFilter(cameraTint);
        zoom = slider;
        if (zoom != null) {
            oldZoomParent = (ViewGroup) zoom.getParent();
            oldZoomIndex = oldZoomParent.indexOfChild(zoom);
            zoomParams = zoom.getLayoutParams();
            oldZoomParent.removeView(zoom);
            zoomSlot.addView(zoom, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 100, Gravity.CENTER));
            zoom.setEmbeddedRecorderPanel(true);
            zoom.setPlateStyle(true, ColorUtils.blendARGB(surface, onSurface, .045f), accent, onAccent);
        }
        camera2ZoomRow.setVisibility(!iosStyle && zoom == null ? VISIBLE : GONE);
        if (zentiba != null) {
            releaseGlassSubscriptions();
            hideLegacyIosControls();
            oldButtons.setVisibility(INVISIBLE);
            cameraRow.removeView(camera);
            cameraRow.removeView(flash);
            zentiba.bind(flash, camera, (view, radius) -> glassFor(view, tonal, radius), resumeZentiba);
        }
    }

    void unbind() {
        if (!bound) return;
        bound = false;
        if (zentiba != null) zentiba.unbind();
        releaseGlassSubscriptions();
        setVisibility(GONE);
        cameraRow.removeView(switchCamera);
        cameraRow.removeView(flash);
        oldButtons.setVisibility(oldButtonsVisibility);
        cameraRow.removeView(zoomSlot);
        oldButtons.addView(switchCamera, 0, switchParams);
        oldButtons.addView(flash, 1, flashParams);
        removeView(shape);
        oldButtons.addView(shape, 2, shapeParams);
        shape.setBackground(shapeBackground);
        shape.setColorFilter(shapeFilter);
        shape.setEnabled(true);
        shape = null;
        switchCamera.setBackground(switchBackground);
        flash.setBackground(flashBackground);
        switchCamera.setColorFilter(switchFilter);
        flash.setColorFilter(flashFilter);
        if (zoom != null) {
            zoomSlot.removeView(zoom);
            oldZoomParent.addView(zoom, Math.min(oldZoomIndex, oldZoomParent.getChildCount()), zoomParams);
            zoom.setEmbeddedRecorderPanel(false);
            zoom.setPlateStyle(false, 0, 0, 0);
        }
        hasState = false;
    }

    /** All positions are fixed through the actual native lock animation. */
    void update(float alpha) {
        if (zentiba != null) {
            setAlpha(alpha);
            zentiba.update();
            return;
        }
        boolean locked = host.isRecordLocked();
        float t = MaterialMotion.enabled() ? host.roundRecorderLockProgress() : (locked ? 1f : 0f);
        t = Math.max(0f, Math.min(1f, t));
        setAlpha(alpha);
        lockHint.setEnabled(!locked);
        onceGlyph.setEnabled(locked);
        if (shape != null) shape.setEnabled(true);
        camera2ZoomRow.setEnabled(true);
        for (TextView stop : camera2Stops) stop.setEnabled(true);
        lockedRow.setAlpha(t);
        lockedRow.setTranslationX(dp(6) * (1f - t));
        holdRow.setAlpha(1f-t);
        holdRow.setTranslationX(-dp(6) * t);
        cameraGlyph.setAlpha(1f-t);
        cameraGlyph.setScaleX(1f-.15f*t);
        cameraGlyph.setScaleY(1f-.15f*t);
        sendGlyph.setAlpha(t);
        sendGlyph.setScaleX(.85f+.15f*t);
        sendGlyph.setScaleY(.85f+.15f*t);
        lockHint.setAlpha(1f-t);
        lockHint.setTranslationY(iosStyle ? -dp(64) * (1f - t) - dp(7) * host.roundRecorderDragProgress()
                : -dp(64) - dp(7) * host.roundRecorderDragProgress());
        lockHint.setVisibility(t >= .999f ? INVISIBLE : VISIBLE);

        int radius = 22 - Math.round(t*5f);
        if (!iosStyle && radius != lastPauseRadius) {
            ((GradientDrawable)send.getBackground()).setCornerRadius(dp(24f - t * 5f));
            lastPauseRadius = radius;
            ((GradientDrawable)pause.getBackground()).setCornerRadius(dp(radius));
        }
        int hintRadius = 24 - Math.round(t*8f);
        if(!iosStyle && hintRadius != lastHintRadius) {
            lastHintRadius = hintRadius;
            ((GradientDrawable)holdRow.getBackground()).setCornerRadius(dp(hintRadius));
        }
        if (!hasState || locked != lastLocked) {
            hasState = true;
            lastLocked = locked;
            lockedRow.setVisibility(locked ? VISIBLE : INVISIBLE);
            lockedRow.setImportantForAccessibility(locked ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            holdRow.setImportantForAccessibility(locked ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            send.setEnabled(locked);
            send.setImportantForAccessibility(locked ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
            trashGlyph.setEnabled(locked);
            pause.setEnabled(locked);
        }
        holdRow.setVisibility(t >= .999f && locked ? INVISIBLE : VISIBLE);
        long ms = Math.max(0, host.roundRecorderElapsed());
        String time = "● " + host.roundRecorderTimerText(ms);
        if (!time.contentEquals(holdTimer.getText())) {
            android.text.SpannableString styled = new android.text.SpannableString(time);
            styled.setSpan(new android.text.style.ForegroundColorSpan(0xffe6a3a3),0,1,0);
            holdTimer.setText(styled);
            lockedTimer.setText(styled);
        }
        trashGlyph.setEnabled(locked && host.canCancelRoundRecorderPanel());
        send.setEnabled(locked && host.canSendRoundRecorderPanel());
        if (pause.isEnabled() != host.canPauseRoundRecorderPanel()) pause.setEnabled(host.canPauseRoundRecorderPanel());
        if (iosStyle) {
            pause.setVisibility(t > .08f ? VISIBLE : INVISIBLE);
            pause.setScaleX(.7f + .3f * t);
            pause.setScaleY(.7f + .3f * t);
            pause.setAlpha(t * (pause.isEnabled() ? 1f : .45f));
        } else {
            pause.setAlpha(pause.isEnabled() ? 1f : .45f);
        }
        boolean once = host.canUseRoundRecorderOnce();
        onceGlyph.setVisibility(locked && once && t > .9f ? VISIBLE : GONE);
        if (lastOnce != host.isVoiceOnce() || !hasState) {
            lastOnce = host.isVoiceOnce();
            if (iosStyle && lastOnce) releaseGlassSubscription(onceGlyph);
            onceGlyph.setBackground(iosStyle
                    ? lastOnce ? rounded(accent, 20) : glassFor(onceGlyph, tonal, 20)
                    : rounded(lastOnce ? accent : tonal, 22));
            onceDrawable.updateColors(lastOnce ? onAccent : onSurface, accent, onAccent);
            onceDrawable.setValue(1, lastOnce, MaterialMotion.enabled());
        }
    }

    void updateCamera2Zoom(float maxRatio, float currentRatio, java.util.function.DoubleConsumer action) {
        if (iosStyle || zoom != null || !bound || !Float.isFinite(maxRatio) || maxRatio < 1f) return;
        camera2ZoomAction = action;
        int maximum = Math.round(maxRatio * 100f);
        if (maximum != lastCamera2Maximum) {
            lastCamera2Maximum = maximum;
            camera2ZoomRow.removeAllViews();
            camera2Stops.clear();
            for(float ratio : new float[]{1f, 2f, 3f, 6f}) {
                if(ratio > maxRatio+.001f) continue;
                TextView stop = text(13,cameraTint);
                stop.setText((int)ratio + "×");
                stop.setTag(ratio);
                stop.setOnClickListener(v -> {
                    if (camera2ZoomAction != null) camera2ZoomAction.accept(ratio);
                });
                camera2ZoomRow.addView(stop, new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1f));
                camera2Stops.add(stop);
            }
        }
        TextView selected = null;
        float best = Float.MAX_VALUE;
        for(TextView stop : camera2Stops) {
            float distance = Math.abs((Float)stop.getTag()-currentRatio);
            if(distance < best) { best=distance; selected=stop; }
        }
        for(TextView stop : camera2Stops) {
            boolean active=stop==selected;
            if(stop.isSelected()!=active || stop.getBackground()==null) {
                stop.setSelected(active);
                stop.setBackground(rounded(active?accent:Color.TRANSPARENT,22));
                stop.setTextColor(active?onAccent:cameraTint);
            }
        }
    }
}
