package org.telegram.ui.Components;

import android.app.Activity;
import android.content.Context;
import android.graphics.Paint;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.VideoEditedInfo;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Stories.recorder.FlashViews;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

/** UI contract of the round-video camera view used by chats and story replies. */
public abstract class InstantCameraViewBase extends FrameLayout {

    /** Host of the round-video camera. */
    public interface Delegate {

        View getFragmentView();
        void sendMedia(MediaController.PhotoEntry entry, VideoEditedInfo videoEditedInfo, boolean notify, int scheduleDate, int scheduleRepeatPeriod, boolean b1, long stars);
        Activity getParentActivity();
        int getClassGuid();
        long getDialogId();

        default boolean allowsLongRoundRecording() { return false; }

        default void sendLongRoundMedia(java.io.File file, VideoEditedInfo info,
                app.exteraless.camera.LongRoundConfig.Session config, boolean notify,
                int scheduleDate, int scheduleRepeatPeriod, int ttl, long effectId, long stars) {
            // Only a chat with the dedicated multi-part send path can enable the mode.
        }

        default boolean isSecretChat() {
            return false;
        }

        default boolean isInScheduleMode() {
            return false;
        }
    }

    /** Receives camera visibility changes used by ChatActivity animations. */
    public interface AnimationCallback {
        void onAnimation(boolean open, boolean fromPaused);
    }

    /** Receives normalized trim changes initiated by the camera ring. */
    public interface TrimCallback {
        void onTrimChanged(float start, float end);
    }

    /** Receives recording UI ticks synchronized with camera preview frames. */
    public interface RecordingUiFrameCallback {
        void onActiveChanged(boolean active);
        void onFrame(long durationMs);
    }

    private AnimationCallback animationCallback;
    private TrimCallback trimCallback;
    private RecordingUiFrameCallback recordingUiFrameCallback;
    private boolean recordingUiFrameClockActive;
    private ChatActivityEnterView recorderHost;
    private Theme.ResourcesProvider recorderColors;
    private BlurredBackgroundDrawableViewFactory recorderGlassFactory;
    private BlurredBackgroundColorProvider recorderGlassColors;
    private boolean recorderOldClipChildren;
    private RoundRecorderPanel recorderPanel;
    private android.widget.LinearLayout recorderCameraButtons;
    private android.widget.ImageView recorderSwitch, recorderFlash;
    protected FlashViews.ImageViewInvertable recorderShape;
    private android.animation.ValueAnimator recorderShapeAnimator;
    protected float[] recorderShapeMorph;
    private app.exteraless.camera.InstantCameraZoomSlider recorderZoom;
    private int recorderBottomInset;
    private boolean recorderPanelActive;
    private boolean recorderPanelSession;
    private boolean recorderIosStyle;
    protected final app.exteraless.camera.ZentibaRoundVisual zentibaVisual = new app.exteraless.camera.ZentibaRoundVisual();
    private boolean zentibaPresentedBefore;
    private int zentibaChosenShape;
    private final int[] zentibaLocation = new int[2], zentibaOrigin = new int[2];

    /** Animate the real camera immediately; do not restart the entry when its
     * first frame arrives or synchronously read back the GPU texture. */
    protected final float zentibaOriginTranslationX() {
        // On the first use the camera is added immediately before showCamera;
        // the already-laid-out parent is the fallback until its first measure.
        View bounds = getMeasuredWidth() > 0 || !(getParent() instanceof View)
                ? this : (View)getParent();
        float width = Math.max(bounds.getMeasuredWidth(), bounds.getWidth());
        if (recorderHost != null && recorderHost.roundRecorderOriginOnScreen(zentibaOrigin)) {
            bounds.getLocationOnScreen(zentibaLocation);
            return zentibaOrigin[0] - zentibaLocation[0] - width/2f;
        }
        float fallback = Math.max(0, width/2f - org.telegram.messenger.AndroidUtilities.dp(28));
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -fallback : fallback;
    }

    protected final float zentibaOriginTranslationY() {
        View bounds = getMeasuredHeight() > 0 || !(getParent() instanceof View)
                ? this : (View)getParent();
        float height = Math.max(bounds.getMeasuredHeight(), bounds.getHeight());
        if (recorderHost != null && recorderHost.roundRecorderOriginOnScreen(zentibaOrigin)) {
            bounds.getLocationOnScreen(zentibaLocation);
            float center = (height - bounds.getPaddingBottom())/2f;
            float previewOffset = recorderPanelPreviewOffset(getCameraContainer().getMeasuredHeight());
            return zentibaOrigin[1] - zentibaLocation[1] - center - previewOffset;
        }
        return height/2f;
    }

