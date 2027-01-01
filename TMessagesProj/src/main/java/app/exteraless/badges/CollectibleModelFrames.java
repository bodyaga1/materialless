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
    private final Bitmap front;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF target = new RectF();
    // Android's native animated WebP decoder streams the model's actual 24fps loop.
    // Keep one drawable only for a visible, large preview; small orbit uses shared atlas.
    private Drawable detailLoop;
    private boolean detailRequested, detailFailed;
    private int generation;
    private boolean detailPreview, manual, manualDetail;
    private final Bitmap[] detailPages = new Bitmap[4];
    private long idleStartedAt;
    private boolean idlePoseDrawn;
    private float lastIdleYaw;
    private Bitmap lastFrame, loopAtlas, yawAtlas;
    private final Rect lastSource = new Rect();

    CollectibleModelFrames(View host, SupporterBadge.Kind kind, Bitmap front, boolean miniature) {
        this.host = host;
        this.front = front;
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
        return detailPreview && !miniature && extent >= AndroidUtilities.dp(160);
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
        // The collection can show four unique loops at once (over 24 MiB).
        // Keep each visible loop strongly referenced so the shared LRU
        // cannot evict and repeatedly decode it on every animation frame.
        Bitmap atlas = loop ? loopAtlas : yawAtlas;
        if (atlas == null) {
            atlas = loadSheet("seals/" + base + (loop ? "_loop.webp" : "_yaw.webp"),
                    COLS, ROWS, miniature);
            if (loop) loopAtlas = atlas; else yawAtlas = atlas;
        }
        return atlas;
    }

    void setDetailPreview() { detailPreview = true; }

    boolean hasManualPose() { return manual; }

    void prepareForTouch(float extent) {
        sheet(false);
        if (isDetail(extent)) prepareDetailYaw();
    }

    private boolean prepareDetailYaw() {
        boolean ready = true;
        for (int page = 0; page < detailPages.length; page++) {
            if (detailPages[page] == null) {
                detailPages[page] = loadSheet("seals/" + base + "_detail_yaw_" + page + ".webp",
                        DETAIL_COLS, DETAIL_ROWS, false);
            }
            ready &= detailPages[page] != null;
        }
        return ready;
    }

    /** Choose the manual atlas once, rather than jumping between resolutions
     * or facing front when a new page is still decoding during a drag. */
    float beginManual(float yaw, float extent) {
        if (manual) return yaw;
        manual = true;
        manualDetail = isDetail(extent) && prepareDetailYaw();
        idleStartedAt = 0;
        pause();
        return idlePoseDrawn ? lastIdleYaw : yaw;
    }

    private void endManual() {
        if (!manual) return;
        manual = manualDetail = false;
        idleStartedAt = 0;
        idlePoseDrawn = false;
        yawAtlas = null;
    }

    private float idleYaw(float elapsed) {
        float phase = (elapsed % duration) / duration;
        if ("golden_apple".equals(base)) return phase * 360f;
        // The idle character rotates relative to a fixed camera, while
        // yaw atlases orbit the camera around the neutral character.
        if ("totem".equals(base)) return -8f * (float) Math.sin(phase * 2 * Math.PI);
        if ("skippy".equals(base)) return -12f * (float) Math.sin(phase * 2 * Math.PI);
        return 0f;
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
        idleStartedAt = 0;
        if (Build.VERSION.SDK_INT >= 28 && detailLoop instanceof AnimatedImageDrawable animation && animation.isRunning()) {
            animation.stop();
        }
    }

    void suspend() {
        pause();
        loopAtlas = yawAtlas = lastFrame = null;
        java.util.Arrays.fill(detailPages, null);
        manual = manualDetail = idlePoseDrawn = false;
    }

    void release() {
        generation++;
        suspend();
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
    static int yawFrame(float yaw, int count) {
        return Math.floorMod(Math.round(yaw * count / 360f), count);
    }
    static float loopPosition(float elapsed, int duration, int count) {
        return (elapsed % duration) * count / duration;
    }

    void draw(Canvas canvas, float yaw, float extent, boolean idle, boolean animate) {
        // Keep a consistent centered visual footprint and reserve room for the intrinsic hover.
        float half = extent * .49f;
        target.set(host.getWidth() / 2f - half, host.getHeight() / 2f - half,
                host.getWidth() / 2f + half, host.getHeight() / 2f + half);
        boolean loop = idle && animate;
        boolean detail = isDetail(extent);
        long now = SystemClock.uptimeMillis();
        if (idle) endManual();
        else if (!manual) beginManual(yaw, extent);

        if (loop) {
            if (detail) {
                // In the detail sheet, warm the full manual views once.
                // Collection tiles only load yaw when a finger touches them.
                sheet(false);
                requestDetailLoop();
                prepareDetailYaw();
                if (Build.VERSION.SDK_INT >= 28 && detailLoop instanceof AnimatedImageDrawable animation) {
                    detailLoop.setBounds(Math.round(target.left), Math.round(target.top),
                            Math.round(target.right), Math.round(target.bottom));
                    if (!animation.isRunning()) {
                        animation.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                        animation.start();
                        idleStartedAt = now;
                    }
                    lastIdleYaw = idleYaw(now - idleStartedAt);
                    idlePoseDrawn = true;
                    detailLoop.draw(canvas);
                    return;
                }
                // Do not play a mismatched low-resolution loop while the
                // native detail loop is being decoded, then jump back to its first frame.
                if (Build.VERSION.SDK_INT >= 28 && !detailFailed) {
                    if (front != null) canvas.drawBitmap(front, null, target, paint);
                    return;
                }
            }
            Bitmap atlas = sheet(true);
            if (atlas != null) {
                if (idleStartedAt == 0) idleStartedAt = now;
                float time = now - idleStartedAt;
                int count = atlas.getHeight() / (atlas.getWidth() / COLS) * COLS;
                int frame = Math.min(count - 1, (int) loopPosition(time, duration, count));
                lastIdleYaw = idleYaw((float) frame * duration / count);
                idlePoseDrawn = true;
                drawFrame(canvas, atlas, COLS, frame);
            } else if (front != null) canvas.drawBitmap(front, null, target, paint);
            return;
        }

        pause();
        if (idle) {
            idleStartedAt = 0;
            idlePoseDrawn = false;
            lastFrame = null;
            if (front != null) canvas.drawBitmap(front, null, target, paint);
            return;
        }
        if (manualDetail) {
            int frame = yawFrame(yaw, DETAIL_COUNT);
            int perPage = DETAIL_COLS * DETAIL_ROWS;
            drawFrame(canvas, detailPages[frame / perPage], DETAIL_COLS, frame % perPage);
            return;
        }
        Bitmap atlas = sheet(false);
        if (atlas != null) {
            int count = atlas.getHeight() / (atlas.getWidth() / COLS) * COLS;
            drawFrame(canvas, atlas, COLS, yawFrame(yaw, count));
        } else if (lastFrame != null) {
            canvas.drawBitmap(lastFrame, lastSource, target, paint);
        } else if (front != null) {
            canvas.drawBitmap(front, null, target, paint);
        }
    }

    private void drawFrame(Canvas canvas, Bitmap atlas, int cols, int frame) {
        int size = atlas.getWidth() / cols;
        int left = frame % cols * size, top = frame / cols * size;
        source.set(left, top, left + size, top + size);
        canvas.drawBitmap(atlas, source, target, paint);
        lastFrame = atlas;
        lastSource.set(source);
    }
}
