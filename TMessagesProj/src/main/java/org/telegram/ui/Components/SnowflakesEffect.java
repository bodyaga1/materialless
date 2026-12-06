/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import app.exteraless.utils.UtilsConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

public class SnowflakesEffect {
    private final BatchParticlesDrawHelper.BatchParticlesBuffer batchParticlesBuffer;
    private final Paint batchParticlesPaint;

    private final Paint particlePaint;
    private final Paint particleThinPaint;
    private final Paint bitmapPaint = new Paint();
    private int colorKey = Theme.key_actionBarDefaultTitle;
    private int forcedColor;
    private final int viewType;
    private final int baseCount;
    private int maxCount;
    private float alphaMul = 1f;
    private float speedMul = 1f;

    Bitmap particleBitmap;

    private long lastAnimationTime;

    private class Particle {
        float x;
        float y;
        float vx;
        float vy;
        float velocity;
        float alpha;
        float lifeTime;
        float currentTime;
        float scale;
        int type;

        public void draw(Canvas canvas) {
            switch (type) {
                case 0: {
                    particlePaint.setAlpha((int) (255 * alpha * alphaMul));
                    canvas.drawPoint(x, y, particlePaint);
                    break;
                }
                case 1:
                default: {
                    if (particleBitmap == null) {
                        particleBitmap = createParticlesBitmap(false);
                    }
                    bitmapPaint.setAlpha((int) (255 * alpha * alphaMul));
                    canvas.save();
                    canvas.scale(scale, scale, x, y);
                    canvas.drawBitmap(particleBitmap, x, y, bitmapPaint);
                    canvas.restore();
                    break;
                }
            }

        }
    }

    private final ArrayList<Particle> particles = new ArrayList<>();
    private final ArrayList<Particle> freeParticles = new ArrayList<>();

    private int color;

    public SnowflakesEffect(int viewType) {
        this.viewType = viewType;
        UtilsConfig.ensureLoaded();
        this.baseCount = viewType == 0 ? 100 : 300;
        this.maxCount = baseCount;
        particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        particlePaint.setStrokeWidth(dp(1.5f));
        particlePaint.setStrokeCap(Paint.Cap.ROUND);
        particlePaint.setStyle(Paint.Style.STROKE);

        particleThinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        particleThinPaint.setStrokeWidth(dp(0.5f));
        particleThinPaint.setStrokeCap(Paint.Cap.ROUND);
        particleThinPaint.setStyle(Paint.Style.STROKE);

        if (BatchParticlesDrawHelper.isAvailable()) {
            batchParticlesBuffer = new BatchParticlesDrawHelper.BatchParticlesBuffer(baseCount * 3);
            batchParticlesPaint = BatchParticlesDrawHelper.createBatchParticlesPaint(createParticlesBitmap(true));
        } else {
            batchParticlesBuffer = null;
            batchParticlesPaint = null;
        }

        updateColors();

        for (int a = 0; a < 20; a++) {
            freeParticles.add(new Particle());
        }
    }

    public void setForcedColor(int forcedColor) {
        this.forcedColor = forcedColor;
        updateColors();
    }

    public void setColorKey(int key) {
        colorKey = key;
        updateColors();
    }

    public void updateColors() {
        final int color = forcedColor != 0 ? forcedColor : Theme.getColor(colorKey) & 0xffe6e6e6;
        if (this.color != color) {
            this.color = color;
            particlePaint.setColor(color);
            particleThinPaint.setColor(color);
        }
    }

    private void updateParticles(long dt) {
        int count = particles.size();
        for (int a = 0; a < count; a++) {
            Particle particle = particles.get(a);
            if (particle.currentTime >= particle.lifeTime) {
                if (freeParticles.size() < 40) {
                    freeParticles.add(particle);
                }
                particles.remove(a);
                a--;
                count--;
                continue;
            }
            if (viewType == 0) {
                if (particle.currentTime < 200.0f) {
                    particle.alpha = AndroidUtilities.accelerateInterpolator.getInterpolation(particle.currentTime / 200.0f);
                } else {
                    particle.alpha = 1.0f - AndroidUtilities.decelerateInterpolator.getInterpolation((particle.currentTime - 200.0f) / (particle.lifeTime - 200.0f));
                }
            } else {
                if (particle.currentTime < 200.0f) {
                    particle.alpha = AndroidUtilities.accelerateInterpolator.getInterpolation(particle.currentTime / 200.0f);
                } else if (particle.lifeTime - particle.currentTime < 2000) {
                    particle.alpha = AndroidUtilities.decelerateInterpolator.getInterpolation((particle.lifeTime - particle.currentTime) / 2000);
                }
            }
            particle.x += particle.vx * particle.velocity * speedMul * dt / 500.0f;
            particle.y += particle.vy * particle.velocity * speedMul * dt / 500.0f;
            particle.currentTime += dt;
        }
    }