    private ZentibaZoomDial zentibaZoomDial;
    protected final void updateZentibaZoom(float min,float max,float ratio,java.util.function.DoubleConsumer action) {
        if (recorderCameraClosing || !recorderIosStyle || !recorderPanelActive || max <= min || recorderPanel == null || recorderPanel.getHeight() == 0) {
            hideZentibaZoom();return;
        }
        if (zentibaZoomDial == null) {
            zentibaZoomDial = new ZentibaZoomDial(getContext());
            addView(zentibaZoomDial, LayoutHelper.createFrame(190, 64, android.view.Gravity.TOP | android.view.Gravity.LEFT));
        }
        if (zentibaZoomDial.getVisibility()!=VISIBLE) zentibaZoomDial.setVisibility(VISIBLE);
        RectF r = getCameraRect();getLocationOnScreen(zentibaLocation);r.offset(-zentibaLocation[0],-zentibaLocation[1]);
        zentibaZoomDial.setTranslationX(r.centerX()-zentibaZoomDial.getLayoutParams().width/2f);
        double[] shape=zentibaVisual.motion.at(app.exteraless.camera.ZentibaRoundVisual.now());
        float radius=Math.min(r.width(),r.height())/2;
        float y=r.centerY()+(float)(radius*app.exteraless.camera.ZentibaRoundGeometry.fit(shape)
                *app.exteraless.camera.ZentibaRoundGeometry.edge(shape,0))
                + org.telegram.messenger.AndroidUtilities.dp(9);
        float limit = recorderPanel.getY() + recorderPanel.zentibaZoomBottomLimit()
                - zentibaZoomDial.getLayoutParams().height;
        if (limit < 0f || r.top < 0f || r.height() <= 0f) {hideZentibaZoom();return;}
        zentibaZoomDial.setTranslationY(Math.min(y, limit));
        if (indexOfChild(zentibaZoomDial) != getChildCount() - 1) zentibaZoomDial.bringToFront();
        zentibaZoomDial.setAlpha(recorderCameraButtons.getAlpha());
        zentibaZoomDial.update(min,max,ratio,shape,radius, action);
    }

    private void hideZentibaZoom(){cancelZentibaZoomTouch();if (zentibaZoomDial != null) zentibaZoomDial.setVisibility(GONE);}

    private boolean recorderIosPanelPresented, zentibaZoomTouchActive;
    private long recorderLastFlipTime;
    private boolean recorderCameraClosing, recorderPanelTouchActive;
    private long recorderPanelWaitingSince;
    private android.animation.ValueAnimator recorderPanelExit;
    private boolean recorderNativeChromeSuppressed;
    private final android.view.ViewTreeObserver.OnPreDrawListener recorderPanelPreDraw = this::syncRecorderPanel;

    /** One opt-in snapshot per recording: never change the gesture target halfway through. */
    protected final void snapshotRecorderPanel() {
        recorderPanelSession = app.exteraless.features.BuiltInFeatures.roundRecorderPanel();
        recorderIosStyle = recorderPanelSession && app.exteraless.features.BuiltInFeatures.roundRecorderStyle()
                == app.exteraless.camera.RoundRecorderStyle.IOS;
        recorderLastFlipTime = 0;
        recorderIosPanelPresented = false;
        if (recorderCameraButtons != null) updateNativeIosRecorderChrome(false);
        zentibaPresentedBefore = false;
        zentibaVisual.reset(zentibaChosenShape);
        if (recorderHost != null) recorderHost.setRoundRecorderIosSession(recorderIosStyle);
        if (recorderPanel != null && !recorderPanel.isBound() && recorderPanel.isIosStyle() != recorderIosStyle) {
            removeView(recorderPanel);
            recorderPanel = null;
        }
        recorderCameraClosing = false;
        finishRecorderShapeMorph();
        if (recorderShape != null) {
            recorderShape.setVisibility(recorderIosStyle ? GONE : VISIBLE);
            updateRecorderShapeIcon();
        }
    }

