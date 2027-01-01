package app.exteraless.settingslist;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

import java.util.Objects;
import java.util.function.IntConsumer;

/** A per-view preview palette. It neither requests images nor persists image data. */
public final class AvatarPalette {
    private static final int SAMPLE_SIZE = 24;
    private static final int HUE_BINS = 12;
    private final IntConsumer onSeedChanged;
    private volatile Request request;
    private Request suspended;
    private int seed;

    private static final class Request {
        final ImageReceiver receiver;
        final String imageKey;
        final String mediaKey;
        String sampledKey;

        Request(ImageReceiver receiver, String imageKey, String mediaKey) {
            this.receiver = receiver;
            this.imageKey = imageKey;
            this.mediaKey = mediaKey;
        }

        boolean matches(ImageReceiver receiver) {
            return this.receiver == receiver && Objects.equals(imageKey, receiver.getImageKey())
                    && Objects.equals(mediaKey, receiver.getMediaKey());
        }
    }

    public AvatarPalette(IntConsumer onSeedChanged) {
        this.onSeedChanged = onSeedChanged;
    }

    /** Current resolved seed, for a UI caller that batches updates to the view. */
    public int seed() {
        return seed;
    }

    public static ExpressiveStyle style(Theme.ResourcesProvider provider, int seed) {
        return seed == 0 ? new ExpressiveStyle(provider)
                : new ExpressiveStyle(Theme.getColor(Theme.key_windowBackgroundGray, provider), seed);
    }

    /** Call on the UI thread after receiver changes. Zero means use the normal theme accent. */
    public void update(ImageReceiver receiver, boolean enabled) {
        if (!enabled || receiver == null) {
            clear();
            return;
        }
        Request current = request;
        if (current == null || !current.matches(receiver)) {
            final String imageKey = receiver.getImageKey();
            final String mediaKey = receiver.getMediaKey();
            if (imageKey == null && mediaKey == null) {
                clear();
                return;
            }
            final boolean sameImage = suspended != null && suspended.matches(receiver);
            suspended = null;
            request = current = new Request(receiver, imageKey, mediaKey);
            if (!sameImage) setSeed(0);
        }
        if (request != current || !current.matches(receiver) || !receiver.hasImageLoaded()) return;
        final Request expected = current;
        // Unlike getBitmapSafe(), this selects a still image even when an animated avatar is playing.
        final ImageReceiver.BitmapHolder source = receiver.getDrawableSafe();
        if (source == null) return;
        final String key = source.getKey();
        if (key == null || (!key.equals(expected.imageKey) && !key.equals(expected.mediaKey))
                || key.equals(expected.sampledKey)) {
            source.release();
            return;
        }
        final Bitmap bitmap = ((BitmapDrawable) source.drawable).getBitmap();
        expected.sampledKey = key;
        if (!Utilities.themeQueue.postRunnable(() -> {
            final int newSeed = request == expected ? sample(bitmap) : 0;
            AndroidUtilities.runOnUIThread(() -> {
                source.release();
                if (request == expected && expected.matches(receiver) && key.equals(expected.sampledKey)) {
                    setSeed(newSeed);
                }
            });
        })) {
            expected.sampledKey = null;
            source.release();
        }
    }

    /** Keep only the resolved color for the very same image on temporary Settings detachment.
     * Any queued sampling result is invalidated; a changed photo clears the color. */
    public void suspend() {
        if (request != null) suspended = request;
        request = null;
    }

    /** Call when the peer changes or the style is disabled. */
    public void clear() {
        request = null;
        suspended = null;
        setSeed(0);
    }

    private void setSeed(int value) {
        if (value == seed) return;
        seed = value;
        onSeedChanged.accept(value);
    }

    private static int sample(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return 0;
        Bitmap sampled = bitmap;
        Bitmap readable = null;
        try {
            final float scale = Math.min(1f, SAMPLE_SIZE / (float) Math.max(bitmap.getWidth(), bitmap.getHeight()));
            final int width = Math.max(1, Math.round(bitmap.getWidth() * scale));
            final int height = Math.max(1, Math.round(bitmap.getHeight() * scale));
            sampled = Bitmap.createScaledBitmap(bitmap, width, height, true);
            readable = Build.VERSION.SDK_INT >= 26 && sampled.getConfig() == Bitmap.Config.HARDWARE
                    ? sampled.copy(Bitmap.Config.ARGB_8888, false) : sampled;
            if (readable == null) return 0;
            final int[] pixels = new int[width * height];
            readable.getPixels(pixels, 0, width, 0, 0, width, height);
            return selectSeed(pixels);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // Unsupported images and image allocation failures must not interrupt profile rendering.
            return 0;
        } finally {
            if (readable != null && readable != sampled) readable.recycle();
            if (sampled != bitmap) sampled.recycle();
        }
    }

    static int selectSeed(int[] pixels) {
        final float[] hsl = new float[3];
        final float[] weight = new float[HUE_BINS];
        final float[] hueOffsets = new float[HUE_BINS];
        final float[] saturation = new float[HUE_BINS];
        int visible = 0;
        final float binWidth = 360f / HUE_BINS;
        for (int color : pixels) {
            if (Color.alpha(color) < 160) continue;
            visible++;
            ColorUtils.colorToHSL(color, hsl);
            if (hsl[1] < .16f || hsl[2] < .10f || hsl[2] > .93f) continue;
            final int bucket = Math.round(hsl[0] / binWidth) % HUE_BINS;
            final float relevance = .32f + .68f * hsl[1];
            float offset = hsl[0] - bucket * binWidth;
            if (offset > 180) offset -= 360;
            weight[bucket] += relevance;
            hueOffsets[bucket] += offset * relevance;
            saturation[bucket] += hsl[1] * relevance;
        }
        int best = 0;
        for (int i = 1; i < HUE_BINS; i++) {
            if (weight[i] > weight[best]) best = i;
        }
        // Don't turn a mostly neutral photo into the color of a few pixels of text or a watermark.
        if (weight[best] < Math.max(1f, visible * .06f)) return 0;
        hsl[0] = (360f + best * binWidth + hueOffsets[best] / weight[best]) % 360f;
        hsl[1] = saturation[best] / weight[best];
        hsl[2] = .5f;
        return ColorUtils.HSLToColor(hsl);
    }

    static int contrastSurface(int surface, int foreground) {
        surface |= 0xff000000;
        foreground |= 0xff000000;
        if (ColorUtils.calculateContrast(foreground, surface) >= 4.5) return surface;
        final int pole = ColorUtils.calculateContrast(foreground, Color.BLACK)
                > ColorUtils.calculateContrast(foreground, Color.WHITE) ? Color.BLACK : Color.WHITE;
        float low = 0f, high = 1f;
        int safe = pole;
        for (int i = 0; i < 8; i++) {
            final float mid = (low + high) / 2f;
            final int candidate = ColorUtils.blendARGB(surface, pole, mid) | 0xff000000;
            if (ColorUtils.calculateContrast(foreground, candidate) >= 4.5) {
                safe = candidate;
                high = mid;
            } else {
                low = mid;
            }
        }
        return safe;
    }
}
