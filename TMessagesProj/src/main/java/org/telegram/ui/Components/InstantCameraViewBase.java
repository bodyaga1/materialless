package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AppGlobalConfig;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.UserConfig;
import org.telegram.utils.settings.SharedSettings;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

/** Common UI contract implemented by the legacy and Camera2 round-video views. */
public abstract class InstantCameraViewBase extends FrameLayout {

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
    private boolean recorderOldClipChildren;
    private RoundRecorderPanel recorderPanel;
    private android.widget.LinearLayout recorderCameraButtons;
    private android.widget.ImageView recorderSwitch, recorderFlash;
    private app.exteraless.camera.InstantCameraZoomSlider recorderZoom;
    private int recorderBottomInset;
    private boolean recorderPanelActive;
    private boolean recorderPanelSession;
    private android.animation.ValueAnimator recorderPanelExit;
    private final android.view.ViewTreeObserver.OnPreDrawListener recorderPanelPreDraw = this::syncRecorderPanel;

    /** One opt-in snapshot per recording: never change the gesture target halfway through. */
    protected final void snapshotRecorderPanel() {
        recorderPanelSession = app.exteraless.features.BuiltInFeatures.roundRecorderPanel();
    }

    protected final void configureRecorderPanelControls(android.widget.LinearLayout controls,
            android.widget.ImageView camera, android.widget.ImageView flash,
            app.exteraless.camera.InstantCameraZoomSlider zoom) {
        recorderCameraButtons = controls;
        recorderSwitch = camera;
        recorderFlash = flash;
        recorderZoom = zoom;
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

    /** Active only for real recording, never the paused native editor or other composer modes. */
    private boolean syncRecorderPanel() {
        if (recorderHost == null || recorderCameraButtons == null) return true;
        boolean use = recorderPanelSession && getVisibility() == VISIBLE && recorderHost.canDisplayRoundRecorderPanel()
                && getWidth() >= org.telegram.messenger.AndroidUtilities.dp(320)
                && getHeight() - recorderBottomInset >= org.telegram.messenger.AndroidUtilities.dp(510);
        if (use != recorderPanelActive) {
            recorderPanelActive = use;
            recorderHost.setRoundRecorderPanelActive(use);
            if (use) {
                cancelRecorderPanelExit();
                if (recorderPanel == null) {
                    recorderPanel = new RoundRecorderPanel(getContext(), recorderColors, recorderHost);
                    addView(recorderPanel, new LayoutParams(LayoutParams.MATCH_PARENT, 0, android.view.Gravity.BOTTOM));
                }
                if (!recorderPanel.isBound()) recorderOldClipChildren = getClipChildren();
                setClipChildren(false);
                recorderPanel.bind(recorderCameraButtons, recorderSwitch, recorderFlash, recorderZoom);
                recorderPanel.updateInsets(recorderBottomInset, getPaddingBottom());
                recorderPanel.setVisibility(VISIBLE);
                recorderPanel.bringToFront();
                recorderPanel.update(recorderCameraButtons.getAlpha());
                onRecorderPanelChanged(true);
                requestLayout();
                return false;
            } else {
                if (getVisibility() == VISIBLE && app.exteraless.appearance.MaterialMotion.enabled()) {
                    final android.animation.ValueAnimator exit = android.animation.ValueAnimator.ofFloat(recorderPanel.getAlpha(), 0f);
                    recorderPanelExit = exit;
                    exit.setDuration(app.exteraless.appearance.MaterialMotion.duration(160));
                    exit.setInterpolator(app.exteraless.appearance.MaterialMotion.easing(CubicBezierInterpolator.EASE_OUT_QUINT));
                    exit.addUpdateListener(a -> recorderPanel.setAlpha((float)a.getAnimatedValue()));
                    exit.addListener(new android.animation.AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(android.animation.Animator animation) {
                            if (recorderPanelExit != exit || recorderPanelActive) return;
                            recorderPanelExit = null;
                            restoreRecorderPanelControls();
                        }
                    });
                    exit.start();
                } else {
                    restoreRecorderPanelControls();
                    return false;
                }
            }
        }
        if (!use && getVisibility() != VISIBLE && recorderPanelExit != null) {
            cancelRecorderPanelExit();
            restoreRecorderPanelControls();
        }
        if (use) {
            recorderPanel.updateInsets(recorderBottomInset, getPaddingBottom());
            recorderPanel.update(recorderCameraButtons.getAlpha());
            updateRecorderPanelZoom(recorderPanel);
        }
        return true;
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

    /** Keep preview/ring above the panel and out of its hit area on short phones. */
    protected final int recorderPanelPreviewSize(int nativeSize, int width, int height) {
        if (!hasRecorderPanelControls()) return nativeSize;
        return Math.max(org.telegram.messenger.AndroidUtilities.dp(160), Math.min(nativeSize,
                Math.min(width - org.telegram.messenger.AndroidUtilities.dp(28),
                        height - recorderBottomInset - org.telegram.messenger.AndroidUtilities.dp(RoundRecorderPanel.HEIGHT + 118))));
    }

    protected final float recorderPanelPreviewOffset(int previewSize) {
        if (!hasRecorderPanelControls()) return 0f;
        float center = (getMeasuredHeight() - getPaddingBottom()) / 2f;
        float safeCenter = getMeasuredHeight() - recorderBottomInset
                - org.telegram.messenger.AndroidUtilities.dp(RoundRecorderPanel.HEIGHT + 14) - previewSize / 2f;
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
        cancelRecorderPanelExit();
        if (recorderPanelActive) {
            recorderPanelActive = false;
            if (recorderHost != null) recorderHost.setRoundRecorderPanelActive(false);
        }
        restoreRecorderPanelControls();
        super.onDetachedFromWindow();
    }


    protected volatile app.exteraless.camera.LongRoundConfig.Session longRoundSession =
            app.exteraless.camera.LongRoundConfig.standard();

    protected final void beginRoundRecording(InstantCameraView.Delegate delegate) {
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

    /** Creates the currently selected round-video implementation. */
    public static InstantCameraViewBase create(
            Context context,
            InstantCameraView.Delegate delegate,
            Theme.ResourcesProvider resourcesProvider,
            boolean isNewDesign
    ) {
        return app.exteraless.chats.ChatsConfig.cameraType() == app.exteraless.chats.ChatsConfig.CAMERA_TYPE_TELEGRAM
                ? new InstantCameraView2(context, delegate, resourcesProvider, isNewDesign)
                : new InstantCameraView(context, delegate, resourcesProvider, isNewDesign);
    }

    /** Returns whether the Camera2 implementation is used: the local choice, else the server flag. */
    public static boolean isCamera2Enabled(int account) {
        return SharedSettings.roundVideoCamera2Enabled.isSet() ?
            SharedSettings.roundVideoCamera2Enabled.get() :
            !AppGlobalConfig.getInstance(account).roundVideoRecorderV2Disabled.get();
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

    /** Dispatches a visibility change without owning the host animation. */
    protected final void dispatchAnimationState(boolean open, boolean fromPaused) {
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