    public void onDraw(View parent, Canvas canvas) {
        if (parent == null || canvas == null || !LiteMode.isEnabled(LiteMode.FLAG_CHAT_BACKGROUND)) {
            return;
        }
        updateColors(); // cheap (cached), follows theme switches: owners never call it

        final int mode = UtilsConfig.snowMode.Int();
        if (mode != UtilsConfig.SNOW_MODE_SNOWFLAKES) {
            drawFalling(parent, canvas, mode);
            return;
        }
        maxCount = Math.max(1, Math.min(baseCount * 3, Math.round(baseCount * UtilsConfig.snowCount.Int() / 100f)));
        alphaMul = Utilities.clamp01(UtilsConfig.snowAlpha.Int() / 100f);
        speedMul = Math.max(0.2f, UtilsConfig.snowSpeed.Int() / 100f);

        if (batchParticlesBuffer != null) {
            final int count = Math.min(maxCount, particles.size());
            final int texSize = dp(TEXTURE_SIZE_DP);

            for (int a = 0; a < count; a++) {
                Particle particle = particles.get(a);
                final float x = particle.x, y = particle.y;
                final float h = particle.type == 0 ? (texSize / 2f) : (texSize / 2f * particle.scale);
                final float tx = particle.type == 0 ? texSize : 0;

                batchParticlesBuffer.setParticleColor(a, ColorUtils.setAlphaComponent(color, (int) (255 * Utilities.clamp01(particle.alpha * alphaMul))));
                batchParticlesBuffer.setParticleVertexCords(a, x - h, y - h, x + h, y + h);
                batchParticlesBuffer.setParticleTextureCords(a, tx, 0, tx + texSize, texSize);
            }
            BatchParticlesDrawHelper.draw(canvas, batchParticlesBuffer, count, batchParticlesPaint);
        } else {
            final int count = particles.size();
            for (int a = 0; a < count; a++) {
                Particle particle = particles.get(a);
                particle.draw(canvas);
            }
        }

        int createPerFrame = viewType == 0 ? 1 : 10;
        if (particles.size() < maxCount) {
            for (int i = 0; i < createPerFrame; i++) {
                if (particles.size() < maxCount && Utilities.random.nextFloat() > 0.7f) {
                    int statusBarHeight = AndroidUtilities.statusBarHeight;
                    float cx = Utilities.random.nextFloat() * parent.getMeasuredWidth();
                    float cy;
                    if (viewType == 0) {
                        cy = statusBarHeight + Utilities.random.nextFloat() * (parent.getMeasuredHeight() - dp(20) - statusBarHeight);
                    } else {
                        cy = Utilities.random.nextFloat() * (parent.getMeasuredHeight());
                    }

                    int angle = Utilities.random.nextInt(40) - 20 + 90;
                    float vx = (float) Math.cos(Math.PI / 180.0 * angle);
                    float vy = (float) Math.sin(Math.PI / 180.0 * angle);

                    Particle newParticle;
                    if (!freeParticles.isEmpty()) {
                        newParticle = freeParticles.get(0);
                        freeParticles.remove(0);
                    } else {
                        newParticle = new Particle();
                    }
                    newParticle.x = cx;
                    newParticle.y = cy;

                    newParticle.vx = vx;
                    newParticle.vy = vy;

                    newParticle.alpha = 0.0f;
                    newParticle.currentTime = 0;

                    newParticle.scale = Utilities.random.nextFloat() * 1.2f;
                    newParticle.type = Utilities.random.nextInt(2);

                    if (viewType == 0) {
                        newParticle.lifeTime = 2000 + Utilities.random.nextInt(100);
                    } else {
                        newParticle.lifeTime = 3000 + Utilities.random.nextInt(2000);
                    }
                    newParticle.velocity = 20.0f + Utilities.random.nextFloat() * 4.0f;
                    particles.add(newParticle);
                }
            }
        }

        long newTime = System.currentTimeMillis();
        long dt = Math.min(17, newTime - lastAnimationTime);
        updateParticles(dt);
        lastAnimationTime = newTime;
        parent.invalidate();
    }


    // ---------------------------------------------------------------------------------
    // Другие частицы: сакура, матрица, дождь, листопад (настройки «Частицы» во «Внешнем виде»).
    // Снежинки выше не тронуты, кроме количества, прозрачности и скорости.
    // ---------------------------------------------------------------------------------

