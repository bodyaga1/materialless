package app.exteraless.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;
import org.telegram.messenger.AndroidUtilities;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;

/** A playback affordance drawn inside the music card's single touch target. */
public final class ProfileAudioBadge extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path play = new Path();
    private int fill, ink;
    private boolean playing;
    private float pressMorph;

    public static final class Record extends android.graphics.drawable.Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int sleeve, label;

        public Record(ExpressiveStyle palette) {
            sleeve = palette.pastel(21);
            label = palette.pastel(-24);
        }

        @Override public void draw(Canvas canvas) {
            android.graphics.Rect bounds = getBounds();
            float scale = Math.min(bounds.width(), bounds.height()) / 56f;
            canvas.save();
            canvas.translate(bounds.exactCenterX(), bounds.exactCenterY());
            canvas.scale(scale, scale);
            paint.setColor(sleeve);
            canvas.drawRoundRect(-28, -28, 28, 28, 17, 17, paint);
            paint.setColor(0xff24202d);
            canvas.drawCircle(0, 0, 21, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(.8f);
            paint.setColor(0x5cffffff);
            for (int r = 12; r <= 18; r += 3) {
                canvas.drawArc(-r, -r, r, r, 199, 62, false, paint);
                canvas.drawArc(-r, -r, r, r, 19, 62, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(label);
            canvas.drawCircle(0, 0, 8.5f, paint);
            paint.setColor(0xff24202d);
            canvas.drawCircle(0, 0, 2.1f, paint);
            canvas.restore();
        }

        @Override public int getIntrinsicWidth() { return AndroidUtilities.dp(56); }
        @Override public int getIntrinsicHeight() { return getIntrinsicWidth(); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    public ProfileAudioBadge(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        play.moveTo(-5, -8);
        play.quadTo(-5, -10, -3, -9);
        play.lineTo(9, -1);
        play.quadTo(10.5f, 0, 9, 1);
        play.lineTo(-3, 9);
        play.quadTo(-5, 10, -5, 8);
        play.close();
    }

    public void setColor(int color) {
        fill = color;
        ink = ExpressiveStyle.ink(fill);
        invalidate();
    }

    public void setPressMorph(float progress) {
        pressMorph = progress;
        invalidate();
    }

    public void setPlaying(boolean active) {
        if (playing == active) return;
        playing = active;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float radius = Math.min(getWidth(), getHeight()) / 2f;
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(radius / 22f, radius / 22f);
        paint.setColor(fill);
        float corner = app.exteraless.appearance.PressMorph.radius(22, 12, pressMorph);
        canvas.drawRoundRect(-22, -22, 22, 22, corner, corner, paint);
        paint.setColor(ink);
        if (playing) {
            boolean moving = MaterialMotion.enabled() && getWindowVisibility() == VISIBLE && isShown() && hasWindowFocus();
            double phase = moving ? SystemClock.uptimeMillis() * .009 : .75;
            for (int i = 0; i < 5; i++) {
                float h = (float) (6 + 3 * Math.sin(i * 1.7 + phase)) * (i == 0 || i == 4 ? .7f : 1f);
                float x = (i - 2) * 4;
                canvas.drawRoundRect(x - 1.3f, -h, x + 1.3f, h, 1.3f, 1.3f, paint);
            }
            if (moving) postInvalidateDelayed(32);
        } else {
            canvas.drawPath(play, paint);
        }
        canvas.restore();
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && playing) invalidate();
    }
}
