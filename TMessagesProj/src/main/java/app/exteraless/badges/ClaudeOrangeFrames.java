package app.exteraless.badges;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;

import java.io.InputStream;

/**
 * Viewpoint renders of the unmodified supplied GLB, including its original
 * meshes, wool texture and materials. No extruded cookie geometry or lighting
 * filter is applied to those renders. The existing view draws particles separately.
 */
final class ClaudeOrangeFrames {
    private static final int COLUMNS = 12, ROWS = 6, FRAMES = COLUMNS * ROWS;
    private static final int[] PITCH = {0, -25, 25};
    private final View host;
    private final Bitmap front, back;
    private final Bitmap[] sheets = new Bitmap[PITCH.length];
    private final boolean[] requested = new boolean[PITCH.length];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF target = new RectF();
    private int generation;

    ClaudeOrangeFrames(View host, Bitmap front, Bitmap back) {
        this.host = host;
        this.front = front;
        this.back = back;
    }

    private void request(int index) {
        if (requested[index] || !host.isAttachedToWindow()) return;
        requested[index] = true;
        int token = generation;
        var assets = host.getContext().getApplicationContext().getAssets();
        boolean low = host instanceof SupporterSealView seal && seal.isMiniature();
        Utilities.globalQueue.postRunnable(() -> {
            Bitmap decoded = null;
            try (InputStream input = assets.open("seals/claude_orange_" + PITCH[index] + ".webp")) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                options.inSampleSize = low ? 2 : 1;
                Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
                if (bitmap != null && bitmap.getWidth() % COLUMNS == 0
                        && bitmap.getHeight() % ROWS == 0
                        && bitmap.getWidth() / COLUMNS == bitmap.getHeight() / ROWS) {
                    decoded = bitmap;
                }
            } catch (Exception ignored) {
                // Still show the original model's static artwork, not another seal.
            }
            final Bitmap result = decoded;
            AndroidUtilities.runOnUIThread(() -> {
                if (generation != token || !host.isAttachedToWindow()) return;
                sheets[index] = result;
                host.invalidate();
            });
        });
    }

    boolean readyForSpin() {
        request(0);
        return sheets[0] != null;
    }

    static int frame(float yaw) {
        return Math.floorMod(Math.round(yaw * FRAMES / 360f), FRAMES);
    }

    static int pitchIndex(float pitch) {
        float normalized = ((pitch % 360f) + 540f) % 360f - 180f;
        return normalized < -12.5f ? 1 : normalized > 12.5f ? 2 : 0;
    }

    private void setTarget(float extent) {
        float half = extent * .46f;
        target.set(host.getWidth() / 2f - half, host.getHeight() / 2f - half,
                host.getWidth() / 2f + half, host.getHeight() / 2f + half);
    }

    void drawStatic(Canvas canvas,float extent) {
        setTarget(extent);
        if(front != null) canvas.drawBitmap(front,null,target,paint);
    }

    void draw(Canvas canvas, float yaw, float pitch, float extent) {
        setTarget(extent);
        int frame = frame(yaw), row = pitchIndex(pitch);
        request(0);
        if (row != 0) request(row);
        if (frame == 0 && row == 0 && front != null && sheets[0] == null) {
            canvas.drawBitmap(front, null, target, paint);
            return;
        }
        Bitmap sheet = sheets[row] == null ? sheets[0] : sheets[row];
        if (sheet == null) {
            Bitmap fallback = frame > FRAMES / 4 && frame < FRAMES * 3 / 4 ? back : front;
            if (fallback != null) canvas.drawBitmap(fallback, null, target, paint);
            return;
        }
        int size = sheet.getWidth() / COLUMNS;
        int left = frame % COLUMNS * size, top = frame / COLUMNS * size;
        source.set(left, top, left + size, top + size);
        canvas.drawBitmap(sheet, source, target, paint);
    }

    void release() {
        generation++;
        java.util.Arrays.fill(sheets, null);
        java.util.Arrays.fill(requested, false);
    }
}