    protected final void configureRecorderMuteBadge(android.widget.ImageView badge) {
        android.view.ViewGroup.LayoutParams lp = badge.getLayoutParams();
        int size = org.telegram.messenger.AndroidUtilities.dp(recorderIosStyle ? 24 : 48);
        lp.width = lp.height = size;
        badge.setLayoutParams(lp);
        int padding = recorderIosStyle ? org.telegram.messenger.AndroidUtilities.dp(4) : 0;
        badge.setPadding(padding, padding, padding, padding);
        badge.setScaleType(recorderIosStyle ? android.widget.ImageView.ScaleType.CENTER_INSIDE
                : android.widget.ImageView.ScaleType.CENTER);
        if (recorderIosStyle) {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(0x4d000000);
            bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            badge.setBackground(bg);
        } else {
            badge.setBackground(null);
        }
    }

    protected final boolean usesIosRecorderStyle() { return recorderIosStyle; }

    /** Only the recorder mask is overridden, never the saved local playback shape. */
    protected final int recorderShapeValue() {
        return recorderIosStyle ? zentibaVisual.selected()
                : app.exteraless.camera.LocalRoundVideoShape.selected();
    }

    protected final void chooseZentibaShape(int shape) {
        if (!recorderIosStyle) return;
        zentibaChosenShape = shape;
        if (app.exteraless.appearance.MaterialMotion.enabled()) zentibaVisual.choose(shape);
        else zentibaVisual.reset(shape);
        onRecorderShapeChanged();
    }

    protected final boolean clipZentiba(Canvas canvas, float x, float y, float width, float height) {
        if (!recorderIosStyle) return false;
        zentibaVisual.clip(canvas, x, y, width, height);
        if (zentibaVisual.moving()) {
            getCameraContainer().postInvalidateOnAnimation();
            postInvalidateOnAnimation();
        }
        return true;
    }

    public final boolean usesZentibaSendTransition() {
        return recorderIosStyle && app.exteraless.appearance.MaterialMotion.enabled();
    }

    /** Morph the outgoing preview to the actual recipient bubble's local display shape.
     * Never write to the global local-shape setting or change the outgoing Telegram file. */
    public final void beginZentibaSendTransition() {
        hideZentibaZoom();
        zentibaVisual.choose(app.exteraless.camera.LocalRoundVideoShape.selected());
        onRecorderShapeChanged();
    }

    protected final boolean allowRecorderCameraFlip() {
        if (!recorderIosStyle) return true;
        long now = android.os.SystemClock.elapsedRealtime();
        if (recorderLastFlipTime != 0 && now - recorderLastFlipTime < app.exteraless.camera.RoundRecorderStyle.IOS_FLIP_INTERVAL_MS) return false;
        recorderLastFlipTime = now;
        return true;
    }

    protected final void configureRecorderGlass(BlurredBackgroundDrawableViewFactory factory,
            BlurredBackgroundColorProvider colors) {
        recorderGlassFactory = factory;
        recorderGlassColors = colors;
        if (recorderPanel != null) recorderPanel.setGlassFactory(factory, colors);
    }

    protected final void configureRecorderPanelControls(android.widget.LinearLayout controls,
            android.widget.ImageView camera, android.widget.ImageView flash,
            app.exteraless.camera.InstantCameraZoomSlider zoom) {
        recorderCameraButtons = controls;
        recorderSwitch = camera;
        recorderFlash = flash;
        recorderZoom = zoom;
    }

