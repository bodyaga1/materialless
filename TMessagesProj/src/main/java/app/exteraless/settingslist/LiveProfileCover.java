package app.exteraless.settingslist;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.view.Surface;
import android.view.View;
import android.view.ViewTreeObserver;

import app.exteraless.appearance.MaterialMotion;

/** Shared full-card art. Animation is local; no sensors or preferences are transmitted. */
final class LiveProfileCover {
    static final long LOOP_MS = 48_000L;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ribbon = new Path();
    private final Matrix matrix = new Matrix();
    private final RadialGradient[] glows = new RadialGradient[3];
    private final int[] colors = new int[3];
    private int lastCover = -1, lastBase, lastInk;
    private boolean lastPeer;
    private LiveProfileCover[] layers;
    private float layerOpacity = 1f;

    private void palette(int cover, int base, int ink, boolean peer) {
        if (cover == lastCover && base == lastBase && ink == lastInk && peer == lastPeer) return;
        lastCover = cover;
        lastBase = base;
        lastInk = ink;
        lastPeer = peer;
        int[] tones = switch (cover) {
            case ProfileStudioStyle.COVER_LIVE_AURORA -> new int[]{0xff38d9a9, 0xff63b9fe, 0xffbb83ff};
            case ProfileStudioStyle.COVER_STARS -> new int[]{0xff344ba0, 0xff835ab5, 0xff518cca};
            case ProfileStudioStyle.COVER_SNOW -> new int[]{0xff9fddff, 0xff7c9fdb, 0xffc4d6ff};
            default -> new int[]{0xffd5a5ff, 0xff75dbd9, 0xfff0a3b8};
        };
        for (int i = 0; i < tones.length; i++) {
            // End points are checked against the actual profile ink. Native peer colors take priority.
            colors[i] = peer ? tones[i] : AvatarPalette.contrastSurface(
                    ExpressiveStyle.mix(base, tones[i], .62f), ink);
            glows[i] = new RadialGradient(0f, 0f, 1f,
                    new int[]{colors[i] | 0xff000000, colors[i] & 0x00ffffff},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP);
        }
    }

    void draw(Canvas canvas, int cover, float w, float h, int base, int ink,
              boolean peer, long elapsed, float tiltX, float tiltY) {
        drawLayer(canvas, cover, w, h, base, ink, peer, elapsed, tiltX, tiltY, 1f);
    }

    /** Both hosts share the same composition and one motion clock. Keep each palette cached. */
    void drawStyle(Canvas canvas, int style, float w, float h, int base, int ink,
                   boolean peer, long elapsed, float tiltX, float tiltY) {
        int mask = ProfileStudioStyle.coverMask(style) & 0xf0;
        int count = Integer.bitCount(mask);
        if (count == 0) return;
        if (count == 1) {
            draw(canvas, Integer.numberOfTrailingZeros(mask), w, h, base, ink, peer, elapsed, tiltX, tiltY);
            return;
        }
        // Keep legacy two-live ordering; an extended set uses a deterministic
        // order. Bound aggregate brightness when the four animated layers coexist.
        if (layers == null) layers = new LiveProfileCover[4];
        int primary = ProfileStudioStyle.cover(style), secondary = ProfileStudioStyle.secondCover(style);
        for (int i = 0; i < count; i++) {
            int cover = secondary != ProfileStudioStyle.COVER_DEFAULT
                    ? (i == 0 ? primary : secondary) : Integer.numberOfTrailingZeros(mask);
            mask &= ~(1 << cover);
            int index = cover - ProfileStudioStyle.COVER_LIVE_AURORA;
            if (layers[index] == null) layers[index] = new LiveProfileCover();
            float opacity = count == 2 ? (i == 0 ? .80f : .75f) : 1.55f / count;
            layers[index].drawLayer(canvas, cover, w, h, base, ink, peer, elapsed, tiltX, tiltY, opacity);
        }
    }