    private static final String MATRIX_CHARS = "0123456789ABCDEFZ\uFF71\uFF72\uFF73\uFF74\uFF75\uFF76\uFF77\uFF78\uFF79\uFF7A\uFF7B\uFF7C\uFF7D";
    private static final int[] LEAF_COLORS = {0xFFE8832A, 0xFFC8442B, 0xFFE9B82E, 0xFF9A6232};
    private static final int[] PETAL_COLORS = {0xFFFFB7C5, 0xFFFFCDD8};
    private static final int MATRIX_COLOR = 0xFF00FF41;
    private static final int MATRIX_HEAD_COLOR = 0xFFD5FFD9;
    private static final int RAIN_COLOR = 0xFF9CC3E6;

    private static Bitmap[] petalBitmaps;
    private static Bitmap[] leafBitmaps;
    private static float bitmapsDensity;

    private static final class Fall {
        float x, y, vx, vy, rot, rotSpeed, phase, swayAmp, size, age;
        int variant, seed;
    }

    private final ArrayList<Fall> fall = new ArrayList<>();
    private int fallMode = -1;
    private long fallLastTime;
    private Paint fallBitmapPaint;
    private Paint fallLinePaint;
    private Paint fallTextPaint;
    private final char[] fallChar = new char[1];

    private static void ensureFallBitmaps() {
        if (petalBitmaps != null && bitmapsDensity == AndroidUtilities.density) {
            return;
        }
        bitmapsDensity = AndroidUtilities.density;
        petalBitmaps = new Bitmap[PETAL_COLORS.length];
        for (int i = 0; i < petalBitmaps.length; i++) {
            petalBitmaps[i] = createPetal(PETAL_COLORS[i]);
        }
        leafBitmaps = new Bitmap[LEAF_COLORS.length];
        for (int i = 0; i < leafBitmaps.length; i++) {
            leafBitmaps[i] = createLeaf(LEAF_COLORS[i]);
        }
    }

    private static Bitmap createPetal(int color) {
        final int w = dp(14), h = dp(14);
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        Path p = new Path();
        p.moveTo(w * 0.5f, h * 0.95f);
        p.cubicTo(w * 0.05f, h * 0.75f, 0f, h * 0.25f, w * 0.38f, h * 0.08f);
        p.quadTo(w * 0.5f, h * 0.18f, w * 0.62f, h * 0.08f);
        p.cubicTo(w, h * 0.25f, w * 0.95f, h * 0.75f, w * 0.5f, h * 0.95f);
        p.close();
        c.drawPath(p, paint);
        return bitmap;
    }

