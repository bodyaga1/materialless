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
                ? AvatarPhotoCrop.apply(canvas, photoCrop, 0, 0, getWidth(), getHeight(), 1f) : 0;
        try {
            super.onDraw(canvas);
        } finally {
            if (save != 0) canvas.restoreToCount(save);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        final int shapeRevision = shape.update();
        if (width != getWidth() || height != getHeight() || revision != shapeRevision) {
            width = getWidth();
            height = getHeight();
            revision = shapeRevision;
            shape.write(mask, 0f, 0f, width, height, 0f, 0f);
        }
        int save = canvas.save();
        canvas.clipPath(mask);
        super.draw(canvas);
        AvatarFrameStyle.draw(canvas, mask, width, height, 1f, frameThemeAccent,
                draftFrame < 0 ? AvatarFrameStyle.current() : draftFrame);
        canvas.restoreToCount(save);
    }
}
