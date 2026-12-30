package app.exteraless.media;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import org.telegram.messenger.VideoEditedInfo;

/** Apply the same normalized source rectangle as the round video converter. */
public final class GalleryRoundThumbnail {
    private GalleryRoundThumbnail() {}

    public static Bitmap crop(Bitmap source, VideoEditedInfo info) {
        if (source == null || info == null || !info.roundVideo || info.cropState == null) return source;
        try {
            Bitmap oriented = source;
            // MediaMetadataRetriever normally returns an upright frame. Correct
            // an unrotated fallback only when the dimensions establish that case.
            int rotation = info.rotationValue;
            if ((rotation == 90 || rotation == 270) && info.originalWidth != info.originalHeight
                    && Integer.signum(source.getWidth() - source.getHeight()) == Integer.signum(info.originalWidth - info.originalHeight)) {
                Matrix matrix = new Matrix();
                matrix.postRotate(rotation);
                oriented = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
            }
            int width = oriented.getWidth(), height = oriented.getHeight();
            int side = Math.max(1, Math.min(Math.min(width, height), Math.round(Math.min(width * info.cropState.cropPw, height * info.cropState.cropPh))));
            int left = Math.max(0, Math.min(width - side, Math.round((.5f - info.cropState.cropPx) * width - side / 2f)));
            int top = Math.max(0, Math.min(height - side, Math.round((.5f - info.cropState.cropPy) * height - side / 2f)));
            int size = Math.min(320, side);
            Bitmap square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            new Canvas(square).drawBitmap(oriented, new Rect(left, top, left + side, top + side), new RectF(0, 0, size, size),
                    new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            if (oriented != source) oriented.recycle();
            source.recycle();
            return square;
        } catch (RuntimeException e) {
            // Conversion still uses the crop; a malformed preview frame must not prevent sending.
            return source;
        }
    }
}