    private static Bitmap createLeaf(int color) {
        final int w = dp(16), h = dp(16);
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        Path p = new Path();
        p.moveTo(w * 0.5f, h * 0.97f);
        p.cubicTo(w * 0.05f, h * 0.75f, w * 0.1f, h * 0.25f, w * 0.5f, h * 0.03f);
        p.cubicTo(w * 0.9f, h * 0.25f, w * 0.95f, h * 0.75f, w * 0.5f, h * 0.97f);
        p.close();
        c.drawPath(p, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dpf2(0.7f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(ColorUtils.blendARGB(color, 0xFF000000, 0.35f));
        c.drawLine(w * 0.5f, h * 0.97f, w * 0.5f, h * 0.2f, paint);
        return bitmap;
    }

    private void spawnFall(Fall f, int mode, int width, int height, boolean anywhere) {
        final java.util.Random r = Utilities.random;
        final float top = viewType == 0 ? AndroidUtilities.statusBarHeight : 0;
        final float bottom = viewType == 0 ? height - dp(8) : height;
        f.age = 0;
        f.phase = r.nextFloat() * 6.2832f;
        f.seed = r.nextInt(1000);
        f.variant = r.nextInt(8);
        f.x = r.nextFloat() * width;
        f.y = anywhere ? top + r.nextFloat() * Math.max(1f, bottom - top) : top - dp(8) - r.nextFloat() * dp(40);
        f.rotSpeed = 0f;
        f.swayAmp = 0f;
        f.rot = r.nextFloat() * 360f;
        // скорости в dp/с
        switch (mode) {
            case UtilsConfig.SNOW_MODE_SAKURA:
                f.vy = 28f + r.nextFloat() * 30f;
                f.vx = -8f + r.nextFloat() * 16f;
                f.swayAmp = 14f + r.nextFloat() * 14f;
                f.rotSpeed = -60f + r.nextFloat() * 120f;
                f.size = 0.6f + r.nextFloat() * 0.6f;
                break;
            case UtilsConfig.SNOW_MODE_LEAVES:
                f.vy = 35f + r.nextFloat() * 35f;
                f.vx = -12f + r.nextFloat() * 24f;
                f.swayAmp = 18f + r.nextFloat() * 18f;
                f.rotSpeed = -90f + r.nextFloat() * 180f;
                f.size = 0.8f + r.nextFloat() * 0.7f;
                break;
            case UtilsConfig.SNOW_MODE_RAIN:
                f.vy = 520f + r.nextFloat() * 260f;
                f.vx = 90f + r.nextFloat() * 40f;
                f.size = 0.7f + r.nextFloat() * 0.6f;
                break;
            case UtilsConfig.SNOW_MODE_MATRIX:
            default:
                f.vy = 90f + r.nextFloat() * 130f;
                f.vx = 0f;
                f.size = 0.8f + r.nextFloat() * 0.5f;
                break;
        }
    }

    private void drawFalling(View parent, Canvas canvas, int mode) {
        final int width = parent.getMeasuredWidth();
        final int height = parent.getMeasuredHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        if (fallMode != mode) {
            fallMode = mode;
            fall.clear();
        }
        if (mode == UtilsConfig.SNOW_MODE_SAKURA || mode == UtilsConfig.SNOW_MODE_LEAVES) {
            ensureFallBitmaps();
        }
        if (fallBitmapPaint == null) {
            fallBitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            fallLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            fallLinePaint.setStrokeCap(Paint.Cap.ROUND);
            fallLinePaint.setColor(RAIN_COLOR);
            fallTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            fallTextPaint.setTypeface(Typeface.MONOSPACE);
            fallTextPaint.setTextAlign(Paint.Align.CENTER);
        }

        final float alphaSetting = Utilities.clamp01(UtilsConfig.snowAlpha.Int() / 100f);
        final float speed = Math.max(0.2f, UtilsConfig.snowSpeed.Int() / 100f);
        final float rotation = Math.max(0.2f, UtilsConfig.snowRotation.Int() / 100f);
        final float areaK = viewType == 0 ? 0.18f : 1f;
        final float modeK = mode == UtilsConfig.SNOW_MODE_MATRIX ? 0.3f : mode == UtilsConfig.SNOW_MODE_RAIN ? 1.6f : 1f;
        final int target = Math.max(3, Math.round(UtilsConfig.snowCount.Int() * areaK * modeK));

        final boolean firstFill = fall.isEmpty();
        while (fall.size() < target) {
            Fall f = new Fall();
            spawnFall(f, mode, width, height, firstFill);
            fall.add(f);
        }
        while (fall.size() > target) {
            fall.remove(fall.size() - 1);
        }

        final long now = System.currentTimeMillis();
        final long dt = fallLastTime == 0 ? 16 : Math.max(0, Math.min(40, now - fallLastTime));
        fallLastTime = now;
        final float sec = dt / 1000f;
        final float d = AndroidUtilities.density;
        final float bottom = viewType == 0 ? height - dp(8) : height + dp(30);

        if (mode == UtilsConfig.SNOW_MODE_RAIN) {
            fallLinePaint.setStrokeWidth(dpf2(1f));
        } else if (mode == UtilsConfig.SNOW_MODE_MATRIX) {
            fallTextPaint.setColor(MATRIX_COLOR);
        }

        for (int i = 0, n = fall.size(); i < n; i++) {
            Fall f = fall.get(i);
            f.age += dt;
            f.phase += sec * 2.2f;
            f.x += (f.vx + (float) Math.sin(f.phase) * f.swayAmp) * speed * sec * d;
            f.y += f.vy * speed * sec * d;
            f.rot += f.rotSpeed * rotation * sec;
            if (f.x < -dp(20)) {
                f.x += width + dp(40);
            } else if (f.x > width + dp(20)) {
                f.x -= width + dp(40);
            }
            if (f.y > bottom) {
                spawnFall(f, mode, width, height, false);
                continue;
            }

            float a = alphaSetting * Math.min(1f, f.age / 400f);
            if (viewType == 0) {
                a *= Utilities.clamp01((bottom - f.y) / dp(14));
            }
            if (a <= 0.01f) {
                continue;
            }

            switch (mode) {
                case UtilsConfig.SNOW_MODE_SAKURA:
                case UtilsConfig.SNOW_MODE_LEAVES: {
                    Bitmap[] set = mode == UtilsConfig.SNOW_MODE_SAKURA ? petalBitmaps : leafBitmaps;
                    Bitmap bmp = set[f.variant % set.length];
                    fallBitmapPaint.setAlpha((int) (255 * a));
                    canvas.save();
                    canvas.translate(f.x, f.y);
                    canvas.rotate(f.rot);
                    canvas.scale(f.size, f.size);
                    canvas.drawBitmap(bmp, -bmp.getWidth() / 2f, -bmp.getHeight() / 2f, fallBitmapPaint);
                    canvas.restore();
                    break;
                }
                case UtilsConfig.SNOW_MODE_RAIN: {
                    final float len = dp(14) * f.size;
                    final float norm = (float) Math.hypot(f.vx, f.vy);
                    final float dx = f.vx / norm * len, dy = f.vy / norm * len;
                    fallLinePaint.setAlpha((int) (190 * a));
                    canvas.drawLine(f.x - dx, f.y - dy, f.x, f.y, fallLinePaint);
                    break;
                }
                case UtilsConfig.SNOW_MODE_MATRIX:
                default: {
                    final int length = 4 + f.variant % 4;
                    final float ch = dp(12) * f.size;
                    fallTextPaint.setTextSize(ch);
                    for (int k = 0; k < length; k++) {
                        fallTextPaint.setColor(k == 0 ? MATRIX_HEAD_COLOR : MATRIX_COLOR);
                        fallTextPaint.setAlpha((int) (255 * a * (1f - k / (float) length)));
                        fallChar[0] = MATRIX_CHARS.charAt((f.seed + k * 7 + (int) (f.age / 220f)) % MATRIX_CHARS.length());
                        canvas.drawText(fallChar, 0, 1, f.x, f.y - k * ch * 1.05f, fallTextPaint);
                    }
                    break;
                }
            }
        }
        parent.invalidate();
    }

    private static final int TEXTURE_SIZE_DP = 10;
    private static Bitmap createParticlesBitmap(boolean useFull) {
        final Paint particleThinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        particleThinPaint.setStrokeWidth(dp(0.5f));
        particleThinPaint.setStrokeCap(Paint.Cap.ROUND);
        particleThinPaint.setStyle(Paint.Style.STROKE);
        particleThinPaint.setColor(0xFFFFFFFF);

        final Bitmap particleBitmap = Bitmap.createBitmap(useFull ? dp(TEXTURE_SIZE_DP * 2) : dp(TEXTURE_SIZE_DP), dp(TEXTURE_SIZE_DP), Bitmap.Config.ARGB_8888);
        final Canvas bitmapCanvas = new Canvas(particleBitmap);
        final float px = dpf2(2.0f) * 2;
        final float px1 = -dpf2(0.57f) * 2;
        final float py1 = dpf2(1.55f) * 2;
        final float x = dp(TEXTURE_SIZE_DP / 2f);
        final float y = dp(TEXTURE_SIZE_DP / 2f);
        final float angleDiff = (float) (Math.PI / 180 * 60);

        float angle = (float) -Math.PI / 2;
        for (int a = 0; a < 6; a++) {
            float x1 = (float) Math.cos(angle) * px;
            float y1 = (float) Math.sin(angle) * px;
            float cx = x1 * 0.66f;
            float cy = y1 * 0.66f;
            bitmapCanvas.drawLine(x, y, x + x1, y + y1, particleThinPaint);

            float angle2 = (float) (angle - Math.PI / 2);
            x1 = (float) (Math.cos(angle2) * px1 - Math.sin(angle2) * py1);
            y1 = (float) (Math.sin(angle2) * px1 + Math.cos(angle2) * py1);
            bitmapCanvas.drawLine(x + cx, y + cy, x + x1, y + y1, particleThinPaint);

            x1 = (float) (-Math.cos(angle2) * px1 - Math.sin(angle2) * py1);
            y1 = (float) (-Math.sin(angle2) * px1 + Math.cos(angle2) * py1);
            bitmapCanvas.drawLine(x + cx, y + cy, x + x1, y + y1, particleThinPaint);

            angle += angleDiff;
        }

        if (useFull) {
            final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            particlePaint.setStrokeWidth(dp(1.5f));
            particlePaint.setStrokeCap(Paint.Cap.ROUND);
            particlePaint.setStyle(Paint.Style.STROKE);
            particlePaint.setColor(0xFFFFFFFF);
            bitmapCanvas.drawPoint(dp(TEXTURE_SIZE_DP * 1.5f), dp(TEXTURE_SIZE_DP / 2f), particlePaint);
        }

        return particleBitmap;
    }
}
