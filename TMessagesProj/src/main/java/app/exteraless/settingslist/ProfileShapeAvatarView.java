package app.exteraless.settingslist;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;

import org.telegram.ui.Components.BackupImageView;
import org.telegram.messenger.ImageReceiver;
import java.util.function.Consumer;

/** Settings header and chooser use the same clipping geometry as the profile. */
public final class ProfileShapeAvatarView extends BackupImageView {
    private final Path mask = new Path();
    private int frameThemeAccent;
    private int draftFrame = -1;
    private boolean cropEnabled = true;
    private boolean measuredProfileFrame;
    private float profileCollapseProgress;
    private float maskCollapse = -1f;
    private AvatarPhotoCropValues photoCrop = AvatarPhotoCrop.read();
    private Consumer<ImageReceiver> imageObserver;
    private Runnable detachObserver;
    private final ProfileAvatarShape.Morph shape;
    private int width, height, revision = -1;

    public ProfileShapeAvatarView(Context context, int shapeId, int themeAccent) {
        super(context);
        shape = new ProfileAvatarShape.Morph(shapeId, this::postInvalidateOnAnimation);
        setRoundRadius(0);
        frameThemeAccent = themeAccent;
    }

    /** Only the live Settings header has ProfileActivity's measured-vs-transformed
     * size difference and collapse. Chooser/Studio previews keep their full shape. */
    public void useMeasuredProfileFrame() {
        measuredProfileFrame = true;
        invalidate();
    }

    public void setProfileCollapseProgress(float progress) {
        if (!measuredProfileFrame) return;
        progress = Float.isFinite(progress) ? Math.max(0f, Math.min(1f, progress)) : 0f;
        if (profileCollapseProgress != progress) {
            profileCollapseProgress = progress;
            invalidate();
        }
    }

    public void setCropEnabled(boolean enabled) {
        cropEnabled = enabled;
        invalidate();
    }

    public void selectShape(int shapeId) {
        shape.select(shapeId);
        refreshAppearance();
    }

    void setDraftAppearance(int shapeId, int frame, AvatarPhotoCropValues crop) {
        shape.select(shapeId);
        draftFrame = AvatarFrameValues.resolve(frame);
        photoCrop = crop;
        invalidate();
    }

    void clearDraftAppearance() {
        draftFrame = -1;
        refreshAppearance();
    }

    public void refreshAppearance() {
        if (draftFrame < 0) photoCrop = AvatarPhotoCrop.read();
        invalidate();
    }

    public void setFrameThemeAccent(int themeAccent) {
        frameThemeAccent = themeAccent;
        invalidate();
    }

    public void observeImage(Consumer<ImageReceiver> observer, Runnable onDetach) {
        imageObserver = observer;
        detachObserver = onDetach;
        if (observer != null && isAttachedToWindow()) observer.accept(getImageReceiver());
    }

    @Override
    protected void onImageReceiverContentChanged(ImageReceiver receiver) {
        if (imageObserver != null && isAttachedToWindow()) imageObserver.accept(receiver);
    }

    @Override
    public void onNewImageSet() {
        super.onNewImageSet();
        onImageReceiverContentChanged(getImageReceiver());
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshAppearance();
        onImageReceiverContentChanged(getImageReceiver());
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (detachObserver != null) detachObserver.run();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // Only BackupImageView's image rendering is transformed; the mask and frame remain still.
        int save = cropEnabled && animatedEmojiDrawable == null && AvatarPhotoCrop.canCrop(getImageReceiver())
                ? AvatarPhotoCrop.apply(canvas, photoCrop, 0, 0, getWidth(), getHeight(), 1f - profileCollapseProgress) : 0;
        try {
            super.onDraw(canvas);
        } finally {
            if (save != 0) canvas.restoreToCount(save);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        final int shapeRevision = shape.update();
        if (width != getWidth() || height != getHeight() || revision != shapeRevision
                || maskCollapse != profileCollapseProgress) {
            width = getWidth();
            height = getHeight();
            revision = shapeRevision;
            maskCollapse = profileCollapseProgress;
            shape.write(mask, 0f, 0f, width, height, 0f, maskCollapse);
        }
        int save = canvas.save();
        canvas.clipPath(mask);
        super.draw(canvas);
        final int frame = draftFrame < 0 ? AvatarFrameStyle.current() : draftFrame;
        if (measuredProfileFrame) {
            AvatarFrameStyle.drawMeasuredProfile(canvas, mask, width, height, 1f - profileCollapseProgress,
                    frameThemeAccent, frame);
        } else {
            AvatarFrameStyle.draw(canvas, mask, width, height, 1f, frameThemeAccent, frame);
        }
        canvas.restoreToCount(save);
    }
}
