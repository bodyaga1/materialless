package app.exteraless.badges;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Shader;

/** A soft reflected light strip in artwork space, projected together with
 * the face. The bitmap alpha is the exact silhouette, including cut-outs.
 * One cached gradient and mask per side; no extra bitmap, layer or GL context. */
final class SealReflection {
    private static final float[] STOPS = {0f, .22f, .40f, .47f, .50f, .55f, .72f, 1f};
    private final Matrix transform = new Matrix();
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final LinearGradient light;
    private final Shader maskedLight;
    private final float width, height, spread;
    private final int peak;

    SealReflection(Bitmap bitmap, SupporterBadge.Kind kind) {
        width = bitmap.getWidth();
        height = bitmap.getHeight();
        int rgb = switch (kind) {
            case SUPPORTER_GOLD, GUITAR_YUI, PIONEER -> 0xffffe8b3;
            case SUPPORTER_DIAMOND, ORBIT -> 0xffd5efff;
            case GUITAR_AZUSA -> 0xffffdfe9;
            case TREE -> 0xfff0fff2;
            default -> 0xfffff8ec;
        };
        if (kind == SupporterBadge.Kind.SUPPORTER_SILVER) rgb = 0xfff6fbff;
        peak = switch (kind) {
            case SUPPORTER_DIAMOND -> 120;
            case SUPPORTER_GOLD, SUPPORTER_SILVER -> 108;
            case GUITAR_YUI, GUITAR_MIO, GUITAR_AZUSA -> 98;
            case ORBIT, PIONEER -> 82;
            default -> 53;
        };
        spread = switch (kind) {
            case SUPPORTER_DIAMOND -> .36f;
            case SUPPORTER_GOLD, SUPPORTER_SILVER -> .46f;
            case GUITAR_YUI, GUITAR_MIO, GUITAR_AZUSA -> .39f;
            default -> .58f;
        };
        // Offset narrow core on a broad, transparent-edged softbox. The
        // diamond core has a cool violet edge rather than a white wash.
        int rim = kind == SupporterBadge.Kind.SUPPORTER_DIAMOND ? 0xffb5c5ff : rgb;
        int[] colors = {
                tone(rgb, 0), tone(rgb, peak / 5), tone(rgb, peak / 3),
                tone(rim, peak / 2), tone(0xffffffff, peak),
                tone(rgb, peak / 3), tone(rgb, peak / 7), tone(rgb, 0)
        };
        light = new LinearGradient(-.5f, 0f, .5f, 0f, colors, STOPS, Shader.TileMode.CLAMP);
        Shader silhouette = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        maskedLight = new ComposeShader(light, silhouette, PorterDuff.Mode.DST_IN);
        brush.setShader(maskedLight);
    }

    private static int tone(int rgb, int alpha) {
        return rgb & 0x00ffffff | alpha << 24;
    }

    void draw(Canvas canvas, Matrix projection, SupporterSealGeometry geometry, boolean front, float phase) {
        float direction = front ? 1f : -1f;
        float center = geometry.reflectionPosition(direction, phase);
        float tilt = geometry.reflectionTilt(direction);
        float intensity = geometry.reflectionIntensity(direction);
        // All the movement happens on the surface, even when held at rest
        // (phase uses the existing visible/Reduce Motion/LiteMode clock).
        float size = Math.min(width, height);
        transform.setScale(size * spread, size);
        transform.postRotate(tilt);
        transform.postTranslate(width * center, height * .48f);
        light.setLocalMatrix(transform);
        brush.setAlpha(Math.round(255f * intensity));
        canvas.save();
        canvas.concat(projection);
        canvas.drawRect(0f, 0f, width, height, brush);
        canvas.restore();
    }
}