    private void drawLayer(Canvas canvas, int cover, float w, float h, int base, int ink,
                           boolean peer, long elapsed, float tiltX, float tiltY, float opacity) {
        if (!ProfileStudioStyle.isLive(cover) || w <= 0 || h <= 0) return;
        layerOpacity = opacity;
        palette(cover, base, ink, peer);
        final float phase = (float) (2 * Math.PI * Math.floorMod(elapsed, LOOP_MS) / LOOP_MS);
        final float dx = tiltX * w * .045f, dy = tiltY * h * .045f;
        final float unit = Math.min(w, h);
        final float sway = sin(phase), breathe = sin(phase * 2f + .8f);
        canvas.save();
        canvas.clipRect(0, 0, w, h);
        paint.setStyle(Paint.Style.FILL);
        switch (cover) {
            case ProfileStudioStyle.COVER_LIVE_AURORA:
                glow(canvas, 0, w * .25f + dx + w * .09f * sway, h * .15f + dy, w * .75f, h * .60f, peer ? 42 : 195);
                glow(canvas, 2, w * .95f - dx, h * .58f + dy + h * .10f * breathe, w * .68f, h * .8f, peer ? 31 : 120);
                for (int i = 0; i < 3; i++) {
                    float cy = h * (.16f + .14f * i) + h * .08f * sin(phase * (i + 1) + i) + dy;
                    ribbon.rewind();
                    ribbon.moveTo(-w * .10f, cy + h * .13f);
                    ribbon.cubicTo(w * .25f + dx, cy - h * .38f, w * .6f + dx, cy + h * .36f, w * 1.10f, cy - h * .12f);
                    ribbon.lineTo(w * 1.10f, cy - h * .04f);
                    ribbon.cubicTo(w * .6f + dx, cy + h * .52f, w * .25f + dx, cy - h * .23f, -w * .10f, cy + h * .20f);
                    ribbon.close();
                    paint.setColor(colors[i]);
                    paint.setAlpha(Math.round((peer ? 25 : 66 - 8 * i) * layerOpacity));
                    canvas.drawPath(ribbon, paint);
                }
                break;
            case ProfileStudioStyle.COVER_STARS:
                glow(canvas, 0, w * .20f + dx, h * .2f + dy, w * .8f, h * .8f, peer ? 35 : 175);
                glow(canvas, 1, w * .85f - dx, h * .75f + dy, w * .7f, h * .75f, peer ? 35 : 150);
                particles(canvas, w, h, unit, ink, peer, phase, dx, dy, false);
                break;
            case ProfileStudioStyle.COVER_SNOW:
                glow(canvas, 0, w * .5f + dx, h * .05f + dy, w * .85f, h * .8f, peer ? 35 : 170);
                glow(canvas, 1, w * .94f - dx, h * .8f, w * .72f, h * .6f, peer ? 27 : 110);
                particles(canvas, w, h, unit, ink, peer, phase, dx, dy, true);
                break;
            case ProfileStudioStyle.COVER_IRIDESCENT:
                glow(canvas, 0, w * (.12f + .18f * sway) + dx, h * .08f + dy, w * .95f, h * .92f, peer ? 40 : 230);
                glow(canvas, 1, w * (.88f + .10f * breathe) - dx, h * (.56f + .16f * sway) + dy, w * .90f, h * .85f, peer ? 35 : 215);
                glow(canvas, 2, w * (.43f - .16f * breathe) + dx, h * .96f - dy, w * .82f, h * .72f, peer ? 30 : 170);
                break;
        }
        paint.setShader(null);
        paint.setAlpha(255);
        canvas.restore();
    }

    private void glow(Canvas canvas, int index, float x, float y, float rx, float ry, int alpha) {
        matrix.setScale(rx, ry);
        matrix.postTranslate(x, y);
        glows[index].setLocalMatrix(matrix);
        paint.setColor(Color.WHITE);
        paint.setShader(glows[index]);
        paint.setAlpha(Math.round(alpha * layerOpacity));
        canvas.drawRect(x - rx, y - ry, x + rx, y + ry, paint);
        paint.setShader(null);
    }

    private void particles(Canvas canvas, float w, float h, float unit, int ink, boolean peer,
                           float phase, float dx, float dy, boolean snow) {
        paint.setColor(peer ? Color.WHITE : ink);
        float cycles = phase / (float) (2 * Math.PI);
        for (int i = 0; i < (snow ? 46 : 42); i++) {
            float x, y, fade;
            if (snow) {
                float yPos = random(i, 2) + cycles * (1 + i % 4);
                yPos -= (float) Math.floor(yPos);
                x = w * random(i, 1) + dx + w * .035f * sin(phase * (1 + i % 3) + i);
                y = (yPos * 1.10f - .05f) * h + dy * .45f;
                fade = Math.max(0, Math.min(1, Math.min(yPos, 1f - yPos) * 12f));
            } else {
                x = w * random(i, 1) + dx * (i % 3 + 1) / 3f;
                y = h * random(i, 2) + dy + h * .018f * sin(phase + random(i, 4) * 6.28f);
                fade = .25f + .75f * (.5f + .5f * sin(phase * (4 + i % 4) + random(i, 3) * 6.28f));
            }
            float r = unit * (.0025f + .0055f * random(i, 4));
            paint.setAlpha((int) ((peer ? 50 : 72) * fade * layerOpacity));
            if (i % 7 == 0) sparkle(canvas, x, y, r * 2f);
            else canvas.drawCircle(x, y, r, paint);
        }
    }

    private void sparkle(Canvas canvas, float x, float y, float r) {
        ribbon.rewind();
        ribbon.moveTo(x, y - r);
        ribbon.lineTo(x + r * .22f, y - r * .22f);
        ribbon.lineTo(x + r, y);
        ribbon.lineTo(x + r * .22f, y + r * .22f);
        ribbon.lineTo(x, y + r);
        ribbon.lineTo(x - r * .22f, y + r * .22f);
        ribbon.lineTo(x - r, y);
        ribbon.lineTo(x - r * .22f, y - r * .22f);
        ribbon.close();
        canvas.drawPath(ribbon, paint);
    }