    /** The local-shape control belongs to the actual camera, not just Settings. */
    protected final void addRecorderShapeControl(android.widget.LinearLayout controls, int size) {
        recorderShape = new FlashViews.ImageViewInvertable(getContext());
        recorderShape.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        recorderShape.setImageDrawable(new app.exteraless.camera.RoundVideoShapeIcon());
        updateRecorderShapeIcon();
        recorderShape.setOnClickListener(v -> {
            int previous = app.exteraless.camera.LocalRoundVideoShape.selected();
            final float[] from = recorderShapeMorph != null ? recorderShapeMorph.clone()
                    : org.telegram.utils.roundvideo.RoundVideoShapes.profile(previous);
            finishRecorderShapeMorph();
            app.exteraless.camera.LocalRoundVideoShape.cycle();
            updateRecorderShapeIcon();
            if (app.exteraless.appearance.MaterialMotion.enabled()) {
                final float[] to = org.telegram.utils.roundvideo.RoundVideoShapes.profile(app.exteraless.camera.LocalRoundVideoShape.selected());
                recorderShapeMorph = from.clone();
                android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(0f, 1f);
                recorderShapeAnimator = animator;
                animator.setDuration(app.exteraless.appearance.MaterialMotion.duration(260));
                animator.setInterpolator(CubicBezierInterpolator.EASE_OUT);
                animator.addUpdateListener(a -> {
                    if (recorderShapeAnimator != a) return;
                    float t = (float) a.getAnimatedValue();
                    for (int i = 0; i < recorderShapeMorph.length; i++) recorderShapeMorph[i] = from[i] + (to[i] - from[i]) * t;
                    onRecorderShapeChanged();
                });
                animator.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator a) {
                        if (recorderShapeAnimator != a) return;
                        recorderShapeAnimator = null;
                        recorderShapeMorph = null;
                        onRecorderShapeChanged();
                    }
                });
                animator.start();
            }
            onRecorderShapeChanged();
        });
        controls.addView(recorderShape, LayoutHelper.createLinear(size, size));
        app.exteraless.appearance.MaterialMotion.applyPress(recorderShape, .95f, 1f);
    }

    private void finishRecorderShapeMorph() {
        android.animation.ValueAnimator old = recorderShapeAnimator;
        recorderShapeAnimator = null;
        recorderShapeMorph = null;
        if (old != null) old.cancel();
    }

    private void updateRecorderShapeIcon() {
        recorderShape.getDrawable().invalidateSelf();
        recorderShape.setContentDescription(app.exteraless.camera.RoundVideoShapeIcon.description());
    }

    protected void onRecorderShapeChanged() {
        getCameraContainer().invalidate();
        invalidate();
    }

    public final void setRecorderPanelHost(ChatActivityEnterView host, Theme.ResourcesProvider colors) {
        recorderHost = host;
        recorderColors = colors;
    }

    public final void setRecorderPanelInset(int inset) {
        recorderBottomInset = Math.max(0, inset);
    }

    public final boolean isRecorderPanelActive() {
        return recorderPanelActive;
    }

    private boolean recorderPanelFits() {
        return getWidth() >= org.telegram.messenger.AndroidUtilities.dp(320)
                && getHeight() - recorderBottomInset >= org.telegram.messenger.AndroidUtilities.dp(510);
    }

    private void updateNativeIosRecorderChrome(boolean suppress) {
        // The real controls are children of the custom panel while bound.
        // On unbind, their old parent must remain hidden throughout a pause.
        if (hasRecorderPanelControls()) return;
        if (suppress) {
            recorderCameraButtons.setVisibility(INVISIBLE);
            if (recorderZoom != null) recorderZoom.setEnabled(false);
            recorderNativeChromeSuppressed = true;
        } else if (recorderNativeChromeSuppressed) {
            recorderCameraButtons.setVisibility(VISIBLE);
            if (recorderZoom != null) recorderZoom.setEnabled(true);
            recorderNativeChromeSuppressed = false;
        }
    }

    @Override protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        // Zoom's own backend-ready animation can set it VISIBLE asynchronously.
        // Never paint that older dial during an established iOS pause/resume.
        if (recorderNativeChromeSuppressed && (child == recorderCameraButtons || child == recorderZoom)) return true;
        return super.drawChild(canvas, child, drawingTime);
    }

    /** Visual ownership outlives recording eligibility until the real camera/preview transition ends. */
    private boolean syncRecorderPanel() {
        if (recorderHost == null || recorderCameraButtons == null) return true;
        boolean visible = getVisibility() == VISIBLE;
        boolean fits = recorderPanelFits();
        updateNativeIosRecorderChrome(fits && visible && recorderIosStyle && recorderIosPanelPresented);
        boolean use = recorderPanelSession && visible && fits && !recorderCameraClosing
                && recorderHost.canDisplayRoundRecorderPanel();
        if (use) {
            if (recorderIosStyle) recorderHost.setIosRoundPreviewReveal(0f);
            recorderPanelWaitingSince = 0;
            cancelRecorderPanelExit();
            if (!recorderPanelActive) {
                recorderPanelActive = true;
                recorderHost.setRoundRecorderPanelActive(true);
                if (recorderPanel == null) {
                    recorderPanel = new RoundRecorderPanel(getContext(), recorderColors, recorderHost, recorderIosStyle);
                    addView(recorderPanel, new LayoutParams(LayoutParams.MATCH_PARENT, 0, android.view.Gravity.BOTTOM));
                    recorderPanel.setGlassFactory(recorderGlassFactory, recorderGlassColors);
                }
                if (!recorderPanel.isBound()) recorderOldClipChildren = getClipChildren();
                setClipChildren(false);
                recorderPanel.configureZentiba(zentibaVisual, this::chooseZentibaShape, zentibaPresentedBefore);
                recorderPanel.bind(recorderCameraButtons, recorderSwitch, recorderFlash, recorderShape, recorderZoom);
                if (recorderIosStyle) zentibaPresentedBefore = true;
                if (recorderIosStyle) recorderIosPanelPresented = true;
                recorderPanel.updateInsets(recorderBottomInset, getPaddingBottom());
                recorderPanel.setVisibility(VISIBLE);
                recorderPanel.bringToFront();
                recorderPanel.update(recorderCameraButtons.getAlpha());
                updateRecorderPanelZoom(recorderPanel);
                onRecorderPanelChanged(true);
                requestLayout();
                return false;
            }
            recorderPanel.updateInsets(recorderBottomInset, getPaddingBottom());
            recorderPanel.resumeZentibaIfFrozen();
            recorderPanel.update(recorderCameraButtons.getAlpha());
            updateRecorderPanelZoom(recorderPanel);
            return true;
        }
        hideZentibaZoom();
        if (!recorderPanelActive) return true;
        cancelRecorderPanelTouch();
        recorderPanel.freezeInteractions();
        if (!visible || !fits) {
            finishRecorderPanelPresentation();
            return false;
        }
        if (recorderCameraClosing) {
            if (recorderIosStyle) recorderHost.setIosRoundPreviewReveal(0f);
            cancelRecorderPanelExit();
            // The camera is still visibly closing. Keep layout and draw order
            // stable, following its own native alpha, not the reset lock state.
            recorderPanel.setAlpha(recorderCameraButtons.getAlpha());
            return true;
        }

        // A paused recording has a native trim editor. Wait for it to be
        // laid out and animated in; then crossfade instead of flashing old controls.
        long now = android.os.SystemClock.uptimeMillis();
        if (recorderPanelWaitingSince == 0) recorderPanelWaitingSince = now;
        if (!recorderIosStyle && !recorderHost.isRoundRecorderPreviewReady() && now - recorderPanelWaitingSince < 1800) {
            postInvalidateOnAnimation();
            return true;
        }
        if (!app.exteraless.appearance.MaterialMotion.enabled()) {
            if (recorderIosStyle && !recorderHost.isRoundRecorderPreviewReady()) {
                recorderPanel.setAlpha(0f);
                return true;
            }
            finishRecorderPanelPresentation();
            return false;
        }
        if (recorderIosStyle && recorderPanelExit == null && recorderPanel.getAlpha() == 0f) {
            // The outgoing row has already collapsed. Keep ownership until the
            // real native editor is ready; never briefly reveal the old live bar.
            if (recorderHost.isRoundRecorderPreviewReady()) startIosPreviewReveal();
            return true;
        }
        if (recorderPanelExit == null) {
            final float startAlpha = recorderPanel.getAlpha();
            final android.animation.ValueAnimator exit = android.animation.ValueAnimator.ofFloat(startAlpha, 0f);
            recorderPanelExit = exit;
            exit.setDuration(app.exteraless.appearance.MaterialMotion.duration(recorderIosStyle ? 180 : 160));
            exit.setInterpolator(app.exteraless.appearance.MaterialMotion.easing(CubicBezierInterpolator.EASE_OUT_QUINT));
            exit.addUpdateListener(a -> {
                recorderPanel.setAlpha((float)a.getAnimatedValue());
            });
            exit.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    if (recorderPanelExit != exit || recorderCameraClosing) return;
                    recorderPanelExit = null;
                    if (!recorderIosStyle) finishRecorderPanelPresentation();
                    else if (recorderHost.isRoundRecorderPreviewReady()) startIosPreviewReveal();
                }
            });
            exit.start();
        }
        return true;
    }

    /** The native editor is revealed only after the live controls are fully
     * transparent. Its real timeline and send controls never cross the live row. */
    private void startIosPreviewReveal() {
        if (recorderPanelExit != null) return;
        recorderPanel.setAlpha(0f);
        final android.animation.ValueAnimator reveal = android.animation.ValueAnimator.ofFloat(0f, 1f);
        recorderPanelExit = reveal;
        reveal.setDuration(app.exteraless.appearance.MaterialMotion.duration(140));
        reveal.setInterpolator(app.exteraless.appearance.MaterialMotion.easing(CubicBezierInterpolator.EASE_OUT_QUINT));
        reveal.addUpdateListener(a -> recorderHost.setIosRoundPreviewReveal((float)a.getAnimatedValue()));
        reveal.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (recorderPanelExit != reveal || recorderCameraClosing) return;
                recorderPanelExit = null;
                finishRecorderPanelPresentation();
            }
        });
        reveal.start();
    }

    /** Root content draws the recorder above native siblings, so route fresh
     * gestures to that same visual layer. Never retarget the original hold gesture. */
    public final boolean dispatchRecorderPanelTouch(MotionEvent parentEvent, boolean newGesture) {
        if (recorderPanel == null) return false;
        if (recorderIosStyle && dispatchZentibaZoomTouch(parentEvent, newGesture)) return true;
        MotionEvent local = MotionEvent.obtain(parentEvent);
        local.offsetLocation(-getX() - recorderPanel.getX(), -getY() - recorderPanel.getY());
        try {
            if (newGesture) {
                cancelRecorderPanelTouch();
                if (!recorderPanelActive || !recorderPanel.hitRecorderControl(local.getX(), local.getY())) return false;
                if (recorderPanelAcceptsTouch()) recorderPanelTouchActive = recorderPanel.dispatchTouchEvent(local);
                // Even a disabled control must not fall through to an old, hidden button.
                return true;
            }
            if (recorderPanelTouchActive) {
                if (!recorderPanelAcceptsTouch()) {
                    cancelRecorderPanelTouch();
                } else {
                    if (local.getActionMasked() == MotionEvent.ACTION_UP || local.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        recorderPanelTouchActive = false;
                    }
                    recorderPanel.dispatchTouchEvent(local);
                }
            }
            return true;
        } finally {
            local.recycle();
        }
    }

    private boolean dispatchZentibaZoomTouch(MotionEvent parentEvent, boolean newGesture) {
        if (zentibaZoomDial == null) return false;
        MotionEvent local = MotionEvent.obtain(parentEvent);
        local.offsetLocation(-getX() - zentibaZoomDial.getX(), -getY() - zentibaZoomDial.getY());
        try {
            if (newGesture) {
                cancelZentibaZoomTouch();
                if (zentibaZoomDial.getVisibility() != VISIBLE || !recorderPanelAcceptsTouch()
                        || zentibaZoomDial.getAlpha() < .15f || !zentibaZoomDial.containsTouch(local.getX(), local.getY())) return false;
                zentibaZoomTouchActive = zentibaZoomDial.dispatchTouchEvent(local);
                return zentibaZoomTouchActive;
            }
            if (!zentibaZoomTouchActive) return false;
            if (!recorderPanelAcceptsTouch() || zentibaZoomDial.getVisibility() != VISIBLE) {
                cancelZentibaZoomTouch();
            } else {
                if (local.getActionMasked() == MotionEvent.ACTION_UP || local.getActionMasked() == MotionEvent.ACTION_CANCEL)
                    zentibaZoomTouchActive = false;
                zentibaZoomDial.dispatchTouchEvent(local);
            }
            return true;
        } finally {
            local.recycle();
        }
    }

    private void cancelZentibaZoomTouch() {
        if (!zentibaZoomTouchActive || zentibaZoomDial == null) return;
        zentibaZoomTouchActive = false;
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        try {
            zentibaZoomDial.dispatchTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
    }

    private boolean recorderPanelAcceptsTouch() {
        return recorderPanelActive && getVisibility() == VISIBLE && !recorderCameraClosing
                && recorderPanelExit == null && recorderHost != null && recorderHost.canDisplayRoundRecorderPanel();
    }

    private void cancelRecorderPanelTouch() {
        if (!recorderPanelTouchActive || recorderPanel == null) return;
        recorderPanelTouchActive = false;
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        try {
            recorderPanel.dispatchTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
    }

    private void finishRecorderPanelPresentation() {
        cancelRecorderPanelTouch();
        cancelZentibaZoomTouch();
        cancelRecorderPanelExit();
        recorderPanelWaitingSince = 0;
        if (recorderPanelActive) {
            recorderPanelActive = false;
            if (recorderHost != null) recorderHost.setRoundRecorderPanelActive(false);
        }
        restoreRecorderPanelControls();
        if (recorderCameraButtons != null)
            updateNativeIosRecorderChrome(recorderIosStyle && recorderIosPanelPresented
                    && getVisibility() == VISIBLE && recorderPanelFits());
    }

    private void cancelRecorderPanelExit() {
        if (recorderPanelExit == null) return;
        android.animation.ValueAnimator old = recorderPanelExit;
        recorderPanelExit = null;
        old.cancel();
    }

    private void restoreRecorderPanelControls() {
        if (recorderPanel == null || !recorderPanel.isBound()) return;
        recorderPanel.unbind();
        setClipChildren(recorderOldClipChildren);
        onRecorderPanelChanged(false);
        requestLayout();
    }

    protected final boolean hasRecorderPanelControls() {
        return recorderPanel != null && recorderPanel.isBound();
    }

    protected void onRecorderPanelChanged(boolean active) {}
    protected void updateRecorderPanelZoom(RoundRecorderPanel panel) {}

    private static int zentibaBottomReserve(int width) {
        float unit = Math.min(width/440f, org.telegram.messenger.AndroidUtilities.dpf2(1));
        return org.telegram.messenger.AndroidUtilities.dp(76) + Math.round(207*unit);
    }

    /** Keep preview/ring above the panel and out of its hit area on short phones. */
    protected final int recorderPanelPreviewSize(int nativeSize, int width, int height) {
        // Preserve the iOS preview bounds when the panel gives way to the native trim
        // controls. The send transition measures this same real preview rectangle.
        if (!hasRecorderPanelControls() && !recorderIosPanelPresented) return nativeSize;
        if (recorderIosStyle) {
            return Math.max(org.telegram.messenger.AndroidUtilities.dp(96), Math.min(nativeSize,
                    Math.min(width - org.telegram.messenger.AndroidUtilities.dp(28),
                        Math.min(Math.round(width * 405.2f / 440f),
                        height - recorderBottomInset - zentibaBottomReserve(width) - org.telegram.messenger.AndroidUtilities.dp(28)))));
        }
        return Math.max(org.telegram.messenger.AndroidUtilities.dp(160), Math.min(nativeSize,
                Math.min(width - org.telegram.messenger.AndroidUtilities.dp(28),
                        height - recorderBottomInset - org.telegram.messenger.AndroidUtilities.dp(RoundRecorderPanel.HEIGHT + 118))));
    }

    protected final float recorderPanelPreviewOffset(int previewSize) {
        if (!hasRecorderPanelControls() && !recorderIosPanelPresented) return 0f;
        float center = (getMeasuredHeight() - getPaddingBottom()) / 2f;
        float safeCenter = getMeasuredHeight() - recorderBottomInset
                - (recorderIosStyle ? zentibaBottomReserve(getMeasuredWidth()) : org.telegram.messenger.AndroidUtilities.dp(RoundRecorderPanel.HEIGHT + 14)) - previewSize / 2f;
        return Math.min(0f, safeCenter - center);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(recorderPanelPreDraw);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(recorderPanelPreDraw);
        finishRecorderPanelPresentation();
        finishRecorderShapeMorph();
        super.onDetachedFromWindow();
    }


    protected volatile app.exteraless.camera.LongRoundConfig.Session longRoundSession =
            app.exteraless.camera.LongRoundConfig.standard();

    protected final void beginRoundRecording(Delegate delegate) {
        longRoundSession = app.exteraless.camera.LongRoundConfig.snapshot(delegate.allowsLongRoundRecording());
    }

    public final app.exteraless.camera.LongRoundConfig.Session getLongRoundSession() {
        return longRoundSession;
    }

    /** Preview trim values are in milliseconds; never reuse an upload from the full source. */
    protected final boolean needsLongRoundSplit(long durationMs, long startMs, long endMs) {
        return longRoundSession.needsSplit(durationMs, startMs, endMs);
    }


    protected InstantCameraViewBase(Context context) {
        super(context);
    }

    /** Creates the round-video camera view. */
    public static InstantCameraViewBase create(
            Context context,
            Delegate delegate,
            Theme.ResourcesProvider resourcesProvider,
            boolean isNewDesign
    ) {
        return app.exteraless.chats.ChatsConfig.cameraType() == app.exteraless.chats.ChatsConfig.CAMERA_TYPE_TELEGRAM
                ? new InstantCameraView2(context, delegate, resourcesProvider, isNewDesign)
                : new InstantCameraView(context, delegate, resourcesProvider, isNewDesign);
    }

    /** Sets the host animation callback. */
    public final void setAnimationCallback(AnimationCallback animationCallback) {
        this.animationCallback = animationCallback;
    }

    /** Sets the callback used to keep the host timeline synchronized. */
    public final void setTrimCallback(TrimCallback trimCallback) {
        this.trimCallback = trimCallback;
    }

    /** Sets the callback used to synchronize surrounding recording UI. */
    public final void setRecordingUiFrameCallback(RecordingUiFrameCallback callback) {
        recordingUiFrameCallback = callback;
        if (callback != null) callback.onActiveChanged(recordingUiFrameClockActive);
    }

    /** The outgoing preview can remain onscreen for the message flight, but never its zoom controls. */
    public final void prepareRecorderSendTransition() {
        recorderCameraClosing = true;
        hideZentibaZoom();
        if (recorderZoom != null) recorderZoom.setRecorderControlsVisible(false);
        if (recorderPanel != null) recorderPanel.setZoomControlsVisible(false);
        postInvalidateOnAnimation();
    }

    /** Dispatches a visibility change without owning the host animation. */
    protected final void dispatchAnimationState(boolean open, boolean fromPaused) {
        recorderCameraClosing = !open;
        if (open) {
            if (recorderZoom != null) recorderZoom.setRecorderControlsVisible(true);
            if (recorderPanel != null) recorderPanel.setZoomControlsVisible(true);
        } else {
            prepareRecorderSendTransition();
        }
        if (animationCallback != null) animationCallback.onAnimation(open, fromPaused);
    }

    /** Dispatches a normalized trim range without exposing recorder internals. */
    protected final void dispatchTrimRange(float start, float end) {
        if (trimCallback != null) trimCallback.onTrimChanged(start, end);
    }

    /** Enables or disables preview-frame-driven recording UI updates. */
    protected final void dispatchRecordingUiFrameClockActive(boolean active) {
        if (recordingUiFrameClockActive == active) return;
        recordingUiFrameClockActive = active;
        if (recordingUiFrameCallback != null) {
            recordingUiFrameCallback.onActiveChanged(active);
        }
    }

    /** Dispatches the current recording duration on a preview UI frame. */
    protected final void dispatchRecordingUiFrame(long durationMs) {
        if (recordingUiFrameCallback != null) recordingUiFrameCallback.onFrame(durationMs);
    }

    /** Sets the background used by camera controls. */
    public abstract void setButtonsBackground(
            BlurredBackgroundDrawableViewFactory factory,
            BlurredBackgroundColorProvider colorProvider
    );

    /** Applies the bottom inset used by the host layout. */
    public abstract void setInternalPadding(int padding);

    /** Releases camera, playback and recording resources. */
    public abstract void destroy(boolean async);

    /** Switches between recording and recorded-video preview. */
    public abstract void togglePause();

    /** Returns whether recording is paused or changing pause state. */
    public abstract boolean isPaused();

    /** Opens the camera UI and starts the selected implementation. */
    public abstract void showCamera(boolean fromPaused);

    /** Animates the camera UI visibility. */
    public abstract void startAnimation(boolean open, boolean fromPaused);

    /** Returns the camera bounds in screen coordinates. */
    public abstract RectF getCameraRect();

    /** Applies an external preview playback command. */
    public abstract void changeVideoPreviewState(int state, float progress);

    /** Handles Telegram's round-video send command. */
    public abstract void send(
            int state,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            int ttl,
            long effectId,
            long stars
    );

    /** Cancels the active recording. */
    public abstract void cancel(boolean byGesture);

    /** Returns the camera controls container. */
    public abstract View getButtonsLayout();

    /** Returns the preview mute indicator. */
    public abstract View getMuteImageView();

    /** Returns the paint used by the send transition. */
    public abstract Paint getPaint();

    /** Hides the camera UI and releases its active resources. */
    public abstract void hideCamera(boolean async);

    /** Returns the texture used by preview or recorded-video playback. */
    public abstract TextureView getTextureView();

    /** Returns the container used by the send transition. */
    public abstract InstantViewCameraContainer getCameraContainer();

    /** Updates whether the camera is participating in a message transition. */
    public abstract void setIsMessageTransition(boolean messageTransition);

    /** Clears implementation-specific output file state. */
    public abstract void resetCameraFile();

    /** Applies the host pan translation. */
    public abstract void onPanTranslationUpdate(float translationY);

    /** Common camera container required by the send-to-message transition. */
    public abstract static class InstantViewCameraContainer extends FrameLayout {
        /** Creates a transition container. */
        public InstantViewCameraContainer(Context context) {
            super(context);
        }

        /** Sets the message image drawn during the send transition. */
        public abstract void setImageReceiver(ImageReceiver imageReceiver);
    }
}
