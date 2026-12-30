package app.exteraless.media;

/** Normalized square crop in display-oriented video coordinates and a capped trim window. */
public final class GalleryRoundGeometry {
    public static final long MAX_US = 59_990_000L;
    public static final int SIZE = 384;
    private static final float MAX_ZOOM = 4;
    public final int width, height;
    public final long durationUs;
    private float x, y, zoom = 1;
    private long startUs, endUs;

    public GalleryRoundGeometry(int width, int height, long durationUs, long preferredStart, long preferredEnd) {
        if (width <= 0 || height <= 0 || durationUs <= 0) throw new IllegalArgumentException("Invalid video");
        this.width = width;
        this.height = height;
        this.durationUs = durationUs;
        x = width / 2f;
        y = height / 2f;
        startUs = Math.max(0, Math.min(preferredStart, durationUs - minTrim()));
        endUs = preferredEnd > startUs ? Math.min(durationUs, preferredEnd) : durationUs;
        endUs = Math.max(startUs + minTrim(), Math.min(endUs, startUs + MAX_US));
    }

    public static GalleryRoundGeometry fromVideo(int rawWidth, int rawHeight, int rotation, long durationUs,
            long preferredStart, long preferredEnd) {
        if (rotation != 0 && rotation != 90 && rotation != 180 && rotation != 270)
            throw new IllegalArgumentException("Invalid rotation");
        boolean swap = rotation == 90 || rotation == 270;
        return new GalleryRoundGeometry(swap ? rawHeight : rawWidth, swap ? rawWidth : rawHeight,
                durationUs, preferredStart, preferredEnd);
    }

    private long minTrim() { return Math.min(1_000_000L, durationUs); }
    private static float clamp(float value, float lo, float hi) { return Math.max(lo, Math.min(hi, value)); }
    public float side() { return Math.min(width, height) / zoom; }
    public float centerX() { return x; }
    public float centerY() { return y; }
    public float zoom() { return zoom; }
    public long startUs() { return startUs; }
    public long endUs() { return endUs; }

    private void constrain() {
        float half = side() / 2f;
        x = clamp(x, half, width - half);
        y = clamp(y, half, height - half);
    }

    /** Move the picture on screen; the selected source square moves in the opposite direction. */
    public void pan(float fractionX, float fractionY) {
        if (!Float.isFinite(fractionX) || !Float.isFinite(fractionY)) return;
        x -= fractionX * side();
        y -= fractionY * side();
        constrain();
    }

    public void magnify(float factor, float focusX, float focusY) {
        if (!Float.isFinite(factor) || factor <= 0 || !Float.isFinite(focusX) || !Float.isFinite(focusY)) return;
        float old = side();
        zoom = clamp(zoom * factor, 1, MAX_ZOOM);
        float change = old - side();
        x += (focusX - .5f) * change;
        y += (focusY - .5f) * change;
        constrain();
    }

    public void setStart(long timeUs) {
        startUs = Math.max(0, Math.min(timeUs, durationUs - minTrim()));
        endUs = Math.max(startUs + minTrim(), Math.min(endUs, Math.min(durationUs, startUs + MAX_US)));
    }

    public void setEnd(long timeUs) {
        endUs = Math.max(minTrim(), Math.min(timeUs, durationUs));
        startUs = Math.min(endUs - minTrim(), Math.max(startUs, Math.max(0, endUs - MAX_US)));
    }

    public float cropPx() { return .5f - x / width; }
    public float cropPy() { return .5f - y / height; }
    public float cropPw() { return side() / width; }
    public float cropPh() { return side() / height; }
}