    private static float sin(float v) { return (float) Math.sin(v); }
    private static float random(int index, int salt) {
        int hash = (index + 1) * 0x9e3779b9 + salt * 0x85ebca6b;
        hash ^= hash >>> 16;
        hash *= 0x7feb352d;
        hash ^= hash >>> 15;
        return (hash & 0xffff) / 65536f;
    }

    /** Low-rate frame loop plus optional gravity input, only while the host is visible. */
    static final class Motion implements SensorEventListener, ViewTreeObserver.OnPreDrawListener {
        private final View host;
        private final Rect visible = new Rect();
        private final Runnable frame = this::onFrame;
        private ViewTreeObserver observer;
        private SensorManager manager;
        private boolean registered, sensorAttempted, running, pending, enabled, tiltEnabled = true;
        private long elapsed, last;
        private float x, y;

        Motion(View host) { this.host = host; }

        void setEnabled(boolean enabled) { setEnabled(enabled, true); }

        void setEnabled(boolean enabled, boolean tiltEnabled) {
            if (this.tiltEnabled != tiltEnabled) {
                this.tiltEnabled = tiltEnabled;
                suspend();
            }
            this.enabled = enabled;
            if (!enabled) {
                stop();
                return;
            }
            if (!host.isAttachedToWindow()) return;
            ViewTreeObserver next = host.getViewTreeObserver();
            if (observer != next) {
                removeObserver();
                observer = next;
                observer.addOnPreDrawListener(this);
            }
            sync();
        }

        private boolean visible() {
            return enabled && MaterialMotion.expressive() && host.isAttachedToWindow()
                    && host.isShown() && host.hasWindowFocus() && host.getWindowVisibility() == View.VISIBLE
                    && host.getAlpha() > 0f && host.getGlobalVisibleRect(visible);
        }

        private void sync() {
            if (!visible()) {
                // Invalidate once if motion was disabled while still visible, so its
                // cached frame changes to the deterministic static pose.
                boolean wasRunning = running;
                suspend();
                if (wasRunning) host.invalidate();
                return;
            }
            if (!running) {
                running = true;
                last = SystemClock.uptimeMillis();
                if (tiltEnabled) startSensor();
                schedule();
                host.invalidate();
            }
        }

        private void schedule() {
            if (!pending) {
                pending = true;
                host.postOnAnimationDelayed(frame, 32);
            }
        }

        private void onFrame() {
            pending = false;
            if (!visible()) {
                suspend();
                host.invalidate();
                return;
            }
            long now = SystemClock.uptimeMillis();
            elapsed = (elapsed + Math.min(Math.max(0L, now - last), 100L)) % LOOP_MS;
            last = now;
            host.invalidate();
            schedule();
        }

        @Override public boolean onPreDraw() {
            sync();
            return true;
        }

        private void startSensor() {
            if (sensorAttempted) return;
            sensorAttempted = true;
            try {
                manager = (SensorManager) host.getContext().getSystemService(Context.SENSOR_SERVICE);
                if (manager == null) return;
                Sensor sensor = manager.getDefaultSensor(Sensor.TYPE_GRAVITY);
                if (sensor == null) sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (sensor != null) {
                    registered = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
                }
            } catch (RuntimeException ignored) {
                // Animation remains fully usable where motion sensors are unavailable.
                manager = null;
                registered = false;
            }
        }

        @Override public void onSensorChanged(SensorEvent event) {
            if (!running || !registered || event.values.length < 2) return;
            float gx = event.values[0], gy = event.values[1];
            if (!Float.isFinite(gx) || !Float.isFinite(gy)) return;
            int rotation = host.getDisplay() == null ? Surface.ROTATION_0 : host.getDisplay().getRotation();
            if (rotation == Surface.ROTATION_90) { float old = gx; gx = -gy; gy = old; }
            else if (rotation == Surface.ROTATION_180) { gx = -gx; gy = -gy; }
            else if (rotation == Surface.ROTATION_270) { float old = gx; gx = gy; gy = -old; }
            x += (clamp(-gx / 7f) - x) * .16f;
            y += (clamp(gy / 7f) - y) * .16f;
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        private static float clamp(float value) { return Math.max(-1f, Math.min(1f, value)); }

        long time() { return running ? elapsed : 0; }
        float x() { return running ? x : 0f; }
        float y() { return running ? y : 0f; }

        private void suspend() {
            if (pending) host.removeCallbacks(frame);
            pending = false;
            running = false;
            if (registered && manager != null) manager.unregisterListener(this);
            registered = false;
            sensorAttempted = false;
            manager = null;
            last = 0;
            x = y = 0;
        }

        private void removeObserver() {
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = null;
        }

        void stop() {
            enabled = false;
            suspend();
            removeObserver();
        }
    }
}
