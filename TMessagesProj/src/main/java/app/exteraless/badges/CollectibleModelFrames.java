package app.exteraless.badges;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.util.LruCache;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import java.io.InputStream;
import java.util.HashSet;

/** Alpha-preserving renders of each supplied model and its own seamless motion. */
final class CollectibleModelFrames {
    private static final int COLS = 6, ROWS = 4, COUNT = COLS * ROWS;
    // Shared across profile orbit, detail and showcase; not one allocation per seal.
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(20 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getAllocationByteCount(); }
    };
    private static final HashSet<String> LOADING = new HashSet<>();
    private static final HashSet<String> MISSING = new HashSet<>();
    private final View host;
    private final String base;
    private final int duration;
    private final boolean miniature;
    private final Bitmap front, back;
    private static final PorterDuffXfermode ADD = new PorterDuffXfermode(PorterDuff.Mode.ADD);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF target = new RectF();

    CollectibleModelFrames(View host, SupporterBadge.Kind kind, Bitmap front, Bitmap back, boolean miniature) {
        this.host = host;
        this.front = front;
        this.back = back;
        this.miniature = miniature;
        base = switch (kind) {
            case END_CRYSTAL -> "end_crystal";
            case TOTEM -> "totem";
            case SKIPPY -> "skippy";
            case GOLDEN_APPLE -> "golden_apple";
            default -> throw new IllegalArgumentException("Not a model seal");
        };
        duration = kind == SupporterBadge.Kind.END_CRYSTAL ? 6000 : kind == SupporterBadge.Kind.GOLDEN_APPLE ? 3000 : 4000;
    }

    private Bitmap sheet(boolean loop) {
        String file = "seals/" + base + (loop ? "_loop.webp" : "_yaw.webp");
        String key = file + (miniature ? ":small" : "");
        Bitmap cached = CACHE.get(key);
        if (cached != null || !host.isAttachedToWindow() || MISSING.contains(key) || !LOADING.add(key)) return cached;
        var assets = host.getContext().getApplicationContext().getAssets();
        Utilities.globalQueue.postRunnable(() -> {
            Bitmap result = null;
            try (InputStream input = assets.open(file)) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                options.inSampleSize = miniature ? 2 : 1;
                Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
                if (bitmap != null && bitmap.getWidth() % COLS == 0 && bitmap.getHeight() % (bitmap.getWidth() / COLS) == 0
                        && (bitmap.getHeight() / (bitmap.getWidth() / COLS) == ROWS || bitmap.getHeight() / (bitmap.getWidth() / COLS) == 2 * ROWS)) result = bitmap;
            } catch (Exception ignored) {
                // A missing/unreadable optional atlas falls back to actual model artwork.
            }
            Bitmap decoded = result;
            AndroidUtilities.runOnUIThread(() -> {
                LOADING.remove(key);
                if (decoded != null) CACHE.put(key, decoded);
                else MISSING.add(key);
                if (host.isAttachedToWindow()) host.invalidate();
            });
        });
        return null;
    }

    static int yawFrame(float yaw) { return Math.floorMod(Math.round(yaw * COUNT / 360f), COUNT); }
    static float loopPosition(float elapsed, int duration, int count) { return (elapsed % duration) * count / duration; }

    void draw(Canvas canvas, float yaw, float extent, boolean idle, boolean animate, float elapsed) {
        float half = extent * .46f;
        target.set(host.getWidth() / 2f - half, host.getHeight() / 2f - half,
                host.getWidth() / 2f + half, host.getHeight() / 2f + half);
        boolean loop = idle && animate;
        int frame = yawFrame(yaw);
        Bitmap atlas = !idle || loop ? sheet(loop) : null;
        if (atlas == null) {
            Bitmap fallback = !idle && frame > COUNT / 4 && frame < COUNT * 3 / 4 ? back : front;
            if (fallback != null) canvas.drawBitmap(fallback, null, target, paint);
            return;
        }
        int size = atlas.getWidth() / COLS;
        int count = atlas.getHeight() / size * COLS;
        float position = loop ? loopPosition(elapsed, duration, count) : ((yaw % 360f + 360f) % 360f) * count / 360f;
        frame = (int) position;
        float fraction = position - frame;
        if (miniature || org.telegram.messenger.SharedConfig.getDevicePerformanceClass() == org.telegram.messenger.SharedConfig.PERFORMANCE_CLASS_LOW) {
            drawFrame(canvas, atlas, size, Math.round(position) % count, 255);
        } else if (fraction < .02f) {
            drawFrame(canvas, atlas, size, frame % count, 255);
        } else {
            // Blend premultiplied transparent frames on a tightly bounded layer:
            // a regular source-over crossfade would pulse the seal's opacity.
            int layer = canvas.saveLayer(target, null);
            drawFrame(canvas, atlas, size, frame % count, Math.round(255 * (1f - fraction)));
            paint.setXfermode(ADD);
            drawFrame(canvas, atlas, size, (frame + 1) % count, Math.round(255 * fraction));
            paint.setXfermode(null);
            paint.setAlpha(255);
            canvas.restoreToCount(layer);
        }
    }

    private void drawFrame(Canvas canvas, Bitmap atlas, int size, int frame, int alpha) {
        int left = frame % COLS * size, top = frame / COLS * size;
        source.set(left, top, left + size, top + size);
        paint.setAlpha(alpha);
        canvas.drawBitmap(atlas, source, target, paint);
    }
}
