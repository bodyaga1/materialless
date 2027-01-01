package app.exteraless.badges;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import java.io.InputStream;
import java.util.HashSet;

/** Alpha-preserving renders of each supplied model and its own seamless motion. */
final class CollectibleModelFrames implements Drawable.Callback {
    private static final int COLS = 6, ROWS = 4, COUNT = COLS * ROWS;
    private static final int DETAIL_COLS = 4, DETAIL_ROWS = 3, DETAIL_COUNT = 48;
    // Pages are at most 1280x960 (4.7 MiB), shared across detail and showcase.
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getAllocationByteCount(); }
    };
    private static final HashSet<String> LOADING = new HashSet<>();
    private static final HashSet<String> MISSING = new HashSet<>();
    private final View host;
    private final String base;
    private final int duration;
    private final boolean miniature;
    private final Bitmap front, back;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF target = new RectF();
    // Android's native animated WebP decoder streams the model's actual 24fps loop.
    // Keep one drawable only for a visible, large preview; small orbit uses shared atlas.
    private Drawable detailLoop;
    private boolean detailRequested, detailFailed;
    private int generation;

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
        duration = kind == SupporterBadge.Kind.TOTEM || kind == SupporterBadge.Kind.GOLDEN_APPLE ? 3000 : 4000;
    }

    private boolean isDetail(float extent) {
        return !miniature && extent >= AndroidUtilities.dp(160);
    }

    private Bitmap loadSheet(String file, int cols, int rows, boolean sample) {
        String key = file + (sample ? ":small" : "");
        Bitmap cached = CACHE.get(key);
        if (cached != null || !host.isAttachedToWindow() || MISSING.contains(key) || !LOADING.add(key)) return cached;
        var assets = host.getContext().getApplicationContext().getAssets();
        Utilities.globalQueue.postRunnable(() -> {
            Bitmap result = null;
            try (InputStream input = assets.open(file)) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                options.inSampleSize = sample ? 2 : 1;
                Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
                if (bitmap != null && bitmap.getWidth() % cols == 0) {
                    int size = bitmap.getWidth() / cols;
                    if (size > 0 && bitmap.getHeight() == size * rows) result = bitmap;
                    else if (cols == COLS && rows == ROWS && bitmap.getHeight() == size * 2 * rows) result = bitmap;
                }
            } catch (Exception ignored) {
                // Older builds and unsupported files retain the real static artwork.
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

    private Bitmap sheet(boolean loop) {
        return loadSheet("seals/" + base + (loop ? "_loop.webp" : "_yaw.webp"),
                COLS, ROWS, miniature);
    }

    private Bitmap detailYaw(int page) {
        return loadSheet("seals/" + base + "_detail_yaw_" + Math.floorMod(page, 4) + ".webp",
                DETAIL_COLS, DETAIL_ROWS, false);
    }

    private void requestDetailLoop() {
        if (Build.VERSION.SDK_INT < 28 || detailRequested || detailFailed || !host.isAttachedToWindow()) return;
        detailRequested = true;
        int token = generation;
        var assets = host.getContext().getApplicationContext().getAssets();
        Utilities.globalQueue.postRunnable(() -> {
            Drawable drawable = null;
            try {
                drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(assets,
                        "seals/" + base + "_detail.webp"));
            } catch (Exception ignored) { }
            Drawable decoded = drawable;
            AndroidUtilities.runOnUIThread(() -> {
                if (generation != token || !host.isAttachedToWindow()) return;
                if (!(decoded instanceof AnimatedImageDrawable)) {
                    detailFailed = true;
                    return;
                }
                detailLoop = decoded;
                detailLoop.setCallback(this);
                host.invalidate();
            });
        });
    }

    void pause() {
        if (Build.VERSION.SDK_INT >= 28 && detailLoop instanceof AnimatedImageDrawable animation && animation.isRunning()) {
            animation.stop();
        }
    }

    void release() {
        generation++;
        pause();
        if (detailLoop != null) detailLoop.setCallback(null);
        detailLoop = null;
        detailRequested = false;
    }

    @Override public void invalidateDrawable(Drawable who) {
        if (host.isAttachedToWindow()) host.invalidate();
    }

    @Override public void scheduleDrawable(Drawable who, Runnable what, long when) {
        if (host.isAttachedToWindow()) host.postDelayed(what, Math.max(0, when - SystemClock.uptimeMillis()));
    }

    @Override public void unscheduleDrawable(Drawable who, Runnable what) {
        host.removeCallbacks(what);
    }

    static int yawFrame(float yaw) { return yawFrame(yaw, COUNT); }
    static int yawFrame(float yaw, int count) { return Math.floorMod(Math.round(yaw * count / 360f), count); }
    static float loopPosition(float elapsed, int duration, int count) { return (elapsed % duration) * count / duration; }

    void draw(Canvas canvas, float yaw, float extent, boolean idle, boolean animate, float elapsed) {
        float half = extent * .46f;
        target.set(host.getWidth() / 2f - half, host.getHeight() / 2f - half,
                host.getWidth() / 2f + half, host.getHeight() / 2f + half);
        boolean loop = idle && animate;
        boolean detail = isDetail(extent);
        if (detail && loop) {
            // Prime the front page before the first drag so the initial gesture never
            // waits for a new texture. Do not retain four full-size atlases per view.
            detailYaw(0);
            requestDetailLoop();
            if (Build.VERSION.SDK_INT >= 28 && detailLoop instanceof AnimatedImageDrawable animation) {
                detailLoop.setBounds(Math.round(target.left), Math.round(target.top),
                        Math.round(target.right), Math.round(target.bottom));
                if (!animation.isRunning()) {
                    animation.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    animation.start();
                }
                detailLoop.draw(canvas);
                return;
            }
        }
        pause();
        if (!idle && detail) {
            int frame = yawFrame(yaw, DETAIL_COUNT);
            int perPage = DETAIL_COLS * DETAIL_ROWS;
            int page = frame / perPage;
            Bitmap atlas = detailYaw(page);
            // Prefetch adjacent pages, without allocating/decompressing the entire set.
            if (frame % perPage <= 2) detailYaw(page - 1);
            if (frame % perPage >= perPage - 3) detailYaw(page + 1);
            if (atlas != null) {
                drawFrame(canvas, atlas, DETAIL_COLS, frame % perPage);
                return;
            }
        }
        // Never blend different silhouette frames: alpha mixtures cause ghosts
        // especially across the crystal's wire edges and translucent rune ring.
        int frame = yawFrame(yaw);
        Bitmap atlas = !idle || loop ? sheet(loop) : null;
        if (atlas == null) {
            Bitmap fallback = !idle && frame > COUNT / 4 && frame < COUNT * 3 / 4 ? back : front;
            if (fallback != null) canvas.drawBitmap(fallback, null, target, paint);
            return;
        }
        int size = atlas.getWidth() / COLS;
        int count = atlas.getHeight() / size * COLS;
        frame = loop ? Math.round(loopPosition(elapsed, duration, count)) % count : yawFrame(yaw, count);
        drawFrame(canvas, atlas, COLS, frame);
    }

    private void drawFrame(Canvas canvas, Bitmap atlas, int cols, int frame) {
        int size = atlas.getWidth() / cols;
        int left = frame % cols * size, top = frame / cols * size;
        source.set(left, top, left + size, top + size);
        canvas.drawBitmap(atlas, source, target, paint);
    }
}
